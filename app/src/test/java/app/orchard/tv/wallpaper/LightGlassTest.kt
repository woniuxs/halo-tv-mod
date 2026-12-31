package app.orchard.tv.wallpaper

import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.settings.removeRetiredDisplayChoices
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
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

    @Test fun reversingTheHandoffDrawsOneLayerAndReleasesTheTint() {
        val panel = ControlCenterFrost.Backdrop()
        val output = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val canvas = object : Canvas(output) {
            var calls = 0
            override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
                calls++
                assertTrue(dst.left in 123f..135f)
                super.drawBitmap(bitmap, src, dst, paint)
            }
            override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
                calls++
                super.drawRect(left, top, right, bottom, paint)
            }
        }
        val sample = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        sample.eraseColor(Color.MAGENTA)
        ControlCenterFrost.diffuse(sample)
        val clear = sample.getPixel(260, 60)
        val tint = Color.rgb(22, 19, 31)
        for (step in listOf(0f, .2f, .8f, .1f, 1f, .5f, 0f, 1f)) {
            output.eraseColor(Color.TRANSPARENT)
            canvas.calls = 0
            panel.draw(canvas, 640f, 360f, 1f, sample, step, false)
            assertEquals(1, canvas.calls)
            assertEquals(Color.TRANSPARENT, output.getPixel(110, 120))
            val actual = output.getPixel(520, 120)
            assertEquals(255, Color.alpha(actual))
            for (shift in listOf(0, 8, 16)) {
                fun channel(c: Int) = (c ushr shift) and 255
                val expected = channel(tint) * (1f - step) + channel(clear) * step
                assertEquals(expected, channel(actual).toFloat(), 2f)
            }
        }
        sample.recycle()
        panel.draw(canvas, 640f, 360f, 1f, sample, 1f, false)
        assertEquals(tint, output.getPixel(520, 120))
    }

    @Test fun desktopAndProfileFitWithoutHidingTheBottomAction() {
        with(app.orchard.tv.ui.components.HaloSettingsMaterial) {
            val remaining = 540 - 30 - 25 - 62 - 40
            for (tab in 0..2) {
                assertEquals(84, dockPreviewHeight(tab))
                assertTrue(41 + 14 + dockPreviewHeight(tab) + 11 + 2 * inset + 5 * rowHeight <= remaining)
            }
            for (remove in listOf(false, true)) {
                val rows = if (remove) 5 else 4
                assertTrue(profilePreviewHeight(remove) + 11 + 2 * inset + rows * rowHeight <= remaining)
            }
            assertEquals(groupRadius, inset + rowRadius, .01f)
        }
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
    @Test fun controlRimsStaySoftAcrossCapsulesCirclesAndVerticalMeters() {
        for ((w, h) in listOf(132 to 132, 132 to 286, 440 to 80, 740 to 62)) {
            val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val lens = ControlCenterFrost.Lens(w, h, 2f, false)
            lens.draw(Canvas(image), minOf(w, h) / 2f)
            for (x in 0 until w) for (y in 0 until h) {
                assertTrue("hard edge at $x,$y", Color.alpha(image.getPixel(x, y)) < 180)
            }
            assertTrue(Color.alpha(image.getPixel(w / 2, 0)) > Color.alpha(image.getPixel(w / 2, h / 2)))
        }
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
