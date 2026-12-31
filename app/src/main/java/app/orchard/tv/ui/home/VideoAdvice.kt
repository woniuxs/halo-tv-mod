package app.orchard.tv.ui.home

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import app.orchard.tv.R
import app.orchard.tv.wallpaper.Wallpapers
import kotlinx.coroutines.delay

/** Owned by one Home player slot. A drop callback or a retry is never a terminal failure. */
internal class VideoAdvice {
    class Check(val film: String, val error: PlaybackException?, val since: Long)
    var pending by mutableStateOf<Check?>(null)
        private set
    private var lastShown: Long? = null

    fun exhausted(film: String?, error: PlaybackException?, now: Long = SystemClock.elapsedRealtime()) {
        if (film.isNullOrBlank() || lastShown?.let { now - it < COOLDOWN_MS } == true) return
        pending = Check(film, error, now)
    }

    fun clear() { pending = null }

    // A timeout is only evidence of a missing frame, not of an incompatible codec.
    fun confirm(check: Check, currentFilm: String?, ready: Boolean, state: Int,
                error: PlaybackException?, now: Long): Boolean {
        if (check !== pending || check.film != currentFilm || ready || error !== check.error ||
            now - check.since !in GRACE_MS..MAX_AGE_MS || lastShown?.let { now - it < COOLDOWN_MS } == true) return false
        if (error != null && state != Player.STATE_IDLE) return false
        if (error == null && state != Player.STATE_BUFFERING && state != Player.STATE_READY) return false
        lastShown = now
        return true
    }

    companion object {
        const val GRACE_MS = 2_500L
        private const val MAX_AGE_MS = 6_000L
        private const val COOLDOWN_MS = 5 * 60_000L
    }
}

/** Non-modal. Leaving Home, moving on to another item or rendering a frame withdraws the hint. */
@Composable
internal fun videoNotice(visible: Boolean, video: HomeVideo, live: LiveFilm): String? {
    val local = Wallpapers.isVideo()
    val advice = if (local) video.advice else live.advice
    val check = advice.pending ?: return null
    val view = LocalView.current
    var show by remember(check) { mutableStateOf(false) }
    LaunchedEffect(check, visible) {
        try {
            if (!visible) return@LaunchedEffect
            delay(VideoAdvice.GRACE_MS)
            val player = (if (local) video.player else live.player) ?: return@LaunchedEffect
            if (!view.hasWindowFocus() || !view.isShown || !player.playWhenReady) return@LaunchedEffect
            if (local && Wallpapers.items.none { it.id == Wallpapers.VIDEO_PREFIX + check.film }) return@LaunchedEffect
            if (!advice.confirm(check, player.currentMediaItem?.mediaId,
                    if (local) video.frameReady else live.frameReady, player.playbackState,
                    player.playerError, SystemClock.elapsedRealtime())) return@LaunchedEffect
            show = true
            delay(4_000L)
        } finally {
            if (advice.pending === check) advice.clear()
        }
    }
    if (!visible || !show) return null
    return stringResource(when {
        !local -> R.string.halo_video_online_unavailable
        check.error == null -> R.string.halo_video_slow
        check.error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
            R.string.halo_video_decoder_error
        check.error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
            R.string.halo_video_damaged_error
        else -> R.string.halo_video_playback_error
    })
}
