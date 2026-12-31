package app.orchard.tv.ui.components

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.semantics
import app.orchard.tv.system.Sounds
import app.orchard.tv.system.DiagLog

internal val LocalRemotePickerHost = staticCompositionLocalOf<RemotePickerHost> { error("Expected a remote picker host") }

/** A horizontal chooser over Home. Highlight changes are local to this picker, never preferences. */
internal typealias HomePreview<T> = @Composable (T, (T) -> Unit, () -> Unit, () -> Unit) -> Unit

/** The activity or dialog window draws the picker above its content and routes remote keys to it. */
internal class RemotePickerHost {
    private var active by mutableStateOf<RemotePicker<*>?>(null)
    val isOpen: Boolean get() = active != null
    // Navigating ordinary settings must not invalidate the desktop.
    val desktopPreview by derivedStateOf(structuralEqualityPolicy<Any?>()) { active?.previewValue }

    fun show(picker: RemotePicker<*>) {
        dismiss()
        active = picker
        picker.trace("show")
    }

    fun remove(picker: RemotePicker<*>) {
        if (active === picker) {
            picker.cancelPress()
            active = null
            DiagLog.detail { "settings picker closed" }
        }
    }

    fun removeOwnedBy(owner: Any) {
        active?.takeIf { it.owner === owner }?.let(::remove)
    }

    fun dismiss(): Boolean {
        val picker = active ?: return false
        picker.dismiss()
        return true
    }

    fun cancelPress() { active?.cancelPress() }

    fun dispatchKeyEvent(event: KeyEvent): Boolean = active?.dispatchKeyEvent(event) == true

    @Composable
    fun Overlay(modifier: Modifier) {
        val picker = active ?: return
        key(picker) {
            BackHandler { picker.dismiss() }
            val previewing = picker.previewValue != null
            Box(modifier, contentAlignment = if (previewing) Alignment.BottomCenter else Alignment.Center) {
                val shade = if (previewing) Modifier else Modifier.background(Color.Black.copy(alpha = 0.32f))
                Box(Modifier.matchParentSize().then(shade).dismissOnTap { picker.dismiss() })
                Box(Modifier.sheetEntrance().consumeTaps().semantics { dialog() }) { picker.Content() }
            }
        }
    }
}

