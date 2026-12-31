package app.orchard.tv.wallpaper

import android.graphics.Bitmap
import java.io.File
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
class OnlineBootCoverTest {
    @Test fun reuseOnlyUnchangedPhotoBakes() {
        val warm = "daily:today|124|1920x1080|still-v1"
        assertTrue(Wallpapers.compatiblePhotoBake("daily:today|124|1920x1080|447", warm))
        for (old in listOf("daily:other|124|1920x1080|447", "daily:today|125|1920x1080|447",
            "daily:today|124|1280x720|445", "daily:today|124|1920x1080|422"))
            assertFalse(Wallpapers.compatiblePhotoBake(old, warm))
        assertFalse(Wallpapers.compatiblePhotoBake("video:1|12|1920x1080|445", "video:1|12|1920x1080|448|clear"))
    }

    @Test fun acceptsOnlyTheCorrespondingOnlineSelection() {
        val bing = Wallpapers.BING_ROTATION
        assertTrue(Wallpapers.matchesOnlineCover(bing, "$bing|123|1920x1080|387"))
        assertTrue(Wallpapers.matchesOnlineCover(Wallpapers.LATEST_DAILY, "daily:today|1|1920x1080|387"))
        assertFalse(Wallpapers.matchesOnlineCover("daily:yesterday", "daily:today|1|1920x1080|387"))
        for (id in listOf(bing, Wallpapers.LATEST_DAILY, Wallpapers.AUTO, Wallpapers.LIVE,
                Wallpapers.ROTATE_PHOTOS, "photo:personal", "video:user")) {
            assertFalse(Wallpapers.matchesOnlineCover(id, "photo:personal|2|1920x1080|386"))
            assertFalse(Wallpapers.matchesOnlineCover(id, null))
            assertFalse(Wallpapers.matchesOnlineCover(id, id))
        }
    }

    @Test fun scaledCoverIsSmallAndCorruptOrMissingPicturesAreIgnored() {
        val file = File.createTempFile("cover", ".jpg", RuntimeEnvironment.getApplication().cacheDir)
        try {
            file.writeText("incomplete")
            assertNull(Wallpapers.decodeOnlineCover(file))
            val bmp = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            file.outputStream().use { assertTrue(bmp.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            bmp.recycle()
            val decoded = requireNotNull(Wallpapers.decodeOnlineCover(file))
            assertEquals(480, decoded.width)
            assertEquals(270, decoded.height)
            decoded.recycle()
        } finally {
            file.delete()
        }
        assertNull(Wallpapers.decodeOnlineCover(file))
    }
}
