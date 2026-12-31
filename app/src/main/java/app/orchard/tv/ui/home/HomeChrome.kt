package app.orchard.tv.ui.home

import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border

import android.os.Build
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import android.graphics.PorterDuff
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import app.orchard.tv.ui.components.smoothRectPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import app.orchard.tv.system.DiagLog
import kotlin.math.abs
import kotlin.math.ceil
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.TextUnit
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.orchard.tv.R
import androidx.compose.foundation.layout.fillMaxWidth
import app.orchard.tv.island.IslandClockBounds
import app.orchard.tv.island.IslandClockPart
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.DockSize
import app.orchard.tv.system.NetworkSpeedSampler
import app.orchard.tv.system.DeviceCapacitySnapshot
import app.orchard.tv.system.detailedLabel
import app.orchard.tv.system.StatusMetricFormat
import app.orchard.tv.settings.Restricted
import app.orchard.tv.settings.DesktopShortcut
import app.orchard.tv.settings.ClockHours
import app.orchard.tv.wallpaper.Images
import app.orchard.tv.system.MagicAppView
import app.orchard.tv.system.NetKind
import app.orchard.tv.system.NetworkStatus
import app.orchard.tv.ui.components.Dissolve
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.frozen
import app.orchard.tv.ui.components.glassEdge
import app.orchard.tv.ui.components.rememberFrostSwap
import app.orchard.tv.ui.components.smoothMask
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.InterText
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.wallpaper.DesktopText
import app.orchard.tv.settings.ClockMaterial
import app.orchard.tv.wallpaper.Wallpapers

import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.components.diagLayer
import app.orchard.tv.weather.Weather
import app.orchard.tv.weather.WeatherKind
import app.orchard.tv.weather.WeatherNow
import java.text.SimpleDateFormat
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import app.orchard.tv.ui.theme.HaloText as BasicText

/** Tick on the minute and refresh immediately after waking or a system clock correction. */
@Composable
fun rememberNow(): State<LocalDateTime> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now = remember { mutableStateOf(LocalDateTime.now()) }
    DisposableEffect(context, lifecycle) {
        fun refresh() { now.value = LocalDateTime.now() }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        var registered = false
        fun stop() {
            if (registered) {
                context.unregisterReceiver(receiver)
                registered = false
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
                    registered = true
                    refresh()
                }
                Lifecycle.Event.ON_RESUME -> refresh()
                Lifecycle.Event.ON_STOP -> stop()
                else -> Unit
            }
        }
        // A minute-long coroutine delay survives standby with its old value on Hisense VIDAA.
        // Adding the observer also dispatches ON_START/ON_RESUME if already in the foreground.
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }
    return now
}

/**
 * The time, 24- or 12-hour as chosen in Personalize ([ClockHours]). 12-hour time has no AM/PM, as on
 * tvOS and the iPhone's lock screen: the screensaver's clock takes over from Home's, and the two
 * must read the same.
 */
@Composable
fun timeText(now: LocalDateTime): String {
    val context = LocalContext.current
    val hours = AerialSettings.clockHours
    val twelve = remember(context, hours, now) { twelveHour(context, hours) }
    return now.format(if (twelve) clockTwelve else clockTwentyFour)
}

private val clockTwelve = DateTimeFormatter.ofPattern("h:mm")
private val clockTwentyFour = DateTimeFormatter.ofPattern("H:mm")

/** Whether to show 12-hour time: as chosen, or as the TV is set (24-hour where it says nothing). */
fun twelveHour(context: Context, hours: ClockHours): Boolean = when (hours) {
    ClockHours.H24 -> false
    ClockHours.H12 -> true
    ClockHours.System -> runCatching { android.provider.Settings.System.getString(context.contentResolver, android.provider.Settings.System.TIME_12_24) }.getOrNull() == "12"
}

@Composable
fun dateText(now: LocalDateTime): String {
    val locale = Locale.getDefault()
    // zh's best pattern runs the weekday into the date ("M月d日EEEE"); a space keeps them apart.
    val pattern = remember(locale) {
        DateFormat.getBestDateTimePattern(locale, "MMMMdEEEE")
            .replace(Regex("(?<=[^\\s,，'])EEEE"), " EEEE")
            .replace(Regex("EEEE(?=[^\\s,，'])"), "EEEE ")
    }
    // Android's SimpleDateFormat (ICU), not java.time: through desugaring, java.time gave the month
    // its stand-alone form, "23 октябрь" in Russian where a date needs "23 октября".
    val zone = ZoneId.systemDefault()
    return remember(now.toLocalDate(), pattern, locale, zone) {
        SimpleDateFormat(pattern, locale).format(Date(now.atZone(zone).toInstant().toEpochMilli()))
    }
}

/**
 * The home background, in two states as on tvOS 26. Focus in the top row: the picture itself, with
 * a plate of Liquid Glass under the row ([plate], in px at scroll 0). Focus down in the grid: the
 * whole screen turns to the plate's glass, the picture frosted and milky, not darkened (issue
 * #727: a darkened picture read as another background), so the plate spreads into it.
 *
 * Everything follows [scroll] (the grid's scroll, [collapse] being where the grid has fully come
 * in), so the change is exactly as fast as the movement that causes it. Nothing is blurred live:
 * the plate shows the part of a frosted copy baked small ahead of time (Images.frost) that lies
 * under it, stretched over the screen through a shader; the grid draws that same small glass
 * stretched. At rest a frame is one full-screen draw (plus the plate in the top row); both
 * pictures are drawn only through the middle of the scroll, since each frame that draws both costs
 * a second full-screen fill (Xiaomi MiTV-MFTR0: 90th percentile 20 -> 30 ms when the crossfade
 * ran end to end). Not the sharp picture dimmed by a colour filter instead: stretching the
 * full-size picture each frame made scrolling slower (MFTR0: median 40 -> 65 ms).
 */
@Composable
internal fun HomeBackground(
    backdrop: ImageBitmap?,
    frosted: ImageBitmap?,
    plate: Rect?,
    scroll: () -> Float,
    collapse: Float,
    /** How far the aerial wallpaper's film shows through (LiveWallpaper): picture and plate give way to it. */
    cover: () -> Float = { 0f },
    /**
     * Shade what shows through as a picture is shaded: an input's picture, which cannot be shaded
     * ahead. A film is not shaded, moving or stopped, nor is its picture (Wallpapers): shaded, the
     * aerials looked grey, and the screensaver carrying the film on was shaded twice (the owner,
     * Xiaomi MiTV-MFTR0).
     */
    shadeMoving: Boolean = false,
    /**
     * How far the film is stopped (0 to 1) with its glass ready ([frosted]) but its frame not yet
     * the picture, which takes a moment more where the frame is decoded again (Xiaomi
     * MiTV-MFTR0). Meanwhile the plate stands over the paused film, so the top row is back on
     * its glass with the rest of Home, the same plate it keeps once the picture is in.
     */
    filmStopped: () -> Float = { 0f },
    /** How far Home has given way to the screensaver carrying its wallpaper on: the plate goes. */
    toSaver: () -> Float = { 0f },
    /**
     * The glass for a moving film (Wallpapers.filmFrost, or [frosted] until it has one): the plate
     * stays over the film on it. Null where the film has none (an input's picture): the plate is
     * the smoke and the lit edge alone.
     */
    filmGlass: ImageBitmap? = null,
    /** The wallpaper's picture unshaded, shown [saverReveal] of the way and [saverPush] into its draw-in. */
    saverImage: ImageBitmap? = null,
    saverReveal: () -> Float = { 0f },
    saverPush: () -> Float = { 0f },
    /** How far Home is lifted on its shelf, apart from [scroll]: the plate goes up with the row, nothing fades. */
    lift: () -> Float = { 0f },
    /** The chosen wallpaper: a new [frosted] of the same one waits for the top row (see Pictures). */
    wallpaper: String? = null,
    /**
     * The film is the aerial wallpaper's, whose glass for where it stopped is ready once
     * [filmStopped]: until then the grid shows [filmGlass], the glass it had while it moved.
     */
    glassAwaitsStop: Boolean = false,
    /** The grid's own glass, where it is not the picture's ([frosted]): the aerial film's (Wallpapers.clipGlass). */
    gridGlass: ImageBitmap? = null,
    onVideoDockTint: ((State<Color>?) -> Unit)? = null,
    dockWave: DockWaveState? = null,
    finish: DockFinish? = null,
    reactiveLayer: Boolean = false,
) {
    val shade = remember { Images.homeShade.asImageBitmap() }
    Box(Modifier.fillMaxSize()) {
        // Over an input's picture, under the pictures: the shading a picture has.
        if (shadeMoving) Canvas(Modifier.fillMaxSize().diagLayer("shade")) {
            val stopped = maxOf(filmStopped(), cover())
            // Deep in the grid its glass covers everything.
            if (stopped < 0.01f || cover() < 0.01f || scroll() > collapse * 0.7f) return@Canvas
            drawImage(shade, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Low, alpha = stopped)
        }
        // Keep the lightweight grid canvas mounted over native wallpapers. Photos,
        // videos and transitions to other surfaces still use the full picture stack.
        if (reactiveLayer) {
            androidx.compose.runtime.key(wallpaper) { ReactiveGridPicture(backdrop, scroll, collapse, toSaver) }
        } else if (backdrop != null || !MagicAppView.reactive(wallpaper)) Box(Modifier.fillMaxSize().diagLayer("picture")) {
            // A held grid image belongs to its wallpaper. Reset it on a wallpaper change so an
            // earlier photo cannot reappear over the Follow App glow while focus moves.
            androidx.compose.runtime.key(wallpaper) {
                Pictures(backdrop, gridGlass ?: frosted, filmGlass.takeIf { glassAwaitsStop }, wallpaper, scroll, collapse, cover, filmStopped, toSaver)
            }
        }
        if (saverImage != null) Canvas(Modifier.fillMaxSize()) {
            val a = saverReveal()
            if (a > 0.01f) drawDrawingIn(saverImage, saverPush(), a)
        }
        Box(Modifier.fillMaxSize().diagLayer("plate")) {
            val movingWallpaper = wallpaper != null && Wallpapers.moves(wallpaper)
            if (movingWallpaper && AerialSettings.plateStyle == 1) {
                VideoLiquidDock(plate, scroll, collapse, lift, toSaver, wallpaper, onVideoDockTint, dockWave) {
                    if (AerialSettings.lite) null else {
                        val inMotion = filmStopped() < .5f
                        if (!inMotion) frosted ?: gridGlass
                        else {
                            val currentVideoGlass = Wallpapers.filmFrost.takeIf { Wallpapers.isVideo() }
                            currentVideoGlass ?: gridGlass ?: frosted
                        }
                    }
                }
            } else if (AerialSettings.plateStyle == 1) {
                ClearDock(plate, scroll, collapse, lift, toSaver, dockWave, finish)
            } else {
                // Where the film's frames cannot be had (Wallpapers.filmGlassless), the plate is the one
                // over a still picture, of the picture's glass, over the film moving or stopped: the
                // picture is the frame decoded where the film was let go, and the film goes on from it
                // (LiveWallpaper.goOnFromPicture; owner, TCL MT5879, issue #1238).
                // Its glass follows the film where frames of it are decoded in the app while it moves
                // ([filmGlass], every 15 s), so it is not the colours of a shot long gone.
                val filmGlassless = movingWallpaper && Wallpapers.filmGlassless
                val still = filmGlassless && (frosted ?: backdrop) != null
                val film = filmGlass.takeUnless { filmGlassless }
                val glass = when {
                    reactiveLayer -> null
                    still -> filmGlass ?: frosted ?: backdrop
                    else -> frosted ?: backdrop
                }
                Plate(glass, film, film != null,
                    filmGlassless, plate, scroll, collapse, cover, filmStopped, toSaver, lift, still, dockWave)
            }
        }
    }
}

