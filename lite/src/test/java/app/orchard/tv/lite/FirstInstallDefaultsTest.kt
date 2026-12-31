package app.orchard.tv.lite

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FirstInstallDefaultsTest {
    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val wall = app.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
    private fun start(update: Long = 1000L) {
        shadowOf(app.packageManager).installPackage(app.packageManager.getPackageInfo(app.packageName, 0).apply {
            firstInstallTime = 1000L
            lastUpdateTime = update
        })
        FirstInstallDefaults.seed(app, lite = true)
    }

    @Test fun freshInstall() {
        start()
        assertEquals(listOf(DesktopShortcut.Clean, DesktopShortcut.Wallpaper, DesktopShortcut.PhoneSettings),
            DesktopShortcut.decode(prefs.getString("desktop_shortcuts", null)))
        assertFalse(prefs.contains("auto_clean_idle"))
        assertEquals(10, prefs.getInt("screensaver_minutes", -1))
        assertFalse(wall.contains("online_video_enabled"))
        assertEquals("land:blocks", wall.getString("selected", null))
        assertEquals(UiSounds.Bounce.key, prefs.getString("ui_sounds_kind", null))
        assertEquals(FocusStyle.Magic.key, prefs.getString("focus_style", null))
        val family = FamilyDesktop.read(app.getSharedPreferences("restricted", Context.MODE_PRIVATE))
        assertTrue(family.pets && family.followApp)
        assertFalse(prefs.contains("magic_weather"))
        assertEquals("24", prefs.getString("clock_hours", null))
        assertEquals("magic", prefs.getString("focus_style", null))
    }

    @Test fun updateWithImplicitDefaults() {
        start(2000L)
        assertFalse(prefs.contains("auto_clean_idle"))
        assertFalse(prefs.contains("desktop_shortcuts"))
        assertFalse(prefs.contains("screensaver_minutes"))
        assertEquals("magic:still", wall.getString("selected", null))
        assertFalse(prefs.contains("magic_weather"))
    }

    @Test fun upgradeChangesOnlyMagicOnce() {
        prefs.edit().putInt("screensaver_minutes", 45).putString("desktop_shortcuts", "clean").apply()
        wall.edit().putString("selected", "grad:hills_dawn").putString("screensaver", "clock").apply()
        start(2000L)
        assertEquals("magic:still", wall.getString("selected", null))
        assertFalse(prefs.contains("magic_weather"))
        assertEquals(45, prefs.getInt("screensaver_minutes", 0))
        assertEquals("clean", prefs.getString("desktop_shortcuts", null))
        assertEquals("clock", wall.getString("screensaver", null))
        wall.edit().putString("selected", "auto").apply()
        prefs.edit().putBoolean("magic_weather", false).apply()
        start(3000L)
        assertEquals("auto", wall.getString("selected", null))
        assertFalse(prefs.getBoolean("magic_weather", true))
    }

    @Test fun laterLaunchKeepsChanges() {
        start()
        prefs.edit().putString("desktop_shortcuts", "").putBoolean("auto_clean_idle", true)
            .putInt("screensaver_minutes", 0).apply()
        wall.edit().putString("selected", "auto").apply()
        start()
        assertEquals("", prefs.getString("desktop_shortcuts", null))
        assertTrue(prefs.getBoolean("auto_clean_idle", false))
        assertEquals(0, prefs.getInt("screensaver_minutes", -1))
        assertEquals("auto", wall.getString("selected", null))
    }

    @Test fun focusMigrationRunsOnceAndNeverResetsTheOtherSettings() {
        for (old in listOf("classic_glass_slide","standard","liquid_slide","high_contrast")) {
            prefs.edit().clear().putString("focus_style",old).putString("ui_sounds_kind","off")
                .putInt("icon_shape",2).putBoolean("builtin_weather",false).apply()
            wall.edit().putBoolean("magic_defaults_5_0",true).putString("selected","photo:mine").apply()
            val family = app.getSharedPreferences("restricted",Context.MODE_PRIVATE)
            family.edit().putBoolean("elders_follow_app",false).putBoolean("elders_desktop_locked",true).apply()
            start(2000L)
            assertEquals("magic",prefs.getString("focus_style",null))
            prefs.edit().putString("focus_style","liquid_slide").apply()
            start(3000L)
            assertEquals("liquid_slide",prefs.getString("focus_style",null))
            assertEquals("off",prefs.getString("ui_sounds_kind",null))
            assertEquals(2,prefs.getInt("icon_shape",0))
            assertFalse(prefs.getBoolean("builtin_weather",true))
            assertEquals("photo:mine",wall.getString("selected",null))
            assertFalse(FamilyDesktop.read(family).followApp)
            assertTrue(FamilyDesktop.read(family).locked)
        }
    }

    @Test fun newFamilyDesktopOnUpgradeDefaultsToPetsButExistingProfilesStayIntact() {
        val family = app.getSharedPreferences("restricted",Context.MODE_PRIVATE)
        family.edit().putString("allowed_kids","").apply()
        start(2000L)
        assertTrue(FamilyDesktop.read(family).pets)
        prefs.edit().clear().apply()
        family.edit().clear().putString("allowed_kids","app.demo").apply()
        start(2000L)
        assertFalse(FamilyDesktop.read(family).pets)
        assertEquals("app.demo",family.getString("allowed_kids",null))
    }

    @Test fun removedMeditationMapsOnlyItsOwnSelection() {
        wall.edit().putBoolean("magic_defaults_5_0",true).putString("selected","land:zen").apply()
        start(2000L)
        assertEquals("land:letter",wall.getString("selected",null))
        wall.edit().putString("selected","land:fire").apply()
        start(3000L)
        assertEquals("land:fire",wall.getString("selected",null))
    }
}
