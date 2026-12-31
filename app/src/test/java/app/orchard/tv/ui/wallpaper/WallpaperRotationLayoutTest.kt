package app.orchard.tv.ui.wallpaper

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import app.orchard.tv.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "zh-rCN-w960dp-h540dp-land-mdpi")
@OptIn(ExperimentalTestApi::class)
class WallpaperRotationLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun narrowPhotoMenuHasOnlyOneDailyAction() {
        val host = compose.runOnUiThread { Robolectric.buildActivity(ComponentActivity::class.java).setup() }
        try {
            val context = host.get()
            compose.runOnUiThread {
                context.setContent {
                    Column(Modifier.width(380.dp)) {
                        RotationChoices(video = false, category = "")
                    }
                }
            }
            val custom = compose.onNodeWithText(context.getString(R.string.rotation_custom))
            compose.onNodeWithText("每日一图").assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.rotation_daily)).assertExists()
            val home = compose.onNodeWithText(context.getString(R.string.rotation_home_return))
            val customBounds = custom.fetchSemanticsNode().boundsInRoot
            val homeBounds = home.fetchSemanticsNode().boundsInRoot
            assertTrue(homeBounds.top < customBounds.top || homeBounds.right < customBounds.left)
            custom.performSemanticsAction(SemanticsActions.RequestFocus)
            custom.assertIsFocused()
        } finally {
            compose.runOnUiThread { host.close() }
        }
    }
}
