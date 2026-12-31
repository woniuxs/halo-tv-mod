package app.orchard.tv.settings

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/**
 * Some boxes boot with the firmware build date until network time is ready. Keep the last
 * charged date on disk through that interval (including repeated reboots). A clock repaired
 * from an erroneous future date must not freeze the budget forever either.
 */
internal class UsageDayClock {
    private var behindSince: Long? = null
    // Keep the saved day's limit too. A weekend boot date must not unlock a spent weekday.
    var retainedWeekend: Boolean? = null
        private set

    fun shouldReset(saved: String, today: String, elapsed: Long = SystemClock.elapsedRealtime()): Boolean {
        if (today >= saved) {
            behindSince = null
            retainedWeekend = null
            return today != saved
        }
        val start = behindSince ?: elapsed.also {
            behindSince = it
            // Only parse on entry into clock recovery, never on a normal viewing tick.
            retainedWeekend = runCatching {
                val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                parser.calendar.time = parser.parse(saved) ?: return@runCatching null
                val day = parser.calendar.get(Calendar.DAY_OF_WEEK)
                day == Calendar.SATURDAY || day == Calendar.SUNDAY
            }.getOrNull()
        }
        if (elapsed - start < 86_400_000L) return false
        behindSince = null
        retainedWeekend = null
        return true
    }

    companion object {
        // Called only when changing the charged date. Never split an interval on a clock correction
        // unless its start really belongs to the saved day.
        fun watchedBeforeReset(saved: String, now: Long, watchedMs: Long): Long {
            if (watchedMs <= 0L || saved.isEmpty()) return 0L
            val start = now - watchedMs
            val midnight = Calendar.getInstance(Locale.US).apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            if (start >= midnight || SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(start)) != saved) return 0L
            return (midnight - start).coerceAtMost(watchedMs)
        }

        // Daily limits are whole minutes. Avoid another calendar lookup on every tick.
        inline fun crossesLimit(before: Long, after: Long, limitMinutes: () -> Int): Boolean {
            if (after / 60_000L <= before / 60_000L) return false
            val limit = limitMinutes() * 60_000L
            return limit > 0L && before < limit && after >= limit
        }

        // Older Lite versions formatted the day key in the system locale, including its digits.
        fun read(prefs: SharedPreferences): String {
            val old = prefs.getString("usage_day", "").orEmpty()
            if (old.length != 10 || old[4] != '-' || old[7] != '-') return ""
            return buildString {
                old.forEachIndexed { i, c ->
                    if (i == 4 || i == 7) append('-') else append(c.digitToIntOrNull() ?: return "")
                }
            }
        }
    }
}

/** A finite rest is a duration. Bedtime, the day limit and the parent's calendar allowance stay on local time. */
internal class RestClock(private val prefs: SharedPreferences, private val boot: String) {
    constructor(context: Context, prefs: SharedPreferences) : this(prefs, bootId(context))

    fun record(editor: SharedPreferences.Editor, until: Long, wall: Long = System.currentTimeMillis(),
               elapsed: Long = SystemClock.elapsedRealtime()) {
        val left = until - wall
        if (until != Long.MAX_VALUE && left in 1..120 * 60_000L) {
            editor.putLong("rest_clock_wall", until).putLong("rest_clock_elapsed", elapsed + left)
                .putString("rest_clock_boot", boot)
        } else {
            editor.remove("rest_clock_wall").remove("rest_clock_elapsed").remove("rest_clock_boot")
        }
    }

    fun corrected(until: Long, wall: Long = System.currentTimeMillis(), elapsed: Long = SystemClock.elapsedRealtime()): Long {
        if (until <= 0 || until == Long.MAX_VALUE || until != prefs.getLong("rest_clock_wall", 0) ||
            prefs.getString("rest_clock_boot", null) != boot) return until
        val left = prefs.getLong("rest_clock_elapsed", elapsed) - elapsed
        // Compare the two clocks even after expiry. A large backwards wall adjustment must not resurrect the break.
        if (abs((until - wall) - left) <= 2_000L) return until
        return wall + left.coerceIn(0, 120 * 60_000L)
    }

    companion object {
        // Keep one second on screen until the deadline. Subtract before dividing to
        // avoid overflowing on an invalid far-future timestamp.
        fun secondsRemaining(until: Long, now: Long): Long =
            if (until <= now) 0L else (until - now - 1L) / 1000L + 1L

        // Never postpone a pending delivery check. A short floor prevents a
        // busy loop if the clock changes between checking and scheduling.
        fun nextDelay(cadence: Long, remainingMs: Long?): Long =
            minOf(cadence, remainingMs?.coerceAtLeast(250L) ?: cadence)

        private val processId = UUID.randomUUID().toString()
        internal fun bootId(context: Context): String {
            if (Build.VERSION.SDK_INT >= 24) {
                val n = runCatching { Settings.Global.getInt(context.contentResolver, "boot_count") }.getOrNull()
                if (n != null) return "boot-$n"
            }
            return processId
        }
    }
}

/** Checkpoint limited viewing progress. A new interval or a five-minute idle period starts a new session. */
internal class ElderReminderClock(private val prefs: SharedPreferences) {
    private var interval = prefs.getInt("minutes", 0)
    private var last = prefs.getLong("last", 0)
    private var watched = prefs.getLong("watched", 0)
    private var savedAt = last

    fun reset() {
        if (interval == 0 && watched == 0L) return
        interval = 0
        last = 0
        watched = 0
        save()
    }

    fun remaining(minutes: Int): Long? {
        if (minutes <= 0) return null
        val period = minutes * 60_000L
        return if (minutes == interval) (period - watched).coerceIn(1L, period) else period
    }

    fun advance(minutes: Int, delta: Long, now: Long): Boolean {
        if (minutes <= 0) { reset(); return false }
        if (delta <= 0) return false
        val gap = now - last
        val newSession = minutes != interval || gap !in 0 until 5 * 60_000L
        if (newSession) watched = 0
        last = now
        interval = minutes
        watched += delta
        val intervalMs = minutes * 60_000L
        val due = watched >= intervalMs
        if (due) watched %= intervalMs
        if (newSession || due || now - savedAt >= 30_000L) save()
        return due
    }

    private fun save() {
        savedAt = last
        prefs.edit().putInt("minutes", interval).putLong("last", last).putLong("watched", watched).apply()
    }
}
