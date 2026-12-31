package app.orchard.tv.ui.wallpaper

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import app.orchard.tv.R
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "zh-w960dp-h540dp-land-xhdpi")
class SettingsChoicesLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var host: ActivityController<SettingsPickerTestActivity>? = null
    @After fun close() { compose.runOnUiThread { host?.close() } }
    @Test fun focusAndSoundChoicesFitWithoutHorizontalScrolling() {
        var density = 1f
        val focus = listOf(R.string.st_focus_standard, R.string.st_focus_high, R.string.focus_liquid_slide, R.string.focus_magic)
        val sound = app.orchard.tv.settings.UiSounds.entries.map { it.label }
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            val activity = host!!.get(); density = activity.resources.displayMetrics.density
            activity.setPickerContent {
                Column(Modifier.width(384.dp)) {
                    Choices(R.string.st_focus_style, null, {}, focus.mapIndexed { i, id -> i to id }, 0, {})
                    Choices(R.string.st_sounds, null, {}, sound.mapIndexed { i, id -> i to id }, 0, {})
                }
            }
        }
        compose.waitForIdle()
        val context = host!!.get()
        for (id in listOf(focus.first(), sound.first())) {
            val bounds = compose.onNodeWithText(context.getString(id)).fetchSemanticsNode().boundsInRoot
            assertTrue("choice $id exceeds settings width: $bounds", bounds.left >= 0f && bounds.right <= 384f * density + 1f)
            assertTrue("choice $id falls below the first screen: $bounds", bounds.bottom <= 410f * density)
        }
        for (choices in listOf(focus, sound)) {
            compose.onNodeWithText(context.getString(choices.first())).performTouchInput { click() }
            choices.drop(1).forEach { compose.onNodeWithText(context.getString(it)).assertExists() }
            compose.onNodeWithText(context.getString(choices.last())).performScrollTo().performTouchInput { click() }
            compose.onNodeWithText(context.getString(choices.last())).assertDoesNotExist()
        }
    }
}
