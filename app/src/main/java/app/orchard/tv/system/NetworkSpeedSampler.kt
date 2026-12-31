package app.orchard.tv.system

import android.net.TrafficStats
import android.os.SystemClock
import java.util.Locale
import kotlin.math.roundToLong

internal data class NetworkSpeed(val uploadBytesPerSecond: Long, val downloadBytesPerSecond: Long) {
    fun compactLabel(locale: Locale = Locale.getDefault()): String =
        "↑${StatusMetricFormat.rate(uploadBytesPerSecond, locale)}  ↓${StatusMetricFormat.rate(downloadBytesPerSecond, locale)}"
}

internal object StatusMetricFormat {
    private val units = listOf("B", "K", "M", "G", "T", "P", "E")

    fun memory(bytes: Long, locale: Locale = Locale.getDefault()): String =
        format(bytes, base = 1_024, locale = locale)

    fun rate(bytesPerSecond: Long, locale: Locale): String =
        format(bytesPerSecond, base = 1_000, locale = locale) + "/s"

    private fun format(bytes: Long, base: Int, locale: Locale): String {
        var amount = bytes.coerceAtLeast(0L).toDouble()
        var unit = 0
        // Promote amounts that would round up to the next unit (for example, 1000K).
        while (amount >= base - 0.5 && unit < units.lastIndex) {
            amount /= base
            unit++
        }
        val value = if (unit > 0 && amount < 10 && (amount * 10).roundToLong() % 10 != 0L) {
            String.format(locale, "%.1f", amount)
        } else {
            String.format(locale, "%d", amount.roundToLong())
        }
        return value + units[unit]
    }
}

/** Estimates device-wide throughput between reads of Android's cumulative network counters. */
internal class NetworkSpeedSampler(
    private val transmittedBytes: () -> Long = TrafficStats::getTotalTxBytes,
    private val receivedBytes: () -> Long = TrafficStats::getTotalRxBytes,
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
) {
    private data class Snapshot(val tx: Long, val rx: Long, val millis: Long)

    private var previous: Snapshot? = null

    fun sample(): NetworkSpeed? {
        val current = try {
            Snapshot(transmittedBytes(), receivedBytes(), elapsedRealtime())
        } catch (_: RuntimeException) {
            // Some firmware denies traffic counters or loses the stats service during wake-up.
            previous = null
            return null
        }
        val baseline = previous
        previous = current.takeIf { it.tx >= 0 && it.rx >= 0 }
        if (previous == null || baseline == null) return null

        val duration = current.millis - baseline.millis
        if (duration <= 0 || current.tx < baseline.tx || current.rx < baseline.rx) return null

        fun perSecond(bytes: Long) = (bytes * 1_000.0 / duration).roundToLong()
        return NetworkSpeed(perSecond(current.tx - baseline.tx), perSecond(current.rx - baseline.rx))
    }
}
