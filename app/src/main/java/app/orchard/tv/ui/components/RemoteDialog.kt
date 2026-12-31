package app.orchard.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import app.orchard.tv.ui.wallpaper.staticSettings
import app.orchard.tv.ui.theme.Motion
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import app.orchard.tv.MainActivity
import app.orchard.tv.system.DiagLog
import app.orchard.tv.system.DirectionalKeyFilter
import app.orchard.tv.system.Sounds
import kotlinx.coroutines.flow.collectLatest

private class DialogFocus(private val view: View) {
    var hasChildFocus by mutableStateOf(false)
    var initial: FocusRequester? = null
    var fallback: FocusRequester? = null
    private var lastControl: FocusRequester? = null
    private var interrupted = false
    private var initialized = false
    private var lastKeyDiagnostic: String? = null

    // Ignore any automatic selection made by Android before the window is handed back.
    fun windowLostFocus() {
        interrupted = true
        lastKeyDiagnostic = null
    }

    fun rememberControl(control: FocusRequester) {
        if (!interrupted) lastControl = control
    }

    fun restore(trigger: String) {
        val first = initial
        val skipped = when {
            first == null -> "no-target"
            !view.isAttachedToWindow -> "detached"
            initialized && hasChildFocus && !interrupted -> "already-focused"
            else -> null
        }
        if (skipped != null) {
            logRestore(trigger, skipped)
            return
        }
        // Acquiring Android view focus can briefly select a different Compose child.
        val viewBefore = view.hasFocus()
        val childBefore = hasChildFocus
        val wasInterrupted = interrupted
        val previous = if (initialized) lastControl else null
        if (!viewBefore) view.requestFocus()
        val attempts = mutableListOf<String>()
        val restored = listOf("previous" to previous, "initial" to first, "fallback" to fallback)
            .distinctBy { it.second }.firstOrNull { (role, requester) ->
                if (requester == null) return@firstOrNull false
                val focused = requester.tryFocus()
                attempts += "$role:$focused"
                focused
            }?.second
        if (restored != null) {
            lastControl = restored
            initialized = true
            interrupted = false
        }
        logRestore(trigger, "attempts=${attempts.joinToString(",")} restored=${restored != null} " +
            "viewBefore=$viewBefore childBefore=$childBefore interruptedBefore=$wasInterrupted")
    }

    private fun logRestore(trigger: String, result: String) {
        val diagnostic = "window=${view.hasWindowFocus()} view=${view.hasFocus()} child=$hasChildFocus " +
            "initialized=$initialized interrupted=$interrupted $result"
        if (trigger == "key" && diagnostic == lastKeyDiagnostic) return
        lastKeyDiagnostic = diagnostic.takeIf { trigger == "key" }
        DiagLog.i("settings_dialog_focus dialog=${System.identityHashCode(view)} via=$trigger $diagnostic")
    }

    private fun FocusRequester.tryFocus(): Boolean = try {
        requestFocus()
    } catch (_: IllegalStateException) {
        false // The last control may have been removed from a scrolling list.
    }
}

private val LocalDialogFocus = staticCompositionLocalOf<DialogFocus> { error("Expected a RemoteDialog") }

/** A Compose dialog owns a separate window and does not dispatch through MainActivity. */
@Composable
internal fun RemoteDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    val pickers = remember { RemotePickerHost() }
    val home = LocalActivity.current as? MainActivity
    Dialog(onDismissRequest = { if (!pickers.dismiss()) onDismissRequest() }, properties = properties) {
        val view = LocalView.current
        val window = (view.parent as DialogWindowProvider).window
        val focus = remember(view) { DialogFocus(view) }
        DisposableEffect(window, focus, home) {
            val previous = checkNotNull(window.callback)
            val keys = DirectionalKeyFilter()
            val callback = object : Window.Callback by previous {
                override fun onWindowFocusChanged(hasFocus: Boolean) {
                    if (!hasFocus) {
                        focus.windowLostFocus()
                        keys.clear()
                        pickers.cancelPress()
                    }
                    previous.onWindowFocusChanged(hasFocus)
                    if (hasFocus) focus.restore("window")
                }

                override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                    if (keys.consumes(event)) return true
                    // This window bypasses the Activity even when a nested picker handles the key.
                    home?.restartIdleTimer()
                    if (pickers.isOpen) {
                        Sounds.onKey(event)
                        if (pickers.dispatchKeyEvent(event)) return true
                        return previous.dispatchKeyEvent(event)
                    }
                    if (event.action == KeyEvent.ACTION_DOWN &&
                        (event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT ||
                            androidx.compose.ui.input.key.KeyEvent(event).isSelect())) {
                        focus.restore("key")
                    }
                    Sounds.onKey(event)
                    return previous.dispatchKeyEvent(event)
                }

                override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                    if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_UP) {
                        home?.restartIdleTimer()
                    }
                    return previous.dispatchTouchEvent(event)
                }
            }
            window.callback = callback
            onDispose { if (window.callback === callback) window.callback = previous }
        }
        CompositionLocalProvider(LocalDialogFocus provides focus, LocalRemotePickerHost provides pickers,
            LocalFocusedPressable provides focus::rememberControl) {
            Box(Modifier.sheetEntrance().onFocusChanged { focus.hasChildFocus = it.hasFocus }.focusGroup(),
                propagateMinConstraints = true) {
                app.orchard.tv.ui.wallpaper.StandaloneOptions {
                    content()
                    pickers.Overlay(Modifier.matchParentSize())
                }
            }
        }
    }
}

/** A focused Android window or host view is not proof that any option owns remote focus. */
@Composable
internal fun RemoteDialogInitialFocus(target: FocusRequester?, fallback: FocusRequester? = null) {
    val preferred = target ?: fallback ?: return
    val focus = LocalDialogFocus.current
    val window = LocalWindowInfo.current
    DisposableEffect(focus, preferred, fallback) {
        focus.initial = preferred
        focus.fallback = fallback
        onDispose {
            focus.initial = null
            focus.fallback = null
        }
    }
    LaunchedEffect(focus, preferred, fallback, window) {
        withFrameNanos { }
        focus.restore("initial")
        snapshotFlow { window.isWindowFocused && !focus.hasChildFocus }.collectLatest { needsFocus ->
            if (needsFocus) {
                withFrameNanos { }
                if (window.isWindowFocused) focus.restore("watchdog")
            }
        }
    }
}

/** Keep focus attached during the entrance. Closing removes the window immediately. */
@Composable
internal fun Modifier.sheetEntrance(): Modifier {
    if (staticSettings()) return this
    val amount = remember { Animatable(0f) }
    LaunchedEffect(amount) { amount.animateTo(1f, tween(Motion.profile.release, easing = Motion.Follow)) }
    return graphicsLayer {
        val t = amount.value
        alpha = .35f + .65f * t
        scaleX = .964f + .036f * t
        scaleY = scaleX
        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
    }
}
