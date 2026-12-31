package app.orchard.tv.settings

import org.junit.Assert.*
import org.junit.Test

class QuizReturnTest {
    private val origin = QuizReturn()
    private val apps = listOf("video")
    private val allowed = setOf("video")

    @Test fun confirmedReturnIsOneShot() {
        origin.remember("video", 5, apps, allowed)
        assertEquals("video", origin.consume(true, 5, apps, allowed))
        assertNull(origin.consume(true, 5, apps, allowed))
    }

    @Test fun noOriginForForeignAndUnconfirmedWindows() {
        for (app in listOf("settings", null, "")) {
            origin.remember(app, 5, apps, allowed)
            assertNull(origin.consume(true, 5, apps, allowed))
        }
        origin.remember("video", 5, listOf("port"), allowed)
        assertNull(origin.consume(true, 5, apps, allowed))
    }

    @Test fun revokeChangeLimitsAndFailedAwardInvalidateReturn() {
        fun capture() = origin.remember("video", 5, apps, allowed)
        capture()
        assertNull(origin.consume(true, 5, emptyList(), allowed))
        capture()
        assertNull(origin.consume(true, 5, apps, emptySet()))
        capture()
        assertNull(origin.consume(true, 6, apps, allowed))
        capture()
        assertNull(origin.consume(false, 5, apps, allowed))
        assertNull(origin.consume(true, 5, apps, allowed))
        capture()
        origin.clear()
        assertNull(origin.consume(true, 5, apps, allowed))
    }
}
