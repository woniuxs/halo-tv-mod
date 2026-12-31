package app.orchard.tv.ui.home
import app.orchard.tv.settings.TvMotion

import android.content.ComponentName
import app.orchard.tv.apps.drawTileArtwork
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.ComposeShader
import app.orchard.tv.system.TileNameHint
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.PlatformTextStyle
import androidx.core.graphics.createBitmap
import app.orchard.tv.apps.TileArt
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.DockSize
import app.orchard.tv.settings.FocusStyle
import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.system.Sounds
import app.orchard.tv.system.FocusOptics
import app.orchard.tv.system.MagicGlow
import app.orchard.tv.ui.components.isSelect
import app.orchard.tv.ui.components.baked
import app.orchard.tv.ui.components.frozen
import app.orchard.tv.ui.components.smoothMask
import app.orchard.tv.ui.components.smoothRectPath
import app.orchard.tv.system.DiagLog
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.components.DiagLayers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import app.orchard.tv.ui.theme.HaloText as BasicText
import app.orchard.tv.ui.theme.forEachHanRun
import app.orchard.tv.ui.theme.hasHan

// D-pad remotes give no tilt to follow, so the lift itself has to read from across the room.
private val focusedDockScale get() = Motion.profile.dockZoom
private const val PRESS_RATIO = .965f

/**
 * A tile's rest bounds grown about their middle to its size when focused: where the launch
 * animation starts, since the focused tile is what the viewer sees.
 */
private fun Rect.asFocusedTile(factor: Float): Rect {
    val dx = width * (factor - 1f) / 2f
    val dy = height * (factor - 1f) / 2f
    return Rect(left - dx, top - dy, right + dx, bottom + dy)
}

/** Half a sine wave, so a back-and-forth eases through each turn. */
private val SineEasing = Easing { t -> (1f - cos(PI * t).toFloat()) / 2f }
internal fun appTileCorner(width: Dp, shape: Int) =
    DockSize.corner(width.value, shape).dp

// Rendering and speculative rasterization must agree down to the last pixel.
// A caption under a wide frame can leave no room at all for enlargement.
internal fun tileFocusZoom(base: Float, style: FocusStyle, height: Float, caption: Boolean): Float {
    val zoom = base
    if (!caption) return zoom
    return DockSize.captionZoom(zoom, height, style == FocusStyle.HighContrast)
}

// The first scroll reveals many idle tiles at once. Only the one being lifted
// needs native shaders. Keep them across frames of that tile's transition.
private class TileGlint(width: Float, height: Float, radius: Float) {
    private val matrix = Matrix()
    private val gradient = RadialGradient(
        width * 0.3f, -height * 0.25f, width * 0.75f,
        Color.White.copy(alpha = 0.28f).toArgb(), Color.Transparent.toArgb(), Shader.TileMode.CLAMP,
    )
    val brush: androidx.compose.ui.graphics.Brush
    init {
        val w = width.roundToInt()
        val h = height.roundToInt()
        val shape = BitmapShader(smoothMask(w, h, radius), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        matrix.setScale(width / w, height / h)
        shape.setLocalMatrix(matrix)
        brush = ShaderBrush(ComposeShader(gradient, shape, PorterDuff.Mode.DST_IN))
    }

    // Normal focus travel changes the alpha only. The gradient moves on an edge nudge.
    private var offset = 0f
    fun follow(x: Float) {
        if (offset == x) return
        offset = x
        matrix.setTranslate(x, 0f)
        gradient.setLocalMatrix(matrix)
    }
}

private const val RIM_AT_REST = 0.07f

// High-contrast focus frame: a white ring this far outside the tile, as tvOS draws it.
private val RingGap = 6.dp
private val ShadowBlur = 14.dp
private val ShadowDrop = 12.dp
private val RingWidth = 3.dp

/** A tap needs its matching release. A held OK or Menu can open the same tile’s menu. */
internal class TileKeyPress {
    private var key = NativeKeyEvent.KEYCODE_UNKNOWN
    private var timer: Job? = null
    var pressed by mutableStateOf(false)
        private set

    fun cancel() {
        key = NativeKeyEvent.KEYCODE_UNKNOWN
        pressed = false
        timer?.cancel()
        timer = null
    }

    fun handle(event: NativeKeyEvent, scope: CoroutineScope, click: () -> Unit, menu: () -> Unit) {
        val code = event.keyCode
        if (event.isCanceled) return cancel()
        if (event.action == NativeKeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0) {
                cancel()
                key = code
                val menuKey = code == NativeKeyEvent.KEYCODE_MENU
                pressed = !menuKey
                timer = scope.launch {
                    delay(if (menuKey) 320L else 550L)
                    if (key == code) {
                        cancel()
                        menu()
                    }
                }
            } else if (key == code && pressed) {
                // Remotes with repeat events report a held OK themselves.
                cancel()
                menu()
            }
        } else if (event.action == NativeKeyEvent.ACTION_UP) {
            val matched = key == code
            cancel()
            if (matched) {
                if (code == NativeKeyEvent.KEYCODE_MENU) menu() else click()
            }
        }
    }
}

/**
 * One app on the home screen, drawn the tvOS way: it lifts toward you when focused, a soft light
 * lies across its top edge, its name appears beneath it, and it leans and springs back when you
 * push against the edge of the grid. Adaptive icons keep their two layers, so the logo shifts
 * against its background when the tile leans.
 */
@Composable
internal fun TileInputBox(
    enabled: Boolean,
    access: androidx.compose.runtime.State<Boolean>?,
    input: (Boolean) -> Modifier,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    Box(modifier = input(enabled && access?.value != false), content = content)
}

