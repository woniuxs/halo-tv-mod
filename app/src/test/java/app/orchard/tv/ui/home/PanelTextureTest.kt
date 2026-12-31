package app.orchard.tv.ui.home

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PanelTextureTest {
    private fun sample() = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)

    @Test fun closeBeforeCaptureReleasesLateFrame() = runBlocking {
        lateinit var ready: (Bitmap?) -> Unit
        val opening = launch(start = CoroutineStart.UNDISPATCHED) {
            buildPanelTexture({ ready = it }) { error("closed panels must not render") }
        }
        opening.cancelAndJoin()
        val frame = sample()
        ready(frame)
        assertTrue(frame.isRecycled)
    }

    @Test fun closeBetweenCaptureAndDispatchReleasesFrame() = runBlocking {
        lateinit var ready: (Bitmap?) -> Unit
        val frame = sample()
        val opening = launch(start = CoroutineStart.UNDISPATCHED) {
            buildPanelTexture({ ready = it }) { error("already closed") }
        }
        ready(frame)
        opening.cancelAndJoin()
        assertTrue(frame.isRecycled)
    }

    @Test fun closeDuringRenderWaitsForWorkerBeforeRecycling() = runBlocking {
        val frame = sample()
        val started = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        val opening = launch {
            buildPanelTexture({ it(frame) }) { source ->
                started.complete(Unit)
                check(release.await(5, java.util.concurrent.TimeUnit.SECONDS))
                check(!source!!.isRecycled)
                source
            }
        }
        started.await()
        opening.cancel()
        release.countDown()
        opening.join()
        assertTrue(frame.isRecycled)
    }

    @Test fun visibleTextureIsNeverRecycledByTheProducer() = runBlocking {
        val frame = sample()
        val delivered = buildPanelTexture({ it(frame) }) { it!! }
        assertSame(frame, delivered.asAndroidBitmap())
        assertFalse(frame.isRecycled)
        val fallback = buildPanelTexture { sample() }
        assertFalse(fallback.asAndroidBitmap().isRecycled)
    }
}
