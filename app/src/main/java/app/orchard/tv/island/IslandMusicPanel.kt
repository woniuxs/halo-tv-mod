package app.orchard.tv.island

import androidx.compose.foundation.Image
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.orchard.tv.R
import app.orchard.tv.system.DirectionalKeyFilter
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.SymbolIcon
import app.orchard.tv.ui.theme.Palette
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.theme.HaloText as BasicText

/** Keep the music controls alongside the capsule and leave the desktop visible. */
@Composable
internal fun IslandMusicPanel(track: IslandTrack, artwork: ImageBitmap?, source: String, anchor: Rect, bounds: Rect, surface: IslandSurface, placement: IslandPosition, onClose: () -> Unit) {
    val context = LocalContext.current
    val previous = remember { FocusRequester() }
    val main = remember { FocusRequester() }
    val next = remember { FocusRequester() }
    val middle = if (track.playing) MusicCommand.Pause else MusicCommand.Play
    val controls = listOf(MusicCommand.Previous to previous, middle to main, MusicCommand.Next to next)
    val initial = if (track.can(middle)) main else controls.firstOrNull { track.can(it.first) }?.second
        ?: main
    val panelArea = rememberUpdatedState<Rect?>(bounds)
    val compact = bounds.height < 80f || bounds.width < 378f
    val radius = if (compact) 24.dp else 31.dp
    val shape = RoundedCornerShape(radius)
    val reduced = LocalReducedMotion.current
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    val dismiss: () -> Unit = {
        if (!closing) {
            closing = true
            scope.launch {
                if (!reduced) progress.animateTo(0f, tween(Motion.profile.focus, easing = Motion.Follow))
                onClose()
            }
        }
    }
    LaunchedEffect(Unit) {
        if (!reduced) progress.animateTo(1f, tween(Motion.profile.page, easing = Motion.Follow))
    }
    val pivotX = musicPivot(placement, anchor, bounds)
    val pivotY = if (bounds.top < anchor.top) 1f else 0f
    val position = remember(pivotX, pivotY) { MusicCardPosition(pivotX, pivotY) }
    Popup(popupPositionProvider = position, onDismissRequest = dismiss, properties = PopupProperties(focusable = true)) {
        val view = LocalView.current
        val keys = remember { DirectionalKeyFilter() }
        val groupFocus = remember { androidx.compose.runtime.mutableStateOf(false) }
        Box(Modifier.onPreviewKeyEvent {
            (context as? app.orchard.tv.MainActivity)?.restartIdleTimer()
            val event = it.nativeKeyEvent
            if (event.keyCode == android.view.KeyEvent.KEYCODE_BACK) {
                if (event.action == android.view.KeyEvent.ACTION_UP && !event.isCanceled) dismiss()
                true
            } else keys.consumes(event)
        }.onFocusChanged { groupFocus.value = it.hasFocus }.focusGroup()
            .size(bounds.width.dp, bounds.height.dp)
            .graphicsLayer {
                transformOrigin = TransformOrigin(pivotX, pivotY)
                val t = progress.value
                scaleX = t + (1f - t) * anchor.width / bounds.width
                scaleY = t + (1f - t) * anchor.height / bounds.height
            }
            .clip(shape).islandMaterial(surface, panelArea, false)
            .border(1.dp, surface.rim, shape)
            .padding(horizontal = 12.dp)) {
            val art = if (compact) 46.dp else 60.dp
            val keySize = if (compact) 36.dp else 40.dp
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 13.dp)) {
                Box(Modifier.size(art).clip(RoundedCornerShape(art * .28f)).background(Palette.Fill),
                    contentAlignment = Alignment.Center) {
                    if (artwork != null) key(artwork) {
                        val reveal = remember { Animatable(if (reduced || Motion.profile.focus < 144) 1f else 0f) }
                        LaunchedEffect(reveal) {
                            if (reveal.value < 1f) reveal.animateTo(1f, tween(166, easing = Motion.Follow))
                        }
                        Image(artwork, null, Modifier.fillMaxSize().graphicsLayer { alpha = reveal.value }, contentScale = ContentScale.Crop)
                    } else GlyphIcon(Glyph.Music, surface.ink, 22.dp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val marquee = !reduced && !compact
                    key(track.title) {
                        BasicText(track.title, if (marquee) Modifier.basicMarquee(iterations = 2) else Modifier,
                            maxLines = 1, overflow = if (marquee) TextOverflow.Clip else TextOverflow.Ellipsis,
                            style = Type.Headline.copy(fontSize = if (compact) 16.sp else 19.sp, color = surface.ink))
                    }
                    val credit = listOfNotNull(track.artist?.takeIf { it.isNotBlank() }, track.appLabel.ifBlank { source })
                        .distinct().joinToString(" · ")
                    BasicText(credit, style = Type.Caption.copy(fontSize = 13.sp, color = surface.ink.copy(alpha = .9f)),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!compact) IslandSpectrum(surface.ink, track.playing)
                Row(Modifier.graphicsLayer { alpha = progress.value },
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    controls.forEach { (command, focus) ->
                        PanelButton(stringResource(command.label), Modifier.size(keySize), track.can(command), focus, command, surface.ink) {
                            if (!track.send(context, source, command)) {
                                Toast.makeText(context, R.string.island_command_refused, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }
        }
        val initialized = remember(track.controller.sessionToken) { androidx.compose.runtime.mutableStateOf(false) }
        LaunchedEffect(track.controller.sessionToken, track.controllable, track.actions, track.playing) {
            withFrameNanos { }
            if (initialized.value && groupFocus.value) return@LaunchedEffect
            initialized.value = true
            if (!view.hasFocus()) view.requestFocus()
            if (!runCatching { initial.requestFocus() }.getOrDefault(false)) {
                withFrameNanos { }
                runCatching { initial.requestFocus() }
            }
        }
    }
}

/** Window coordinates come from the actual parent, including TV overscan and content offsets. */
internal class MusicCardPosition(private val pivotX: Float, private val pivotY: Float) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val x = anchorBounds.left + ((anchorBounds.width - popupContentSize.width) * pivotX).roundToInt()
        val y = anchorBounds.top + ((anchorBounds.height - popupContentSize.height) * pivotY).roundToInt()
        return IntOffset(x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

@Composable
private fun PanelButton(text: String, modifier: Modifier, enabled: Boolean, focus: FocusRequester?, command: MusicCommand? = null, ink: Color = Palette.Label, press: () -> Unit) {
    Pressable(onClick = press, modifier = modifier, enabled = enabled, focusRequester = focus, focusedScale = 1.035f) { state ->
        Box(Modifier.fillMaxSize().background(if (state.focused) Color.White else Color.Transparent,
            RoundedCornerShape(50)), contentAlignment = Alignment.Center) {
            val color = if (!enabled) ink.copy(alpha = .38f) else if (state.focused) Color(0xFF14203A) else ink
            if (command == null) BasicText(text, Modifier.padding(horizontal = 6.dp),
                style = Type.Callout.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis)
            else SymbolIcon(when (command) {
                MusicCommand.Previous -> R.drawable.ph_skip_back
                MusicCommand.Play -> R.drawable.ph_play
                MusicCommand.Pause -> R.drawable.ph_pause
                MusicCommand.Next -> R.drawable.ph_skip_forward
            }, color, 19.dp, Modifier.semantics { contentDescription = text })
        }
    }
}