@Composable
internal fun AppTile(
    label: String,
    component: ComponentName,
    art: TileArt,
    width: Dp,
    height: Dp,
    focusRequester: FocusRequester,
    enabled: Boolean,
    moving: Boolean,
    /** Extra opacity applied inside each drawing layer, without a layer around the whole tile. */
    opacity: () -> Float = { 1f },
    onFocused: () -> Unit,
    onClick: (Rect?) -> Unit,
    onLongPress: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
    /** Last tile of its row: Right stops here instead of finding the status pill above (#211). */
    rowEnd: Boolean = false,
    edge: Int = 0,
    focusScale: Float = Motion.profile.gridZoom,
    tempo: TvMotion.Tempo? = null,
    /** False on the glass plate: the top row shows no names there, as on tvOS 26. */
    showName: Boolean = true,
    gridCaption: androidx.compose.runtime.State<Boolean>? = null,
    access: androidx.compose.runtime.State<Boolean>? = null,
    /** The name sits on the glass plate, which ends just under it: it does not step down past the focus frame. */
    nameOnPlate: Boolean = false,
    // Open folders have no separate sliding overlay.
    inFolder: Boolean = false,
    firstRow: Boolean = false,
    staticGlass: Boolean = false,
) {
    val iconShape = AerialSettings.iconShape
    val corner = appTileCorner(width, iconShape)
    val tileClip = remember(corner) { RoundedCornerShape(corner) }
    val reduced = staticGlass || LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var focused by remember { mutableStateOf(false) }
    val tileDensity = androidx.compose.ui.platform.LocalDensity.current.density
    if ((focused || moving) && !reduced && !art.placeholder) LaunchedEffect(art.back, width, height, tileDensity, iconShape, focusScale, moving) {
        // Never rasterize a new bitmap from onDraw. While a focus face is being prepared,
        // drawing scales the already prepared rest face for those first few animation frames.
        val fw = focusedPx(width.value * tileDensity, focusScale)
        val fh = focusedPx(height.value * tileDensity, focusScale)
        if (TileFaces.ready(art.back, fw, fh, iconShape) != null) return@LaunchedEffect
        val w = (width.value * tileDensity).roundToInt().coerceAtLeast(1)
        if (!moving && tempo?.rapid(android.os.SystemClock.uptimeMillis()) == true) {
            val h = (height.value * tileDensity).roundToInt().coerceAtLeast(1)
            if (TileFaces.ready(art.back, w, h, iconShape) != null) {
                // Let navigation and lift begin immediately from the existing rest bitmap.
                // Moving on cancels this effect before we spend CPU on a passing tile.
                withFrameNanos { }
                if (!focused || TileFaces.ready(art.back, fw, fh, iconShape) != null) return@LaunchedEffect
            }
        }
        withContext(Dispatchers.Default) {
            TileFaces.face(art.back, fw, fh, corner.value * tileDensity * fw / w, 0.5f * tileDensity * fw / w, iconShape)
        }
    }
    // Once per tile: a focused one drawn from its artwork before its face was made (issue #654).
    val rawLogged = remember { booleanArrayOf(false) }
    // Refreshing artwork keeps focus and a held key. A different launcher entry cannot inherit it.
    val keyWindow = androidx.compose.ui.platform.LocalView.current
    val keyPress = remember(component, enabled) { TileKeyPress() }
    DisposableEffect(keyPress) { onDispose { keyPress.cancel() } }
    var touchPressed by remember(component, enabled) { mutableStateOf(false) }
    val pressed = keyPress.pressed || touchPressed
    val position = remember { TilePosition() }
    val click by rememberUpdatedState(onClick)
    val longPress by rememberUpdatedState(onLongPress)

    // Lean (degrees) and push (px) used by the edge nudge.
    val leanY = remember { Animatable(0f) }
    val leanX = remember { Animatable(0f) }
    val push = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    val timing = Motion.profile
    val followMs = timing.follow(tempo?.rapid(android.os.SystemClock.uptimeMillis()) == true)
    val scaleState = animateFloatAsState(
        targetValue = when {
            reduced -> if (focused || moving) focusScale else 1f
            pressed -> (if (focused || moving) focusScale else 1f) * PRESS_RATIO
            focused || moving -> focusScale
            else -> 1f
        },
        // A changed target starts at the current scale, even halfway through a press.
        animationSpec = if (reduced) androidx.compose.animation.core.snap()
            else tween(if (pressed) timing.press else followMs, easing = Motion.Follow),
        label = "tile-scale",
    )
    val scale by scaleState
    // Keep the cached tile display list through the focus transition.
    // The layer tracks every scale change, but the raster only swaps once.
    val focusRaster by remember(scaleState, focusScale) {
        derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy<Boolean>()) {
            scaleState.value > (1f + focusScale) / 2f
        }
    }
    val liftState = animateFloatAsState(
        targetValue = if (focused || moving) 1f else 0f,
        animationSpec = if (reduced) androidx.compose.animation.core.snap() else tween(followMs, easing = Motion.Follow),
        label = "tile-lift",
    )
    val lift by liftState
    val style = AerialSettings.focusStyle
    val luminous = style == FocusStyle.Magic
    val localRing = !luminous && (!style.sliding || inFolder || moving)
    val ringState = animateFloatAsState(
        targetValue = if (localRing) 1f else 0f,
        animationSpec = if (reduced) androidx.compose.animation.core.snap() else tween(109, easing = Motion.EaseOut),
        label = "tile-ring",
    )
    val ring by ringState
    // The frame comes on quickly with the zoom and goes off faster still, so moving along a row
    // never shows two frames at once. It grows out from the tile's edge to its place.
    val ringInState = animateFloatAsState(
        targetValue = if (localRing && (focused || moving)) 1f else 0f,
        animationSpec = if (reduced) androidx.compose.animation.core.snap()
            else tween(if (focused || moving) followMs else timing.press, easing = Motion.Follow),
        label = "tile-ring-in",
    )
    val ringIn by ringInState
    // Whether the shadow and the frame are there at all changes once per focus move; the values
    // themselves are read only in the layers and draws below. Read in composition, every frame of
    // the springs recomposed the whole tile and threw away its drawing cache.
    val showShadow by remember { derivedStateOf { liftState.value > 0.01f } }
    val showFrame by remember { derivedStateOf { ringState.value > 0.01f && ringInState.value > 0.01f } }

    // tvOS "jiggle" while the app is being moved.
    val wobble = if (moving && !reduced) {
        rememberInfiniteTransition(label = "jiggle").animateFloat(
            initialValue = -1.3f, targetValue = 1.3f,
            // A sine, not a triangle: linear turned back hard at each end and read as a buzz.
            animationSpec = infiniteRepeatable(tween(130, easing = SineEasing), RepeatMode.Reverse),
            label = "jiggle-angle",
        )
    } else null

    // One small bump back, as tvOS does: at 0.45 damping it swung past rest and rocked once more.
    fun nudge(dx: Float, dy: Float) {
        if (reduced) return
        scope.launch {
            push.animateTo(Offset(dx * 7f, dy * 7f), tween(90, easing = Motion.EaseOut))
            push.animateTo(Offset.Zero, spring(dampingRatio = .84f, stiffness = 760f))
        }
        scope.launch {
            leanY.animateTo(dx * 5f, tween(90, easing = Motion.EaseOut))
            leanY.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 420f))
        }
        scope.launch {
            leanX.animateTo(-dy * 5f, tween(90, easing = Motion.EaseOut))
            leanX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 420f))
        }
    }

    val aligned = if (edge == 0) modifier else modifier.graphicsLayer {
        translationX = edge * (size.width * (scale - 1f) / 2f).roundToInt().toFloat()
    }
    Box(aligned.size(width, height)) {
        // Keep at most the first row's decorations attached. Moving focus then only
        // changes layer alpha instead of inserting/removing children mid-animation.
        val keepDockLayers = timing == TvMotion.Natural && (firstRow || nameOnPlate && AerialSettings.showAllNames) && !reduced && !AerialSettings.lite
        if (luminous && showShadow) {
            // Keep the entire reflection inside the decoration layer. Its pivot and scale
            // still follow the icon. No lighting is drawn along the top or sides.
            val depth = MagicGlow.DEPTH.dp
            val light = art.light
            Spacer(Modifier.align(Alignment.Center).requiredSize(width, height + depth * 2).graphicsLayer {
                scaleX = tileAxisZoom(width.roundToPx().toFloat(), scale, focusScale)
                scaleY = tileAxisZoom(height.roundToPx().toFloat(), scale, focusScale)
                rotationY = leanY.value
                rotationX = leanX.value
                rotationZ = wobble?.value ?: 0f
                translationX = push.value.x
                translationY = push.value.y
                cameraDistance = 14f * density
                alpha = lift * opacity()
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }.drawWithCache {
                // Only an actual label below the tile shortens the reflection. Keep the
                // grid transition in the drawing cache instead of recomposing the row.
                val below = showName && gridCaption?.value != false
                val glow = MagicGlow.image(light, width.value, height.value, corner.value, below).asImageBitmap()
                val extent = IntSize(size.width.roundToInt(), (depth * 2).roundToPx())
                val start = IntOffset(0, size.height.roundToInt() - extent.height)
                onDrawBehind {
                    drawImage(glow, dstOffset = start, dstSize = extent, filterQuality = FilterQuality.Low)
                }
            })
        } else if (!luminous && (keepDockLayers || showShadow) && !AerialSettings.lite && DiagLayers.shows("shadow")) {
            // A lifted tile casts a soft shadow below it, as cards do on tvOS. The system's
            // elevation shadow is too faint to read on a TV; this one is baked, so it costs one
            // image draw while a tile is lifted.
            Canvas(
                Modifier
                    .size(width, height)
                    .graphicsLayer {
                        zoom(scale, focusScale)
                        rotationY = leanY.value
                        rotationX = leanX.value
                        rotationZ = wobble?.value ?: 0f
                        translationX = push.value.x
                        translationY = push.value.y + ShadowDrop.toPx() * lift
                        cameraDistance = 14f * density
                        alpha = if (showShadow) lift * opacity() else 0f
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
            ) {
                val shadow = tileShadow(size.width.roundToInt(), size.height.roundToInt(), corner.toPx(), ShadowBlur.toPx())
                translate(-shadow.ext, -shadow.ext) { drawImage(shadow.image) }
            }
        }
        TileInputBox(enabled, access, input = { interactive ->
            Modifier
                .size(width, height)
                .onGloballyPositioned { position.coordinates = it }
                .graphicsLayer {
                    alpha = opacity()
                    // Fading into the screensaver, without an offscreen buffer per tile: every tile
                    // of both rows fades at once (Xiaomi MiTV-MFTR0 over the aerial film, four
                    // screensaver entries: 49 janky frames with the buffers, 27 without). The logo
                    // over the plate lets a little of it through meanwhile, unseen in a fade that short.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    zoom(scale, focusScale)
                    rotationY = leanY.value
                    rotationX = leanX.value
                    rotationZ = wobble?.value ?: 0f
                    translationX = push.value.x
                    translationY = push.value.y
                    cameraDistance = 14f * density
                    // The plain rounded rect holds the continuous outline the tile draws itself,
                    // and the hardware clips to it for free.
                    shape = tileClip
                    clip = true
                }
                .focusRequester(focusRequester)
                .onFocusChanged {
                    if (it.isFocused && !focused) Sounds.focusMoved()
                    focused = it.isFocused
                    if (it.isFocused) onFocused() else {
                        touchPressed = false
                        keyPress.cancel()
                    }
                }
                .onKeyEvent { e ->
                    if (!interactive) return@onKeyEvent false
                    val code = e.nativeKeyEvent.keyCode
                    val down = e.type == KeyEventType.KeyDown
                    val dir = when (code) {
                        NativeKeyEvent.KEYCODE_DPAD_LEFT -> FocusDirection.Left
                        NativeKeyEvent.KEYCODE_DPAD_RIGHT -> FocusDirection.Right
                        NativeKeyEvent.KEYCODE_DPAD_UP -> FocusDirection.Up
                        NativeKeyEvent.KEYCODE_DPAD_DOWN -> FocusDirection.Down
                        else -> null
                    }
                    if (dir != null) {
                        if (down) keyPress.cancel()
                        // A held key repeats: the wall is told once, on the first press, or the tile
                        // stayed pushed and leaning and the limit sound ran on while the key was held.
                        if (down && !focusManager.moveFocus(dir) && e.nativeKeyEvent.repeatCount == 0) {
                            Sounds.limit()
                            when (dir) {
                                FocusDirection.Left -> nudge(-1f, 0f)
                                FocusDirection.Right -> nudge(1f, 0f)
                                FocusDirection.Up -> nudge(0f, -1f)
                                else -> nudge(0f, 1f)
                            }
                        }
                        return@onKeyEvent true
                    }
                    if (code != NativeKeyEvent.KEYCODE_MENU && !e.isSelect()) return@onKeyEvent false
                    keyPress.handle(e.nativeKeyEvent, scope,
                        click = { Sounds.select(); click(position.bounds()?.asFocusedTile(focusScale)) },
                        menu = { if (keyWindow.hasWindowFocus()) { Sounds.menu(); longPress(position.bounds()) } },
                    )
                    true
                }
                // Touch (issue #60): a tap opens the app and a long press opens its menu, both
                // focusing the tile first. The lift that ends a long press belongs to this tile's
                // gesture, so it cannot choose the menu's first row. A drag that scrolls the grid
                // cancels both.
                .pointerInput(interactive, component) {
                    if (!interactive) return@pointerInput
                    detectTapGestures(
                        onPress = {
                            keyPress.cancel()
                            touchPressed = true
                            try { tryAwaitRelease() } finally { touchPressed = false }
                        },
                        onTap = {
                            runCatching { focusRequester.requestFocus() }
                            Sounds.select()
                            click(position.bounds()?.asFocusedTile(focusScale))
                        },
                        onLongPress = {
                            touchPressed = false
                            runCatching { focusRequester.requestFocus() }
                            Sounds.menu()
                            longPress(position.bounds())
                        },
                    )
                }
                .focusProperties { if (rowEnd) right = FocusRequester.Cancel }
                // The tile's name for a screen reader (TalkBack, issue #1476), whether or not it is
                // drawn under the tile; double tap opens the app, a long one opens its menu.
                .semantics {
                    contentDescription = label
                    role = Role.Button
                    if (interactive) {
                        onClick { Sounds.select(); click(position.bounds()?.asFocusedTile(focusScale)); true }
                        onLongClick { Sounds.menu(); longPress(position.bounds()); true }
                    } else disabled()
                }
                .focusable(interactive)
        }) {
            Spacer(Modifier.fillMaxSize().drawWithCache {
                val w = size.width.roundToInt()
                val h = size.height.roundToInt()
                val full = IntSize(w, h)
                // The plate is a picture made once: the artwork cut to the continuous outline with
                // its rim, so a tile is one image draw, as before. Cut on the GPU (a path, or masks
                // sampled with the artwork) it took the Xiaomi MFTR0 from 11ms to 15-72ms a frame.
                // There are two, each shown pixel for pixel: one at rest size, and one at the focused
                // size, made the first time the tile is focused. With only the rest one, the focus
                // zoom stretched it and banners read soft (issue #307); with only the focused one,
                // tiles at rest were shrunk and lost a little.
                val fw = focusedPx(size.width, focusScale)
                val fh = focusedPx(size.height, focusScale)
                // Made in the background (TileFaces.prepare). Until it is there the artwork is drawn
                // as it is, inside the layer's rounded clip: nearly the same picture, and the tiles
                // show at once instead of waiting for the faces.
                val rim by lazy(LazyThreadSafetyMode.NONE) { tileRim(w, h, corner.toPx(), 0.5.dp.toPx()) }
                var cachedGlint: TileGlint? = null
                var fallbackClip: androidx.compose.ui.graphics.Path? = null
                var clipSize = IntSize.Zero
                onDrawBehind {
                    // Plate and logo are placed in the face's pixels; at focus the zoom undoes the scale.
                    // Reduced motion never requests the zoomed face. Draw the warmed rest
                    // image directly instead of waiting for an unrequested second size.
                    val lifted = !reduced && focusRaster
                    val pw = if (lifted) fw else w
                    val ph = if (lifted) fh else h
                    // Lite: no sheen (a shader per frame) and no parallax on the focused tile.
                    val lite = AerialSettings.lite
                    scale(size.width / pw, size.height / ph, pivot = Offset.Zero) {
                        val made = if (art.placeholder) null else TileFaces.forDrawing(art.back, pw, ph, iconShape)
                            ?: if (lifted) TileFaces.ready(art.back, w, h, iconShape) else null
                        if (made != null) {
                            fallbackClip = null
                            drawImage(made, dstSize = IntSize(pw, ph),
                                filterQuality = if (made.width > pw || made.height > ph) FilterQuality.Medium else FilterQuality.Low)
                        } else {
                            // Cut to the outline here too, not only by the layer: Redmi X50 (MiTV-NSOP0,
                            // Novatek, Android 9) showed the focused tile square-cornered as Back
                            // started the screensaver (issue #654). Only until the face is made.
                            if (!rawLogged[0] && (focused || lift > 0.01f)) { rawLogged[0] = true; DiagLog.i("tile $label drawn before its face, ${pw}x$ph") }
                            // While a placeholder animates, only rebuild its path at the raster swap.
                            val target = IntSize(pw, ph)
                            val outline = fallbackClip?.takeIf { clipSize == target } ?: smoothRectPath(
                                Rect(0f, 0f, pw.toFloat(), ph.toFloat()), corner.toPx() * pw / size.width,
                            ).also { fallbackClip = it; clipSize = target }
                            clipPath(outline) {
                                if (iconShape == 0) {
                                    drawImage(art.back, dstSize = IntSize(pw, ph), filterQuality = FilterQuality.Medium)
                                } else {
                                    drawRect(art.tint, size = androidx.compose.ui.geometry.Size(pw.toFloat(), ph.toFloat()))
                                    val fit = DockSize.artScale(pw, ph, art.back.width, art.back.height, iconShape)
                                    val bw = (art.back.width * fit).roundToInt()
                                    val bh = (art.back.height * fit).roundToInt()
                                    drawImage(art.back, dstOffset = IntOffset((pw - bw) / 2, (ph - bh) / 2),
                                        dstSize = IntSize(bw, bh), filterQuality = FilterQuality.Medium)
                                }
                            }
                        }
                        art.fore?.let { fore ->
                            val at = art.foreAt
                            // Parallax: the logo travels further than the plate when the tile leans.
                            val px = if (lite) 0f else leanY.value / 7f * pw * 0.035f
                            val py = if (lite) 0f else -leanX.value / 7f * ph * 0.035f
                            // Keep adaptive icons proportional and inside the round mask.
                            val limit = if (iconShape == 2) .62f else .74f
                            val fit = limit * pw / maxOf(fore.width, fore.height)
                            val fw = if (iconShape == 0) at.width * pw else fore.width * fit
                            val fh = if (iconShape == 0) at.height * ph else fore.height * fit
                            val left = if (iconShape == 0) at.left * pw else (pw - fw) / 2
                            val top = if (iconShape == 0) at.top * ph else (ph - fh) / 2
                            drawImage(
                                fore,
                                dstOffset = IntOffset((left + px).roundToInt(), (top + py).roundToInt()),
                                dstSize = IntSize(fw.roundToInt(), fh.roundToInt()),
                                filterQuality = FilterQuality.Medium,
                            )
                        }
                    }
                    if (!lite && !reduced && lift > 0.01f) {
                        // Light from above: a soft sheen across the top, brighter where the tile leans toward it.
                        val glint = cachedGlint ?: TileGlint(size.width, size.height, corner.toPx()).also { cachedGlint = it }
                        glint.follow(size.width * leanY.value / 7f * 0.25f)
                        drawRect(glint.brush, alpha = lift * if (style.sliding) 0.7f else 1f, blendMode = BlendMode.Screen)
                    }
                    // A focused tile's rim catches a little more light.
                    if (!style.sliding && lift > 0.01f) drawImage(rim, dstSize = full, alpha = 0.08f * lift)
                }
            })
        }

        if (!luminous && ((keepDockLayers && localRing) || showFrame)) {
            // The frame sits outside the tile, so it is drawn on its own unclipped layer that moves
            // exactly as the tile does: same lift, lean, push and jiggle.
            Spacer(
                Modifier
                    .size(width, height)
                    .graphicsLayer {
                        zoom(scale, focusScale)
                        rotationY = leanY.value
                        rotationX = leanX.value
                        rotationZ = wobble?.value ?: 0f
                        translationX = push.value.x
                        translationY = push.value.y
                        cameraDistance = 14f * density
                        alpha = if (showFrame) ring * ringIn * opacity() else 0f
                        // No offscreen buffer while fading: it would be only tile-sized and clip the
                        // frame down to the four corner arcs that reach inside the tile's bounds.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .drawWithCache {
                        // The material is independent of the frame's animated gap.
                        // Avoid allocating a cache key and taking the shared lock every frame.
                        val frame = focusArtwork(style, size.width.roundToInt(), size.height.roundToInt(), corner.toPx(), density)
                        val padding = FocusOptics.padding(density)
                        val gap = RingGap.toPx() * 0.6f
                        onDrawBehind {
                            val e = padding - gap * (1f - ringIn)
                            translate(-e, -e) {
                                scale((size.width + 2 * e) / frame.width, (size.height + 2 * e) / frame.height, pivot = Offset.Zero) {
                                    drawImage(frame)
                                }
                            }
                        }
                    }
            )
        }

        val capsule = nameOnPlate && AerialSettings.showAllNames
        if (showName && focused && enabled && !moving && label.length >= 4 && gridCaption?.value != false) {
            // Only measure a settled name, never every cell during a cross-row move.
            val size = with(androidx.compose.ui.platform.LocalDensity.current) {
                if (capsule) 12.sp.toPx() else Type.Headline.fontSize.toPx()
            }
            val labelRoom = (width.value + (if (AerialSettings.showAllNames) 12f else 36f) -
                (if (capsule) DockSize.LABEL_PADDING * 2f else 0f)) * tileDensity
            LaunchedEffect(label, labelRoom, size, keyWindow) {
                delay(TileNameHint.DELAY)
                val bounds = position.bounds() ?: return@LaunchedEffect
                val paint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = size
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
                if (paint.measureText(label) <= labelRoom) return@LaunchedEffect
                val hint = TileNameHint.show(keyWindow, label, bounds.center.x, bounds.top, bounds.bottom,
                    maxOf(size, 15f * tileDensity)) ?: return@LaunchedEffect
                try { delay(TileNameHint.HOLD) } finally { TileNameHint.hide(hint) }
            }
        }
        if (showName && DiagLayers.shows("names")) BasicText(
            text = label,
            style = Type.Headline.copy(
                textAlign = TextAlign.Center,
                fontSize = if (capsule) 12.sp else Type.Headline.fontSize,
                lineHeight = if (capsule) 15.sp else Type.Headline.lineHeight,
                platformStyle = if (capsule) PlatformTextStyle(includeFontPadding = false) else Type.Headline.platformStyle,
                // Names sit on the wallpaper; a soft shadow keeps them readable over bright photos.
                shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = height + if (capsule) DockSize.LABEL_GAP.dp else 10.dp)
                .requiredSize(width + if (AerialSettings.showAllNames) 12.dp else 36.dp,
                    if (capsule) DockSize.LABEL_HEIGHT.dp else 24.dp)
                .graphicsLayer {
                    // Preserve contrast on glass. Only plain grid labels dim when unfocused.
                    alpha = if (gridCaption?.value == false) 0f else
                        (if (capsule) 1f else if (AerialSettings.showAllNames || inFolder) 0.82f + 0.18f * lift else lift) * opacity()
                    // Keep the shadow outside the text bounds when the name is dimmed or fading.
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    // Sits just under the lifted tile, and rises into place as it appears.
                    translationY = if (capsule) DockSize.captionTravel(height.toPx(), scale) else height.toPx() * (scale - 1f) / 2f - (1f - lift) * 6.dp.toPx() +
                        if (nameOnPlate) 0f else ring * ringIn * (RingGap + RingWidth).toPx() * scale
                }.then(if (capsule) shelfCaption(label, width) else Modifier),
        )
    }
}


