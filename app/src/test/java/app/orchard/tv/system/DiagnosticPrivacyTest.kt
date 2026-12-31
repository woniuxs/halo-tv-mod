package app.orchard.tv.system

import android.os.Looper
import app.orchard.tv.feedback.GithubFeedback
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class DiagnosticPrivacyTest {
    private val app = RuntimeEnvironment.getApplication()
    private val file get() = File(app.filesDir, "diagnostics/aerial-diag.log")

    private fun await(condition: () -> Boolean) {
        repeat(200) {
            if (condition()) return
            Thread.sleep(10)
        }
        assertTrue(condition())
    }

    @Test fun boundedAndMaskedAtCollection() {
        DiagLog.clear(app)
        DiagLog.i("192.168.0.245 https://example.invalid/key content://secrets/file /data/data/private/name")
        DiagLog.i("access_token=abcde")
        val log = DiagLog.recent(10).joinToString()
        for (bad in listOf("192.168.", "example.invalid", "abcde", "secrets", "private/name")) assertFalse(bad in log)
        assertTrue("<url>" in log)
        assertTrue("<redacted>" in log)
        assertTrue("first frame in 78 ms" == GithubFeedback.sanitize("first frame in 78 ms"))
        assertFalse(file.exists())
        assertFalse(DiagLog.enabled(app))
        assertFalse(DiagLog.validFor(0L))
        assertFalse(DiagLog.validFor(3_600_001L))
    }

    @Test fun privateSessionAutoStopsAndDeletesAfterAnHour() {
        DiagLog.setEnabled(app, true)
        DiagLog.detail { "private test phone token=hiddenValue" }
        await { file.exists() && "private test phone" in file.readText() }
        assertFalse("hiddenValue" in file.readText())
        assertFalse(File(app.getExternalFilesDir(null), "aerial-diag.log").exists())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(61))
        assertFalse(DiagLog.enabled(app))
        await { !file.exists() }
    }

    @Test fun clearDiscardsOldAndQueuedOutputButKeepsOtherFiles() {
        val old = File(app.getExternalFilesDir(null), "aerial-diag.old.log").apply { writeText("legacy") }
        val user = File(app.getExternalFilesDir(null), "user.jpg").apply { writeText("user") }
        DiagLog.setEnabled(app, true)
        repeat(180) { DiagLog.i("sample $it") }
        DiagLog.clear(app)
        await { !old.exists() && !file.exists() }
        assertTrue(DiagLog.recent(1).isEmpty())
        assertFalse(DiagLog.enabled(app))
        assertEquals("user", user.readText())
    }
}
