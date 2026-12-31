package app.orchard.tv.ui.home

import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import app.orchard.tv.settings.DockSize
import app.orchard.tv.settings.FocusStyle
import app.orchard.tv.system.FocusOptics
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FocusOpticsTest {
    @Test fun stylesRemainDistinctAfterTheSlideAcrossEveryShape() {
        for (dp in listOf(4f / 3f, 2f, 4f)) for (shape in 0..2) {
            val w = if (shape == 0) 124 else 76
            val h = if (shape == 0) 70 else 76
            val radius = DockSize.corner(w.toFloat(), shape) * dp
            fun art(style: FocusStyle) = focusArtwork(style, (w * dp).toInt(), (h * dp).toInt(), radius, dp).asAndroidBitmap()
            val high = art(FocusStyle.HighContrast)
            val clear = art(FocusStyle.LiquidSlide)
            val x = high.width / 2
            val pad = FocusOptics.padding(dp)
            for (image in listOf(high, clear)) {
                assertEquals(0, image.getPixel(x, image.height / 2))
                assertEquals(0, image.getPixel(0, 0))
                assertTrue((0..pad).any { Color.alpha(image.getPixel(x, it)) > 90 })
            }
            val rail = (0 until pad).map { high.getPixel(x, it) }
            assertTrue(rail.count { Color.red(it) >= 230 && Color.alpha(it) > 224 } >= (dp*1.5f).toInt())
            assertTrue(rail.count { Color.alpha(it)>0 } <= kotlin.math.ceil(3.4f*dp).toInt()+1)
            assertTrue(rail.any { Color.red(it) < 100 && Color.alpha(it) > 30 })
            assertFalse(high.sameAs(clear))
            val pixels = IntArray(clear.width * clear.height)
            clear.getPixels(pixels, 0, clear.width, 0, 0, clear.width, clear.height)
            assertTrue(pixels.all { Color.red(it) == Color.green(it) && Color.green(it) == Color.blue(it) })
            // Only a hairline touches the artwork. There is no separate indicator below it.
            for (y in (clear.height - pad + kotlin.math.ceil(2f * dp).toInt()) until clear.height) {
                for (column in 0 until clear.width) assertEquals(0, clear.getPixel(column, y))
            }
            assertSame(clear, art(FocusStyle.LiquidSlide))
        }
    }

    @Test fun largestOuterRailFitsEvenAtAnInwardZoomedEndTile() {
        for (count in DockSize.HOME_COLUMNS) for (size in 0..2) for (shape in 0..2) {
            val w = DockSize.tileWidth(960f, count, size, shape)
            val gap = DockSize.tileGap(960f, count, size, shape)
            val remaining = gap - w * (DockSize.FOCUS_SCALE - 1f)
            assertTrue(remaining >= 8f * DockSize.FOCUS_SCALE)
        }
    }
}
