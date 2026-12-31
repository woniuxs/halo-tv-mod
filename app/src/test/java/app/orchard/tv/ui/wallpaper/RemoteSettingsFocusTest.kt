package app.orchard.tv.ui.wallpaper

import app.orchard.tv.ui.components.HaloSettingsMaterial
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.SoundPool
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import app.orchard.tv.R
import app.orchard.tv.island.IslandPosition
import app.orchard.tv.island.IslandPreferences
import app.orchard.tv.island.IslandSettings
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.UiSounds
import app.orchard.tv.system.DiagLog
import app.orchard.tv.system.Sounds
import app.orchard.tv.ui.components.LocalRemotePickerHost
import app.orchard.tv.settings.ClockMaterial
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.RemoteDialog
import app.orchard.tv.ui.components.RemotePickerHost
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers

class SettingsPickerTestActivity : ComponentActivity() {
    private val pickers = RemotePickerHost()

    fun setPickerContent(content: @Composable () -> Unit) = setContent {
        CompositionLocalProvider(LocalRemotePickerHost provides pickers) {
            Box(Modifier.fillMaxSize()) {
                content()
                pickers.Overlay(Modifier.matchParentSize())
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) pickers.cancelPress()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (pickers.isOpen) Sounds.onKey(event)
        return pickers.dispatchKeyEvent(event) || super.dispatchKeyEvent(event)
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "zh-w960dp-h540dp-land-xhdpi")
class RemoteSettingsFocusTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var host: ActivityController<SettingsPickerTestActivity>? = null
    @After fun close() { compose.runOnUiThread { host?.close() } }

    @Test fun overlayPermissionOnlyReadForGlobalMetricsAndOnActualResume() {
        val global = androidx.compose.runtime.mutableStateOf(false)
        var queries = 0
        var granted = false
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            val activity = host!!.get()
            activity.setPickerContent {
                val allowed = metricOverlayAccess(activity, global.value) { queries++; granted }
                BasicText(if (allowed) "granted" else "local")
            }
        }
        compose.waitForIdle()
        assertEquals(0, queries)
        compose.runOnIdle { global.value = true }
        compose.waitForIdle()
        assertEquals(1, queries)
        compose.runOnIdle {
            granted = true
            host!!.pause().resume()
        }
        compose.waitForIdle()
        compose.onNodeWithText("granted").assertExists()
        assertEquals(2, queries)
        compose.runOnIdle { global.value = false }
        compose.waitForIdle()
        compose.runOnIdle { host!!.pause().resume() }
        compose.waitForIdle()
        assertEquals(2, queries)
    }

