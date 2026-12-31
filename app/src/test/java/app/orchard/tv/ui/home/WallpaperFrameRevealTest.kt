package app.orchard.tv.ui.home

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WallpaperFrameRevealTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun lateFirstFrameRevealsTheVideoOnlyWhenWallpaperIsActive() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java)
        val ready = mutableStateOf(false)
        val active = mutableStateOf(false)
        val cover = Animatable(0f)
        try {
            compose.runOnUiThread {
                host.setup().get().setContent { RevealWallpaperFrame(cover, ready.value, active.value) }
            }
            compose.runOnIdle { ready.value = true }
            compose.runOnIdle { assertEquals(0f, cover.value, 0f) }
            compose.runOnIdle { active.value = true }
            compose.runOnIdle { assertEquals(1f, cover.value, 0f) }
        } finally { compose.runOnUiThread { host.close() } }
    }
}
