package app.orchard.tv.system

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.annotation.RequiresApi

/**
 * How long Home's last frames took, for the diagnostics report: a report that says "it stutters"
 * then comes with numbers from the reporter's own TV. Android 7+ (FrameMetrics); the system hands
 * over each frame's times after it is drawn, on a thread of its own. Nothing runs while nothing is
 * drawn, so it costs nothing when Home is still.
 */
object FrameStats {
    private const val KEEP = 600
    private const val SKIP_START_MS = 5_000L
    private val total = LongArray(KEEP)
    private var count = 0L
    private var refreshHz = 60f
    private var thread: HandlerThread? = null

    fun attach(window: Window): (() -> Unit)? {
        if (Build.VERSION.SDK_INT < 24) return null
        // Broken or missing firmware instrumentation must not prevent Home from opening.
        return runCatching { listen(window) }.getOrNull()
    }

    @RequiresApi(24)
    private fun listen(window: Window): () -> Unit {
        val t = thread ?: HandlerThread("AerialFrames").also { it.start(); thread = it }
        val from = SystemClock.uptimeMillis() + SKIP_START_MS
        var nextRateRead = from
        val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
            // Home's first seconds are its start (up to a second a frame on TCL MT5879), not the
            // TV's pace while it is used; the start has its own lines in DiagLog.
            val now = SystemClock.uptimeMillis()
            if (now < from || metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) {
                return@OnFrameMetricsAvailableListener
            }
            val ns = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            if (ns <= 0L) return@OnFrameMetricsAvailableListener
            // Sample once per second of activity, outside the frame ring lock.
            val rate = if (now >= nextRateRead) {
                nextRateRead = now + 1_000L
                runCatching { window.peekDecorView()?.display?.refreshRate }.getOrNull()
            } else null
            synchronized(this) {
                if (rate != null && rate.isFinite() && rate > 0f) refreshHz = rate
                total[(count % KEEP).toInt()] = ns
                count++
            }
        }
        window.addOnFrameMetricsAvailableListener(listener, Handler(t.looper))
        return { runCatching { window.removeOnFrameMetricsAvailableListener(listener) } }
    }

    /** One line: how many frames, the median, 90th and 99th percentiles and the slowest of the last [KEEP]. */
    fun summary(): String {
        if (Build.VERSION.SDK_INT < 24) return "not measured before Android 7"
        val (n, hz, sorted) = synchronized(this) {
            val n = minOf(count, KEEP.toLong()).toInt()
            Quad(n, refreshHz, total.copyOf(n))
        }
        if (n == 0) return "no frames yet"
        sorted.sort()
        fun ms(p: Double) = "%.1f".format(sorted[((n - 1) * p).toInt()] / 1e6)
        val budgetNs = (1_000_000_000f / hz).toLong()
        val over = sorted.count { it > budgetNs }
        return "last $n frames at ${"%.0f".format(hz)} Hz: median ${ms(0.5)} ms, p90 ${ms(0.9)} ms, " +
            "p99 ${ms(0.99)} ms, slowest ${ms(1.0)} ms; over ${"%.1f".format(1_000.0 / hz)} ms budget: $over/$n"
    }

    private data class Quad(val n: Int, val hz: Float, val sorted: LongArray)
}