/**
 * The sharp picture and the grid's glass. A new wallpaper fades in over the old, which stays whole
 * beneath it: crossfaded, the screen dimmed half-way through.
 *
 * The glass the grid shows stays while it shows (issue #727): a new [frosted] of the same
 * [wallpaper] (the aerial film stopped somewhere new: the exact frame's glass a few seconds after
 * it stopped) waits until the glass is out of sight, on the top row, where the plate takes it over
 * with its own fade. A film that has just stopped shows [filmGlass], the glass it had moving, until
 * the glass of where it stopped is in, which is mostly that same frame's (LiveWallpaper): holding
 * the grid's glass back meanwhile showed the film sharp as the grid came in, then frosted.
 */
@Composable
private fun Pictures(
    backdrop: ImageBitmap?,
    frosted: ImageBitmap?,
    filmGlass: ImageBitmap?,
    wallpaper: String?,
    scroll: () -> Float,
    collapse: Float,
    cover: () -> Float,
    filmStopped: () -> Float,
    toSaver: () -> Float,
) {
    // The grid's glass goes as the film carries on into the screensaver, as the apps do: the
    // screensaver over it is see-through, and the film showed frosted under it.
    // Only invalidate the canvas in the short part of a row change in which the
    // opacity actually changes. The caller keys this subtree by wallpaper.
    val opacity = remember(scroll, collapse, toSaver) {
        androidx.compose.runtime.derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy<Float>()) {
            gridFrostOpacity(scroll(), collapse, toSaver())
        }
    }
    fun gridGlass() = opacity.value
    fun moving(): Boolean = filmGlass != null && cover() > 0.01f && filmStopped() < 0.99f
    var held by remember { mutableStateOf(frosted) }
    LaunchedEffect(frosted, opacity, filmGlass) {
        if (held === frosted) return@LaunchedEffect
        // Show the first glass immediately, but avoid swapping a visible one mid-scroll.
        if (held != null) snapshotFlow { gridGlass() < 0.01f || moving() }.first { it }
        held = frosted
    }
    val sharedStill = backdrop != null && backdrop === held && filmGlass == null && wallpaper != null && !Wallpapers.moves(wallpaper)
    Dissolve(
        targetState = backdrop,
        durationMs = if (Wallpapers.moves()) 0 else 450,
        easing = Motion.EaseOut,
        modifier = Modifier.fillMaxSize(),
        label = "ambient",
        variableDuration = true,
    ) { bmp ->
        // In "Follow App" mode there is no frosted copy: the app's light is small and soft
        // already, so it makes the glass itself, changing with it.
        val tintInPlace = frosted == null
        Canvas(Modifier.fillMaxSize()) {
            val film = cover()
            // On the top row, the film alone through the window: nothing of Compose's full-screen.
            if (film > 0.99f && gridGlass() < 0.01f) return@Canvas
            if (bmp == null) {
                drawRect(Color.Black)
                return@Canvas
            }
            val full = IntSize(size.width.roundToInt(), size.height.roundToInt())
            if (sharedStill && film == 0f) {
                drawImage(bmp, dstSize = full, filterQuality = FilterQuality.Low)
                return@Canvas
            }
            // The sharp picture and the grid's glass cross only through the middle of the
            // scroll; each end is one full-screen draw.
            val g = gridGlass()
            // Keep the picture behind the grid if its frosted frame has not arrived yet.
            // Otherwise some devices briefly expose the black window while scrolling.
            // Follow App art is opaque. The tint matrix is 0.62 * channel + 8;
            // blending RGB(21,21,21) at 38% yields the same tint with one texture sample.
            if (wallpaper == Wallpapers.AUTO && tintInPlace && film == 0f) {
                drawImage(bmp, dstSize = full, filterQuality = FilterQuality.Low)
                if (g > 0.01f) drawRect(Color(0xFF151515), alpha = 0.38f * g)
                return@Canvas
            }
            val glassReady = tintInPlace || held != null || filmGlass != null
            if ((g < 0.99f || !glassReady) && film < 0.99f) drawImage(bmp, dstSize = full, filterQuality = FilterQuality.Low, alpha = 1f - film)
            if (tintInPlace && g > 0.01f) drawImage(bmp, dstSize = full, filterQuality = FilterQuality.Low, alpha = g, colorFilter = GridPlateFilter)
        }
    }
    // No nested full-screen AnimatedContent. Wallpaper changes already replace Pictures.
    if (sharedStill) {
        // PlateTint on the same opaque photo is equivalent to one translucent fill.
        Canvas(Modifier.fillMaxSize()) {
            val g = gridGlass()
            if (g > 0.01f) drawRect(Color(0xFF7181AF), alpha = 0.24f * g)
        }
        return
    }
    if (held == null && filmGlass == null) return
    // Both inputs can reference one video frame. Use the same simple color
    // filter as Follow App rather than copying either bitmap during composition.
    Canvas(Modifier.fillMaxSize()) {
        val g = gridGlass()
        if (g < 0.01f) return@Canvas
        val src = (if (moving()) filmGlass else null) ?: held ?: filmGlass ?: return@Canvas
        drawImage(src, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            filterQuality = FilterQuality.Low, alpha = g, colorFilter = GridPlateFilter)
    }
}

@Composable
private fun ReactiveGridPicture(picture: ImageBitmap?, scroll: () -> Float, collapse: Float, toSaver: () -> Float) {
    val (shown, under, swap) = rememberFrostSwap(picture, Motion.profile.header)
    val opacity = remember(scroll, collapse, toSaver) {
        androidx.compose.runtime.derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy<Float>()) {
            gridFrostOpacity(scroll(), collapse, toSaver())
        }
    }
    Canvas(Modifier.fillMaxSize().diagLayer("picture")) {
        val g = opacity.value
        if (g <= .01f) return@Canvas
        val current = shown ?: picture ?: return@Canvas
        val full = IntSize(size.width.roundToInt(), size.height.roundToInt())
        val t = if (under == null) 1f else swap()
        if (under != null && t < 1f) {
            drawImage(under, dstSize = full, filterQuality = FilterQuality.Low,
                alpha = g, colorFilter = GridPlateFilter)
        }
        drawImage(current, dstSize = full, filterQuality = FilterQuality.Low,
            alpha = g * t, colorFilter = GridPlateFilter)
    }
}

internal fun gridFrostOpacity(scroll: Float, collapse: Float, toSaver: Float): Float {
    if (AerialSettings.gridFrostClear) return 0f
    if (collapse <= 0f || scroll <= 0f) return 0f
    return DockSize.mist(scroll / collapse) * (1f - toSaver.coerceIn(0f, 1f))
}

internal class DockWaveState(val centerX: State<Float>, val amount: State<Float>, val tileWidth: Float)

/** Material opacity lives in the pixels, independent of focus and animation. */
internal enum class LiquidDockLayer(val opacity: Float) {
    StillRim(STILL_DOCK_RIM_ALPHA), VideoFill(VIDEO_DOCK_FILL_ALPHA), VideoRim(VIDEO_DOCK_RIM_ALPHA),
}

/**
 * ALPHA_8 coverage can appear solid white when a TV draws it as a mesh. Use ARGB
 * for all three layers, retaining the same transparent gutter and native edge resolution.
 * Build only when geometry changes. Only VideoFill receives the ambient colour.
 */
