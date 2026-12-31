package app.orchard.tv.ui.home

import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import app.orchard.tv.R
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import app.orchard.tv.MainActivity
import app.orchard.tv.system.SystemScreensaver
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.orchard.tv.ui.components.FilmSlot
import app.orchard.tv.apps.AppEntry
import app.orchard.tv.system.DiagLog
import app.orchard.tv.ui.components.Dissolve
import app.orchard.tv.ui.components.diagLayer
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.wallpaper.AerialStream
import app.orchard.tv.wallpaper.Aerial
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.wallpaper.AerialPlayback
import app.orchard.tv.wallpaper.aerialDecoderError
import app.orchard.tv.wallpaper.AerialFormats
import app.orchard.tv.wallpaper.AerialQuality
import app.orchard.tv.wallpaper.AerialSet
import app.orchard.tv.wallpaper.Aerials
import app.orchard.tv.wallpaper.ScreensaverMode
import app.orchard.tv.wallpaper.WallpaperKind
import app.orchard.tv.wallpaper.LocalSaverSelection
import app.orchard.tv.wallpaper.OnlineSaverIntervals
import app.orchard.tv.wallpaper.Wallpapers
import app.orchard.tv.wallpaper.takeWallpaperResult
import app.orchard.tv.wallpaper.wallpaperPictureOrNull
import app.orchard.tv.wallpaper.wallpaperBitmapSize
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.time.LocalDateTime
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.random.Random
import app.orchard.tv.ui.theme.HaloText as BasicText

/**
 * Aerial's screensaver, shown on Home after a few idle minutes, before the firmware's
 * (ad-carrying) one would start. The kinds are chosen in Personalize:
 *
 * - Aerial: Apple TV's aerial films, streamed from Apple, with the place named as the camera moves.
 * - Photos: the owner's own photos (the daily ones when there are none), slowly drifting, each
 *   with where it was taken.
 * - Clock: a large clock over the wallpaper, moving once a minute so nothing burns in.
 * - Flip Clock: four changing number cards over black, with a steady date and weather underneath.
 * - Videos: the owner's local films, uploaded from the phone page, playing silently offline.
 *
 * If the films cannot be reached, Aerial falls back to Photos. Left and right step to the previous
 * or next film or photo, as on Apple TV; see [ScreensaverSkips].
 *
 * Until one is chosen the kind follows the wallpaper (Wallpapers.screensaver): aerial films with the
 * aerial wallpaper, photos with a picture, starting from that picture.
 *
 * With [carry], Home's own wallpaper carries on as the screensaver: the aerial wallpaper's film
 * already moving behind Home, or its picture beginning to draw in there, before the photos move on
 * from it. Home fades away around it (HomeScreen, whose clock becomes the screensaver's).
 */
@Composable
fun Screensaver(
    visible: Boolean,
    apps: List<AppEntry>,
    clockNow: State<LocalDateTime>,
    skips: ScreensaverSkips,
    carry: SaverCarry? = null,
    startingPicture: ImageBitmap? = null,
    onDecoderHandoff: () -> Unit = {},
    systemDream: Boolean = false,
    gridCoversHeader: Boolean = false,
    isVisibleNow: () -> Boolean = { visible },
) {
    val visibleNow by rememberUpdatedState(isVisibleNow)
    // The video surface is composed separately by the TV. Fading its parent could reveal Home's
    // clock and Dock a second time before the first video frame on the TCL.
    val mode = Wallpapers.screensaver
    val resumeDesktop = mode == ScreensaverMode.DesktopResume
    val filmSurface = mode == ScreensaverMode.Videos || mode == ScreensaverMode.Aerial || resumeDesktop && Wallpapers.moves()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(if (filmSurface || LocalReducedMotion.current) 0 else Motion.profile.carry, easing = Motion.EaseOut)),
        // Leaves quickly: the viewer pressed a key and wants Home back.
        exit = fadeOut(tween(if (LocalReducedMotion.current || Wallpapers.moves() && !saverRetainsWallpaper(Wallpapers.screensaver)) 0 else Motion.profile.page, easing = Motion.EaseOut)),
        modifier = Modifier.fillMaxSize(),
    ) {
        val now by clockNow
        // Follows Home while up (the film may fail and hand over to the screensaver's own), and
        // stays as it was through the fade out, so leaving does not start a player.
        val held = remember { mutableStateOf(carry) }
        if (visible) held.value = carry
        val carried = held.value.takeIf { !systemDream && carryMatchesMode(it, mode) }
        val showClock = needsSaverClock(carried, AerialSettings.clockPosition, AerialSettings.showHomeTime, gridCoversHeader)
        when (carried) {
            is SaverCarry.Native -> {
                val wp = Wallpapers.resolve()
                Labels(wp?.caption?.takeIf { it.isNotBlank() } ?: wp?.title, now, showTime = showClock, shade = false)
                return@AnimatedVisibility
            }
            is SaverCarry.OnlineVideo -> {
                val live = carried.film
                val name = if (AerialSettings.screensaverCaption) {
                    saverFilmCaption(live.film, live) { live.positionMs }
                } else null
                Labels(name, now, showTime = showClock, shade = false)
                LaunchedEffect(skips.steps, live) { skips.steps.collect { live.skipWallpaper(it) } }
                return@AnimatedVisibility
            }
            is SaverCarry.Video -> {
                Labels(carried.film.title, now, showTime = showClock, shade = false)
                LaunchedEffect(skips.steps, carried.film) { skips.steps.collect { carried.film.skip(it) } }
                return@AnimatedVisibility
            }
            is SaverCarry.Still -> {
                PhotoSaver(now, skips.steps, carried.wallpaper, carried, showInitialClock = showClock)
                return@AnimatedVisibility
            }
            null -> Unit
        }
        val context = LocalContext.current
        var aerialFailed by remember(Wallpapers.screensaver) { mutableStateOf(false) }
        var videosFailed by remember(Wallpapers.screensaver) { mutableStateOf(false) }
        // A failed image load must never expose the desktop controls under the saver.
        Box(Modifier.fillMaxSize().background(if (resumeDesktop && !filmSurface) Color(0xFF0E1830) else Color.Black)) {
            val wallpaper = Wallpapers.selectedId
            when {
                mode == ScreensaverMode.Aerial || resumeDesktop && wallpaper == Wallpapers.LIVE -> {
                    if (aerialFailed) {
                        UnavailableSaver(R.string.saver_online_unavailable) { aerialFailed = false }
                    } else {
                        val start = remember(mode) {
                            if (resumeDesktop) LiveFilm.onHome?.spot() ?: Wallpapers.liveSpot()
                            else AerialStart.start(context)
                        }
                        AerialSaver(now, skips.steps, onUnavailable = { aerialFailed = true },
                            startAt = start, startingPicture = startingPicture, onDecoderHandoff = onDecoderHandoff,
                            canStart = { visibleNow() && Wallpapers.screensaver == mode },
                            resumeDesktop = resumeDesktop, leaving = !visible)
                    }
                }
                mode == ScreensaverMode.Videos || resumeDesktop && Wallpapers.isVideo(wallpaper) -> {
                    if (videosFailed) {
                        UnavailableSaver(R.string.saver_local_unavailable) { videosFailed = false }
                    } else {
                        VideoSaver(skips.steps, startingPicture, leaving = !visible, onDecoderHandoff = onDecoderHandoff,
                            canStart = { visibleNow() && Wallpapers.screensaver == mode },
                            onUnavailable = { videosFailed = true }, resumeDesktop = resumeDesktop) { title ->
                            Labels(title, now, showTime = showClock)
                        }
                    }
                }
                resumeDesktop -> {
                    // Reuse the desktop's decoded still, including its next photo when rotation is due.
                    val picture = Wallpapers.backdrop ?: startingPicture
                    if (picture != null) SaverPoster(picture)
                    val wp = Wallpapers.resolve()
                    Labels(wp?.caption?.takeIf { it.isNotBlank() } ?: wp?.title, now, shade = false)
                }
                mode == ScreensaverMode.Bing -> BingPhotoSaver(now, skips.steps, startingPicture)
                mode == ScreensaverMode.Photos -> PhotoSaver(now, skips.steps, remember { Wallpapers.screensaverPicture() })
                mode == ScreensaverMode.FlipClock -> FlipClockSaver(now, startingPicture)
                else -> ClockSaver(apps, now)
            }
        }
    }
}

