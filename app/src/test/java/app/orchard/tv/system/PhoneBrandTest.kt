package app.orchard.tv.system

import app.orchard.tv.R
import android.graphics.BitmapFactory
import android.util.DisplayMetrics
import android.util.TypedValue
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PhoneBrandTest {
    @Test fun sharedPngAndLauncherAreBothReadable() {
        val resources = RuntimeEnvironment.getApplication().resources
        val png = app.orchard.tv.wallpaper.openPhoneLogo(RuntimeEnvironment.getApplication()).use { BitmapFactory.decodeStream(it) }
        assertEquals(96, png.width)
        assertEquals(96, png.height)
        png.recycle()
        val icon = TypedValue()
        resources.getValueForDensity(R.mipmap.ic_launcher, DisplayMetrics.DENSITY_XHIGH, icon, true)
        assertTrue(icon.string.toString().endsWith(".xml"))
        assertNotNull(resources.getDrawable(R.mipmap.ic_launcher, null))
    }
}
