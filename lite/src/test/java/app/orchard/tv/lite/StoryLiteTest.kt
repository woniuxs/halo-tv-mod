package app.orchard.tv.lite

import android.graphics.Color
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
class StoryLiteTest {
    @Test fun letterAndFireWeatherCardsRemainAvailableOnLite() {
        val context = RuntimeEnvironment.getApplication()
        for (key in listOf(Landscapes.LETTER, Landscapes.FIRE)) {
            assertTrue(Landscapes.weatherEligible(key))
            val card = checkNotNull(SceneCards.image(context,key))
            assertEquals(320,card.width)
            assertEquals(180,card.height)
        }
    }

    @Test fun bothStoryPostersUseLiteResourcesAndShortcutOrder() {
        assertEquals(Landscapes.BLOCKS,Landscapes.next(Landscapes.VINYL,true))
        assertEquals(Landscapes.DUO,Landscapes.next(Landscapes.BLOCKS,true))
        for(id in listOf(Landscapes.DUO,Landscapes.BLOCKS)) {
            val app = RuntimeEnvironment.getApplication()
            val picture = StoryView.preview(app,Landscapes.variant(id,"Snow"),320,180,0)!!
            assertEquals(255,Color.alpha(picture.getPixel(160,90)))
            assertNotEquals(picture.getPixel(11,5),picture.getPixel(256,150))
            assertTrue(app.getString(Landscapes.title(id)).isNotEmpty())
        }
    }
}
