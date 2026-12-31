package app.orchard.tv.system

import android.os.Looper
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class SceneFrostTest {
    @Test fun hideCancelsSamplingAndResumeRetriesInvalidatedScene() {
        var windowState = View.VISIBLE
        val view = object : View(RuntimeEnvironment.getApplication()) {
            override fun isShown() = true
            override fun getWindowVisibility() = windowState
        }
        view.layout(0, 0, 640, 360)
        var draws = 0
        val frost = SceneFrost(view) { draws++ }
        val main = shadowOf(Looper.getMainLooper())
        frost.publish = { it.recycle() }
        frost.refresh()
        frost.pause()
        main.idleFor(Duration.ofMillis(600))
        assertEquals(0, draws)
        // A view can still report isShown() while another app covers its window.
        windowState = View.GONE
        frost.refresh()
        main.idleFor(Duration.ofMillis(600))
        assertEquals(0, draws)
        windowState = View.VISIBLE
        frost.resume()
        main.idleFor(Duration.ofMillis(600))
        assertEquals(1, draws)
        frost.refresh()
        frost.cancel()
        main.idleFor(Duration.ofMillis(600))
        assertEquals(1, draws)
    }
}
