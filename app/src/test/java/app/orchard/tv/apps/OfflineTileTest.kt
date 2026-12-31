package app.orchard.tv.apps

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class OfflineTileTest {
    @org.junit.Before fun startWithThisTestsFiles() {
        // The Robolectric sandbox can retain the singleton across application instances.
        org.robolectric.util.ReflectionHelpers.setStaticField(IconLibrary::class.java, "dir", null)
        org.robolectric.util.ReflectionHelpers.setStaticField(IconLibrary::class.java, "prefs", null)
        org.robolectric.util.ReflectionHelpers.setStaticField(IconLibrary::class.java, "index", emptyMap<String, List<IconLibrary.Choice>>())
    }

    @Test fun compactBannersFillSmoothGradientsButRespectCornerLabels() {
        val src = android.graphics.Bitmap.createBitmap(320, 180, android.graphics.Bitmap.Config.ARGB_8888)
        val brush = android.graphics.Paint().apply {
            shader = android.graphics.LinearGradient(0f, 0f, 320f, 0f, 0xFFB04276.toInt(),
                0xFF1265DE.toInt(), android.graphics.Shader.TileMode.CLAMP)
        }
        val canvas = android.graphics.Canvas(src)
        canvas.drawPaint(brush)
        brush.shader = null
        brush.color = android.graphics.Color.WHITE
        canvas.drawRect(110f, 50f, 210f, 130f, brush)
        for (shape in 1..2) {
            assertTrue(compactArtScale(src, 96, 96, shape) > .45f)
            val target = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
            val outline = android.graphics.Path().apply { addCircle(48f, 48f, 48f, android.graphics.Path.Direction.CW) }
            drawTileArtwork(target, src, shape, outline)
            assertEquals(0, target.getPixel(0, 0))
            assertEquals(android.graphics.Color.WHITE, target.getPixel(48, 48))
            assertTrue((0..47).any { target.getPixel(it, 8) ushr 24 in 1..254 })
        }
        canvas.drawRect(0f, 0f, 22f, 22f, brush)
        for (shape in 1..2) {
            assertEquals(app.orchard.tv.settings.DockSize.artScale(96, 96, 320, 180, shape),
                compactArtScale(src, 96, 96, shape), .001f)
        }
    }

    @Test fun compactArtworkUsesBlankMarginsButKeepsBadgesAndWordmarks() {
        val src = android.graphics.Bitmap.createBitmap(320, 180, android.graphics.Bitmap.Config.ARGB_8888)
        src.eraseColor(android.graphics.Color.BLACK)
        val brush = android.graphics.Paint().apply { color = android.graphics.Color.WHITE }
        val canvas = android.graphics.Canvas(src)
        canvas.drawRect(100f, 40f, 220f, 140f, brush)
        val square = compactArtScale(src, 96, 96, 1)
        val circle = compactArtScale(src, 96, 96, 2)
        assertTrue(square > .4f && circle > .4f && circle <= square)
        assertTrue(square <= 96f / 180f)
        canvas.drawRect(0f, 0f, 20f, 20f, brush)
        for (shape in 1..2) {
            assertEquals(app.orchard.tv.settings.DockSize.artScale(96, 96, 320, 180, shape),
                compactArtScale(src, 96, 96, shape), .001f)
        }
        assertFalse(src.isRecycled)
    }

    @Test fun sharedOfflineArtYieldsToADownloadAndReturnsAfterRemoval() {
        val context = RuntimeEnvironment.getApplication()
        val dir = java.io.File(context.filesDir, "library").apply { mkdirs() }
        val pkg = "com.tcl.qiyiguo"
        java.io.File(dir, "index.json").writeText("""{"icons":{"com.tcl.qiyiguo":"p/selected.png"}}""")
        IconLibrary.init(context)
        val reference = requireNotNull(IconLibrary.pictureBytes("com.gitvdemo.video")).second
        assertArrayEquals(reference, requireNotNull(IconLibrary.pictureBytes(pkg)).second)
        val custom = android.graphics.Bitmap.createBitmap(80, 45, android.graphics.Bitmap.Config.ARGB_8888)
        val file = java.io.File(dir, "selected.png")
        file.outputStream().use { assertTrue(custom.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
        assertEquals(80, requireNotNull(IconLibrary.load(pkg)).width)
        assertEquals("image/png", IconLibrary.pictureBytes(pkg)?.first)
        assertTrue(file.delete())
        assertArrayEquals(reference, requireNotNull(IconLibrary.pictureBytes(pkg)).second)
    }

    @Test fun tileSampleUsesTheFocusedWidth() {
        assertEquals(4, tileSample(1920, 1080, 352))
        assertEquals(2, tileSample(1920, 1080, 704))
        assertEquals(1, tileSample(128, 72, 352))
    }

    @Test fun offlineArtworkHonorsOwnArtAndIsAvailableToThePhone() {
        IconLibrary.init(RuntimeEnvironment.getApplication())
        val pkg = "com.tcl.qiyiguo"
        assertTrue(IconLibrary.has(pkg))
        val tile = requireNotNull(IconLibrary.load(pkg))
        val size = when { TileArtFactory.W <= 320 -> 320; TileArtFactory.W <= 352 -> 352; else -> 640 }
        assertEquals(size, tile.width)
        assertEquals(size * 9 / 16, tile.height)
        val original = requireNotNull(IconLibrary.pictureBytes(pkg)).second
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(original, 0, original.size, bounds)
        assertEquals(640, bounds.outWidth)
        assertEquals(360, bounds.outHeight)
        assertEquals("image/webp", IconLibrary.pictureBytes(pkg)?.first)
        IconLibrary.choose(pkg, IconLibrary.Pick.Own)
        assertNull(IconLibrary.load(pkg))
        IconLibrary.choose(pkg, IconLibrary.Pick.Library)
        assertNotNull(IconLibrary.load(pkg))
        assertNull(IconLibrary.load("unrelated.app"))
    }
}
