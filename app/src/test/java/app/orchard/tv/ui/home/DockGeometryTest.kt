package app.orchard.tv.ui.home

import androidx.compose.ui.unit.dp
import app.orchard.tv.settings.DockSize
import app.orchard.tv.settings.FocusStyle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DockGeometryTest {
    @Test fun sharingFirstPageNeverChangesTheScrollTargetOrDockRow() {
        for (columns in 4..10) for (shape in 0..2) for (single in listOf(true, false)) {
            for (size in 0..2) for (names in listOf(true, false)) {
                val m = GridMetrics(960.dp, 540.dp, columns, single, names, false, true, true, false, size, shape)
                for (row in 0..14) {
                    val page = m.viewportRow(row)
                    if (row < m.shelfRows || row >= m.shelfRows + m.track.firstRows) assertEquals(row, page)
                    else assertEquals(m.shelfRows, page)
                    for (total in listOf(row + 1, 15)) {
                        assertEquals(m.scrollFor(row - m.shelfRows + 1, total),
                            m.scrollFor(page - m.shelfRows + 1, total))
                    }
                }
            }
        }
    }

    @Test fun wideFrameWithNamesKeepsFiniteTilesEvenWithoutZoom() {
        for (h in listOf(56f,81f,123f)) {
            val target = DockSize.captionZoom(DockSize.FOCUS_SCALE,h,true)
            for (axis in listOf(0f,h,1.78f*h)) {
                for (scale in listOf(.95f,1f,target)) {
                    val value = tileAxisZoom(axis,scale,target)
                    assertTrue(value.isFinite() && value > 0f)
                    if (target == 1f) assertEquals(scale,value,0f)
                }
            }
        }
    }

    private fun metrics(columns: Int, size: Int, oneRow: Boolean = true, names: Boolean = false,
                        plate: Boolean = true, peek: Boolean = false, height: Float = 540f) =
        GridMetrics(960.dp, height.dp, columns, oneRow, names, peek, plate, true, false, size)

    @Test fun firstDescentDoesNotMoveDistantRowsOrDropVisibleRows() {
        for (columns in 4..8) for (size in 0..2) for (single in listOf(true, false)) {
            val m = metrics(columns, size, single, names = true)
            for (row in 0..15) {
                val i = row * columns
                val y = minOf(m.slot(i, false).second, m.slot(i, true).second)
                if (m.needsReveal(i) || y - m.scrollFor(1, 16) - m.tileH <= m.screenH)
                    assertTrue(m.movesWithShelf(i))
            }
            assertFalse(m.movesWithShelf(15 * columns))
        }
    }

    @Test fun sixColumnPaddingCentersEveryTileSize() {
        for (columns in 4..8) {
            val m = metrics(columns, 1)
            assertEquals(832f, columns * m.tileW.value + (columns - 1) * m.gap.value, .001f)
            assertEquals(64f, m.margin.value, 0f)
            assertEquals(32f, m.dockInset.value, 0f)
            assertEquals(64f, m.statusInset.value, 0f)
            assertEquals(64f, m.headerMargin.value, 0f)
            assertEquals(20f, m.platePadV.value, .001f)
            assertEquals(503f, (m.plateTop + m.plateHeight).value, .001f)
            assertEquals((m.plateHeight - m.tileH).value / 2f, m.platePadV.value, .001f)
            assertEquals(503f - m.platePadV.value - m.tileH.value, m.topRowY.value, .001f)
        }
    }

    @Test fun onlyIconsAndHeightScaleWhileTheDockStaysCenteredAndFocusStaysOnScreen() {
        for (columns in 4..8) for (size in 0..2) {
            val m = metrics(columns, size)
            val scale = floatArrayOf(.9f, 1f, 1.1f)[size]
            if (size > 0) assertTrue(metrics(columns, size - 1).tileW < m.tileW)
            assertEquals(832f, columns * m.tileW.value + (columns - 1) * m.gap.value, .001f)
            assertEquals(896f, (m.dockRight - m.dockInset).value, .001f)
            assertEquals(960f, (m.dockRight + m.dockInset).value, .001f)
            val first = m.slot(0, true).first.value
            val last = m.slot(columns - 1, true).first.value
            assertEquals(40f * scale, (m.plateHeight - m.tileH).value, .001f)
            val ring = 9f * DockSize.FOCUS_SCALE
            assertTrue(first > ring)
            assertTrue(last + m.tileW.value + ring < 960f)
        }
    }

    @Test fun changingColumnsFitsThePlateWithoutChangingInsetsOrRestingBottom() {
        for (size in 0..2) for (oneRow in listOf(false, true)) for (peek in listOf(false, true))
            for (names in listOf(false, true)) for (height in listOf(540f, 720f)) {
                val base = metrics(6, size, oneRow, names, peek = peek, height = height)
                var previous = Float.MAX_VALUE
                for (columns in 4..8) {
                    val m = metrics(columns, size, oneRow, names, peek = peek, height = height)
                    assertEquals(base.dockInset, m.dockInset)
                    assertEquals(base.dockRight, m.dockRight)
                    assertEquals(base.platePadV.value, m.platePadV.value, .001f)
                    assertEquals((base.plateHeight - base.tileH * (if (oneRow) 1 else 2)).value,
                        (m.plateHeight - m.tileH * (if (oneRow) 1 else 2)).value, .001f)
                    assertEquals((base.plateTop + base.plateHeight - base.shelfLift).value,
                        (m.plateTop + m.plateHeight - m.shelfLift).value, .001f)
                    assertTrue(m.tileW.value < previous)
                    previous = m.tileW.value
                    if (!oneRow) {
                        val ringBottom = m.topRowY.value + m.tileH.value * 1.10f + 9f * DockSize.FOCUS_SCALE
                        assertTrue(ringBottom < m.slot(columns, true).second.value)
                    } else if (peek) {
                        assertEquals(height - 12f, m.slot(columns, true).second.value, .001f)
                    }
                }
            }
    }

    @Test fun cornerInformationAndStatusGroupFollowTheirDockAnchorsAtEverySize() {
        for (columns in 4..8) for (size in 0..2) {
            val m = metrics(columns, size)
            val first = m.slot(0, true).first
            val last = m.slot(columns - 1, true).first + m.tileW
            assertEquals(first.value, m.margin.value, .001f)
            assertEquals(last.value, 960f - m.margin.value, .001f)
            assertEquals(m.headerMargin.value, m.statusInset.value, .001f)
            assertEquals(64f, m.headerMargin.value, .001f)
            assertEquals(64f, m.statusInset.value, .001f)
        }
    }

    @Test fun focusedEndTilesStayAlignedAndRingClearsTheNeighborsForEveryShape() {
        for (shape in 0..2) for (columns in DockSize.columns(shape)) for (size in 0..2) {
            val m = GridMetrics(960.dp, 540.dp, columns, true, false, false, true, true, false, size, shape)
            assertEquals(m.margin, m.headerMargin)
            assertEquals(m.margin, m.statusInset)
            assertEquals(960.dp - m.margin, m.headerRight)
            val w = m.tileW.value
            assertEquals(if (shape == 0) w * 9 / 16 else w, m.tileH.value, .001f)
            assertEquals(1.20f, app.orchard.tv.settings.TvMotion.Natural.zoom(columns - 1, columns), 0f)
            assertEquals(1.09f, app.orchard.tv.settings.TvMotion.Natural.zoom(columns, columns), 0f)
            assertEquals(896f, (m.dockRight - m.dockInset).value, .001f)
            assertTrue(m.gap.value >= w * .2f + 12.99f)
            for (style in FocusStyle.entries) for (focus in 0 until columns) {
                val scale = 1.20f
                assertEquals(scale, m.focusZoom(focus, style), .001f)
                var previous = 0f
                for (i in 0 until columns) {
                    val on = i == focus
                    val dx = if (on) m.focusedShift(i, style).value else 0f
                    val center = m.slot(i, true).first.value + w / 2 + dx
                    val radius = w * (if (on) scale else 1f) / 2
                    if (i == 0) assertEquals(m.slot(0,true).first.value, center - radius, .001f)
                    if (i == columns - 1) assertEquals(960f - m.slot(0,true).first.value, center + radius, .001f)
                    val clearance = if (on || i - 1 == focus) 9f * 1.20f else 0f
                    assertTrue("shape=$shape columns=$columns size=$size focus=$focus i=$i", center - radius - previous > clearance)
                    previous = center + radius
                }
            }
        }
    }

    @Test fun twoRowHeaderClearsBothTheSelectedTileAndTheLiftedPlate() {
        for (columns in 4..8) for (size in 0..2) for (shape in 0..2) for (names in listOf(true, false)) {
            val m = GridMetrics(960.dp, 540.dp, columns, false, names, false, true, true, false, size, shape)
            val reserved = DockSize.headerClearance(m.shelfLift.value, true, true, m.tileW.value,
                m.tileH.value, if (names) 0f else m.bubbleRoom.value)
            val floor = m.plateTop.value - reserved
            assertTrue(floor <= m.plateTop.value - m.shelfLift.value - 7.99f)
            assertTrue(floor < m.plateTop.value - .09f * m.tileW.value)
            assertTrue(DockSize.centeredClockTop(floor) + 70f < floor)
        }
    }

    @Test fun dockCentersOnlyCompactShapesWhileTheGridKeepsLeftAlignment() {
        for (size in 0..2) for (shape in 0..2) for (columns in DockSize.columns(shape)) {
            for (count in 1..columns) {
                val m = GridMetrics(960.dp, 540.dp, columns, true, true, false, true, true, false, size, shape, count)
                val x = m.slot(0, true).first.value
                val end = m.slot(count - 1, true).first.value + m.tileW.value
                assertEquals(896f, (m.dockRight - m.dockInset).value, .001f)
                assertEquals(64f, m.headerMargin.value, .001f)
                assertEquals(64f, m.slot(0, false).first.value, .001f)
                assertEquals(64f, m.slot(columns, false).first.value, .001f)
                if (shape == 0) assertEquals(64f, x, .001f)
                else {
                    assertEquals(m.tileH, m.tileW)
                    assertEquals(960f - x, end, .001f)
                }
                for (i in 1 until count) {
                    val stride = (m.slot(i,true).first - m.slot(i-1,true).first).value
                    assertTrue(stride > m.tileW.value * 1.20f + 10.4f)
                }
            }
        }
    }

    @Test fun wideArtworkFitsInsideTheRoundMaskWithoutStretching() {
        val ratio = DockSize.artScale(96, 96, 320, 180, 2)
        assertEquals(96f * 96f, ratio * ratio * (320 * 320 + 180 * 180), .01f)
        assertEquals(.3f, DockSize.artScale(96, 96, 320, 180, 1), .001f)
    }

    @Test fun statusUsesTheConfiguredRightEdgeEvenWhenOnlyOneAppRemains() {
        for (columns in 4..8) for (size in 0..2) for (plate in listOf(false, true)) {
            val m = metrics(columns, size, plate = plate)
            assertEquals((960.dp - m.headerMargin).value, m.headerRight.value, .001f)
            assertEquals((m.slot(columns - 1, true).first + m.tileW).value, 960f - m.margin.value, .001f)
            for (count in 1 until columns) {
                assertTrue(m.slot(count - 1, true).first + m.tileW < m.headerRight)
            }
        }
    }

    @Test fun twoRowLayoutsAndAllNamesCanScrollWithoutLosingBottomRow() {
        for (height in listOf(540f, 720f)) for (columns in 4..8) for (size in 0..2)
            for (plate in listOf(false, true)) for (names in listOf(false, true)) {
                val m = metrics(columns, size, oneRow = false, names = names && plate, plate = plate, height = height)
                val lastBottom = m.slot(columns * 2 - 1, true).second.value + m.tileH.value - m.shelfLift.value
                assertTrue("size=$size columns=$columns names=$names", lastBottom + m.firstGap.value <= height - 29.9f)
                assertTrue(m.collapse.value > 0f)
                val next = m.scrollFor(2, 5).value
                assertTrue(next > 0f)
                assertTrue(m.slot(columns * 2, false).second.value - next >= 0f)
            }
    }
}