internal fun liquidDockTexture(size: Size, radius: Float, stroke: Float, layer: LiquidDockLayer, finish: DockFinish? = null): Bitmap {
    val w = size.width.roundToInt().coerceAtLeast(1)
    val h = size.height.roundToInt().coerceAtLeast(1)
    val out = Bitmap.createBitmap(w + 2 * DOCK_GUTTER, h + 2 * DOCK_GUTTER, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    canvas.translate(DOCK_GUTTER.toFloat(), DOCK_GUTTER.toFloat())
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        alpha = (255f * layer.opacity).roundToInt()
        if (layer != LiquidDockLayer.VideoFill) {
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = stroke
        }
    }
    val inset = when (layer) {
        LiquidDockLayer.StillRim -> stroke / 2f
        LiquidDockLayer.VideoRim -> stroke
        LiquidDockLayer.VideoFill -> 0f
    }
    val r = (radius - inset).coerceAtLeast(0f)
    if (layer == LiquidDockLayer.StillRim) {
        val rect = Rect(inset, inset, w - inset, h - inset)
        val path = smoothRectPath(rect, r).asAndroidPath()
        if (finish != null) finish.paint(canvas, path, w.toFloat(), h.toFloat(), stroke)
        else canvas.drawPath(path, paint)
    } else {
        canvas.drawRoundRect(android.graphics.RectF(inset, inset, w - inset, h - inset), r, r, paint)
    }
    return out.frozen()
}

/** Let the actual video show through; only a very light tint follows ambient colour. */
@Composable
private fun VideoLiquidDock(
    plate: Rect?, scroll: () -> Float, collapse: Float, lift: () -> Float,
    toSaver: () -> Float, wallpaper: String?, onTint: ((State<Color>?) -> Unit)?,
    dockWave: DockWaveState?, sample: () -> ImageBitmap?,
) {
    if (plate == null) return
    val corner = DockSize.plateRadius(AerialSettings.iconShape, AerialSettings.homeDockSize).dp
    val density = LocalDensity.current
    val radius = with(density) { corner.toPx() }
    val rule = with(density) { 1.dp.toPx() }
    val hasWave = dockWave != null
    val wave = remember { DockFocusWave() }
    var textures by remember(plate.size, radius, rule, hasWave) { mutableStateOf<Pair<Bitmap, Bitmap>?>(null) }
    LaunchedEffect(plate.size, radius, rule, hasWave) {
        if (!hasWave || plate.width <= 2f * rule || plate.height <= 2f * rule) return@LaunchedEffect
        textures = withContext(Dispatchers.Default) {
            liquidDockTexture(plate.size, radius, rule, LiquidDockLayer.VideoFill) to
                liquidDockTexture(plate.size, radius, rule, LiquidDockLayer.VideoRim)
        }
    }
    val sampleNow by rememberUpdatedState(sample)
    val lightweight = AerialSettings.lite || LocalReducedMotion.current
    var targetTint by remember(wallpaper, lightweight) { mutableIntStateOf(NEUTRAL_DOCK_TINT) }
    LaunchedEffect(wallpaper, lightweight) {
        if (lightweight) return@LaunchedEffect
        snapshotFlow { sampleNow() }.collectLatest { image ->
            if (image == null) return@collectLatest
            // Skip transient sources as a panel or a new film prepares its glass.
            delay(400L)
            val target = withContext(Dispatchers.Default) {
                runCatching { dockTintOf(image.asAndroidBitmap()) }.getOrNull()
            } ?: return@collectLatest
            if (dockTintChanged(targetTint, target)) targetTint = target
        }
    }
    val tint = animateColorAsState(Color(targetTint),
        if (lightweight) snap() else tween(1_800, easing = Motion.EaseOut), label = "video-dock-tint")
    if (onTint != null) DisposableEffect(tint, onTint) {
        onTint(tint)
        onDispose { onTint(null) }
    }
    Canvas(Modifier.fillMaxSize()) {
        val y = scroll()
        val rest = 1f - smooth((y / (collapse * .55f)).coerceIn(0f, 1f))
        val alpha = rest * (1f - toSaver())
        if (alpha < .01f) return@Canvas
        val r = plate.translate(0f, -y - lift()).inflate(PlateSwell.toPx() * (1f - rest))
        val layers = textures
        if (dockWave != null && layers != null) {
            val (fill, rim) = layers
            val canvas = drawContext.canvas.nativeCanvas
            val center = dockWave.centerX.value
            val amount = dockWave.amount.value
            val fade = (255f * alpha).roundToInt()
            wave.draw(canvas, fill, r.left, r.top, r.width, r.height, center, dockWave.tileWidth, amount,
                alpha = fade, tint = tint.value.toArgb())
            wave.draw(canvas, rim, r.left, r.top, r.width, r.height, center, dockWave.tileWidth, amount,
                alpha = fade)
            return@Canvas
        }
        drawRoundRect(tint.value.copy(alpha = VIDEO_DOCK_FILL_ALPHA * alpha), r.topLeft, r.size, CornerRadius(radius))
        val stroke = r.deflate(rule)
        if (stroke.width > 0f && stroke.height > 0f) {
            drawRoundRect(Color.White.copy(alpha = VIDEO_DOCK_RIM_ALPHA * alpha), stroke.topLeft, stroke.size,
                CornerRadius((radius - rule).coerceAtLeast(0f)), style = Stroke(rule))
        }
    }
}

/**
 * One cached rim over the real wallpaper. In particular, changing from frost
 * to clear must drop the old image and its swap job on the very first frame.
 * Native scenes can have cover == 1, so only the grid and saver fade the rim.
 */
