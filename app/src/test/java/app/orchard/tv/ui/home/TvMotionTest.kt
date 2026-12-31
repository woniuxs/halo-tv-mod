package app.orchard.tv.ui.home

import app.orchard.tv.settings.TvMotion
import org.junit.Assert.*
import org.junit.Test

class TvMotionTest {
    @Test fun interruptedAndStaticNavigationUseBoundedTimings() {
        with(TvMotion.Natural) {
            assertEquals(listOf(150, 180, 130, 160, 130, 120),
                listOf(focus, openControls, closeControls, category, option, release))
            assertTrue(follow(true) < focus)
        }
        with(TvMotion.Off) {
            assertEquals(0, press + focus + release + openControls + closeControls + category + option)
        }
    }

    @Test fun navigationDoesNotQueueOrCarryOverToAnotherSurface() {
        val input = TvMotion.Tempo()
        input.direction(1000L, false)
        assertFalse(input.rapid(1000))
        input.direction(1100L, false)
        assertEquals(90, TvMotion.Natural.follow(input.rapid(1101)))
        assertFalse(input.rapid(1220))
        input.direction(1600, true)
        assertTrue(input.rapid(1600))
        assertFalse(TvMotion.Tempo().rapid(1600))
        assertEquals(0, TvMotion.Off.follow(true))
    }

    @Test fun outerEdgesStayAnchoredInAllProfiles() {
        for (motion in TvMotion.values()) for (n in 4..8) {
            val width = 142f
            val growth = (motion.zoom(0, n) - 1f) * width / 2
            assertEquals(growth, motion.shift(0,n,width), .001f)
            assertEquals(-growth, motion.shift(n-1,n,width), .001f)
            assertEquals(0f, motion.shift(1,n,width), .001f)
            assertEquals(motion.gridZoom, motion.zoom(n,n), .001f)
        }
        assertEquals(1f, TvMotion.Off.dockZoom, 0f)
        assertEquals(0, TvMotion.Off.grid)
        assertTrue(TvMotion.Light.grid < TvMotion.Natural.grid)
    }
}