/** Exclude hidden ascenders and descenders when a long Dock name is ellipsized. */
internal fun captionInk(label: String, paint: android.text.TextPaint, hanFace: android.graphics.Typeface,
                        available: Int): android.graphics.Rect {
    val visible = android.text.TextUtils.ellipsize(label, paint, available.toFloat(),
        android.text.TextUtils.TruncateAt.END).toString()
    val bounds = android.graphics.Rect()
    if (visible.isEmpty()) return bounds
    val part = android.graphics.Rect()
    val latin = paint.typeface
    fun add(start: Int, end: Int, face: android.graphics.Typeface?) {
        if (start >= end) return
        paint.typeface = face
        paint.getTextBounds(visible, start, end, part)
        bounds.union(part)
    }
    var from = 0
    forEachHanRun(visible) { start, end ->
        add(from, start, latin)
        add(start, end, hanFace)
        from = end
    }
    add(from, visible.length, latin)
    paint.typeface = latin
    return bounds
}

/** Keep the background still as the measured glyphs move to their optical centre. */
@Composable
private fun shelfCaption(label: String, width: Dp): Modifier {
    val finish = if (app.orchard.tv.settings.Restricted.active) 0 else AerialSettings.plateStyle
    val resolver = LocalFontFamilyResolver.current
    val face = resolver.resolve(Type.Headline.fontFamily,
        androidx.compose.ui.text.font.FontWeight.W600).value as android.graphics.Typeface
    // HaloText renders Han runs in the heavier system face, even in mixed names.
    val hanFace = if (remember(label) { hasHan(label) }) resolver.resolve(
        androidx.compose.ui.text.font.FontFamily.SansSerif,
        androidx.compose.ui.text.font.FontWeight.W700).value as android.graphics.Typeface else face
    val density = androidx.compose.ui.platform.LocalDensity.current
    val px = with(density) { 12.sp.toPx() }
    val available = with(density) {
        ((width + 12.dp).roundToPx() - 2 * DockSize.LABEL_PADDING.dp.roundToPx()).coerceAtLeast(1)
    }
    val bounds = remember(label, px, face, hanFace, available) {
        val brush = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            textSize = px
            letterSpacing = Type.Headline.letterSpacing.value
        }
        captionInk(label, brush, hanFace, available)
    }
    val shape = RoundedCornerShape(50)
    return Modifier.wrapContentWidth(Alignment.CenterHorizontally)
        .background(Color(DockSize.captionFill(finish)), shape)
        .border(1.dp, Color(DockSize.captionRim(finish)), shape)
        .padding(horizontal = DockSize.LABEL_PADDING.dp)
        .layout { text, constraints ->
            val placeable = text.measure(constraints.copy(minHeight = 0))
            val h = maxOf(placeable.height, constraints.minHeight)
            val baseline = placeable[FirstBaseline]
            val target = DockSize.captionBaseline(h, bounds.top, bounds.bottom, baseline + (h - placeable.height) / 2)
            layout(placeable.width, h) { placeable.placeRelative(0, target - baseline) }
        }
}

