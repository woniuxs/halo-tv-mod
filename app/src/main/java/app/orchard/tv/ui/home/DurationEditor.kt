package app.orchard.tv.ui.home

import android.view.KeyEvent as NativeKey
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.orchard.tv.R
import app.orchard.tv.ui.components.RemoteDialog
import app.orchard.tv.ui.components.RemoteDialogInitialFocus
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.theme.HaloText
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.wallpaper.Day

/** No keyboard or phone required. The empty draft is distinct from an untouched default. */
internal fun durationValue(input: String, clock: Boolean, maximum: Int): Int? {
    if (input.isEmpty() || input.any { it !in '0'..'9' }) return null
    val value = input.toIntOrNull() ?: return null
    if (!clock) return value.takeIf { it in 1..maximum }
    if (input.length !in 3..4 || value / 100 > 23 || value % 100 >= 60) return null
    return (value / 100 * 60 + value % 100).takeIf { it in 1..1439 }
}

@Composable
internal fun rememberDurationEditor(
    label: Int, current: Int, clock: Boolean = false, maximum: Int = 1440,
    rangeError: Int = R.string.kids_minutes_range, save: (Int) -> Unit,
): () -> Unit {
    var open by remember(label) { mutableStateOf(false) }
    if (open) RemoteDialog({ open = false }, DialogProperties(usePlatformDefaultWidth = false)) {
        val first = remember { FocusRequester() }
        RemoteDialogInitialFocus(first)
        val initial = remember {
            if (clock) {
                val time = current.takeIf { it in 1..1439 } ?: 1200
                (time / 60 * 100 + time % 60).toString().padStart(4, '0')
            } else (current.takeIf { it in 1..maximum } ?: minOf(30, maximum)).toString()
        }
        var edited by remember { mutableStateOf<String?>(null) }
        val digits = edited ?: initial
        val capacity = if (clock) 4 else maximum.toString().length
        val parsed = durationValue(digits, clock, maximum)
        fun add(c: Char) {
            val prefix = edited.orEmpty()
            if (prefix.length < capacity) edited = prefix + c
        }
        fun erase() { edited = (edited ?: initial).dropLast(1) }
        val display = if (clock) {
            val time = digits.padStart(4, '0')
            time.take(2) + ":" + time.takeLast(2)
        } else digits.ifEmpty { "—" }
        Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            val digit = when (key.keyCode) {
                in NativeKey.KEYCODE_0..NativeKey.KEYCODE_9 -> key.keyCode - NativeKey.KEYCODE_0
                in NativeKey.KEYCODE_NUMPAD_0..NativeKey.KEYCODE_NUMPAD_9 -> key.keyCode - NativeKey.KEYCODE_NUMPAD_0
                NativeKey.KEYCODE_DEL -> -1
                else -> return@onPreviewKeyEvent false
            }
            if (key.action == NativeKey.ACTION_DOWN && key.repeatCount == 0) {
                if (digit < 0) erase() else add('0' + digit)
            }
            true
        }, contentAlignment = Alignment.Center) {
            Row(Modifier.background(Day.panel, Day.panelShape).consumeTaps().padding(32.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                Column(Modifier.width(310.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    HaloText(stringResource(label), style = Type.Title.copy(color = Day.ink),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    HaloText(display, Modifier.fillMaxWidth().background(Day.row, CircleShape)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                        style = Type.Title.copy(color = if (edited == null) Day.blue else Day.ink))
                    HaloText(if (clock) "00:01 – 23:59" else stringResource(rangeError, maximum),
                        style = Type.Caption.copy(color = if (parsed == null) Color(0xFF98233E) else Day.muted))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PinKey(width = 150.dp, onClick = { if (parsed != null) { open = false; save(parsed) } }) {
                            HaloText(stringResource(R.string.profile_save), style = Type.Body.copy(color = it, textAlign = TextAlign.Center))
                        }
                        PinKey(width = 150.dp, onClick = { open = false }) {
                            HaloText(stringResource(android.R.string.cancel), style = Type.Body.copy(color = it, textAlign = TextAlign.Center))
                        }
                    }
                }
                DigitGrid(first, ::add, ::erase)
            }
        }
    }
    return { open = true }
}
