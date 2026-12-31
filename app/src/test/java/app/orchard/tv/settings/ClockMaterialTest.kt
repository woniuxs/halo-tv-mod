package app.orchard.tv.settings

import android.content.Context
import androidx.compose.ui.graphics.Color
import app.orchard.tv.ui.home.detailInk
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import app.orchard.tv.ui.home.clockFinish
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ClockMaterialTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun restart() {
        ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
        AerialSettings.init(context)
    }
    @Before @After fun reset() {
        ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
        prefs.edit().clear().commit()
    }

    @Test fun freshAndUpgradedProfilesDefaultToGlassWithoutWriting() {
        restart()
        assertEquals(ClockMaterial.Glass, AerialSettings.clockMaterial)
        assertFalse(prefs.contains(ClockMaterial.PREF))
        prefs.edit().putInt("clock_position", 2).putInt("clock_text_color", 1)
            .putBoolean("clock_light", true).putInt("clock_size_mode_v2", 2).commit()
        restart()
        val before = prefs.all
        AerialSettings.chooseClockMaterial(ClockMaterial.Glass)
        assertEquals(before, prefs.all)
        AerialSettings.chooseClockMaterial(ClockMaterial.Frosted)
        assertEquals(before + (ClockMaterial.PREF to "frosted"), prefs.all)
        restart()
        assertEquals(ClockMaterial.Frosted, AerialSettings.clockMaterial)
        assertEquals(2, AerialSettings.clockPosition)
        assertEquals(1, AerialSettings.clockTextColor)
        assertEquals(2, AerialSettings.clockSizeMode)
        assertTrue(AerialSettings.clockLight)
        AerialSettings.chooseClockMaterial(ClockMaterial.Glass)
        restart()
        assertEquals(ClockMaterial.Glass, AerialSettings.clockMaterial)
        assertEquals("glass", prefs.getString(ClockMaterial.PREF, null))
    }

    @Test fun badOrUnknownPreferenceCannotBlockHome() {
        prefs.edit().putString(ClockMaterial.PREF, "future").commit()
        restart()
        assertEquals(ClockMaterial.Glass, AerialSettings.clockMaterial)
        prefs.edit().putBoolean(ClockMaterial.PREF, false).commit()
        restart()
        assertEquals(ClockMaterial.Glass, AerialSettings.clockMaterial)
        AerialSettings.chooseClockMaterial(ClockMaterial.Frosted)
        assertEquals(ClockMaterial.Frosted, ClockMaterial.read(prefs))
    }

    @Test fun compactClockAndWeatherKeepTintAndHighOpacity() {
        for (color in listOf(Color.White, Color.Black, Color(0xFF252A30), Color(0xFFF3E6DA))) {
            val detail = ClockMaterial.Glass.detailInk(color)
            assertTrue(detail.alpha >= .9f && detail.alpha <= .97f)
            assertEquals(color, detail.copy(alpha = 1f))
            assertEquals(color, ClockMaterial.Frosted.detailInk(color))
        }
    }

    @Test fun glassUsesOneNativeFillWithNoHaloAndUnchangedMetrics() {
        for (ink in listOf(Color.Black, Color.White, Color(0xFF66D9AF))) {
            val base = TextStyle(color = ink, fontSize = 76.sp, lineHeight = 83.sp,
                shadow = Shadow(Color.Black, blurRadius = 8f))
            val glass = base.clockFinish(ClockMaterial.Glass, ink, flat = false, moving = false)
            assertNotNull(glass.brush)
            assertNull(glass.shadow)
            assertEquals(base.fontSize, glass.fontSize)
            assertEquals(base.lineHeight, glass.lineHeight)
            val frost = base.clockFinish(ClockMaterial.Frosted, ink, flat = false, moving = false)
            assertNotEquals(frost.brush, glass.brush)
            assertEquals(base.shadow, frost.shadow)
        }
    }

    @Test fun staticAndMovingClocksDoNotNeedAShader() {
        for (m in ClockMaterial.entries) {
            val base = TextStyle(color = Color.White)
            assertSame(base, base.clockFinish(m, Color.White, flat = false, moving = true))
            val reduced = base.clockFinish(m, Color.White, flat = true, moving = false)
            assertNull(reduced.brush)
            assertTrue(reduced.color.alpha >= .85f)
        }
    }
}
