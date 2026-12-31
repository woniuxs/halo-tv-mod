package app.orchard.tv.ui.components

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PickerReleaseTest {
    @Test fun previewOnlyCommitsOnMatchingOkAndBackDiscardsChanges() {
        val host = RemotePickerHost()
        val saved = mutableListOf<Int>()
        fun open() {
            lateinit var sheet: RemotePicker<Int>
            sheet = RemotePicker(1, { listOf(1, 2) }, { saved += it; host.remove(sheet) },
                { host.remove(sheet) }, settingsChoice = true, homePreview = { _, _, _, _ -> }) { _, _ -> }
            host.show(sheet)
        }
        fun tap(key: Int) {
            host.dispatchKeyEvent(KeyEvent(10, 10, KeyEvent.ACTION_DOWN, key, 0))
            host.dispatchKeyEvent(KeyEvent(10, 14, KeyEvent.ACTION_UP, key, 0))
        }
        open()
        assertEquals(1, host.desktopPreview)
        tap(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(2, host.desktopPreview)
        tap(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(1, host.desktopPreview)
        tap(KeyEvent.KEYCODE_DPAD_RIGHT)
        tap(KeyEvent.KEYCODE_BACK)
        assertEquals(null, host.desktopPreview)
        assertEquals(emptyList<Int>(), saved)
        open()
        host.dispatchKeyEvent(KeyEvent(8, 8, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        tap(KeyEvent.KEYCODE_DPAD_RIGHT)
        host.dispatchKeyEvent(KeyEvent(8, 16, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        assertEquals(emptyList<Int>(), saved)
        tap(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(2), saved)
        assertEquals(null, host.desktopPreview)
    }

    @Test fun leftRightDoNotChangeOrdinaryPickers() {
        val host = RemotePickerHost()
        var choice = 0
        val normal = RemotePicker(1, { listOf(1, 2) }, { choice = it }, { }) { _, _ -> }
        host.show(normal)
        for (key in listOf(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)) {
            host.dispatchKeyEvent(KeyEvent(20, 20, KeyEvent.ACTION_DOWN, key, 0))
            host.dispatchKeyEvent(KeyEvent(20, 25, KeyEvent.ACTION_UP, key, 0))
        }
        assertEquals(null, host.desktopPreview)
        assertEquals(1, choice)
    }

    private var dismissed = 0
    private var selected = 0
    private var rows = listOf(1, 2)
    private val picker = RemotePicker(1, { rows }, { selected++ }, { dismissed++ }) { _, _ -> }
    private fun send(action: Int, time: Long, down: Long = time, device: Int = -1, repeat: Int = 0,
                     flags: Int = 0, key: Int = KeyEvent.KEYCODE_BACK) {
        picker.dispatchKeyEvent(KeyEvent(down, time, action, key, repeat, 0, device, 0, flags))
    }

    @Test fun tvSettingsAcceptOnlyOneShortRestampedOkWithTheSameDpadScan() {
        val choices = RemotePicker(1, { rows }, { selected++ }, { dismissed++ }, settingsChoice = true) { _, _ -> }
        fun emit(action: Int, time: Long, scan: Int = 352, device: Int = 6) =
            choices.dispatchKeyEvent(KeyEvent(time, time, action, KeyEvent.KEYCODE_DPAD_CENTER,
                0, 0, device, scan, 0, android.view.InputDevice.SOURCE_DPAD))
        emit(KeyEvent.ACTION_DOWN, 100)
        emit(KeyEvent.ACTION_UP, 120, scan = 353)
        emit(KeyEvent.ACTION_UP, 125, device = 7)
        assertEquals(0, selected)
        emit(KeyEvent.ACTION_UP, 154)
        emit(KeyEvent.ACTION_UP, 158)
        assertEquals(1, selected)
        emit(KeyEvent.ACTION_DOWN, 500)
        emit(KeyEvent.ACTION_UP, 950)
        choices.cancelPress()
        emit(KeyEvent.ACTION_DOWN, 1200)
        choices.cancelPress()
        emit(KeyEvent.ACTION_UP, 1220)
        assertEquals(1, selected)
    }

    @Test fun restampedVirtualShortPressIsConsumedOnce() {
        send(KeyEvent.ACTION_UP, 90)
        send(KeyEvent.ACTION_DOWN, 100)
        send(KeyEvent.ACTION_UP, 128)
        send(KeyEvent.ACTION_UP, 129)
        assertEquals(1, dismissed)
    }

    @Test fun hardwareStillRequiresPairedEvents() {
        send(KeyEvent.ACTION_DOWN, 100, device = 3)
        send(KeyEvent.ACTION_UP, 122, device = 3)
        send(KeyEvent.ACTION_UP, 123, down = 100, device = 2)
        assertEquals(0, dismissed)
        send(KeyEvent.ACTION_UP, 124, down = 100, device = 3)
        assertEquals(1, dismissed)
    }

    @Test fun heldOrCancelledKeysCannotUseShortPressCompatibility() {
        send(KeyEvent.ACTION_DOWN, 100)
        send(KeyEvent.ACTION_UP, 121, flags = KeyEvent.FLAG_CANCELED)
        send(KeyEvent.ACTION_UP, 122)
        send(KeyEvent.ACTION_DOWN, 200)
        send(KeyEvent.ACTION_UP, 900)
        picker.cancelPress()
        send(KeyEvent.ACTION_DOWN, 1000)
        send(KeyEvent.ACTION_DOWN, 1010, down = 1000, repeat = 1)
        send(KeyEvent.ACTION_UP, 1030)
        assertEquals(0, dismissed)
    }

    @Test fun delayedVirtualReleaseCannotDisableSubsequentShortTaps() {
        send(KeyEvent.ACTION_DOWN, 100, key = KeyEvent.KEYCODE_DPAD_CENTER)
        send(KeyEvent.ACTION_UP, 700, key = KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(0, selected)
        send(KeyEvent.ACTION_DOWN, 900, key = KeyEvent.KEYCODE_DPAD_CENTER)
        send(KeyEvent.ACTION_UP, 922, key = KeyEvent.KEYCODE_DPAD_CENTER)
        send(KeyEvent.ACTION_UP, 923, key = KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, selected)
    }

    @Test fun missingVirtualReleaseRecoversWithoutAcceptingAmbiguousDoubleDown() {
        send(KeyEvent.ACTION_DOWN, 100)
        send(KeyEvent.ACTION_DOWN, 150)
        send(KeyEvent.ACTION_UP, 180)
        assertEquals(0, dismissed)
        send(KeyEvent.ACTION_DOWN, 600)
        send(KeyEvent.ACTION_UP, 620)
        assertEquals(1, dismissed)
    }

    @Test fun changedOptionCannotBeCommitted() {
        send(KeyEvent.ACTION_DOWN, 400, key = KeyEvent.KEYCODE_DPAD_CENTER)
        rows = listOf(2)
        send(KeyEvent.ACTION_UP, 450, key = KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(0, selected)
    }
}
