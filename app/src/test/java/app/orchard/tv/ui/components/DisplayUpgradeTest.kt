package app.orchard.tv.ui.components

import android.content.Context
import app.orchard.tv.settings.removeRetiredDisplayChoices
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [23, 34])
class DisplayUpgradeTest {
    @Test fun oldChoicesGoAwayAndUserChoicesSurviveRepeatedLaunches() {
        val context = RuntimeEnvironment.getApplication()
        val lab = context.getSharedPreferences("display_lab", Context.MODE_PRIVATE)
        val canvas = context.getSharedPreferences("uhd_canvas", Context.MODE_PRIVATE)
        val media = context.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
        lab.edit().putBoolean("starting", true).putString("confirmed","fast").putInt("other",3).commit()
        canvas.edit().putBoolean("forced", true).putString("slow_why","late").commit()
        media.edit().putBoolean("video_uhd",true).putString("selected","photo:item").commit()
        repeat(2) { removeRetiredDisplayChoices(context) }
        assertEquals(mapOf("other" to 3),lab.all)
        assertTrue(canvas.all.isEmpty())
        assertTrue(media.getBoolean("video_uhd",false))
        assertEquals("photo:item",media.getString("selected",null))
    }
}
