package app.orchard.tv.settings

import app.orchard.tv.system.DeviceCapacityDisplay
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceCapacityDisplayTest {
    @Test fun legacyBooleanKeepsCompactOrOff() {
        assertEquals(DeviceCapacityDisplay.Compact, DeviceCapacityDisplay.fromPreferences(-1, true))
        assertEquals(DeviceCapacityDisplay.Off, DeviceCapacityDisplay.fromPreferences(-1, false))
    }

    @Test fun savedPositionKeepsAllThreeModes() {
        assertEquals(DeviceCapacityDisplay.Off, DeviceCapacityDisplay.fromPreferences(0, true))
        assertEquals(DeviceCapacityDisplay.Detailed, DeviceCapacityDisplay.fromPreferences(1, false))
        assertEquals(DeviceCapacityDisplay.Compact, DeviceCapacityDisplay.fromPreferences(2, false))
    }

    @Test fun oldPhoneTogglePreservesDetailedWhenAlreadyVisible() {
        assertEquals(DeviceCapacityDisplay.Detailed, DeviceCapacityDisplay.Detailed.withVisibility(true))
        assertEquals(DeviceCapacityDisplay.Off, DeviceCapacityDisplay.Detailed.withVisibility(false))
        assertEquals(DeviceCapacityDisplay.Compact, DeviceCapacityDisplay.Off.withVisibility(true))
    }
}
