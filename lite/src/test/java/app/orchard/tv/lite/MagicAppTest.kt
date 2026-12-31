package app.orchard.tv.lite

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MagicAppTest {
    @Test fun onlyTheStillEffectIsAvailableAndNeverRotatesWithFiles() {
        val context = RuntimeEnvironment.getApplication()
        Wallpapers.init(context)
        Wallpapers.select(MagicAppView.STILL)
        assertEquals(MagicAppView.STILL,Wallpapers.resolve()?.id)
        assertNull(Wallpapers.resolve(MagicAppView.MOTION))
        assertFalse(Wallpapers.rotationDue())
        assertFalse(Wallpapers.items.any { MagicAppView.matches(it.id) })
        assertNotNull(Wallpapers.thumbnail(MagicAppView.STILL))
    }
}