@Composable
private fun ClearDock(
    plate: Rect?, scroll: () -> Float, collapse: Float, lift: () -> Float,
    toSaver: () -> Float, dockWave: DockWaveState?, finish: DockFinish?,
) {
    if (plate == null) return
    val density = LocalDensity.current
    val radius = with(density) { DockSize.plateRadius(AerialSettings.iconShape, AerialSettings.homeDockSize).dp.toPx() }
    val stroke = with(density) { 1.2.dp.toPx() }
    val wave = remember { DockFocusWave() }
    val rim by produceState<Bitmap?>(null, plate.size, radius, stroke, finish) {
        value = withContext(Dispatchers.Default) {
            liquidDockTexture(plate.size, radius, stroke, LiquidDockLayer.StillRim, finish)
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val texture = rim ?: return@Canvas
        val offset = scroll()
        val progress = smooth((offset / collapse / .55f).coerceIn(0f, 1f))
        val alpha = (1f - progress) * (1f - toSaver())
        if (alpha <= .01f) return@Canvas
        val r = plate.translate(0f, -offset - lift()).inflate(PlateSwell.toPx() * progress)
        val amount = dockWave?.amount?.value ?: 0f
        val center = if (amount > 0f) dockWave?.centerX?.value ?: 0f else 0f
        wave.draw(drawContext.canvas.nativeCanvas, texture, r.left, r.top, r.width, r.height,
            center, dockWave?.tileWidth ?: 0f, amount, (255f * alpha).roundToInt())
    }
}

/**
 * The plate under the top row, one layer over whatever is behind it: the picture, or the film
 * once stopped. It gives way only to a moving film, so the swap from the paused film to its
 * picture leaves it as it is. A new glass fades in over the old one, which stays whole beneath
 * it: two plates fading against each other let what is behind show through halfway.
 *
 * Under it, while a film moves, the film's plate ([film]): a film under the window cannot be
 * blurred, so a small key frame of it, frosted, a few seconds old (LiveWallpaper), lies
 * [FILM_FROST] of the way over the film, and a smoke tint and the lit edge over both. The film
 * shows through moving, so the frame's lag reads as the glass's softness. With no [film] (an
 * input's picture) only the smoke and the edge. Drawn only as the plate
 * moves or a new frame fades in, every [GLASS_EVERY_MS]: the film plays with Compose all but still.
 */
@Composable
private fun Plate(glass: ImageBitmap?, film: ImageBitmap?, filmPlate: Boolean, deepSmoke: Boolean, plate: Rect?, scroll: () -> Float, collapse: Float, cover: () -> Float, filmStopped: () -> Float, toSaver: () -> Float, lift: () -> Float, stillOverFilm: Boolean, dockWave: DockWaveState?) {
    val corner = DockSize.plateRadius(AerialSettings.iconShape, AerialSettings.homeDockSize).dp
    var shown by remember { mutableStateOf(glass) }
    var under by remember { mutableStateOf<ImageBitmap?>(null) }
    val swap = remember { Animatable(1f) }
    fun visibility(): Float {
        val rest = 1f - smooth(((scroll() / collapse).coerceIn(0f, 1f) / 0.55f).coerceIn(0f, 1f))
        // [stillOverFilm]: the still plate over the film too, moving or not.
        return rest * (if (stillOverFilm) 1f else 1f - cover() * (1f - filmStopped())) * (1f - toSaver())
    }
    LaunchedEffect(glass) {
        if (glass === shown) return@LaunchedEffect
        // Not on screen (a moving film, or the grid): the new glass simply takes over. Faded in
        // over the old one, a plate appearing for a stopped film would flash the last film's colours.
        if (visibility() < 0.05f) {
            shown = glass
            under = null
            swap.snapTo(1f)
            return@LaunchedEffect
        }
        under = shown.takeIf { swap.value > 0.5f } ?: under
        shown = glass
        swap.snapTo(0f)
        swap.animateTo(1f, tween(450, easing = Motion.EaseOut))
        under = null
    }
    // Each glass and each new frame is baked off the main thread. Baked while drawing, the film's
    // frames held up a frame every few seconds (Xiaomi MiTV-MFTR0: frames of 50-70 ms), and the
    // glass of a film that had just stopped took the main thread for about 37 ms of a menu's
    // opening. A glass not baked yet is not drawn; until then the one before it stays.

    val density = LocalDensity.current
    var screen by remember { mutableStateOf(Size.Zero) }
    suspend fun baked(glass: ImageBitmap?): ImageBitmap? {
        // A film's plate is never the still glass (below): nothing to bake.
        if (glass == null || plate == null || screen == Size.Zero || filmPlate) return null
        val size = screen
        return withContext(Dispatchers.Default) {
            bakePlate(glass, size, plate, with(density) { corner.toPx() }, with(density) { 1.2.dp.toPx() })
        }
    }
    val top by produceState<ImageBitmap?>(null, shown, plate, screen, corner) { value = baked(shown) }
    val bottom by produceState<ImageBitmap?>(null, under, plate, screen, corner) { value = baked(under) }
    var filmTop by remember(corner) { mutableStateOf<ImageBitmap?>(null) }
    var filmBottom by remember(corner) { mutableStateOf<ImageBitmap?>(null) }
    var smoke by remember(corner) { mutableStateOf<ImageBitmap?>(null) }
    val filmSwap = remember { Animatable(1f) }
    LaunchedEffect(plate, screen, deepSmoke, corner) {
        if (plate == null || screen == Size.Zero) return@LaunchedEffect
        smoke = withContext(Dispatchers.Default) { bakePlate(smokeGlass(if (deepSmoke) FILM_SMOKE_ALONE else FILM_SMOKE), screen, plate, with(density) { corner.toPx() }, with(density) { 1.2.dp.toPx() }, tint = false) }
    }
    LaunchedEffect(film, plate, screen, corner) {
        if (film == null || plate == null || screen == Size.Zero) {
            filmTop = null
            filmBottom = null
            return@LaunchedEffect
        }
        val baked = withContext(Dispatchers.Default) { bakePlate(film, screen, plate, with(density) { corner.toPx() }, 0f, edge = false) }
        // Not on screen: the new frame simply takes over.
        if (filmTop == null || cover() < 0.01f) {
            filmTop = baked
            filmBottom = null
            filmSwap.snapTo(1f)
            return@LaunchedEffect
        }
        filmBottom = filmTop.takeIf { filmSwap.value > 0.5f } ?: filmBottom
        filmTop = baked
        filmSwap.snapTo(0f)
        filmSwap.animateTo(1f, tween(FILM_SWAP_MS, easing = Motion.EaseOut))
        filmBottom = null
    }
    val frostPaint = remember { androidx.compose.ui.graphics.Paint() }
    val wave = remember { DockFocusWave() }
    Canvas(Modifier.fillMaxSize().onSizeChanged { screen = Size(it.width.toFloat(), it.height.toFloat()) }) {
        if (plate == null) return@Canvas
        val amount = dockWave?.amount?.value ?: 0f
        val center = if (amount > 0f) dockWave?.centerX?.value ?: 0f else 0f
        val tileWidth = dockWave?.tileWidth ?: 0f
        fun drawSurface(surface: ImageBitmap, at: Rect, opacity: Float) {
            wave.draw(drawContext.canvas.nativeCanvas, surface.asAndroidBitmap(),
                at.left, at.top, at.width, at.height, center, tileWidth, amount,
                (255f * opacity).roundToInt())
        }
        // A film's plate stays the film's, moving or stopped: switched to the still glass as the
        // film stopped (a menu, Control Center, the grid), it turned from see-through to frosted
        // all over, another colour (the owner, Xiaomi MiTV-MFTR0).
        val alpha = if (filmPlate) 0f else visibility()
        // The film's plate, while the film shows and the plate over a picture does not hide it.
        // With no frame to frost (an input's picture, which cannot be copied) it is the smoke and
        // the lit edge alone, so the top row keeps a plate over anything.
        val base = (1f - smooth(((scroll() / collapse).coerceIn(0f, 1f) / 0.55f).coerceIn(0f, 1f))) * (1f - toSaver())
        val frame = filmTop
        val edge = smoke
        if (!stillOverFilm && edge != null && (filmPlate || cover() > 0.01f) && alpha < 0.99f && base > 0.01f) {
            val p = (scroll() / collapse).coerceIn(0f, 1f)
            val r = plate.translate(0f, -scroll() - lift()).inflate(PlateSwell.toPx() * smooth((p / 0.55f).coerceIn(0f, 1f)))
            val t = filmSwap.value
            val under = filmBottom
            // The old frame whole under the new, both in one layer laid over the film at FILM_FROST.
            if (frame != null && t < 1f && under != null) {
                frostPaint.alpha = FILM_FROST * base
                val bounds = Rect(r.left, r.top - tileWidth * 0.09f * amount, r.right, r.bottom).inflate(DOCK_GUTTER.toFloat())
                drawContext.canvas.saveLayer(bounds, frostPaint)
                drawSurface(under, r, 1f)
                drawSurface(frame, r, t)
                drawContext.canvas.restore()
            } else if (frame != null) {
                drawSurface(frame, r, FILM_FROST * base)
            }
            drawSurface(edge, r, base)
        }

        // The plate rides with its row and dissolves into the frosted background: it fades
        // over the first half of the scroll, swelling a little as if lifting off, and settles
        // back the same way when focus returns to the top row. Kept small on purpose: the
        // whole screen shrinking back into the plate read as too much.
        val p = (scroll() / collapse).coerceIn(0f, 1f)
        val rest = 1f - smooth((p / 0.55f).coerceIn(0f, 1f))
        if (alpha < 0.01f) return@Canvas
        val grow = PlateSwell.toPx() * (1f - rest)
        val r = plate.translate(0f, -scroll() - lift()).inflate(grow)
        val t = swap.value
        val opacity = PLATE_OPACITY
        val below = bottom.takeIf { under != null }
        if (t < 1f) below?.let { drawSurface(it, r, alpha * opacity) }
        top?.let { drawSurface(it, r, (if (below != null) alpha * t else alpha) * opacity) }
    }
}

private fun smooth(x: Float) = x * x * (3f - 2f * x)

/** The film plate's tint over the film and its frosted frame, as one pixel the plate stretches. */
private fun smokeGlass(color: Int): ImageBitmap =
    android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
        .apply { eraseColor(color) }.asImageBitmap()

/** How much of the film plate is its frosted key frame; the rest is the film itself, moving. */
internal const val FILM_FROST = 0.55f

/**
 * The film plate's smoke: a little black, so the tiles keep their contrast over a bright film.
 * Deeper since the film is not shaded (18% before): the shade had darkened the film under it too.
 */
internal val FILM_SMOKE = android.graphics.Color.argb(72, 0, 0, 0)

/**
 * With no frosted frame under it (Wallpapers.filmGlassless): a milky white veil, not smoke. Black
 * (40%) made the plate a dark slab over the film, nothing like glass (the owner, TCL MT5879,
 * 2026-11-01). White lifts it as glass lit from within, as Tigris and CleanTV do with no blur; the
 * lit edge does the rest. The plate with a frosted frame (FILM_SMOKE) the owner keeps as it is.
 */
internal val FILM_SMOKE_ALONE = android.graphics.Color.argb(38, 255, 255, 255)

/** A new key frame fades in over the last: slow, as the glass is soft, and seldom (GLASS_EVERY_MS). */
private const val FILM_SWAP_MS = 700

/** Panels' background (PanelBackdrop): the frosted picture under this much black. */
private const val GRID_SHADE = 0.55f
/** Let the wallpaper beneath the frosted plate read through the glass. */
internal const val PLATE_OPACITY = 0.84f

/** How much the plate swells as it dissolves into the grid's background. */
private val PlateSwell = 14.dp

/** Tint the baked frost dark while retaining a little of the selected wallpaper's light. */
internal val PlateTint = floatArrayOf(
    0.76f, 0f, 0f, 0f, 27f,
    0f, 0.76f, 0f, 0f, 31f,
    0f, 0f, 0.76f, 0f, 42f,
    0f, 0f, 0f, 1f, 0f,
)

private val GridPlateFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(PlateTint))

/**
 * The part of [glass] (stretched over [screen]) under [plate], cut to the plate's outline, with its
 * lit edge: glass, continuous outline and lit edge baked into one picture at the plate's resting
 * place and size, stretched as it swells and riding up with its row as it fades. The GPU draws one
 * image. Composing them in shaders while drawing (1.27) came out solid white on older GPUs (Xiaomi
 * MiTV-ASTP0, Android 9, Mali-G31, issue #183; a HuiQu projector, #181) and drawn apart they cost
 * 3 ms more a frame than the plain rounded plate.
 */
