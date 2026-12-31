package app.orchard.tv.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StatusScopeTest {
    @Test fun onlyExplicitlyEnabledMetricsAppearAboveApps() {
        for (mask in 0..63) {
            fun bit(n: Int) = mask and (1 shl n) != 0
            val result = StatusScope.resolve(bit(0), bit(1), bit(2), bit(3), bit(4), bit(5))
            val normalApp = mask and 48 == 0
            assertEquals("memory with $mask", normalApp && mask and 3 == 3, result.ram)
            assertEquals("network with $mask", normalApp && mask and 12 == 12, result.speed)
            assertEquals(result.ram || result.speed, result.visible)
        }
    }

    @Test fun upgradingWithBothDesktopReadoutsEnabledDoesNotRequestAWindow() {
        assertFalse(StatusScope.resolve(true, false, true, false, false, false).visible)
    }
}
