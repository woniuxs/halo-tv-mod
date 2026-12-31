package app.orchard.tv.system

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.UiSounds

/**
 * Interface sounds, as tvOS plays them: a tick when focus moves or a slider steps, a click on
 * select and on a long press, one on Back, a bump at the edge of the grid or a slider.
 *
 * Focus sounds play only for a move the remote asked for: focus that lands somewhere because a
 * panel opened or Home reset is silent, as on tvOS. One tick per key press, however many controls
 * see focus change on the way.
 */
object Sounds {
    private var app: Context? = null
    private var pool: SoundPool? = null
    private val sampleIds = IntArray(5)
    private val loaded = java.util.Collections.synchronizedSet(HashSet<Int>())
    private var preparedKind: UiSounds? = null
    private var lastMove = AudioManager.FX_FOCUS_NAVIGATION_DOWN
    private var lastDpadAt = 0L
    private var tickedFor = -1L

    @Synchronized
    fun init(context: Context) {
        if (app == null) app = context.applicationContext
        prepare()
    }

    /** SoundPool keeps only the chosen set in memory. */
    @Synchronized
    fun prepare() {
        val context = app ?: return
        val kind = AerialSettings.uiSounds
        if (preparedKind == kind) return
        releasePool()
        preparedKind = kind
        if (kind.samples.isNotEmpty()) loadPool(context, kind)
    }

    private fun releasePool() {
        val previous = pool ?: return
        pool = null
        previous.setOnLoadCompleteListener(null)
        previous.release()
        loaded.clear()
        sampleIds.fill(0)
    }

    private fun loadPool(context: Context, kind: UiSounds) {
        val attrs = AudioAttributes.Builder()
            .setLegacyStreamType(AudioManager.STREAM_MUSIC)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val current = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(attrs).build()
        pool = current
        current.setOnLoadCompleteListener { source, id, status -> synchronized(this@Sounds) { if (status == 0 && source === pool) loaded.add(id) } }
        kind.samples.forEachIndexed { index, resource -> sampleIds[index] = current.load(context, resource, 1) }
    }

    /** Every key the activity sees, before Compose does. */
    fun editorKey(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN) return
        onKey(event)
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (event.repeatCount == 0) select()
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> focusMoved()
        }
    }

    fun onKey(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN) return
        lastMove = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> AudioManager.FX_FOCUS_NAVIGATION_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> AudioManager.FX_FOCUS_NAVIGATION_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> AudioManager.FX_FOCUS_NAVIGATION_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> AudioManager.FX_FOCUS_NAVIGATION_RIGHT
            KeyEvent.KEYCODE_BACK -> {
                if (event.repeatCount == 0) play(Kind.Back)
                return
            }
            else -> return
        }
        lastDpadAt = event.eventTime
    }

    /** A control took focus. */
    fun focusMoved() {
        val at = lastDpadAt
        if (at == tickedFor || SystemClock.uptimeMillis() - at > 250) return
        tickedFor = at
        play(Kind.Move)
    }

    /** A D-pad press that had nowhere to go. */
    fun limit() {
        tickedFor = lastDpadAt
        play(Kind.Limit)
    }

    fun select() = play(Kind.Select)

    /** A slider moved one step (volume, brightness). */
    fun step() = play(Kind.Move)

    fun menu() = play(Kind.Menu)
    fun home() = play(Kind.Home)

    private enum class Kind { Move, Select, Back, Limit, Menu, Home }

    @Synchronized
    private fun play(kind: Kind) {
        prepare()
        if (preparedKind == UiSounds.Tv) {
            val context = app ?: return
            val effect = when (kind) {
                Kind.Move -> lastMove
                Kind.Select, Kind.Menu -> AudioManager.FX_KEY_CLICK
                Kind.Home -> return
                Kind.Back -> if (Build.VERSION.SDK_INT >= 33) AudioManager.FX_BACK else AudioManager.FX_KEY_CLICK
                Kind.Limit -> AudioManager.FX_KEYPRESS_INVALID
            }
            // Use the volume overload for TV firmware that reserves the one-argument form.
            runCatching {
                if (Settings.System.getInt(context.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) != 0) {
                    (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.playSoundEffect(effect, -1f)
                }
            }
            return
        }
        val extended = preparedKind?.hasMenuAndHome == true
        val index = when (kind) {
            Kind.Move -> 0
            Kind.Select -> 1
            Kind.Back -> 2
            Kind.Limit -> if (extended) 0 else 3
            Kind.Menu -> if (extended) 3 else 1
            Kind.Home -> if (extended) 4 else return
        }
        val id = sampleIds[index]
        if (id == 0 || !loaded.contains(id)) return
        val volume = when (kind) {
            Kind.Move -> 0.7f
            Kind.Select -> 1f
            Kind.Back, Kind.Menu -> 0.9f
            Kind.Home -> 0.8f
            Kind.Limit -> if (extended) .42f else .9f
        }
        pool?.play(id, volume, volume, 1, 0, 1f)
    }
}
