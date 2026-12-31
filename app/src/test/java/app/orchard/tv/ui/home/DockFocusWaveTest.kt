package app.orchard.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockFocusWaveTest {
    @Test
    fun outerTilesKeepSymmetricShouldersInsideThePlate() {
        val width = 844f
        val tileWidth = 112f
        val first = 82f
        val last = width - first
        val endWidth = dockWaveHalfWidth(width, first, tileWidth)
        val middleWidth = dockWaveHalfWidth(width, width / 2f, tileWidth)
        assertTrue(endWidth in tileWidth / 2f..first)
        assertTrue(endWidth < middleWidth)
        assertEquals(endWidth, dockWaveHalfWidth(width, last, tileWidth), 0.001f)
        assertEquals(dockWaveRise(endWidth * 0.6f, endWidth, 8f),
            dockWaveRise(-endWidth * 0.6f, endWidth, 8f), 0.001f)
    }

    @Test
    fun profileHasOnePeakAndReturnsToTheEdgeWithoutAKink() {
        val halfWidth = 100f
        val height = 10f
        assertEquals(height, dockWaveRise(0f, halfWidth, height), 0.001f)
        for (x in 1..100) {
            assertTrue(dockWaveRise(x.toFloat(), halfWidth, height) <= dockWaveRise(x - 1f, halfWidth, height))
        }
        assertTrue(dockWaveRise(halfWidth - 1f, halfWidth, height) < 0.001f)
        assertEquals(0f, dockWaveRise(halfWidth, halfWidth, height), 0.001f)
        assertEquals(0f, dockWaveRise(halfWidth + 1f, halfWidth, height), 0.001f)
    }
}
