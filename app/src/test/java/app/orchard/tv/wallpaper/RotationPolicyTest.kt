package app.orchard.tv.wallpaper

import org.junit.Assert.*
import org.junit.Test

class RotationPolicyTest {
    @Test fun localVideoShuffleHasNoOmissionsAndUsesOneOrderForAllReaders() {
        val videos = listOf("10.mp4", "2.mp4", "01.mp4", "clip12.mp4", "clip3.mp4")
        assertSame(videos, orderLocalVideos(videos, false, 5))
        val choices = (1L..20L).map { seed ->
            val shuffled = orderLocalVideos(videos, true, seed)
            assertEquals(videos.sorted(), shuffled.sorted())
            assertEquals(shuffled, orderLocalVideos(videos, true, seed))
            shuffled
        }
        assertTrue(choices.distinct().size > 1)
        assertEquals(listOf("one"), orderLocalVideos(listOf("one"), true, 1))
    }

    @Test fun timerSleepsUntilTheFirstActiveDeadline() {
        assertNull(nextRotationDelay(100, null, 0))
        assertEquals(12L, nextRotationDelay(100, 200, 112))
        assertEquals(6L, nextRotationDelay(100, 200, 112, 106))
        assertEquals(0L, nextRotationDelay(100, 75, null))
    }

    @Test fun disabledNeverRotates() {
        assertFalse(rotationDue(0, 1, 100, returnedHome = true, applyNow = true))
    }
    @Test fun returnModeDoesNotRunFromTimer() {
        assertFalse(rotationDue(-1, 1, Long.MAX_VALUE))
        assertTrue(rotationDue(-1, 0, 100, returnedHome = true))
        assertTrue(rotationDue(-1, 0, 100, applyNow = true))
    }
    @Test fun dailyAndCustomIgnoreReturnUntilDue() {
        for (minutes in listOf(30, 60, 1440, 17)) {
            assertFalse(rotationDue(minutes, 101, 100, returnedHome = true))
            assertTrue(rotationDue(minutes, 100, 100))
            assertFalse(rotationDue(minutes, 0, 100))
        }
    }
}