/** Only a visible, full-size Home clock can move into the saver's corner. Labels still
 * checks the independent saver clock setting, even when captions are disabled. */
internal fun needsSaverClock(
    carry: SaverCarry?, clockPosition: Int, showHomeTime: Boolean, gridCoversHeader: Boolean,
): Boolean = when (carry) {
    null -> true // An independent player or photo covers the entire desktop.
    is SaverCarry.Native -> carry.extraClock
    else -> gridCoversHeader || clockPosition == 3 || !showHomeTime
}

internal fun carryMatchesMode(carry: SaverCarry?, mode: ScreensaverMode): Boolean = when (carry) {
    is SaverCarry.Video -> mode == ScreensaverMode.Videos || mode == ScreensaverMode.DesktopResume
    is SaverCarry.Native, is SaverCarry.OnlineVideo -> mode == ScreensaverMode.DesktopResume
    is SaverCarry.Still -> mode == ScreensaverMode.Photos
    null -> false
}

@Composable
private fun UnavailableSaver(message: Int, retry: () -> Unit) {
    LaunchedEffect(Unit) { delay(30_000); retry() }
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        BasicText(androidx.compose.ui.res.stringResource(message), style = Type.Body,
            modifier = Modifier.padding(40.dp), maxLines = 3)
    }
}

/**
 * Left / right on the remote while the screensaver is up. The host (MainActivity on Home,
 * AerialDream as the system screensaver) offers every key here first; keys not taken here wake.
 */
class ScreensaverSkips {
    private val flow = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val steps: SharedFlow<Int> get() = flow

    /** True if the screensaver took [event], both its down and its up. The clock has nothing to step through. */
    fun onKey(event: KeyEvent): Boolean {
        val step = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            else -> return false
        }
        if (!saverTakesHorizontalKeys(Wallpapers.screensaver, Wallpapers.selectedId)) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) flow.tryEmit(step)
        return true
    }
}

/** What of Home's wallpaper carries on as the screensaver. */
sealed interface SaverCarry {
    class Native(val extraClock: Boolean) : SaverCarry

    /** The owner's video wallpaper, moving on behind Home as the screensaver of their videos. */
    class Video(val film: HomeVideo) : SaverCarry

    /** Desktop Resume shares the existing online wallpaper player and its position. */
    class OnlineVideo(val film: LiveFilm) : SaverCarry

    /** The wallpaper's picture, drawing in behind Home (HomeBackground) as the photos' first. */
    class Still(val wallpaper: app.orchard.tv.wallpaper.Wallpaper) : SaverCarry {
        /** The photos have moved on over it: Home's picture can stop. */
        var covered by mutableStateOf(false)
    }
}

/**
 * What a wallpaper's picture is, for the screensaver: where it was taken, else its name. The owner's
 * own photos have no name but "My Photo", which says nothing over the photo itself.
 */
fun stillCaption(wp: app.orchard.tv.wallpaper.Wallpaper): String? =
    if (wp.kind == WallpaperKind.Photo) null else wp.caption?.takeIf { it.isNotBlank() } ?: wp.title