private fun bakePlate(glass: ImageBitmap, screen: Size, plate: Rect, radius: Float, rim: Float, edge: Boolean = true, tint: Boolean = true): ImageBitmap {
    val w = plate.width.roundToInt().coerceAtLeast(1)
    val h = plate.height.roundToInt().coerceAtLeast(1)
    val out = Bitmap.createBitmap(w + 2 * DOCK_GUTTER, h + 2 * DOCK_GUTTER, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    canvas.translate(DOCK_GUTTER.toFloat(), DOCK_GUTTER.toFloat())
    canvas.clipRect(0, 0, w, h)
    canvas.drawBitmap(
        glass.asAndroidBitmap(),
        Matrix().apply { setScale(screen.width / glass.width, screen.height / glass.height); postTranslate(-plate.left, -plate.top) },
        android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            if (tint) colorFilter = android.graphics.ColorMatrixColorFilter(PlateTint)
        },
    )
    canvas.drawBitmap(smoothMask(w, h, radius), 0f, 0f, android.graphics.Paint().apply { xfermode = android.graphics.PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
    if (edge) canvas.drawBitmap(glassEdge(w, h, radius, rim).asAndroidBitmap(), 0f, 0f, null)
    return out.frozen().asImageBitmap()
}

/** The folder's sampled wallpaper is drawn separately. The shade is a solid color,
 * independent of wallpaper dimensions, including during a key-frame swap. */
@Composable
fun PanelBackdrop(frost: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val f = frost()
        if (f >= 0.01f) drawRect(Color.Black, alpha = GRID_SHADE * f)
    }
}

/**
 * The large clock, as on the lock screen: the date (in Chinese, with the lunar one) over the time
 * in heavy digits, and under it the weather, the city it is for (issue #59) and today's high and
 * low. Left or right, the three lines share one edge, the tiles' edge. Each line's box is its
 * capitals' height ([capBox]), so the gaps between them are the gaps a reader sees. A soft shadow
 * keeps them readable on bright photos. The clock screensaver shows the same.
 */
@Composable
fun ShelfClock(
    now: LocalDateTime,
    modifier: Modifier = Modifier,
    alignEnd: Boolean = false,
    /** How far the time has moved to the screensaver's place ([toSaverClock]); the date and weather go. */
    toSaver: () -> Float = { 0f },
    /** The screensaver is up over Home, carrying this clock: it wanders as the screensaver's does. */
    saving: Boolean = false,
    /** The screensaver is carrying Home's wallpaper on: the date and weather go before the time moves. */
    away: Boolean = false,
) {
    val drift = heldDrift(saving, now)
    val shadow = Shadow(Color.Black.copy(alpha = 0.28f), Offset(0f, 2f), blurRadius = 18f)
    // The Chinese calendar's date and the weather's details in white too, only lighter in weight:
    // dimmed, they faded into an unshaded film (the owner, Xiaomi MiTV-MFTR0).
    val second = SpanStyle(fontWeight = FontWeight.W500)
    // Clear the date before the clock crosses its baseline.
    val reduced = LocalReducedMotion.current
    val asideGone by animateFloatAsState(
        if (away) 1f else 0f,
        if (reduced) snap() else if (away) tween(Motion.profile.header, easing = Motion.Follow) else tween(Motion.profile.header, delayMillis = CLOCK_BACK_MS * 7 / 10, easing = Motion.Follow),
        label = "clock-aside",
    )
    val aside = Modifier.graphicsLayer {
        alpha = 1f - asideGone
        // No offscreen buffer: it would be the line's capBox, and while the line faded the Chinese,
        // the icon and the shadow above and below it were cut off, the whole line springing open
        // as the fade ended (the owner, Xiaomi MiTV-MFTR0).
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    Column(modifier, horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start) {
        // On a TV set to Chinese, the Chinese calendar's date follows, as on the iPhone's lock screen.
        val lunar = if (Locale.getDefault().language == "zh") Lunar.text(now.toLocalDate()) else null
        BasicText(
            buildAnnotatedString {
                append(dateText(now))
                if (lunar != null) withStyle(second) { append("  $lunar") }
            },
            style = Type.ClockDate.copy(shadow = shadow),
            modifier = aside.capBox(Type.ClockDate.fontSize),
        )
        val context = LocalContext.current
        val softDigits = remember { DiagLog.softClock(context) }
        var timeLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
        BasicText(
            timeText(now),
            style = Type.Clock.copy(shadow = shadow),
            modifier = Modifier.padding(top = 16.dp)
                .toSaverClock(toSaver, Type.Clock.fontSize, 0.dp, drift)
                .capBox(Type.Clock.fontSize)
                .then(if (softDigits) Modifier.softwareText({ timeLayout }, toSaver) else Modifier),
            onTextLayout = { timeLayout = it },
        )
        Weather.now?.takeIf { AerialSettings.showWeather }?.let { w ->
            val place = Weather.place?.takeIf { it.length <= 12 }
            Row(aside.padding(top = 18.dp).capBox(Type.ClockDetail.fontSize), verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(glyphFor(w), Color.White, 18.dp, Modifier.padding(end = 7.dp))
                val style = Type.ClockDetail.copy(shadow = shadow)
                if (AerialSettings.simpleWeather) WeatherReading(w, place, style, scale = 1f)
                else {
                    val range = if (w.high != null && w.low != null) stringResource(R.string.weather_high_low, w.high, w.low) else null
                    val detail = listOfNotNull(place, stringResource(conditionName(w.kind)), range).joinToString(" · ")
                    BasicText(
                        buildAnnotatedString {
                            append(stringResource(R.string.weather_temperature, w.celsius))
                            withStyle(second) { append("  $detail") }
                        }, style = style,
                    )
                }
            }
        }
    }
}

/**
 * How far the clock has wandered with the screensaver ([saverDrift]), held once it ends: the time
 * goes back from where it was, the wander shrinking with the rest of the way ([toSaverClock]).
 * Dropped at once on waking, the time jumped up to 24 dp in the first frame of its way back.
 */
@Composable
private fun heldDrift(saving: Boolean, now: LocalDateTime): DpOffset {
    var held by remember { mutableStateOf(DpOffset.Zero) }
    if (saving) held = saverDrift(now)
    return held
}

/** Inter's cap top below the top of a line of natural height, as a share of the font size. */
private const val CAP_TOP = 0.242f

/** Inter's cap height (and its digits' height), as a share of the font size. */
private const val CAP_HEIGHT = 0.727f

/**
 * Carries Home's time to where the screensaver shows it, top right and at its size, as [progress]
 * goes from 0 to 1: when the screensaver carries on the aerial wallpaper's film, Home's clock
 * becomes the screensaver's rather than one fading out and another in. [fontSize] is the time's
 * size on Home and [capTop] where its digits' cap top lies in this element's box.
 */
private fun Modifier.toSaverClock(progress: () -> Float, fontSize: TextUnit, capTop: Dp, drift: DpOffset = DpOffset.Zero): Modifier = composed {
    // Where Home lays the time out, read before this element's own transform.
    var placed by remember { mutableStateOf<Pair<Rect, Float>?>(null) }
    onGloballyPositioned { placed = it.boundsInRoot() to it.findRootCoordinates().size.width.toFloat() }
        .graphicsLayer {
            val p = progress()
            val (box, rootW) = placed ?: return@graphicsLayer
            if (p <= 0f) return@graphicsLayer
            val s = SaverClockStyle.fontSize.toPx() / fontSize.toPx()
            val k = 1f + (s - 1f) * p
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = k
            scaleY = k
            val targetCapTop = SaverClockTop.toPx() + SaverClockStyle.fontSize.toPx() * CAP_TOP
            val targetLeft = if (AerialSettings.clockRight) rootW - SaverClockSide.toPx() - box.width * s else SaverClockSide.toPx()
            translationX = p * (targetLeft - box.left + drift.x.toPx())
            translationY = p * (targetCapTop - s * capTop.toPx() - box.top + drift.y.toPx())
            // The screensaver shows no time: Home's goes as the screensaver comes.
            if (!AerialSettings.screensaverClock) alpha = 1f - p
            // Its shadow lies outside the capBox: an offscreen buffer would cut it as it fades.
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
}

/**
 * Draws a line of text from a picture made on the CPU, while [moving] is 0: the GPU's own way with
 * glyphs this large left the big clock's slopes and curves jagged on ZTE W152D (Amlogic S905L4,
 * Mali-450, OpenGL ES 2), where drawing Home in software (soft_layer) made them smooth (issue
 * #1658). Only where [DiagLog.softClock] says so. While the time moves to the screensaver's place,
 * scaled down, the text is drawn as usual: a picture shrunk to a third would shimmer.
 */
private fun Modifier.softwareText(layout: () -> TextLayoutResult?, moving: () -> Float) = drawWithCache {
    val text = layout()
    val shadow = text?.layoutInput?.style?.shadow
    // Room for the shadow, which lies outside the text's box.
    val pad = shadow?.let { ceil(it.blurRadius + maxOf(abs(it.offset.x), abs(it.offset.y))).toInt() + 2 } ?: 0
    val w = text?.let { ceil(it.size.width.toFloat()).toInt() + 2 * pad } ?: 0
    val h = text?.let { ceil(it.size.height.toFloat()).toInt() + 2 * pad } ?: 0
    val picture = if (text != null && w > 0 && h > 0) {
        val bitmap = ImageBitmap(w, h)
        CanvasDrawScope().draw(this, layoutDirection, androidx.compose.ui.graphics.Canvas(bitmap), Size(w.toFloat(), h.toFloat())) {
            translate(pad.toFloat(), pad.toFloat()) { drawText(text) }
        }
        bitmap
    } else null
    onDrawWithContent {
        if (picture == null || moving() > 0f) drawContent()
        else drawImage(picture, Offset(-pad.toFloat(), -pad.toFloat()))
    }
}

/**
 * Lays a line of text out as just its capitals' height, from their top to the baseline, drawn where
 * it was: so a line's box is the ink a reader sees, and lines line up by their tops and baselines.
 * Descenders and accents hang outside the box.
 */
private fun Modifier.capBox(fontSize: TextUnit) = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val baseline = p[FirstBaseline].takeIf { it != AlignmentLine.Unspecified } ?: p.height
    val top = (baseline - fontSize.toPx() * CAP_HEIGHT).roundToInt().coerceAtLeast(0)
    layout(p.width, baseline - top) { p.place(0, -top) }
}

private fun conditionName(kind: WeatherKind): Int = when (kind) {
    WeatherKind.Clear -> R.string.weather_clear
    WeatherKind.PartlyCloudy -> R.string.weather_partly_cloudy
    WeatherKind.Cloudy -> R.string.weather_cloudy
    WeatherKind.Fog -> R.string.weather_fog
    WeatherKind.Rain -> R.string.weather_rain
    WeatherKind.Snow -> R.string.weather_snow
    WeatherKind.Unknown -> R.string.weather_unknown
    WeatherKind.Thunder -> R.string.weather_thunder
}

private val lightHeader get() = AerialSettings.clockLight && !Restricted.elderHome

private fun clockWeight(normal: FontWeight): FontWeight = when {
    lightHeader -> if (normal.weight <= 400) FontWeight(375) else FontWeight.Normal
    AerialSettings.clockSizeMode == 2 || Restricted.elderHome -> FontWeight.Bold
    else -> normal
}

@Composable
private fun headerShadow(ink: Color, compact: Boolean = false): Shadow? = with(LocalDensity.current) {
    when {
        DesktopText.light(ink.toArgb()) -> if (compact) Shadow(Color.Black.copy(alpha = .5f), blurRadius = 3.dp.toPx())
            else Shadow(Color.Black.copy(alpha = .34f), Offset(0f, .8.dp.toPx()), blurRadius = 4.dp.toPx())
        AerialSettings.clockTextColor == DesktopText.AUTO -> Shadow(Color.White.copy(alpha = .44f), blurRadius = 2.dp.toPx())
        else -> null
    }
}

private fun clockInk(): Color = Color(DesktopText.ink(AerialSettings.clockTextColor))

/** The desktop header shares one line order in its full-size layouts. */
@Composable
internal fun CleanStyleClock(
    clockNow: State<LocalDateTime>,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.Start,
    scale: Float = 1f,
    toSaver: () -> Float = { 0f },
    islandBounds: IslandClockBounds? = null,
    essentialsOnly: Boolean = false,
    inlineAvatar: Bitmap? = null,
    ink: Color = clockInk(),
    bounds: HeaderBounds? = null,
    greetingLabel: Modifier = Modifier,
    greetingMaxWidth: Dp = 330.dp,
    weatherWidth: Dp = Dp.Infinity,
    detailedCapacity: State<DeviceCapacitySnapshot?>? = null,
    material: ClockMaterial = AerialSettings.clockMaterial,
    staticFinish: Boolean = false,
) {
    val now by clockNow
    fun track(part: IslandClockPart) = islandBounds?.run { Modifier.trackIslandClock(part) } ?: Modifier
    val shadow = headerShadow(ink)
    val aside = Modifier.graphicsLayer {
        alpha = 1f - (toSaver() * 2.5f).coerceIn(0f, 1f)
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    val context = LocalContext.current
    val softDigits = remember { DiagLog.softClock(context) }
    var timeLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val detailInk = material.detailInk(ink)
    val flatDigits = staticFinish || softDigits || essentialsOnly
    val digitFinish = remember(softDigits, toSaver) {
        if (softDigits) Modifier.softwareText({ timeLayout }, toSaver) else Modifier
    }
    val centerDate = alignment == Alignment.CenterHorizontally && !essentialsOnly
    val digitSize = (if (centerDate) 76.sp else 54.sp) * scale
    // Only switch styles at the boundary. Do not invalidate the layout on animation frames.
    val moving by remember(toSaver) { androidx.compose.runtime.derivedStateOf { toSaver() > 0f } }
    val thin = lightHeader
    val digitStyle = remember(material, ink, shadow, thin, digitSize, flatDigits, moving) {
        val base = if (thin) Type.HomeClock.copy(
            fontFamily = app.orchard.tv.ui.theme.InterDisplay,
            fontWeight = if (Build.VERSION.SDK_INT >= 26) FontWeight.Medium else FontWeight.Normal,
        ) else Type.HomeClock
        base.copy(fontSize = digitSize, lineHeight = digitSize * 1.09f, color = ink, shadow = shadow)
            .clockFinish(material, ink, flatDigits, moving)
    }
    @Composable fun DateLine() {
        if (essentialsOnly || AerialSettings.showHomeDate) {
            val date = now.toLocalDate()
            val lunar = if (AerialSettings.showLunarDate) remember(date) { Lunar.text(date) } else null
            val civilDate = dateText(now)
            val dateLine = if (lunar == null) civilDate else
                "$civilDate · ${stringResource(R.string.lunar_date_value, lunar)}"
            BasicText(
                dateLine, emphasizeHan = !lightHeader,
                style = Type.Caption.copy(
                    fontWeight = clockWeight(FontWeight.W400),
                    fontSize = 14.sp * scale, color = detailInk, shadow = shadow,
                ),
                modifier = aside.padding(top = 4.dp * scale).then(track(IslandClockPart.Date)).then(bounds?.dateModifier ?: Modifier),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    Column(modifier, horizontalAlignment = alignment) {
        if (!essentialsOnly) ClockGreeting(now, scale, shadow, ink, inlineAvatar,
            modifier = aside.then(track(IslandClockPart.Greeting)),
            labelModifier = greetingLabel.then(bounds?.greetingModifier ?: Modifier), maxWidth = greetingMaxWidth)
        if (centerDate) DateLine()
        if (essentialsOnly || AerialSettings.showHomeTime) BasicText(
            timeText(now), maxLines = 1, softWrap = false,
            style = digitStyle,
            modifier = Modifier.toSaverClock(toSaver, digitSize, 13.dp * scale)
                .then(track(IslandClockPart.Time)).then(bounds?.timeModifier ?: Modifier)
                .then(digitFinish),
            onTextLayout = if (softDigits) ({ timeLayout = it }) else null,
        )
        if (!centerDate) DateLine()
        Weather.now?.takeIf { essentialsOnly || AerialSettings.showWeather }?.let { w ->
            Row(aside.padding(top = 8.dp * scale)
                .then(if (weatherWidth == Dp.Infinity) Modifier else Modifier.widthIn(max = weatherWidth))
                .then(track(IslandClockPart.Weather))
                .then(bounds?.weatherModifier ?: Modifier), verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(glyphFor(w), detailInk, 24.dp * scale, Modifier.padding(end = 6.dp * scale))
                val city = Weather.place?.takeIf { it.isNotBlank() }
                WeatherReading(w, city, Type.Title.copy(
                    fontFamily = InterText, fontWeight = clockWeight(FontWeight.W500),
                    fontSize = 17.sp * scale, color = detailInk, shadow = shadow,
                ), scale, light = lightHeader)
            }
        }
        if (essentialsOnly && Weather.now == null) BasicText(stringResource(R.string.weather_unknown),
            style = Type.Title.copy(fontSize = 17.sp * scale, color = ink, shadow = shadow),
            modifier = aside.padding(top = 8.dp * scale).then(bounds?.weatherModifier ?: Modifier))
        if (detailedCapacity != null) DetailedCapacity(detailedCapacity, scale, ink, shadow,
            aside.padding(top = 6.dp * scale).then(track(IslandClockPart.Capacity)))
    }
}

/** Keep the avatar at the start of the greeting row, even when only the avatar is shown. */
@Composable
internal fun ClockGreeting(
    now: LocalDateTime, scale: Float, shadow: Shadow?, ink: Color, avatar: Bitmap?,
    modifier: Modifier, labelModifier: Modifier, maxWidth: Dp,
) {
    if (!AerialSettings.showHomeGreeting && avatar == null) return
    val greeting = if (AerialSettings.useCustomGreeting) AerialSettings.customGreeting
        else stringResource(app.orchard.tv.wallpaper.homeGreetingLabel(now.hour))
    Row(modifier.widthIn(max = maxWidth * scale), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp * scale)) {
        if (avatar != null) HomeAvatar(avatar, Modifier.size(HomeAvatarSize * scale))
        if (AerialSettings.showHomeGreeting) BasicText(
            greeting, emphasizeHan = !lightHeader, modifier = labelModifier, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = Type.Body.copy(fontWeight = clockWeight(FontWeight.W500),
                fontSize = 13.sp * scale, letterSpacing = if (AerialSettings.useCustomGreeting) 0.em else 0.22.em,
                color = ink.copy(alpha = 0.78f), shadow = shadow),
        )
    }
}

internal val HomeAvatarSize = 24.dp

@Composable
internal fun HomeAvatar(avatar: Bitmap, modifier: Modifier) {
    Image(remember(avatar) { avatar.asImageBitmap() }, stringResource(R.string.profile_avatar),
        modifier.clip(CircleShape), contentScale = ContentScale.Crop)
}

@Composable
internal fun rememberDeviceCapacity(active: State<Boolean>, includeStorage: Boolean): State<DeviceCapacitySnapshot?> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState<DeviceCapacitySnapshot?>(null, context, lifecycle, active, includeStorage) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { active.value }.collectLatest { enabled ->
                if (!enabled) return@collectLatest
                while (true) {
                    value = withContext(Dispatchers.IO) { DeviceCapacitySnapshot.read(context, includeStorage) }
                    delay(30_000)
                }
            }
        }
    }
}

@Composable
private fun DetailedCapacity(
    state: State<DeviceCapacitySnapshot?>,
    scale: Float,
    ink: Color,
    shadow: Shadow?,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val sample = state.value
    val label = remember(context, sample) { sample.detailedLabel(context) }
    BasicText(label, emphasizeHan = !lightHeader, modifier = modifier, maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = Type.Caption.copy(fontWeight = clockWeight(FontWeight.W400), fontSize = 12.sp * scale, color = ink, shadow = shadow))
}

private val HomeStatusMetricHeight = 19.dp
private val HomeNetworkMetricWidth = 110.dp
private val HomeMemoryMetricWidth = 72.dp
internal val HomeNetworkKindMetricWidth = 60.dp
internal val HomeVpnMetricWidth = 42.dp
private val HomeStatusMetricGap = 6.dp
private val StackedStatusMetricGap = 4.dp

internal fun homeStatusMetricsWidth(network: Boolean, memory: Boolean, stacked: Boolean = false, badges: List<Dp> = emptyList()): Dp {
    val widths = badges + listOfNotNull(
        if (network) HomeNetworkMetricWidth else null,
        if (memory) HomeMemoryMetricWidth else null,
    )
    if (widths.isEmpty()) return 0.dp
    return widths.fold(0.dp) { total, width -> total + width } + HomeStatusMetricGap * (widths.size - 1)
}

internal fun homeStatusMetricsHeight(stacked: Boolean, pills: Int = 2) =
    if (stacked) HomeStatusMetricHeight * pills.coerceAtLeast(1) + StackedStatusMetricGap * (pills - 1).coerceAtLeast(0) else HomeStatusMetricHeight

@Composable
internal fun HomeStatusMetrics(
    showNetwork: Boolean,
    availableMemory: State<DeviceCapacitySnapshot?>?,
    active: State<Boolean>,
    ink: Color,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
    network: NetworkStatus = NetworkStatus(),
) {
    val pills: @Composable () -> Unit = {
        val kindLabel = when (network.kind) {
            NetKind.Wifi -> stringResource(R.string.net_wifi)
            NetKind.Ethernet -> stringResource(R.string.net_ethernet)
            else -> null
        }
        if (kindLabel != null) StatusMetricPill(HomeNetworkKindMetricWidth, ink) { StatusMetricText(kindLabel, ink) }
        if (network.vpn) StatusMetricPill(HomeVpnMetricWidth, ink) { StatusMetricText(stringResource(R.string.net_vpn), ink) }
        if (showNetwork) NetworkSpeedPill(active, ink)
        if (availableMemory != null) MemoryStatusPill(availableMemory, ink)
    }
    if (stacked) Column(modifier, horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(StackedStatusMetricGap)) { pills() }
    else Row(modifier, horizontalArrangement = Arrangement.spacedBy(HomeStatusMetricGap),
        verticalAlignment = Alignment.CenterVertically) { pills() }
}

@Composable
private fun MemoryStatusPill(availableMemory: State<DeviceCapacitySnapshot?>, ink: Color) {
    val memory = availableMemory.value?.memory?.let(StatusMetricFormat::memory)
    val label = if (memory != null) stringResource(R.string.home_status_ram, memory)
        else stringResource(R.string.home_status_ram_pending)
    StatusMetricPill(HomeMemoryMetricWidth, ink) { StatusMetricText(label, ink) }
}

/** Keep the sample and its fixed layout slot local to the readout. */
@Composable
private fun NetworkSpeedPill(active: State<Boolean>, ink: Color) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val rate by produceState<String?>(null, lifecycle, active) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { active.value }.collectLatest { enabled ->
                if (!enabled) return@collectLatest
                val sampler = NetworkSpeedSampler()
                while (true) {
                    value = withContext(Dispatchers.IO) { sampler.sample()?.compactLabel() }
                    delay(1_000)
                }
            }
        }
    }
    StatusMetricPill(HomeNetworkMetricWidth, ink) {
        StatusMetricText(rate ?: stringResource(R.string.halo_network_speed_waiting), ink)
    }
}

