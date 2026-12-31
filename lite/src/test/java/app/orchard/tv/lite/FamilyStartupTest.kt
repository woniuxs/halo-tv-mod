package app.orchard.tv.lite

import android.content.Context
import android.os.PowerManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FamilyStartupTest {
    @Test fun onlyOnWakeAndNeverOverrideAnActiveChildSession() {
        val context = RuntimeEnvironment.getApplication()
        LiteSettings.init(context)
        Kids.init(context)
        val power = shadowOf(context.getSystemService(Context.POWER_SERVICE) as PowerManager)
        power.setIsInteractive(true)
        val elders = KidsKind.Elders
        val children = KidsKind.Kids
        Kids.chooseAllowed(emptyList(), elders)
        Kids.chooseStartup(elders)
        assertNull(Kids.startupKind)
        Kids.chooseAllowed(listOf("test.elders"), elders)
        Kids.chooseStartup(elders)
        assertFalse(Kids.active)
        assertFalse(Kids.enterOnPowerOn())
        BootOpen.noteScreenOff(context)
        power.setIsInteractive(false)
        assertFalse(Kids.enterOnPowerOn())
        power.setIsInteractive(true)
        assertTrue(Kids.enterOnPowerOn())
        assertTrue(Kids.elderHome)
        assertFalse(Kids.enterOnPowerOn())
        Kids.leave()
        assertEquals(elders, Kids.startupKind)
        assertFalse(Kids.enterOnPowerOn())
        Kids.chooseAllowed(listOf("test.kids"), children)
        Kids.chooseStartup(children)
        assertEquals(elders, Kids.startupKind)
        LiteSettings.choosePin("2580")
        Kids.chooseStartup(children)
        assertEquals(children, Kids.startupKind)
        BootOpen.noteScreenOff(context)
        assertTrue(Kids.enterOnPowerOn())
        assertTrue(Kids.kidsActive)
        Kids.chooseStartup(elders)
        BootOpen.noteScreenOff(context)
        assertTrue(Kids.enterOnPowerOn())
        assertTrue(Kids.kidsActive)
        Kids.leave()
        Kids.chooseAllowed(emptyList(), elders)
        assertNull(Kids.startupKind)
        BootOpen.noteScreenOff(context)
        assertFalse(Kids.enterOnPowerOn())
    }

    @Test fun networkShortcutKeepsTheLinkStateEvenWhenFocused() {
        assertEquals(Glyph.Offline, NetStatus(Glyph.Offline, "", 0f).shortcutGlyph)
        assertEquals(Glyph.Ethernet, NetStatus(Glyph.Ethernet, "", 1f).shortcutGlyph)
        assertEquals(Glyph.HaloNetwork, NetStatus(Glyph.Wifi, "", 1f).shortcutGlyph)
    }
}
