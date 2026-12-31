package app.orchard.tv.system

/**
 * Main-thread input path. Each key event still starts a full idle interval. Read the OEM
 * settings only once per burst, with a fixed expiry (not extended by key repeats).
 */
internal class ScreensaverTiming(
    private val readFirmware: () -> Long?,
    private val readDream: () -> Long? = { null },
) {
    data class Plan(val delayMs: Long, val holdDream: Boolean)

    private var saved: Plan? = null
    private var requested = 0L
    private var readAt = 0L

    fun invalidate() { saved = null }

    fun plan(now: Long, chosenMs: Long): Plan {
        saved?.let { if (requested == chosenMs && now - readAt in 0L until 500L) return it }

        // An OEM saver outside Android's dream service always takes priority. Otherwise
        // hold off HaloTV's own dream when the user chose a longer delay.
        val firmware = readFirmware()?.takeIf { it > 0 }
        val dream = if (firmware == null) readDream()?.takeIf { it > 0 } else null
        val hold = dream != null && chosenMs > dream - 15_000L
        val limit = firmware ?: dream?.takeUnless { hold }
        val delay = if (limit != null) minOf(chosenMs, maxOf(30_000L, limit - 15_000L)) else chosenMs
        requested = chosenMs
        readAt = now
        return Plan(delay, hold).also { saved = it }
    }
}
