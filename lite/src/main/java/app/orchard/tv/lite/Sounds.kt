package app.orchard.tv.lite

import android.content.Context
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.provider.Settings
import android.view.KeyEvent

/** Play one selected navigation sound per remote key press. */
object Sounds {
    private lateinit var app: Context
    private var pool: SoundPool? = null
    private val sampleIds = IntArray(5)
    private val loaded = java.util.Collections.synchronizedSet(HashSet<Int>())
    private var preparedKind: UiSounds? = null

    @Synchronized
    fun init(context: Context) {
        app = context.applicationContext
        prepare()
    }

    /** SoundPool keeps only the chosen set in memory. */
    @Synchronized
    fun prepare() {
        val kind = LiteSettings.uiSounds
        if (!::app.isInitialized || preparedKind == kind) return
        releasePool()
        preparedKind = kind
        if (kind.samples.isNotEmpty()) loadPool(kind)
    }

    private fun releasePool() {
        val previous = pool ?: return
        pool = null
        previous.setOnLoadCompleteListener(null)
        previous.release()
        loaded.clear()
        sampleIds.fill(0)
    }

    @Suppress("DEPRECATION")
    private fun loadPool(kind: UiSounds) {
        // SoundPool.Builder requires Android 5.0.
        val current = SoundPool(3, AudioManager.STREAM_MUSIC, 0)
        pool = current
        current.setOnLoadCompleteListener { source, id, status -> synchronized(this@Sounds) { if (status == 0 && source === pool) loaded.add(id) } }
        for (i in 0 until minOf(sampleIds.size, kind.samples.size)) sampleIds[i] = current.load(app, kind.samples[i], 1)
    }

    fun editorKey(event: KeyEvent) {
        if (event.action == KeyEvent.ACTION_DOWN) key(event.keyCode)
    }

    @Synchronized
    fun key(code: Int) {
        if (!::app.isInitialized) return
        if ((code == KeyEvent.KEYCODE_HOME || code == KeyEvent.KEYCODE_MENU) && !LiteSettings.uiSounds.hasMenuAndHome) return
        val effect = when (code) {
            KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MENU -> AudioManager.FX_KEY_CLICK
            KeyEvent.KEYCODE_DPAD_UP -> AudioManager.FX_FOCUS_NAVIGATION_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> AudioManager.FX_FOCUS_NAVIGATION_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> AudioManager.FX_FOCUS_NAVIGATION_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> AudioManager.FX_FOCUS_NAVIGATION_RIGHT
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> AudioManager.FX_KEY_CLICK
            KeyEvent.KEYCODE_BACK -> if (Build.VERSION.SDK_INT >= 33) AudioManager.FX_BACK else AudioManager.FX_KEY_CLICK
            else -> return
        }
        prepare()
        if (preparedKind == UiSounds.Tv) {
            runCatching {
                if (Settings.System.getInt(app.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 1) != 0) {
                    (app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.playSoundEffect(effect, -1f)
                }
            }
            return
        }
        val index = when (code) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> 1
            KeyEvent.KEYCODE_BACK -> 2
            KeyEvent.KEYCODE_MENU -> 3
            KeyEvent.KEYCODE_HOME -> 4
            else -> 0
        }
        val id = sampleIds[index]
        if (id == 0 || !loaded.contains(id)) return
        val volume = when {
            index == 0 -> 0.7f
            index == 1 -> 1f
            else -> 0.9f
        }
        pool?.play(id, volume, volume, 1, 0, 1f)
    }
}