/** How long one slow push in (or back out) of a still wallpaper takes. */
private const val DRAW_IN_MS = 60_000

/** Pushes in and back out, slowly, for as long as the screensaver is up; from 0, the picture as Home has it. */
suspend fun drawIn(push: Animatable<Float, *>) {
    while (true) {
        push.animateTo(1f, tween(DRAW_IN_MS, easing = LinearEasing))
        push.animateTo(0f, tween(DRAW_IN_MS, easing = LinearEasing))
    }
}

/** [image] over the whole screen, [push] (0 to 1) of the way into its slow draw-in: larger by 8%, drifting right. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDrawingIn(image: ImageBitmap, push: Float, alpha: Float = 1f) {
    val s = 1f + 0.08f * push
    // Scaled and moved by the canvas, in fractions of a pixel: placed on whole pixels, the picture
    // stood still and jumped a pixel every few frames, its edges at different times (it draws in
    // only 2-3 px a second), and read as a shake (Xiaomi MiTV-MFTR0).
    val drift = 24.dp.toPx() * push
    withTransform({
        translate(left = drift)
        scale(s, s, center)
    }) {
        drawImage(
            image,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
            alpha = alpha,
            filterQuality = FilterQuality.Low,
        )
    }
}

/** A local playlist can keep Home's video player if its order and timing match. */
fun saverCarriesWallpaper(context: android.content.Context): Boolean {
    if (Wallpapers.screensaver == ScreensaverMode.DesktopResume) return Wallpapers.moves()
    return Wallpapers.isVideo() && Wallpapers.screensaver == ScreensaverMode.Videos &&
        LocalSaverSelection.videoLimitMs(context) == null &&
        localSaverCarriesWallpaper(
            Wallpapers.selectedId,
            Wallpapers.items.filter { it.kind == WallpaperKind.Video }.map { it.id.removePrefix(Wallpapers.VIDEO_PREFIX) },
            LocalSaverSelection.subset(context, true), LocalSaverSelection.selectedIds(context, true),
        )
}

/** Start each online video screensaver with its own random film. */
object AerialStart {
    private var nextFilmId: String? = null
    private var lastFilmId: String? = null

    private fun upcoming(context: android.content.Context): Aerial {
        val films = Aerials.all(context)
        val wallpaper = LiveFilm.onHome?.spot()?.first ?: Wallpapers.liveSpot()?.first
        val eligible = films.filter { it.id != lastFilmId && it.id != wallpaper }
            .ifEmpty { films.filter { it.id != lastFilmId }.ifEmpty { films } }
        return eligible.firstOrNull { it.id == nextFilmId }
            ?: eligible.random().also { nextFilmId = it.id }
    }

    fun start(context: android.content.Context): Pair<String, Long> {
        val film = upcoming(context)
        nextFilmId = null
        lastFilmId = film.id
        return film.id to 0L
    }

    suspend fun prepareAhead(context: android.content.Context) {
        if (Wallpapers.screensaver != ScreensaverMode.Aerial) return
        val quality = AerialFormats.forScreensaver(context, overWallpaper = false).let { q ->
            aerialQualityCap?.first?.takeIf { it.ordinal < q.ordinal } ?: q
        }
        AerialStream.prepareStart(context, upcoming(context), quality, 0L)
    }

    /** The online screensaver needs its own decoder. */
    @Volatile var running = false
}

/** Where the labels' shade ends at the top and starts at the bottom, of the screen's height. */
private const val SHADE_TOP = 0.18f
private const val SHADE_BOTTOM = 0.7f

/**
 * The labels' shade, baked small and stretched: as two full-screen gradients drawn each frame it
 * was the costliest thing on the screen over a playing film (see Images.homeShade).
 */
private val labelShadeImage by lazy { labelShade() }

