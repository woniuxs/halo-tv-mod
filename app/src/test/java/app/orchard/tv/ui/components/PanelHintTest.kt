package app.orchard.tv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PanelHintTest {
    @Test fun reportsOnlyPlausibleDimensionsAndNeverRawFirmwareText() {
        assertEquals("3840x2160", app.orchard.tv.system.PanelInfo.panelDimensions(" 3840×2160 "))
        assertEquals("3840x2176", app.orchard.tv.system.PanelInfo.panelDimensions("3840x2176"))
        for (bad in listOf(null, "", "0x0", "1920", "3840x2160!", "99999x2160", "1080x001")) {
            assertNull(app.orchard.tv.system.PanelInfo.panelDimensions(bad))
        }
    }
}
