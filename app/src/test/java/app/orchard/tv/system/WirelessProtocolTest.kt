package app.orchard.tv.system

import app.orchard.tv.CcPage
import app.orchard.tv.Overlay
import app.orchard.tv.R
import org.junit.Assert.*
import org.junit.Test

class WirelessProtocolTest {
    @Test fun codeAndPortsAreStrict() {
        assertTrue(WirelessProtocol.validCode("001029"))
        for (bad in listOf("12345", "1234567", "12345 ", "１２３４５６", "12a456"))
            assertFalse(WirelessProtocol.validCode(bad))
        for (bad in listOf("0", "-1", "65536", "80;ls", "12.3"))
            assertNull(LocalAdbEndpoints.port(bad))
        assertEquals(65535, LocalAdbEndpoints.port("65535"))
    }

    @Test fun restrictOperationsToCallerAndEdition() {
        val wire = WirelessProtocol
        for (op in listOf("Usage", "Overlay", "Notifications", "shell:ls", "CoocaaAutoStart"))
            assertNull(wire.operation(op, wire.LITE, 10123, true, null))
        assertNull(wire.operation("shell:ls", wire.STANDARD, 10123, true, null))
        assertTrue(runCatching { wire.operation("Usage", "other.pkg", 10123, true, null) }.isFailure)
        assertEquals("shell:appops set --user 1 app.halotv.launcher WRITE_SETTINGS ignore",
            wire.operation("Brightness", wire.STANDARD, 110123, false, null))
    }

    @Test fun restoreSettingsAndPreserveHomeNavigation() {
        val editor = Overlay.ControlCenter(fromSettings = true).back() as Overlay.Wallpaper
        assertEquals(4, editor.category)
        assertEquals(R.string.v5_edit, editor.initialRow)
        val update = Overlay.ControlCenter(CcPage.Update, fromSettings = true).back() as Overlay.Wallpaper
        assertEquals(7, update.category)
        assertEquals(R.string.halo_update_manage, update.initialRow)
        assertEquals(Overlay.None, Overlay.ControlCenter().back())
        assertEquals(CcPage.Main, (Overlay.ControlCenter(CcPage.Update).back() as Overlay.ControlCenter).page)
    }
}
