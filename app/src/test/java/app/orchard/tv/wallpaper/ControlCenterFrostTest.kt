package app.orchard.tv.wallpaper

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import app.orchard.tv.settings.ControlItem
import app.orchard.tv.settings.ControlSymbols
import app.orchard.tv.settings.ControlTarget
import app.orchard.tv.ui.components.smoothMask
import app.orchard.tv.ui.components.smoothRing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ControlCenterFrostTest {
    @Test fun fiveColumnsAndMeterStackUseTheSameGrid() {
        with(ControlCenterFrost) {
            assertEquals(PANEL_WIDTH - 4f, QUICK_CONTROL_SIZE * 5 + COLUMN_GAP * 4, .001f)
            assertEquals(153f + 56f, METER_HEIGHT + QUICK_CONTROL_SIZE, .001f)
            assertEquals(3, setOf("HaloVolume", "HaloBrightness", "Pencil").map { accent(it, false) }.distinct().size)
        }
    }

    @Test fun clockBackdropNeverMutatesBorrowedFramesAndHasAColorFallback() {
        val picture = android.graphics.Bitmap.createBitmap(160, 90, android.graphics.Bitmap.Config.ARGB_8888)
        picture.eraseColor(android.graphics.Color.RED)
        val sample = requireNotNull(BoxBlur.clockSample(picture))
        assertTrue(sample !== picture)
        assertTrue(!picture.isRecycled)
        assertEquals(android.graphics.Color.RED, picture.getPixel(4,4))
        assertTrue(requireNotNull(BoxBlur.clockSample(null)).getPixel(0,0) != android.graphics.Color.BLACK)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun adjustmentRingFollowsTheSameCapsuleAsItsFill() {
        val w = 360
        val h = 100
        val radius = ControlCenterFrost.capsuleRadius(w.toFloat(), h.toFloat())
        val fill = smoothMask(w, h, radius)
        val ring = smoothRing(w, h, radius, 4f)
        assertEquals(50f, ControlCenterFrost.capsuleRadius(100f, 100f), 0.001f)
        assertEquals(36.5f, radius, 0.001f)
        assertEquals(45.5f, ControlCenterFrost.capsuleRadius(150f, 100f), 0.001f)
        assertEquals(0, Color.alpha(fill.getPixel(5, 10)))
        assertEquals(255, Color.alpha(fill.getPixel(24, 10)))
        assertEquals(255, Color.alpha(ring.getPixel(12, 12)))
        assertEquals(255, Color.alpha(ring.getPixel(w / 2, 1)))
        assertEquals(255, Color.alpha(ring.getPixel(1, h / 2)))
        assertEquals(255, Color.alpha(ring.getPixel(w - 2, h / 2)))
        assertEquals(0, Color.alpha(ring.getPixel(w / 2, h / 2)))
        for (x in 0 until w) for (y in 0 until h) {
            assertTrue("ring extends beyond the capsule at $x,$y",
                Color.alpha(ring.getPixel(x, y)) <= Color.alpha(fill.getPixel(x, y)))
        }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun longGlassButtonFollowsReferenceShoulderAt128Pixels() {
        val w = 584
        val h = 128
        val mask = smoothMask(w, h, ControlCenterFrost.capsuleRadius(w.toFloat(), h.toFloat()))
        for ((y, expected) in listOf(4 to 28, 8 to 20, 12 to 15, 16 to 12, 20 to 8, 24 to 6, 32 to 3, 48 to 1)) {
            val x = (0 until w).first { Color.alpha(mask.getPixel(it, y)) >= 128 }
            assertTrue("row=$y expected=$expected actual=$x", abs(x - expected) <= 2)
            assertTrue(Color.alpha(mask.getPixel(w - 1 - x, h - 1 - y)) > 0)
        }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun panelAndAllReplacementSymbolsHaveUsableMasks() {
        val res = org.robolectric.RuntimeEnvironment.getApplication().resources
        val icons = ControlItem.entries.map { it.icon } + ControlTarget.entries.map { it.icon }
        for (icon in icons.distinct()) {
            val mask = ControlSymbols.mask(res, icon)
            assertTrue(mask === ControlSymbols.mask(res, icon))
            assertEquals(mask.width, mask.height)
            val pixels = IntArray(mask.width * mask.height)
            mask.getPixels(pixels, 0, mask.width, 0, 0, mask.width, mask.height)
            assertTrue("empty symbol $icon", pixels.any { Color.alpha(it) > 192 })
            assertEquals(0, Color.alpha(mask.getPixel(0, 0)))
        }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun frostCoversBothEdgesWithoutLosingTheWallpaperOrAllocatingAtScreenSize() {
        val backdrop = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        backdrop.eraseColor(Color.WHITE)
        for (w in listOf(960f, 1920f, 3840f)) {
            val glass = ControlCenterFrost.bake(w, w * 9f / 16f, backdrop, emptyList())
            assertEquals(320, glass.width)
            assertEquals(180, glass.height)
            val left = glass.getPixel(0, 89)
            assertTrue(Color.alpha(left) in 220..235)
            assertTrue(Color.blue(left) > 150)
            assertTrue((1 until glass.width).all { glass.getPixel(it, 89) == left })
            glass.recycle()
        }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun tileMaskStaysBehindTheControlsAndLeavesTheWallpaperAboveTranslucent() {
        val screen = 960f
        val panelLeft = screen - ControlCenterFrost.END_INSET - ControlCenterFrost.PANEL_WIDTH
        val wallpaper = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val icon = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        wallpaper.eraseColor(Color.WHITE)
        icon.eraseColor(Color.MAGENTA)
        val tile = ControlCenterFrost.Tile(icon, RectF(panelLeft + 22f, 410f, panelLeft + 162f, 486f))
        val frost = ControlCenterFrost.bake(screen, 540f, wallpaper, listOf(tile))
        val controls = ControlCenterFrost.bake(screen, 540f, wallpaper, listOf(tile), wallpaperOnly = true)
        val empty = ControlCenterFrost.bake(screen, 540f, wallpaper, emptyList(), wallpaperOnly = true)
        assertTrue(controls.sameAs(empty))
        assertEquals(320, controls.width)
        assertEquals(180, controls.height)
        // Compare the visible channel. Unpremultiplication alone introduces 8-level
        // jumps at alpha 32, even when the on-screen difference is only one level.
        fun visibleBlue(c: Int, background: Int) =
            (Color.blue(c) * Color.alpha(c) + background * (255 - Color.alpha(c))) / 255
        for (y in 0 until controls.height step 9) {
            var last = controls.getPixel(0, y)
            for (x in 1 until controls.width) {
                val pixel = controls.getPixel(x, y)
                assertTrue(Color.alpha(pixel) in Color.alpha(last)..255)
                for (base in listOf(0, 255)) {
                    assertTrue("edge at $x,$y", abs(visibleBlue(last, base) - visibleBlue(pixel, base)) <= 5)
                }
                last = pixel
            }
        }
        assertEquals(255, Color.alpha(controls.getPixel(240, 150)))
        assertEquals(0, Color.alpha(controls.getPixel(20, 150)))
        assertTrue(visibleBlue(controls.getPixel(300, 150), 255) < visibleBlue(controls.getPixel(20, 150), 255))
        assertTrue(Color.blue(controls.getPixel(300, 150)) < Color.blue(controls.getPixel(300, 60)))
        val overTile = frost.getPixel(((panelLeft + 86f)/3).toInt(), 150)
        val aboveTile = frost.getPixel(((panelLeft + 86f)/3).toInt(), 104)
        assertTrue(Color.green(overTile) + 40 < Color.green(aboveTile))
        assertEquals(Color.alpha(aboveTile), Color.alpha(overTile))
        assertEquals(aboveTile, frost.getPixel(((panelLeft - 34f)/3).toInt(), 150))
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun directionalBlurSoftensDetailsOnlyAsTheyApproachTheControls() {
        val w = 320
        val image = Bitmap.createBitmap(w, 180, Bitmap.Config.ARGB_8888)
        image.setPixels(IntArray(w * 180) { if (it % 8 < 4) Color.WHITE else Color.BLACK }, 0, w, 0, 0, w, 180)
        val result = ControlCenterFrost.diffuse(image)
        assertTrue(image === result)
        for (x in 0..65) assertEquals("no duplicate clock at $x", 0, Color.alpha(result.getPixel(x, 90)))
        assertEquals(255, Color.alpha(result.getPixel(280, 90)))
        fun composed(x: Int): Int {
            val color = result.getPixel(x, 90)
            val alpha = Color.alpha(color)
            return (alpha * Color.blue(color) + (255 - alpha) * if (x % 8 < 4) 255 else 0) / 255
        }
        fun contrast(x: Int) = abs(composed(x) - composed(x + 4))
        assertTrue(contrast(8) > 140)
        assertTrue(contrast(264) < 12)
    }

    @Test fun controlsMatchTheRightColumnOfThe960dpArtboard() {
        val panelLeft = 960f - ControlCenterFrost.END_INSET - ControlCenterFrost.PANEL_WIDTH
        assertTrue(panelLeft in 545f..555f)
        assertTrue(ControlCenterFrost.END_INSET in 32f..46f)
        assertTrue(ControlCenterFrost.PANEL_WIDTH >= 5 * ControlCenterFrost.QUICK_CONTROL_SIZE + 4 * 10)
    }
}
