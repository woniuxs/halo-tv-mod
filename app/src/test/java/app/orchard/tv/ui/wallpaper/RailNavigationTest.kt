package app.orchard.tv.ui.wallpaper

import org.junit.Assert.*
import org.junit.Test

class RailNavigationTest {
    @Test fun whileHoldingOnlyTheLastDestinationIsCommitted() {
        val rail = RailNavigation()
        rail.down(300L, 1)
        val first = rail.focus(10)
        rail.focus(0)
        rail.focus(2)
        assertNotEquals(first, rail.sequence)
        assertEquals(2, rail.take())
        assertNull(rail.take())
        assertEquals(2, rail.focused)
    }

    @Test fun releaseAndLossOfFocusInvalidateDelayedEvents() {
        val rail = RailNavigation()
        val first = rail.focus(4)
        assertEquals(4, rail.take())
        assertNotEquals(first, rail.sequence)
        rail.down(300L, 1)
        val second = rail.focus(5)
        rail.cancel()
        assertNotEquals(second, rail.sequence)
        assertNull(rail.take())
        assertNull(rail.focused)
        assertFalse(rail.repeating)
    }

    @Test fun discreteRemoteBurstWaitsForQuietAndOnlyAppliesTheFinalPane() {
        val rail = RailNavigation()
        rail.down(10L, 0)
        assertFalse(rail.repeating)
        rail.focus(1)
        assertTrue(rail.flushOnUp())
        assertEquals(1, rail.take())
        rail.down(90L, 0)
        assertTrue(rail.repeating)
        val stale = rail.focus(5)
        assertFalse(rail.flushOnUp())
        rail.down(175L, 0)
        rail.focus(2)
        assertFalse(rail.flushOnUp())
        assertNotEquals(stale, rail.sequence)
        assertEquals(2, rail.take())
        rail.down(800L, 0)
        assertFalse(rail.repeating)
    }

    @Test fun releaseOfHeldKeyFlushesAndFocusLossResetsBurstDetection() {
        val rail = RailNavigation()
        rail.down(40L, 2)
        rail.focus(4)
        assertTrue(rail.flushOnUp())
        assertEquals(4, rail.take())
        rail.cancel()
        rail.down(70L, 0)
        assertFalse(rail.repeating)
        rail.down(90L, 0)
        rail.focus(5)
        rail.endBurst()
        assertEquals(5, rail.take())
        assertNull(rail.take())
    }
}
