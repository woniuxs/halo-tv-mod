package app.orchard.tv.settings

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
import java.time.LocalDate
import java.time.ZoneId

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

    @After fun cleanUp() {
        Restricted.chooseEnabled(false)
        reset()
    }

    private fun reset() { ReflectionHelpers.setStaticField(Restricted::class.java, "started", false) }

    private fun reload() {
        reset()
        Restricted.init(context)
    }

    private fun due(watchedMs: Long = 0) {
        Restricted.saveUsage(Restricted.usage.copy(breakUntil = Long.MAX_VALUE, usedMs = watchedMs, continuousMs = 0))
    }

    @Test fun spentDailyLimitStaysLockedThroughColdBootAndClockSync() {
        Restricted.chooseRules(Restricted.rules.copy(weekdayMinutes = 5, weekendMinutes = 5))
        val now = System.currentTimeMillis()
        Restricted.count(299_999L, 0L, now)
        assertNull(Restricted.lockNow(now))
        Restricted.count(1L, 0L, now)
        assertEquals(300_000L, prefs.getLong("used_ms", 0L))
        assertEquals(KidsLock.DayUsed, Restricted.lockNow(now))
        Restricted.lockNow(86_400_000L)
        reload()
        assertEquals(KidsLock.DayUsed, Restricted.lockNow(now))
        assertNull(Restricted.lockNow(now + 36L * 3_600_000))
    }

    @Test fun expiredParentAllowanceCannotReopenAfterClockRollbackOrReload() {
        Restricted.chooseRules(Restricted.rules.copy(weekdayMinutes = 5, weekendMinutes = 5))
        val noon = LocalDate.now().plusDays(1).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        Restricted.lockNow(noon)
        Restricted.saveUsage(Restricted.usage.copy(usedMs = 300_000L, allowUntil = noon))
        assertNull(Restricted.lockNow(noon - 1L))
        assertEquals(KidsLock.DayUsed, Restricted.lockNow(noon))
        assertEquals(0L, prefs.getLong("allow_until", -1L))
        assertEquals(KidsLock.DayUsed, Restricted.lockNow(noon - 60_000L))
        reload()
        assertEquals(KidsLock.DayUsed, Restricted.lockNow(noon - 16L * 3_600_000L))
    }

    @Test fun tickAcrossMidnightChargesOnlyTodaysSecondsButUsesTheFullEarnedInterval() {
        val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val now = midnight + 3_000L
        Restricted.saveUsage(KidsUsage(usedMs = 60_000L, continuousMs = 60_000L, quizBudget = 90_000L, quizRenewalsUsed = 1))
        assertEquals(30_000L, Restricted.untilLockMs(now - 10_000L))
        Restricted.count(10_000L, 0L, now)
        assertEquals(KidsUsage(usedMs = 3_000L, continuousMs = 3_000L, quizBudget = 23_000L), Restricted.usage)
        assertEquals(3_000L, prefs.getLong("used_ms", -1L))
        assertEquals(20_000L, Restricted.untilLockMs(now))
        Restricted.count(20_000L, 0L, now + 20_000L)
        assertEquals(KidsLock.Break(Long.MAX_VALUE), Restricted.lockNow(now + 20_000L))
    }

    @Test fun unexpiredOvernightParentAllowanceSurvivesTheDailyReset() {
        val midnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val until = midnight + 15L * 60_000L
        Restricted.saveUsage(Restricted.usage.copy(usedMs = 300_000L, allowUntil = until))
        assertNull(Restricted.lockNow(midnight + 1L))
        assertEquals(0L, Restricted.usage.usedMs)
        assertEquals(until, Restricted.usage.allowUntil)
        assertEquals(until, prefs.getLong("allow_until", -1L))
    }

    @Test fun rebootWithWeekendClockCannotUnlockSpentWeekdayBeforeTimeSync() {
        val zone = ZoneId.systemDefault()
        val monday = LocalDate.now(zone).plusWeeks(1).with(java.time.DayOfWeek.MONDAY)
        val saved = monday.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val stale = monday.minusDays(2).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val following = monday.plusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val savedDay = monday.toString()
        prefs.edit().putString("usage_day", savedDay).putInt("weekday_minutes", 5)
            .putInt("weekend_minutes", 0).putLong("used_ms", 300_000L).commit()
        reload()
        assertEquals(KidsLock.DayUsed, Restricted.lockNow(stale))
        assertEquals(5, Restricted.limitToday(stale))
        assertEquals(0, Restricted.rules.weekendMinutes)
        assertEquals(savedDay, prefs.getString("usage_day", null))
        assertEquals(KidsLock.DayUsed, Restricted.lockNow(saved))
        assertNull(Restricted.lockNow(following))
        assertEquals(0L, Restricted.usage.usedMs)
    }

    @Test fun bootBeforeNetworkTimeDoesNotRefillDailyBudget() {
        Restricted.chooseRules(Restricted.rules.copy(quizDailyLimit = 1))
        due(120000)
        assertTrue(Restricted.completeQuiz())
        val today = prefs.getString("usage_day", "")
        val spent = Restricted.usage
        Restricted.lockNow(86400000L)
        assertEquals(today, prefs.getString("usage_day", ""))
        reload()
        assertEquals(spent, Restricted.usage)
        assertEquals(1, Restricted.usage.quizRenewalsUsed)
        Restricted.lockNow(System.currentTimeMillis() + 36 * 3600000L)
        assertEquals(0, Restricted.usage.quizRenewalsUsed)
        assertEquals(0L, Restricted.usage.usedMs)
    }

    @Test fun leavingEldersDoesNotDismissAChildsQuiz() {
        due(120000)
        Restricted.chooseKind(RestrictedKind.Elders)
        Restricted.suspend()
        assertEquals(Long.MAX_VALUE, Restricted.usage.breakUntil)
    }

    @Test fun elderViewingDoesNotConsumeChildTimeOrQuizCredit() {
        due(120000)
        assertTrue(Restricted.completeQuiz())
        val before = Restricted.usage
        Restricted.chooseKind(RestrictedKind.Elders)
        Restricted.count(60000L, 0, System.currentTimeMillis())
        assertEquals(before, Restricted.usage)
    }

    @Test fun legacyHasNoLimitAndNewLimitAppliesOnlyOnSave() {
        assertEquals(QuizRenewals.UNSET, Restricted.rules.quizDailyLimit)
        repeat(11) { due(); assertTrue(Restricted.completeQuiz()) }
        Restricted.chooseRules(Restricted.rules.copy(quizDailyLimit = 3))
        due()
        assertEquals(KidsLock.QuizLimit, Restricted.lockNow())
        Restricted.chooseRules(Restricted.rules.copy(quizDailyLimit = QuizRenewals.UNLIMITED))
        assertTrue(Restricted.completeQuiz())
    }

    @Test fun oneAwardPersistsAcrossRestartAndCannotBeRepeated() {
        Restricted.chooseRules(Restricted.rules.copy(quizDailyLimit = 1))
        assertFalse(Restricted.completeQuiz())
        due()
        assertEquals(0, Restricted.usage.quizRenewalsUsed)
        assertTrue(Restricted.completeQuiz())
        assertFalse(Restricted.completeQuiz())
        assertEquals(1, Restricted.usage.quizRenewalsUsed)
        assertEquals(10 * 60_000L, Restricted.untilLockMs())
        reload()
        assertEquals(1, Restricted.usage.quizRenewalsUsed)
        assertFalse(Restricted.completeQuiz())
        due()
        assertEquals(KidsLock.QuizLimit, Restricted.lockNow())
        assertFalse(Restricted.completeQuiz())
        Restricted.chooseRules(Restricted.rules.copy(quizDailyLimit = 2))
        assertTrue(Restricted.completeQuiz())
        assertEquals(2, Restricted.usage.quizRenewalsUsed)
    }

    @Test fun fiveSuccessfulQuizzesEachGiveSixtyMinutesAfterATenMinuteInitialInterval() {
        Restricted.chooseRules(Restricted.rules.copy(quizDailyLimit = 5))
        Restricted.chooseQuizRewardMax(60)
        val minute = 60_000L
        // This scenario measures one day's initial session, which resets at midnight.
        // The overnight case is covered in tickAcrossMidnightChargesOnlyTodaysSecondsButUsesTheFullEarnedInterval.
        val now = LocalDate.now().atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(10 * minute, Restricted.untilLockMs(now))
        Restricted.count(10 * minute, 0L, now)
        repeat(5) { successful ->
            assertEquals(KidsLock.Break(Long.MAX_VALUE), Restricted.lockNow(now))
            assertEquals(successful, Restricted.usage.quizRenewalsUsed)
            assertEquals(60 * minute, Restricted.quizAwardPreview(now)?.availableMs)
            assertTrue(Restricted.completeQuiz())
            assertEquals(60 * minute, Restricted.untilLockMs(now))
            Restricted.count(60 * minute - 1, 0L, now)
            assertNull(Restricted.lockNow(now))
            Restricted.count(1L, 0L, now)
        }
        assertEquals(KidsLock.QuizLimit, Restricted.lockNow(now))
        assertFalse(Restricted.completeQuiz())
        assertEquals(5, Restricted.usage.quizRenewalsUsed)
    }

    @Test fun upgradeKeepsThePreviousEarnedTimeAndOldQuestionDefaults() {
        prefs.edit().putBoolean("earned_session", true).remove("quiz_budget")
            .putLong("continuous_ms", 7 * 60_000L).putInt(QuizRenewals.USED_KEY, 1).commit()
        reload()
        assertEquals(3 * 60_000L, Restricted.untilLockMs())
        assertEquals(5, Restricted.quizQuestionCount)
        assertEquals(4, Restricted.quizPassCount)
        Restricted.chooseQuizFormat(3, 4)
        reload()
        assertEquals(3, Restricted.quizQuestionCount)
        assertEquals(3, Restricted.quizPassCount)
        assertEquals(3 * 60_000L, Restricted.untilLockMs())
    }

    @Test fun partialGrantSurvivesAnOvernightRestartWithFreshDailyCounters() {
        val minute = 60_000L
        val yesterday = LocalDate.now(ZoneId.systemDefault()).minusDays(1)
        prefs.edit().putString("usage_day", yesterday.toString()).putLong("quiz_budget", 60 * minute)
            .putLong("continuous_ms", 17 * minute).putLong("used_ms", 27 * minute)
            .putInt(QuizRenewals.USED_KEY, 1).commit()
        reload()
        assertEquals(KidsUsage(quizBudget = 43 * minute), Restricted.usage)
        assertEquals(0, prefs.getInt(QuizRenewals.USED_KEY, -1))
        reload()
        val now = System.currentTimeMillis()
        assertEquals(43 * minute, Restricted.untilLockMs(now))
        Restricted.count(43 * minute, 0, now)
        assertEquals(KidsLock.Break(Long.MAX_VALUE), Restricted.lockNow(now))
    }

    @Test fun onlyRemainingDailyTimeCanBeGrantedAndParentsCanOverrideTheLock() {
        Restricted.chooseRules(Restricted.rules.copy(weekdayMinutes = 20, weekendMinutes = 20, quizDailyLimit = 1))
        due(watchedMs = 19 * 60_000L + 30_000L)
        assertTrue(Restricted.completeQuiz())
        assertEquals(30_000L, Restricted.untilLockMs())
        val now = System.currentTimeMillis()
        Restricted.count(30_000L, 0L, now)
        assertEquals(KidsLock.DayUsed, Restricted.lockNow(now))
        assertFalse(Restricted.completeQuiz())
        Restricted.allow(15)
        assertNull(Restricted.lockNow())
        assertEquals(1, Restricted.usage.quizRenewalsUsed)
    }

    @Test fun timedRestIgnoresQuotaAndMidnightResetsIt() {
        Restricted.chooseRules(Restricted.rules.copy(quizDailyLimit = 1))
        due()
        assertTrue(Restricted.completeQuiz())
        Restricted.chooseRules(Restricted.rules.copy(breakRequiresQuiz = false))
        val now = System.currentTimeMillis()
        Restricted.count(10 * 60_000L, 0L, now)
        assertTrue(Restricted.lockNow(now) is KidsLock.Break)
        assertEquals(1, Restricted.usage.quizRenewalsUsed)
        assertFalse(Restricted.completeQuiz())

        val zone = ZoneId.systemDefault()
        val midnight = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        Restricted.count(0, 0, midnight)
        assertEquals(0, Restricted.usage.quizRenewalsUsed)
        assertEquals(0, prefs.getInt(QuizRenewals.USED_KEY, -1))
    }
}

