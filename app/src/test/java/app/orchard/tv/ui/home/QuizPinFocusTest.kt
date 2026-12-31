package app.orchard.tv.ui.home

import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import app.orchard.tv.Overlay
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.KidsLock
import app.orchard.tv.settings.Restricted
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** Exercises the real native quiz + Compose PIN integration without a device or emulator. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-xhdpi")
class QuizPinFocusTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun timedRestKeepsParentActionAcrossDirectionsAndPinCancel() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java)
        val request = mutableStateOf<Overlay.Pin?>(null)
        val until = System.currentTimeMillis() + 300_000L
        try {
            compose.runOnUiThread {
                val activity = host.setup().get()
                AerialSettings.init(activity)
                Restricted.init(activity)
                AerialSettings.choosePin("1111")
                activity.setContent {
                    Box {
                        KidsLockScreen(KidsLock.Break(until), request.value != null,
                            onParent = { request.value = Overlay.Pin(PinMode.Verify) { fail("Unverified") } },
                            onLeave = { fail("Lock escaped") })
                        PinPad(request.value, isCurrent = { request.value === it }, onCancel = { request.value = null })
                    }
                }
            }
            compose.runOnUiThread { host.windowFocusChanged(true) }
            compose.waitForIdle()
            fun key(code: Int) {
                compose.runOnIdle {
                    val root = host.get().window.decorView
                    root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                    root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                }
                compose.waitForIdle()
            }
            for (code in 19..22) key(code)
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            compose.runOnIdle { assertNotNull(request.value) }
            compose.runOnUiThread { request.value = null }
            compose.waitForIdle()
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            compose.runOnIdle { assertNotNull(request.value) }
        } finally { compose.runOnUiThread { host.close() } }
    }

    @Test fun parentPinOwnsRemoteAfterSubmittingAnAnswerAndAfterCanceling() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java)
        val request = mutableStateOf<Overlay.Pin?>(null)
        var verified = 0
        try {
            compose.runOnUiThread {
                val activity = host.setup().get()
                AerialSettings.init(activity)
                Restricted.init(activity)
                AerialSettings.choosePin("1111")
                activity.setContent {
                    Box {
                        KidsLockScreen(KidsLock.Break(Long.MAX_VALUE), request.value != null,
                            onParent = { request.value = Overlay.Pin(PinMode.Verify) { verified++; request.value = null } },
                            onLeave = {})
                        PinPad(request.value, isCurrent = { request.value === it }, onCancel = { request.value = null })
                    }
                }
            }
            compose.waitForIdle()
            val root = host.get().window.decorView
            val quiz = findQuiz(root)!!
            fun key(code: Int) {
                compose.runOnIdle {
                    root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
                    root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
                }
                compose.waitForIdle()
            }
            repeat(3) { round ->
                compose.runOnIdle { quiz.findViewWithTag<View>("answer-0").performClick() }
                if (round > 0) {
                    compose.runOnIdle { quiz.findViewWithTag<View>("submit").performClick() }
                    compose.waitForIdle()
                    if (round == 1) {
                        compose.runOnIdle { quiz.findViewWithTag<View>("submit").performClick() }
                        compose.waitForIdle()
                    }
                }
                compose.runOnIdle { quiz.findViewWithTag<View>("parent").performClick() }
                compose.waitForIdle()
                compose.runOnIdle {
                    assertFalse(quiz.hasFocus())
                    quiz.onWindowFocusChanged(true)
                    assertFalse(quiz.findViewWithTag<View>("answer-0").requestFocus())
                }
                if (round == 0) {
                    key(KeyEvent.KEYCODE_BACK)
                    compose.runOnIdle { assertTrue(request.value == null); assertTrue(quiz.hasFocus()) }
                } else {
                    repeat(4) { key(KeyEvent.KEYCODE_DPAD_CENTER) }
                    val worker = ShadowLooper.getAllLoopers().single { it.thread.name == "HaloTV-PIN" }
                    shadowOf(worker).idle()
                    compose.runOnUiThread { shadowOf(Looper.getMainLooper()).idle() }
                    compose.runOnIdle { assertTrue("PIN must accept four remote OK presses", request.value == null) }
                }
            }
            assertEquals(2, verified)
        } finally { compose.runOnUiThread { host.close() } }
    }

    private fun findQuiz(view: View): QuizPanel? {
        if (view is QuizPanel) return view
        if (view is ViewGroup) for (n in 0 until view.childCount) findQuiz(view.getChildAt(n))?.let { return it }
        return null
    }
}
