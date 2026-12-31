package app.orchard.tv.wallpaper

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import app.orchard.tv.system.DiskCacheBudget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.RandomAccessFile

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AerialEvictorTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun openingAnOversizedCacheEvictsTheOldestSpanBeforePlayback() {
        val directory = temporary.newFolder("aerials")
        val database = StandaloneDatabaseProvider(RuntimeEnvironment.getApplication())
        val previous = SimpleCache(directory, NoOpCacheEvictor(), database)
        val length = 400_000_000L
        try {
            write(previous, "z-first", length, timestamp = 1L)
            write(previous, "m-second", length, timestamp = 2L)
            write(previous, "a-third", length, timestamp = 3L)
            assertEquals(1_200_000_000L, previous.cacheSpace)
        } finally {
            previous.release()
        }

        var limit = 0L
        var indexedBytes = 0L
        val upgraded = SimpleCache(directory, AerialEvictor({ limit }) { bytes ->
            indexedBytes = bytes
            limit = AerialStream.cacheLimit(8_000_000_000L, bytes)
        }, database)
        try {
            assertEquals(800_000_000L, upgraded.cacheSpace)
            assertEquals(1_200_000_000L, indexedBytes)
            assertEquals(DiskCacheBudget.AERIAL_BYTES, limit)
            assertEquals(setOf("m-second", "a-third"), upgraded.keys)
            assertTrue(upgraded.isCached("m-second", 0, length))
            assertFalse(upgraded.isCached("z-first", 0, length))
        } finally {
            upgraded.release()
        }
    }

    @Test fun writingAtTheLimitKeepsRecentlyReadContent() {
        val directory = temporary.newFolder("aerials")
        val database = StandaloneDatabaseProvider(RuntimeEnvironment.getApplication())
        val cache = SimpleCache(directory, AerialEvictor({ 24L }) {}, database)
        try {
            write(cache, "first", 12, timestamp = 1L)
            write(cache, "second", 12, timestamp = 2L)
            assertTrue(cache.startReadWrite("first", 0, 12).isCached)
            assertTrue(cache.getCachedSpans("first").first().lastTouchTimestamp > 2L)
            write(cache, "third", 12)

            assertEquals(24L, cache.cacheSpace)
            assertEquals(setOf("first", "third"), cache.keys)
            assertTrue(cache.isCached("first", 0, 12))
        } finally {
            cache.release()
        }
    }

    private fun write(cache: SimpleCache, key: String, bytes: Long, timestamp: Long? = null) {
        val hole = cache.startReadWrite(key, 0, bytes)
        try {
            val generated = cache.startFile(key, 0, bytes)
            // Existing spans carry their last-use time in Media3's v3 filename.
            // Give the fixtures distinct timestamps without relying on the host's clock.
            val part = if (timestamp == null) generated else {
                val contentId = generated.name.substringBefore('.')
                File(generated.parentFile, "$contentId.0.$timestamp.v3.exo")
            }
            RandomAccessFile(part, "rw").use { it.setLength(bytes) }
            cache.commitFile(part, bytes)
        } finally {
            cache.releaseHoleSpan(hole)
        }
    }
}
