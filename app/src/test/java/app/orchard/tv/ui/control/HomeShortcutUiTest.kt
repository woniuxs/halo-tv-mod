package app.orchard.tv.ui.control

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import app.orchard.tv.R
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.Restricted
import app.orchard.tv.settings.RestrictedKind
import app.orchard.tv.ui.components.LocalPressableEnabled
import app.orchard.tv.ui.components.RemotePickerHost
import app.orchard.tv.ui.components.LocalRemotePickerHost
import androidx.compose.runtime.remember
import app.orchard.tv.ui.home.KidsSetupSheet
import app.orchard.tv.ui.theme.Glyph
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "zh-rCN-w960dp-h540dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class HomeShortcutUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun pairedSlidersNavigateUntilConfirmedAndClosedPanelsIgnoreDrags() {
        val host = compose.runOnUiThread { Robolectric.buildActivity(ComponentActivity::class.java).setup() }
        val active = mutableStateOf(true)
        val changes = mutableListOf<Int>()
        try {
            compose.runOnUiThread {
                host.get().setContent {
                    CompositionLocalProvider(LocalPressableEnabled provides active.value) {
                        Row(Modifier.width(420.dp)) {
                            Box(Modifier.weight(1f)) {
                                SliderRow(Glyph.HaloBrightness, .5f, "50", 20, onStep = { changes.add(it) },
                                    requireConfirm = true, modifier = Modifier.testTag("brightness"))
                            }
                            Box(Modifier.weight(1f)) {
                                SliderRow(Glyph.HaloVolume, .5f, "10", 20, onStep = { error("Unexpected volume change") },
                                    requireConfirm = true, modifier = Modifier.testTag("volume"))
                            }
                        }
                    }
                }
            }
            val brightness = compose.onNodeWithTag("brightness")
            val volume = compose.onNodeWithTag("volume")
            brightness.performSemanticsAction(SemanticsActions.RequestFocus)
            brightness.performKeyInput { pressKey(Key.DirectionRight) }
            volume.assertIsFocused().performKeyInput { pressKey(Key.DirectionLeft) }
            brightness.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
            brightness.performKeyInput { pressKey(Key.DirectionRight) }
            brightness.assertIsFocused()
            assertEquals(listOf(1), changes)
            brightness.performKeyInput { pressKey(Key.DirectionCenter) }
            brightness.performKeyInput { pressKey(Key.DirectionRight) }
            volume.assertIsFocused()
            compose.runOnIdle { active.value = false }
            brightness.performTouchInput { swipeRight() }
            assertEquals(listOf(1), changes)
        } finally { compose.runOnUiThread { host.close() } }
    }

    @Test fun elderTimerShowsOptionsInsideTheFamilyPageAndBackDoesNotChangeIt() {
        val host = compose.runOnUiThread { Robolectric.buildActivity(ComponentActivity::class.java).setup() }
        val activity = host.get()
        val pickers = RemotePickerHost()
        try {
            compose.runOnUiThread {
                AerialSettings.init(activity)
                Restricted.init(activity)
                Restricted.chooseElderReminder(30)
                activity.setContent {
                    CompositionLocalProvider(LocalRemotePickerHost provides pickers) {
                        KidsSetupSheet(RestrictedKind.Elders, emptyList(), {}, { _, _ -> }, {})
                    }
                }
            }
            val option = compose.onNodeWithText(activity.getString(R.string.kids_m, 45))
            compose.onNodeWithText(activity.getString(R.string.elder_reminder))
                .performSemanticsAction(SemanticsActions.RequestFocus)
                .performKeyInput { pressKey(Key.DirectionCenter) }
            option.assertIsDisplayed()
            compose.runOnUiThread { assertTrue(pickers.dismiss()) }
            compose.waitForIdle()
            option.assertDoesNotExist()
            assertEquals(30, Restricted.elderReminderMinutes)
        } finally { compose.runOnUiThread { host.close() } }
    }

    @Test fun eachProfileHasARemoteOperableStartupOptionToTheRightOfTurnOff() {
        val host = compose.runOnUiThread { Robolectric.buildActivity(ComponentActivity::class.java).setup() }
        val activity = host.get()
        val editing = mutableStateOf(RestrictedKind.Kids)
        try {
            compose.runOnUiThread {
                AerialSettings.init(activity)
                Restricted.init(activity)
                AerialSettings.choosePin("2468")
                Restricted.chooseKind(RestrictedKind.Kids)
                Restricted.chooseAllowedFor(RestrictedKind.Kids, listOf("kids.player"))
                Restricted.chooseAllowedFor(RestrictedKind.Elders, listOf("elders.player"))
                Restricted.chooseEnabled(true)
                activity.setContent {
                    val pickers = remember { RemotePickerHost() }
                    CompositionLocalProvider(LocalRemotePickerHost provides pickers) {
                        KidsSetupSheet(editing.value, emptyList(), {},
                            { kind, on -> Restricted.chooseStartup(kind.takeIf { on }) }, {})
                    }
                }
            }
            fun button(id: Int) = compose.onNodeWithText(activity.getString(id))
            val startup = button(R.string.family_startup)
            for (kind in listOf(RestrictedKind.Kids, RestrictedKind.Elders)) {
                compose.runOnUiThread {
                    Restricted.chooseKind(kind)
                    editing.value = kind
                }
                compose.waitForIdle()
                val off = button(R.string.kids_turn_off)
                off.performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus)
                assertTrue(startup.fetchSemanticsNode().boundsInRoot.left >= off.fetchSemanticsNode().boundsInRoot.right)
                off.performKeyInput { pressKey(Key.DirectionRight) }
                startup.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
                assertEquals(kind, Restricted.startupKind)
            }
            startup.performKeyInput { pressKey(Key.DirectionCenter) }
            assertNull(Restricted.startupKind)
        } finally { compose.runOnUiThread { host.close() } }
    }

    @Test fun remoteTraversesThreeShortcutsAndTheYellowDotFollowsAvailability() {
        val host = compose.runOnUiThread { Robolectric.buildActivity(ComponentActivity::class.java).setup() }
        val activity = host.get()
        val available = mutableStateOf(false)
        var selected: RestrictedKind? = null
        var shuffled = 0
        var updates = 0
        try {
            compose.runOnUiThread {
                activity.setContent {
                    Column(Modifier.width(388.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ControlMenuRow(Glyph.HaloChangeWallpaper, activity.getString(R.string.cc_shuffle_wallpaper),
                                { shuffled++ }, modifier = Modifier.weight(1f))
                            ControlMenuRow(Glyph.HaloScanSettings, activity.getString(R.string.cc_phone_scan),
                                {}, modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(9.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ControlMenuRow(Glyph.HaloChildMode, activity.getString(R.string.halo_kids_mode),
                                { selected = RestrictedKind.Kids }, modifier = Modifier.weight(1f))
                            ControlMenuRow(Glyph.HaloElderMode, activity.getString(R.string.halo_elders_mode),
                                { selected = RestrictedKind.Elders }, modifier = Modifier.weight(1f))
                        }
                        Box(Modifier.width(190.dp).testTag("update-cell")) {
                            UpdateShortcut(available.value) { updates++ }
                        }
                    }
                }
            }
            fun button(id: Int) = compose.onNodeWithText(activity.getString(id))
            val kids = button(R.string.halo_kids_mode)
            val elders = button(R.string.halo_elders_mode)
            val wallpaper = button(R.string.cc_shuffle_wallpaper)
            wallpaper.performSemanticsAction(SemanticsActions.RequestFocus)
            compose.waitForIdle()
            fun labelLeft(id: Int) = compose.onNodeWithText(activity.getString(id), useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot.left
            assertEquals(labelLeft(R.string.halo_update_manage), labelLeft(R.string.halo_kids_mode), 1f)
            for (id in listOf(R.string.halo_kids_mode, R.string.halo_elders_mode, R.string.cc_shuffle_wallpaper)) {
                val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                compose.onNodeWithText(activity.getString(id), useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
                assertFalse(results.single().isLineEllipsized(0))
            }
            kids.performSemanticsAction(SemanticsActions.RequestFocus)
            kids.performKeyInput { pressKey(Key.DirectionRight) }
            elders.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter); pressKey(Key.DirectionUp); pressKey(Key.DirectionLeft) }
            wallpaper.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
            assertEquals(RestrictedKind.Elders, selected)
            assertEquals(1, shuffled)
            fun yellowPixels(): Int {
                val cell = compose.onNodeWithTag("update-cell").fetchSemanticsNode().boundsInRoot
                return compose.runOnIdle {
                    val content = activity.findViewById<View>(android.R.id.content)
                    val bitmap = Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888)
                    try {
                        content.draw(Canvas(bitmap))
                        (cell.top.toInt() + 8 until cell.top.toInt() + 14).sumOf { y ->
                            (cell.right.toInt() - 19 until cell.right.toInt() - 13).count { x ->
                                bitmap.getPixel(x, y) == 0xFFFFC531.toInt()
                            }
                        }
                    } finally { bitmap.recycle() }
                }
            }
            assertEquals(0, yellowPixels())
            compose.runOnIdle { available.value = true }
            assertTrue(yellowPixels() >= 4)
            button(R.string.halo_update_new).performClick()
            assertEquals(1, updates)
            compose.runOnIdle { available.value = false }
            button(R.string.halo_update_manage).assertExists()
            assertEquals(0, yellowPixels())
        } finally { compose.runOnUiThread { host.close() } }
    }
}
