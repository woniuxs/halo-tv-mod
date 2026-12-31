package app.orchard.tv.settings

import android.content.Context
import app.orchard.tv.weather.WeatherDisplay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WeatherDisplayTest {
    @Before @After fun resetPreferences() {
        resetInitialization()
        RuntimeEnvironment.getApplication().getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
            .edit().clear().commit()
        RuntimeEnvironment.getApplication().getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test fun builtinWeatherDefaultsOnAndRespectsAnOptOutWithoutChangingTheWidget() {
        val context = RuntimeEnvironment.getApplication()
        AerialSettings.init(context)
        assertTrue(AerialSettings.builtinWeather)
        AerialSettings.chooseWeatherDisplay(WeatherDisplay.Off)
        AerialSettings.chooseBuiltinWeather(false)
        assertFalse(AerialSettings.builtinWeather)
        AerialSettings.chooseBuiltinWeather(true)
        resetInitialization()
        AerialSettings.init(context)
        assertTrue(AerialSettings.builtinWeather)
        assertFalse(AerialSettings.showWeather)
        AerialSettings.chooseBuiltinWeather(false)
        resetInitialization()
        AerialSettings.init(context)
        assertFalse(AerialSettings.builtinWeather)
    }

    @Test fun oldCompactSettingBecomesOneChoiceAndKeepsUsingCompatiblePreferences() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("show_weather", true).putBoolean("simple_weather", true).commit()
        AerialSettings.init(context)
        assertEquals(WeatherDisplay.Simple, AerialSettings.weatherDisplay)

        AerialSettings.chooseWeatherDisplay(WeatherDisplay.Off)
        assertEquals(WeatherDisplay.Off, AerialSettings.weatherDisplay)
        assertFalse(prefs.getBoolean("show_weather", true))
        assertTrue(prefs.getBoolean("simple_weather", false))
        resetInitialization()
        AerialSettings.init(context)
        assertEquals(WeatherDisplay.Off, AerialSettings.weatherDisplay)

        AerialSettings.chooseWeatherDisplay(WeatherDisplay.Detailed)
        assertEquals(WeatherDisplay.Detailed, AerialSettings.weatherDisplay)
        assertTrue(prefs.getBoolean("show_weather", false))
        assertFalse(prefs.getBoolean("simple_weather", true))
    }

    private fun resetInitialization() {
        ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
    }
}
