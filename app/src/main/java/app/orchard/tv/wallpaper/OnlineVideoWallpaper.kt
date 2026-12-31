package app.orchard.tv.wallpaper

/** Enabling video wallpapers requires 15 continuous seconds in the foreground. */
internal class VideoConsent {
    private var since: Long? = null
    private var used = false

    fun secondsRemaining(now: Long, visible: Boolean): Int {
        if (!visible || used) {
            since = null
            return 15
        }
        val start = since ?: now.also { since = it }
        val left = 15_000 - (now - start).coerceIn(0L, 15_000L)
        return ((left + 999) / 1000).toInt()
    }

    fun accept(now: Long, visible: Boolean): Boolean {
        if (used || secondsRemaining(now, visible) != 0) return false
        used = true
        return true
    }
}
