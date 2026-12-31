package app.orchard.tv.system

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import app.orchard.tv.feedback.GithubFeedback
import android.util.Log
import app.orchard.tv.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** A bounded, masked in-memory trail. Detailed logging is an opt-in, private session. */
object DiagLog {
    private const val TAG = "AerialDiag"
    private const val KEEP = 600
    private const val FILE_LIMIT = 1 shl 20

    private data class Entry(val wallTime: Long, val uptime: Long, val message: String) {
        fun formatted(): String = "${synchronized(stamp) { stamp.format(Date(wallTime)) }} +$uptime $message"
    }
    private val lines = ArrayDeque<Entry>()
    // Made on the first line written to the file, so a release build without diag has no thread.
    private val writer by lazy {
        ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(128),
            java.util.concurrent.ThreadFactory { Thread(it, "AerialDiag").apply { isDaemon = true } },
            ThreadPoolExecutor.DiscardPolicy())
    }
    private val stamp = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    @Volatile private var file: File? = null

    private const val WINDOW_MS = 60L * 60L * 1000L
    private const val EXPIRES = "diag_until"
    private val timer by lazy { Handler(Looper.getMainLooper()) }
    private var endSession: Runnable? = null
    @Volatile private var until = 0L
    @Volatile private var untilElapsed = 0L

    internal fun validFor(remaining: Long) = remaining in 1..WINDOW_MS
    private fun recording() = file != null && validFor(until - System.currentTimeMillis()) &&
        validFor(untilElapsed - SystemClock.elapsedRealtime())

    fun remainingMs(context: Context): Long =
        (prefs(context).getLong(EXPIRES, 0L) - System.currentTimeMillis()).coerceIn(0L, WINDOW_MS)

    fun enabled(context: Context): Boolean =
        validFor(prefs(context).getLong(EXPIRES, 0L) - System.currentTimeMillis()) &&
            (file == null || recording())

    @Synchronized fun setEnabled(context: Context, on: Boolean) {
        stop()
        prefs(context).edit().remove("diag").putLong(EXPIRES,
            if (on) System.currentTimeMillis() + WINDOW_MS else 0L).apply()
        if (on) init(context) else deleteFiles(context)
    }

    private fun stop() {
        endSession?.let { timer.removeCallbacks(it) }
        endSession = null
        file = null
        until = 0L
        untilElapsed = 0L
    }

    @Synchronized fun clear(context: Context) {
        synchronized(lines) {
            stop()
            lines.clear()
        }
        prefs(context).edit().remove("diag").putLong(EXPIRES, 0L).apply()
        deleteFiles(context)
    }

    // Only HaloTV's two former log names are eligible for migration cleanup.
    private fun removeLogs(dir: File?) {
        if (dir == null) return
        for (name in listOf("aerial-diag.log", "aerial-diag.old.log")) {
            runCatching { File(dir, name).delete() }
        }
    }

    private fun deleteFiles(context: Context) {
        val app = context.applicationContext
        writer.queue.clear()
        writer.execute {
            synchronized(fileLock) {
                removeLogs(File(app.filesDir, "diagnostics"))
                removeLogs(app.filesDir)
                removeLogs(runCatching { app.getExternalFilesDir(null) }.getOrNull())
            }
        }
    }

    /** Draw Home in software for diagnosis, bypassing the GPU. */
    fun softLayer(context: Context): Boolean = prefs(context).getBoolean("soft_layer", false)

    /**
     * Whether Home's large clock is drawn from a picture made on the CPU (issue #1658): by default
     * on a GPU with OpenGL ES 2 only, where the large digits came out jagged (ZTE W152D, Mali-450);
     * soft_clock over ADB says yes or no on any TV.
     */
    fun softClock(context: Context): Boolean = prefs(context).let { p ->
        if (p.contains("soft_clock")) p.getBoolean("soft_clock", false) else glesMajor(context) in 1..2
    }

    /**
     * Whether a moving wallpaper's frames are decoded in the app only, never copied off the screen
     * or read by the media server's retriever, when film_in_app is set over ADB; null to let the
     * TV's video decoder decide (issue #1759, see FilmFrames.inAppOnly).
     */
    fun filmInApp(context: Context): Boolean? = prefs(context).let { p ->
        if (p.contains("film_in_app")) p.getBoolean("film_in_app", false) else null
    }

    /** The OpenGL ES major version the device declares, 0 when unknown. */
    fun glesMajor(context: Context): Int =
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)
            ?.deviceConfigurationInfo?.reqGlEsVersion?.let { it shr 16 } ?: 0

    /**
     * An experiment for issue #654 (Redmi X50, MiTV-NSOP0, Novatek): the apps fading into the
     * screensaver each in a buffer of their own rather than with their alpha laid on every drawing.
     * Their frame and shadow are cut to the tile while they fade.
     */
    fun saverFadeOffscreen(context: Context): Boolean = prefs(context).getBoolean("saver_fade_offscreen", false)
    fun setOption(context: Context, key: String, on: Boolean) = prefs(context).edit().putBoolean(key, on).apply()
    fun clearOption(context: Context, key: String) = prefs(context).edit().remove(key).apply()
    private fun prefs(context: Context) = context.getSharedPreferences("system", Context.MODE_PRIVATE)

    @Synchronized fun init(context: Context) {
        // A service may be the first component started after boot. The handler is
        // idempotent and recording still requires an unexpired diagnostic session.
        catchCrashes()
        if (recording()) return
        val app = context.applicationContext
        val settings = prefs(app)
        if (!settings.contains(EXPIRES) && BuildConfig.DIAG) {
            settings.edit().putLong(EXPIRES, System.currentTimeMillis() + WINDOW_MS).apply()
        }
        if (settings.contains("diag")) {
            settings.edit().remove("diag").apply()
            deleteFiles(app)
        }
        val expiry = settings.getLong(EXPIRES, 0L)
        val remaining = expiry - System.currentTimeMillis()
        if (!validFor(remaining) || file != null) {
            if (expiry != 0L || file != null) setEnabled(app, false)
            return
        }
        until = expiry
        untilElapsed = SystemClock.elapsedRealtime() + remaining
        val f = File(File(app.filesDir, "diagnostics"), "aerial-diag.log")
        file = f
        endSession = Runnable {
            synchronized(this) { if (file === f) setEnabled(app, false) }
        }.also { timer.postDelayed(it, remaining) }
        i("private diagnostic session started")
    }

    fun detail(message: () -> String) {
        if (recording()) i(message())
    }

    private fun masked(raw: String): String {
        val text = raw.take(8192)
        // Ordinary focus and frame counters need no regex work on the UI thread.
        if (text.none { it == ':' || it == '=' || it == '/' || it == '.' || it == '@' }) return text
        return GithubFeedback.sanitize(text)
    }

    fun i(message: String) {
        val safe = masked(message)
        if (BuildConfig.DIAG) Log.i(TAG, safe)
        synchronized(lines) {
            val entry = Entry(System.currentTimeMillis(), SystemClock.uptimeMillis(), safe)
            lines.addLast(entry)
            while (lines.size > KEEP) lines.removeFirst()
            val f = file ?: return
            if (!recording()) return
            writer.execute { if (file === f) runCatching { append(f, entry.formatted()) } }
        }
    }

    private val fileLock = Any()
    private fun append(f: File, message: String) = synchronized(fileLock) {
        if (file !== f || !recording()) return@synchronized
        f.parentFile?.mkdirs()
        val bytes = (message.takeLast(FILE_LIMIT / 4 - 1) + "\n").toByteArray(Charsets.UTF_8)
        val rotate = f.length() + bytes.size > FILE_LIMIT
        if (rotate && !f.renameTo(File(f.parentFile, "aerial-diag.old.log"))) {
            // Some filesystems refuse replacement. Keep the old log and restart the active file.
            f.writeBytes(bytes)
        } else {
            f.appendBytes(bytes)
        }
    }

    fun e(message: String, error: Throwable) = i("$message: ${Log.getStackTraceString(error)}")

    /** Logs whatever kills the process before it goes. */
    @Synchronized fun catchCrashes() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Crashes) return
        Thread.setDefaultUncaughtExceptionHandler(Crashes(previous))
    }

    private class Crashes(val previous: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            runCatching {
                val f = file.takeIf { recording() }
                if (f == null && !BuildConfig.DIAG) return@runCatching
                val line = "${synchronized(stamp) { stamp.format(Date()) }} crash on ${t.name}: ${Log.getStackTraceString(e)}"
                val safe = masked(line)
                if (BuildConfig.DIAG) Log.e(TAG, safe)
                if (f != null) append(f, safe)
            }
            previous?.uncaughtException(t, e)
        }
    }

    fun device(): String =
        "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}, ${Build.HARDWARE}, ${Build.BOARD}), " +
            "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.FINGERPRINT}, " +
            "Aerial ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    /** The last [n] lines, oldest first. */
    fun recent(n: Int): List<String> = synchronized(lines) { lines.toList().takeLast(n) }.map { it.formatted() }

    fun dump(writer: PrintWriter) {
        writer.println("Aerial log (${device()}):")
        // A bounded tail for an explicit Android service dump, never a public file or web route.
        val f = file
        if (f != null && recording()) runCatching {
            java.io.RandomAccessFile(f, "r").use { input ->
                val size = input.length().coerceAtMost(32L * 1024).toInt()
                val bytes = ByteArray(size)
                input.seek(input.length() - size)
                input.readFully(bytes)
                if (file === f && recording()) writer.println(masked(String(bytes, Charsets.UTF_8).takeLast(8192)))
            }
        }
        recent(KEEP).forEach { writer.println("  $it") }
    }
}