private fun labelShade(): ImageBitmap {
    val h = 128f
    val out = android.graphics.Bitmap.createBitmap(4, h.toInt(), android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(out)
    fun black(a: Float) = android.graphics.Color.argb((a * 255).roundToInt(), 0, 0, 0)
    c.drawRect(0f, 0f, 4f, h, android.graphics.Paint().apply {
        shader = android.graphics.LinearGradient(0f, h * SHADE_BOTTOM, 0f, h, 0, black(0.45f), android.graphics.Shader.TileMode.CLAMP)
    })
    c.drawRect(0f, 0f, 4f, h, android.graphics.Paint().apply {
        shader = android.graphics.LinearGradient(0f, 0f, 0f, h * SHADE_TOP, black(0.3f), 0, android.graphics.Shader.TileMode.CLAMP)
    })
    return out.asImageBitmap()
}

/** Place name bottom-left, time top-right: how tvOS labels its screensaver. */
@Composable
private fun Labels(
    caption: String?,
    now: LocalDateTime,
    showTime: Boolean = true,
    /** A shade under the labels: over photos. The aerial films are left as they are, as on Home. */
    shade: Boolean = true,
) {
    val showName = AerialSettings.screensaverCaption && !caption.isNullOrBlank()
    val clock = showTime && AerialSettings.screensaverClock
    if (!clock && !showName) return
    // Fades in where Home's own clock has moved to, as the photos cover it.
    val time by animateFloatAsState(if (showTime) 1f else 0f, tween(2000), label = "time")
    Box(Modifier.fillMaxSize()) {
        if (shade) Canvas(Modifier.fillMaxSize().diagLayer("shade")) {
            val shade = labelShadeImage
            // Just enough shade under the text to read it over bright sky or snow. Only its two
            // bands: the clear middle would cost the GPU as much to fill (Lite's SaverView.Shade).
            val w = size.width.roundToInt()
            val h = size.height.roundToInt()
            val top = (h * SHADE_TOP).roundToInt()
            val bottom = (h * SHADE_BOTTOM).roundToInt()
            val sh = shade.height
            if (clock) drawImage(shade, srcSize = IntSize(shade.width, (sh * SHADE_TOP).roundToInt()), dstSize = IntSize(w, top), filterQuality = FilterQuality.Low)
            if (showName) drawImage(
                shade, srcOffset = IntOffset(0, (sh * SHADE_BOTTOM).roundToInt()), srcSize = IntSize(shade.width, sh - (sh * SHADE_BOTTOM).roundToInt()),
                dstOffset = IntOffset(0, bottom), dstSize = IntSize(w, h - bottom), filterQuality = FilterQuality.Low,
            )
        }
        val drift = saverDrift(now)
        // Laid out at Home's size and scaled up, as Home's own clock is when it is carried here
        // (HomeChrome's toSaverClock): laid out at the large size, the digits' advances came out
        // wider than in the carried one, and the spacing grew when this clock took over with the
        // first photo (Google TV, Android 14, issue #1646). With the large clock on Home, its own
        // cut and tracking (Type.Clock), laid out at 104sp: in the small clock's open tracking the
        // digits still spread apart a minute in on 2.15, when the first photo came (the reporter's
        // photos, same TV).
        val large = AerialSettings.largeClock
        val laidOut = if (large) Type.Clock.fontSize else Type.Title.fontSize
        if (time > 0f && AerialSettings.screensaverClock) BasicText(
            timeText(now),
            style = if (large) Type.Clock.copy(color = SaverClockStyle.color) else SaverClockStyle.copy(fontSize = laidOut),
            modifier = Modifier
                .align(if (AerialSettings.clockRight) Alignment.TopEnd else Alignment.TopStart)
                .padding(top = SaverClockTop, start = SaverClockSide, end = SaverClockSide)
                .graphicsLayer {
                    val s = SaverClockStyle.fontSize.toPx() / laidOut.toPx()
                    transformOrigin = TransformOrigin(if (AerialSettings.clockRight) 1f else 0f, 0f)
                    scaleX = s
                    scaleY = s
                    alpha = time
                    translationX = drift.x.toPx()
                    translationY = drift.y.toPx()
                },
        )
        if (AerialSettings.screensaverCaption) AnimatedContent(
            targetState = caption.orEmpty(),
            // One after the other: two names fading across each other in the same place smeared.
            transitionSpec = { fadeIn(tween(600, delayMillis = 400, easing = Motion.EaseOut)) togetherWith fadeOut(tween(400, easing = Motion.EaseOut)) },
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 56.dp, bottom = 44.dp)
                .graphicsLayer { translationX = drift.x.toPx(); translationY = -drift.y.toPx() },
            label = "caption",
        ) { text ->
            BasicText(
                text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = Type.Title.copy(color = Color.White.copy(alpha = 0.92f)),
                modifier = Modifier.widthIn(max = 620.dp),
            )
        }
    }
}

/**
 * The screensaver's time, top left or right as Home's clock is (Personalize): Home's clock moves
 * here when the screensaver carries on its film, and from the left it crossed the whole screen to
 * the right, a long slide for a moment that should be quiet (issue #357).
 */
/**
 * How far the screensaver's words have wandered from their place: a little, somewhere new every
 * two minutes and eased over seconds, so nothing sits on the same pixels all night (OLED panels,
 * issue #416). Too little to read as movement; the clock screensaver moves its clock by itself.
 */
@Composable
internal fun saverDrift(now: LocalDateTime): DpOffset {
    val slot = now.toLocalDate().toEpochDay() * 720 + (now.hour * 60 + now.minute) / 2
    val rnd = remember(slot) { Random(slot) }
    val target = remember(slot) { DpOffset(SaverDriftX * (rnd.nextFloat() * 2 - 1), SaverDriftY * (rnd.nextFloat() * 2 - 1)) }
    val x by animateDpAsState(target.x, tween(6000, easing = Motion.EaseInOut), label = "drift-x")
    val y by animateDpAsState(target.y, tween(6000, easing = Motion.EaseInOut), label = "drift-y")
    return DpOffset(x, y)
}

private val SaverDriftX = 24.dp
private val SaverDriftY = 14.dp

// The same style as the small clock, which grows into it, so the hand-off does not jump.
internal val SaverClockStyle = Type.SmallClock.copy(fontSize = Type.LargeTitle.fontSize * 1.3f, color = Color.White.copy(alpha = 0.92f))
internal val SaverClockTop = 40.dp
internal val SaverClockSide = 56.dp

/**
 * Before Android 7.0 network_security_config is ignored, so Apple Root CA is never trusted and
 * HTTPS to Apple's video host always fails, but only after the player has retried for about half a
 * minute (34 s on TCL 75S365C). Those versions start on HTTP. From 7.0 on this is set for the rest of
 * the process once a film fails over HTTPS.
 */

/**
 * The quality a decoder gave up on, for the rest of the process: the screensaver then starts one
 * step lower. A TV can list a decoder it cannot drive at that size or profile.
 */
private var aerialQualityCap: Pair<AerialQuality, String>? = null

