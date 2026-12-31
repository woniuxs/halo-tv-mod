package app.orchard.tv.wallpaper

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OnlineVideoWallpaperTest {
    @Test fun videoDesktopIsRejectedIncludingSingleLocalAndPlaylist() {
        for (id in listOf("video:one", Wallpapers.VIDEOS, Wallpapers.LIVE)) assertFalse(Wallpapers.selectable(id))
        for (id in listOf("magic:still", "magic:motion","land:vinyl","land:sea","photo:one")) assertTrue(Wallpapers.selectable(id))
    }

    @Test fun visibleForFifteenSecondsAndExplicitOneShotConfirmation() {
        val gate = VideoConsent()
        assertEquals(15, gate.secondsRemaining(10, true))
        assertEquals(1, gate.secondsRemaining(15009, true))
        assertFalse(gate.accept(15009, true))
        assertTrue(gate.accept(15010, true))
        assertFalse(gate.accept(40010, true))
    }

    @Test fun losingTheWindowCannotRunDownTheClock() {
        val gate = VideoConsent()
        assertFalse(gate.accept(0, true))
        assertFalse(gate.accept(15000, false))
        assertEquals(15, gate.secondsRemaining(999999, true))
        assertFalse(gate.accept(1014998, true))
        assertTrue(gate.accept(1014999, true))
    }

    @Test fun streamAndCacheMatchTheRequestedResolution() {
        val films = Aerials.all(RuntimeEnvironment.getApplication())
        assertTrue(films.isNotEmpty())
        for (film in films) {
            assertTrue(film.uhd.startsWith("https://"))
            assertFalse(film.uhd.contains("HDR"))
            assertEquals(film.uhd, AerialStream.mediaItem(film,AerialQuality.Uhd).localConfiguration!!.uri.toString())
            assertEquals(film.url, AerialStream.mediaItem(film,AerialQuality.Hd).localConfiguration!!.uri.toString())
            assertNotEquals(AerialStream.mediaItem(film,AerialQuality.Hd).localConfiguration!!.customCacheKey,
                AerialStream.mediaItem(film,AerialQuality.Uhd).localConfiguration!!.customCacheKey)
        }
    }

    @Test fun catalogueKeepsHdAndSeparatesHevcSdrAndDolbyVision() {
        val text = RuntimeEnvironment.getApplication().assets.open("aerials.json").bufferedReader().use { it.readText() }
        val films = org.json.JSONObject(text).getJSONArray("videos")
        assertTrue(films.length() > 0)
        for (i in 0 until films.length()) {
            val film = films.getJSONObject(i)
            val hd = film.getString("url")
            val hevc = film.getString("hevc")
            val uhd = film.getString("uhd")
            val dv = film.getString("dv")
            assertTrue(listOf(hd, hevc, uhd, dv).all { it.startsWith("https://") })
            assertFalse(hevc.contains("_4K_", true))
            assertTrue(uhd.contains("4K", true))
            assertFalse(uhd.contains("HDR", true))
            assertTrue(dv.contains("4K", true))
            assertNotEquals(uhd, dv)
            assertFalse(film.getString("url").contains("_4K_", true))
        }
    }
}
