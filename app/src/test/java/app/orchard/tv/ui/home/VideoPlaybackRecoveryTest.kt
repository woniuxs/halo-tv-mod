package app.orchard.tv.ui.home

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPlaybackRecoveryTest {
    @Test fun skipsOnlyAfterThreeConsecutiveFailuresAndResetsForNextItem() {
        val recovery = VideoPlaybackRecovery()
        assertTrue(recovery.retryCurrent())
        assertTrue(recovery.retryCurrent())
        assertFalse(recovery.retryCurrent())
        assertTrue(recovery.retryCurrent())
    }

    @Test fun onlyRetryableFailuresReopenAfterTheNormalRetries() {
        val recovery = VideoPlaybackRecovery()
        assertFalse(recovery.shouldReopen(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED, 0))
        assertFalse(recovery.shouldReopen(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, 0))
        assertFalse(recovery.shouldReopen(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, 0))
        assertTrue(recovery.shouldReopen(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, 0))
        assertTrue(recovery.shouldReopen(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, 1))
        assertFalse(recovery.shouldReopen(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, 2))
    }

    @Test fun aRenderedFrameClearsTheFailureHistory() {
        val recovery = VideoPlaybackRecovery()
        assertTrue(recovery.retryCurrent())
        assertTrue(recovery.retryCurrent())
        recovery.frameRendered()
        assertTrue(recovery.retryCurrent())
        assertTrue(recovery.retryCurrent())
        assertFalse(recovery.retryCurrent())
    }
}
