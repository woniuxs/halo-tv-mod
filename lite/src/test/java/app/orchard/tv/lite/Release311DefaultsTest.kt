package app.orchard.tv.lite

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
        ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
        RuntimeEnvironment.getApplication().getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @After fun after() {
        ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
        RuntimeEnvironment.getApplication().getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @Test fun saverLabelsAreIndependentAndRetiredCleanupIsDiscarded() {
        val context = RuntimeEnvironment.getApplication()
        LiteSettings.init(context)
        assertTrue(LiteSettings.screensaverClock)
        assertTrue(LiteSettings.screensaverCaption)
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("auto_clean_idle", true).commit()
        for (clock in listOf(false, true)) for (caption in listOf(false, true)) {
            LiteSettings.chooseScreensaverClock(clock)
            LiteSettings.chooseScreensaverCaption(caption)
            ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
            LiteSettings.init(context)
            assertEquals(clock, LiteSettings.screensaverClock)
            assertEquals(caption, LiteSettings.screensaverCaption)
            assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).contains("auto_clean_idle"))
        }
    }

    @Test fun freshInstallDefaultsMatchReleaseAndDoNotPersistOverUserChoices() {
        val context = RuntimeEnvironment.getApplication()
        LiteSettings.init(context)
        assertEquals(1, LiteSettings.settingsIconVisibility)
        assertTrue(LiteSettings.showLunarDate)
        assertEquals(FocusStyle.Magic, LiteSettings.focusStyle)
        assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).contains("auto_clean_idle"))
        assertEquals(UiSounds.Crystal, LiteSettings.uiSounds)
        assertEquals(1, LiteSettings.clockSizeMode)
        assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).contains("settings_icon_visibility"))
    }
    @Test fun upgradeKeepsFrostOffAndClearAcrossRestarts() {
        val context = RuntimeEnvironment.getApplication()
        val store = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        for (on in listOf(false, true)) {
            store.edit().clear().putBoolean("home_plate", on).commit()
            ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
            LiteSettings.init(context)
            assertEquals(if (on) 0 else 2, LiteSettings.plateStyle)
            LiteSettings.choosePlateStyle(1)
            LiteSettings.choosePlateStyle(3)
            ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
            LiteSettings.init(context)
            assertEquals(1, LiteSettings.plateStyle)
            assertTrue(LiteSettings.homePlate)
        }
    }

    @Test fun explicitChoicesAndLegacyDisabledSoundSurviveUpgrade() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putInt("settings_icon_visibility", 0).putBoolean("show_lunar_date", false)
            .putString("focus_style", "standard").putBoolean("auto_clean_idle", true)
            .putBoolean("ui_sounds", false).commit()
        LiteSettings.init(context)
        assertEquals(0, LiteSettings.settingsIconVisibility)
        assertFalse(LiteSettings.showLunarDate)
        assertEquals(FocusStyle.Magic, LiteSettings.focusStyle)
        assertFalse(context.getSharedPreferences("settings", Context.MODE_PRIVATE).contains("auto_clean_idle"))
        assertEquals(UiSounds.Off, LiteSettings.uiSounds)
    }
    @Test fun eightSoundBanksRoundTripAndEachUsesFiveKeys() {
        val context = RuntimeEnvironment.getApplication()
        LiteSettings.init(context)
        val banks = UiSounds.entries.filter { it.hasMenuAndHome }
        assertEquals(8, banks.size)
        for (bank in banks) {
            LiteSettings.chooseUiSounds(bank)
            assertEquals(5, bank.samples.distinct().size)
            assertEquals(bank, UiSounds.of(context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getString("ui_sounds_kind", null)))
        }
    }
    @Test fun nativeSoundIsRestoredAndRetiredSoundsResolveToCrystal() {
        assertEquals(UiSounds.Tv, UiSounds.of("tv"))
        assertEquals(UiSounds.Crystal, UiSounds.of("bell"))
        assertEquals(UiSounds.Crystal, UiSounds.of("wood"))
    }

    @Test fun weatherDisplayKeepsLegacyVisibilityAndCompactPreferences() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("show_weather", false).putBoolean("simple_weather", true).commit()
        LiteSettings.init(context)
        assertEquals(WeatherDisplay.Off, LiteSettings.weatherDisplay)
        LiteSettings.chooseWeatherDisplay(WeatherDisplay.Simple)
        ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
        LiteSettings.init(context)
        assertEquals(WeatherDisplay.Simple, LiteSettings.weatherDisplay)
        LiteSettings.chooseWeatherDisplay(WeatherDisplay.Detailed)
        assertTrue(prefs.getBoolean("show_weather", false))
        assertFalse(prefs.getBoolean("simple_weather", true))
    }

    @Test fun explicitTwoRowsSurviveRestartAndPreviewStillWorks() {
        val context = RuntimeEnvironment.getApplication()
        LiteSettings.init(context)
        for (mode in listOf(2, 1, 2, 0)) {
            LiteSettings.chooseHomeLayout(mode)
            ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
            LiteSettings.init(context)
            assertEquals(mode, LiteSettings.homeLayout)
            assertEquals(mode != 2, LiteSettings.oneRowHome)
            assertEquals(mode == 1, LiteSettings.peekNextRow)
        }
    }

    @Test fun savedDualRowMigratesToPreviewWithoutDiscardingSavedPreferences() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("one_row_home", false).putInt("home_columns", 6).commit()
        repeat(3) {
            ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
            LiteSettings.init(context)
            assertTrue(LiteSettings.oneRowHome)
            assertTrue(LiteSettings.peekNextRow)
            assertEquals(6, LiteSettings.homeColumns)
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
            ReflectionHelpers.setStaticField(LiteSettings::class.java, "prefs", null)
            LiteSettings.init(ctx)
        }
        reload()
        assertEquals(1, LiteSettings.iconShape)
        assertTrue(LiteSettings.showAllNames)
        reload()
        assertEquals(7, LiteSettings.homeColumns)
        assertEquals(7, prefs.getInt("home_columns", 0))
        assertEquals("preserved", prefs.getString("unrelated_setting", ""))
        assertFalse(LiteSettings.flipFollows)
        assertFalse(LiteSettings.flipClock24Hour)
        LiteSettings.followDesktopClock()
        reload()
        assertTrue(LiteSettings.flipFollows)
    }
}
