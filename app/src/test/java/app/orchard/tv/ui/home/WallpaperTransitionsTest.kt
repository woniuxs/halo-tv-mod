package app.orchard.tv.ui.home

import androidx.compose.runtime.MonotonicFrameClock
import app.orchard.tv.wallpaper.Aerial
import app.orchard.tv.wallpaper.ScreensaverMode
import app.orchard.tv.wallpaper.Wallpaper
import app.orchard.tv.wallpaper.WallpaperKind
import app.orchard.tv.wallpaper.Wallpapers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WallpaperTransitionsTest {
    @Test fun fixedVideoCaptionsSkipPollingButDelayedAndChangingCuesStillTrackPlayback() {
        fun fixed(vararg cues: Pair<Int, String>) =
            Aerial("id", "label", "", "", "", "", cues.toList()).fixedSaverCaption()
        assertEquals("label", fixed())
        assertEquals("coast", fixed(0 to "coast"))
        assertNull(fixed(2 to "city"))
        assertNull(fixed(0 to "coast", 2 to "city"))
    }

    @Test fun singlePhotoSkipsRedundantLoadsButAllowsManualRetryAfterFailure() {
        val start = SaverPhoto<String>()
        assertFalse(start.canStep(1))
        assertFalse(SaverPhoto(0 to "visible").canStep(1))
        assertTrue(start.canStep(2))
        assertTrue(SaverPhoto<String>(unavailable = true).canStep(1))
        assertFalse(SaverPhoto<String>(unavailable = true).canStep(0))
    }

    @Test fun separateVideoSaverPresentsItsCoverBeforeTakingTheDecoder() {
        val order = mutableListOf<String>()
        val clock = object : MonotonicFrameClock {
            override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                order.add("frame")
                return onFrame(order.size * 16_000_000L)
            }
        }
        val previousOnline = LiveFilm.onHome
        val previousLocal = HomeVideo.onHome
        try {
            LiveFilm.onHome = LiveFilm().apply { handoff = { order.add("online wallpaper") } }
            HomeVideo.onHome = HomeVideo().apply { handoff = { order.add("local wallpaper") } }
            assertTrue(runBlocking(clock) { handOffWallpaperDecoder({ true }) { order.add("screensaver") } })
            assertEquals(listOf("frame", "frame", "online wallpaper", "local wallpaper", "screensaver"), order)
            order.clear()
            // Back arrives between the first and second display frame, while the exit still composes.
            assertFalse(runBlocking(clock) { handOffWallpaperDecoder({ order.size < 2 }) { order.add("screensaver") } })
            assertEquals(listOf("frame", "frame"), order)
        } finally {
            LiveFilm.onHome = previousOnline
            HomeVideo.onHome = previousLocal
        }
    }

    @Test fun firstVisitStillHonorsIdleOnlyPlayback() {
        val policy = WallpaperResumePolicy()
        assertFalse(policy.movingChanged(true))
        policy.movingChanged(false)
        assertFalse(policy.movingChanged(true))
    }

    @Test fun returningToRenderedVideoSkipsIdleWaitOnlyOnce() {
        val policy = WallpaperResumePolicy()
        policy.movingChanged(true)
        policy.frameRendered()
        assertFalse(policy.movingChanged(false))
        assertTrue(policy.movingChanged(true))
        assertFalse(policy.movingChanged(true))
        policy.movingChanged(false)
        assertTrue(policy.movingChanged(true))
    }

    @Test fun onlyNonVideoSaversRetainTheWallpaperDecoder() {
        for (mode in ScreensaverMode.entries) {
            assertEquals(mode.toString(), mode in listOf(ScreensaverMode.Photos,
                ScreensaverMode.Bing, ScreensaverMode.Clock, ScreensaverMode.FlipClock),
                saverRetainsWallpaper(mode))
        }
    }

    @Test fun horizontalKeysWakeAStaticDesktopSaverButStillStepThroughMedia() {
        for (mode in listOf(ScreensaverMode.Clock, ScreensaverMode.FlipClock)) {
            assertFalse(saverTakesHorizontalKeys(mode, Wallpapers.LIVE))
        }
        val resume = ScreensaverMode.DesktopResume
        for (wallpaper in listOf(Wallpapers.AUTO, "photo:local", "grad:default", "daily:20261210")) {
            assertFalse(wallpaper, saverTakesHorizontalKeys(resume, wallpaper))
        }
        for (wallpaper in listOf(Wallpapers.LIVE, Wallpapers.VIDEOS, Wallpapers.VIDEO_PREFIX + "local")) {
            assertTrue(wallpaper, saverTakesHorizontalKeys(resume, wallpaper))
        }
        for (mode in listOf(ScreensaverMode.Photos, ScreensaverMode.Bing, ScreensaverMode.Aerial, ScreensaverMode.Videos)) {
            assertTrue(saverTakesHorizontalKeys(mode, Wallpapers.AUTO))
        }
    }

    @Test fun nativeSceneOnlyCarriesIntoDesktopResume() {
        for (mode in ScreensaverMode.values()) for (extra in listOf(true, false))
            assertEquals(mode == ScreensaverMode.DesktopResume, carryMatchesMode(SaverCarry.Native(extra), mode))
    }

    @Test fun carriedMediaNeedsItsOwnClockWhenHomeCannotSupplyOne() {
        val first = Wallpaper("photo:1", WallpaperKind.Photo, "First")
        for (carry in listOf(SaverCarry.Video(HomeVideo()), SaverCarry.OnlineVideo(LiveFilm()), SaverCarry.Still(first))) {
            assertTrue(needsSaverClock(carry, 3, showHomeTime = true, gridCoversHeader = false))
            for (position in listOf(0, 2)) {
                assertFalse(needsSaverClock(carry, position, showHomeTime = true, gridCoversHeader = false))
                assertTrue(needsSaverClock(carry, position, showHomeTime = false, gridCoversHeader = false))
                assertTrue(needsSaverClock(carry, position, showHomeTime = true, gridCoversHeader = true))
            }
        }
    }

    @Test fun independentSaverTakesOverClockAfterVideoFallbackAndNativeUsesItsOwnLayout() {
        assertTrue(needsSaverClock(null, 0, showHomeTime = true, gridCoversHeader = false))
        for (extra in listOf(true, false)) {
            assertEquals(extra, needsSaverClock(SaverCarry.Native(extra), 2, showHomeTime = true, gridCoversHeader = false))
        }
    }

    @Test fun desktopResumeCarriesBothWallpaperPlayersWithoutChangingOtherSaverModes() {
        val online = SaverCarry.OnlineVideo(LiveFilm())
        val local = SaverCarry.Video(HomeVideo())
        assertEquals(ScreensaverMode.DesktopResume, ScreensaverMode.of("desktop_resume"))
        assertTrue(carryMatchesMode(online, ScreensaverMode.DesktopResume))
        assertTrue(carryMatchesMode(local, ScreensaverMode.DesktopResume))
        assertFalse(carryMatchesMode(online, ScreensaverMode.Aerial))
        assertTrue(carryMatchesMode(local, ScreensaverMode.Videos))
        assertFalse(carryMatchesMode(local, ScreensaverMode.Photos))
    }

    @Test fun carriedPhotoSkipsTheOpeningDecodeButLoadsZeroAgainFromEitherSide() = runBlocking {
        for (neighbour in listOf(-1, 1)) {
            var photo = SaverPhoto<String>()
            photo = photo.step(0, true) { error("Home already supplies the opening photo") }
            assertNull(photo.image)
            assertFalse(photo.unavailable)
            photo = photo.step(neighbour, true) { "other" }
            assertEquals(neighbour to "other", photo.image)
            photo = photo.step(0, true) { "first" }
            assertEquals(0 to "first", photo.image)
            assertFalse(photo.unavailable)
        }
    }

    @Test fun badPhotoPreservesVisibleHomeOrLastSlideAndClockFallbackCanRecover() = runBlocking {
        val failed = SaverPhoto<String>().step(0, false) { null }
        assertTrue(failed.unavailable)
        val carried = failed.step(0, true) { error("Home supplies this picture") }
        assertFalse(carried.unavailable)
        val missing = carried.step(1, true) { null }
        assertFalse(missing.unavailable)
        assertNull(missing.image)
        val back = missing.step(0, true) { error("Home is still visible") }
        assertFalse(back.unavailable)
        val recovered = failed.step(1, false) { "valid" }
        assertFalse(recovered.unavailable)
        assertEquals(1 to "valid", recovered.image)
        assertSame(recovered, recovered.step(0, true) { null })
    }

    @Test fun identicalSingleSelectionCanKeepItsExistingSurface() {
        assertTrue(localSaverCarriesWallpaper(Wallpapers.VIDEO_PREFIX + "a", listOf("a", "b"), true, "a"))
        assertFalse(localSaverCarriesWallpaper(Wallpapers.VIDEO_PREFIX + "a", listOf("a", "b"), true, "b"))
    }

    @Test fun sharingMustNotTurnASingleVideoSaverIntoARotatingPlaylist() {
        assertFalse(localSaverCarriesWallpaper(Wallpapers.VIDEOS, listOf("a", "b"), true, "a"))
        assertFalse(localSaverCarriesWallpaper(Wallpapers.VIDEO_PREFIX + "a", listOf("a", "b"), false, null))
        assertTrue(localSaverCarriesWallpaper(Wallpapers.VIDEOS, listOf("a", "b"), false, null))
    }

    @Test fun aSeparateLocalSaverCanHandItsCurrentFilmBackToARotatingWallpaper() {
        assertFalse(localSaverCarriesWallpaper(Wallpapers.VIDEOS, listOf("a", "b"), true, "b"))
        assertTrue(localWallpaperAcceptsSaverFilm(Wallpapers.VIDEOS, "b"))
        assertTrue(localWallpaperAcceptsSaverFilm(Wallpapers.VIDEO_PREFIX + "a", "a"))
        assertFalse(localWallpaperAcceptsSaverFilm(Wallpapers.VIDEO_PREFIX + "a", "b"))
        assertFalse(localWallpaperAcceptsSaverFilm(Wallpapers.LIVE, "b"))
    }

    @Test fun missingSelectionsCannotReuseAnUnrelatedWallpaper() {
        assertFalse(localSaverCarriesWallpaper(Wallpapers.VIDEO_PREFIX + "deleted", listOf("a"), true, "a"))
        assertFalse(localSaverCarriesWallpaper(Wallpapers.VIDEOS, emptyList(), true, null))
        assertFalse(localSaverCarriesWallpaper(Wallpapers.VIDEO_PREFIX + "a", listOf("a", "b"), true, "deleted"))
        assertTrue(localSaverCarriesWallpaper(Wallpapers.VIDEO_PREFIX + "a", listOf("a"), true, "deleted"))
    }

    @Test fun onlineDecoderHandoffGoesThroughTheInstalledCoverBeforeStopping() {
        val film = LiveFilm()
        film.frameReady = true
        var called = false
        film.handoff = { assertTrue(film.frameReady); called = true; film.frameReady = false }
        film.letDecoderGo()
        assertTrue(called)
        assertFalse(film.frameReady)
    }

    @Test fun localDecoderHandoffAlsoUsesItsNativeCoverPath() {
        val film = HomeVideo()
        film.frameReady = true
        var called = false
        film.handoff = { assertTrue(film.frameReady); called = true; film.frameReady = false }
        film.letDecoderGo()
        assertTrue(called)
        assertFalse(film.frameReady)
    }
}
