package app.orchard.tv.ui.home

import android.os.SystemClock
import android.view.SurfaceHolder
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import app.orchard.tv.ui.components.FilmSlot
import app.orchard.tv.system.DiagLog
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.wallpaper.ScreensaverMode
import app.orchard.tv.wallpaper.ScreensaverVideo
import app.orchard.tv.wallpaper.ScreensaverVideos
import app.orchard.tv.wallpaper.LocalSaverSelection
import app.orchard.tv.wallpaper.Wallpapers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext

/**
 * A local playlist, muted by default, shared by Home and AerialDream. An empty or broken set falls back.
 * Reuse the wallpaper's order and starting position when the selections match. On return, a
 * rotating wallpaper can also resume a compatible clip from a separately configured saver.
 */
@Composable
internal fun VideoSaver(
    steps: SharedFlow<Int>, startingPicture: ImageBitmap?, leaving: Boolean = false,
    onDecoderHandoff: () -> Unit, canStart: () -> Boolean, onUnavailable: () -> Unit,
    resumeDesktop: Boolean = false,
    labels: @Composable (String?) -> Unit = {},
) {
    val context = LocalContext.current
    val limitMs = remember { if (resumeDesktop) null else LocalSaverSelection.videoLimitMs(context) }
    val samePlaylist = remember { saverCarriesWallpaper(context) }
    val returnWallpaper = remember { Wallpapers.selectedId.takeIf { Wallpapers.isVideo(it) } }
    val start = remember { if (samePlaylist) HomeVideo.start() else null }
    val films by produceState<List<ScreensaverVideo>?>(null) {
        value = withContext(Dispatchers.IO) {
            if (resumeDesktop) {
                returnWallpaper?.let { Wallpapers.videoFilms(it) }.orEmpty()
            } else {
                val wallpaperFilms = if (samePlaylist) Wallpapers.videoFilms() else emptyList()
                LocalSaverSelection.filter(context, true, wallpaperFilms.ifEmpty { ScreensaverVideos.all(context).shuffled() }) { it.id }
            }
        }
    }
    val mode = if (resumeDesktop) ScreensaverMode.DesktopResume else ScreensaverMode.Videos
    LocalFilms(films, start, startingPicture, returnWallpaper, leaving, steps, limitMs, onDecoderHandoff, canStart, onUnavailable,
        videoSoundEnabled(mode, AerialSettings.saverSound, AerialSettings.videoWallpaperMuted), labels)
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun LocalFilms(
    films: List<ScreensaverVideo>?,
    start: Pair<String, Long>?,
    startingPicture: ImageBitmap?,
    returnWallpaper: String?,
    leaving: Boolean,
    steps: SharedFlow<Int>,
    limitMs: Long?,
    onDecoderHandoff: () -> Unit,
    canStart: () -> Boolean,
    onUnavailable: () -> Unit,
    sound: Boolean,
    labels: @Composable (String?) -> Unit,
) {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).setLoadControl(
            DefaultLoadControl.Builder().setTargetBufferBytes(12 * 1024 * 1024)
                .setBufferDurationsMs(5_000, 15_000, 500, 1_000).build(),
        ).build().apply {
            setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, false)
            setVideoSound(false)
            repeatMode = Player.REPEAT_MODE_ALL
            videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
            videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
        }
    }
    val leavingNow by rememberUpdatedState(leaving)
    var attempt by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var shownAny by remember { mutableStateOf(false) }
    var frameVisible by remember { mutableStateOf(false) }
    val initialCover by animateFloatAsState(if (shownAny) 0f else 1f, tween(240), label = "first video frame")
    var aspect by remember { mutableFloatStateOf(16f / 9f) }
    // Films that have shown a frame this time: a pause in one of those is not a broken file.
    val shown = remember { HashSet<String>() }

    fun skip(step: Int) {
        if (player.mediaItemCount == 0) return
        if (step < 0) player.seekToPreviousMediaItem() else player.seekToNextMediaItem()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
    }
    fun failed() {
        frameVisible = false
        playing = false
        if (player.mediaItemCount <= 1) { onUnavailable(); return }
        // Only this session's queue changes. Never delete a film because one decoder rejected it.
        player.removeMediaItem(player.currentMediaItemIndex)
        player.prepare()
        attempt++
    }
    var playingId by remember(player) { mutableStateOf<String?>(null) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                playingId = player.currentMediaItem?.mediaId
                playing = true
                shownAny = true
                frameVisible = true
                player.currentMediaItem?.mediaId?.let(shown::add)
                DiagLog.i("local screensaver first frame: ${player.currentMediaItem?.mediaId}")
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                playingId = mediaItem?.mediaId
                // A film that ended hands over without a gap, and a single film starting over
                // (REPEAT) may render no new first frame (it does on Xiaomi MiTV-MFTR0).
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    playing = false
                    frameVisible = false
                }
                if (returnWallpaper != null && VideoSaverFrames.latest?.film != mediaItem?.mediaId) {
                    VideoSaverFrames.latest = null
                }
                attempt++
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_BUFFERING) playing = false
                // READY (or audible audio) does not mean a video surface has rendered a frame.
                // Keep the first-frame watchdog active on TVs whose video decoder never draws.
                else if (playbackState == Player.STATE_READY && player.isPlaying && player.currentMediaItem?.mediaId in shown) playing = true
            }
            override fun onPlayerError(error: PlaybackException) {
                DiagLog.i("local screensaver failed: ${error.errorCodeName}")
                failed()
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
            // The dream's window goes with no fade first: its last picture now, before Home is back.
            if (returnWallpaper != null) VideoSaverFrames.apply()
        }
    }
    VideoSound(player, sound && frameVisible && !leaving)
    // Over the owner's video wallpaper: every SAVER_PICTURE_EVERY_MS the key frame of where this is
    // becomes the picture Home comes back on (VideoSaverFrames). Ahead by half a beat and the
    // decoding's time, so the one kept is as often just ahead of where the screensaver is as just
    // behind; at once on another film (a skip, the next in turn). Less often after a while.
    if (returnWallpaper != null) LaunchedEffect(returnWallpaper) {
        VideoSaverFrames.latest = null
        val began = SystemClock.uptimeMillis()
        var next = began + FIRST_PICTURE_MS
        val small = app.orchard.tv.system.ResourceBudget.current == app.orchard.tv.system.ResourceBudget.SMALL
        var madeOf: String? = null
        var earliest = next
        while (true) {
            delay(FILM_LOOK_MS)
            if (!player.isPlaying) continue
            val film = player.currentMediaItem?.mediaId ?: continue
            if (Wallpapers.selectedId != returnWallpaper || !localWallpaperAcceptsSaverFilm(returnWallpaper, film)) continue
            val now = SystemClock.uptimeMillis()
            if (leavingNow || now < earliest || now < next && film == madeOf) continue
            val fast = now - began < if (small) 60_000L else PICTURE_FAST_FOR_MS
            val beat = if (small) (if (fast) 15_000L else 30_000L)
                else if (fast) PICTURE_EVERY_MS else PICTURE_SLOW_MS
            madeOf = film
            // Lower sampling frequency must not seek far past the actual return point.
            val at = player.currentPosition + minOf(beat, PICTURE_EVERY_MS) / 2 + PICTURE_DECODE_MS
            val picture = VideoSaverFrames.make(context, returnWallpaper, film, at)
            val finished = SystemClock.uptimeMillis()
            earliest = finished + FIRST_PICTURE_MS
            next = if (picture == null) finished + 60_000L else maxOf(now + beat, earliest)
            if (picture == null) continue
            if (!leavingNow && player.currentMediaItem?.mediaId == film) VideoSaverFrames.latest = picture
        }
    }
    // Home's own screensaver fades out over Home: the picture is swapped as the fade begins, not
    // under the fading film once it is over.
    LaunchedEffect(leaving) { if (leaving && returnWallpaper != null) VideoSaverFrames.apply() }
    // The list is read off the main thread, but the film's view is there from the first frame: a
    // SurfaceView added to the dream's window after its first frame never got a surface, and the
    // film played into nothing, a black screen (TCL MT5879, Android 11, issue #609). AerialSaver's
    // view is in the first frame, which is why the aerial screensaver showed.
    LaunchedEffect(films) {
        val list = films ?: return@LaunchedEffect
        if (!handOffWallpaperDecoder(canStart, onDecoderHandoff)) return@LaunchedEffect
        DiagLog.i("local screensaver: ${list.size} films")
        if (list.isEmpty()) { onUnavailable(); return@LaunchedEffect }
        val first = list.indexOfFirst { it.id == start?.first }
        if (first >= 0) DiagLog.i("local screensaver goes on from the wallpaper: ${start?.first} at ${start?.second} ms")
        player.setMediaItems(
            list.map { film ->
                MediaItem.Builder().setUri(film.file.toUri()).setMediaId(film.id).apply {
                    if (limitMs != null && list.size > 1) {
                        setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(limitMs).build())
                    }
                }.build()
            },
            first.coerceAtLeast(0),
            if (first >= 0) start?.second ?: 0L else 0L,
        )
        player.prepare()
        player.playWhenReady = true
    }
    LaunchedEffect(steps) { steps.collect { skip(it) } }
    LaunchedEffect(attempt, playing, films != null) {
        if (films == null || playing) return@LaunchedEffect
        delay(8_000)
        // Only a film that never showed is dropped. One that played once and was then taken for a
        // stall ended the owner's videos for the photos after one pass (Sony 85X95EK, issue #659).
        if (player.currentMediaItem?.mediaId in shown) DiagLog.i("local screensaver: no new frame for 8 s from a film that played; kept")
        else failed()
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.align(Alignment.Center).aspectRatio(aspect),
            factory = { ctx ->
                FilmSlot(ctx).also {
                    it.surface.holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(holder: SurfaceHolder) = DiagLog.i("local screensaver surface created")
                        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
                        override fun surfaceDestroyed(holder: SurfaceHolder) = DiagLog.i("local screensaver surface destroyed")
                    })
                    player.setVideoSurfaceView(it.surface)
                }
            },
            onRelease = { player.clearVideoSurfaceView(it.surface) },
        )
        val poster = startingPicture ?: Wallpapers.backdrop
        if (poster != null && initialCover > 0f) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = initialCover }) { SaverPoster(poster) }
        }
        if (shownAny) labels(remember(films, playingId) { films?.firstOrNull { it.id == playingId }?.name })
    }
}

@Composable
internal fun SaverPoster(picture: ImageBitmap) {
    androidx.compose.foundation.Image(picture, contentDescription = null, modifier = Modifier.fillMaxSize(),
        contentScale = androidx.compose.ui.layout.ContentScale.Crop)
}

/** The first picture of where the screensaver is, once its film has settled. */
private const val FIRST_PICTURE_MS = 1_500L
/** How often a picture of where the screensaver is, at first, then after a while (as SaverFrames). */
private const val PICTURE_EVERY_MS = 5_000L
private const val PICTURE_FAST_FOR_MS = 10 * 60_000L
private const val PICTURE_SLOW_MS = 15_000L
/** About what decoding a key frame in the app takes (1080p, TCL MT5879 and Xiaomi MiTV-MFTR0). */
private const val PICTURE_DECODE_MS = 800L
/** How often the loop looks for the screensaver going on to another film. */
private const val FILM_LOOK_MS = 500L
