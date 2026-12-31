package app.orchard.tv.lite

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.android.controller.ServiceController
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
@Suppress("DEPRECATION")
class LiteQuizInterruptionTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val home = ComponentName(app, HomeActivity::class.java)
    private val player = ComponentName("test.player", "test.player.Watch")
    private val receiver = ComponentName(player.packageName, "test.player.MediaKeys")
    private val main = shadowOf(Looper.getMainLooper())
    private lateinit var guard: ServiceController<LiteHomeGuard>

    @Before fun prepare() {
        val pm = shadowOf(app.packageManager)
        pm.addActivityIfNotPresent(player)
        pm.addOrUpdateReceiver(pm.addReceiverIfNotPresent(receiver).apply { exported = true; enabled = true })
        pm.addIntentFilterForReceiver(receiver, IntentFilter(Intent.ACTION_MEDIA_BUTTON))
        shadowOf(app.getSystemService(Context.AUDIO_SERVICE) as AudioManager).setIsMusicActive(true)
        shadowOf(app.getSystemService(Context.POWER_SERVICE) as PowerManager).setIsInteractive(true)
        val prefs = app.getSharedPreferences("restricted", Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean("enabled", true).putString("allowed_kids", player.packageName)
            .putStringSet("allowed_packages", setOf(player.packageName)).putInt("break_every", 1).commit()
        ReflectionHelpers.setStaticField(Kids::class.java, "started", false)
        Kids.init(app)
        Kids.homeInFront = false
        main.idle()
        guard = Robolectric.buildService(LiteHomeGuard::class.java).create()
        LiteHomeGuard::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(guard.get())
    }

    @After fun reset() {
        Kids.onChange = {}
        guard.destroy()
        Kids.leave()
        main.idle()
        ReflectionHelpers.setStaticField(Kids::class.java, "started", false)
    }

    private fun window(activity: ComponentName) {
        guard.get().onAccessibilityEvent(AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = activity.packageName
            className = activity.className
        })
    }

    private fun expireInterval() {
        Kids.saveUsage(KidsUsage(continuousMs = 59_500))
        main.idleFor(Duration.ofSeconds(10))
        assertEquals(KidsLock.Quiz, Kids.lock)
    }

    private fun mediaKeys() = shadowOf(app).broadcastIntents.filter { it.action == Intent.ACTION_MEDIA_BUTTON }

    @Test fun directRemoteShortcutUsesOnlyConfirmedAppsAndRespectsTheFilter() {
        val shortcut = ComponentName("other.video", "other.video.Main")
        val pm = shadowOf(app.packageManager)
        pm.addActivityIfNotPresent(shortcut).exported = true
        pm.addIntentFilterForActivity(shortcut, IntentFilter(Intent.ACTION_MAIN)
            .apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        main.idleFor(Duration.ofSeconds(4))
        window(player)
        window(ComponentName(shortcut.packageName, "android.widget.FrameLayout"))
        assertNull(shadowOf(app).nextStartedActivity)
        Kids.chooseBlockOthers(false)
        window(shortcut)
        assertNull(shadowOf(app).nextStartedActivity)
        Kids.chooseBlockOthers(true)
        window(shortcut)
        assertEquals(home, shadowOf(app).nextStartedActivity?.component)
        window(shortcut)
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun quizTimeoutBringsHomeForwardWithoutPausingOrRestartingPlayback() {
        window(player)
        expireInterval()
        val attempts = generateSequence { shadowOf(app).nextStartedActivity }.toList()
        assertTrue(attempts.size in 1..2)
        assertTrue(attempts.all { it.component == home })
        assertTrue(mediaKeys().isEmpty())
        window(home)
        Kids.homeInFront = true
        main.idle()
        assertTrue(Kids.completeQuiz())
        main.idle()
        assertNull(Kids.lock)
        assertNull(shadowOf(app).nextStartedActivity)
        assertTrue(mediaKeys().isEmpty())
    }

    @Test fun timedRestBringsHomeForwardWithoutSendingMediaKeys() {
        Kids.chooseRules(Kids.rules.copy(breakRequiresQuiz = false, breakMinutes = 3))
        window(player)
        Kids.saveUsage(KidsUsage(continuousMs = 59_500))
        main.idleFor(Duration.ofSeconds(10))
        assertTrue(Kids.lock is KidsLock.Break)
        assertEquals(home, shadowOf(app).nextStartedActivity?.component)
        assertTrue(mediaKeys().isEmpty())
    }
}
