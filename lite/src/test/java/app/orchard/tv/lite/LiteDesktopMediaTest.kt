package app.orchard.tv.lite

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.media.AudioManager
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LiteDesktopMediaTest {
    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    @Before @After fun reset() {
        ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
        prefs.edit().clear().commit()
    }

    @Test fun oldLargeClockAndMutedSaverSurviveUpgradeAndCanBeAdjustedIndependently() {
        prefs.edit().putInt("clock_size_mode_v2", 2).commit()
        LiteSettings.init(app)
        assertFalse(LiteSettings.clockLight)
        assertFalse(LiteSettings.saverSound)
        LiteSettings.chooseClockLight(true)
        LiteSettings.chooseSaverSound(true)
        ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
        LiteSettings.init(app)
        assertTrue(LiteSettings.clockLight)
        assertEquals(2, LiteSettings.clockSizeMode)
        assertTrue(LiteSettings.saverSound)
        LiteSettings.chooseClockSizeMode(0)
        assertTrue(LiteSettings.clockLight)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun changingWeightKeepsDigitScaleBaselineAndHeaderHeight() {
        Ui.init(app)
        LiteSettings.init(app)
        LiteSettings.chooseShowHomeTime(true)
        LiteSettings.chooseShowHomeGreeting(false)
        val header = HaloClockView(app)
        header.sizeMode = 2
        header.layout(0, 0, 760, header.preferredHeight)
        val height = header.preferredHeight
        val digits = mutableListOf<Triple<Float, Float, android.graphics.Typeface?>>()
        val recorder = object : Canvas() {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                if (paint.textSize > Ui.px(50f)) digits += Triple(paint.textSize, y, paint.typeface)
            }
        }
        header.draw(recorder)
        LiteSettings.chooseClockLight(true)
        header.draw(recorder)
        assertEquals(2, digits.size)
        assertEquals(height, header.preferredHeight)
        assertEquals(digits[0].first, digits[1].first)
        assertEquals(digits[0].second, digits[1].second)
        assertNotEquals(digits[0].third, digits[1].third)
    }

    @Test fun noFocusIsRequestedWhileMusicIsPlaying() {
        val audio = shadowOf(app.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
        audio.setIsMusicActive(true)
        val gate = SaverAudio(app) { fail("No player should have started") }
        assertFalse(gate.acquire())
        gate.release()
        assertNull(audio.lastAudioFocusRequest)
    }
}
