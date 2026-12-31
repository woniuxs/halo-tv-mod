package app.orchard.tv.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreensaverTimingTest {
    @Test fun repeatsKeepTheirFullTimeoutWithoutPollingTheProvider() {
        var reads = 0
        val timer = ScreensaverTiming({ reads++; null })
        repeat(50) { assertEquals(120_000L, timer.plan(it * 10L, 120_000L).delayMs) }
        assertEquals(1, reads)
        timer.plan(500L, 120_000L)
        assertEquals(2, reads)
        timer.invalidate()
        timer.plan(501L, 120_000L)
        timer.plan(502L, 180_000L)
        assertEquals(4, reads)
    }

    @Test fun firmwareWinsWithoutConsultingDream() {
        var timeout = 120_000L
        val timer = ScreensaverTiming({ timeout }, { error("unexpected dream read") })
        assertEquals(ScreensaverTiming.Plan(105_000L, false), timer.plan(0, 240_000L))
        assertEquals(60_000L, timer.plan(1, 60_000L).delayMs)
        timeout = 10_000L
        assertEquals(30_000L, timer.plan(501, 60_000L).delayMs)
    }

    @Test fun dreamRespectsTheOriginalFifteenSecondBoundary() {
        val timer = ScreensaverTiming({ -1L }, { 75_000L })
        assertFalse(timer.plan(10, 60_000L).holdDream)
        val longer = timer.plan(11, 120_000L)
        assertTrue(longer.holdDream)
        assertEquals(120_000L, longer.delayMs)
    }
}
