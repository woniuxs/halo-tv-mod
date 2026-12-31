package app.orchard.tv

import app.orchard.tv.settings.RestrictedKind
import app.orchard.tv.ui.home.PinMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayBackgroundTest {
    @Test fun fullScreenPagesAndTheirPinUseTheSettingsBackground() {
        val pages = listOf(Overlay.Wallpaper(), Overlay.WallpaperPicker(), Overlay.WallpaperPicker(localVideos = true),
            Overlay.Kids(RestrictedKind.Kids), Overlay.HiddenApps, Overlay.Support())
        for (page in pages) {
            assertTrue(page.usesSettingsBackground)
            assertTrue(Overlay.Pin(PinMode.Verify, cancelTo = page) {}.usesSettingsBackground)
        }
    }

    @Test fun desktopPanelsAndTheirPinUseTheDesktopSurface() {
        for (page in CcPage.entries) {
            val controlCenter = Overlay.ControlCenter(page)
            assertFalse(controlCenter.usesSettingsBackground)
            assertFalse(Overlay.Pin(PinMode.Verify, cancelTo = controlCenter) {}.usesSettingsBackground)
        }
        assertFalse(Overlay.Power.usesSettingsBackground)
        assertFalse(Overlay.PhoneSettings.usesSettingsBackground)
    }
}
