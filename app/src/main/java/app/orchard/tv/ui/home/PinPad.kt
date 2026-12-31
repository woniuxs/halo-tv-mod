package app.orchard.tv.ui.home
import app.orchard.tv.ui.theme.LocalReducedMotion

import android.view.KeyEvent as NativeKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.orchard.tv.Overlay
import app.orchard.tv.R
import app.orchard.tv.ui.wallpaper.Day
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.components.dismissOnTap
import app.orchard.tv.ui.components.smoothBackground

import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.theme.HaloText as BasicText
import app.orchard.tv.usesSettingsBackground

/** [Verify] checks the PIN without unlocking the rest for a while (Kids mode: leaving it, more time). */
enum class PinMode { Unlock, Verify, Create }

private const val PIN_LENGTH = 4

/**
 * The parental PIN (issue #10): four digits, from the remote's number keys or the keypad on screen
 * (most remotes here have no number keys), or four arrow keys (AerialSettings.pinArrows).
 * [PinMode.Create] asks which kind, then asks twice and stores it.
 */
@Composable
internal fun PinPad(request: Overlay.Pin?, isCurrent: (Overlay.Pin) -> Boolean, onCancel: () -> Unit) {
    val visible = request != null
    BackHandler(enabled = visible, onBack = onCancel)
    // Keep the last panel during the exit animation. Reopening gets a fresh keypad.
    var shown by remember { mutableStateOf(request) }
    if (request != null) shown = request
    AnimatedVisibility(
        visible = visible,
        enter = if (LocalReducedMotion.current) androidx.compose.animation.EnterTransition.None else
            fadeIn(tween(Motion.profile.focus, easing = Motion.Follow)) + scaleIn(tween(Motion.profile.focus, easing = Motion.Follow), initialScale = .964f),
        exit = if (LocalReducedMotion.current) androidx.compose.animation.ExitTransition.None else
            fadeOut(tween(Motion.profile.header, easing = Motion.Follow)) + scaleOut(tween(Motion.profile.header, easing = Motion.Follow), targetScale = .964f),
        modifier = Modifier.fillMaxSize(),
    ) {
        shown?.let { panel ->
            key(panel) {
                PinPanel(panel.mode, panel.onDone, onCancel, panel.usesSettingsBackground,
                    interactive = visible, isCurrent = { isCurrent(panel) })
            }
        }
    }
}