    @Test fun confirmOnOpeningPowerDialogCancels() {
        val open = androidx.compose.runtime.mutableStateOf(true)
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                if (open.value) app.orchard.tv.ui.control.PowerConfirmation(
                    onDismiss = { open.value = false },
                    onOpenGuard = { error("Cancel must not open settings") },
                )
            }
        }
        val cancel = host!!.get().getString(android.R.string.cancel)
        val focused = isFocused() and hasAnyAncestor(isDialog())
        compose.onNode(focused and hasAnyDescendant(hasText(cancel)), useUnmergedTree = true)
            .performKeyInput { pressKey(androidx.compose.ui.input.key.Key.DirectionCenter) }
        compose.onNode(isDialog()).assertDoesNotExist()
        assertTrue(DiagLog.recent(30).any { "settings_dialog_focus" in it && "restored=true" in it })
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun settingsSidebarDrawsOnlyTheFocusedRowWhileSelectionChanges() {
        assertSidebarRail(R.string.cx_display, R.string.settings_category_clock) {
            SettingsSidebar(0, remember { FocusRequester() }, remember { FocusRequester() },
                onSelect = {})
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun wallpaperSidebarDrawsOnlyTheFocusedRowWhileSelectionChanges() {
        assertSidebarRail(R.string.category_static, R.string.land_builtin) {
            WallpaperCategorySidebar(0, true, remember { FocusRequester() }, onSelect = {})
        }
    }

    @Test fun wallpaperSidebarReachesGiftsAndStopsWithoutWrapping() {
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                val selected = remember { mutableIntStateOf(0) }
                Row {
                    WallpaperCategorySidebar(selected.intValue, true, remember { FocusRequester() }) { selected.intValue = it }
                    Pressable(onClick = {}, modifier = Modifier.align(Alignment.Bottom)) {
                        BasicText("Other content")
                    }
                }
            }
        }
        compose.waitForIdle()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        val context = host!!.get()
        compose.onNodeWithText(context.getString(R.string.phone_upload_media)).assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNodeWithText(context.getString(R.string.holiday_gifts)).assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNodeWithText(context.getString(R.string.holiday_gifts)).assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_UP)
        compose.onNodeWithText(context.getString(R.string.phone_upload_media)).assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_UP)
        compose.onNodeWithText(context.getString(R.string.category_saver)).assertIsFocused()
    }

    @Test fun rightFromScreensaverSidebarStartsAtTheType() {
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                val type = remember { FocusRequester() }
                Row {
                    WallpaperCategorySidebar(2, true, remember { FocusRequester() }, saverTypeFocus = type, onSelect = {})
                    Column {
                        Pressable(onClick = {}, focusRequester = type) { BasicText("Screensaver type") }
                        Pressable(onClick = {}) { BasicText("Low brightness") }
                        Pressable(onClick = {}) { BasicText("Start time") }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText(host!!.get().getString(R.string.category_saver)).assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithText("Screensaver type").assertIsFocused()
    }

    @Test fun phoneCategoryOpensInlineAndRightEntersItsControl() {
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                val selected = remember { mutableIntStateOf(0) }
                val first = remember { FocusRequester() }
                Row {
                    SettingsSidebar(selected.intValue, first, remember { FocusRequester() }) {
                        selected.intValue = it
                    }
                    if (selected.intValue == 10) {
                        Pressable(onClick = {}, focusRequester = first) { BasicText("Phone link") }
                    }
                }
            }
        }
        compose.waitForIdle()
        val context = host!!.get()
        compose.onNodeWithText(context.getString(R.string.cx_display)).performTouchInput { click() }
        key(KeyEvent.KEYCODE_DPAD_UP)
        compose.onNodeWithText(context.getString(R.string.cx_phone)).assertIsFocused()
        compose.onNodeWithText("Phone link").assertExists()
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithText("Phone link").assertIsFocused()
    }

    @Test fun rightFromRemoteCategoryEntersFirstFocusStyle() {
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                val first = remember { FocusRequester() }
                val sidebar = remember { FocusRequester() }
                Row {
                    SettingsSidebar(4, first, sidebar, onSelect = {})
                    Column(Modifier.width(384.dp)) {
                        Choices(R.string.st_focus_style, null, {}, listOf(0 to R.string.st_focus_standard, 1 to R.string.st_focus_high, 2 to R.string.focus_liquid_slide, 3 to R.string.focus_magic), 0, {}, firstFocusRequester = first, firstBackFocusRequester = sidebar)
                        Choices(R.string.st_sounds, null, {}, listOf(0 to R.string.st_sounds_tv, 1 to R.string.sound_crystal), 0, {})
                    }
                }
            }
        }
        compose.waitForIdle()
        val context = host!!.get()
        compose.onNodeWithText(context.getString(R.string.look_remote)).performTouchInput { click() }
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNode(isFocused() and hasAnyDescendant(hasText(context.getString(R.string.st_focus_standard))), useUnmergedTree = true).assertExists()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNode(isFocused() and hasAnyDescendant(hasText(context.getString(R.string.st_sounds_tv))), useUnmergedTree = true).assertExists()
        key(KeyEvent.KEYCODE_DPAD_UP)
        compose.onNode(isFocused() and hasAnyDescendant(hasText(context.getString(R.string.st_focus_standard))), useUnmergedTree = true).assertExists()
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        compose.onNode(isFocused() and hasAnyDescendant(hasText(context.getString(R.string.look_remote))), useUnmergedTree = true).assertExists()
    }

    @Test fun leftFromAppearanceChoiceReturnsToSidebar() {
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                val remoteFirst = remember { FocusRequester() }
                val sidebar = remember { FocusRequester() }
                Row {
                    SettingsSidebar(0, remoteFirst, sidebar, onSelect = {})
                    Column(Modifier.width(384.dp)) {
                        CompositionLocalProvider(LocalSettingsSidebarFocus provides sidebar) {
                            Choices(R.string.clock_text_color, null, {}, listOf(0 to "White", 1 to "Black"), 0, {}, firstFocusRequester = remoteFirst)
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val appearance = host!!.get().getString(R.string.cx_display)
        compose.onNodeWithText(appearance).performTouchInput { click() }
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNode(isFocused() and hasAnyDescendant(hasText("White")), useUnmergedTree = true).assertExists()
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        compose.onNode(isFocused() and hasAnyDescendant(hasText(appearance)), useUnmergedTree = true).assertExists()
    }

    @Test fun materialPreviewShowsOnHomeRestoresFocusAndRequiresExplicitCommit() {
        val selected = androidx.compose.runtime.mutableStateOf(ClockMaterial.Glass)
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                Column(Modifier.width(420.dp)) {
                    Choices(R.string.clock_material, null, null, ClockMaterial.entries.map { it to it.label },
                        selected.value, { selected.value = it }, homePreview = { option, move, apply, back ->
                            ClockMaterialPanel(option, move, apply, back)
                        })
                }
            }
        }
        compose.waitForIdle()
        val context = host!!.get()
        val glass = context.getString(R.string.clock_material_glass)
        val frosted = context.getString(R.string.clock_material_frosted)
        compose.onNodeWithText(glass).performTouchInput { click() }
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithText(context.getString(R.string.clock_frosted_hint)).assertExists()
        assertEquals(ClockMaterial.Glass, selected.value)
        key(KeyEvent.KEYCODE_BACK)
        compose.onNode(isFocused() and hasAnyDescendant(hasText(glass)), useUnmergedTree = true).assertExists()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNodeWithText(frosted).performTouchInput { click() }
        assertEquals(ClockMaterial.Glass, selected.value)
        compose.onNodeWithText(context.getString(R.string.clock_finish_apply)).performTouchInput { click() }
        compose.onNode(isFocused() and hasAnyDescendant(hasText(frosted)), useUnmergedTree = true).assertExists()
        assertEquals(ClockMaterial.Frosted, selected.value)
    }

    @Test fun pickerSkipsUnavailableValueAndReturnsToItsRow() {
        val options = listOf(0 to "First", 1 to "Unavailable", 2 to "Second")
        var selected = 0
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                val remoteFirst = remember { FocusRequester() }
                val sidebar = remember { FocusRequester() }
                Row {
                    SettingsSidebar(0, remoteFirst, sidebar, onSelect = {})
                    Column(Modifier.width(330.dp)) {
                        CompositionLocalProvider(LocalSettingsSidebarFocus provides sidebar) {
                            Choices(R.string.st_sounds, null, {}, options, 0, { selected = it }, available = { it != 1 })
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        val category = host!!.get().getString(R.string.cx_display)
        fun assertFocus(text: String) {
            compose.onNode(isFocused() and hasAnyDescendant(hasText(text)), useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithText("First").performTouchInput { click() }
        pickerOption("Unavailable").assertIsNotEnabled()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(2, selected)
        assertFocus("First")
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        assertFocus(category)
    }

    @Test fun longPickerClosesBackToTheSameCategory() {
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                val sidebar = remember { FocusRequester() }
                val first = remember { FocusRequester() }
                Row {
                    SettingsSidebar(0, first, sidebar, onSelect = {})
                    Column(Modifier.width(210.dp)) {
                        CompositionLocalProvider(LocalSettingsSidebarFocus provides sidebar) {
                            Choices(R.string.st_sounds, null, {}, (0..12).map { it to "Choice $it" }, 0, { error("Back must not choose an option") })
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Choice 0").performTouchInput { click() }
        pickerOption("Choice 12").assertIsNotDisplayed()
        repeat(12) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        pickerOption("Choice 12").assertIsDisplayed()
        key(KeyEvent.KEYCODE_BACK)
        compose.onNode(isDialog()).assertDoesNotExist()
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        val label = host!!.get().getString(R.string.cx_display)
        compose.onNode(isFocused() and hasAnyDescendant(hasText(label)), useUnmergedTree = true).assertExists()
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun legacyIslandPreferenceDoesNotRestorePositionPicker() {
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.windowFocusChanged(true)
            val activity = host!!.get()
            activity.getSharedPreferences("desktop_island", 0).edit().putString("position", "top_right").commit()
            val prefs = IslandPreferences(activity)
            prefs.change { it.copy(enabled = true, music = false) }
            activity.setPickerContent {
                val master = androidx.compose.runtime.remember { androidx.compose.ui.focus.FocusRequester() }
                IslandSettings(prefs, { emptyList() }, master) { }
            }
        }
        val activity = host!!.get()
        compose.runOnIdle { host!!.windowFocusChanged(false) }
        compose.onNodeWithText(activity.getString(R.string.island_position)).assertDoesNotExist()
        compose.onNodeWithText(activity.getString(R.string.island_enabled)).assertExists()
        assertEquals(IslandPosition.Status, IslandPosition.forClock(3))
        assertNull(ShadowDialog.getLatestDialog())
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun pickerHighlightsAndSelectsWithoutWindowOrChildFocus() {
        val choices = mutableListOf<Int>()
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.windowFocusChanged(true)
            host!!.get().setPickerContent {
                Choices(R.string.st_effects, null, {}, listOf(0 to "First", 1 to "Saved", 2 to "Next"),
                    1, { choices.add(it) })
            }
        }
        val activity = host!!.get()
        fun loseWindowFocus() = compose.runOnIdle {
            host!!.windowFocusChanged(false)
            val decor = activity.window.decorView as ViewGroup
            decor.isFocusableInTouchMode = true
            decor.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
            assertTrue(decor.requestFocus() && decor.isFocused)
            assertFalse(activity.hasWindowFocus())
        }

        loseWindowFocus()
        compose.onNodeWithText("Saved").performClick()
        assertNull(ShadowDialog.getLatestDialog())
        val startedAt = SystemClock.uptimeMillis()
        compose.runOnIdle {
            activity.dispatchKeyEvent(KeyEvent(startedAt, startedAt, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        }
        loseWindowFocus()
        compose.runOnIdle {
            activity.dispatchKeyEvent(KeyEvent(startedAt, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        }
        compose.onAllNodes(isFocused(), useUnmergedTree = true).assertCountEquals(0)
        assertPickerBlue(pickerOption("Saved"))
        val unhighlighted = railPixel(pickerOption("Next"))
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        assertPickerBlue(pickerOption("Next"))
        assertSameSurface(unhighlighted, railPixel(pickerOption("Saved")))
        pickerOption("Saved").assertIsSelected()
        pickerOption("Next").assertIsNotSelected()
        assertEquals(emptyList<Int>(), choices)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(listOf(2), choices)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun alternateRemoteKeysMoveTheHighlightAndConfirmOnce() {
        var choice = 0
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                Choices(R.string.st_effects, null, {}, listOf(0 to "First", 1 to "Second"), 0, { choice = it })
            }
        }
        compose.onNodeWithText("First").performClick()
        key(KeyEvent.KEYCODE_NAVIGATE_NEXT)
        assertPickerBlue(pickerOption("Second"))
        key(KeyEvent.KEYCODE_NAVIGATE_PREVIOUS)
        assertPickerBlue(pickerOption("First"))
        key(KeyEvent.KEYCODE_NAVIGATE_NEXT)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(1, choice)
    }

    @Test fun pickerInsideRemoteDialogReusesItsWindowAndPlaysSounds() {
        var choice = 0
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            val activity = host!!.get()
            AerialSettings.init(activity)
            AerialSettings.chooseUiSounds(UiSounds.Crystal)
            Sounds.init(activity)
            activity.setPickerContent {
                RemoteDialog(onDismissRequest = { error("Back must close only the picker") },
                    properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
                    Box(Modifier.fillMaxSize()) {
                        Choices(R.string.st_effects, null, {}, listOf(0 to "Balanced", 1 to "Smooth"), 0, { choice = it })
                    }
                }
            }
        }
        try {
            val pool = shadowOf(ReflectionHelpers.getStaticField<SoundPool>(Sounds::class.java, "pool"))
            for (sample in listOf(R.raw.ui_move, R.raw.ui_select, R.raw.ui_back)) pool.notifyResourceLoaded(sample, true)
            compose.waitForIdle()
            val window = ShadowDialog.getLatestDialog().window
            fun open() {
                compose.onNodeWithText("Balanced").performTouchInput { click() }
                pickerOption("Smooth").assertExists()
                assertSame(window, ShadowDialog.getLatestDialog().window)
            }
            fun press(code: Int) = compose.runOnUiThread {
                val callback = checkNotNull(ShadowDialog.getLatestDialog().window?.callback)
                val now = SystemClock.uptimeMillis()
                callback.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
                callback.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
            }

            open()
            pool.clearPlayed()
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            pickerOption("Smooth").assertIsNotFocused()
            assertEquals(1, pool.getResourcePlaybacks(R.raw.ui_move).size)
            press(KeyEvent.KEYCODE_DPAD_CENTER)
            pickerOption("Smooth").assertDoesNotExist()
            assertEquals(1, choice)
            assertEquals(1, pool.getResourcePlaybacks(R.raw.ui_select).size)

            open()
            press(KeyEvent.KEYCODE_BACK)
            pickerOption("Smooth").assertDoesNotExist()
            compose.onNode(isDialog()).assertExists()
            assertEquals(1, pool.getResourcePlaybacks(R.raw.ui_back).size)
        } finally {
            compose.runOnUiThread { AerialSettings.chooseUiSounds(UiSounds.Off) }
        }
    }

    private fun assertSidebarRail(selected: Int, next: Int, sidebar: @Composable () -> Unit) {
        compose.runOnUiThread {
            host = Robolectric.buildActivity(SettingsPickerTestActivity::class.java).setup()
            host!!.get().setPickerContent {
                Row {
                    sidebar()
                    Pressable(onClick = {}) { BasicText("Right panel") }
                }
            }
        }
        compose.waitForIdle()
        val activity = host!!.get()
        val selectedRow = compose.onNodeWithText(activity.getString(selected))
        val nextRow = compose.onNodeWithText(activity.getString(next))
        selectedRow.performTouchInput { click() }
        selectedRow.assertIsFocused()
        // A translucent diagonal gradient can have different colors even on
        // neighbouring rows. Compare the exact same coordinates before and after.
        val beforeFocus = railPixel(nextRow, 9)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        nextRow.assertIsFocused()

        val resting = railPixel(selectedRow, 9)
        val focus = railPixel(nextRow, 9)
        assertFocusBand(nextRow, 9, focus)
        assertTrue(resting != focus)

        compose.onNodeWithText("Right panel").performTouchInput { click() }.assertIsFocused()
        val marked = railPixel(selectedRow, 9)
        // The remembered category is a translucent wash over the rail, never
        // another saturated focus. The unmarked row returns to its former ink.
        assertTrue(marked != focus && marked != resting)
        assertTrue(Color.blue(marked) > Color.red(marked))
        assertEquals(beforeFocus, railPixel(nextRow, 9))
    }

    private fun pickerOption(text: String) = compose.onNode(hasText(text) and hasAnyAncestor(isDialog()))

    // A frosted list varies a little with height. Even the nearest highlight
    // colors are far outside this tolerance.
    private fun assertSameSurface(expected: Int, actual: Int, tolerance: Int = 10) {
        for (shift in listOf(0, 8, 16, 24)) {
            val delta = ((expected ushr shift) and 255) - ((actual ushr shift) and 255)
            assertTrue("surface " + expected.toUInt().toString(16) + " vs " + actual.toUInt().toString(16),
                kotlin.math.abs(delta) <= tolerance)
        }
    }

    private fun assertPickerBlue(row: SemanticsNodeInteraction) = assertFocusBand(row, 2, railPixel(row, 2))

    private fun assertFocusBand(row: SemanticsNodeInteraction, inset: Int, left: Int) {
        val width = row.fetchSemanticsNode().boundsInRoot.width.toInt()
        val right = railPixel(row, width - 1 - inset)
        if (left == HaloSettingsMaterial.railFocus) {
            assertEquals(HaloSettingsMaterial.railFocus, right)
        } else {
            // Compare the two ends, excluding text, icons and the check.
            assertSameSurface(HaloSettingsMaterial.blueStart, left, 3)
            assertSameSurface(HaloSettingsMaterial.blueEnd, right, 3)
        }
    }

    private fun railPixel(row: SemanticsNodeInteraction, inset: Int = 2): Int {
        val bounds = row.fetchSemanticsNode().boundsInRoot
        return compose.runOnIdle {
            val content = host!!.get().findViewById<View>(android.R.id.content)
            val bitmap = Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888)
            try {
                content.draw(Canvas(bitmap))
                bitmap.getPixel(bounds.left.toInt() + inset, bounds.center.y.toInt())
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun key(code: Int) = compose.runOnUiThread {
        val now = SystemClock.uptimeMillis()
        host!!.get().dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        host!!.get().dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
    }
}
