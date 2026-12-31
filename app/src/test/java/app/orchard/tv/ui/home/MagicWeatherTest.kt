package app.orchard.tv.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import app.orchard.tv.system.MagicAppView
import app.orchard.tv.weather.WeatherKind
import app.orchard.tv.weather.WeatherNow
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MagicWeatherTest {
    @Test fun mapsTheClockReportWithoutSunAtNightOrFlashingInStorms() {
        assertNull(MagicSky.forReport(null))
        for (day in listOf(true, false)) {
            fun sky(kind: WeatherKind) = MagicSky.forReport(WeatherNow(10, kind, day))
            assertEquals(if (day) MagicSky.Sun else MagicSky.Moonlight, sky(WeatherKind.Clear))
            assertEquals(MagicSky.Snow, sky(WeatherKind.Snow))
            assertEquals(MagicSky.Rain, sky(WeatherKind.Thunder))
            assertEquals(MagicSky.Rain, sky(WeatherKind.Rain))
            assertEquals(MagicSky.Mist,sky(WeatherKind.Fog))
            assertNull(sky(WeatherKind.Unknown))
            assertEquals(MagicSky.Haze,sky(WeatherKind.PartlyCloudy))
            assertEquals(MagicSky.Clouds,sky(WeatherKind.Cloudy))
        }
    }

    @Test fun everyMagicPickerEntryAcceptsWeatherButOrdinaryPhotosAndVideosDoNot() {
        for (lite in listOf(false,true)) {
            val ids = app.orchard.tv.system.Landscapes.entries(lite) + app.orchard.tv.system.Landscapes.FOLLOW +
                app.orchard.tv.wallpaper.FamilyAlbum.ID + MagicAppView.STILL
            ids.forEach { assertTrue(it, app.orchard.tv.system.Landscapes.weatherEligible(it)) }
        }
        for (id in listOf("photo:123","video:456","live","daily:today"))
            assertFalse(app.orchard.tv.system.Landscapes.weatherEligible(id))
    }

    @Test fun compactDevicesReduceTheParticleBudget() {
        fun count(sky: MagicSky, compact: Boolean) = MagicWeatherLayer(sky, compact, 0, .74f).count
        assertEquals(72, count(MagicSky.Rain, false))
        assertEquals(32, count(MagicSky.Rain, true))
        assertEquals(42, count(MagicSky.Snow, false))
        assertEquals(18, count(MagicSky.Snow, true))
        assertEquals(0, count(MagicSky.Sun, false))
    }

    private fun frame(layer: MagicWeatherLayer, elapsed: Long): Bitmap {
        val bitmap = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(.5f, .5f)
        val saves = canvas.saveCount
        layer.draw(canvas, elapsed)
        assertEquals(saves, canvas.saveCount)
        return bitmap
    }

    @Test fun allEffectsFreezeAtTheSameTimeAndMoveAsTheWallpaperAdvances() {
        for (sky in MagicSky.entries) for (compact in listOf(true, false)) {
            val layer = MagicWeatherLayer(sky, compact, if (compact) 2 else 0, .74f)
            val first = frame(layer, 1_200L)
            assertTrue(first.sameAs(frame(layer, 1_200L)))
            assertFalse(first.sameAs(frame(layer, 2_200L)))
        }
    }

    @Test fun rainAndSnowEndBeforeTheRaisedDoubleShelf() {
        for (sky in listOf(MagicSky.Snow, MagicSky.Rain)) {
            val layer = MagicWeatherLayer(sky, false, 3, .45f)
            val pixels = IntArray(960 * 540)
            for (ms in listOf(0L, 500L, 60_000L, 86_400_000L)) {
                frame(layer, ms).getPixels(pixels, 0, 960, 0, 0, 960, 540)
                val dock = 243 * 960
                assertTrue(pixels.indexOfFirst { Color.alpha(it) > 0 } in 0 until dock)
                assertTrue(pixels.indexOfLast { Color.alpha(it) > 0 } < dock)
            }
        }
    }

    @Test fun sunlightStaysAwayFromTheClock() {
        val left = frame(MagicWeatherLayer(MagicSky.Sun, false, 0, .74f), 0)
        val center = frame(MagicWeatherLayer(MagicSky.Sun, false, 2, .74f), 0)
        assertTrue(Color.alpha(left.getPixel(611, 145)) > 200)
        assertEquals(0, left.getPixel(120, 145))
        assertTrue(Color.alpha(center.getPixel(120, 145)) > 200)
        assertEquals(0, center.getPixel(480, 145))
    }

    @Test fun staticModeFreezesWeatherAndSwitchingOffRemovesItWithoutChangingFocus() {
        val view = MagicAppView(RuntimeEnvironment.getApplication())
        view.layout(0, 0, 480, 270)
        val image = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        ReflectionHelpers.setField(view, "field", image)
        val canvas = Canvas(Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888))
        val draws = mutableListOf<Long>()
        val spy = MagicAppView.Atmosphere { _, ms -> draws.add(ms) }
        view.bind(null, animated = false, weather = spy)
        view.draw(canvas)
        assertEquals(listOf(0L), draws)
        view.bind(null, animated = true, weather = spy)
        view.draw(canvas)
        view.bind(null, animated = true, playing = false, weather = spy)
        view.draw(canvas)
        assertEquals(listOf(0L, 0L, 0L), draws)
        view.bind(null, animated = true, weather = null)
        view.draw(canvas)
        assertEquals(3,draws.size)
        view.bind(null, animated = false, weather = spy)
        view.draw(canvas)
        assertEquals(listOf(0L,0L,0L,0L), draws)
    }
}
