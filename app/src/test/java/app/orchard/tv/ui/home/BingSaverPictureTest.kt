package app.orchard.tv.ui.home

import android.graphics.Bitmap
import java.io.IOException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BingSaverPictureTest {
    @get:Rule val cache = TemporaryFolder()
    private val incoming = Triple(byteArrayOf(1, 2), "caption", "2026-12-25")
    private fun frame() = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888)

    @Test fun offlineFallbackIsDiscardedWhenTheNetworkWins() = runBlocking {
        val abandoned = frame()
        assertNull(readBingSaverPicture(cache.root, { false }, { abandoned }))
        assertTrue(abandoned.isRecycled)
    }

    @Test fun cancellationOrCacheFailureNeverPublishesTheDecode() = runBlocking {
        val cancelled = frame()
        val job = launch {
            readBingSaverPicture(cache.root, { true }, {
                currentCoroutineContext().cancel()
                cancelled
            }, incoming)
        }
        job.join()
        assertTrue(job.isCancelled)
        assertTrue(cancelled.isRecycled)
        assertTrue(cache.root.listFiles()!!.isEmpty())

        val failed = frame()
        cache.newFolder("bing-saver-current.txt")
        try {
            readBingSaverPicture(cache.root, { true }, { failed }, incoming)
            fail("The caption path is not a writable file")
        } catch (_: IOException) {
            assertTrue(failed.isRecycled)
            assertFalse(cache.root.listFiles()!!.any { it.name.endsWith(".part") })
        }
    }

    @Test fun publishedSlideAndCachedCopyStayReadable() = runBlocking {
        val current = frame()
        val offline = frame()
        var date = ""
        val result = readBingSaverPicture(cache.root, { true }, { current }, incoming) { date = it }
        assertSame(current, result?.first)
        assertEquals(incoming.third, date)
        val cached = readBingSaverPicture(cache.root, { true }, {
            assertArrayEquals(incoming.first, it.readBytes())
            offline
        })
        assertEquals(incoming.second, cached?.second)
        assertSame(offline, cached?.first)
        assertFalse(current.isRecycled)
        assertFalse(offline.isRecycled)
        current.recycle()
        offline.recycle()
    }
}