@Composable
private fun PinPanel(
    mode: PinMode, onDone: () -> Unit, onCancel: () -> Unit, settingsPage: Boolean,
    interactive: Boolean, isCurrent: () -> Boolean,
) {
    var entered by remember { mutableStateOf("") }
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    var checking by remember { mutableStateOf(false) }
    // Null while a new PIN's kind is still to be chosen.
    var arrows by remember { mutableStateOf(if (mode != PinMode.Create) AerialSettings.pinArrows else null) }
    val one = remember { FocusRequester() }
    val choice = remember { FocusRequester() }
    val pad = remember { FocusRequester() }
    LaunchedEffect(arrows, interactive) {
        if (!interactive) return@LaunchedEffect
        withFrameNanos { }
        runCatching {
            when (arrows) {
                null -> choice.requestFocus()
                true -> pad.requestFocus()
                false -> one.requestFocus()
            }
        }
    }

    fun complete(pin: String) {
        if (mode == PinMode.Create && first != pin) {
            if (first == null) {
                first = pin
                error = null
            } else {
                first = null
                error = R.string.pin_mismatch
            }
            entered = ""
            return
        }
        error = null
        checking = true
        val finish: (Boolean) -> Unit = finish@{ accepted ->
            checking = false
            entered = ""
            if (!isCurrent()) return@finish
            if (accepted) {
                if (mode == PinMode.Unlock) AerialSettings.unlockVerifiedPin()
                onDone()
            } else {
                error = if (mode == PinMode.Create) R.string.pin_save_failed else AerialSettings.pinError()
            }
        }
        if (mode == PinMode.Create) AerialSettings.choosePinAsync(pin, arrows = arrows == true, onResult = finish)
        else AerialSettings.verifyPinAsync(pin, finish)
    }

    fun type(digit: Char) {
        if (!isCurrent() || checking || entered.length >= PIN_LENGTH) return
        entered += digit
        if (entered.length == PIN_LENGTH) complete(entered)
    }

    fun erase() { if (isCurrent() && !checking) entered = entered.dropLast(1) }

    val title = when {
        mode != PinMode.Create -> R.string.pin_enter
        first == null -> R.string.pin_create
        else -> R.string.pin_confirm
    }
    val hint = when {
        arrows == null -> R.string.pin_kind_hint
        arrows == true -> if (mode == PinMode.Create) R.string.pin_arrows_create_hint else R.string.pin_arrows_hint
        mode == PinMode.Create -> R.string.pin_create_hint
        else -> R.string.pin_enter_hint
    }

    Box(
        Modifier
            .fillMaxSize()
            .dismissOnTap(onCancel)
            .then(if (settingsPage) Modifier.background(Day.backdrop) else Modifier.background(Color.Black.copy(alpha = 0.45f)))
            .onPreviewKeyEvent { e ->
                val code = e.nativeKeyEvent.keyCode
                if (arrows == true) {
                    // Every arrow is an entry, never a move; OK does nothing. Ups go too, so no
                    // control below sees a key it did not see go down.
                    val symbol = ARROWS[code]
                    if (symbol == null && code != NativeKeyEvent.KEYCODE_DPAD_CENTER && code != NativeKeyEvent.KEYCODE_ENTER) return@onPreviewKeyEvent false
                    if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 && symbol != null) type(symbol)
                    return@onPreviewKeyEvent true
                }
                if (arrows == null) return@onPreviewKeyEvent false
                when (code) {
                    in NativeKeyEvent.KEYCODE_0..NativeKeyEvent.KEYCODE_9 -> {
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) type('0' + (code - NativeKeyEvent.KEYCODE_0))
                        true
                    }
                    NativeKeyEvent.KEYCODE_DEL -> {
                        if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) erase()
                        true
                    }
                    else -> false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .consumeTaps()
                // The arrows stay among the keys: what lies under the panel can be focused too, and
                // was nearer than 8 for 5, 7 and 9, so focus went out of sight and a second press
                // was needed (Hisense E7Q, Android 14, leaving Kids mode, issue #1766).
                .focusProperties { onExit = { if (interactive) cancelFocusChange() } }
                .focusGroup()
                .background(Day.panel, androidx.compose.foundation.shape.RoundedCornerShape(41.dp))
                .padding(horizontal = 36.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(58.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(316.dp), horizontalAlignment = Alignment.CenterHorizontally) infoBlock@{
                    BasicText(stringResource(title), style = Type.LargeTitle.copy(color = Day.ink))
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        stringResource(error ?: hint),
                        style = Type.Caption.copy(color = if (error != null) Color(0xFFBD1945) else Day.muted, textAlign = TextAlign.Center),
                        modifier = Modifier.widthIn(max = 316.dp),
                    )
                    if (arrows == null) {
                        Spacer(Modifier.height(22.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            PinKey(onClick = { arrows = false }, focusRequester = choice, width = 150.dp) { fg ->
                                BasicText(stringResource(R.string.pin_kind_digits), style = Type.Headline.copy(color = fg))
                            }
                            PinKey(onClick = { arrows = true }, width = 150.dp) { fg ->
                                BasicText(stringResource(R.string.pin_kind_arrows), style = Type.Headline.copy(color = fg))
                            }
                        }
                        return@infoBlock
                    }
                    Spacer(Modifier.height(18.dp))
                    // Focus sits on the dots while arrows are typed, so the keys reach the panel.
                    val dots = Day.blue
                    Canvas(
                        (if (arrows == true) Modifier.focusRequester(pad).focusable() else Modifier)
                            .size((PIN_LENGTH * 30 - 16).dp, 14.dp)
                    ) {
                        val stroke = 1.5.dp.toPx()
                        repeat(PIN_LENGTH) { i ->
                            val center = androidx.compose.ui.geometry.Offset((7 + i * 30).dp.toPx(), size.height / 2)
                            if (i < entered.length) drawCircle(dots, size.height / 2, center)
                            else drawCircle(dots, (size.height - stroke) / 2, center, style = Stroke(stroke))
                        }
                    }
                }
                if (arrows == false) {
                    DigitGrid(one, ::type, ::erase)
                }
            }
        }
    }
}

@Composable
internal fun DigitGrid(one: FocusRequester, type: (Char) -> Unit, erase: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PIN_ROWS.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { key ->
                    when (key) {
                        ' ' -> Spacer(Modifier.size(104.dp, 48.dp))
                        '<' -> PinKey(width = 104.dp, onClick = erase, label = stringResource(R.string.a11y_delete)) { fg -> GlyphIcon(Glyph.Backspace, fg, 18.dp) }
                        else -> PinKey(width = 104.dp, onClick = { type(key) }, focusRequester = if (key == '1') one else null) { fg ->
                            BasicText(key.toString(), style = Type.Title.copy(color = fg))
                        }
                    }
                }
            }
        }
    }
}

private val PIN_ROWS = listOf("123", "456", "789", " 0<")

/** How an arrow key is kept in an arrow PIN. */
private val ARROWS = mapOf(
    NativeKeyEvent.KEYCODE_DPAD_UP to 'U',
    NativeKeyEvent.KEYCODE_DPAD_DOWN to 'D',
    NativeKeyEvent.KEYCODE_DPAD_LEFT to 'L',
    NativeKeyEvent.KEYCODE_DPAD_RIGHT to 'R',
)

@Composable
internal fun PinKey(onClick: () -> Unit, focusRequester: FocusRequester? = null, width: Dp, label: String? = null, content: @Composable (Color) -> Unit) {
    Pressable(onClick = onClick, focusRequester = focusRequester, focusedScale = 1f, label = label) { state ->
        val bg by animateColorAsState(if (state.focused) Day.blue else Day.row, tween(140, easing = Motion.EaseOut), label = "pin-key")
        Box(Modifier.size(width, 48.dp).smoothBackground({ bg }, 23.dp), contentAlignment = Alignment.Center) {
            content(if (state.focused) Color.White else Day.ink)
        }
    }
}