/**
 * A side of the focused tile in pixels: about [focusedDockScale] times [px], grown by the same whole
 * number of pixels at both ends, so a face of this size lands exactly on the screen's pixels. At
 * 294 px × 1.15 = 338.1 the face drifted across pixel boundaries and was resampled on the screen,
 * which cost about as much sharpness as the stretch it replaced (Xiaomi MiTV-MFTR0, issue #307).
 */
private fun focusedPx(px: Float, focusScale: Float = focusedDockScale): Int {
    val r = px.roundToInt()
    return r + 2 * (r * (focusScale - 1f) / 2f).roundToInt()
}

/** The tile's zoom for [scale], per axis, so that at [focusedDockScale] each side is exactly [focusedPx]. */
private fun GraphicsLayerScope.zoom(scale: Float, focusScale: Float) {
    scaleX = tileAxisZoom(size.width, scale, focusScale)
    scaleY = tileAxisZoom(size.height, scale, focusScale)
}

// A wide focus ring can consume the entire growth budget. Preserve the
// press animation at 1x without dividing by zero or producing a NaN layer.
internal fun tileAxisZoom(pixels: Float, scale: Float, focusScale: Float): Float {
    if (focusScale == 1f || pixels <= 0f) return scale
    val t = (scale - 1f) / (focusScale - 1f)
    return 1f + t * (focusedPx(pixels, focusScale) / pixels - 1f)
}

