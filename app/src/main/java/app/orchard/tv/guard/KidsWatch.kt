package app.orchard.tv.guard

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import app.orchard.tv.MainActivity
import app.orchard.tv.R
import app.orchard.tv.apps.AppCatalog
import app.orchard.tv.dream.AerialDream
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.ElderReminderClock
import app.orchard.tv.ui.home.QuizVoice
import app.orchard.tv.settings.KidsLock
import app.orchard.tv.settings.KidsTime
import app.orchard.tv.settings.Restricted
import app.orchard.tv.settings.RestClock
import app.orchard.tv.settings.RestrictedKind
import app.orchard.tv.system.DiagLog
import app.orchard.tv.system.SystemProbe
import app.orchard.tv.system.BootOpen

/**
 * Kids and Elders mode while the TV is on, wherever it is (Restricted): counts the time spent in
 * apps and inputs (elders also count the visible desktop), starts breaks, warns 5 and 1 minutes
 * before a lock, and brings Aerial back over whatever is in front once locked.
 *
 * Other apps are kept away by Home Guard as their windows come up (HomeGuardService). Without it,
 * where usage stats may be read, the app in front is looked at every few seconds instead; without
 * either, only Home itself is limited and the time is counted from Aerial's own pauses.
 *
 * Runs in Aerial's process on the main thread, started by Home and by Home Guard, whichever comes first.
 */
object KidsWatch {
    private const val TICK_MS = 10_000L

    /** Check for missed window events only while filtering external apps. */
    private const val USAGE_TICK_MS = 2_000L

    private val handler = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var lastTickAt = 0L
    private var previousKind = Restricted.kind
    private var previouslyWatching = false
    private val delivery = KidsDelivery()
    private var frontScope = 0
    private var leftHomeAt = System.currentTimeMillis()
    private var answeredLaunch: UsageFront.Front? = null
    private var lastLock: KidsLock? = null
    private var lastDeliveryLog = ""
    // On first reconciliation cancel a reminder left behind by a previous process.
    private var reminderPosted = true
    @Volatile private var diagnostic = "not_started"

    private var idleMs = 0L

    /** The last warning's step (5 or 1 minutes), so each is said once; 0 when none is due. */
    private var warningRetryAt = 0L
    private var warnedStep = 0
    private var homeMinuteShown = false
    private lateinit var elderClock: app.orchard.tv.settings.ElderReminderClock
    private var broughtBackAt = Long.MIN_VALUE / 2

    var saverShowing = false
        set(value) { if (field != value) { field = value; poke() } }

