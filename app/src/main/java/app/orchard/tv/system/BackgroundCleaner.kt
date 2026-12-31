package app.orchard.tv.system

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean

/** Shared by all editions. "All" is bounded by the visible, eligible cards at key-down. */
internal object BackgroundCleaner {
    internal data class Candidate(val name: String, val uid: Int, val system: Boolean)
    internal data class Snapshot(val importance: Map<String, Int>, val safe: Set<String>)
    internal enum class Outcome { Sent, Empty, Unsupported, Protected, Failed, Busy }
    internal data class Attempt(val outcome: Outcome, val requested: Int = 0)
    private val running = AtomicBoolean(false)

    internal fun select(
        candidates: List<Candidate>, ownPackage: String, ownUid: Int,
        protected: Set<String>, active: Set<String>,
    ): List<String> = candidates.asSequence().filter {
        it.name != ownPackage && it.uid != ownUid && !it.system && it.name !in protected &&
            !CastReceiver.receiverPackage(it.name) && it.name !in active
    }.map { it.name }.distinct().toList()

    internal fun componentPackages(value: String?): Set<String> = value.orEmpty().split(':')
        .mapNotNull { ComponentName.unflattenFromString(it)?.packageName }.toSet()

    @Suppress("DEPRECATION")
    // Compiled unchanged in Lite, which still supports API 14.
    @android.annotation.SuppressLint("ObsoleteSdkInt")
    private fun networkProtected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return if (Build.VERSION.SDK_INT >= 21) cm.allNetworks.any {
            cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        } else cm.allNetworkInfo.orEmpty().any { it.type == 17 && it.isConnected } ||
            NetworkInterface.getNetworkInterfaces().toList().any {
                it.isUp && (it.name.startsWith("tun") || it.name.startsWith("ppp") || it.name.startsWith("ipsec"))
            }
    }

    @Suppress("DEPRECATION")
    private fun protectedPackages(context: Context): Set<String> {
        val pm = context.packageManager
        val protected = pm.queryIntentServices(Intent("android.net.VpnService"), 0)
            .mapNotNull { it.serviceInfo?.packageName }.toMutableSet()
        for (setting in listOf(Settings.Secure.DEFAULT_INPUT_METHOD,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "enabled_notification_listeners")) {
            protected.addAll(componentPackages(Settings.Secure.getString(context.contentResolver, setting)))
        }
        pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            ?.activityInfo?.packageName?.let(protected::add)
        return protected
    }

    // A visible or foreground process always wins over another cached process in the same app.
    // The phone launcher history and usage-stats events never participate.
    internal fun processRanks(processes: List<ActivityManager.RunningAppProcessInfo>, ownUid: Int,
                              visible: Set<String>): Map<String, Int> {
        val result = LinkedHashMap<String,Int>()
        for (p in processes) {
            if (p.pid <= 0 || p.uid == ownUid || p.uid < 0 || p.uid / 100000 != ownUid / 100000) continue
            for (pkg in p.pkgList.orEmpty()) {
                if (pkg in visible && p.importance < (result[pkg] ?: Int.MAX_VALUE)) result[pkg] = p.importance
            }
        }
        return result
    }

    internal fun cached(ranks: Map<String,Int>, allowed: Set<String>, api: Int): Set<String> =
        if (api >= 34) emptySet() else ranks.keys.filterTo(LinkedHashSet()) { it in allowed && ranks[it] in 400..499 }

    @Suppress("DEPRECATION")
    internal fun snapshot(context: Context, visible: Set<String>, eligible: Set<String>): Snapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val uid = context.applicationInfo.uid
        val processes = am.runningAppProcesses.orEmpty()
        val ranks = processRanks(processes, uid, visible)
        val cached = cached(ranks, eligible, Build.VERSION.SDK_INT)
        if (cached.isEmpty()) return Snapshot(ranks, emptySet())
        val safe = runCatching {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (audio.isMusicActive || networkProtected(context)) return@runCatching emptySet<String>()
            val pm = context.packageManager
            val protected = protectedPackages(context)
            val candidates = cached.mapNotNull { pkg ->
                val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
                if (info.packageName != pkg || info.uid == uid || !info.enabled ||
                    processes.none { it.uid == info.uid && it.importance in 400..499 && it.pkgList?.contains(pkg) == true } ||
                    processes.any { it.uid == info.uid && (it.importance !in 400..499 || it.pkgList.orEmpty().any { n -> n != pkg }) }
                ) return@mapNotNull null
                Candidate(pkg, info.uid, info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
            }
            select(candidates, context.packageName, uid, protected, emptySet()).toSet()
        }.getOrDefault(emptySet())
        return Snapshot(ranks, safe)
    }

    // This wider policy is used ONLY by the explicit legacy button. Never feed its
    // candidates into the task list, periodic refresh, single-card or Clear all actions.
    internal fun manualTargets(
        installed: List<Candidate>, processes: List<ActivityManager.RunningAppProcessInfo>,
        own: String, uid: Int, protected: Set<String>, includeUnreported: Boolean,
    ): List<String> {
        val blocked = HashSet<Int>()
        val owners = HashMap<Int, String>()
        val cached = HashSet<String>()
        val active = HashSet<String>()
        for (p in processes) {
            if (p.pid <= 0 || p.uid < 0 || p.uid / 100000 != uid / 100000) continue
            val names = p.pkgList.orEmpty()
            if (p.importance !in 400..499 || names.size != 1) {
                blocked.add(p.uid)
                active.addAll(names)
            } else cached.add(names.first())
        }
        for (item in installed) {
            val prior = owners.put(item.uid, item.name)
            if (prior != null && prior != item.name) blocked.add(item.uid)
        }
        return select(installed.filter {
            it.uid >= 0 && it.uid / 100000 == uid / 100000 && it.uid !in blocked &&
                it.name != "app.halotv.launcher" && it.name != "app.halotv.launcher.lite" &&
                (includeUnreported || it.name in cached)
        }, own, uid, protected, active)
    }

    /** Manual request, like the pre-task-panel control. Android can accept a request
     * even if no process was present. Report requests only. Never force stop. */
    @Suppress("DEPRECATION")
    internal fun tryClean(context: Context, includeUnreported: Boolean, active: () -> Boolean): Attempt {
        if (Build.VERSION.SDK_INT >= 34) return Attempt(Outcome.Unsupported)
        if (!active() || !running.compareAndSet(false, true)) return Attempt(Outcome.Busy)
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val pm = context.packageManager
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            // TV firmwares can play the actual key click through the music stream.
            if (audio.isMusicActive) android.os.SystemClock.sleep(420L)
            if (!active()) return Attempt(Outcome.Busy)
            if (audio.isMusicActive || networkProtected(context)) return Attempt(Outcome.Protected)
            val protected = protectedPackages(context)
            val apps = if (includeUnreported) {
                // Standard / Guard: some vendor builds return only the launcher PID.
                pm.getInstalledApplications(0)
            } else {
                // Lite's original command considers only observed cached processes.
                am.runningAppProcesses.orEmpty().asSequence().filter { it.importance in 400..499 }
                    .flatMap { it.pkgList.orEmpty().asSequence() }.distinct()
                    .mapNotNull { pkg -> runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() }.toList()
            }
            val excludedFlags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
            val candidates = apps.map { Candidate(it.packageName, it.uid, !it.enabled || it.flags and excludedFlags != 0) }
            val targets = manualTargets(candidates, am.runningAppProcesses.orEmpty(), context.packageName,
                context.applicationInfo.uid, protected, includeUnreported)
            var requested = 0
            var denied = false
            for (pkg in targets) {
                if (!active()) break
                if (audio.isMusicActive) {
                    if (requested == 0) return Attempt(Outcome.Protected)
                    break
                }
                if (runCatching { am.killBackgroundProcesses(pkg) }.isSuccess) requested++ else denied = true
            }
            return when {
                requested > 0 -> Attempt(Outcome.Sent, requested)
                denied -> Attempt(Outcome.Failed)
                else -> Attempt(Outcome.Empty)
            }
        } catch (_: Exception) {
            return Attempt(Outcome.Failed)
        } finally {
            running.set(false)
        }
    }

    /** Card-based actions never enumerate installed packages. Recheck eligibility and active audio
     * on the worker. A successful API call is a request, not proof that the process is gone. */
    @Suppress("DEPRECATION")
    internal fun request(context: Context, selected: Set<String>, active: () -> Boolean): Int {
        if (Build.VERSION.SDK_INT >= 34 || selected.isEmpty() || !active() || !running.compareAndSet(false,true)) return 0
        try {
            val safe = snapshot(context, selected, selected).safe
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            var requested = 0
            for (pkg in safe) {
                if (!active() || audio.isMusicActive) break
                val rank = processRanks(am.runningAppProcesses.orEmpty(),context.applicationInfo.uid,setOf(pkg))[pkg]
                if (rank in 400..499 && active() && runCatching { am.killBackgroundProcesses(pkg) }.isSuccess) requested++
            }
            return requested
        } finally { running.set(false) }
    }
}
