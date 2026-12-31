package app.orchard.tv.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiskCacheBudgetTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun create(directory: File, name: String, stamp: Long) = File(directory, name).apply {
        writeBytes(ByteArray(8))
        check(setLastModified(stamp))
    }

    @Test fun removesOldestGeneratedTilesUntilWithinBudget() {
        val directory = temporary.newFolder("tiles")
        val now = System.currentTimeMillis()
        val recent = create(directory, "a.recent.tile", now)
        val old = create(directory, "z.old.tile", now - 8_000)
        val middle = create(directory, "m.middle.tile", now - 4_000)
        val other = create(directory, "other.png", now - 12_000)

        DiskCacheBudget.trimTiles(directory, "tile", limit = 16)

        assertFalse(old.exists())
        assertTrue(recent.exists())
        assertTrue(middle.exists())
        assertTrue(other.exists())
    }

    @Test fun onlyStaleStagingIsRemovedOnStartup() {
        val cache = temporary.newFolder("cache")
        val now = System.currentTimeMillis()
        val stale = now - 2 * 60 * 60_000L
        val abandoned = create(cache, "upload123.bin", stale)
        val multipart = create(cache, "NanoHTTPD-456", stale)
        val preview = create(cache, "bing-saver-789.part", stale)
        val active = create(cache, "upload999.bin", now)
        val updates = File(cache, "updates").apply { mkdir() }
        val installed = create(updates, "aerial.apk", stale)
        val movie = create(temporary.newFolder("photos"), "wallpaper.jpg", stale)
        val keptImage = create(cache, "bing-saver-current.jpg", stale)
        val mediaCache = File(cache, "aerials").apply { mkdir() }
        val span = create(mediaCache, "1.2.3.v3.exo", stale)

        assertEquals(24L, DiskCacheBudget.clearStaleTemporaryFiles(cache, now))
        assertFalse(abandoned.exists())
        assertFalse(multipart.exists())
        assertFalse(preview.exists())
        listOf(active, installed, movie, keptImage, span).forEach { assertTrue(it.exists()) }
    }
}
