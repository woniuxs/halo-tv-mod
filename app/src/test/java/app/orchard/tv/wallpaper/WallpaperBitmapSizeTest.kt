package app.orchard.tv.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class WallpaperBitmapSizeTest {
    @Test fun limitsStaticWallpapersOnMemoryConstrainedTvsAndKeepsTheAspectRatio() {
        assertEquals(1920 to 1080, wallpaperBitmapSize(3840, 2160, 256, lowRam = false, static = true))
        assertEquals(3840 to 2160, wallpaperBitmapSize(3840, 2160, 512, lowRam = false, static = true))
        assertEquals(1080 to 1920, wallpaperBitmapSize(2160, 3840, 512, lowRam = true, static = true))
    }

    @Test fun retriesAnAllocationFailureDuringTheBakeAtHalfResolutionOnlyOnce() {
        val attempts = mutableListOf<Pair<Int, Int>>()
        val result = retryWallpaperAllocation(3840, 2160, { w, h -> assertEquals(1920 to 1080, w to h) }) { w, h ->
            attempts.add(w to h)
            if (attempts.size == 1) throw OutOfMemoryError()
            w to h
        }
        assertEquals(listOf(3840 to 2160, 1920 to 1080), attempts)
        assertEquals(1920 to 1080, result)
        val failure = OutOfMemoryError()
        var retries = 0
        assertSame(failure, assertThrows(OutOfMemoryError::class.java) {
            retryWallpaperAllocation(3840, 2160, { _, _ -> retries++ }) { _, _ -> throw failure }
        })
        assertEquals(1, retries)
    }

    @Test fun saverRetriesAllocationOnceThenKeepsItsPreviousPicture() {
        val failures = mutableListOf<Throwable>()
        val result = wallpaperPictureOrNull(3840, 2160, { failures.add(it) }) { w, h ->
            if (w == 3840) throw OutOfMemoryError()
            w to h
        }
        assertEquals(1920 to 1080, result)
        assertEquals(0, failures.size)
        var calls = 0
        val failure = OutOfMemoryError()
        assertNull(wallpaperPictureOrNull<Int>(3840, 2160, { failures.add(it) }) { _, _ -> calls++; throw failure })
        assertEquals(2, calls)
        assertSame(failure, failures.single())
    }

    @Test fun saverSkipsBadInputButNeverSwallowsCancellation() {
        val invalid = IllegalArgumentException("corrupt image")
        assertNull(wallpaperPictureOrNull<Int>(1920, 1080, { assertSame(invalid, it) }) { _, _ -> throw invalid })
        val stop = java.util.concurrent.CancellationException()
        assertSame(stop, assertThrows(java.util.concurrent.CancellationException::class.java) {
            wallpaperPictureOrNull<Int>(1920, 1080, { throw AssertionError(it) }) { _, _ -> throw stop }
        })
    }

    @Test fun middleTierRetainsExtraDetailAndOversizeWindowsStayBounded() {
        assertEquals(2560 to 1440, wallpaperBitmapSize(3840, 2160, 320, false, true))
        assertEquals(2560 to 1440, wallpaperBitmapSize(3840, 2160, 256, false, false))
        assertEquals(3840 to 2160, wallpaperBitmapSize(7680, 4320, 512, false, true))
        assertEquals(1280 to 720, wallpaperBitmapSize(1280, 720, 128, true, true))
    }
}
