package app.orchard.tv.wallpaper

import android.content.Context
import android.media.AudioManager

/**
 * No focus request while another app is playing. Once allowed, relinquish on any loss, including
 * duck requests. The callback belongs to one player session and must never unmute a later one.
 */
@Suppress("DEPRECATION")
internal class SaverAudio(context: Context, private val silence: () -> Unit) {
    private val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var owner: AudioManager.OnAudioFocusChangeListener? = null
    private var interrupted = false

    fun acquire(): Boolean {
        if (interrupted) return false
        if (owner != null) return true
        val manager = audio ?: return false
        if (runCatching { manager.isMusicActive }.getOrDefault(true)) return false
        val listener = object : AudioManager.OnAudioFocusChangeListener {
            override fun onAudioFocusChange(change: Int) {
                if (change >= 0 || owner !== this) return
                interrupted = true
                silence()
                release()
            }
        }
        val granted = runCatching {
            manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        }.getOrNull() == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (granted) owner = listener
        return granted
    }

    fun release() {
        val previous = owner ?: return
        owner = null
        runCatching { audio?.abandonAudioFocus(previous) }
    }
}
