package app.orchard.tv.lite

import android.graphics.Color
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
    @Test fun folderAndShelfReuseFramesWithoutMixingStylesOrTheMoveIndicator() {
        val high = Shapes.focus(208, 116, 42f, 2f, FocusOptics.Contrast)
        val glass = Shapes.focus(208, 116, 42f, 2f, FocusOptics.Clear)
        assertSame(glass, Shapes.focus(208, 116, 42f, 2f, FocusOptics.Clear))
        assertFalse(high.image.sameAs(glass.image))
        for (frame in listOf(high, glass)) {
            assertEquals(16f, frame.ext, .001f)
            assertEquals(0, frame.image.getPixel(120, 74))
            assertTrue((0..16).any { Color.alpha(frame.image.getPixel(120, it)) > 180 })
        }
        val move = Shapes.moveRing(208, 116, 42f, 10f, 6f, 2f)
        assertTrue((0 until move.ext.toInt()).any {
            val px = move.image.getPixel(move.image.width / 2, it)
            Color.red(px) > 210 && Color.blue(px) < 50
        })
    }
}
