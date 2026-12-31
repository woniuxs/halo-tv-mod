package app.orchard.tv.settings

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.After
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GlassClockOptionsTest {
    @Before fun freshSettings() { ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false) }
    @After fun releaseSettings() { ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false) }
    @Test fun lightAndClearGlassRemainSeparateAndSecondsStyleDoesNotEnableSeconds() {
        val context = RuntimeEnvironment.getApplication()
        AerialSettings.init(context)
        AerialSettings.chooseFocusStyle(FocusStyle.Magic)
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        assertEquals("magic", prefs.getString("focus_style", null))
        assertEquals(FocusStyle.LiquidSlide, FocusStyle.of("liquid_slide"))
        assertFalse(FocusStyle.Magic.sliding)
        assertTrue(FocusStyle.LiquidSlide.sliding)
        assertFalse(FocusStyle.HighContrast.sliding)
        AerialSettings.chooseFlipClockSeconds(false)
        prefs.edit().putInt("flip_clock_seconds_style", 1).commit()
        assertFalse(AerialSettings.flipClockMagic)
        AerialSettings.chooseFlipClockMagic(true)
        assertTrue(prefs.getBoolean("flip_clock_magic", false))
        assertFalse(AerialSettings.flipClockSeconds)
        AerialSettings.chooseFlipClockSeconds(true)
        AerialSettings.chooseFlipClockMagic(false)
        assertFalse(prefs.getBoolean("flip_clock_magic", true))
        assertTrue(AerialSettings.flipClockSeconds)
        assertTrue(prefs.getBoolean("flip_clock_seconds", false))
    }
}
