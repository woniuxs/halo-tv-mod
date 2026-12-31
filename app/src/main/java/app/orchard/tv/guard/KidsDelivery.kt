package app.orchard.tv.guard

/** Return to Home when a lock is due and give the activity time to resume. */
internal class KidsDelivery {
    data class Access(val binding: Int, val canLaunch: Boolean)

    private var access: Access? = null
    private var next = 0L
    private var attempts = 0
    private var reminded = false
    var state = "not_due"
        private set

    fun clear(state: String = "not_due") {
        access = null
        next = 0L
        attempts = 0
        reminded = false
        this.state = state
    }

    fun home() = clear("on_home")

    fun suspended() {
        if (state != "screen_off") {
            val alreadyReminded = reminded
            clear("screen_off")
            reminded = alreadyReminded
        }
    }

    fun attempt(now: Long, current: Access, launch: () -> String, remind: () -> String) {
        if (access != current) {
            access = current
            next = 0L
            attempts = 0
        }
        if (now < next) return
        next = now + if (attempts == 0 && current.canLaunch) 2_000L else 10_000L
        val request = when {
            !current.canLaunch -> "background_launch_unavailable"
            attempts >= 2 -> "waiting_for_home"
            else -> { attempts++; launch() }
        }
        val notice = if (!reminded && (request != "activity_requested" || attempts >= 2)) {
            val result = remind()
            reminded = result != "reminder_unavailable"
            "/$result"
        } else ""
        state = request + notice
    }

    fun nextCheck(now: Long): Long = (next - now).coerceIn(1_000L, 10_000L)
}

internal fun watchedSinceLastTick(previouslyWatching: Boolean, intervalMs: Long, longestTick: Long): Long =
    if (previouslyWatching && intervalMs in 1..longestTick) intervalMs else 0L
