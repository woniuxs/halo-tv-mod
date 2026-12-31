package app.orchard.tv.lite

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DockPlateEdgeTest {
    @Test fun dockHasATransparentBorderButOtherPanelsKeepTheirOriginalSize() {
        val src = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val rect = RectF(60f, 406f, 900f, 510f)
        val regular = Shapes.glass(src, 960, 540, rect, 42f, 1.2f, null)
        val padded = Shapes.glass(src, 960, 540, rect, 42f, 1.2f, null, gutter = DOCK_GUTTER)
        assertEquals(840, regular.width)
        assertEquals(104, regular.height)
        assertEquals(840 + 2 * DOCK_GUTTER, padded.width)
        assertEquals(104 + 2 * DOCK_GUTTER, padded.height)
        for (x in 0 until padded.width) {
            assertEquals(0, padded.getPixel(x, DOCK_GUTTER - 1))
            assertEquals(0, padded.getPixel(x, padded.height - DOCK_GUTTER))
        }
        for (y in 0 until padded.height) {
            assertEquals(0, padded.getPixel(DOCK_GUTTER - 1, y))
            assertEquals(0, padded.getPixel(padded.width - DOCK_GUTTER, y))
        }
        val wave = DockFocusWave()
        val dst = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        wave.draw(Canvas(dst), padded, 60f, 406f, 840f, 104f, 480f, 112f, 1f)
        assertEquals(regular.getPixel(420, 85), dst.getPixel(480, 491))
        assertTrue(Color.alpha(dst.getPixel(480, 401)) > 245)
        val blended = (391..460).count { x -> (394..407).any { y -> Color.alpha(dst.getPixel(x, y)) in 12..243 } }
        assertTrue("Only "+blended+" blended columns", blended > 42)
    }
}