/**
 * Tile faces by artwork and pixel size. A face is a path drawn with anti-aliasing on the CPU: made
 * on a tile's first draw, the whole grid's took the main thread about 120 ms in the frame the tiles
 * first appear on a cold start (Xiaomi MiTV-MFTR0, release build; more on slower TVs). Home makes
 * them on background threads before it shows the tiles ([prepare]); a tile only draws them.
 * Bound retained pixels even while AppCatalog retains every original artwork.
 */
object TileFaces {
    private data class FaceSize(val width: Int, val height: Int, val iconShape: Int)
    private data class FaceKey(val owner: Long, val size: FaceSize)
    private val owners = java.util.WeakHashMap<ImageBitmap, Long>()
    private var serial = 0L
    private val made = LinkedHashMap<FaceKey, ImageBitmap>(32, 0.75f, true)
    private var bytes = 0L
    @Volatile private var trimEpoch = 0L
    private fun FaceKey.cost() = size.width.toLong() * size.height * 4
    private fun lookup(back: ImageBitmap, size: FaceSize) =
        owners[back]?.let { made[FaceKey(it, size)] }

    // Only tiles currently missing a face subscribe. Completing two icons must not cause
    // every other tile on Home and in an open folder to re-record its drawing commands.
    private val waiting = java.util.WeakHashMap<ImageBitmap, MutableState<Boolean>>()

