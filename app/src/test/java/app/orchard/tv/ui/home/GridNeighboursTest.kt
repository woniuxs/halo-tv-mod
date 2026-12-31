package app.orchard.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class GridNeighboursTest {
    @Test fun horizontalWrapNeverCrossesRowsOrTargetsEmptyCells() {
        for (width in 4..10) for (count in 0..65) for (i in -1..count) {
            val actual = mutableListOf<Int>()
            gridNeighbours(i, count, width, { actual.add(it) }, { actual.add(it) },
                { actual.add(it) }, { actual.add(it) })
            val expected = mutableListOf<Int>()
            if (i in 0 until count) {
                val row = (0 until count).filter { it / width == i / width }
                expected += if (i == row.first()) row.last() else i - 1
                expected += if (i == row.last()) row.first() else i + 1
                if (i >= width) expected += i - width
                if (i / width < (count - 1) / width) expected += minOf(i + width, count - 1)
            }
            assertEquals(expected, actual)
        }
    }
}