/** Desktop Resume uses the wallpaper's source, format and position when it needs its own player. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun AerialSaver(
    now: LocalDateTime,
    steps: SharedFlow<Int>,
    onUnavailable: () -> Unit,
    startAt: Pair<String, Long>? = null,
    startingPicture: ImageBitmap? = null,
    onDecoderHandoff: () -> Unit,
    canStart: () -> Boolean,
    resumeDesktop: Boolean,
    leaving: Boolean,
) {
    val context = LocalContext.current
    val limitMs = remember { if (resumeDesktop) 0L else OnlineSaverIntervals.seconds(context, video = true) * 1000L }
    val chosen = AerialSettings.aerialQuality
    val wanted = remember {
        if (resumeDesktop) AerialFormats.forWallpaper(context)
        else AerialFormats.forScreensaver(context, overWallpaper = false)
    }
    val cap = remember { aerialQualityCap?.takeIf { it.first.ordinal < wanted.ordinal } }
    val playback = remember { AerialPlayback("saver") }
    var fallbackReason by remember { mutableStateOf(cap?.second ?: AerialFormats.policyReason(context, chosen, wanted)) }
    var quality by remember { mutableStateOf(cap?.first ?: wanted) }
    // The moment fetched ahead (AerialStart.prepareAhead), where it is the wallpaper's within a few
    // seconds: it plays from disk.
    @Suppress("NAME_SHADOWING")
    val startAt = remember {
        startAt?.let { (id, at) ->
            AerialStream.prepared?.takeIf { !resumeDesktop && it.film == id && it.quality == quality && kotlin.math.abs(it.atMs - at) < PREPARED_SLACK_MS }
                ?.let { DiagLog.i("screensaver starts at the moment fetched ahead (${it.atMs - at} ms off)"); id to it.atMs }
                ?: (id to at)
        }
    }
    val films = remember {
        if (resumeDesktop) {
            AerialSet.wallpaperPlaylist(context, Wallpapers.selectedAerialId, startAt?.first)
        } else {
            val all = Aerials.all(context)
            val first = all.firstOrNull { it.id == startAt?.first }
            listOfNotNull(first) + all.filter { it.id != first?.id }.shuffled()
        }
    }
    val firstAtMs = remember { startAt?.takeIf { (id, _) -> films.first().id == id }?.second ?: 0L }
    // Its decoder starts on the film's own surface, not ExoPlayer's placeholder (AerialStream.player).
    val player = remember { AerialStream.player(context, quality, decodeOnScreen = true).apply { setVideoSound(false) } }
    var index by remember { mutableIntStateOf(0) }
    var failures by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    // Bumped whenever a film is (re)started, so the stall check below starts over.
    var attempt by remember { mutableIntStateOf(0) }
    var shownAny by remember { mutableStateOf(false) }
    var retried by remember { mutableStateOf(false) }
    val handler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val film = films[index.mod(films.size)]

    // A timed skip follows the same path as a remote skip. Keep a small still of the outgoing
    // clip where the TV permits a copy; otherwise keep the desktop poster instead of a black veil.
    var output: SurfaceView? by remember { mutableStateOf(null) }
    var outgoingFrame by remember { mutableStateOf<ImageBitmap?>(null) }
    val poster = outgoingFrame ?: startingPicture ?: Wallpapers.backdrop
    val veil by animateFloatAsState(if (playing) 0f else 1f, tween(if (playing) 240 else 0),
        label = "video transition", finishedListener = { if (it == 0f) outgoingFrame = null })

    fun load(at: Int, fromMs: Long = 0L) {
        playback.open(chosen, quality, fallbackReason)
        player.setMediaItems(films.map { AerialStream.mediaItem(it, quality) }, at, fromMs)
        player.prepare()
        player.playWhenReady = true
    }

    fun lowerAfterFailure(reason: String, rememberCap: Boolean) {
        val at = player.currentMediaItemIndex.coerceIn(films.indices)
        val pos = player.currentPosition.coerceAtLeast(0L)
        val legacyTrial = AerialFormats.recordLegacyFailure(context, chosen, quality, reason)
        quality = AerialFormats.lower(quality)
        if (rememberCap && !legacyTrial) aerialQualityCap = quality to reason
        fallbackReason = reason
        load(at, pos)
        attempt++
    }

    /** The next film kept, after one that would not play. */
    fun next() {
        playing = false
        attempt++
        if (player.mediaItemCount == 0) return
        player.seekTo((player.currentMediaItemIndex + 1).mod(player.mediaItemCount), 0)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

    suspend fun skip(step: Int) {
        if (player.mediaItemCount < 2) return
        val priorAttempt = attempt
        val priorIndex = player.currentMediaItemIndex
        val still = if (playing && copyGlassPossible && quality != AerialQuality.DolbyVision) {
            withTimeoutOrNull(SWITCH_COPY_MS) { output?.let { copyVideoPoster(it) } }
        } else null
        if (priorAttempt != attempt || priorIndex != player.currentMediaItemIndex) {
            still?.recycle()
            return
        }
        if (still != null) outgoingFrame = still.asImageBitmap()
        handler.removeCallbacksAndMessages(null)
        playing = false
        player.seekTo((priorIndex + step.sign).mod(player.mediaItemCount), 0)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }

    DisposableEffect(player) {
        val opened = SystemClock.elapsedRealtime()
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                playback.frame(player, films)
                if (!playing) {
                    DiagLog.i("first frame of ${player.currentMediaItem?.mediaId} after ${SystemClock.elapsedRealtime() - opened} ms")
                    SystemScreensaver.dreamFirstFrame()?.let { MainActivity.dreamShowedAfter(context, it) }
                }
                playing = true
                shownAny = true
                failures = 0
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) DiagLog.i("${mediaItem?.mediaId} starts over (kept film)")
                index = player.currentMediaItemIndex
                attempt++
                // A film that simply ended hands over to the next one, already loaded, without a gap.
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) playing = false
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // A short rebuffer leaves the last decoder frame alone. Only a persistent stall
                // needs recovery, even if this film already produced a picture.
                buffering = playbackState == Player.STATE_BUFFERING
            }

            override fun onPlayerError(error: PlaybackException) {
                DiagLog.i("aerial film failed (${error.errorCodeName}): ${player.currentMediaItem?.localConfiguration?.uri}")
                playing = false
                // Before anything has shown, the decoder may still be held by Home's wallpaper film,
                // which is let go as Home goes behind the dream (TCL MT5879): once more at this
                // quality, a moment later, before going lower for good.
                if (!shownAny && !retried && aerialDecoderError(error.errorCode)) {
                    retried = true
                    DiagLog.i("trying ${quality.key} again in $RETRY_MS ms")
                    handler.postDelayed({ load(player.currentMediaItemIndex, if (player.currentMediaItemIndex == 0) firstAtMs else 0L) }, RETRY_MS)
                    attempt++
                    return
                }
                // The decoder could not play this quality: the same film one step lower.
                if (quality != AerialQuality.Hd && aerialDecoderError(error.errorCode)) {
                    lowerAfterFailure(error.errorCodeName, rememberCap = true)
                    return
                }
                if (quality == AerialQuality.Uhd) {
                    lowerAfterFailure(error.errorCodeName, rememberCap = false)
                    return
                } else {
                    failures++
                    next()
                }
            }
        }
        player.addListener(listener)
        onDispose {
            AerialStart.running = false
            handler.removeCallbacksAndMessages(null)
            player.removeListener(listener)
            player.release()
        }
    }
    // An online desktop wallpaper is always silent. Only its standalone video saver has sound.
    VideoSound(player, !leaving && playing && !resumeDesktop && AerialSettings.saverSound)
    LaunchedEffect(player) {
        if (!handOffWallpaperDecoder(canStart, onDecoderHandoff)) return@LaunchedEffect
        AerialStart.running = true
        // Online clips differ in frame rate; changing the TV mode between them can blank the panel.
        player.videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        load(0, firstAtMs)
    }

    LaunchedEffect(steps) { steps.collect { if (films.size > 1) skip(it) } }
    LaunchedEffect(attempt, playing) {
        if (playing && limitMs > 0 && films.size > 1) {
            delay(limitMs)
            skip(1)
        }
    }
    // A film the CDN serves slowly is passed over rather than waited for.
    LaunchedEffect(attempt, playing, buffering) {
        if (playing && !buffering) return@LaunchedEffect
        delay(STALL_MS)
        playing = false
        if (quality == AerialQuality.Uhd) {
            lowerAfterFailure("first_frame_timeout", rememberCap = false)
            return@LaunchedEffect
        }
        DiagLog.i("no picture from ${player.currentMediaItem?.mediaId} after $STALL_MS ms; next film")
        failures++
        // Nothing has played at all this time: Apple's CDN is out of reach. Hand over to the photo
        // screensaver after two films rather than three, so the screen is not black for long
        // (Sony A8G and X90J, TCL 65S515D, issue #20).
        if (!shownAny && failures >= 2) onUnavailable() else next()
    }
    LaunchedEffect(failures) {
        if (failures >= 3) onUnavailable()
    }
    // Keep the decoder surface present from the first layout for firmware that only creates it
    // while attaching the dream window.
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            FilmSlot(ctx).also {
                output = it.surface
                it.surface.holder.addCallback(object : SurfaceHolder.Callback {
                    override fun surfaceCreated(holder: SurfaceHolder) = DiagLog.i("film surface created")
                    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                    override fun surfaceDestroyed(holder: SurfaceHolder) = DiagLog.i("film surface destroyed")
                })
                player.setVideoSurfaceView(it.surface)
            }
        },
        onRelease = {
            if (output === it.surface) output = null
            player.clearVideoSurfaceView(it.surface)
        },
    )
    if (poster != null && veil > 0f) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = veil }) { SaverPoster(poster) }
    }
    val caption = if (playing && AerialSettings.screensaverCaption) {
        saverFilmCaption(film, player) { player.currentPosition }
    } else null
    Labels(caption, now, shade = false)
}

