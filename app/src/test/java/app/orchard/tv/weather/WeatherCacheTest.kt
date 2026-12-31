package app.orchard.tv.weather

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class WeatherCacheTest {
    private val prefs = RuntimeEnvironment.getApplication()
        .getSharedPreferences("weather", Context.MODE_PRIVATE)

    @Test fun anExpiredReadingRetiresOnTheNextTickEvenInsideTheRetryInterval() {
        prefs.edit().putLong("fetched_at", System.currentTimeMillis()).putString("kind", "Rain").commit()
        // Robolectric can reuse the singleton across tests but changes the application and its prefs.
        ReflectionHelpers.setStaticField(Weather::class.java, "started", false)
        try {
            Weather.init(RuntimeEnvironment.getApplication())
            assertEquals(WeatherKind.Rain, Weather.now?.kind)
            val last = android.os.SystemClock.elapsedRealtime().coerceAtLeast(1L)
            ReflectionHelpers.setStaticField(Weather::class.java, "lastAttempt", last)
            prefs.edit().putLong("fetched_at", System.currentTimeMillis() - 7_200_001L).commit()
            Weather.refreshIfStale()
            assertNull(Weather.now)
            assertTrue(Weather.diagnostics().contains("result=none"))
        } finally {
            ReflectionHelpers.setStaticField(Weather::class.java, "started", false)
            ReflectionHelpers.setStaticField(Weather::class.java, "lastAttempt", 0L)
        }
    }

    @Test fun relocationKeepsTheReadingOnlyAtItsOriginalCoordinates() {
        WeatherCache.storeLocatedCity(prefs, 23f, 114f, "A")
        prefs.edit().putLong("fetched_at", 100L).apply()
        WeatherCache.storeLocatedCity(prefs, 23f, 114f, "A")
        assertTrue(WeatherCache.fresh(prefs, 101L))
        WeatherCache.storeLocatedCity(prefs, 24f, 114f, "B")
        assertEquals("B", prefs.getString("place", null))
        assertFalse(WeatherCache.fresh(prefs, 101L))
    }

    @Test fun oldReadingsAndFutureTimestampsAfterClockCorrectionAreStale() {
        val midday = java.util.Calendar.getInstance().apply { set(2026, 0, 10, 12, 0, 0) }.timeInMillis
        prefs.edit().putLong("fetched_at", midday).apply()
        assertFalse(WeatherCache.fresh(prefs, midday - 1))
        assertTrue(WeatherCache.fresh(prefs, midday + 7_200_000L - 1))
        assertFalse(WeatherCache.fresh(prefs, midday + 7_200_000L))
    }

    @Test fun previousLocalDayExpiresEvenWhenLessThanTwoHoursOld() {
        val before = java.util.Calendar.getInstance().apply { set(2026, 0, 10, 23, 59, 0) }.timeInMillis
        prefs.edit().putLong("fetched_at", before).apply()
        assertFalse(WeatherCache.fresh(prefs, before + 120_000L))
    }

    @Test fun returningToAutomaticLocationCannotRestoreThePreviousCityAfterRestart() {
        WeatherCache.storeLocatedCity(prefs, 23f, 114f, "A")
        prefs.edit().putLong("fetched_at", 100L).putBoolean("chosen", true).apply()
        WeatherCache.resetToNetwork(prefs)
        assertFalse(prefs.getBoolean("chosen", true))
        assertNull(prefs.getString("place", null))
        assertFalse(prefs.contains("lat"))
        assertFalse(prefs.contains("lon"))
        assertFalse(prefs.contains("located_at"))
        assertFalse(WeatherCache.fresh(prefs, 101L))
    }
}