    internal fun forDrawing(back: ImageBitmap, w: Int, h: Int, iconShape: Int = 0): ImageBitmap? =
        synchronized(made) {
            val face = lookup(back, FaceSize(w, h, iconShape))
            if (face == null) waiting.getOrPut(back) { mutableStateOf(false) }.value
            face
        }

    /** The size and corner style [prepare] last made the faces at rest. */
    @Volatile private var restKey: FaceSize? = null
    // A newer pressure trim must survive completion of an older background prepare.
    @Volatile private var restWarmup: Any? = null

    internal fun needsRestWarmup() = restWarmup != null

    /**
     * Drops the faces at any other size than at rest (the focused ones, about 250 KB each): a tile
     * makes its own again when it is next focused. For the system's low-memory signals.
     */
    fun trimMemory(dropRest: Boolean = false) = synchronized(made) {
        trimEpoch++
        if (dropRest) {
            restWarmup = Any()
            made.clear()
            owners.clear()
            bytes = 0L
            return@synchronized
        }
        val keep = restKey
        made.keys.retainAll { it.size == keep }
        bytes = made.keys.sumOf { it.cost() }
    }

    fun ready(back: ImageBitmap, w: Int, h: Int, iconShape: Int = 0): ImageBitmap? =
        synchronized(made) { lookup(back, FaceSize(w, h, iconShape)) }

    fun face(back: ImageBitmap, w: Int, h: Int, radius: Float, rimWidth: Float, iconShape: Int = 0): ImageBitmap {
        // Both the catalog and visible grid can request the same expensive raster.
        // Serialize only workers for this specific image. Readers never wait for drawing.
        return synchronized(back) {
            buildFace(back, w, h, radius, rimWidth, iconShape)
        }
    }

    private fun buildFace(back: ImageBitmap, w: Int, h: Int, radius: Float,
        rimWidth: Float, iconShape: Int, speculativeEpoch: Long? = null): ImageBitmap {
        val key = FaceSize(w, h, iconShape)
        val epoch = synchronized(made) { lookup(back, key)?.let { return it }; trimEpoch }
        val face = tileFace(back, w, h, radius, rimWidth, iconShape)
        val pending = synchronized(made) {
            if (epoch != trimEpoch) return face
            lookup(back, key)?.let { return it }
            val entry = FaceKey(owners.getOrPut(back) { ++serial }, key)
            val limit = ResourceBudget.current.artworkMb * 1024L * 1024L
            if (entry.cost() > limit) return face
            // The prediction may race an actual focus request or a memory trim.
            // Never let it displace even one already prepared tile.
            if (speculativeEpoch != null && (epoch != speculativeEpoch || bytes + entry.cost() > limit)) return face
            made[entry] = face
            bytes += entry.cost()
            val oldest = made.keys.iterator()
            while (bytes > limit && oldest.hasNext()) {
                bytes -= oldest.next().cost()
                oldest.remove() // A draw can still hold the bitmap. Never recycle here.
            }
            waiting.remove(back)
        }
        // A fast worker can finish in the same global snapshot that created the
        // waiter's state. Publish in a fresh snapshot so this first write is visible
        // even before the next frame. The removed waiter has exactly one writer.
        if (pending != null) Snapshot.withMutableSnapshot { pending.value = true }
        return face
    }

    // The caption still limits focus travel when the glass plate is hidden.
    internal fun dockPreloadZoom(height: Float) =
        tileFocusZoom(focusedDockScale, AerialSettings.focusStyle, height, AerialSettings.showAllNames)

