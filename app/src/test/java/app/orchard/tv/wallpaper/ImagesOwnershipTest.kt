package app.orchard.tv.wallpaper

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ImagesOwnershipTest {
    @Test fun cancellationAfterDecodeReleasesBothPrivateBitmaps() = runBlocking {
        val home = Bitmap.createBitmap(128, 72, Bitmap.Config.ARGB_8888)
        val glass = Images.frost(home)
        val job = launch {
            takeWallpaperResult<Triple<String, Bitmap, Bitmap>>(Dispatchers.Default,
                current = { true },
                discard = { (_, a, b) -> a.recycle(); b.recycle() }
            ) {
                currentCoroutineContext().cancel()
                Triple("wallpaper", home, glass)
            }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertTrue(home.isRecycled)
        assertTrue(glass.isRecycled)
    }

    @Test fun onlyUnpublishedGlassIsRecycledWhenTheFilmChanges() = runBlocking {
        val source = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        val rejected = Images.frost(source)
        assertNull(takeWallpaperResult(Dispatchers.Default, { false }, Bitmap::recycle) { rejected })
        assertTrue(rejected.isRecycled)
        assertFalse(source.isRecycled)
        val published = Images.frost(source)
        assertSame(published, takeWallpaperResult(Dispatchers.Default, { true }, Bitmap::recycle) { published })
        assertFalse(published.isRecycled)
        assertFalse(source.isRecycled)
        published.recycle()
        source.recycle()
    }

    @Test fun frostingAnAlreadySmallVideoFrameNeverRecyclesTheRetainedInput() {
        val frame = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        frame.eraseColor(Color.MAGENTA)
        val first = Images.frost(frame)
        assertFalse(frame.isRecycled)
        assertEquals(Color.MAGENTA, frame.getPixel(0, 0))
        val second = Images.frost(frame)
        assertFalse(frame.isRecycled)
        assertNotSame(frame, first); assertNotSame(frame, second)
        first.recycle(); second.recycle(); frame.recycle()
    }
    @Test fun fullSizePhotoRemainsAvailableAfterItsGlassIsPrepared() {
        val frame = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val frost = Images.frost(frame)
        assertFalse(frame.isRecycled)
        assertEquals(320, frost.width); assertEquals(180, frost.height)
        frost.recycle(); frame.recycle()
    }

    @Test fun wholePhotoKeepsTheWindowDimensionsWithoutTakingOwnershipOfTheSource() {
        for ((w, h) in listOf(640 to 360, 360 to 640)) {
            val original = Bitmap.createBitmap(h, w, Bitmap.Config.ARGB_8888)
            val result = Images.fitWhole(original, w, h)
            assertEquals(w, result.width)
            assertEquals(h, result.height)
            assertFalse(original.isRecycled)
            assertNotSame(original, result)
            result.recycle()
            original.recycle()
        }
    }

    @Test fun portraitFrostFollowsTheWindowAndPreservesTheSource() {
        val frame = Bitmap.createBitmap(180, 320, Bitmap.Config.ARGB_8888)
        frame.eraseColor(Color.CYAN)
        val frost = Images.frost(frame)
        assertEquals(180, frost.width); assertEquals(320, frost.height)
        assertNotSame(frame, frost)
        assertFalse(frame.isRecycled)
        assertEquals(Color.CYAN, frame.getPixel(0, 0))
        frost.recycle(); frame.recycle()
    }
}
