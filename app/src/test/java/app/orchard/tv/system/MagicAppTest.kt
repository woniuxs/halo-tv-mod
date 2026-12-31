package app.orchard.tv.system

import android.graphics.Bitmap
import android.graphics.Color
import app.orchard.tv.ui.home.MagicSky
import app.orchard.tv.ui.home.MagicWeatherLayer
import app.orchard.tv.wallpaper.Wallpapers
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
class MagicAppTest {
    @Test fun handoffHasBothTimeAndFrameLimits() {
        assertEquals(0f, MagicAppView.handoff(0, 0), 0f)
        assertEquals(.5f, MagicAppView.handoff(100, 6), .001f)
        assertEquals(1f, MagicAppView.handoff(200, 5), 0f)
        assertEquals(1f, MagicAppView.handoff(90, 12), 0f)
        assertEquals(1f, MagicAppView.handoff(30000, 12), 0f)
    }

    @Test fun quietWeatherCanSlowDownButRainSnowAndTransitionsKeepTheirCadence() {
        val custom = MagicAppView.Atmosphere { _, _ -> }
        for (lean in listOf(true, false)) {
            val normal = if (lean) 77L else 42L
            assertEquals(normal, MagicAppView.nextFrameDelay(lean, 4999, null, false))
            assertEquals(normal, MagicAppView.nextFrameDelay(lean, 5001, custom, false))
            assertEquals(normal, MagicAppView.nextFrameDelay(lean, 7000, null, true))
            val quiet = MagicAppView.nextFrameDelay(lean, 5000, null, false)
            assertTrue(quiet > normal && quiet <= 100L)
            for (sky in MagicSky.values()) {
                val layer = MagicWeatherLayer(sky, lean, 0, .74f)
                val fast = sky == MagicSky.Rain || sky == MagicSky.Snow
                assertEquals(if (fast) normal else quiet, MagicAppView.nextFrameDelay(lean, 7000, layer, false))
                assertEquals(if (fast) normal else maxOf(80L, quiet), MagicAppView.nextFrameDelay(lean, 7000, layer, false, true))
                assertEquals(normal, MagicAppView.nextFrameDelay(lean, 7000, layer, true, true))
            }
        }
    }

    @Test fun onlyRapidReplacementsWaitForSettling() {
        assertEquals(0L, MagicAppView.prepareDelay(false, 100L))
        assertEquals(110L, MagicAppView.prepareDelay(true, Long.MAX_VALUE))
        assertEquals(160L, MagicAppView.prepareDelay(true, 119L))
        assertEquals(110L, MagicAppView.prepareDelay(true, 120L))
        assertEquals(110L, MagicAppView.prepareDelay(true, 221L))
    }

    @Test fun quickReturnReusesOnlyTheSameBadgeAndCrop() {
        val crop = android.graphics.RectF(.2f, .3f, .8f, .9f)
        assertTrue(MagicAppView.sameArtwork(1, 0, null, 1, 0, null))
        assertTrue(MagicAppView.sameArtwork(1, 2, crop, 1, 2, android.graphics.RectF(crop)))
        assertFalse(MagicAppView.sameArtwork(3, 2, crop, 1, 2, crop))
        assertFalse(MagicAppView.sameArtwork(1, 4, crop, 1, 2, crop))
        assertFalse(MagicAppView.sameArtwork(1, 2, crop, 1, 2, null))
    }

    @Test fun syntheticIdsAreNeverFilesOrVideoSessions() {
        for (id in listOf(MagicAppView.STILL, MagicAppView.MOTION)) {
            assertTrue(Wallpapers.followsTile(id))
            assertTrue(Wallpapers.selectable(id))
            assertFalse(Wallpapers.isSource(id))
        }
        assertTrue(Wallpapers.followsTile(Wallpapers.AUTO))
        assertFalse(MagicAppView.matches(Wallpapers.AUTO))
        assertFalse(MagicAppView.matches("video:magic:motion"))
    }

    @Test fun backdropAdoptsTheVisibleLogoColorIgnoringNeutralPadding() {
        val bitmap = Bitmap.createBitmap(96,54,Bitmap.Config.ARGB_8888)
        for (logo in listOf(Color.RED,Color.GREEN,Color.BLUE)) {
            bitmap.eraseColor(Color.WHITE)
            android.graphics.Canvas(bitmap).drawRect(32f,12f,64f,42f,android.graphics.Paint().apply { color = logo })
            val accent = MagicAppView.accent(bitmap)
            assertEquals(logo and 0xffffff, accent and logo and 0xffffff)
            assertTrue(minOf(Color.red(accent),Color.green(accent),Color.blue(accent)) < 60)
        }
        bitmap.eraseColor(Color.TRANSPARENT)
        assertEquals(0xff4696ed.toInt(),MagicAppView.accent(bitmap))
    }

