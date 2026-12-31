@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.orchard.tv.ui.home

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import app.orchard.tv.wallpaper.SaverAudio
import app.orchard.tv.wallpaper.ScreensaverMode

/** The shared local player may be showing the independent saver or continuing the desktop. */
internal fun videoSoundEnabled(mode: ScreensaverMode, saverSound: Boolean, wallpaperMuted: Boolean): Boolean =
    when (mode) {
        ScreensaverMode.DesktopResume -> !wallpaperMuted
        ScreensaverMode.Aerial, ScreensaverMode.Videos -> saverSound
        else -> false
    }

/** Leave the audio track disabled until the picture is visible so our own track cannot look like music. */
internal fun ExoPlayer.setVideoSound(on: Boolean) {
    if (!on) volume = 0f
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, !on).build()
    if (on) volume = 1f
}

/** Mute synchronously on pause, even when the window will never draw another Compose frame. */
@Composable
internal fun VideoSound(player: ExoPlayer?, enabled: Boolean) {
    if (player == null || !enabled) return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    DisposableEffect(player, lifecycle) {
        var on = false
        fun mute() {
            if (!on) return
            on = false
            if (!player.isReleased) player.setVideoSound(false)
        }
        val audio = SaverAudio(context, ::mute)
        val handler = Handler(Looper.getMainLooper())
        var retried = false
        fun stop() {
            handler.removeCallbacksAndMessages(null)
            mute()
            audio.release()
        }
        fun update(tracks: Tracks) {
            if (player.isReleased || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) ||
                !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)) {
                stop()
            } else if (!on && audio.acquire()) {
                on = true
                player.setVideoSound(true)
            } else if (!on && !retried) {
                // The outgoing wallpaper may remain visible to isMusicActive for a moment.
                // Check once after handoff. A running music app still takes precedence.
                retried = true
                handler.postDelayed({
                    if (!player.isReleased && !on) update(player.currentTracks)
                }, 900L)
            }
        }
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) = update(tracks)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> update(player.currentTracks)
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> stop()
                else -> Unit
            }
        }
        player.addListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (!player.isReleased) player.removeListener(listener)
            stop()
        }
    }
}
