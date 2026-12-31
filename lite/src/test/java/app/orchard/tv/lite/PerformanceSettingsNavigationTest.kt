package app.orchard.tv.lite

import android.content.Context
import android.view.KeyEvent
import android.view.ViewGroup
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PerformanceSettingsNavigationTest {
    @Test fun profileHasIndependentNavigationAndPersistentControls() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        fun initialize() {
            LiteSettings::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(LiteSettings, null)
            LiteSettings.init(context)
        }
        prefs.edit().clear().commit()
        Ui.init(context)
        initialize()
        val panel = Personalize(context, close = {}, hiddenCount = 0, onWallpaper = {}, onLayout = {},
            onHidden = {}, onHomeLock = {}, onBing = {}, onLocalPhotos = {}, onWeatherCity = {}, onSaverNow = {},
            onPin = {}, onKids = {})
        fun key(code: Int) {
            panel.onKey(KeyEvent(KeyEvent.ACTION_DOWN, code))
            panel.onKey(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        try {
            assertEquals(context.getString(R.string.cx_display), (panel.focused as MenuRow).text)
            key(KeyEvent.KEYCODE_DPAD_UP)
            assertEquals(context.getString(R.string.cx_phone), (panel.focused as MenuRow).text)
            key(KeyEvent.KEYCODE_DPAD_UP)
            assertEquals(context.getString(R.string.look_profile), (panel.focused as MenuRow).text)
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertEquals(context.getString(R.string.profile_greeting), panel.focused?.contentDescription)
            key(KeyEvent.KEYCODE_DPAD_LEFT)
            assertEquals(context.getString(R.string.look_profile), (panel.focused as MenuRow).text)

            LiteSettings.chooseShowHomeAvatar(false)
            assertTrue(LiteSettings.showHomeGreeting)
            LiteSettings.chooseShowHomeGreeting(false)
            LiteSettings.chooseCustomGreeting("Hello Lite")
            initialize()
            assertFalse(LiteSettings.showHomeAvatar)
            assertFalse(LiteSettings.showHomeGreeting)
            LiteSettings.chooseShowHomeGreeting(true)
            assertTrue(LiteSettings.useCustomGreeting)
            assertEquals("Hello Lite", LiteSettings.customGreeting)
        } finally {
            prefs.edit().clear().commit()
            initialize()
        }
    }

    @Test fun upFromContentReturnsToTheCurrentSidebarCategoryInBothPanels() {
        val context = RuntimeEnvironment.getApplication()
        Ui.init(context)
        LiteSettings.init(context)
        Wallpapers.init(context)
        val cases = listOf(
            Triple(7, R.string.cx_display, R.string.settings_category_clock),
            Triple(0, R.string.halo_lite_wallpaper, R.string.land_builtin),
        )
        for ((initialTab, currentLabel, nextLabel) in cases) {
            val panel = Personalize(context, close = {}, hiddenCount = 0, onWallpaper = {},
                onLayout = {}, onHidden = {}, onHomeLock = {}, onBing = {}, onLocalPhotos = {}, onWeatherCity = {},
                onSaverNow = {}, onPin = {}, initialTab = initialTab, onKids = {})
            fun key(code: Int) {
                panel.onKey(KeyEvent(KeyEvent.ACTION_DOWN, code))
                panel.onKey(KeyEvent(KeyEvent.ACTION_UP, code))
            }
            fun assertHighlight(label: Int) {
                val focused = panel.focused as MenuRow
                val sidebar = focused.parent as ViewGroup
                val entries = (0 until sidebar.childCount).map { sidebar.getChildAt(it) as MenuRow }
                assertEquals(context.getString(label), focused.text)
                assertTrue(entries.none { it.selectedLook })
                assertEquals(listOf(focused), entries.filter { it.focusedLook })
            }
            val category = panel.focused as MenuRow
            assertHighlight(currentLabel)
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertNotSame(category.parent, panel.focused?.parent)
            assertTrue(category.selectedLook)
            assertFalse(category.focusedLook)
            key(KeyEvent.KEYCODE_DPAD_UP)
            assertHighlight(currentLabel)
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            assertHighlight(nextLabel)
        }
    }

    @Test fun remoteCategoryHasNoEmptyPerformancePage() {
        val context = RuntimeEnvironment.getApplication()
        Ui.init(context)
        LiteSettings::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(LiteSettings, null)
        LiteSettings.init(context)
        run {
            val panel = Personalize(context, close = {}, hiddenCount = 0, onWallpaper = {}, onLayout = {}, onHidden = {}, onHomeLock = {}, onBing = {}, onLocalPhotos = {}, onWeatherCity = {}, onSaverNow = {}, onPin = {}, onKids = {})
            fun key(code: Int) { panel.onKey(KeyEvent(KeyEvent.ACTION_DOWN, code)) }
            assertEquals(context.getString(R.string.cx_display), (panel.focused as MenuRow).text)
            repeat(3) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
            assertEquals(context.getString(R.string.look_remote), (panel.focused as MenuRow).text)
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertEquals(1, SettingsGroups.labels(4, true).size)
            key(KeyEvent.KEYCODE_DPAD_LEFT)
            assertEquals(context.getString(R.string.look_remote), (panel.focused as MenuRow).text)
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            assertEquals(context.getString(R.string.cx_family), (panel.focused as MenuRow).text)
        }
    }
}
