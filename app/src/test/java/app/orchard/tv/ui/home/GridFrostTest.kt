package app.orchard.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import app.orchard.tv.settings.DockSize
import org.junit.Test
import androidx.compose.ui.unit.dp

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [28])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class GridFrostTest {
    @Test fun crossingKeepsFirstFrameShortAndRestoresEveryPixel() {
        val frames = (0..15).map { DockSize.cross(it / 15f) }
        assertEquals(0f,frames.first(),.0001f)
        assertEquals(1f,frames.last(),.0001f)
        assertEquals(0f, DockSize.footer(.5f), 0f)
        assertEquals(1f, DockSize.footer(1f), 0f)
        assertTrue(frames[1] in .04f.. .09f)
        for ((a,b) in frames.zipWithNext()) {
            assertTrue(b > a && b-a < .1f)
            assertTrue(DockSize.mist(b) - DockSize.mist(a) in 0f.. .17f)
        }
    }

    @Test fun revealSkipsOnlyRowsThatAreStillBelowTheScreenAfterTheFade() {
        for (count in 4..8) for (shape in 0..2) for (single in listOf(true,false)) {
            for (names in listOf(true,false)) {
                val grid = GridMetrics(960.dp,540.dp,count,single,names,false,true,false,false,iconShape = shape)
                val firstApp = count * grid.shelfRows
                assertEquals(grid.slot(firstApp,true),grid.slot(firstApp,false))
                assertEquals(grid.track.entry,grid.scrollFor(1,12).value,.001f)
                assertEquals(true, grid.needsReveal(firstApp))
                assertEquals(false, grid.needsReveal(count*12))
                for (row in 1..12) {
                    val index = row*count
                    if (!grid.needsReveal(index)) {
                        val top = grid.slot(index,false).second - grid.shelfLift - grid.collapse * GRID_REVEAL_END
                        assertEquals(true, top > grid.screenH)
                    }
                }
            }
        }
        assertEquals(1f,gridRowOpacity(40f,100f),.0001f)
        assertEquals(0f,gridRowOpacity(0f,100f),.0001f)
    }

    @Test fun frostedGridBlendsOverTheTravelAndFollowsSaver() {
        assertEquals(0f,gridFrostOpacity(0f,0f,0f),.0001f)
        assertTrue(gridFrostOpacity(28f,100f,0f) in .14f.. .18f)
        assertEquals(.5f,gridFrostOpacity(50f,100f,0f),.0001f)
        assertTrue(gridFrostOpacity(80f,100f,0f) in .91f.. .95f)
        assertEquals(1f,gridFrostOpacity(100f,100f,0f),.0001f)
        assertEquals(.25f,gridFrostOpacity(110f,100f,.75f),.0001f)
        assertEquals(0f,gridFrostOpacity(90f,100f,1f),.0001f)
    }
}
