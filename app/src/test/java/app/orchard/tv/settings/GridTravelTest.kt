package app.orchard.tv.settings

import org.junit.Assert.*
import org.junit.Test

class GridTravelTest {
    @Test fun allNamedDockPresetsKeepMatchingInsetsAfterPixelRounding() {
        for (shape in 0..2) for (columns in DockSize.columns(shape)) for (size in 0..2) {
            val tile = DockSize.tileHeight(DockSize.tileWidth(960f,columns,size,shape),shape)
            for (single in listOf(false,true)) for (width in listOf(960,1280,1920,3840)) {
                val shelf = DockSize.Shelf(540f,tile,size,single,true,false,true,false)
                fun px(y: Float) = kotlin.math.round(y*width/960f).toInt()
                val bottom = shelf.tileInset + (if (single) 0f else shelf.second) + tile +
                    DockSize.LABEL_GAP + DockSize.LABEL_HEIGHT
                assertTrue(kotlin.math.abs(px(shelf.tileInset) - (px(shelf.height) - px(bottom))) <= 1)
            }
        }
    }

    @Test fun dockReservesEqualInsetsAboveIconsAndBelowNames() {
        for (size in 0..2) for (single in listOf(true, false)) for (tile in listOf(62f, 86f, 104f)) {
            val shelf = DockSize.Shelf(540f, tile, size, single, true, false, true, false)
            for (wide in listOf(false, true)) {
                val zoom = DockSize.captionZoom(DockSize.FOCUS_SCALE, tile, wide)
                val border = if (wide) 8f else 2f
                assertTrue(DockSize.LABEL_GAP + DockSize.captionTravel(tile, zoom) - (zoom - 1f) * tile / 2f - border >= 1.99f)
                assertEquals(1f, DockSize.captionZoom(1f, tile, wide), 0f)
            }
            val lastIconBottom = shelf.tileInset + tile + (if (single) 0f else shelf.second)
            val nameBottom = lastIconBottom + DockSize.LABEL_GAP + DockSize.LABEL_HEIGHT
            assertEquals(shelf.tileInset, shelf.height - nameBottom, .001f)
        }
        assertEquals(0f, DockSize.Shelf(540f, 86f, 1, true, false, false, true, false).namesHeight, 0f)
    }

    @Test fun burstAndReversalKeepInputIndependent() {
        val motion = TvMotion.Natural
        assertEquals(228, motion.travel(1f, false))
        assertEquals(128, motion.travel(1f, true))
        assertEquals(114, motion.travel(.5f, false))
        assertEquals(0, TvMotion.Off.travel(1f, true, true))
        val load = TvMotion.Load()
        repeat(2) { load.observe(34_000_000, 100L) }
        assertFalse(load.busy(100))
        load.observe(34_000_000, 120)
        assertEquals(168, motion.travel(1f, false, load.busy(200)))
        assertFalse(load.busy(3120))
    }
    @Test fun savedShortcutDestinationsSurviveRegrouping() {
        for (lite in listOf(false, true)) {
            assertEquals(2, SettingsGroups.rail(2, lite))
            assertEquals(2, SettingsGroups.labels(2, lite).size)
            assertEquals(1, SettingsGroups.labels(if (lite) 7 else 0, lite).size)
            for ((category,page) in listOf(2 to 0, 2 to 1, (if (lite) 7 else 0) to 0, 9 to 1, 1 to 2, (if (lite) 11 else 10) to 0)) {
                val rail = SettingsGroups.rail(category, lite)
                val index = SettingsGroups.tab(category, page, lite)
                assertTrue(index in SettingsGroups.labels(rail, lite).indices)
                assertEquals(category to page, SettingsGroups.destination(rail, index, lite))
            }
        }
    }
}
