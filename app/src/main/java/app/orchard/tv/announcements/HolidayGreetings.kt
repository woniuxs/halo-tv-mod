package app.orchard.tv.announcements

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Optional, separate from text notices. Times use the same strict UTC format as the feed. */
internal data class Holiday(
    val id: String, val start: Long, val end: Long, val file: String, val digest: String, val sound: Boolean
) {
    val receipt get() = "holidaySeen:$id"
    val progress get() = "holidayPlays:$id"
    fun live(now: Long) = now in start until end
    companion object {
        const val PLAYS = 3
        const val DAY = 86_400_000L
        const val LIMIT = 10 * 1024 * 1024
        fun read(text: String, small: Boolean): Holiday? = runCatching {
            val root = JSONObject(text)
            if (root.opt("enabled") != true || root.optInt("schema") != 1) return null
            // Only manual-play clients understand holidayGift. Never fall back
            // to a legacy campaign when the manual entry was withdrawn.
            val item = root.optJSONObject(if (root.has("holidayGift")) "holidayGift" else "holiday") ?: return null
            if (item.opt("enabled") != true) return null
            val id = item.getString("id")
            require(id.matches(Regex("[a-zA-Z0-9_-]{1,64}")))
            val start = AnnouncementFeed.date(item, "startsAt", 0)
            val end = AnnouncementFeed.date(item, "endsAt", 0)
            require(start > 0 && end - start in 1..7 * DAY)
            val asset = if (small) item.getJSONObject("small")
                else item.optJSONObject("standard") ?: item.getJSONObject("small")
            val file = asset.getString("file")
            require(file.matches(Regex("[a-zA-Z0-9_-]{1,100}[.]mp4")))
            val digest = asset.getString("sha256")
            require(digest.matches(Regex("[a-f0-9]{64}")))
            Holiday(id, start, end, file, digest, item.opt("sound") == true)
        }.getOrNull()

        /** Stream to a private staging file. Never trust Content-Length as the limit. */
        fun verify(input: InputStream, output: OutputStream?, expected: String, valid: () -> Boolean): Boolean {
            val sha = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(32768)
            var size = 0
            while (valid()) {
                val n = input.read(buffer)
                if (n < 0) {
                    val hex = "0123456789abcdef"
                    return size > 0 && sha.digest().joinToString("") {
                        "" + hex[it.toInt() shr 4 and 15] + hex[it.toInt() and 15]
                    } == expected
                }
                if (n <= 0 || n > LIMIT - size) return false
                sha.update(buffer, 0, n)
                output?.write(buffer, 0, n)
                size += n
            }
            return false
        }
    }
}

/** Main-thread scheduling. One short-lived worker owns both files; no service or periodic poll. */
internal object HolidayGreetings {
    private val handler = Handler(Looper.getMainLooper())
    private var prefs: SharedPreferences? = null
    private lateinit var application: Context
    private var lite = false
    private var feed = ""
    private var event: Holiday? = null
    private var ready: File? = null
    private var busy = false
    private var retryAfter = 0L
    @Volatile private var revision = 0
    private val listeners = mutableSetOf<() -> Unit>()
    private val boundary = Runnable { update() }

    fun init(context: Context, low: Boolean, p: SharedPreferences) {
        application = context
        lite = low
        prefs = p
        refresh(p.getString("feed", "").orEmpty())
    }

    // Preserve the former delivery default. The gift never plays on its own.
    private const val ENABLED = "holidayEnabled"
    fun enabled() = prefs?.getBoolean(ENABLED, true) ?: true

    fun setEnabled(value: Boolean) {
        val p = prefs ?: return
        if (enabled() == value) return
        p.edit().putBoolean(ENABLED, value).apply()
        revision++ // Stop an in-flight copy before it can publish a file.
        event = null
        ready = null
        retryAfter = 0L
        notifyPlayers()
        refresh(feed)
    }

    fun refresh(text: String) {
        if (prefs == null) return
        // Do not parse or create files for regular feeds without a holiday.
        if (enabled() && feed == text && event != null) { update(); return }
        feed = text
        val next = if (enabled() && text.contains("\"holiday")) {
            val small = lite || runCatching {
                val am = application.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                am.memoryClass <= 128 || Build.VERSION.SDK_INT < 19 || am.isLowRamDevice
            }.getOrDefault(true)
            Holiday.read(text, small)
        } else null
        if (event != next) {
            revision++
            event = next
            ready = null
            retryAfter = 0L
            notifyPlayers()
        }
        update()
    }

    fun observe(callback: () -> Unit) {
        listeners.add(callback)
        update()
        callback()
    }
    fun detach(callback: () -> Unit) { listeners.remove(callback) }
    private fun notifyPlayers() = listeners.toList().forEach { it() }