    /**
     * Makes the faces of [arts] at rest on a screen [screenW] px wide at [density], as AppTile will
     * draw them, several at a time; with [focused], the focused faces instead. Off the main thread.
     * Sizes worked out exactly as AppTile's: a face of another size is simply made there.
     */
    suspend fun prepare(arts: List<TileArt>, screenW: Int, density: Float, focused: Boolean = false): Unit = coroutineScope {
        val ticket = if (focused) null else restWarmup
        val columns = AerialSettings.homeColumns
        val iconShape = AerialSettings.iconShape
        val width = DockSize.tileWidth(screenW / density, columns, AerialSettings.homeDockSize, iconShape)
        val height = DockSize.tileHeight(width, iconShape)
        val w = (width * density).roundToInt()
        val h = (height * density).roundToInt()
        val zoom = if (focused) {
            if (ResourceBudget.current.staticGlass(hardware = true)) return@coroutineScope
            dockPreloadZoom(height)
        } else 1f
        val fw = focusedPx(w.toFloat(), zoom)
        val fh = focusedPx(h.toFloat(), zoom)
        if (focused && fw == w && fh == h) return@coroutineScope
        val radius = appTileCorner(width.dp, iconShape).value * density * fw / w
        val rim = 0.5f * density * fw / w
        if (!focused) {
            val key = FaceSize(w, h, iconShape)
            // Another number of apps a row: the faces at the old size go, focused ones too.
            val resized = restKey != null && restKey != key
            restKey = key
            if (resized) trimMemory()
        }
        val epoch = trimEpoch
        // A background trim can race the handoff from the main thread.
        if (focused && needsRestWarmup()) return@coroutineScope
        val mb = ResourceBudget.current.artworkMb
        val targets = arts.asSequence().distinctBy { it.back }.take(preloadCount(w, h, columns, focused, mb)).toList()
        // Don't evict rows already warmed for Down to make room for speculative focus copies.
        // The selected tile still requests its own face on demand.
        val slots = if (focused) focusSlots(mb, synchronized(made) { bytes }, fw, fh, columns) else targets.size
        val todo = targets.asSequence().filter { ready(it.back, fw, fh, iconShape) == null }.take(slots).toList()
        // A few at a time, so the tiles appear in order (and Home's first frames keep a core).
        for (batch in todo.chunked(BATCH)) {
            if (epoch != trimEpoch) return@coroutineScope
            batch.map { art -> async { runCatching { face(art.back, fw, fh, radius, rim, iconShape) } } }.awaitAll()
        }
        if (ticket == null || targets.isEmpty()) return@coroutineScope
        val size = FaceSize(w, h, iconShape)
        val shelf = arts.take(columns).distinctBy { it.back }.take(targets.size)
        synchronized(made) {
            if (restWarmup === ticket && restKey == size && shelf.all { lookup(it.back, size) != null }) {
                restWarmup = null
            }
        }
    }

    internal fun focusSlots(mb: Long, used: Long, w: Int, h: Int, columns: Int): Int =
        ((mb * 1024 * 1024 - used) / (w.toLong() * h * 4).coerceAtLeast(1))
            .coerceIn(0, columns.toLong()).toInt()

    // Keep space for at least one focused tile. Generating a full extra row when it
    // cannot fit just evicts the visible shelf, especially with four large icons.
    internal fun preloadAnchor(row: Int, firstPage: Int, fits: Boolean): Int =
        if (fits && row < firstPage) 1 else maxOf(1, row)

    internal fun preloadCount(w: Int, h: Int, columns: Int, focused: Boolean, mb: Long, windowRows: Int = 3): Int {
        val rest = w.toLong() * h * 4L
        val width = focusedPx(w.toFloat())
        val height = focusedPx(h.toFloat())
        val limit = mb * 1024 * 1024
        val shelf = minOf(limit, rest * columns)
        if (focused) return focusSlots(mb, shelf, width, height, columns)
        val reserved = minOf(width.toLong() * height * 4, (limit - shelf).coerceAtLeast(0))
        val rows = if (mb <= 3) 3 else windowRows.coerceIn(3, 5)
        return ((limit - reserved) / rest.coerceAtLeast(1)).coerceIn(0, rows.toLong() * columns).toInt()
    }

    // The bitmap cache already owns these faces. Hint only the first hidden rows
    // to RenderThread, without allocating bitmaps or forcing a drawing pass.
    internal fun uploadAllowance(mb: Long, row: Int, lean: Boolean): Long = when {
        lean || row != 1 || mb <= 3 -> 0L
        else -> minOf(1536L * 1024, mb * 256L * 1024)
    }

    // Same column in the first row below the shelf. An incomplete final row
    // clamps to its last tile; this is only an upload hint, not focus policy.
    internal fun revealTarget(selected: Int, columns: Int, shelfRows: Int, end: Int): Int {
        if (columns <= 0 || shelfRows !in 1..2 || selected !in 0 until columns * shelfRows) return -1
        val first = columns * shelfRows
        return if (first >= end) -1 else minOf(first + selected % columns, end - 1)
    }

    // Observe input on the caller (the UI dispatcher), only while hints are in flight.
    // No polling during idle; a key interrupts the remaining speculative work.
    internal suspend fun uploadWhileIdle(canUpload: () -> Boolean, hints: suspend () -> Unit) {
        if (!canUpload()) return
        coroutineScope {
            val worker = launch(Dispatchers.Default) { hints() }
            val monitor = launch {
                snapshotFlow(canUpload).first { !it }
                worker.cancel()
            }
            try { worker.join() } finally { monitor.cancel() }
        }
    }

