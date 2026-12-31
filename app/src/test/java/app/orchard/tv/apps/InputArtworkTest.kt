package app.orchard.tv.apps

import android.content.Intent
import app.orchard.tv.system.SourceKind
import app.orchard.tv.system.TvSource
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class InputArtworkTest {
    @Test fun sameTileReusesArtButDifferentSourcesAndRetiredPortsDoNot() {
        val app = RuntimeEnvironment.getApplication()
        val source = TvSource("qa/.Port/HW91", "HDMI", SourceKind.Hdmi, true, null, Intent())
        val first = sourceEntry(app, source)
        val refreshed = sourceEntry(app, source.copy(connected = false, intent = Intent()))
        assertSame(first.art, refreshed.art)
        assertFalse(refreshed.source!!.connected)
        val other = sourceEntry(app, source.copy(kind = SourceKind.Usb))
        assertNotSame(first.art, other.art)
        retainSourceArt(emptySet())
        assertNotSame(other.art, sourceEntry(app, other.source!!).art)
        retainSourceArt(emptySet())
    }

    @Test fun deferredInputPreservesLaunchAndUsesReadyArtworkOnNextPass() {
        val app = RuntimeEnvironment.getApplication()
        val source = TvSource("qa/.Port/HW99", "USB", SourceKind.Usb, true, null, Intent("qa.INPUT"))
        retainSourceArt(emptySet())
        try {
            val queue = mutableListOf<TvSource>()
            val first = sourceEntry(app, source) { queue += it }
            assertTrue(first.art.placeholder)
            assertEquals("qa.INPUT", first.launchIntent().action)
            assertEquals(listOf(source), queue)
            val warmed = sourceEntry(app, queue.single())
            val fresh = source.copy(connected = false, intent = Intent("qa.FRESH"))
            val next = sourceEntry(app, fresh) { fail("unchanged visual must stay warm") }
            assertSame(warmed.art, next.art)
            assertFalse(next.art.placeholder)
            assertEquals(first.key, next.key)
            assertEquals("qa.FRESH", next.launchIntent().action)
        } finally { retainSourceArt(emptySet()) }
    }

    @Test fun inputChangesInvalidateOnlyTheirOwnArtworkEvenWhenReplacingAnIdenticalFile() {
        val app = RuntimeEnvironment.getApplication()
        CustomIcons.init(app)
        val source = TvSource("qa/.Port/HW92", "HDMI", SourceKind.Hdmi, true, null, Intent())
        val other = source.copy(id = "qa/.Port/HW93")
        val key = SOURCE_KEY_PREFIX + source.id
        val bytes = java.io.ByteArrayOutputStream()
        val bitmap = android.graphics.Bitmap.createBitmap(32, 18, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.GREEN)
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes)
        bitmap.recycle()
        try {
            val original = sourceEntry(app, source)
            val second = sourceEntry(app, other)
            CustomIcons.clear("qa.test.otherapp")
            CustomIcons.changed()
            assertSame(original.art, sourceEntry(app, source).art)
            var previous = original.art
            repeat(2) {
                assertTrue(CustomIcons.save(key, bytes.toByteArray().inputStream(), app.cacheDir))
                CustomIcons.changed()
                val replacement = sourceEntry(app, source)
                assertNotSame(previous, replacement.art)
                assertSame(second.art, sourceEntry(app, other).art)
                previous = replacement.art
            }
            assertFalse(CustomIcons.save(key, byteArrayOf(1).inputStream(), app.cacheDir))
            assertSame(previous, sourceEntry(app, source).art)
            CustomIcons.clear(key)
            CustomIcons.changed()
            assertNotSame(previous, sourceEntry(app, source).art)
            assertSame(second.art, sourceEntry(app, other).art)
        } finally {
            CustomIcons.clear(key)
            retainSourceArt(emptySet())
        }
    }

    @Test fun menuCacheTracksUploadsFailuresAndRemoval() {
        val key = "qa.test.menu"
        val app = RuntimeEnvironment.getApplication()
        CustomIcons.init(app)
        CustomIcons.clear(key)
        assertEquals(false, CustomIcons.cachedPresence(key))
        val bytes = java.io.ByteArrayOutputStream()
        val bitmap = android.graphics.Bitmap.createBitmap(32, 18, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes)
        bitmap.recycle()
        try {
            assertTrue(CustomIcons.save(key, bytes.toByteArray().inputStream(), app.cacheDir))
            assertEquals(true, CustomIcons.cachedPresence(key))
            assertFalse(CustomIcons.save(key, byteArrayOf(1).inputStream(), app.cacheDir))
            assertEquals(true, CustomIcons.cachedPresence(key))
        } finally { CustomIcons.clear(key) }
        assertEquals(false, CustomIcons.cachedPresence(key))
    }

    @Test fun switchingStorageRootsResetsPresenceAndInputRevision() {
        val app = RuntimeEnvironment.getApplication()
        val second = object : android.content.ContextWrapper(app) {
            override fun getFilesDir() = java.io.File(app.cacheDir, "other-files")
        }
        val key = "input:qa/.Port/HW94"
        CustomIcons.init(app)
        CustomIcons.clear(key)
        val first = CustomIcons.inputRevision(key)
        CustomIcons.init(app)
        assertSame(first, CustomIcons.inputRevision(key))
        assertEquals(false, CustomIcons.cachedPresence(key))
        try {
            CustomIcons.init(second)
            assertNull(CustomIcons.cachedPresence(key))
            assertNotSame(first, CustomIcons.inputRevision(key))
        } finally { CustomIcons.init(app) }
    }

    @Test fun oldInputPictureNamesRemainReadable() {
        val key = "input:qa/.Port/HW91"
        val hash = java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val app = RuntimeEnvironment.getApplication()
        CustomIcons.init(app)
        val old = java.io.File(app.filesDir, "icons/input-$hash.png")
        try {
            old.parentFile!!.mkdirs()
            old.writeBytes(byteArrayOf(0))
            assertTrue(CustomIcons.has(key))
            assertEquals(old.lastModified(), CustomIcons.stamp(key))
        } finally {
            old.delete()
        }
    }
}