/** The saved value has a checkmark. The highlighted value is the remote's current position. */
internal class RemotePicker<T : Any>(
    initial: T,
    private val enabledValues: () -> List<T>,
    private val choose: (T) -> Unit,
    val dismiss: () -> Unit,
    val owner: Any? = null,
    private val settingsChoice: Boolean = false,
    private val homePreview: HomePreview<T>? = null,
    private val content: @Composable (T?, (T) -> Unit) -> Unit,
) {
    private var highlighted by mutableStateOf(initial)
    val previewValue: T? get() = if (homePreview != null) highlighted else null
    private data class KeyPress(val key: Int, val device: Int, val downAt: Long)
    private var press: KeyPress? = null
    private var pressedValue: T? = null
    private var shortPress = false
    private var downScan = -1
    private companion object { const val VIRTUAL_TAP_MS = 350L }

    fun trace(event: String) {
        DiagLog.detail {
            val values = enabledValues()
            val index = cursor(values)?.let(values::indexOf) ?: -1
            "settings picker $event, row=" + (index + 1) + "/" + values.size
        }
    }

    private fun cursor(enabled: List<T>): T? = highlighted.takeIf { it in enabled } ?: enabled.firstOrNull()

    fun cancelPress() {
        press = null
        pressedValue = null
        shortPress = false
    }

    fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_NAVIGATE_PREVIOUS, KeyEvent.KEYCODE_NAVIGATE_NEXT -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    cancelPress()
                    val horizontal = event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || event.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    if (horizontal && homePreview == null) return true
                    val enabled = enabledValues()
                    val delta = if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                        event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                        event.keyCode == KeyEvent.KEYCODE_NAVIGATE_PREVIOUS) -1 else 1
                    val index = cursor(enabled)?.let(enabled::indexOf) ?: -1
                    val next = enabled.getOrNull(index + delta)
                    if (next != null) {
                        highlighted = next
                        if (event.repeatCount == 0) trace("move")
                        Sounds.focusMoved()
                    } else Sounds.limit()
                }
                return true
            }
            // Keep these from acting on the page underneath the picker.
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_SETTINGS, KeyEvent.KEYCODE_TV_INPUT -> {
                if (event.action == KeyEvent.ACTION_DOWN) cancelPress()
                return true
            }
        }
        val back = event.keyCode == KeyEvent.KEYCODE_BACK
        if (!back && !androidx.compose.ui.input.key.KeyEvent(event).isSelect()) return false
        val key = KeyPress(event.keyCode, event.deviceId, event.downTime)
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) {
                    // A bridge can drop an UP or restamp it after our short-click window.
                    // Once that window is over, the next real virtual DOWN starts afresh.
                    // Otherwise every subsequent restamped tap would fail until a D-pad move.
                    val previous = press
                    val dpad = settingsChoice && event.isFromSource(android.view.InputDevice.SOURCE_DPAD)
                    val fresh = previous == null || ((dpad || key.device == android.view.KeyCharacterMap.VIRTUAL_KEYBOARD) &&
                        key.device == previous.device && key.downAt - previous.downAt > VIRTUAL_TAP_MS)
                    shortPress = fresh && !event.isLongPress && !event.isCanceled
                    downScan = if (dpad && event.scanCode > 0) event.scanCode else -1
                    pressedValue = if (back) null else cursor(enabledValues())
                    press = key
                } else shortPress = false
            }
            KeyEvent.ACTION_UP -> {
                val down = press ?: return true
                if (down.key != key.key || down.device != key.device) return true
                val duration = event.eventTime - down.downAt
                // Some TV bridges give UP its own timestamp. A physical remote must also
                // match its original D-pad scan code. Never relax pairing for Back, key
                // mapping, confirmations or presses interrupted by window/focus changes.
                val physicalTap = !back && key.key == KeyEvent.KEYCODE_DPAD_CENTER &&
                    downScan > 0 && downScan == event.scanCode &&
                    event.isFromSource(android.view.InputDevice.SOURCE_DPAD)
                val restamped = shortPress && (key.device == android.view.KeyCharacterMap.VIRTUAL_KEYBOARD || physicalTap) &&
                    event.repeatCount == 0 && !event.isLongPress && key.downAt == event.eventTime && duration in 1L..VIRTUAL_TAP_MS
                if (down != key || event.isCanceled) DiagLog.detail {
                    "settings picker release key=${key.key} device=${key.device} elapsedMs=$duration " +
                        "deltaMs=${key.downAt - down.downAt} canceled=${event.isCanceled} restamped=$restamped"
                }
                if (down != key && !restamped && !event.isCanceled) return true
                val value = pressedValue
                cancelPress()
                if (!event.isCanceled) {
                    if (back) dismiss()
                    else if (value != null && cursor(enabledValues()) == value) {
                        trace("confirm")
                        Sounds.select()
                        choose(value)
                    } else trace("selection changed during press")
                }
            }
        }
        return true
    }

    @Composable
    fun Content() {
        val position = cursor(enabledValues())
        // Keep the visible cursor when a temporarily disabled item becomes available again.
        // Never commit a different row from the one under the original OK press.
        androidx.compose.runtime.SideEffect {
            if (position != null && position != highlighted) highlighted = position
        }
        if (homePreview != null && position != null) {
            homePreview.invoke(position, { next ->
                if (next != highlighted && next in enabledValues()) {
                    cancelPress()
                    highlighted = next
                    Sounds.focusMoved()
                }
            }, { if (position == cursor(enabledValues())) choose(position) }, dismiss)
        } else content(position) { if (it in enabledValues()) choose(it) }
    }
}
