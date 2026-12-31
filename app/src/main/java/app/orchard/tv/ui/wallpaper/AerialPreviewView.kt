@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.orchard.tv.ui.wallpaper

import android.content.Context
import android.view.View
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import app.orchard.tv.ui.components.VideoFrameTexture
import app.orchard.tv.wallpaper.Aerial
import app.orchard.tv.wallpaper.AerialQuality
import app.orchard.tv.wallpaper.AerialStream

internal enum class PreviewState { Loading, Playing, Failed }

/** A single opaque, window-composited SDR preview for the whole gallery visit. */
internal class AerialPreviewView(context: Context) : VideoFrameTexture(context) {
    private var film: Aerial? = null
    private var player: ExoPlayer? = null
    private var request = -1
    private var stateChanged: (PreviewState) -> Unit = {}
    private var listener: Player.Listener? = null

    private var deadline: Runnable? = null

    private fun cancelDeadline() {
        deadline?.let { removeCallbacks(it) }
        deadline = null
    }

    private fun fail(p: ExoPlayer, owner: Player.Listener) {
        if (listener !== owner || player !== p) return
        releasePreview()
        forgetFrame()
        stateChanged(PreviewState.Failed)
    }

    fun select(next: Aerial, attempt: Int, onState: (PreviewState) -> Unit) {
        stateChanged = onState
        if (next.id == film?.id && request == attempt) return
        request = attempt
        film = next
        playSelection()
    }

    private fun playSelection() {
        val next = film ?: return
        if (!isAttachedToWindow || windowVisibility != View.VISIBLE) return
        stateChanged(PreviewState.Loading)
        val p = player ?: AerialStream.player(context, AerialQuality.Hd, galleryPreview = true).also {
            player = it
            bind(it)
        }
        cancelDeadline()
        listener?.let(p::removeListener)
        forgetFrame()
        // A retry of the same film is a new request. A late buffer from an old request
        // must not remove the poster or the failure message.
        val current = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                if (listener !== this || p.currentMediaItem?.mediaId != next.id) return
                onNextBuffer {
                    if (listener === this && player === p) {
                        cancelDeadline()
                        stateChanged(PreviewState.Playing)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                fail(p, this)
            }
        }
        listener = current
        deadline = Runnable { fail(p, current) }.also { postDelayed(it, 12_000L) }
        p.addListener(current)
        p.setMediaItem(AerialStream.mediaItem(next, AerialQuality.Hd))
        p.prepare()
        p.playWhenReady = true
    }

    fun stopPreview() {
        releasePreview()
        stateChanged(PreviewState.Loading)
    }

    private fun releasePreview() {
        cancelDeadline()
        val old = player ?: return
        listener?.let(old::removeListener)
        listener = null
        bind(null)
        player = null
        old.release()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (player == null) playSelection() }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != View.VISIBLE) stopPreview() else if (player == null) playSelection()
    }
    override fun onDetachedFromWindow() { stopPreview(); super.onDetachedFromWindow() }
}
