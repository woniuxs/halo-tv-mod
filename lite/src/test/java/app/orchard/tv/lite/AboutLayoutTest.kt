package app.orchard.tv.lite

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "zh-w960dp-h540dp-land-xhdpi")
class AboutLayoutTest {
    @Test fun phoneSettingsDoesNotTakeSpaceInAboutOrNeighboringCategories() {
        val context = RuntimeEnvironment.getApplication()
        Ui.init(context); LiteSettings.init(context)
        val panel = Personalize(context, close = {}, hiddenCount = 0, onWallpaper = {}, onLayout = {}, onHidden = {}, onHomeLock = {}, onBing = {}, onLocalPhotos = {}, onWeatherCity = {}, onSaverNow = {}, onPin = {}, initialTab = 6, onKids = {})
        fun find(view: View): LitePhoneCard? {
            if (view is LitePhoneCard) return view
            if (view is ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
            return null
        }
        assertNull(find(panel))
        val width = View.MeasureSpec.makeMeasureSpec(Ui.screenW, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(Ui.screenH, View.MeasureSpec.EXACTLY)
        panel.measure(width, height)
        panel.layout(0, 0, Ui.screenW, Ui.screenH)
        assertTrue("About content exceeds viewport", requireNotNull(panel.scroller).measuredHeight <= panel.viewport)
        repeat(7) { panel.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)) }
        assertNull(find(panel))
        assertEquals(context.getString(R.string.look_profile), (panel.focused as MenuRow).text)
        panel.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(context.getString(R.string.cx_phone), (panel.focused as MenuRow).text)
        assertNotNull(find(panel))
        panel.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
        panel.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        assertEquals(context.getString(R.string.cx_phone), (panel.focused as MenuRow).text)
        repeat(6) { panel.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)) }
        assertNull(find(panel))
        assertEquals(context.getString(R.string.look_system), (panel.focused as MenuRow).text)
    }
}