// A zero-time cue (or the label alone) is valid for the entire clip, including repeats.
internal fun Aerial.fixedSaverCaption(): String? =
    if (captions.any { it.first > 0 }) null else captionAt(0)

@Composable
private fun saverFilmCaption(film: Aerial?, source: Any, positionMs: () -> Long): String? {
    if (film == null) return null
    film.fixedSaverCaption()?.let { return it }
    // Reset before drawing the new film: an effect alone can leave the previous place on screen.
    var caption by remember(film, source) { mutableStateOf<String?>(null) }
    LaunchedEffect(film, source) {
        while (true) {
            caption = film.captionAt((positionMs().coerceAtLeast(0L) / 1000L).toInt())
            delay(1000)
        }
    }
    return caption
}

/** A remote skip should never wait on a slow vendor copy. */
private const val SWITCH_COPY_MS = 160L


/** How far from the wallpaper's moment a start fetched ahead may be and still be used. */
private const val PREPARED_SLACK_MS = 6_000L

/** How long before a film whose decoder would not open is tried once more at the same quality. */
private const val RETRY_MS = 1_500L

/** How long a film may take to show its first frame before the next one is tried. */
private const val STALL_MS = 8_000L


// BitmapFactory cannot cancel a decode already running. During rapid skips, only the latest
// waiting request should get to allocate another full slide, even across dream / Home handoff.
private val saverDecode = Mutex()

private suspend fun readSaverPicture(
    width: Int, height: Int, decode: (Int, Int) -> android.graphics.Bitmap?,
): android.graphics.Bitmap? = saverDecode.withLock {
    val job = kotlinx.coroutines.currentCoroutineContext()
    job.ensureActive()
    val image = wallpaperPictureOrNull(width, height, {
        DiagLog.i("photo saver decode failed: ${it.javaClass.simpleName}")
    }) { w, h ->
        job.ensureActive()
        decode(w, h)
    }
    if (!job.isActive) {
        image?.recycle()
        job.ensureActive()
    }
    image
}

