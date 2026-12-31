package app.orchard.tv.island

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.orchard.tv.ui.home.flipInfoBottom
import app.orchard.tv.settings.DockSize
import org.junit.Assert.*
import org.junit.Test

class IslandPlacementTest {
    @Test fun horizontalPlayerKeepsButtonsAndLeftAlignmentWhenTheTrackChanges() {
        for (width in listOf(112f, 204f, 415f)) {
            val anchor = Rect(64f, 274f, 64f + width, 316f)
            assertEquals(Rect(64f, 274f, 496f, 356f),
                musicCardArea(IslandPosition.Left, anchor, 960f, 374f, emptyList()))
            val compact = musicCardArea(IslandPosition.Left, anchor, 960f, 345f, emptyList())
            assertEquals(64f, compact.height, .01f)
            assertEquals(64f, compact.left, .01f)
        }
    }

    @Test fun longTrackExpandsAtItsOwnLeftEdgeWithoutAWidthChange() {
        val anchor = Rect(67f, 202f, 482f, 244f)
        val card = musicCardArea(IslandPosition.Left, anchor, 960f, 428f, emptyList())
        assertEquals(anchor.left, card.left, .01f)
        assertEquals(0f, musicPivot(IslandPosition.Left, anchor, card), .01f)
        assertEquals(.5f, musicPivot(IslandPosition.Center, anchor, card), .01f)
    }

    @Test fun placementFollowsMeasuredClockAndDockRegardlessOfShapeOrColumnCount() {
        for (mode in 0..3) for (shape in 0..2) for (columns in 4..8) for (size in 0..2) {
            val position = IslandPosition.forClock(mode)
            val clock = Rect(64f, 30f, 384f, if (mode == 3) 58f else 237f)
            val shelf = DockSize.Shelf(540f, DockSize.tileHeight(DockSize.tileWidth(960f, columns, size, shape), shape),
                size, true, false, false, true, false)
            val capsule = requireNotNull(placeIsland(position, 960f, DockSize.TILE_INSET, shelf.top, clock, 650f, Size(302f, position.height)))
            if (mode != 3) assertEquals(247f, capsule.top, .01f)
            when (mode) {
                0 -> assertEquals(DockSize.TILE_INSET, capsule.left, .01f)
                1 -> assertEquals(960f - DockSize.TILE_INSET, capsule.right, .01f)
                2 -> assertEquals(480f, capsule.center.x, .01f)
                3 -> {
                    assertEquals(392f, capsule.left, .01f)
                    assertEquals(44f, capsule.center.y, .01f)
                    assertTrue(capsule.height <= 28f && capsule.right <= 650f)
                }
            }
            assertTrue(capsule.bottom <= shelf.top)
            val card = musicCardArea(position, capsule, 960f, shelf.top, listOf(clock))
            assertTrue(card.left <= capsule.left && card.right >= capsule.right)
            assertTrue(card.top <= capsule.top && card.bottom >= capsule.bottom)
            assertTrue(card.bottom <= shelf.top)
        }
    }

    @Test fun inlineCannotCoverNetworkOrSettingsEvenIfSpaceIsTight() {
        assertNull(placeIsland(IslandPosition.Status, 960f, 64f, 380f, Rect(64f, 20f, 610f, 48f), 652f, Size(220f,23f)))
    }

    @Test fun flipMusicFitsBelowInfoAndWithinBottomEdge() {
        for (w in listOf(960f,1280f,1920f,3840f)) {
            val h = w * 9 / 16
            val floor = flipInfoBottom(w,h)
            assertTrue(floor > h * .68f && floor + (18f + 24f + 14f) * w / 960f < h * .95f)
        }
    }

    @Test fun glassFollowsDock() {
        assertEquals(IslandMaterial.Frosted, IslandMaterial.fromDock(0))
        assertEquals(IslandMaterial.Liquid, IslandMaterial.fromDock(1))
        assertEquals(IslandMaterial.Plain, IslandMaterial.fromDock(2))
    }
}
