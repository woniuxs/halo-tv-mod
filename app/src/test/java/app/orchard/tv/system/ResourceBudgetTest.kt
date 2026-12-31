package app.orchard.tv.system

import org.junit.Assert.*
import org.junit.Test

class ResourceBudgetTest {
    @Test fun previewHasItsOwnBoundedBudget() {
        assertEquals(8, ResourceBudget.SMALL.galleryReadAheadMb)
        for (budget in ResourceBudget.values()) {
            assertTrue(budget.galleryReadAheadMb in 8..12)
            assertTrue(budget.galleryReadAheadMb < budget.wallpaperReadAheadMb(24))
        }
    }
    @Test fun smallHeapOrLowRamOverridesPhysicalRam() {
        assertEquals(ResourceBudget.SMALL, ResourceBudget.select(true, 512, 4096))
        assertEquals(ResourceBudget.SMALL, ResourceBudget.select(false, 128, 4096))
        assertEquals(ResourceBudget.SMALL, ResourceBudget.select(false, 256, 1536))
    }
    @Test fun unknownMemoryNeverOptsIntoExpensiveCaches() {
        assertEquals(ResourceBudget.NORMAL, ResourceBudget.select(false, 512, 0))
        assertEquals(ResourceBudget.NORMAL, ResourceBudget.select(false, 256, 4096))
        assertEquals(ResourceBudget.ROOMY, ResourceBudget.select(false, 512, 4096))
        assertEquals(16, ResourceBudget.SMALL.wallpaperReadAheadMb(48))
        assertEquals(12, ResourceBudget.SMALL.wallpaperReadAheadMb(12))
        assertEquals(32, ResourceBudget.NORMAL.wallpaperReadAheadMb(48))
        assertEquals(48, ResourceBudget.ROOMY.wallpaperReadAheadMb(48))
        assertTrue(ResourceBudget.SMALL.focusAfterMs < ResourceBudget.NORMAL.focusAfterMs)
        assertTrue(ResourceBudget.NORMAL.parkedPlayerMs < ResourceBudget.ROOMY.parkedPlayerMs)
    }
}