/** The first picture revealed by Home and subsequent slides share one decode and memory budget. */
internal suspend fun readLocalSaverPicture(
    context: android.content.Context, decode: (Int, Int) -> android.graphics.Bitmap?,
): ImageBitmap? {
    var pending: android.graphics.Bitmap? = null
    try {
        return withContext(Dispatchers.Default) {
            val (w, h) = wallpaperBitmapSize(context, Wallpapers.screenW, Wallpapers.screenH, static = true)
            pending = readSaverPicture(w, h, decode)
            pending?.asImageBitmap()
        }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        // Cancellation during the dispatch back to Main can discard an already decoded slide.
        // Only these unpublished, locally decoded bitmaps can be recycled here.
        pending?.recycle()
        throw cancelled
    }
}

/** Both the offline fallback and the next slide own a fresh decode. The previous
 * slide and Home's starting picture are borrowed and never enter this path. */
internal suspend fun readBingSaverPicture(
    directory: File,
    current: () -> Boolean,
    decode: suspend (File) -> Bitmap?,
    incoming: Triple<ByteArray, String, String>? = null,
    rememberDate: (String) -> Unit = {},
): Pair<Bitmap, String>? = takeWallpaperResult<Pair<Bitmap, String>>(Dispatchers.IO,
    current = { current() },
    discard = { it.first.recycle() },
) {
    val cache = File(directory, "bing-saver-current.jpg")
    val caption = File(directory, "bing-saver-current.txt")
    if (incoming == null) {
        val credit = runCatching { caption.readText() }.getOrDefault("")
        return@takeWallpaperResult decode(cache)?.let { it to credit }
    }
    val part = File.createTempFile("bing-saver-", ".part", directory)
    try {
        part.writeBytes(incoming.first)
        val bitmap = requireNotNull(decode(part))
        try {
            // A failed cache write happens before takeWallpaperResult can own the image.
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            check(part.renameTo(cache))
            caption.writeText(incoming.second)
            rememberDate(incoming.third)
            bitmap to incoming.second
        } catch (failure: Throwable) {
            bitmap.recycle()
            throw failure
        }
    } finally { part.delete() }
}

