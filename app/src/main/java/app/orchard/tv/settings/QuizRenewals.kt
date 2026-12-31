package app.orchard.tv.settings

import android.content.SharedPreferences

/** Shared award policy for the Compose and native family-mode implementations. */
internal object QuizRenewals {
    const val UNSET = -1
    const val UNLIMITED = 0
    const val SUGGESTED = 3
    const val MAX = 10
    const val LIMIT_KEY = "quiz_daily_limit"
    const val USED_KEY = "quiz_renewals_used"
    const val DEFAULT_QUESTIONS = 5
    const val DEFAULT_PASS_COUNT = 4
    const val MAX_QUESTIONS = 10
    private const val QUESTIONS_KEY = "quiz_question_count"
    private const val PASS_COUNT_KEY = "quiz_pass_count"

    data class Format(val questionCount: Int, val passCount: Int) {
        fun save(prefs: SharedPreferences) {
            prefs.edit().putInt(QUESTIONS_KEY, questionCount).putInt(PASS_COUNT_KEY, passCount).apply()
        }
    }

    fun format(questionCount: Int, passCount: Int): Format {
        val count = questionCount.coerceIn(1, MAX_QUESTIONS)
        return Format(count, passCount.coerceIn(1, count))
    }

    fun readFormat(prefs: SharedPreferences): Format = format(
        prefs.getInt(QUESTIONS_KEY, DEFAULT_QUESTIONS), prefs.getInt(PASS_COUNT_KEY, DEFAULT_PASS_COUNT),
    )

    fun spent(limit: Int, used: Int): Boolean = limit > UNLIMITED && used >= limit

    enum class AwardLimit { DAILY_VIEWING, VIEWING_CUTOFF }

    data class Award(val availableMs: Long, val limitedBy: AwardLimit? = null)

    fun award(limit: Int, used: Int, rewardMinutes: Int, dailyMinutes: Int, watchedMs: Long, cutoffInMs: Long?): Award? {
        if (spent(limit, used)) return null
        val reward = rewardMinutes * 60_000L
        val dailyLeft = if (dailyMinutes > 0) dailyMinutes * 60_000L - watchedMs else Long.MAX_VALUE
        val windowLeft = cutoffInMs ?: Long.MAX_VALUE
        val available = minOf(reward, dailyLeft, windowLeft)
        if (available <= 0L) return null
        val reason = when {
            available == reward -> null
            windowLeft <= dailyLeft -> AwardLimit.VIEWING_CUTOFF
            else -> AwardLimit.DAILY_VIEWING
        }
        return Award(available, reason)
    }

    fun afterAward(used: Int): Int = if (used == Int.MAX_VALUE) used else used + 1

    // The caller's editor already contains the usage, day and lock state. A grant is durable.
    fun persist(editor: SharedPreferences.Editor, used: Int, durable: Boolean): Boolean {
        editor.putInt(USED_KEY, used)
        if (durable) return editor.commit()
        editor.apply()
        return true
    }
}

/** Only a package name from a confirmed viewing window. Never persist an intent or replay a
 * component supplied by another app. The current launcher catalogue resolves the tile at use. */
internal class QuizReturn {
    private var origin: String? = null
    private var policy: Any? = null

    fun remember(pkg: String?, rules: Any, tiles: List<String>, permitted: Set<String>) {
        origin = pkg?.takeIf { it.isNotBlank() && it in tiles && it in permitted }
        policy = if (origin == null) null else rules
    }

    fun clear() {
        origin = null
        policy = null
    }

    fun consume(granted: Boolean, rules: Any, tiles: List<String>, permitted: Set<String>): String? {
        val target = origin?.takeIf { granted && rules == policy && it in tiles && it in permitted }
        clear()
        return target
    }
}
