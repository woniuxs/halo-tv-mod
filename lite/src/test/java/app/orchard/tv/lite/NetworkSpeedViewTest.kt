package app.orchard.tv.lite

import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrafficStats

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class NetworkSpeedViewTest {
    @Test fun slowReadDoesNotQueueTicksOrRestartAnOldSession() {
        val app = RuntimeEnvironment.getApplication()
        Ui.init(app)
        val loop = shadowOf(Looper.getMainLooper())
        val pending = mutableListOf<Runnable>()
        val view = NetworkSpeedView(app) { pending.add(it) }
        try {
            view.setMonitoring(true)
            loop.idleFor(Duration.ofSeconds(5))
            assertEquals(1, pending.size)
            pending.removeAt(0).run()
            view.setMonitoring(false)
            view.setMonitoring(true)
            loop.idleFor(Duration.ofSeconds(3))
            assertEquals(1, pending.size)
            pending.removeAt(0).run()
            loop.idleFor(Duration.ofSeconds(1))
            assertEquals(1, pending.size)
            view.setMonitoring(false)
            pending.removeAt(0).run()
            loop.idleFor(Duration.ofSeconds(3))
            assertEquals(0, pending.size)
        } finally {
            view.setMonitoring(false)
        }
    }

    @Test fun updatesTheReadoutWithoutRelayoutAndStartsFreshAfterBeingHidden() {
        val app = RuntimeEnvironment.getApplication()
        Ui.init(app)
        val loop = shadowOf(Looper.getMainLooper())
        val view = NetworkSpeedView(app) { it.run() }
        val waiting = app.getString(R.string.halo_network_speed_waiting)
        fun reading(): String = AccessibilityNodeInfo.obtain().let {
            try {
                view.onInitializeAccessibilityNodeInfo(it)
                it.text.toString()
            } finally {
                it.recycle()
            }
        }

        try {
            ShadowTrafficStats.setTotalTxBytes(100)
            ShadowTrafficStats.setTotalRxBytes(200)
            view.setMonitoring(true)
            view.measure(View.MeasureSpec.makeMeasureSpec(110, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(19, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, 110, 19)
            assertEquals(waiting, reading())

            ShadowTrafficStats.setTotalTxBytes(1_600)
            ShadowTrafficStats.setTotalRxBytes(5_200)
            loop.idleFor(Duration.ofSeconds(1))
            val measured = NetworkSpeed(1_500, 5_000).compactLabel()
            assertEquals(measured, reading())
            assertFalse(view.isLayoutRequested)

            view.setMonitoring(false)
            ShadowTrafficStats.setTotalTxBytes(20_000)
            ShadowTrafficStats.setTotalRxBytes(40_000)
            loop.idleFor(Duration.ofSeconds(3))
            assertEquals(View.INVISIBLE, view.visibility)
            assertEquals(measured, reading())

            view.setMonitoring(true)
            assertEquals(waiting, reading())
        } finally {
            view.setMonitoring(false)
            ShadowTrafficStats.restoreDefaults()
        }
    }
}