    @Test fun onlyIsolatedSquareBadgesLoseTheirPaddedSurround() {
        val bitmap = Bitmap.createBitmap(96,54,Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.DKGRAY)
        val paint = android.graphics.Paint().apply { color = Color.RED }
        android.graphics.Canvas(bitmap).drawRect(31f,10f,65f,44f,paint)
        assertNotNull(MagicAppView.badgeBounds(bitmap))
        android.graphics.Canvas(bitmap).drawRect(18f,14f,79f,40f,paint)
        assertNull(MagicAppView.badgeBounds(bitmap))
        bitmap.eraseColor(Color.WHITE)
        assertNull(MagicAppView.badgeBounds(bitmap))
    }

    @Test fun ribbonStripsMatchSingleColumnsIncludingPartialTail() {
        val input = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        val row = IntArray(320) { Color.rgb(it % 128, it % 19, 0) }
        for (y in 0 until input.height) input.setPixels(row, 0, 320, 0, y, 320, 1)
        val expected = input.copy(Bitmap.Config.ARGB_8888, true)
        MagicFlow.ribbons(expected, 1)
        assertFalse(expected.sameAs(input))
        for (stride in listOf(13, 16)) {
            val batched = input.copy(Bitmap.Config.ARGB_8888, true)
            MagicFlow.ribbons(batched, stride)
            assertTrue("strip=$stride", expected.sameAs(batched))
            batched.recycle()
        }
        expected.recycle()
        input.recycle()
    }

    @Test fun backgroundHasNoBlockGridInDarkGradients() {
        val texture = MagicFlow.texture(1280)
        org.junit.Assert.assertSame(texture, MagicFlow.texture(1280))
        val w = texture.width
        val h = texture.height
        assertEquals(1280, w)
        assertEquals(720, h)
        val pixels = IntArray(w * h)
        texture.getPixels(pixels, 0, w, 0, 0, w, h)
        for (axis in 0..1) {
            val count = IntArray(2)
            val sum = IntArray(2)
            for (y in 2 until h - 2) for (x in 2 until w - 2) {
                val at = y * w + x
                val value = Color.red(pixels[at])
                if (value !in 5..72) continue
                val previous = if (axis == 0) at - 1 else at - w
                val delta = kotlin.math.abs(value - Color.red(pixels[previous]))
                if (delta > 8) continue
                val coordinate = if (axis == 0) x else y
                val phase = if (coordinate % 8 == 0) 0 else 1
                sum[phase] += delta
                count[phase]++
            }
            // No regular boost at the 8-pixel JPEG block boundaries. The old JPEG scored 1.94 and 1.54.
            val ratio = (sum[0].toDouble() / count[0]) / (sum[1].toDouble() / count[1])
            assertTrue("axis=$axis, edge ratio=$ratio", ratio in 0.85..1.15)
        }
    }

    @Test fun focusedAndSecondaryShapesMatchTheSelectedTile() {
        val source = Bitmap.createBitmap(352,198,Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.BLUE)
        for (shape in 0..2) {
            val result = MagicAppView.bake(source,null,null,416,160,shape)
            val face = result.face
            assertEquals(shape,result.shape)
            assertEquals(if (shape == 0) 234 else 416,face.height)
            val second = result.secondary
            val pad = MagicAppView.SECONDARY_PAD
            val width = second.width - pad*2
            val height = second.height - pad*2
            assertEquals(if (shape == 0) 9f/16f else 1f, height.toFloat()/width,.01f)
            for ((img,inset) in listOf(face to 0,second to pad)) {
                assertEquals(0, Color.alpha(img.getPixel(0,0)))
                assertTrue(Color.alpha(img.getPixel(img.width/2,img.height/2)) > 240)
                val x = inset + (img.width-2*inset)/10
                val y = inset + (img.height-2*inset)/10
                assertEquals(shape != 2, Color.alpha(img.getPixel(x,y)) > 140)
            }
            assertFalse(source.isRecycled)
        }
    }

    @Test fun clockAnchorsReserveTheHeaderAndKeepTheMainTilesInView() {
        for (clock in listOf(0,2,3)) {
            for (i in 0..1) {
                val slot = MagicAppView.anchorFor(clock,i)
                val x = slot[0]
                val y = slot[1]
                val r = slot[2]*.72f + 18f
                assertTrue(x-r > 0f && x+r < 1920f)
                if (clock == 0) assertTrue(x-r > 942f)
                if (clock == 2) assertTrue(x+r < 500f || x-r > 1360f)
                if (clock == 3 || x > 1320f) assertTrue(y-r > 210f)
            }
        }
    }

    @Test fun smallPreviewHasNoFullSizeCopy() {
        val image = MagicAppView.preview(RuntimeEnvironment.getApplication())!!
        assertEquals(320,image.width)
        assertEquals(180,image.height)
    }
}
