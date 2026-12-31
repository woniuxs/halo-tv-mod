package app.orchard.tv.settings

import android.content.Context
import android.media.AudioManager

/** The child break screen owns a transient request only while in front. Never mute the
 * whole device, send media keys, force-stop a player or explicitly resume playback. */
@Suppress("DEPRECATION")
internal class RestAudio(context: Context) {
    private val audio = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val listener = AudioManager.OnAudioFocusChangeListener { }
    private var held = false

    fun visible(active: Boolean) {
        val manager = audio ?: return
        if (active == held) return
        if (active) {
            held = runCatching {
                manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }.getOrDefault(false)
        } else {
            held = false
            runCatching { manager.abandonAudioFocus(listener) }
        }
    }
}