@Composable
private fun StatusMetricPill(width: Dp, ink: Color, content: @Composable () -> Unit) {
    val shape = CircleShape
    val plate = if (DesktopText.light(ink.toArgb())) Color.Black.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.18f)
    Box(Modifier.size(width, HomeStatusMetricHeight).background(plate, shape).border(1.dp, ink.copy(alpha = 0.14f), shape)
        .padding(horizontal = 7.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun StatusMetricText(text: String, ink: Color) {
    val shadow = if (DesktopText.light(ink.toArgb())) Shadow(Color.Black.copy(alpha = 0.45f), Offset(0f, 1f), 2f)
        else Shadow(Color.White.copy(alpha = 0.35f), Offset(0f, 1f), 2f)
    val rates = text.startsWith('↑') && text.contains('↓')
    val label = remember(text) {
        buildAnnotatedString {
            if (rates) {
                appendInlineContent("up", "↑")
                append(text.substringAfter('↑').substringBefore('↓'))
                appendInlineContent("down", "↓")
                append(text.substringAfter('↓'))
            } else append(text)
        }
    }
    val arrows = remember(ink, rates) {
        fun mark(glyph: Glyph) = InlineTextContent(Placeholder(8.sp, 9.sp, PlaceholderVerticalAlign.TextCenter)) {
            GlyphIcon(glyph, ink, 9.dp)
        }
        if (rates) mapOf("up" to mark(Glyph.UploadRate), "down" to mark(Glyph.DownloadRate)) else emptyMap()
    }
    BasicText(label, inlineContent = arrows, style = Type.Caption.copy(fontSize = 9.sp, lineHeight = 10.sp, color = ink, shadow = shadow,
        textDirection = TextDirection.Ltr, textAlign = TextAlign.Center, fontFeatureSettings = "tnum"),
        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

/** Compact time, civil date, and current weather, with detailed capacity on the next line. */
@Composable
internal fun CornerClock(
    clockNow: State<LocalDateTime>,
    modifier: Modifier = Modifier,
    toSaver: () -> Float = { 0f },
    saving: Boolean = false,
    scale: Float = 1f,
    ink: Color = clockInk(),
    bounds: HeaderBounds? = null,
    avatar: Bitmap? = null,
    detailedCapacity: State<DeviceCapacitySnapshot?>? = null,
    islandRow: Modifier = Modifier,
    material: ClockMaterial = AerialSettings.clockMaterial,
) {
    val now by clockNow
    val drift = heldDrift(saving, now)
    val shadow = headerShadow(ink, compact = true)
    val timeSize = (Type.Title.fontSize.value * scale).coerceAtMost(22f).sp
    val detailInk = material.detailInk(ink)
    val style = Type.Caption.copy(fontWeight = clockWeight(FontWeight.W400), fontSize = Type.Caption.fontSize * scale, color = detailInk, shadow = shadow)
    Column(modifier) {
        Row(Modifier.height(HomeSettingsFocusSize).then(islandRow), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp * scale)) {
            if (!saving && !Restricted.active) {
                ClockGreeting(now, 1f, shadow, ink, avatar, Modifier, bounds?.greetingModifier ?: Modifier, 144.dp)
            }
            if (AerialSettings.showHomeTime) BasicText(
                timeText(now), style = Type.SmallClock.copy(fontWeight = clockWeight(FontWeight.W400), fontSize = timeSize, color = detailInk, shadow = shadow),
                modifier = Modifier.toSaverClock(toSaver, timeSize, timeSize.value.dp * CAP_TOP, drift)
                    .then(bounds?.timeModifier ?: Modifier),
                maxLines = 1,
            )
            if (AerialSettings.showHomeDate) BasicText(dateText(now), style = style, maxLines = 1,
                emphasizeHan = !lightHeader, modifier = bounds?.dateModifier ?: Modifier,
                overflow = TextOverflow.Ellipsis)
            Weather.now?.takeIf { AerialSettings.showWeather }?.let { weather ->
                val weatherStyle = style
                Row(bounds?.weatherModifier ?: Modifier, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp * scale)) {
                    GlyphIcon(glyphFor(weather), detailInk, 16.dp * scale)
                    if (AerialSettings.simpleWeather) WeatherReading(weather, Weather.place, weatherStyle, scale, light = lightHeader)
                    else BasicText(stringResource(conditionName(weather.kind)), style = weatherStyle,
                        emphasizeHan = !lightHeader, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (detailedCapacity != null) DetailedCapacity(detailedCapacity, scale, ink, shadow,
            Modifier.padding(top = 6.dp * scale))
    }
}

@Composable
private fun WeatherReading(
    weather: WeatherNow, city: String?, style: TextStyle, scale: Float, modifier: Modifier = Modifier, light: Boolean = false,
) {
    val simple = AerialSettings.simpleWeather
    val range = if (!simple && weather.high != null && weather.low != null)
        stringResource(R.string.weather_high_low, weather.high, weather.low) else null
    val current = stringResource(if (simple) R.string.weather_simple_temperature else R.string.weather_current_temperature,
        weather.celsius)
    // Reserve the readings first. Splitting space equally between city + current and range
    // could cut the actual temperature in half even when the other side had room to spare.
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(7.dp * scale), verticalAlignment = Alignment.CenterVertically) {
        city?.takeIf { it.isNotBlank() }?.let {
            BasicText(it, emphasizeHan = !light, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false))
        }
        BasicText(current, emphasizeHan = !light, style = style, maxLines = 1, softWrap = false)
        if (range != null) BasicText(
            "·  $range", emphasizeHan = !light,
            style = style.copy(fontSize = style.fontSize * 0.8f, fontWeight = if (light) FontWeight(375) else FontWeight.W400),
            // A fallback ℃ glyph can wrap at the measured intrinsic width on Android TV.
            // Use the same unbroken line as the current temperature.
            maxLines = 1, softWrap = false,
        )
    }
}

private fun glyphFor(w: WeatherNow): Glyph = when (w.kind) {
    WeatherKind.Clear -> if (w.day) Glyph.Sun else Glyph.Moon
    WeatherKind.PartlyCloudy -> if (w.day) Glyph.CloudSun else Glyph.Cloud
    WeatherKind.Cloudy -> Glyph.Cloud
    WeatherKind.Fog -> Glyph.CloudFog
    WeatherKind.Rain -> Glyph.CloudRain
    WeatherKind.Snow -> Glyph.CloudSnow
    WeatherKind.Unknown -> Glyph.Cloud
    WeatherKind.Thunder -> Glyph.CloudBolt
}

internal val HomeSettingsButtonWidth = 49.dp
internal val HomeSettingsButtonHeight = 40.dp
internal val HomeSettingsFocusSize = 28.dp

internal fun networkShortcutGlyph(kind: NetKind) = when (kind) {
    NetKind.Offline -> Glyph.Offline
    NetKind.Ethernet -> Glyph.Ethernet
    else -> Glyph.HaloNetwork
}

internal val HomeShortcutStep = 40.dp
internal val HomeShortcutHorizontalPadding = 5.dp
private val HomeSettingsGlyphSize = 20.dp

// The gear artwork has a 10% transparent right edge inside its centered glyph box.
internal val HomeSettingsGlyphEndInset = (HomeSettingsButtonWidth - HomeSettingsGlyphSize) / 2 + HomeSettingsGlyphSize * 0.1f

/** Keep the gear at the end and use the same focus and idle treatment for every action. */
@Composable
internal fun StatusPills(
    shortcuts: List<DesktopShortcut>,
    network: NetworkStatus,
    enabled: Boolean,
    requesterFor: (DesktopShortcut?) -> FocusRequester,
    onFocusWithin: (Boolean) -> Unit,
    onButtonFocused: (DesktopShortcut?) -> Unit,
    onClick: (DesktopShortcut?) -> Unit,
    modifier: Modifier = Modifier,
    family: Boolean = false,
    pointerEnabled: Boolean = true,
    upTarget: () -> FocusRequester = { FocusRequester.Default },
    downTarget: () -> FocusRequester = { FocusRequester.Default },
    restingInk: Color = Color.White,
    otherAlpha: (() -> Float)? = null,
) {
    val buttons = remember(shortcuts) { shortcuts + listOf<DesktopShortcut?>(null) }
    Row(
        modifier.height(HomeSettingsButtonHeight).onFocusChanged { onFocusWithin(it.hasFocus) }
            .focusGroup().padding(horizontal = HomeShortcutHorizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        buttons.forEachIndexed { index, shortcut ->
            key(shortcut) {
                val glyph = when (shortcut) {
                    DesktopShortcut.Gift -> Glyph.HaloGift
                    DesktopShortcut.Source -> Glyph.HaloSignalSource
                    DesktopShortcut.Network -> networkShortcutGlyph(network.kind)
                    DesktopShortcut.Clean -> Glyph.HaloClearBackground
                    DesktopShortcut.Power -> Glyph.HaloPower
                    DesktopShortcut.Wallpaper -> Glyph.HaloChangeWallpaper
                    DesktopShortcut.PhoneSettings -> Glyph.HaloScanSettings
                    null -> Glyph.HaloSystemSettings
                }
                Pressable(
                    onClick = { onClick(shortcut) },
                    enabled = enabled,
                    pointerEnabled = pointerEnabled && (shortcut == DesktopShortcut.Gift || otherAlpha == null || otherAlpha() > 0f),
                    focusRequester = requesterFor(shortcut),
                    focusedScale = 1f,
                    label = stringResource(if (family) R.string.vista_exit else shortcut?.label ?: R.string.cc_settings),
                    modifier = Modifier.then(if (otherAlpha != null && shortcut != DesktopShortcut.Gift)
                        Modifier.graphicsLayer { alpha = otherAlpha() } else Modifier).width(if (family) 150.dp else HomeShortcutStep - 1.dp).height(if (family) 40.dp else 34.dp)
                        .onFocusChanged { if (it.isFocused) onButtonFocused(shortcut) }
                        .focusProperties {
                            left = if (index > 0) requesterFor(buttons[index - 1]) else FocusRequester.Cancel
                            right = if (index < buttons.lastIndex) requesterFor(buttons[index + 1]) else FocusRequester.Cancel
                            up = upTarget()
                            down = downTarget()
                        },
                ) { state ->
                    val background by animateColorAsState(
                        if (state.focused) Color.White.copy(alpha = 0.92f) else Color.Transparent,
                        tween(150, easing = Motion.EaseOut), label = "header-action-focus",
                    )
                    if (family) Row(Modifier.fillMaxSize().background(if (state.focused) Color.White else Color(0x30FFFFFF), CircleShape),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)) {
                        val ink = if (state.focused) Color(0xFF192344) else restingInk
                        GlyphIcon(Glyph.HaloPadlock, ink, 18.dp)
                        BasicText(stringResource(R.string.vista_exit), style = Type.Body.copy(color = ink), maxLines = 1)
                    } else Box(Modifier.align(Alignment.Center).size(HomeSettingsFocusSize).clip(CircleShape).background(background),
                        contentAlignment = Alignment.Center) {
                        val ink = when {
                            state.focused -> Color(0xFF17202D)
                            else -> restingInk.copy(alpha = 0.94f)
                        }
                        if (shortcut == DesktopShortcut.Gift) {
                            Box(Modifier.fillMaxSize().background(if (state.focused) Color.White else Color(0xFFCC314D), CircleShape),
                                contentAlignment = Alignment.Center) {
                                GlyphIcon(glyph, if (state.focused) Color(0xFFBF2242) else Color.White, HomeSettingsGlyphSize)
                            }
                        } else GlyphIcon(glyph, ink, HomeSettingsGlyphSize)
                    }
                }
            }
        }
    }
}

internal const val GRID_REVEAL_END = .4f

internal fun gridRowOpacity(scroll: Float, collapse: Float): Float =
    (scroll / collapse / GRID_REVEAL_END).coerceIn(0f, 1f)

@Composable
internal fun FamilyBrand(elder: Boolean, ink: Color, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GlyphIcon(if (elder) Glyph.Elders else Glyph.Kids, ink, 29.dp)
        BasicText(stringResource(if (elder) R.string.vista_senior else R.string.vista_child),
            style = Type.Title.copy(color = ink, fontSize = 26.sp))
    }
}

@Composable
internal fun FamilyClock(now: State<LocalDateTime>, elder: Boolean, floor: Dp, ink: Color, modifier: Modifier) {
    val stamp = now.value
    val tiny = floor < 210.dp
    val reading = Weather.now
    val hour = if (twelveHour(androidx.compose.ui.platform.LocalContext.current, AerialSettings.clockHours))
        ((stamp.hour + 11) % 12 + 1) else stamp.hour
    val label = kidsTimeLine() ?: if (reading != null)
        Weather.place.orEmpty() + "   " + reading.celsius + "°" else stamp.toLocalDate().toString()
    val top = ((floor - if (tiny) 103.dp else 151.dp) / 2 + 16.dp).coerceIn(46.dp, 123.dp)
    Column(modifier.padding(top = top), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText("%d:%02d".format(hour, stamp.minute), style = Type.Clock.copy(color = ink,
            fontSize = if (tiny) 54.sp else 73.sp, lineHeight = if (tiny) 60.sp else 80.sp))
        Row(Modifier.background(if (ink == Color.White) Color(0x36FFFFFF) else Color(0x37C9D6FF), CircleShape)
            .padding(horizontal = 28.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlyphIcon(if (elder && reading != null) glyphFor(reading) else Glyph.HaloClockWeather, ink, 19.dp)
            BasicText(label, style = Type.Body.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun androidx.compose.foundation.layout.BoxScope.GridChrome(
    tileEdge: Dp, moving: Boolean, canManage: Boolean, gridOpen: Boolean, inputsFocus: FocusRequester,
    returnFocus: () -> FocusRequester?, focused: (Boolean) -> Unit, reveal: () -> Float, onInputs: () -> Unit,
) {
    Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(68.dp)
        .then(if (gridOpen) Modifier else Modifier.clearAndSetSemantics { })
        .graphicsLayer {
            val t = reveal()
            alpha = t
            translationY = (1f - t) * 10.dp.toPx()
            compositingStrategy = CompositingStrategy.ModulateAlpha
        }
        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD0E1836))))
        .padding(horizontal = tileEdge), verticalAlignment = Alignment.CenterVertically) {
        if (canManage) BasicText(stringResource(if (moving) R.string.move_hint else R.string.vista_help),
            Modifier.weight(1f), style = Type.Body.copy(color = Color.White, fontSize = 14.sp))
        if (canManage && !moving) {
            Pressable(onInputs, focusRequester = inputsFocus, focusedScale = 1f,
                enabled = gridOpen, pointerEnabled = gridOpen, animateScale = false,
                modifier = Modifier.focusProperties { returnFocus()?.let { up = it } }
                    .onFocusChanged { focused(it.isFocused) }) { active ->
                val ink = if (active.focused) Color(0xFF161D41) else Color.White
                Row(Modifier.background(if (active.focused) Color.White else Color(0x30FFFFFF), CircleShape)
                    .padding(horizontal = 25.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    GlyphIcon(Glyph.HaloSignalSource, ink, 18.dp)
                    BasicText(stringResource(R.string.cc_inputs), style = Type.Body.copy(color = ink))
                }
            }
        }
    }
}