    // The old terminal receipt remains authoritative on upgrade. Partial views are
    // stored separately, per campaign, and survive a reboot, opt-out or a file change.
    private fun exhausted(e: Holiday) = prefs?.contains(e.receipt) != false
    fun allowed(e: Holiday) = enabled() && event == e && !exhausted(e) && e.live(System.currentTimeMillis())

    fun current(): Pair<Holiday, File>? {
        val e = event ?: return null
        val f = ready ?: return null
        return if (allowed(e)) e to f else null
    }

    fun completed(e: Holiday) {
        val p = prefs ?: return
        if (!allowed(e) || ready == null) return
        val count = p.getInt(e.progress, 0).coerceIn(0, Holiday.PLAYS - 1) + 1
        val edit = p.edit()
        if (count == Holiday.PLAYS) edit.putLong(e.receipt, e.end).remove(e.progress)
        else edit.putInt(e.progress, count).putLong("holidayUntil:" + e.id, e.end)
        val cutoff = System.currentTimeMillis() - 365 * Holiday.DAY
        p.all.forEach { (key, value) ->
            if (value is Long && value < cutoff) {
                if (key.startsWith("holidaySeen:")) edit.remove(key)
                if (key.startsWith("holidayUntil:")) {
                    edit.remove(key).remove("holidayPlays:" + key.substringAfter(':'))
                }
            }
        }
        if (count == Holiday.PLAYS) edit.remove("holidayUntil:" + e.id)
        edit.apply()
        update()
    }

    fun cacheMissing(e: Holiday) {
        if (event != e) return
        ready = null
        retryAfter = 0L
        notifyPlayers()
        update()
    }

    fun update() {
        val p = prefs ?: return
        val e = event
        val now = System.currentTimeMillis()
        handler.removeCallbacks(boundary)
        if (!enabled() || e == null || now >= e.end || exhausted(e)) {
            if (ready != null) { ready = null; notifyPlayers() }
            if (p.getBoolean("holidayFiles", false)) work(null)
            return
        }
        // Prefetch as soon as the next valid campaign is received. One timer
        // handles start, expiry and the next retry, including clock corrections.
        val wake = if (now < e.start) e.start else e.end
        val delay = (wake - now).coerceIn(1L, Holiday.DAY)
        val wait = retryAfter - SystemClock.elapsedRealtime()
        handler.postDelayed(boundary, if (ready == null && wait > 0) minOf(delay, wait) else delay)
        if (ready != null) notifyPlayers()
        else if (!busy && wait <= 0) work(e)
    }

    private fun work(target: Holiday?) {
        if (busy) return
        busy = true
        val token = revision
        val context = application
        if (target != null) prefs?.edit()?.putBoolean("holidayFiles", true)?.apply()
        Thread({
            var removed = false
            val file = runCatching {
                val dir = File(context.cacheDir, "holiday")
                val video = File(dir, "greeting.mp4")
                val part = File(dir, "incoming.part")
                val noPart = !part.exists() || part.delete()
                if (target == null) {
                    removed = (!video.exists() || video.delete()) && noPart
                    null
                }
                else {
                    val start = SystemClock.elapsedRealtime()
                    val valid = { token == revision && SystemClock.elapsedRealtime() - start < 60_000 &&
                        System.currentTimeMillis() < target.end }
                    if (video.isFile && video.inputStream().use { Holiday.verify(it, null, target.digest, valid) }) video
                    else {
                        video.delete()
                        check(valid())
                        check(dir.isDirectory || dir.mkdirs())
                        try {
                            download(target, part, valid)
                            check(valid() && part.renameTo(video))
                            video
                        } finally { part.delete() }
                    }
                }
            }.getOrNull()
            handler.post {
                busy = false
                if (token == revision) {
                    if (target == null) {
                        if (removed) prefs?.edit()?.remove("holidayFiles")?.apply()
                        else handler.postDelayed(boundary, 60_000)
                    }
                    else {
                        ready = file
                        retryAfter = if (file == null) SystemClock.elapsedRealtime() + 30 * 60_000 else 0
                        update()
                    }
                }
                if (token != revision) update()
            }
        }, "Halo-Holiday").start()
    }

    private fun download(e: Holiday, part: File, valid: () -> Boolean) {
        val address = "https://halo-tv.pages.dev/holidays/" + e.file
        val connection = app.orchard.tv.system.CompatibleHttp.open(address)
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 6000
            connection.readTimeout = 8000
            connection.setRequestProperty("User-Agent", "HaloTV-Holiday/1")
            connection.setRequestProperty("Accept-Encoding", "identity")
            check(connection.responseCode == 200 && connection.contentLength <= Holiday.LIMIT)
            connection.inputStream.use { input ->
                part.outputStream().use { check(Holiday.verify(input, it, e.digest, valid)) }
            }
        } finally { connection.disconnect() }
    }
}
