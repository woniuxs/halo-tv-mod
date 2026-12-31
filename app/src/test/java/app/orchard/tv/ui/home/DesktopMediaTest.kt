package app.orchard.tv.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.AudioManager
import androidx.media3.common.C
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.wallpaper.AerialQuality
import app.orchard.tv.wallpaper.AerialStream
import app.orchard.tv.wallpaper.DesktopText
import app.orchard.tv.wallpaper.SaverAudio
import app.orchard.tv.wallpaper.ScreensaverMode
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DesktopMediaTest {
    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    @Before @After fun reset() {
        ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
        prefs.edit().clear().commit()
    }

    @Test fun inkUsesTheMeasuredClockWeatherAndStatusPositions() {
        val picture = Bitmap.createBitmap(100, 60, Bitmap.Config.ARGB_8888)
        val sky = Color.rgb(230, 220, 204)
        val ground = Color.rgb(16, 23, 31)
        for (y in 0 until 60) for (x in 0 until 100) {
            picture.setPixel(x, y, if (y < 20 && x < 65) sky else ground)
        }
        val time = DesktopText.Area(.10f, .07f, .32f, .22f)
        val date = DesktopText.Area(.10f, .23f, .40f, .30f)
        val weather = DesktopText.Area(.1f, .36f, .38f, .43f)
        val status = DesktopText.Area(.78f, .04f, .91f, .12f)
        assertEquals(sky, DesktopText.sample(picture, time.including(date)))
        assertEquals(ground, DesktopText.sample(picture, weather))
        assertEquals(ground, DesktopText.sample(picture, status))
        assertEquals(sky, DesktopText.sample(picture, status.copy(left = .12f, right = .24f)))
        picture.recycle()
        assertNull(DesktopText.sample(picture, time))
    }

    @Test fun sparseStrongCaptureChangesFasterButStillRejectsSingleFlash() {
        val filter = DesktopText.StableInk(Color.BLACK)
        assertTrue(DesktopText.light(filter.update(Color.WHITE, 1000)))
        assertTrue(DesktopText.light(filter.update(Color.BLACK, 7000)))
        assertTrue(DesktopText.light(filter.update(Color.WHITE, 13000)))
        assertFalse(DesktopText.light(filter.update(Color.WHITE, 19000)))
        assertFalse(DesktopText.light(filter.update(Color.BLACK, 25000)))
        assertFalse(DesktopText.light(filter.update(null, 31000)))
        assertFalse(DesktopText.light(filter.update(Color.BLACK, 37000)))
        assertTrue(DesktopText.light(filter.update(Color.BLACK, 43000)))
    }

    @Test fun oneInkConsidersWeatherWithoutSamplingTheGap() {
        val picture = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val grey = Color.rgb(110, 110, 110)
        picture.eraseColor(grey)
        for (y in 60 until 100) for (x in 0 until 100) picture.setPixel(x, y, Color.WHITE)
        val clock = DesktopText.Area(.1f, .05f, .4f, .3f)
        val weather = DesktopText.Area(.1f, .65f, .85f, .95f)
        assertEquals(grey, DesktopText.sampleHeader(picture, clock, null))
        assertEquals(Color.WHITE, DesktopText.sampleHeader(picture, clock, weather))
        picture.recycle()
        assertNull(DesktopText.sampleHeader(picture, clock, weather))
    }

    @Test fun isolatedFlashesBlackFramesAndNearThresholdChangesAreIgnored() {
        val filter = DesktopText.StableInk(Color.BLACK)
        val first = DesktopText.ink(DesktopText.AUTO, Color.BLACK)
        for (sample in listOf(Color.WHITE, Color.BLACK, Color.WHITE, Color.WHITE, Color.GRAY, Color.WHITE, Color.WHITE)) {
            assertEquals(first, filter.update(sample))
        }
        val dark = filter.update(Color.WHITE)
        assertFalse(DesktopText.light(dark))
        assertEquals(dark, filter.update(Color.BLACK))
        assertEquals(dark, filter.update(null))
        assertEquals(dark, filter.update(Color.BLACK))
        assertEquals(dark, filter.update(Color.BLACK))
        assertTrue(DesktopText.light(filter.update(Color.BLACK)))
    }

    @Test fun upgradingTheOldExtraLargeClockDoesNotChangeWeightOrOptIntoSound() {
        prefs.edit().putInt("clock_size_mode_v2", 2).putBoolean("video_wallpaper_muted", false).commit()
        AerialSettings.init(app)
        assertFalse(AerialSettings.clockLight)
        assertFalse(AerialSettings.saverSound)
        AerialSettings.chooseClockLight(true)
        AerialSettings.chooseSaverSound(true)
        ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false)
        AerialSettings.init(app)
        assertTrue(AerialSettings.clockLight)
        assertTrue(AerialSettings.saverSound)
        assertEquals(2, AerialSettings.clockSizeMode)
        assertFalse(AerialSettings.videoWallpaperMuted)
        AerialSettings.chooseClockSizeMode(0)
        assertTrue(AerialSettings.clockLight)
    }

    @Test fun sharedLocalPlaylistAndStandaloneVideoUseSaverPreferenceUnlessContinuingDesktop() {
        for (sound in listOf(false, true)) for (muted in listOf(false, true)) {
            assertEquals(sound, videoSoundEnabled(ScreensaverMode.Videos, sound, muted))
            assertEquals(sound, videoSoundEnabled(ScreensaverMode.Aerial, sound, muted))
            assertEquals(!muted, videoSoundEnabled(ScreensaverMode.DesktopResume, sound, muted))
            assertFalse(videoSoundEnabled(ScreensaverMode.Photos, sound, muted))
            assertFalse(videoSoundEnabled(ScreensaverMode.FlipClock, sound, muted))
        }
    }

    @Test
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun silentWallpaperAndGalleryPlayersDisableAudioAndLeaveTheDisplayRateAlone() {
        for (preview in listOf(false, true)) {
            val player = AerialStream.player(app, AerialQuality.Hd, wallpaper = !preview, galleryPreview = preview)
            try {
                assertEquals(0f, player.volume, 0f)
                assertTrue(C.TRACK_TYPE_AUDIO in player.trackSelectionParameters.disabledTrackTypes)
                assertEquals(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF, player.videoChangeFrameRateStrategy)
            } finally {
                player.release()
            }
        }
    }

    @Test fun musicWinsBeforePlaybackAndOnFocusLossWithoutChangingSystemVolume() {
        val manager = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val shadow = shadowOf(manager)
        val before = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
        var mutes = 0
        val gate = SaverAudio(app) { mutes++ }
        shadow.setIsMusicActive(true)
        assertFalse(gate.acquire())
        assertNull(shadow.lastAudioFocusRequest)
        shadow.setIsMusicActive(false)
        shadow.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        assertTrue(gate.acquire())
        val listener = checkNotNull(shadow.lastAudioFocusRequest.listener)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(1, mutes)
        assertSame(listener, shadow.lastAbandonedAudioFocusListener)
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(gate.acquire())
        gate.release()
        listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertEquals(1, mutes)
        assertEquals(before, manager.getStreamVolume(AudioManager.STREAM_MUSIC))
    }
}
