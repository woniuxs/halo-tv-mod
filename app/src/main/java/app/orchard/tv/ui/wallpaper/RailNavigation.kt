package app.orchard.tv.ui.wallpaper

/** UI-thread only. Focus moves independently of expensive category previews. */
internal class RailNavigation {
    var repeating = false
        private set
    private var held = false
    private var lastDown: Long? = null

    // Some TV remotes emit a stream of complete DOWN/UP pairs with zero
    // repeatCount. Coalesce just those bursts, never a single step.
    fun down(timeMs: Long, repeat: Int) {
        val last = lastDown
        lastDown = timeMs
        held = repeat > 0
        repeating = held || (last != null && timeMs - last in 0L..135L)
    }

    fun flushOnUp(): Boolean {
        val flush = held || !repeating
        held = false
        repeating = false
        return flush
    }

    fun endBurst() {
        held = false
        repeating = false
        lastDown = null
    }

    var focused: Int? = null
        private set
    var sequence = 0L
        private set
    private var pending: Int? = null

    fun focus(id: Int): Long {
        focused = id
        pending = id
        return ++sequence
    }

    fun take(): Int? {
        val id = pending
        pending = null
        sequence++
        return id
    }

    fun cancel() {
        take()
        endBurst()
        focused = null
    }
}