    // Use the real layout size. Folders may fit narrower tiles than Home.
    @Composable
    internal fun WarmRows(apps: List<app.orchard.tv.apps.AppEntry>, row: Int, columns: Int, width: Dp, height: Dp,
        firstPageRows: Int = 3, canUpload: (() -> Boolean)? = null, inputAt: (() -> Long)? = null,
        selected: androidx.compose.runtime.State<Int>? = null, shelfRows: Int = 1, nextZoom: Float = 1f) {
        val idle by rememberUpdatedState(canUpload)
        val lastKey by rememberUpdatedState(inputAt)
        val d = androidx.compose.ui.platform.LocalDensity.current.density
        val shape = AerialSettings.iconShape
        val lean = AerialSettings.lowEnd
        // A six-column shelf plus its first page can show four rows. Warm the
        // last one too, without extending the window on later scrolls or small TVs.
        val mb = ResourceBudget.current.artworkMb
        val staticGlass = LocalReducedMotion.current ||
            ResourceBudget.current.staticGlass(androidx.compose.ui.platform.LocalView.current.isHardwareAccelerated)
        val windowRows = if (row == 1 && !lean && !staticGlass && mb > 3) firstPageRows.coerceIn(3, 5) else 3
        LaunchedEffect(apps, row, columns, width, height, d, shape, lean, windowRows, staticGlass, shelfRows, nextZoom) {
            val w = (width.value * d).roundToInt().coerceAtLeast(1)
            val h = (height.value * d).roundToInt().coerceAtLeast(1)
            val radius = appTileCorner(width, shape).value * d
            val epoch = trimEpoch
            val count = preloadCount(w, h, columns, false, mb, windowRows)
            val start = ((row - 1).coerceAtLeast(0) * columns).coerceAtMost(apps.size)
            val end = (start + windowRows * columns).coerceAtMost(apps.size)
            val first = if (row > 1 && count < 2 * columns) (row * columns).coerceAtMost(end) else start
            withContext(Dispatchers.Default) {
                // Scan the same immutable list used for upload hints off the navigation frame.
                val arts = apps.subList(first, end).asSequence().map { it.art }.filterNot { it.placeholder }
                    .distinctBy { it.back }.take(count)
                for (art in arts) {
                    if (epoch != trimEpoch) break
                    if (ready(art.back, w, h, shape) != null) continue
                    // Only yield for a real raster. Hits must not reschedule a job per tile.
                    kotlinx.coroutines.yield()
                    if (epoch != trimEpoch) break
                    runCatching { face(art.back, w, h, radius, 0.5f * d, shape) }
                }
            }
            if (android.os.Build.VERSION.SDK_INT < 24 || staticGlass || idle == null ||
                epoch != trimEpoch || end <= columns) return@LaunchedEffect
            var remaining = uploadAllowance(mb, row, lean)
            if (remaining == 0L) return@LaunchedEffect
            // A key in the first 350 ms used to permanently skip all hints.
            // Wait for an uninterrupted interval without polling the UI thread.
            val stamp = snapshotFlow { if (idle?.invoke() == true) lastKey?.invoke() ?: 0L else null }
                .first { stamp ->
                    if (stamp == null) false else {
                        delay(350)
                        idle?.invoke() == true && (lastKey?.invoke() ?: 0L) == stamp
                    }
                }
            val next = revealTarget(selected?.value ?: -1, columns, shelfRows, end)
            uploadWhileIdle({ epoch == trimEpoch && idle?.invoke() == true && (lastKey?.invoke() ?: 0L) == stamp }) {
                val seen = HashSet<android.graphics.Bitmap>()
                // Prepare the landing tile first, then its neighbours under the same byte cap.
                val order = sequence {
                    if (next >= 0) yield(next)
                    for (i in columns until end) if (i != next) yield(i)
                }
                for (i in order) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    if (epoch != trimEpoch || remaining <= 0L) break
                    val art = apps[i].art
                    if (art.placeholder) continue
                    val tile = ready(art.back, w, h, shape) ?: continue
                    val before = remaining
                    val zoomed = if (i == next && nextZoom > 1f && !needsRestWarmup()) {
                        val fw = focusedPx(w.toFloat(), nextZoom)
                        val fh = focusedPx(h.toFloat(), nextZoom)
                        val cost = fw.toLong() * fh * 4L
                        if (cost + tile.asAndroidBitmap().byteCount <= remaining) {
                            if (epoch == trimEpoch && synchronized(made) { bytes + cost <= mb * 1024 * 1024 }) {
                                runCatching {
                                    synchronized(art.back) {
                                        if (epoch == trimEpoch) buildFace(art.back, fw, fh, radius * fw / w,
                                            .5f * d * fw / w, shape, speculativeEpoch = epoch)
                                    }
                                }
                            }
                            ready(art.back, fw, fh, shape)
                        } else null
                    } else null
                    for (image in listOfNotNull(tile, art.fore, zoomed)) {
                        val bitmap = image.asAndroidBitmap()
                        if (bitmap.isRecycled || bitmap.byteCount > remaining || !seen.add(bitmap)) continue
                        remaining -= bitmap.byteCount
                        runCatching { bitmap.prepareToDraw() }
                    }
                    if (remaining < before) delay(24)
                }
            }
        }
    }

    private const val BATCH = 2
}

private fun tileFace(back: ImageBitmap, w: Int, h: Int, radius: Float, rimWidth: Float, iconShape: Int): ImageBitmap {
    val src = back.asAndroidBitmap()
    val bitmap = createBitmap(w, h)
    android.graphics.Canvas(bitmap).apply {
        drawTileArtwork(bitmap, src, iconShape,
            smoothRectPath(Rect(0f, 0f, w.toFloat(), h.toFloat()), radius).asAndroidPath())
        drawBitmap(tileRim(w, h, radius, rimWidth, RIM_AT_REST).asAndroidBitmap(), 0f, 0f, null)
    }
    return bitmap.frozen().asImageBitmap()
}

/** Window bounds are needed only for launches and menus, never while the grid is scrolling. */
private class TilePosition {
    var coordinates: LayoutCoordinates? = null

    fun bounds(): Rect? = coordinates?.takeIf { it.isAttached }?.boundsInWindow()
}

/** The tile's rim: a hairline just inside its continuous outline, white at [alpha] on clear. */
private fun tileRim(w: Int, h: Int, radius: Float, width: Float, alpha: Float = 1f): ImageBitmap = baked(listOf("tile-rim", w, h, radius, width, alpha)) {
    val bitmap = createBitmap(w, h)
    android.graphics.Canvas(bitmap).apply {
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.White.copy(alpha = alpha).toArgb() }
        drawPath(smoothRectPath(Rect(0f, 0f, w.toFloat(), h.toFloat()), radius).asAndroidPath(), white)
        val inner = smoothRectPath(Rect(width, width, w - width, h - width), radius - width).asAndroidPath()
        drawPath(inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
    }
    bitmap.frozen().asImageBitmap()
}

/** A tile's shadow, soft black under its continuous outline; [ext] px of it lie outside the tile on each side. */
private class TileShadow(override val image: ImageBitmap, val ext: Float) : app.orchard.tv.ui.components.BakedImage

private fun tileShadow(w: Int, h: Int, corner: Float, blur: Float): TileShadow = baked(listOf("shadow", w, h, corner, blur)) {
    val ext = ceil(blur * 1.5f)
    val bitmap = createBitmap(w + 2 * ext.toInt(), h + 2 * ext.toInt())
    android.graphics.Canvas(bitmap).apply {
        translate(ext, ext)
        drawPath(
            smoothRectPath(Rect(0f, 0f, w.toFloat(), h.toFloat()), corner).asAndroidPath(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.Black.copy(alpha = 0.7f).toArgb()
                maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            },
        )
    }
    TileShadow(bitmap.frozen().asImageBitmap(), ext)
}
