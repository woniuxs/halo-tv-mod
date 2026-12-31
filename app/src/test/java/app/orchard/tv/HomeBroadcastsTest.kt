package app.orchard.tv

import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class HomeBroadcastsTest {
    @Test fun onlyProtectedEventsOnLegacySystems() {
        val flags = ContextCompat.RECEIVER_NOT_EXPORTED
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        assertTrue(HomeBroadcasts.canUseLegacy(filter, flags, 32))
        assertFalse(HomeBroadcasts.canUseLegacy(filter, flags, 33))
        assertFalse(HomeBroadcasts.canUseLegacy(filter, ContextCompat.RECEIVER_EXPORTED, 28))
        assertFalse(HomeBroadcasts.canUseLegacy(IntentFilter(), flags, 28))
        filter.addAction("app.halotv.PRIVATE")
        assertFalse(HomeBroadcasts.canUseLegacy(filter, flags, 28))
    }
}
