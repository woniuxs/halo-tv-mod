package app.orchard.tv.settings

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.After
import org.robolectric.util.ReflectionHelpers
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class Release311DefaultsTest {
    @Before fun before() {
        ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
        RuntimeEnvironment.getApplication().getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @After fun after() {
        ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
        RuntimeEnvironment.getApplication().getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @Test fun saverLabelsAreIndependentAndRetiredCleanupIsDiscarded() {
        val context = RuntimeEnvironment.getApplication()
        AerialSettings.init(context)
        assertTrue(AerialSettings.screensaverClock)
        assertTrue(AerialSettings.screensaverCaption)
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("auto_clean_idle", true).commit()
        for (clock in listOf(false, true)) for (caption in listOf(false, true)) {
            AerialSettings.chooseScreensaverClock(clock)
            AerialSettings.chooseScreensaverCaption(caption)
            ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
            AerialSettings.init(context)
            assertEquals(clock, AerialSettings.screensaverClock)
            assertEquals(caption, AerialSettings.screensaverCaption)
            assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).contains("auto_clean_idle"))
        }
    }

    @Test fun freshInstallDefaultsMatchReleaseAndDoNotPersistOverUserChoices() {
        val context = RuntimeEnvironment.getApplication()
        AerialSettings.init(context)
        assertEquals(1, AerialSettings.settingsIconVisibility)
        assertTrue(AerialSettings.showLunarDate)
        assertEquals(FocusStyle.Magic, AerialSettings.focusStyle)
        assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).contains("auto_clean_idle"))
        assertEquals(UiSounds.Crystal, AerialSettings.uiSounds)
        assertEquals(1, AerialSettings.clockSizeMode)
        assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).contains("settings_icon_visibility"))
    }
    @Test fun explicitChoicesAndLegacyDisabledSoundSurviveUpgrade() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putInt("settings_icon_visibility", 0).putBoolean("show_lunar_date", false)
            .putString("focus_style", "liquid_slide").putBoolean("auto_clean_idle", true)
            .putBoolean("ui_sounds", false).commit()
        AerialSettings.init(context)
        assertEquals(0, AerialSettings.settingsIconVisibility)
        assertFalse(AerialSettings.showLunarDate)
        assertEquals(FocusStyle.Magic, AerialSettings.focusStyle)
        assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).contains("auto_clean_idle"))
        assertEquals(UiSounds.Off, AerialSettings.uiSounds)
    }
    @Test fun nativeSoundIsRestoredAndRetiredSoundsResolveToPop() {
        assertEquals(UiSounds.Tv, UiSounds.of("tv"))
        assertEquals(UiSounds.Crystal, UiSounds.of("bell"))
        assertEquals(UiSounds.Crystal, UiSounds.of("wood"))
    }

    @Test fun explicitTwoRowsSurviveRestartAndPreviewStillWorks() {
        val context = RuntimeEnvironment.getApplication()
        AerialSettings.init(context)
        for (mode in listOf(2, 1, 2, 0)) {
            AerialSettings.chooseHomeLayout(mode)
            ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
            AerialSettings.init(context)
            assertEquals(mode, AerialSettings.homeLayout)
            assertEquals(mode != 2, AerialSettings.oneRowHome)
            assertEquals(mode == 1, AerialSettings.peekNextRow)
        }
    }

    @Test fun savedDualRowMigratesToPreviewWithoutDiscardingSavedPreferences() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("one_row_home", false).putInt("home_columns", 6).commit()
        repeat(3) {
            ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
            AerialSettings.init(context)
            assertTrue(AerialSettings.oneRowHome)
            assertTrue(AerialSettings.peekNextRow)
            assertEquals(6, AerialSettings.homeColumns)
            assertFalse(prefs.getBoolean("one_row_home", true))
        }
    }

    @Test fun explicitUpgradePreferencesSurvivePresetRemoval() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("flip_clock_24_hour", false).putInt("icon_shape", 2)
            .putBoolean("show_home_greeting", false).putInt("clock_position", 3)
            .putBoolean("wallpaper_always_moves", false).putString("focus_style", "standard")
            .putInt("icon_shape", 1).putInt("app_name_style", 1)
            .putInt("home_columns", 7).putString("unrelated_setting", "preserved").commit()
        fun reload() {
            ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
            AerialSettings.init(ctx)
        }
        reload()
        assertEquals(1, AerialSettings.iconShape)
        assertTrue(AerialSettings.showAllNames)
        reload()
        assertEquals(7, AerialSettings.homeColumns)
        assertEquals(7, prefs.getInt("home_columns", 0))
        assertEquals("preserved", prefs.getString("unrelated_setting", ""))
        assertFalse(AerialSettings.flipFollows)
        assertFalse(AerialSettings.flipClock24Hour)
        AerialSettings.followDesktopClock()
        reload()
        assertTrue(AerialSettings.flipFollows)
        assertFalse(AerialSettings.smartPlayback)
        assertFalse(AerialSettings.wallpaperAlwaysMoves)
        AerialSettings.chooseSmartVideo()
        reload()
        assertTrue(AerialSettings.smartPlayback)
        assertTrue(AerialSettings.wallpaperAlwaysMoves)
    }
}
