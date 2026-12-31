package app.orchard.tv.ui.components

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import app.orchard.tv.system.Sounds
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion

fun KeyEvent.isSelect(): Boolean = when (nativeKeyEvent.keyCode) {
    NativeKeyEvent.KEYCODE_DPAD_CENTER, NativeKeyEvent.KEYCODE_ENTER, NativeKeyEvent.KEYCODE_NUMPAD_ENTER,
    NativeKeyEvent.KEYCODE_BUTTON_A, NativeKeyEvent.KEYCODE_BUTTON_SELECT -> true
    else -> false
}

/** Retained overlay contents must not take focus, pointer input or keys while closed. */
// Only the input nodes consume this value. A static local invalidates the entire
// retained panel (glass, artwork and labels) whenever the panel gains/loses focus.
val LocalPressableEnabled = androidx.compose.runtime.compositionLocalOf { true }

/** Optional observer used by a side panel to return to the exact control that opened it. */
internal val LocalFocusedPressable = androidx.compose.runtime.staticCompositionLocalOf<((FocusRequester) -> Unit)?> { null }

class PressState : androidx.compose.runtime.RememberObserver, android.view.ViewTreeObserver.OnWindowFocusChangeListener {
    var focused by mutableStateOf(false)
    var pressed by mutableStateOf(false)

    /** The press under way came from the remote; a finger on the control must not end it. */
    internal var downKey = NativeKeyEvent.KEYCODE_UNKNOWN
    internal val byKey get() = downKey != NativeKeyEvent.KEYCODE_UNKNOWN

    private var watching: android.view.ViewTreeObserver? = null

    // Install immediately, even when a system dialog interrupts DOWN before the next frame.
    internal fun press(key: Int, tree: android.view.ViewTreeObserver) {
        if (tree.isAlive && watching !== tree) {
            stopWatching()
            tree.addOnWindowFocusChangeListener(this)
            watching = tree
        }
        downKey = key
        pressed = true
    }

    private fun stopWatching() {
        watching?.let { if (it.isAlive) it.removeOnWindowFocusChangeListener(this) }
        watching = null
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) release()
    }

    override fun onRemembered() = Unit
    override fun onForgotten() = stopWatching()
    override fun onAbandoned() = stopWatching()

    internal fun release() {
        stopWatching()
        downKey = NativeKeyEvent.KEYCODE_UNKNOWN
        pressed = false
    }
}

/**
 * Takes taps that land on an overlay's panel, so they neither fall through to Home nor reach a
 * scrim around the panel that closes it.
 */
fun Modifier.consumeTaps(): Modifier = pointerInput(Unit) { detectTapGestures { } }

/**
 * A tap here closes the overlay. Add it only while the overlay is up: an idle pointer handler
 * still takes every touch from Home beneath it.
 */
fun Modifier.dismissOnTap(onDismiss: () -> Unit): Modifier = pointerInput(Unit) { detectTapGestures { onDismiss() } }

/**
 * A focusable control for the remote. It fires on key up, and only for a press that began on it:
 * when a long press opens a menu, the key-up that ends that press must not also choose the menu's
 * first item.
 *
 * A tap (touch screen or mouse, issue #60) does the same: it focuses the control and fires when the
 * finger lifts. Touches already go only to the control they began on, and a drag that turns into a
 * scroll cancels the tap.
 */