    /** Home time never reduces the child allowance. */
    var homeInFront = false
        set(value) {
            if (field == value) return
            field = value
            if (value) delivery.home() else leftHomeAt = System.currentTimeMillis()
            answeredLaunch = null
            frontScope++
            usageFront = null
            nextFrontCheck = 0
            poke()
        }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                frontScope++
                usageFront = null
                nextFrontCheck = 0
                delivery.suspended()
                answeredLaunch = null
                if (Restricted.startupKind != null) BootOpen.noteScreenOff(context)
            } else if (intent.action == Intent.ACTION_SCREEN_ON) {
                leftHomeAt = System.currentTimeMillis()
            }
            poke()
        }
    }

    private val loop = Runnable { tickAndPlan() }

    fun start(context: Context) {
        if (app == null) {
            app = context.applicationContext
            AerialSettings.init(context)
            Restricted.init(context)
            elderClock = ElderReminderClock(context.getSharedPreferences("elder_reminder_clock", Context.MODE_PRIVATE))
            val screen = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
            ContextCompat.registerReceiver(app!!, screenOff, screen, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        poke()
    }

    /** The mode or its rules changed: look again now, and keep looking while it is on. */
    fun poke() {
        if (app == null) return
        handler.removeCallbacks(loop)
        handler.post(loop)
    }

    private fun tickAndPlan() {
        if (app == null) return
        tick()
        handler.removeCallbacks(loop)
        if (!Restricted.enabled) {
            lastTickAt = 0L
            previouslyWatching = false
            return
        }
        val lock = Restricted.lock
        val until = when (lock) {
            // A finite break may end between ticks. Quizzes have no timed expiry.
            is KidsLock.Break -> lock.untilMs.takeUnless { it == Long.MAX_VALUE }?.minus(System.currentTimeMillis())
            null -> when {
                !previouslyWatching -> null
                Restricted.kind == RestrictedKind.Elders -> elderClock.remaining(Restricted.elderReminderMinutes)
                else -> Restricted.untilLockMs(System.currentTimeMillis())
            }
            else -> null
        }
        val cadence = when {
            lock != null && !homeInFront && delivery.state != "screen_off" -> delivery.nextCheck(SystemClock.elapsedRealtime())
            watchesUsage() -> USAGE_TICK_MS
            else -> TICK_MS
        }
        handler.postDelayed(loop, RestClock.nextDelay(cadence, until))
    }

    private fun tick() {
        val ctx = app ?: return
        val now = System.currentTimeMillis()
        val at = SystemClock.elapsedRealtime()
        val since = if (lastTickAt == 0L) 0L else (at - lastTickAt).coerceAtLeast(0L)
        lastTickAt = at
        val interactive = ctx.getSystemService<PowerManager>()?.isInteractive != false
        val external = Restricted.active && interactive && !homeInFront && !AerialDream.showing &&
            Restricted.lock == null
        val window = if (external) HomeGuardService.kidsForegroundActivity() else null
        if (external && (window == null || watchesUsage())) sampleUsage(ctx, now)
        val fresh = SystemClock.elapsedRealtime() - usageSampleAt in 0L..6_000L
        val front = if (external) window ?: usageFront?.takeIf { fresh } else null
        val elder = Restricted.kind == RestrictedKind.Elders
        val watching = if (elder) Restricted.active && interactive && !AerialDream.showing &&
            !saverShowing && (homeInFront || external && !settingsOrDream(ctx, front))
        else external && !settingsOrDream(ctx, front)
        val confirmedWatching = watching && front != null && !front.closed &&
            front.pkg != ctx.packageName && !HomeGuardService.isStockHome(front.pkg) &&
            AppCatalog.homeRole(front.pkg) != true &&
            (front.pkg in Restricted.allowedPackages || front.pkg in Restricted.sourcePlayers ||
                AppCatalog.loaded.any { it.packageName == front.pkg })
        if (previousKind != Restricted.kind) {
            previousKind = Restricted.kind
            previouslyWatching = false
            idleMs = 0L
        }
        val watchedMs = if (Restricted.active) watchedSinceLastTick(previouslyWatching, since, 2 * TICK_MS) else 0L
        previouslyWatching = watching
        if (elder && Restricted.active && elderClock.advance(Restricted.elderReminderMinutes, if (watching) watchedMs else 0L, now)) {
            warn(ctx, ctx.getString(R.string.elder_rest_message))
            QuizVoice(ctx).rest()
        }
        if (watching || watchedMs > 0L) {
            idleMs = 0
        } else {
            idleMs += since
        }
        if (Restricted.enabled) Restricted.count(watchedMs, idleMs, now)

        val lock = Restricted.lockNow(now)
        if (lock != lastLock) {
            Restricted.quizReturn.clear()
            if (lastLock == null && Restricted.kidsActive && confirmedWatching &&
                (lock as? KidsLock.Break)?.untilMs == Long.MAX_VALUE) {
                Restricted.quizReturn.remember(front?.pkg, Restricted.rules, Restricted.allowed, Restricted.allowedPackages)
            }
            val details = if (lock == null) unlockedBy(now) else ""
            DiagLog.i("kids: lock=${lockName(lock)}$details")
            delivery.clear()
            cancelReminder(ctx)
            lastLock = lock
        }
        // Commit the lock before bringing Home forward so the resumed activity shows it immediately.
        Restricted.lock = lock
        if (lock != null) previouslyWatching = false
        val quiz = (lock as? KidsLock.Break)?.untilMs == Long.MAX_VALUE
        val binding = HomeGuardService.kidsBinding()
        when {
            lock == null -> Unit
            homeInFront -> {
                delivery.home()
                cancelReminder(ctx)
            }
            !interactive || AerialDream.showing || !GuardForegroundRecovery.canShowHome(ctx) -> delivery.suspended()
            else -> {
                val canDrawOverlays = Build.VERSION.SDK_INT >= 23 &&
                    runCatching { Settings.canDrawOverlays(ctx) }.getOrDefault(false)
                val launchAllowed = binding != 0 || canDrawOverlays || Build.VERSION.SDK_INT < 29
                delivery.attempt(at, KidsDelivery.Access(binding, launchAllowed),
                    launch = {
                        HomeGuardService.requestKidsHome() ?: runCatching {
                            ctx.startActivity(MainActivity.bringBackIntent(ctx))
                            "activity_requested"
                        }.getOrElse { "activity_${it.javaClass.simpleName}" }
                    },
                    remind = { remindToReturn(ctx, quiz) },
                )
            }
        }
        val dueIn = if (lock == null && watching) Restricted.untilLockMs(now) else null
        diagnostic = "active=${Restricted.active} watching=${watching && lock == null} due_in_ms=${dueIn ?: "none"} " +
            "lock=${lockName(lock)} quiz_due=$quiz guard_bound=${binding != 0} route=${delivery.state}"
        if (lock != null && delivery.state != lastDeliveryLog) DiagLog.i("kids: $diagnostic")
        lastDeliveryLog = delivery.state
        if (confirmedWatching && watchedMs > 0 && lock == null) warnIfDue(ctx, now)
        else if (lock != null || !Restricted.active) warnedStep = 0
        // Home pauses viewing. Preview a pending break once without consuming
        // the separate warning delivered while a child is watching an app.
        if (lock != null || !Restricted.active || !homeInFront) homeMinuteShown = false
        else if (interactive && !homeMinuteShown && Restricted.kind == RestrictedKind.Kids) {
            val usage = Restricted.usage
            val left = KidsTime.sessionLimitMs(Restricted.rules,usage) - usage.continuousMs
            if (left in 1L..60_000L && usage.allowUntil <= now && Restricted.untilLockMs(now) == left) {
                homeMinuteShown = warn(ctx,ctx.getString(R.string.kids_warn_break,1))
            }
        }
        if (external && !HomeGuardService.isRunning) sampleUsage(ctx, now)
    }

    private const val REMINDER_CHANNEL = "kids_viewing_reminders"
    private const val REMINDER_ID = 0x484B

    private fun remindToReturn(ctx: Context, quiz: Boolean): String {
        val text = ctx.getString(if (quiz) R.string.kids_quiz_due_hint else R.string.kids_limit_due_hint)
        val posted = runCatching {
            val manager = ctx.getSystemService<NotificationManager>() ?: return@runCatching false
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return@runCatching false
            if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return@runCatching false
            if (Build.VERSION.SDK_INT >= 26) {
                if (manager.getNotificationChannel(REMINDER_CHANNEL) == null) {
                    manager.createNotificationChannel(NotificationChannel(REMINDER_CHANNEL,
                        ctx.getString(R.string.kids_reminder_channel), NotificationManager.IMPORTANCE_HIGH))
                }
                if (manager.getNotificationChannel(REMINDER_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
                    return@runCatching false
                }
            }
            val pending = PendingIntent.getActivity(ctx, REMINDER_ID, MainActivity.bringBackIntent(ctx),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notice = NotificationCompat.Builder(ctx, REMINDER_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(ctx.getString(R.string.kids_reminder_channel))
                .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH).setContentIntent(pending).setAutoCancel(true).build()
            manager.notify(REMINDER_ID, notice)
            true
        }.getOrDefault(false)
        if (posted) {
            reminderPosted = true
            return "notification_posted"
        }
        return runCatching {
            Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
            "toast_requested"
        }.getOrElse { "reminder_unavailable" }
    }

    private fun cancelReminder(ctx: Context) {
        if (!reminderPosted) return
        reminderPosted = false
        runCatching { ctx.getSystemService<NotificationManager>()?.cancel(REMINDER_ID) }
    }

    private fun warnIfDue(ctx: Context, now: Long) {
        val until = Restricted.untilLockMs(now)
        val step = when {
            until == null || until > 5 * 60_000L -> 0
            until > 60_000L -> 5
            else -> 1
        }
        if (step != 0 && (warnedStep == 0 || step < warnedStep)) {
            val minutes = ((until!! + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            val rules = Restricted.rules
            val usage = Restricted.usage
            val sessionLimit = KidsTime.sessionLimitMs(rules, usage)
            val toBreak = sessionLimit > 0L && usage.allowUntil <= now && sessionLimit - usage.continuousMs == until
            val elapsed = SystemClock.elapsedRealtime()
            if (elapsed < warningRetryAt) return
            if (!warn(ctx, ctx.getString(if (toBreak) R.string.kids_warn_break else R.string.kids_warn, minutes))) {
                warningRetryAt = elapsed + 30_000L
                return
            }
            warningRetryAt = 0
        }
        warnedStep = step
    }

    private fun warn(ctx: Context, text: String): Boolean {
        DiagLog.i("kids: warning \"$text\"")
        return when {
            homeInFront -> { Restricted.warning = text to SystemClock.uptimeMillis(); true }
            HomeGuardService.showBanner(text) -> true
            else -> runCatching { Toast.makeText(ctx, text, Toast.LENGTH_LONG).show() }.isSuccess
        }
    }

    private fun bringBack(ctx: Context, why: String) {
        val now = SystemClock.uptimeMillis()
        if (now - broughtBackAt < 3_000) return
        broughtBackAt = now
        DiagLog.i("kids: bringing Aerial back, $why")
        if (HomeGuardService.bringAerialBack()) return
        runCatching { ctx.startActivity(MainActivity.bringBackIntent(ctx)) }
            .onFailure { DiagLog.i("kids: could not bring Aerial back: $it") }
    }

    private val appCache = HashMap<String, Boolean>()

    /**
     * Whether the mode keeps [pkg] off the screen: once locked every app, else whatever is not
     * allowed, when it is an app (it has a launcher entry), the TV's settings or an input's player.
     * Dialogs, keyboards, permission prompts and the system's own windows go through.
     */
    fun keepsAway(ctx: Context, pkg: String): Boolean {
        if (!Restricted.active || pkg == ctx.packageName) return false
        if (Restricted.lock == null && (!Restricted.blockOthers || pkg in Restricted.allowedPackages)) return false
        if (pkg == keyboard(ctx)) return false
        return pkg in Restricted.sourcePlayers || AppCatalog.loaded.any { it.packageName == pkg && it.source == null } ||
            SystemProbe.isSettingsApp(ctx, pkg) || appCache.getOrPut(pkg) {
            val pm = ctx.packageManager
            runCatching { pm.getLeanbackLaunchIntentForPackage(pkg) != null || pm.getLaunchIntentForPackage(pkg) != null }.getOrDefault(false)
        }
    }

    private fun keyboard(ctx: Context): String? =
        runCatching { Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) }.getOrNull()
            ?.substringBefore('/')

    /** Home Guard said it kept [pkg] away: Home names it. */
    fun noteKeptAway(ctx: Context, pkg: String) {
        val label = runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
        DiagLog.i("kids: kept $pkg away")
        // Locked, the lock screen says why; naming the app would only add to it.
        if (Restricted.lock == null) Restricted.blocked = label to SystemClock.uptimeMillis()
    }

    /** Some TV shortcut keys launch an app without sending an accessibility window event. */
    private fun watchesUsage(): Boolean =
        Restricted.active && Restricted.blockOthers && Restricted.lock == null && !homeInFront && !AerialDream.showing &&
            app?.let { it.getSystemService<PowerManager>()?.isInteractive != false && HomeGuardService.usageStatsAllowed(it) } == true

    private var lastRolePackage: String? = null
    private var lastRoleSettings = false
    private var usageFront: UsageFront.Front? = null
    private var usageSampleAt = 0L
    private var nextFrontCheck = 0L
    private var samplingFront = false
    private val frontWorker by lazy {
        java.util.concurrent.ThreadPoolExecutor(0, 1, 30L, java.util.concurrent.TimeUnit.SECONDS,
            java.util.concurrent.LinkedBlockingQueue<Runnable>()) { job -> Thread(job, "Halo-kids-foreground").apply { isDaemon = true } }
    }

    /** Usage-event scans can involve disk and binder I/O. */
    private fun sampleUsage(ctx: Context, now: Long) {
        val elapsed = SystemClock.elapsedRealtime()
        if (samplingFront || elapsed < nextFrontCheck) return
        nextFrontCheck = elapsed + 2_000L
        samplingFront = true
        val scope = frontScope
        frontWorker.execute {
            val allowed = HomeGuardService.usageStatsAllowed(ctx)
            val observed = if (allowed) UsageFront.read(ctx, now, 60_000L) else null
            handler.post {
                samplingFront = false
                if (scope != frontScope) {
                    if (watchesUsage()) sampleUsage(ctx, System.currentTimeMillis())
                    return@post
                }
                if (!allowed || !Restricted.active || homeInFront) { usageFront = null; return@post }
                usageSampleAt = elapsed
                usageFront = observed
                if (SystemClock.elapsedRealtime() - elapsed > 6_000L) return@post
                if (observed == null || observed == answeredLaunch || !watchesUsage()) return@post
                val window = HomeGuardService.kidsForegroundActivity()
                val pkg = observed.pkg
                if (!UsageFront.confirmsLaunch(observed, window, leftHomeAt, System.currentTimeMillis()) ||
                    HomeGuardService.isStockHome(pkg) || AppCatalog.homeRole(pkg) == true ||
                    HomeGuardService.isInputSwitcher(pkg)) return@post
                // With a bound guard, back up its normal handler only for a real application
                // tile. Never treat vendor dialogs or a transient settings panel as that tile.
                if (HomeGuardService.isRunning && (settingsOrDream(ctx, observed) ||
                    AppCatalog.loaded.none { it.packageName == pkg && it.source == null && it.shortcut == null })) return@post
                if (keepsAway(ctx, pkg)) {
                    answeredLaunch = observed
                    noteKeptAway(ctx, pkg)
                    bringBack(ctx, "restricted foreground (usage stats)")
                }
            }
        }
    }

    private fun settingsOrDream(ctx: Context, front: UsageFront.Front?): Boolean {
        if (front == null || front.closed) return false
        if (front.pkg != lastRolePackage) {
            lastRolePackage = front.pkg
            lastRoleSettings = SystemProbe.isKnownSettingsPackage(front.pkg) ||
                (AppCatalog.settingsRole(front.pkg) ?: SystemProbe.isSettingsApp(ctx, front.pkg))
        }
        return lastRoleSettings || front.pkg == "com.android.permissioncontroller" || front.pkg == "com.google.android.permissioncontroller" ||
            front.cls == "android.service.dreams.DreamActivity" ||
            front.pkg == "com.android.systemui" && front.cls.endsWith("Somnambulator")
    }

    // Near a scheduled break, scan the history once on the worker. At the deadline only the
    // events since that snapshot need replaying. A clock jump or lifecycle change invalidates it.
    /** Spelled out: R8 renames the classes. */
    private fun lockName(lock: KidsLock?) = when (lock) {
        is KidsLock.Break -> "break"; KidsLock.QuizLimit -> "quiz limit"
        KidsLock.DayUsed -> "day used"; KidsLock.Late -> "late"; null -> "unlocked"
    }

    /** Why a lock went: a parent's allowance or the mode left with the PIN look alike otherwise (issue #1724). */
    private fun unlockedBy(now: Long): String = when {
        !Restricted.active -> " (mode left)"
        Restricted.usage.allowUntil > now -> " (allowed for ${(Restricted.usage.allowUntil - now + 59_999) / 60_000} min)"
        else -> ""
    }

    /** What the lock says, for the diagnostics. */
    fun diagnosticState(): String {
        val r = Restricted
        if (!r.enabled) return "Kids mode off"
        val lock = lockName(r.lock)
        return "Kids mode ${r.kind.key} active=${r.active} allowed=${r.allowed.size} block=${r.blockOthers} rules=${r.rules} " +
            "used=${r.usage.usedMs / 60_000} min continuous=${r.usage.continuousMs / 60_000} min lock=$lock; $diagnostic"
    }
}
