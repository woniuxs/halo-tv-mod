package app.orchard.tv.announcements

import app.orchard.tv.R
import android.app.Activity
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import java.io.File

/** A removable, non-focusable layer in Home's own window. Never launches an activity or service. */
internal class HolidayPlayer(
    private val host: Activity,
    private val homeFree: () -> Boolean,
    private val available: (Boolean) -> Unit,
    private val holdWallpaper: (Boolean) -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val audio by lazy { host.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private var resumed = false
    private var clip: Holiday? = null
    private var texture: TextureView? = null
    private var player: MediaPlayer? = null
    private var started = false
    private var soundFocus: AudioManager.OnAudioFocusChangeListener? = null
    private var swallowed = -1
    private var swallowTouch = false
    private val expire = Runnable { finish() }
    private val changed: () -> Unit = {
        val active = clip
        if (active != null && !HolidayGreetings.allowed(active)) finish()
        available(HolidayGreetings.current() != null)
    }

    fun resume() {
        resumed = true
        HolidayGreetings.observe(changed)
    }

    fun pause() {
        resumed = false
        HolidayGreetings.detach(changed)
        finish()
        swallowed = -1
        swallowTouch = false
    }

    fun focus(active: Boolean) {
        if (!active) finish()
        else if (resumed) HolidayGreetings.update()
    }

    @Suppress("DEPRECATION")
    private fun eligible() = resumed && !host.isFinishing && host.hasWindowFocus() && homeFree() &&
        (host.getSystemService(Context.POWER_SERVICE) as PowerManager).isScreenOn &&
        host.window.decorView.isHardwareAccelerated

    private fun unavailable() {
        if (resumed && host.hasWindowFocus()) {
            android.widget.Toast.makeText(host, R.string.holiday_unavailable, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // Only the explicit desktop gift action calls this. No idle timer or observer can play.
    fun playFromGift() {
        if (clip != null) return
        val (event, file) = HolidayGreetings.current() ?: return unavailable()
        if (!runCatching { eligible() }.getOrDefault(false)) return unavailable()
        if (!file.isFile) {
            HolidayGreetings.cacheMissing(event)
            return unavailable()
        }
        clip = event
        runCatching {
            holdWallpaper(true)
            handler.postDelayed(expire, 6500)
            handler.postDelayed({
                if (clip === event) runCatching { attach(event, file) }.onFailure { failed() }
            }, 180)
        }.onFailure { failed() }
    }

    private fun failed() {
        finish()
        unavailable()
    }

    private fun attach(event: Holiday, file: File) {
        check(eligible() && HolidayGreetings.allowed(event))
        val view = TextureView(host)
        texture = view
        view.alpha = 0f
        view.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                if (texture !== view) return
                runCatching {
                    val mp = MediaPlayer()
                    player = mp
                    val output = Surface(surface)
                    try { mp.setSurface(output) } finally { output.release() }
                    mp.setVolume(0f, 0f)
                    mp.setOnErrorListener { p, _, _ -> if (p === player) failed(); true }
                    mp.setOnCompletionListener { if (it === player && started) finish(completed = true) }
                    mp.setOnPreparedListener { p ->
                        if (p === player) runCatching { start(event, p) }.onFailure { failed() }
                    }
                    file.inputStream().use { mp.setDataSource(it.fd) }
                    mp.prepareAsync()
                }.onFailure { failed() }
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                if (texture === view && view.alpha == 0f) view.alpha = 1f
            }
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                if (texture === view) handler.post { if (texture === view) finish() }
                return true
            }
        }
        host.addContentView(view, ViewGroup.LayoutParams(-1, -1))
    }

    @Suppress("DEPRECATION")
    private fun start(event: Holiday, mp: MediaPlayer) {
        check(eligible() && HolidayGreetings.allowed(event))
        check(mp.duration in 1..20_000 && mp.videoWidth in 1..1920 && mp.videoHeight in 1..1080)
        check(kotlin.math.abs(mp.videoWidth * 9 - mp.videoHeight * 16) <= 16)
        if (event.sound && !audio.isMusicActive) {
            val listener = AudioManager.OnAudioFocusChangeListener { state ->
                if (state < 0 && player === mp) finish()
            }
            if (audio.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                soundFocus = listener
                mp.setVolume(0.4f, 0.4f)
            }
        }
        handler.removeCallbacks(expire)
        handler.postDelayed(expire, minOf(mp.duration + 2000L, (event.end - System.currentTimeMillis()).coerceAtLeast(1L)))
        mp.start()
        started = true
    }

    private fun finish(completed: Boolean = false) {
        val active = clip ?: return
        clip = null
        started = false
        handler.removeCallbacks(expire)
        val old = player
        player = null
        runCatching { old?.release() }
        soundFocus?.let { runCatching { audio.abandonAudioFocus(it) } }
        soundFocus = null
        val layer = texture
        texture = null
        if (layer != null) runCatching { (layer.parent as? ViewGroup)?.removeView(layer) }
        holdWallpaper(false)
        if (completed) HolidayGreetings.completed(active)
        else HolidayGreetings.update()
    }

    fun key(e: KeyEvent): Boolean {
        if (swallowed == e.keyCode) {
            if (e.action == KeyEvent.ACTION_UP) { swallowed = -1; return true }
            if (e.repeatCount > 0) return true
            swallowed = -1
        }
        if (clip == null) return false
        // Launch can be dispatched on key-down. Its matching key-up and held
        // repeats belong to that same click, not to a request to dismiss.
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount > 0) return true
        swallowed = e.keyCode
        finish()
        return true
    }

    fun touch(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            swallowTouch = clip != null
            if (swallowTouch) finish()
        }
        val consume = swallowTouch
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
            swallowTouch = false
        }
        return consume
    }
}
