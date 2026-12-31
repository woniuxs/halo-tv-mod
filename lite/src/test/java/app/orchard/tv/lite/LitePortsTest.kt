package app.orchard.tv.lite

import android.content.Context
import android.content.Intent
import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LitePortsTest {
    @Test fun missingInputsNeverBecomeArbitraryLaunchIntents() {
        val context: Context = RuntimeEnvironment.getApplication()
        val keys = setOf("input:tv:hdmi1", "input:tv:hdmi2")
        LitePorts.save(context, keys)
        assertEquals(keys, LitePorts.pinned(context))
        assertTrue(LitePorts.read(context).none { it.key in keys })
        assertNull(LitePorts.safeRoute(context, Intent(Intent.ACTION_VIEW,
            Uri.parse("content://unrelated/input/1")), true))
        LitePorts.save(context, emptySet())
        assertTrue(LitePorts.pinned(context).isEmpty())
    }
}
