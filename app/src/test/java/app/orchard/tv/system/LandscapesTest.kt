package app.orchard.tv.system

import java.util.Calendar
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LandscapesTest {
    @Test fun groundContinuesBelowTheEntireKeeperHouse() {
        for (scene in 0..4) for (clock in 0..3) {
            val b = Landscapes.picture(scene, 1280, 720, clock)
            try {
                // Sample the strip below the wall, including both outer corners.
                for (x in 987..1028) for (y in 360..363) {
                    val pixel = b.getPixel(x, y)
                    assertTrue("scene=$scene clock=$clock x=$x y=$y", android.graphics.Color.red(pixel) < 90)
                }
            } finally { b.recycle() }
        }
    }

    @Test fun cachedLightTracksTintAndClockWhileRetainingTheOriginalForeground() {
        val scene = VinylScene(256)
        val image = android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(image)
        val warm = MagicAppView.tint(0xffee5533.toInt())
        val cool = MagicAppView.tint(0xff1177ff.toInt())
        fun samples() = listOf(50 to 40, 1300 to 130, 1750 to 770, 190 to 980, 620 to 460).map {
            image.getPixel(it.first, it.second)
        }
        fun similar(expected: List<Int>, actual: List<Int>) {
            expected.zip(actual).forEach { (a,b) ->
                for (shift in listOf(0,8,16,24)) {
                    assertTrue(kotlin.math.abs(((a ushr shift) and 255) - ((b ushr shift) and 255)) <= 3)
                }
            }
        }
        for (position in 0..3) {
            val old = VinylScene.bakeLight(warm,position,false)
            val next = VinylScene.bakeLight(cool,position,true)
            assertEquals(384,old.bitmap.width)
            assertEquals(144,next.bitmap.height)
            assertFalse(next.bitmap.hasAlpha())
            scene.draw(canvas,warm,position,0f,1f)
            val a = samples()
            scene.draw(canvas,cool,position,0f,1f)
            val b = samples()
            assertNotEquals(a,b)
            scene.draw(canvas,warm,position,0f,1f,light=next,previous=old,blend=0f)
            similar(a,samples())
            scene.draw(canvas,cool,position,0f,1f,light=next,previous=old,blend=1f)
            similar(b,samples())
            // A stale result from a different clock position must not be drawn.
            scene.draw(canvas,warm,(position+1)%4,0f,1f)
            val moved = samples()
            scene.draw(canvas,warm,(position+1)%4,0f,1f,light=next)
            assertEquals(moved,samples())
            old.bitmap.recycle()
            next.bitmap.recycle()
        }
        image.recycle()
    }

    @Test fun sameUntintedCropOnSleeveAndLabelReturnsToOriginalAfterPlayback() {
        val scene = VinylScene(256)
        val tint = MagicAppView.tint(0xff0088cc.toInt())
        val frame = android.graphics.Bitmap.createBitmap(1920,1080,android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(frame)
        val art = android.graphics.Bitmap.createBitmap(400,200,android.graphics.Bitmap.Config.ARGB_8888)
        art.eraseColor(android.graphics.Color.GREEN)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.MAGENTA }
        android.graphics.Canvas(art).drawRect(100f,0f,300f,200f,paint)
        scene.draw(canvas,tint,0,0f,1f)
        val jacket = frame.getPixel(1255,454)
        val label = frame.getPixel(1490,454)
        val background = frame.getPixel(100,400)
        val print = VinylScene.Print(art)
        for (time in listOf(0f,12f,27f)) {
            scene.draw(canvas,tint,0,time,1f,album = print)
            assertEquals(paint.color, frame.getPixel(1255,454))
            assertEquals(paint.color, frame.getPixel(1110,454))
            // The jacket casts its existing translucent shadow over the label.
            val spot = frame.getPixel(1490,454)
            assertTrue(android.graphics.Color.red(spot) in 208..212)
            assertEquals(0, android.graphics.Color.green(spot))
            assertTrue(android.graphics.Color.blue(spot) in 208..213)
            assertEquals(background, frame.getPixel(100,400))
        }
        scene.draw(canvas,tint,0,0f,1f)
        assertEquals(jacket, frame.getPixel(1255,454))
        assertEquals(label, frame.getPixel(1490,454))
        assertFalse(art.isRecycled)
        art.recycle()
        frame.recycle()
    }

    @Test fun registeredSceneJoinsBothEditionsAndTheShortcutWithoutExposingOtherFiles() {
        val files = org.robolectric.RuntimeEnvironment.getApplication().filesDir.canonicalFile
        val folder = java.io.File(files, "official-scenes").apply { mkdirs() }
        val photo = java.io.File(folder, "pet-v1.jpg")
        val id = "land:official:pet-v1"
        try {
            Landscapes.bindInstalled(files, setOf("pet-v1|窗台午后", "../out|bad", "unknown", "a|"))
            assertEquals("窗台午后", Landscapes.installedTitle(id))
            assertEquals(listOf(Landscapes.SEA, Landscapes.VINYL, Landscapes.BLOCKS, Landscapes.DUO, Landscapes.LETTER, Landscapes.FIRE, id), Landscapes.scenes)
            for (lite in listOf(false, true)) {
                assertEquals(id, Landscapes.entries(lite).last())
                assertEquals(Landscapes.BLOCKS, Landscapes.next(Landscapes.VINYL, lite))
                assertEquals(Landscapes.DUO, Landscapes.next(Landscapes.BLOCKS, lite))
                assertEquals(Landscapes.LETTER, Landscapes.next(Landscapes.DUO, lite))
                assertEquals(Landscapes.FIRE, Landscapes.next(Landscapes.LETTER, lite))
                assertEquals(id, Landscapes.next(Landscapes.FIRE, lite))
                assertEquals(Landscapes.FOLLOW, Landscapes.next(id, lite))
                assertEquals(Landscapes.entries(lite).first(), Landscapes.next(Landscapes.FOLLOW, lite))
            }
            assertNull(Landscapes.installedImage(id))
            fun write(w: Int, h: Int) {
                val image = android.graphics.Bitmap.createBitmap(w,h,android.graphics.Bitmap.Config.ARGB_8888)
                photo.outputStream().use { assertTrue(image.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,it)) }
                image.recycle()
            }
            write(1280,720)
            assertEquals(photo, Landscapes.installedImage(id))
            write(1921,1080)
            assertNull(Landscapes.installedImage(id))
        } finally {
            Landscapes.bindInstalled(files, emptySet())
            photo.delete()
        }
        assertFalse(Landscapes.matches(id))
    }

    @Test fun allMonthsAndTwilightBoundaries() {
        val now = Calendar.getInstance()
        for (month in 0..11) {
            now.set(Calendar.DAY_OF_MONTH,1)
            now.set(Calendar.MONTH,month)
            assertEquals(Landscapes.RECORD,Landscapes.variant(Landscapes.VINYL,"Rain",now))
        }
        for ((hour,scene) in listOf(4 to 2,5 to 0,8 to 0,9 to 4,15 to 4,16 to 1,18 to 1,19 to 2)) {
            now.set(Calendar.HOUR_OF_DAY,hour)
            assertEquals(scene,Landscapes.variant(Landscapes.SEA,null,now))
        }
        now.set(Calendar.HOUR_OF_DAY,12)
        assertEquals(Landscapes.SNOW,Landscapes.variant(Landscapes.SEA,"Snow",now))
        assertEquals(Landscapes.NIGHT,Landscapes.variant(Landscapes.SEA,"Rain",now))
    }

    @Test fun artworkSizeIsBoundedIndependentlyFromTheDisplay() {
        assertEquals(1920 to 1080, Landscapes.size(3840,2160))
        assertEquals(1440 to 1080, Landscapes.size(2560,1920))
        assertEquals(1080 to 1920, Landscapes.size(2160,3840))
        assertEquals(1280 to 720, Landscapes.size(1280,720))
        assertEquals(384 to 216, Landscapes.size(384,216))
    }

    @Test fun twoNewScenesParticipateInWeatherRotationAndKeepKeySounds() {
        for (lite in listOf(true,false)) {
            assertEquals(Landscapes.LETTER,Landscapes.next(Landscapes.DUO,lite))
            assertEquals(Landscapes.FIRE,Landscapes.next(Landscapes.LETTER,lite))
            for (id in listOf(Landscapes.SEA,Landscapes.DUO,Landscapes.LETTER,Landscapes.FIRE)) {
                assertTrue(Landscapes.weatherEligible(id))
            }
        }
        for (name in listOf("air","wave")) {
            assertEquals(5, app.orchard.tv.settings.UiSounds.Crystal.visible().single { it.key == name }.samples.size)
        }
    }

    @Test fun seaAndVinylDrawAndCoverTheViewport() {
        for (i in 0..5) {
            val bmp = Landscapes.picture(i,384,216)
            assertEquals(384,bmp.width)
            assertEquals(216,bmp.height)
            assertEquals(255, bmp.getPixel(0,0) ushr 24)
            assertNotEquals(bmp.getPixel(192,20),bmp.getPixel(192,189))
            val same = Landscapes.picture(i,384,216)
            assertTrue(bmp.sameAs(same))
            same.recycle()
            bmp.recycle()
        }
    }

    @Test fun albumTakesItsColourFromTheTileAroundTheWhiteLogo() {
        val tile = android.graphics.Bitmap.createBitmap(100,60,android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(tile)
        for (base in listOf(0xffbb1010.toInt(),0xff10bb10.toInt(),0xff1010bb.toInt())) {
            tile.eraseColor(base)
            canvas.drawRect(20f,15f,80f,45f, android.graphics.Paint().apply { color = android.graphics.Color.WHITE })
            val tint = VinylScene.accent(tile)
            for (shift in listOf(0,8,16)) {
                assertEquals(((base shr shift) and 255) > 120, ((tint shr shift) and 255) > 120)
            }
        }
    }
}
