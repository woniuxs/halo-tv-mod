package app.orchard.tv.ui.home

import androidx.media3.common.Player
import org.junit.Assert.*
import org.junit.Test

class VideoIssueTest {
    @Test fun unknownFilmDoesNotWarn() {
        val advice = VideoAdvice()
        advice.exhausted(null, null, 100L)
        advice.exhausted(" ", null, 200L)
        assertNull(advice.pending)
    }

    @Test fun lateFirstFrameOrChangeOfFilmCancelsHint() {
        val advice = VideoAdvice()
        advice.exhausted("a", null, 0)
        val first = advice.pending!!
        assertFalse(advice.confirm(first, "a", true, Player.STATE_READY, null, 2700))
        assertFalse(advice.confirm(first, "b", false, Player.STATE_BUFFERING, null, 2700))
        assertFalse(advice.confirm(first, null, false, Player.STATE_BUFFERING, null, 2700))
        assertFalse(advice.confirm(first, "a", false, Player.STATE_IDLE, null, 2700))
        assertFalse(advice.confirm(first, "a", false, Player.STATE_ENDED, null, 2700))
    }

    @Test fun dismissOrLeaveThenResumeSameFileCannotResurrectAnOldFailure() {
        val advice = VideoAdvice()
        advice.exhausted("a", null, 0)
        val old = advice.pending!!
        advice.clear()
        advice.exhausted("a", null, 700)
        assertFalse(advice.confirm(old, "a", false, Player.STATE_READY, null, 3200))
        val next = advice.pending!!
        assertFalse(advice.confirm(next, "a", false, Player.STATE_BUFFERING, null, 3199))
        assertTrue(advice.confirm(next, "a", false, Player.STATE_BUFFERING, null, 3200))
    }

    @Test fun expiredHintDoesNotSurfaceOnWake() {
        val advice = VideoAdvice()
        advice.exhausted("a", null, 1)
        assertFalse(advice.confirm(advice.pending!!, "a", false, Player.STATE_BUFFERING, null, 6002))
    }

    @Test fun oneHintPerCooldownEvenWhenLastClipLoops() {
        val advice = VideoAdvice()
        advice.exhausted("a", null, 100)
        val check = advice.pending!!
        assertTrue(advice.confirm(check, "a", false, Player.STATE_READY, null, 2600))
        assertFalse(advice.confirm(check, "a", false, Player.STATE_READY, null, 2700))
        advice.clear()
        advice.exhausted("a", null, 302599)
        assertNull(advice.pending)
        advice.exhausted("a", null, 302600)
        assertNotNull(advice.pending)
    }

    @Test fun retryHasItsOwnDeadlineInsteadOfRestartingTheWholeRotation() {
        val timer = FirstFrameWindow()
        timer.prepared(0)
        assertEquals(8000L, timer.remaining(0))
        timer.prepared(3500)
        timer.prepared(7000)
        assertEquals(7000L, timer.remaining(8000))
        assertEquals(0L, timer.remaining(15000))
        timer.prepared(15500)
        assertEquals(8000L, timer.remaining(15500))
    }
}
