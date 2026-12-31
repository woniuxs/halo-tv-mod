package app.orchard.tv.ui.home

import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.PlaybackException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Give transient decoder failures a bounded retry before abandoning a playlist entry. */
internal class VideoPlaybackRecovery {
    private var failures = 0

    // Reopening a codec can recover transient hardware failures. It cannot repair a missing,
    // unreadable or malformed local file. Keep the initial retries even for these errors.
    fun shouldReopen(code: Int, attempts: Int): Boolean = attempts < MAX_REOPEN && when (code) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
        PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> false
        else -> true
    }

    companion object { const val MAX_REOPEN = 2 }

    fun frameRendered() { failures = 0 }

    /** True for the first two consecutive failures; false on the third. */
    fun retryCurrent(): Boolean {
        failures++
        if (failures < 3) return true
        failures = 0
        return false
    }
}

/** A decoder retry has its own first-frame deadline. Wake only on a frame or a deadline,
 * never on each playback tick. A stale timer must not recreate the whole rotation. */
internal class FirstFrameWindow {
    private var since = 0L

    fun prepared(now: Long = android.os.SystemClock.uptimeMillis()) { since = now }
    fun remaining(now: Long): Long = (8_000L - (now - since)).coerceIn(0L, 8_000L)

    suspend fun await(ready: () -> Boolean): Boolean {
        prepared()
        while (!ready()) {
            val wait = remaining(android.os.SystemClock.uptimeMillis())
            if (wait == 0L) return ready()
            if (withTimeoutOrNull(wait) { snapshotFlow(ready).first { it } } == true) return true
        }
        return true
    }
}
