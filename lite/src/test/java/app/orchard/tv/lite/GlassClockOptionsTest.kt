package app.orchard.tv.lite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GlassClockOptionsTest {
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun sliderOkDrawsASoftRimAndKeepsLeftRightInAdjustmentMode() {
        val context = RuntimeEnvironment.getApplication()
        Ui.init(context)
        for (icon in listOf(Glyph.HaloVolume, Glyph.HaloBrightness)) {
            var value = 97
            val slider = SliderRow(context, { icon }, { value to 100 }, { value = it },
                { level, _ -> level.toString() }, requireConfirm = true)
            slider.controlCenterGlass = true
            slider.focusedLook = true
            val w = Ui.pxi(230f)
            val h = Ui.pxi(50f)
            slider.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            slider.layout(0, 0, w, h)
            val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image)
            val blue = Color.rgb(81, 122, 226)
            try {
                assertFalse(slider.side(-1))
                slider.click()
                assertTrue(slider.side(-1))
                assertEquals(96, value)
                slider.draw(canvas)
                assertEquals(blue, image.getPixel(w / 2, 0))
                val cap = image.getPixel(0, h / 2)
                assertTrue(kotlin.math.abs(Color.red(cap) - Color.red(blue)) <= 8)
                assertTrue(kotlin.math.abs(Color.green(cap) - Color.green(blue)) <= 8)
                assertTrue(kotlin.math.abs(Color.blue(cap) - Color.blue(blue)) <= 8)
                assertEquals(0, Color.alpha(image.getPixel(0, 0)))
                // At 10% below the top the reference slider starts roughly 12% of its
                // height from the left. Check both sides of this curve, including the
                // area that used to be clipped by the previous semicircular cap.
                val y = (h * .10f).toInt()
                assertEquals(0, Color.alpha(image.getPixel((h * .05f).toInt(), y)))
                assertEquals(255, Color.alpha(image.getPixel((h * .16f).toInt(), y)))
                slider.click()
                assertFalse(slider.side(-1))
                image.eraseColor(Color.TRANSPARENT)
                slider.draw(canvas)
                assertEquals(Color.WHITE, image.getPixel(w / 2, 0))
            } finally {
                image.recycle()
            }
        }
    }

    @Test fun addedChoicesPersistWithoutChangingTheSecondsSwitch() {
        val context = RuntimeEnvironment.getApplication()
        // Robolectric may reuse the singleton while replacing the Application between tests.
        LiteSettings::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(LiteSettings, null)
        LiteSettings.init(context)
        LiteSettings.chooseFocusStyle(FocusStyle.Magic)
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        assertEquals("magic", prefs.getString("focus_style", null))
        LiteSettings.chooseFocusStyle(FocusStyle.LiquidSlide)
        assertEquals(FocusStyle.LiquidSlide, FocusStyle.of(prefs.getString("focus_style", null)))
        LiteSettings.chooseFlipClockSeconds(false)
        prefs.edit().putInt("flip_clock_seconds_style", 1).commit()
        assertFalse(LiteSettings.flipClockMagic)
        LiteSettings.chooseFlipClockMagic(true)
        assertTrue(prefs.getBoolean("flip_clock_magic", false))
        assertFalse(LiteSettings.flipClockSeconds)
        LiteSettings.chooseFlipClockSeconds(true)
        LiteSettings.chooseFlipClockMagic(false)
        assertFalse(prefs.getBoolean("flip_clock_magic", true))
        assertTrue(LiteSettings.flipClockSeconds)
        assertTrue(prefs.getBoolean("flip_clock_seconds", false))
    }
}
