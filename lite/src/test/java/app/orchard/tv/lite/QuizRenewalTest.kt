package app.orchard.tv.lite

import android.content.Context
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class QuizRenewalTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs = context.getSharedPreferences("restricted", Context.MODE_PRIVATE)

    @Before fun configure() {
        prefs.edit().clear().putBoolean("enabled", true).putString("allowed_kids", "player")
            .putInt("break_every", 10).putBoolean("break_requires_quiz", true).commit()
        reload()
    }

    @After fun reset() { ReflectionHelpers.setStaticField(Kids::class.java, "started", false) }

    private fun reload() {
        reset()
        Kids.init(context)
    }

    private fun due(watchedMs: Long = 0) {
        prefs.edit().putLong("break_until", Long.MAX_VALUE).putLong("used_ms", watchedMs)
            .putLong("continuous_ms", 0).commit()
        reload()
    }

    @Test fun savingTheSameElderReminderKeepsProgressButChangingItResets() {
        val progress = context.getSharedPreferences("elder_reminder_clock", Context.MODE_PRIVATE)
        Kids.chooseElderReminder(1)
        assertFalse(ElderReminderClock(progress).advance(1, 55_000, 1_000_000))
        reload()
        Kids.chooseElderReminder(1)
        assertTrue(ElderReminderClock(progress).advance(1, 5_000, 1_005_000))
        Kids.chooseElderReminder(2)
        assertEquals(0L, progress.getLong("watched", -1))
        assertEquals(0, progress.getInt("minutes", -1))
    }

    @Test fun spentDailyLimitStaysLockedThroughColdBootAndClockSync() {
        Kids.chooseRules(Kids.rules.copy(weekdayMinutes = 5, weekendMinutes = 5))
        Kids.saveUsage(Kids.usage.copy(usedMs = 300_000L))
        val now = System.currentTimeMillis()
        assertEquals(KidsLock.DayUsed, Kids.lockNow(now))
        Kids.lockNow(86_400_000L)
        reload()
        assertEquals(KidsLock.DayUsed, Kids.lockNow(now))
        assertNull(Kids.lockNow(now + 36L * 3_600_000))
    }

    @Test fun expiredParentAllowanceCannotReopenAfterClockRollbackOrReload() {
        Kids.chooseRules(Kids.rules.copy(weekdayMinutes = 5, weekendMinutes = 5))
        val noon = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
        }.timeInMillis
        Kids.lockNow(noon)
        Kids.saveUsage(Kids.usage.copy(usedMs = 300_000L, allowUntil = noon))
        assertNull(Kids.lockNow(noon - 1L))
        assertEquals(KidsLock.DayUsed, Kids.lockNow(noon))
        assertEquals(0L, prefs.getLong("allow_until", -1L))
        assertEquals(KidsLock.DayUsed, Kids.lockNow(noon - 60_000L))
        reload()
        assertEquals(KidsLock.DayUsed, Kids.lockNow(noon - 16L * 3_600_000L))
    }

    @Test fun tickAcrossMidnightChargesOnlyTodaysSecondsButUsesTheFullEarnedInterval() {
        val now = KidsTime.startOfNextDay(System.currentTimeMillis()) + 3_000L
        Kids.saveUsage(KidsUsage(usedMs = 60_000L, continuousMs = 60_000L, quizBudget = 90_000L, quizRenewalsUsed = 1))
        assertEquals(30_000L, KidsTime.untilLockMs(Kids.rules, Kids.usage, now - 10_000L))
        val today = Kids.rollDay(now, 10_000L)
        assertEquals(3_000L, today)
        val result = KidsTime.advance(Kids.rules, Kids.usage, today, 0L, now)
        assertEquals(KidsUsage(usedMs = 3_000L, continuousMs = 3_000L, quizBudget = 23_000L), result)
        assertEquals(20_000L, KidsTime.untilLockMs(Kids.rules, result, now))
        val expired = KidsTime.advance(Kids.rules, result, 20_000L, 0L, now + 20_000L)
        assertEquals(KidsLock.Quiz, KidsTime.lock(Kids.rules, expired, now + 20_000L))
    }

    @Test fun unexpiredOvernightParentAllowanceSurvivesTheDailyReset() {
        val midnight = KidsTime.startOfNextDay(System.currentTimeMillis())
        val until = midnight + 15L * 60_000L
        Kids.saveUsage(Kids.usage.copy(usedMs = 300_000L, allowUntil = until))
        assertNull(Kids.lockNow(midnight + 1L))
        assertEquals(0L, Kids.usage.usedMs)
        assertEquals(until, Kids.usage.allowUntil)
        assertEquals(until, prefs.getLong("allow_until", -1L))
    }

    @Test fun rebootWithWeekendClockCannotUnlockSpentWeekdayBeforeTimeSync() {
        val monday = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 7)
            while (get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
        }
        val saved = monday.timeInMillis
        val stale = (monday.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -2) }.timeInMillis
        val following = (monday.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
        val savedDay = KidsTime.dayOf(saved)
        prefs.edit().putString("usage_day", savedDay).putInt("weekday_minutes", 5)
            .putInt("weekend_minutes", 0).putLong("used_ms", 300_000L).commit()
        reload()
        assertEquals(KidsLock.DayUsed, Kids.lockNow(stale))
        assertEquals(5, Kids.limitToday(stale))
        assertEquals(0, Kids.rules.weekendMinutes)
        assertEquals(savedDay, prefs.getString("usage_day", null))
        assertEquals(KidsLock.DayUsed, Kids.lockNow(saved))
        assertNull(Kids.lockNow(following))
        assertEquals(0L, Kids.usage.usedMs)
    }

    @Test fun bootBeforeNetworkTimeDoesNotRefillDailyBudget() {
        Kids.chooseRules(Kids.rules.copy(quizDailyLimit = 1))
        due(120000)
        assertTrue(Kids.completeQuiz())
        val today = prefs.getString("usage_day", "")
        val spent = Kids.usage
        Kids.lockNow(86400000L)
        assertEquals(today, prefs.getString("usage_day", ""))
        reload()
        assertEquals(spent, Kids.usage)
        assertEquals(1, Kids.usage.quizRenewalsUsed)
        Kids.lockNow(System.currentTimeMillis() + 36 * 3600000L)
        assertEquals(0, Kids.usage.quizRenewalsUsed)
        assertEquals(0L, Kids.usage.usedMs)
    }

    @Test fun leavingEldersDoesNotDismissAChildsQuiz() {
        due(120000)
        Kids.chooseKind(KidsKind.Elders)
        Kids.leave()
        assertEquals(Long.MAX_VALUE, Kids.usage.breakUntil)
    }

    @Test fun legacyIsUnlimitedAndSuccessfulAwardSurvivesRecreation() {
        assertEquals(QuizRenewals.UNSET, Kids.rules.quizDailyLimit)
        Kids.chooseRules(Kids.rules.copy(quizDailyLimit = 1))
        assertFalse(Kids.completeQuiz())
        due()
        assertTrue(Kids.completeQuiz())
        assertFalse(Kids.completeQuiz())
        reload()
        assertEquals(1, Kids.usage.quizRenewalsUsed)
        assertEquals(10 * 60_000L, Kids.usage.quizBudget)
        due()
        assertEquals(KidsLock.QuizLimit, Kids.lockNow())
        assertFalse(Kids.completeQuiz())
        Kids.chooseRules(Kids.rules.copy(quizDailyLimit = 2))
        assertTrue(Kids.completeQuiz())
        assertEquals(2, Kids.usage.quizRenewalsUsed)
    }

    @Test fun unrelatedRuleEditsAndParentExitPreserveEarnedTimeAcrossRestart() {
        due()
        assertTrue(Kids.completeQuiz())
        Kids.chooseRules(Kids.rules.copy(weekendMinutes = 30))
        Kids.leave()
        reload()
        assertEquals(10 * 60_000L, Kids.usage.quizBudget)
        assertEquals(1, Kids.usage.quizRenewalsUsed)
        Kids.chooseRules(Kids.rules.copy(breakEvery = 20))
        assertEquals(0L, Kids.usage.quizBudget)
    }

    @Test fun fixedRewardAndQuestionFormatSurviveRestartBeyondTheInitialInterval() {
        Kids.chooseRules(Kids.rules.copy(quizDailyLimit = 5))
        Kids.chooseQuizRewardMax(60)
        assertEquals(5, Kids.quizQuestionCount)
        assertEquals(4, Kids.quizPassCount)
        Kids.chooseQuizFormat(7, 6)
        due(watchedMs = 10 * 60_000L)
        assertEquals(60 * 60_000L, Kids.quizAwardPreview()?.availableMs)
        assertTrue(Kids.completeQuiz())
        reload()
        assertEquals(7, Kids.quizQuestionCount)
        assertEquals(6, Kids.quizPassCount)
        assertEquals(1, Kids.usage.quizRenewalsUsed)
        val now = System.currentTimeMillis()
        assertEquals(60 * 60_000L, KidsTime.untilLockMs(Kids.rules, Kids.usage, now))
        val shortlyBefore = KidsTime.advance(Kids.rules, Kids.usage, 60 * 60_000L - 1, 0, now)
        assertNull(KidsTime.lock(Kids.rules, shortlyBefore, now))
        val atDeadline = KidsTime.advance(Kids.rules, shortlyBefore, 1L, 0L, now)
        assertEquals(KidsLock.Quiz, KidsTime.lock(Kids.rules, atDeadline, now))
    }

    @Test fun partialGrantSurvivesAnOvernightRestartWithFreshDailyCounters() {
        val minute = 60_000L
        val yesterday = Calendar.getInstance().apply { add(Calendar.DATE, -1) }.timeInMillis
        prefs.edit().putString("usage_day", KidsTime.dayOf(yesterday)).putLong("quiz_budget", 60 * minute)
            .putLong("continuous_ms", 17 * minute).putLong("used_ms", 27 * minute)
            .putInt(QuizRenewals.USED_KEY, 1).commit()
        reload()
        assertEquals(KidsUsage(quizBudget = 43 * minute), Kids.usage)
        assertEquals(0, prefs.getInt(QuizRenewals.USED_KEY, -1))
        reload()
        val now = System.currentTimeMillis()
        assertEquals(43 * minute, KidsTime.untilLockMs(Kids.rules, Kids.usage, now))
        val expired = KidsTime.advance(Kids.rules, Kids.usage, 43 * minute, 0, now)
        assertEquals(KidsLock.Quiz, KidsTime.lock(Kids.rules, expired, now))
    }

    @Test fun editingDailyRulesKeepsAnActiveTimedRest() {
        Kids.chooseRules(Kids.rules.copy(breakRequiresQuiz = false))
        val until = System.currentTimeMillis() + 300_000L
        prefs.edit().putLong("break_until", until).commit()
        reload()
        Kids.chooseRules(Kids.rules.copy(weekendMinutes = 30))
        assertEquals(until, Kids.usage.breakUntil)
        assertTrue(Kids.lockNow() is KidsLock.Break)
    }

    @Test fun hardLimitBoundsTheAwardAndCountsResetAtLocalMidnight() {
        Kids.chooseRules(Kids.rules.copy(weekdayMinutes = 20, weekendMinutes = 20, quizDailyLimit = 1))
        due(watchedMs = 19 * 60_000L + 45_000L)
        assertTrue(Kids.completeQuiz())
        assertEquals(15_000L, Kids.usage.quizBudget)
        val now = System.currentTimeMillis()
        val result = KidsTime.advance(Kids.rules, Kids.usage, 15_000L, 0, now)
        assertEquals(KidsLock.DayUsed, KidsTime.lock(Kids.rules, result, now))
        Kids.chooseRules(Kids.rules.copy(breakRequiresQuiz = false))
        val rest = KidsTime.advance(Kids.rules, Kids.usage, 10 * 60_000L, 0, now)
        assertNotEquals(Long.MAX_VALUE, rest.breakUntil)
        assertEquals(1, Kids.usage.quizRenewalsUsed)
        val midnight = Calendar.getInstance().apply {
            add(Calendar.DATE, 1)
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        Kids.lockNow(midnight)
        assertEquals(0, Kids.usage.quizRenewalsUsed)
        assertEquals(0, prefs.getInt(QuizRenewals.USED_KEY, -1))
    }
}

