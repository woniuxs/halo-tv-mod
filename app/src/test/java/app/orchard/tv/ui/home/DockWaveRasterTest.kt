package app.orchard.tv.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.geometry.Size
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DockWaveRasterTest {
    @Test fun firstAndLastSlotGlideAndAnInterruptedMoveResumesFromThePaintedBounds() {
        val b = BubbleBounds()
        b.place(200f, 120f, 260f, 1f)
        b.place(64f, 90f, 120f, 0f)
        assertEquals(200f, b.left, 0f)
        assertEquals(260f, b.tip, 0f)
        b.place(64f, 90f, 120f, .5f)
        assertEquals(132f, b.left, 0f)
        assertEquals(237f, b.right, 0f)
        b.place(806f, 90f, 840f, 0f)
        assertEquals(132f, b.left, 0f)
        assertEquals(190f, b.tip, 0f)
        b.place(806f, 90f, 840f, 1f)
        assertEquals(896f, b.right, 0f)
    }

    private val wave = DockFocusWave()

    @Test fun longBubbleStaysOnScreenWithItsTipOverTheFirstAndLastTile() {
        val bubble = DockNameBubble(RuntimeEnvironment.getApplication(), 1f)
        val frost = Bitmap.createBitmap(96, 54, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val label = "自定义应用名称".repeat(12)
        val bitmap = Bitmap.createBitmap(960, 44, Bitmap.Config.ARGB_8888)
        for (center in listOf(92f, 480f, 868f)) {
            bitmap.eraseColor(Color.TRANSPARENT)
            bubble.draw(Canvas(bitmap), label, center, 315f, 960f, 540f, frost)
            for (x in 0 until 960) {
                if (x < 22 || x > 937) assertEquals(0, bitmap.getPixel(x, 18))
                if (abs(x - center) > 12) assertEquals(0, bitmap.getPixel(x, 41))
            }
            assertTrue(Color.alpha(bitmap.getPixel(center.toInt(), 41)) > 100)
        }
    }

    private fun layer(): Bitmap {
        val g = DOCK_GUTTER
        val b = Bitmap.createBitmap(840 + 2 * g, 104 + 2 * g, Bitmap.Config.ARGB_8888)
        Canvas(b).drawRect(g.toFloat(), g.toFloat(), g + 840f, g + 104f, Paint().apply { color = Color.WHITE })
        return b
    }

    private fun render(
        src: Bitmap, center: Float, amount: Float, tint: Int = Color.WHITE, opacity: Int = 255,
    ): Bitmap {
        val b = Bitmap.createBitmap(920, 160, Bitmap.Config.ARGB_8888)
        wave.draw(Canvas(b), src, 40f, 30f, 840f, 104f, center, 112f, amount, alpha = opacity, tint = tint)
        return b
    }

    @Test fun transparentGuardDoesNotChangeBoundsOrLeaveAStaleCrest() {
        val input = layer()
        val flat = render(input, 460f, 0f)
        for (y in listOf(29, 30, 90, 133, 134)) {
            for (x in listOf(39, 40, 460, 879, 880)) {
                val expected = if (x in 40..879 && y in 30..133) 255 else 0
                assertEquals(expected, Color.alpha(flat.getPixel(x, y)))
            }
        }
        for (cx in listOf(122f, 460f, 798f, 544.75f)) {
            val active = render(input, cx, 1f)
            assertTrue(Color.alpha(active.getPixel(cx.toInt(), 26)) > 245)
            for (x in 0 until flat.width) for (y in listOf(10, 31, 81, 133, 134)) {
                assertEquals(flat.getPixel(x, y), active.getPixel(x, y))
            }
        }
        assertTrue(flat.sameAs(render(input, 798f, 0f)))
    }

    @Test fun topEdgeUsesFractionalCoverageThroughBothShoulders() {
        val active = render(layer(), 460.25f, 1f)
        for (range in listOf(366..435, 485..554)) {
            var blended = 0
            var largestStep = 0
            for (x in range) {
                var coverage = false
                for (y in 18..31) {
                    val a = Color.alpha(active.getPixel(x, y))
                    coverage = coverage || a in 12..243
                    largestStep = maxOf(largestStep, abs(a - Color.alpha(active.getPixel(x - 1, y))))
                }
                if (coverage) blended++
            }
            assertTrue("Only $blended blended columns", blended > 42)
            assertTrue("Abrupt alpha step $largestStep", largestStep < 62)
        }
    }

    @Test fun slidingAndLoweringTheCrestKeepTheEdgeContinuous() {
        val input = layer()
        val secondLayer = layer()
        var previous = render(input, 460f, 1f)
        // With quarter-pixel steps the slope of this profile produces < 0.05px lift per step.
        // Repeat the same geometry on a second layer to exercise the reused mesh.
        for (step in 1..16) {
            val x = 460f + step * .25f
            val now = render(input, x, 1f)
            val outline = render(secondLayer, x, 1f)
            for (col in 340..580 step 2) for (row in 18..30) {
                val a = Color.alpha(now.getPixel(col, row))
                assertTrue(abs(a - Color.alpha(previous.getPixel(col, row))) < 20)
                assertTrue(abs(a - Color.alpha(outline.getPixel(col, row))) <= 1)
            }
            previous = now
        }
        val almostFlat = render(input, 464f, .005f)
        val flat = render(input, 464f, 0f)
        for (x in 340..580) for (y in 28..31) {
            assertTrue(abs(Color.alpha(flat.getPixel(x, y)) - Color.alpha(almostFlat.getPixel(x, y))) < 20)
        }
    }

    private fun peakAlpha(image: Bitmap): Int {
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        return pixels.maxOf { Color.alpha(it) }
    }

    @Test fun clearDockOnlyReflectsNearTheFootOfEachTile() {
        val finish = DockFinish(128f, listOf(DockReflection(160f, Color.RED)))
        val rim = liquidDockTexture(Size(840f, 104f), 40f, 2f, LiquidDockLayer.StillRim, finish)
        for (x in 50..790 step 10) for (y in 22..66 step 4) {
            assertTrue("opaque at $x,$y", Color.alpha(rim.getPixel(x, y)) <= 3)
        }
        assertTrue(Color.alpha(rim.getPixel(162, 101)) in 25..44)
        assertTrue(Color.alpha(rim.getPixel(508, 101)) < 9)
        assertTrue(peakAlpha(rim) in 116..165)
    }

    @Test fun warmedRimNeverBleedsIntoTheSamplingGutter() {
        val finish = DockFinish(96f, listOf(DockReflection(100f, Color.RED), DockReflection(250f, Color.BLUE)))
        val glass = liquidDockTexture(Size(840f, 104f), 40f, 2f, LiquidDockLayer.StillRim, finish)
        for (x in 0 until glass.width) {
            assertEquals(0, glass.getPixel(x, 0))
            assertEquals(0, glass.getPixel(x, glass.height - 1))
        }
        assertTrue(peakAlpha(glass) > 115)
        val warm = glass.getPixel(100, 96)
        val cool = glass.getPixel(250, 96)
        assertTrue(Color.red(warm) > Color.blue(warm))
        assertTrue(Color.blue(cool) > Color.red(cool))
    }

    @Test fun materialOpacityIsInTheTextureEvenIfTheRendererIgnoresPaintColourAndAlpha() {
        val size = Size(840f, 104f)
        val rim = liquidDockTexture(size, 40f, 2f, LiquidDockLayer.StillRim)
        val video = liquidDockTexture(size, 40f, 2f, LiquidDockLayer.VideoFill)
        val videoRim = liquidDockTexture(size, 40f, 2f, LiquidDockLayer.VideoRim)
        for (texture in listOf(rim, video, videoRim)) {
            assertEquals(Bitmap.Config.ARGB_8888, texture.config)
            assertEquals(840 + 2 * DOCK_GUTTER, texture.width)
            assertEquals(104 + 2 * DOCK_GUTTER, texture.height)
            assertEquals(0, texture.getPixel(420, DOCK_GUTTER - 1))
        }
        assertEquals(0, rim.getPixel(420, 50))
        assertEquals(48, peakAlpha(rim)) // 19% white with no centre fill
        assertEquals(6, Color.alpha(video.getPixel(420, 50))) // 2.4% video tint
        assertEquals(6, peakAlpha(video))
        assertEquals(71, peakAlpha(videoRim)) // 28% white
        assertEquals(0, videoRim.getPixel(420, 50))
        for (center in listOf(122f, 460.25f, 798f)) {
            for (amount in listOf(0f, .35f, 1f, .05f, 0f)) {
                val edge = render(rim, center, amount)
                val film = render(video, center, amount)
                wave.draw(Canvas(film), videoRim, 40f, 30f, 840f, 104f, center, 112f, amount)
                assertEquals(0, edge.getPixel(460, 50))
                assertEquals(48, peakAlpha(edge))
                assertEquals(6, Color.alpha(film.getPixel(460, 50)))
                assertTrue(peakAlpha(film) in 74..76)
                if (amount == 1f) {
                    val x = center.toInt()
                    assertTrue((18..29).any { Color.alpha(edge.getPixel(x, it)) > 35 })
                    assertTrue((18..29).any { Color.alpha(film.getPixel(x, it)) > 55 })
                }
            }
        }
    }

    @Test fun videoTintAndFadeAreAppliedOnceAndNeverLeakToTheNextSurface() {
        val size = Size(840f, 104f)
        val video = liquidDockTexture(size, 40f, 2f, LiquidDockLayer.VideoFill)
        val rim = liquidDockTexture(size, 40f, 2f, LiquidDockLayer.VideoRim)
        for (amount in listOf(0f, .05f, .5f, 1f, 0f)) {
            val tinted = render(video, 460f, amount, Color.CYAN)
            val fill = tinted.getPixel(460, 50)
            assertEquals("fill at $amount", 6, Color.alpha(fill))
            assertTrue(Color.red(fill) < 10 && Color.green(fill) > 245 && Color.blue(fill) > 245)
            val edge = render(rim, 460f, amount).getPixel(460, 132)
            assertEquals(Color.argb(71, 255, 255, 255), edge)
            val pink = render(video, 460f, amount, Color.MAGENTA)
            assertTrue(Color.green(pink.getPixel(460, 50)) < 10)
            val faded = render(video, 460f, amount, Color.CYAN, opacity = 128)
            assertTrue(Color.alpha(faded.getPixel(460, 50)) in 2..3)
            wave.draw(Canvas(faded), rim, 40f, 30f, 840f, 104f, 460f, 112f, amount, alpha = 128)
            assertTrue(peakAlpha(faded) in 36..39)
            assertEquals(video.getPixel(420, 50), render(video, 460f, amount).getPixel(460, 50))
        }
    }

    @Test fun glassOpacityIsStableWhenSwitchingBetweenFlatAndRaised() {
        val glass = layer().apply { eraseColor(Color.rgb(60, 120, 210)) }
        for (amount in listOf(0f, 1f, .3f, 0f)) {
            for (opacity in listOf(41, 214, 128, 255, 41)) {
                val pixel = render(glass, 460f, amount, opacity = opacity).getPixel(460, 90)
                assertEquals("glass at $amount", opacity, Color.alpha(pixel))
                assertTrue(abs(Color.blue(pixel) - 210) <= 4)
            }
        }
    }
}
