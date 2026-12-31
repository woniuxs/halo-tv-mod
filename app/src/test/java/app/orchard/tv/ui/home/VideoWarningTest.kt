@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.orchard.tv.ui.home

import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import org.junit.Assert.*
import org.junit.Test
import java.io.File

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
class VideoWarningTest {
    @Test fun onlyTheSameUnrecoveredErrorCanBeReported() {
        val advice = VideoAdvice()
        val error = PlaybackException("first", null, PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)
        val other = PlaybackException("second", null, PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)
        advice.exhausted("clip", error, 0)
        val check = advice.pending!!
        assertFalse(advice.confirm(check, "clip", false, Player.STATE_IDLE, null, 3000))
        assertFalse(advice.confirm(check, "clip", false, Player.STATE_IDLE, other, 3000))
        assertFalse(advice.confirm(check, "clip", false, Player.STATE_BUFFERING, error, 3000))
        assertFalse(advice.confirm(check, "clip", true, Player.STATE_IDLE, error, 3000))
        assertTrue(advice.confirm(check, "clip", false, Player.STATE_IDLE, error, 3000))
    }

    @Test fun commonFormatsAreNotPlaybackFailures() {
        val hd = Format.Builder().setWidth(1920).setHeight(1080).setFrameRate(30f).build()
        val hdr = ColorInfo.Builder().setColorTransfer(C.COLOR_TRANSFER_ST2084).build()
        val uhd = hd.buildUpon().setWidth(3840).setHeight(2160).build()
        assertFalse(VideoSpec.demanding(hd))
        assertFalse(VideoSpec.demanding(uhd))
        assertFalse(VideoSpec.demanding(Format.Builder().build()))
        assertFalse(VideoSpec.demanding(hd.buildUpon().setWidth(3840).build()))
        assertFalse(VideoSpec.demanding(hd.buildUpon().setFrameRate(60f).build()))
        assertFalse(VideoSpec.demanding(hd.buildUpon().setAverageBitrate(26_000_000).build()))
        assertFalse(VideoSpec.demanding(hd.buildUpon().setColorInfo(hdr).build()))
        assertTrue(VideoSpec.demanding(uhd.buildUpon().setFrameRate(59.94f).build()))
        assertTrue(VideoSpec.demanding(uhd.buildUpon().setColorInfo(hdr).build()))
        assertTrue(VideoSpec.demanding(uhd.buildUpon().setAverageBitrate(50_000_000).build()))
        assertTrue(VideoSpec.demanding(hd.buildUpon().setWidth(7680).setHeight(4320).build()))
        assertTrue(VideoSpec.demanding(hd.buildUpon().setAverageBitrate(90_000_000).build()))
    }

    @Test fun sampleAndAbsentFile() {
        val f = File("src/test/resources/local-sdr-test.mp4")
        assertNotNull(LocalVideoSurfacePolicy.probe(f))
        assertNull(VideoSpec.warning(f))
        assertNull(VideoSpec.warning(File(f.parentFile, "absent.mp4")))
    }
}
