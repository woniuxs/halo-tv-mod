package app.orchard.tv.lite

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
class LightGlassTest {
    @Test fun aLateBlurCannotExposeTheDockHalfwayThroughTheFade() {
        val panel = ControlCenterFrost.Backdrop()
        val output = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val frame = ControlCenterFrost.diffuse(Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888))
        // Measure coverage alone so this test also catches a flash over bright video frames.
        for (opacity in listOf(1f, .7f, .35f)) {
            fun draw(progress: Float, image: Bitmap?) {
                output.eraseColor(Color.TRANSPARENT)
                panel.draw(canvas, 320f, 180f, opacity, image, progress, false)
            }
            draw(.9f, null)
            val base = IntArray(320) { Color.alpha(output.getPixel(it, 100)) }
            assertEquals(0, base[0])
            assertEquals((opacity * 255).toInt().toDouble(), base[300].toDouble(), 1.0)
            for (step in 0..20) {
                draw(step / 20f, frame)
                for (x in 0 until 320 step 3) {
                    val drift = kotlin.math.abs(base[x] - Color.alpha(output.getPixel(x, 100)))
                    assertTrue("alpha drift $drift at x=$x, progress=$step", drift <= 4)
                }
            }
        }
        output.eraseColor(Color.TRANSPARENT)
        panel.draw(canvas, 320f, 180f, 1f, frame, 1f, true)
        assertTrue(Color.alpha(output.getPixel(300, 90)) in 238..249)
    }

    @Test fun glassNeedsWindowCaptureAndSpareCapacity() {
        for (budget in ResourceBudget.entries) {
            assertTrue(budget.staticGlass(true, 25, 8))
            assertTrue(budget.staticGlass(false, 36, 4))
            assertTrue(budget.staticGlass(true, 36, 2))
            assertEquals(budget == ResourceBudget.SMALL, budget.staticGlass(true, 26, 4))
        }
    }
    @Test fun headerWeatherCountersAndShortcutsOnlyReadTheirOwnAreas() {
        val photo = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        photo.eraseColor(Color.WHITE)
        Canvas(photo).drawRect(50f, 0f, 100f, 50f, Paint().apply { color = Color.BLACK })
        fun zone(x: Float, y: Float) = DesktopText.Area(x, y, x + .36f, y + .36f)
        val samples = DesktopText.samples(photo, zone(0f, 0f), zone(0f, .6f), zone(.6f, 0f), zone(.6f, .6f), 0)
        val colors = DesktopText.colors(samples)
        assertFalse(DesktopText.light(colors.main))
        assertTrue(DesktopText.light(colors.metrics))
        assertFalse(DesktopText.light(colors.toolbar))
        for (mode in 0..2) {
            val manual = DesktopText.fixed(mode)
            assertEquals(DesktopText.ink(mode), manual.main)
            assertEquals(manual.main, manual.metrics)
            assertEquals(manual.main, manual.toolbar)
        }
        photo.recycle()
        assertNull(DesktopText.samples(photo, null, null, zone(0f, 0f), null, 0).metrics)
    }
    @Test fun isolatedFlashDoesNotChangeOtherZonesOrResetTheirHistory() {
        val initial = DesktopText.Samples(Color.WHITE, Color.BLACK, Color.BLACK)
        val filter = DesktopText.StableZones(initial)
        val before = DesktopText.colors(initial)
        assertEquals(before, filter.update(initial.copy(metrics = Color.WHITE, toolbar = Color.WHITE), 1000))
        val next = filter.update(initial.copy(metrics = Color.WHITE), 3500)
        assertEquals(before.main, next.main)
        assertEquals(before.toolbar, next.toolbar)
        assertFalse(DesktopText.light(next.metrics))
    }
    @Test fun singleLensKeepsCornersClearInBothModes() {
        for (flat in listOf(true, false)) {
            val image = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888)
            ControlCenterFrost.Lens(120, 80, 2f, flat).draw(Canvas(image), 40f)
            assertEquals(0, image.getPixel(1, 1))
            assertTrue(Color.alpha(image.getPixel(60, 40)) in 30..80)
            assertEquals(flat, image.getPixel(60, 2) == image.getPixel(60, 76))
        }
    }
    @Test fun staticVeilPreservesLeftEdgeAndProtectsRightOnBrightWallpaper() {
        val image = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        Canvas(image).drawPaint(Paint().apply { shader = ControlCenterFrost.veil(960f) })
        assertTrue(Color.alpha(image.getPixel(0, 20)) < 20)
        assertTrue(Color.alpha(image.getPixel(580, 20)) > 195)
    }
    @Test fun upgradeRetiresOnlyPrivateFontDownloads() {
        val ctx = RuntimeEnvironment.getApplication()
        val keep = java.io.File(ctx.filesDir, "my-photos").apply { mkdirs() }
        val picture = java.io.File(keep, "a.jpg").apply { writeText("kept") }
        val dirs = listOf("misans", "misans.tmp").map { name ->
            java.io.File(ctx.filesDir, name).also { it.mkdirs(); java.io.File(it, "enabled").createNewFile() }
        }
        repeat(2) { removeRetiredDisplayChoices(ctx) }
        assertTrue(dirs.none { it.exists() })
        assertEquals("kept", picture.readText())
    }
}
