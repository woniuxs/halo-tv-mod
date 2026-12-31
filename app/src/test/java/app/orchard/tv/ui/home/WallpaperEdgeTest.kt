package app.orchard.tv.ui.home

import android.graphics.Bitmap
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
class WallpaperEdgeTest {
    @Test fun fullSizeDecodeForSmallGlassReleasesSourceAndReturnsUsablePixels() {
        val original = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        original.eraseColor(Color.BLUE)
        val glass = requireNotNull(prepareDecodedWallpaperFrame(original, 320, 180))
        assertTrue(original.isRecycled)
        assertEquals(320, glass.width)
        assertEquals(180, glass.height)
        assertEquals(Bitmap.Config.ARGB_8888, glass.config)
        assertEquals(Color.BLUE, glass.getPixel(10, 10))
        assertTrue(glass.isMutable)
        glass.recycle()
    }

    @Test fun compatibleDarkFrameIsReusedAndCorruptGreenFrameIsDiscarded() {
        val frame = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        frame.eraseColor(Color.BLACK)
        assertSame(frame, prepareDecodedWallpaperFrame(frame, 160, 90))
        assertFalse(frame.isRecycled)
        frame.eraseColor(Color.GREEN)
        assertNull(prepareDecodedWallpaperFrame(frame, 160, 90))
        assertTrue(frame.isRecycled)
    }

    @Test fun immutableDecoderFrameIsReplacedEvenWhenItAlreadyFits() {
        val source = Bitmap.createBitmap(IntArray(160 * 90) { Color.RED }, 160, 90, Bitmap.Config.ARGB_8888)
        assertFalse(source.isMutable)
        val frame = requireNotNull(prepareDecodedWallpaperFrame(source, 160, 90))
        assertTrue(source.isRecycled)
        assertTrue(frame.isMutable)
        assertEquals(Color.RED, frame.getPixel(0, 0))
        frame.recycle()
    }

    @Test fun narrowCorruptEdgeIsRejectedWhileTexturedGreenEdgesRemainUsable() {
        val b = Bitmap.createBitmap(160, 90, Bitmap.Config.ARGB_8888)
        for (x in 0 until b.width) for (y in 0 until b.height)
            b.setPixel(x, y, if (x < 150) Color.rgb(80 + x, 80, 92) else Color.GREEN)
        assertEquals("green", unreadable(b))
        for (x in 150 until b.width) for (y in 0 until b.height) b.setPixel(x, y, Color.rgb(0, 130 + y, 0))
        assertNull(unreadable(b))
    }
}
