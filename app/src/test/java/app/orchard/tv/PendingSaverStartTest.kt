package app.orchard.tv

import android.os.Handler
import android.os.Looper
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class PendingSaverStartTest {
    private val clock = shadowOf(Looper.getMainLooper())
    private val handler = Handler(Looper.getMainLooper())
    private var starts = 0
    private val request = PendingSaverStart(handler) { starts++ }

    @Test fun laterKeyOrPauseCancelsOnlyTheManualStart() {
        var other = 0
        handler.postDelayed({ other++ }, 200)
        request.schedule()
        clock.idleFor(100, TimeUnit.MILLISECONDS)
        request.cancel()
        clock.idleFor(180, TimeUnit.MILLISECONDS)
        assertEquals(0, starts)
        assertEquals(1, other)
    }

    @Test fun newInputEvenJustBeforeTheDeadlineStopsTheOldRequest() {
        for (delay in listOf(0L, 50L, 100L, 149L)) {
            request.schedule()
            clock.idleFor(delay, TimeUnit.MILLISECONDS)
            request.cancel()
            clock.idleFor(200, TimeUnit.MILLISECONDS)
            assertEquals(0, starts)
        }
        request.schedule()
        clock.idleFor(150, TimeUnit.MILLISECONDS)
        assertEquals(1, starts)
    }

    @Test fun repeatedBackStartsOnceAfterLatestRequest() {
        request.schedule()
        clock.idleFor(100, TimeUnit.MILLISECONDS)
        request.schedule()
        clock.idleFor(100, TimeUnit.MILLISECONDS)
        assertEquals(0, starts)
        clock.idleFor(55, TimeUnit.MILLISECONDS)
        assertEquals(1, starts)
        request.schedule()
        clock.idleFor(200, TimeUnit.MILLISECONDS)
        assertEquals(2, starts)
    }
}
