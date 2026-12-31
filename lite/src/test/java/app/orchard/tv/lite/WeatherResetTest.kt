package app.orchard.tv.lite

import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class WeatherResetTest {
    @Test fun failuresUseSpecificLocalMessagesWithoutExposingTheEndpoint() {
        assertEquals(R.string.forecast_tls, Weather.failureFor(java.io.IOException(javax.net.ssl.SSLException("certificate"))))
        assertEquals(R.string.forecast_timeout, Weather.failureFor(java.net.SocketTimeoutException()))
        assertEquals(R.string.forecast_network, Weather.failureFor(java.net.UnknownHostException()))
        assertEquals(R.string.forecast_service, Weather.failureFor(ForecastRequest.Status(503)))
    }

    @Before fun coldWeatherCache() {
        // These tests share the process singleton, but seed different persisted forecasts.
        Weather::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(null, null)
        Weather::class.java.getDeclaredField("now").apply { isAccessible = true }.set(null, null)
    }

    @Test fun phoneAutomaticLocationImmediatelyClearsTheOldCityAndReading() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("weather", 0)
        prefs.edit().putString("place", "A").putBoolean("chosen", true)
            .putFloat("lat", 23f).putFloat("lon", 114f)
            .putString("kind", "Clear").putLong("fetched_at", System.currentTimeMillis()).apply()
        Weather.init(context)
        assertNotNull(Weather.now)
        Weather.useNetworkLocation()
        assertNull(Weather.place)
        assertNull(Weather.now)
        assertFalse(Weather.chosen)
        assertFalse(prefs.contains("fetched_at"))
    }

    @Test fun allMagicWallpapersFollowTheSwitchEvenWhenClockWeatherIsOff() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("weather", 0).edit()
            .putString("kind", "Rain").putLong("fetched_at", System.currentTimeMillis()).apply()
        Weather.init(context)
        assertEquals(Weather.Kind.Rain, Weather.now?.kind)
        LiteSettings.init(context)
        LiteSettings.chooseShowWeather(false)
        LiteSettings.chooseBuiltinWeather(true)
        val choices = Landscapes.entries(lite = true) + Landscapes.FOLLOW + FamilyAlbum.ID
        choices.forEach { id -> assertEquals(id, MagicSky.Rain, Wallpapers.sky(id)) }
        assertNull(Wallpapers.sky("photo:snapshot"))
        LiteSettings.chooseBuiltinWeather(false)
        choices.forEach { id -> assertNull(id, Wallpapers.sky(id)) }
        LiteSettings.chooseShowWeather(true)
        choices.forEach { id -> assertNull(id, Wallpapers.sky(id)) }
    }
}
