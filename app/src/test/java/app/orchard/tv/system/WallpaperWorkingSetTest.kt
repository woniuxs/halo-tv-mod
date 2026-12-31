package app.orchard.tv.system

import android.graphics.Bitmap
import android.graphics.Color
import app.orchard.tv.wallpaper.Images
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Records concrete bitmap sizes, not process memory, GPU residency or decoder buffers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WallpaperWorkingSetTest {
    private fun sample(w: Int, h: Int) = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.rgb(61,132,244))
    }

    @Test fun stillAndFilmUseBoundedGlassWithoutMutatingBorrowedPixels() {
        for ((w,h) in listOf(1920 to 1080, 1080 to 1920, 640 to 360, 320 to 180)) {
            val input = sample(w,h)
            val before = input.generationId
            repeat(4) {
                val glass = Images.frost(input)
                assertNotSame(input,glass)
                assertEquals(320*180*4,glass.byteCount)
                assertEquals(w>h, glass.width>glass.height)
                assertEquals(before,input.generationId)
                assertEquals(input.getPixel(0,0),glass.getPixel(0,0))
                glass.recycle()
            }
            println("measured source=${w}x$h bytes=${input.byteCount} glass=230400")
            input.recycle()
        }
    }

    @Test fun changingAppReusesTheSameFlowTexture() {
        val input = sample(256,256)
        for (width in listOf(640,1280)) {
            val field = MagicFlow.texture(width)
            for (shape in 0..2) {
                val tile = MagicAppView.bake(input, null, null, if (width==640) 224 else 416,
                    if (shape==0) 207 else 158,shape)
                assertSame(field,MagicFlow.texture(width))
                val cost = tile.face.byteCount + tile.secondary.byteCount + tile.distant.byteCount
                println("measured magic=$width shape=$shape field=${field.byteCount} badge=$cost")
                assertTrue(cost < 1024*1024)
            }
        }
    }

    @Test fun recordLightRemainsSmallForAllClockLayouts() {
        for (compact in listOf(false,true)) for (clock in 0..3) {
            val light = VinylScene.bakeLight(MagicAppView.tint(Color.BLUE),clock,compact)
            val image = light.bitmap
            assertEquals(if (compact) 256 else 384,image.width)
            assertEquals(image.width*9/16,image.height)
            println("measured vinyl compact=$compact position=$clock light=${image.byteCount}")
            image.recycle()
        }
    }
}
