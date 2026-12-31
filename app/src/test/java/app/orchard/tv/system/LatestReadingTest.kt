package app.orchard.tv.system

import org.junit.Assert.assertEquals
import org.junit.Test

class LatestReadingTest {
    @Test fun delayedRefreshCannotUndoUserSteps() {
        val history = mutableListOf<Int>()
        val reading = LatestReading<Int> { history.add(it) }
        val old = reading.start()
        reading.update(11)
        reading.update(12)
        old(10)
        assertEquals(listOf(11, 12), history)
    }

    @Test fun newestReadWinsIndependentlyForEachControl() {
        val history = mutableListOf<String>()
        val network = LatestReading<String> { history.add(it) }
        val status = LatestReading<String> { history.add(it) }
        val stale = network.start()
        val independent = status.start()
        network.start()("online")
        stale("offline")
        independent("active")
        assertEquals(listOf("online", "active"), history)
    }
}
