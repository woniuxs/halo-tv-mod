package app.orchard.tv.ui.home

import android.content.Context
import app.orchard.tv.R
import app.orchard.tv.settings.QuizRenewals

internal object QuizOptions {
    const val INTRO = 5
    const val GRADE_7 = 6
    const val GRADE_8 = 7
    const val GRADE_9 = 8
    const val ENGLISH = 2
    const val LIFE = 4
    const val LOGIC = 5
    const val SCIENCE = 6

    // The stored IDs of the original options remain valid. Stage 0 is only a legacy value.
    val stages = listOf(
        INTRO to R.string.quiz_stage_intro,
        1 to R.string.quiz_stage_preschool,
        2 to R.string.quiz_stage_12,
        3 to R.string.quiz_stage_34,
        4 to R.string.quiz_stage_56,
        GRADE_7 to R.string.quiz_stage_7,
        GRADE_8 to R.string.quiz_stage_8,
        GRADE_9 to R.string.quiz_stage_9,
    )
    val subjects = listOf(
        0 to R.string.quiz_subject_all,
        1 to R.string.quiz_subject_math,
        ENGLISH to R.string.quiz_subject_english,
        3 to R.string.quiz_subject_poetry,
        LIFE to R.string.quiz_subject_life,
        LOGIC to R.string.quiz_subject_logic,
        SCIENCE to R.string.quiz_subject_science,
    )

    fun stage(value: Int) = value.takeIf { it in 0..GRADE_9 } ?: 0
    fun subject(value: Int, stage: Int): Int = value.takeIf {
        it in 0..SCIENCE && (it != ENGLISH || stage == 3 || stage == 4 || stage in GRADE_7..GRADE_9)
    } ?: 0
    fun subjectsFor(stage: Int) = subjects.filter { subject(it.first, stage) == it.first }

    fun stageLabel(value: Int) = stages.firstOrNull { it.first == value }?.second ?: R.string.quiz_stage_choose
    fun subjectLabel(value: Int) = subjects.firstOrNull { it.first == value }?.second ?: R.string.quiz_subject_all
}

internal fun quizRewardText(context: Context, award: QuizRenewals.Award): String {
    val seconds = award.availableMs / 1_000L
    val minutes = seconds / 60L
    val remainder = seconds % 60L
    val duration = when {
        seconds == 0L -> context.getString(R.string.quiz_reward_under_second)
        remainder == 0L -> context.getString(R.string.kids_m, minutes)
        minutes == 0L -> context.getString(R.string.quiz_reward_seconds, remainder)
        else -> context.getString(R.string.quiz_reward_minutes_seconds, minutes, remainder)
    }
    return context.getString(R.string.quiz_reward_available, duration)
}

internal fun quizRewardLimitLabel(limit: QuizRenewals.AwardLimit?): Int? = when (limit) {
    QuizRenewals.AwardLimit.DAILY_VIEWING -> R.string.quiz_reward_daily_cap
    QuizRenewals.AwardLimit.VIEWING_CUTOFF -> R.string.quiz_reward_cutoff
    null -> null
}
