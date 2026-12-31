package app.orchard.tv.lite

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "zh-w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsBannerTest {
    @Test fun rolesMatchTheirPanesAndNeverStealClockOrCreditsSpace() {
        assertNull(SettingsBanner.forPage(2, 0))
        assertNull(SettingsBanner.forPage(6, 1))
        assertNull(SettingsBanner.forPage(11, 0))
        assertEquals(SettingsBanner.ARRANGE, SettingsBanner.forPage(1, 0))
        assertEquals(SettingsBanner.DOCK, SettingsBanner.forPage(1, 1))
        assertEquals(SettingsBanner.DOCK, SettingsBanner.forPage(1, 2))
        assertEquals(SettingsBanner.WEATHER, SettingsBanner.forPage(2, 1))
        assertEquals(SettingsBanner.FAMILY, SettingsBanner.forPage(9, 1))
        assertEquals(SettingsBanner.FAMILY, SettingsBanner.forPage(5, 0))
        assertEquals(SettingsBanner.PROFILE, SettingsBanner.forPage(13, 0))
        assertEquals(SettingsBanner.DESKTOP, SettingsBanner.forPage(7, 0))
        assertEquals(SettingsBanner.REMOTE, SettingsBanner.forPage(4, 0))
        assertEquals(SettingsBanner.ABOUT, SettingsBanner.forPage(6, 0))
    }

    @Test fun artCanArriveAfterMeasureAndAReleasedPhotoFallsBack() {
        val ctx = RuntimeEnvironment.getApplication()
        Ui.init(ctx)
        LiteSettings.init(ctx)
        val banner = HaloSettingsPreview(ctx, SettingsBanner.DESKTOP) { emptyList() }
        val w = Ui.pxi(616f)
        val h = Ui.pxi(84f)
        banner.layout(0, 0, w, h)
        val art = Bitmap.createBitmap(31, 19, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        banner.bind(art)
        banner.draw(canvas)
        val x = w * 7 / 10
        assertTrue(Color.red(out.getPixel(x, h / 2)) > 200)
        assertEquals(0, out.getPixel(0, 0))
        art.recycle()
        banner.draw(canvas)
        assertTrue(Color.blue(out.getPixel(x, h / 2)) > 60)
    }

    @Test fun changingCategoriesKeepsOnePinnedBannerAndEqualWidthTabs() {
        val ctx = RuntimeEnvironment.getApplication()
        Ui.init(ctx)
        LiteSettings.init(ctx)
        val panel = Personalize(ctx, close = {}, hiddenCount = 0, onWallpaper = {}, onLayout = {},
            onHidden = {}, onHomeLock = {}, onBing = {}, onLocalPhotos = {}, onWeatherCity = {}, onSaverNow = {},
            onPin = {}, onKids = {})
        fun key(code: Int) {
            panel.onKey(KeyEvent(KeyEvent.ACTION_DOWN, code))
            panel.onKey(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        fun read(): List<View> {
            panel.measure(View.MeasureSpec.makeMeasureSpec(Ui.screenW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Ui.screenH, View.MeasureSpec.EXACTLY))
            panel.layout(0, 0, Ui.screenW, Ui.screenH)
            val all = mutableListOf<View>()
            fun walk(view: View) {
                if (view.visibility == View.GONE) return
                all.add(view)
                if (view is ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
            walk(panel)
            return all
        }
        assertEquals(SettingsBanner.DESKTOP, read().filterIsInstance<HaloSettingsPreview>().single().kind)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(read().none { it is HaloSettingsPreview })
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        val controls = read()
        val art = controls.filterIsInstance<HaloSettingsPreview>().single()
        assertEquals(SettingsBanner.ARRANGE, art.kind)
        assertEquals(Ui.pxi(84f), art.height)
        val tabs = controls.filterIsInstance<SettingsPageTab>()
        assertEquals(3, tabs.size)
        assertTrue(tabs.maxOf { it.width } - tabs.minOf { it.width } <= 1)
        assertTrue(tabs.sumOf { it.width } > art.width * .90f)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        val appearance = read()
        val banner = appearance.filterIsInstance<HaloSettingsPreview>().single()
        assertEquals(Ui.pxi(84f), banner.height)
        val pane = appearance.filterIsInstance<Viewport>().single()
        assertTrue(pane.getChildAt(0).height <= pane.height)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        val before = panel.position
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        val close = read().filterIsInstance<android.widget.TextView>().single { it.text.toString() == "×" }
        assertEquals(Ui.pxi(34f), close.width)
        assertFalse(close.isFocusable)
        assertTrue(close.performClick())
        assertEquals(1, read().filterIsInstance<Viewport>().size)
        assertEquals(before, panel.position)
        key(KeyEvent.KEYCODE_DPAD_UP)
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        val management = read()
        assertEquals(4, management.filterIsInstance<SettingsValueControl>().size)
        val last = management.filterIsInstance<HaloSettingsPreview>().single()
        assertEquals(art.height, last.height)
        assertEquals(art.height, banner.height)
        assertEquals(pane.top, management.filterIsInstance<Viewport>().single().top)
        key(KeyEvent.KEYCODE_BACK)
        key(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(read().none { it is HaloSettingsPreview })
    }
}

