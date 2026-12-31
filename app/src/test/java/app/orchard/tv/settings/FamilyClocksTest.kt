package app.orchard.tv.settings

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FamilyClocksTest {
    private val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("clock-test", 0)

    @Test fun wrongBootDateWaitsForClockSyncAndCannotBlockAllFutureDays() {
        val clock = UsageDayClock()
        assertFalse(clock.shouldReset("2026-12-11", "1970-01-01", 0))
        assertFalse(clock.shouldReset("2026-12-11", "2026-12-11", 5000))
        assertTrue(clock.shouldReset("2026-12-11", "2026-12-12", 6000))
        assertFalse(clock.shouldReset("2037-12-11", "2026-12-11", 7000))
        assertTrue(clock.shouldReset("2037-12-11", "2026-12-12", 7000 + 86400000L))
        prefs.edit().putString("usage_day", "٢٠٢٦-١٢-١١").commit()
        assertEquals("2026-12-11", UsageDayClock.read(prefs))
    }

    @Test fun recoveryPreservesTheChargedDayUntilSyncOrTimeout() {
        val clock = UsageDayClock()
        assertFalse(clock.shouldReset("2026-12-12", "2026-12-11", 0L))
        assertEquals(true, clock.retainedWeekend)
        assertFalse(clock.shouldReset("2026-12-12", "2026-12-12", 500L))
        assertNull(clock.retainedWeekend)
        assertFalse(clock.shouldReset("2026-12-14", "2026-12-12", 1_000L))
        assertEquals(false, clock.retainedWeekend)
        assertTrue(clock.shouldReset("2026-12-14", "2026-12-13", 86_401_000L))
        assertNull(clock.retainedWeekend)
    }

    @Test fun onlyTheTickCrossingTheDailyCapRequiresAFlush() {
        assertFalse(UsageDayClock.crossesLimit(290_000L, 299_999L) { error("no minute crossed") })
        assertTrue(UsageDayClock.crossesLimit(299_999L, 300_000L) { 5 })
        assertTrue(UsageDayClock.crossesLimit(299_999L, 301_234L) { 5 })
        assertFalse(UsageDayClock.crossesLimit(300_000L, 360_000L) { 5 })
        assertFalse(UsageDayClock.crossesLimit(299_999L, 300_000L) { 0 })
    }

    @Test fun finiteRestSurvivesAWallJumpAndDoesNotResurrectAfterExpiry() {
        val clock = RestClock(prefs, "boot")
        val edit = prefs.edit()
        clock.record(edit, 1_060_000, 1_000_000, 30_000)
        edit.commit()
        assertEquals(2_040_000L, clock.corrected(1_060_000, 2_000_000, 50_000))
        assertEquals(540_000L, clock.corrected(1_060_000, 500_000, 50_000))
        assertEquals(500_000L, clock.corrected(1_060_000, 500_000, 100_000))
        assertEquals(1_060_000L, RestClock(prefs, "new-boot").corrected(1_060_000, 500_000, 2_000))
        assertEquals(Long.MAX_VALUE, clock.corrected(Long.MAX_VALUE, 500_000, 2000))
    }

    @Test fun elderDeadlineDoesNotWaitForTheNextTenSecondTick() {
        prefs.edit().clear().commit()
        val clock = ElderReminderClock(prefs)
        assertNull(clock.remaining(0))
        assertFalse(clock.advance(1, 59_760, 100_000))
        assertEquals(240L, clock.remaining(1))
        assertEquals(250L, RestClock.nextDelay(10_000, clock.remaining(1)))
        assertTrue(clock.advance(1, 250, 100_250))
        assertEquals(59_990L, clock.remaining(1))
        assertFalse(clock.advance(0, 0, 100_500))
        assertEquals(60_000L, clock.remaining(1))
    }

    @Test fun elderReminderCarriesTimePastTheBoundaryThroughRestart() {
        val clock = ElderReminderClock(prefs)
        assertFalse(clock.advance(1, 55_000, 1_000_000))
        assertTrue(clock.advance(1, 10_000, 1_010_000))
        val restored = ElderReminderClock(prefs)
        assertFalse(restored.advance(1, 54_999, 1_064_999))
        assertTrue(restored.advance(1, 1, 1_065_000))
    }

    @Test fun aShortProcessRestartKeepsElderViewingButALongRestResetsIt() {
        val clock = ElderReminderClock(prefs)
        assertFalse(clock.advance(1, 35_000, 1_000_000))
        val restored = ElderReminderClock(prefs)
        assertTrue(restored.advance(1, 25_000, 1_025_000))
        assertFalse(restored.advance(1, 30_000, 1_055_000))
        assertFalse(restored.advance(1, 10_000, 1_500_000))
        assertFalse(restored.advance(2, 55_000, 1_555_000))
    }
}