@Composable
fun Pressable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    focusedScale: Float = 1.06f,
    onKey: ((KeyEvent) -> Boolean)? = null,
    onLongClick: (() -> Unit)? = null,
    holdMillis: Long = 0L,
    /**
     * What a screen reader says for this control (TalkBack, issue #1476). The texts inside are read
     * anyway; give it where the control shows only a glyph, or where the texts alone say too little.
     */
    label: String? = null,
    pointerEnabled: Boolean = true,
    animateScale: Boolean = true,
    content: @Composable BoxScope.(PressState) -> Unit,
) {
    val interactive = enabled && LocalPressableEnabled.current
    val state = remember { PressState() }
    val requester = focusRequester ?: remember { FocusRequester() }
    val reportFocus = LocalFocusedPressable.current
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    val nativeView = androidx.compose.ui.platform.LocalView.current
    if (!interactive && state.pressed && state.byKey) {
        androidx.compose.runtime.SideEffect { state.release() }
    }
    if (holdMillis > 0L && interactive && state.pressed && state.byKey && onLongClick != null) {
        // Some TV remotes never emit repeats. A single hold must consume the following release.
        androidx.compose.runtime.LaunchedEffect(holdMillis) {
            kotlinx.coroutines.delay(holdMillis)
            if (state.pressed && state.byKey && state.focused) {
                state.release()
                longClick?.invoke()
            }
        }
    }
    if (nativeView.isSoundEffectsEnabled) androidx.compose.runtime.SideEffect { nativeView.isSoundEffectsEnabled = false }
    val reduced = LocalReducedMotion.current || app.orchard.tv.system.ResourceBudget.current.staticGlass(nativeView.isHardwareAccelerated)
    val targetScale = when {
        reduced -> 1f
        state.pressed -> focusedScale - 0.05f
        state.focused -> focusedScale
        else -> 1f
    }
    // Only controls with an active transform need a render layer.
    val scale = if (animateScale && !reduced) animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(if (state.pressed) Motion.profile.press else Motion.profile.release, easing = Motion.Follow),
        label = "pressable-scale",
    ) else null
    val transform = if (scale == null && targetScale == 1f) Modifier else Modifier.graphicsLayer {
        val factor = scale?.value ?: targetScale
        scaleX = factor
        scaleY = factor
    }
    val touch = if (!pointerEnabled) Modifier else Modifier.pointerInput(interactive, onLongClick != null) {
        if (!interactive) return@pointerInput
        detectTapGestures(
            onPress = {
                state.pressed = true
                try {
                    tryAwaitRelease()
                } finally {
                    if (!state.byKey) state.pressed = false
                }
            },
            onTap = {
                runCatching { requester.requestFocus() }
                Sounds.select()
                click()
            },
            onLongPress = if (onLongClick != null) { { longClick?.invoke() } } else null,
        )
    }
    Box(
        modifier
            .focusRequester(requester)
            .onFocusChanged {
                if (it.isFocused && !state.focused) {
                    reportFocus?.invoke(requester)
                    Sounds.focusMoved()
                }
                state.focused = it.isFocused
                if (!it.isFocused) {
                    state.release()
                }
            }
            .then(touch)
            .onKeyEvent { e ->
                if (!interactive) return@onKeyEvent false
                if (onKey?.invoke(e) == true) return@onKeyEvent true
                if (!e.isSelect()) return@onKeyEvent false
                if (e.nativeKeyEvent.isCanceled) {
                    state.release()
                    return@onKeyEvent true
                }
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        if (e.nativeKeyEvent.repeatCount == 0) {
                            state.press(e.nativeKeyEvent.keyCode, nativeView.viewTreeObserver)
                        } else if (holdMillis == 0L && longClick != null && state.pressed && state.downKey == e.nativeKeyEvent.keyCode) {
                            state.release()
                            longClick?.invoke()
                        }
                        true
                    }
                    KeyEventType.KeyUp -> {
                        val was = state.pressed && state.byKey && state.downKey == e.nativeKeyEvent.keyCode
                        state.release()
                        if (was) {
                            Sounds.select()
                            if (holdMillis > 0L && longClick != null &&
                                e.nativeKeyEvent.eventTime - e.nativeKeyEvent.downTime >= holdMillis) longClick?.invoke()
                            else onClick()
                        }
                        true
                    }
                    else -> false
                }
            }
            // One node for the screen reader: the texts inside merge into it, and its click is the
            // control's own (TalkBack's double tap, or OK sent as an accessibility action).
            .semantics(mergeDescendants = true) {
                role = Role.Button
                label?.let { contentDescription = it }
                if (interactive) {
                    onClick { Sounds.select(); click(); true }
                    longClick?.let { action -> onLongClick { Sounds.select(); action(); true } }
                } else disabled()
            }
            .focusable(interactive)
            // After the focusable: the bounds a scroll container brings into view are then the
            // card's own, not the 8% larger ones of the focus animation, which made a sheet or
            // list shift a few pixels with every move of focus and settle back.
            .then(transform),
    ) { content(state) }
}