/** Only alive inside the saver. One cached photo, never added to the owner's photo library. */
@Composable
private fun BingPhotoSaver(now: LocalDateTime, steps: SharedFlow<Int>, startingPicture: ImageBitmap?) {
    val context = LocalContext.current
    val interval = remember { OnlineSaverIntervals.seconds(context, video = false) * 1000L }
    suspend fun decodePhoto(file: File) = readSaverPicture(
        Wallpapers.screenW.coerceIn(1, 1920), Wallpapers.screenH.coerceIn(1, 1080),
    ) { w, h -> app.orchard.tv.wallpaper.Images.decodeCover(file, w, h) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var credit by remember { mutableStateOf("") }
    val history = remember { context.getSharedPreferences("online_saver", android.content.Context.MODE_PRIVATE) }
    var date by remember { mutableStateOf(history.getString("last_photo", "").orEmpty()) }
    var failed by remember { mutableStateOf(false) }
    var slide by remember { mutableIntStateOf(0) }
    LaunchedEffect(steps) { steps.collect { slide++ } }
    LaunchedEffect(failed) {
        if (!failed || image != null) return@LaunchedEffect
        // A previous picture is an offline fallback. Let the current wallpaper cover the new load.
        val cached = readBingSaverPicture(context.cacheDir, { failed && image == null }, ::decodePhoto)
            ?: return@LaunchedEffect
        image = cached.first.asImageBitmap()
        credit = cached.second
    }
    LaunchedEffect(slide) {
        val requested = slide
        try {
            val result = app.orchard.tv.wallpaper.OnlineRotation.saverPhoto(date)
            val decoded = readBingSaverPicture(context.cacheDir, { slide == requested }, ::decodePhoto, result) {
                history.edit().putString("last_photo", it).apply()
            } ?: return@LaunchedEffect
            image = decoded.first.asImageBitmap(); credit = decoded.second; date = result.third; failed = false
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { DiagLog.i("Bing saver load failed: ${e.javaClass.simpleName}"); failed = true }
        delay(if (failed) 60_000L else interval)
        slide++
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Dissolve(image ?: startingPicture, durationMs = 900, easing = Motion.EaseOut, modifier = Modifier.fillMaxSize(), label = "bing-saver") { frame ->
            if (frame != null) androidx.compose.foundation.Image(frame, contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        }
        if (image == null) BasicText(androidx.compose.ui.res.stringResource(if (failed) R.string.halo_saver_bing_offline else R.string.halo_saver_bing_loading),
            style = Type.Body, modifier = Modifier.align(Alignment.Center))
        Labels(credit.takeIf { it.isNotBlank() }?.let { "Bing · $it" }, now)
    }
}

/** Home can supply the initial picture only until the first successful crossfade. */
internal data class SaverPhoto<T : Any>(val image: Pair<Int, T>? = null, val unavailable: Boolean = false) {
    // A sideways press must not decode another copy of a lone photo, but can retry a failed load.
    fun canStep(count: Int): Boolean = count > 1 || (count == 1 && unavailable)

    suspend fun step(slide: Int, carried: Boolean, decode: suspend () -> T?): SaverPhoto<T> {
        // Returning from either neighbour also reaches zero. Home may already be covered by then.
        if (carried && image == null && slide == 0) return SaverPhoto()
        val next = decode()
        return when {
            next != null -> SaverPhoto(slide to next)
            image != null -> this
            else -> SaverPhoto(unavailable = !carried)
        }
    }
}

@Composable
private fun PhotoSaver(
    now: LocalDateTime,
    steps: SharedFlow<Int>,
    /** The wallpaper's picture, shown first. */
    first: app.orchard.tv.wallpaper.Wallpaper? = null,
    /** Home already shows [first], drawing in: the photos take over from the second. */
    carried: SaverCarry.Still? = null,
    showInitialClock: Boolean = true,
) {
    val reduced = LocalReducedMotion.current
    val context = LocalContext.current
    val pool = remember(Wallpapers.items, first) {
        // The owner's own photos when there are any, else the daily ones (issue #27).
        val pictures = Wallpapers.items.filter { it.kind == WallpaperKind.Photo && it.id != Wallpapers.BING_ROTATION }
            .ifEmpty { Wallpapers.items.filter { it.kind == WallpaperKind.Daily } }
        val candidates = pictures.ifEmpty { Wallpapers.items.filter { it.kind == WallpaperKind.Builtin } }
        val rest = (if (Wallpapers.screensaver == ScreensaverMode.Photos) LocalSaverSelection.filter(context, false, candidates) { it.id } else candidates).shuffled()
        if (first == null) rest else listOf(first) + rest.filter { it.id != first.id }
    }
    var slide by remember { mutableIntStateOf(0) }
    var photo by remember { mutableStateOf(SaverPhoto<ImageBitmap>()) }
    val image = photo.image

    val interval = remember { LocalSaverSelection.seconds(context, false) * 1000L }
    val fadeMs = minOf(2_000, (interval / 2).toInt())

    // Restarts on every slide, so a remote skip also resets the interval.
    LaunchedEffect(pool, slide, carried) {
        if (pool.isEmpty()) { photo = SaverPhoto(unavailable = true); return@LaunchedEffect }
        val index = slide
        photo = photo.step(index, carried != null) {
            val wp = pool[index.mod(pool.size)]
            readLocalSaverPicture(context) { width, height -> Wallpapers.saverPicture(wp, width, height) }
        }
        if (pool.size > 1) { delay(interval); slide++ }
    }
    // Once a photo has crossfaded in over Home's picture, Home can stop drawing it.
    LaunchedEffect(carried, image != null) {
        if (carried != null && image != null) {
            delay(fadeMs + 100L)
            carried.covered = true
        }
    }
    LaunchedEffect(steps, pool.size) {
        steps.collect { if (photo.canStep(pool.size)) slide += it }
    }

    if (photo.unavailable) { ClockSaver(emptyList(), now); return }
    // Each photo fades in over the last, which stays whole beneath it (no dip to black mid-way).
    Dissolve(targetState = image, durationMs = fadeMs, easing = LinearEasing, label = "photo") { current ->
        if (current != null) {
            // Ken Burns: a slow push in, alternating direction slide to slide.
            val push = remember { Animatable(0f) }
            LaunchedEffect(Unit) { if (!reduced) push.animateTo(1f, tween(20_000, easing = LinearEasing)) }
            val dir = if (current.first.mod(2) == 0) 1f else -1f
            Canvas(
                Modifier.fillMaxSize().graphicsLayer {
                    val s = 1.04f + 0.08f * push.value
                    scaleX = s; scaleY = s
                    translationX = dir * (push.value - 0.5f) * 40.dp.toPx()
                },
            ) {
                drawImage(current.second, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
            }
        }
    }
    val wp = pool.getOrNull((image?.first ?: 0).mod(pool.size.coerceAtLeast(1)))
    val caption = when {
        !AerialSettings.screensaverCaption || wp == null -> null
        wp.kind == WallpaperKind.Photo -> wp.caption?.takeIf { it.isNotBlank() }
            ?: androidx.compose.ui.res.stringResource(R.string.ss_local_photo_number, (image?.first ?: 0).mod(pool.size.coerceAtLeast(1)) + 1)
        else -> stillCaption(wp)
    }
    Labels(caption, now, showTime = showInitialClock || image != null)
}

/** A large clock that moves once a minute over the wallpaper or the apps' light. */
@Composable
private fun ClockSaver(apps: List<AppEntry>, now: LocalDateTime) {
    val minute = now.withSecond(0).withNano(0)
    val scene = remember(minute, apps.size, Wallpapers.backdrop) {
        val rnd = Random(minute.hashCode())
        Scene(
            light = Wallpapers.backdrop ?: apps.takeIf { it.isNotEmpty() }?.get(rnd.nextInt(apps.size))?.art?.backdrop,
            x = rnd.nextFloat(),
            y = rnd.nextFloat(),
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth
        val h = maxHeight
        // The light apart from the clock: with a wallpaper it is the same picture every minute, and
        // crossfaded against itself it dimmed for two seconds each time the clock moved. Opaque
        // (black under it), so a new one can fade in over the old.
        Dissolve(targetState = scene.light, durationMs = 2400, easing = Motion.EaseInOut, modifier = Modifier.fillMaxSize(), label = "clock-light") { light ->
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Color.Black)
                if (light != null) {
                    drawImage(light, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Low, alpha = 0.75f)
                }
            }
        }
        Crossfade(targetState = scene, animationSpec = tween(2400, easing = Motion.EaseInOut), label = "clock-scene") { s ->
            Box(Modifier.fillMaxSize()) {
                Column(
                    Modifier.offset(
                        x = 64.dp + (w - 64.dp * 2 - 420.dp) * s.x,
                        y = 56.dp + (h - 56.dp * 2 - 170.dp) * s.y,
                    ),
                ) { ShelfClock(now = now) }
            }
        }
    }
}

private data class Scene(val light: ImageBitmap?, val x: Float, val y: Float)
