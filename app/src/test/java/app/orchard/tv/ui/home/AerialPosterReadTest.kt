package app.orchard.tv.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class AerialPosterReadTest {
    @Test fun behindAppNeverOpensARetriever() {
        for (allowed in listOf(true, false)) {
            assertEquals(PosterRead.Software, aerialPosterRead(true, false, false, allowed))
            assertEquals(PosterRead.Reuse, aerialPosterRead(true, false, true, allowed))
            assertEquals(PosterRead.Reuse, aerialPosterRead(true, true, false, allowed))
        }
    }
    @Test fun foregroundHonoursExistingFirmwareExclusions() {
        assertEquals(PosterRead.System, aerialPosterRead(false, false, false, true))
        assertEquals(PosterRead.Software, aerialPosterRead(false, false, false, false))
    }
}
