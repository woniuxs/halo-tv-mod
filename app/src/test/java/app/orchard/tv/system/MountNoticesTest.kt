package app.orchard.tv.system

import android.content.Intent
import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MountNoticesTest {
    @Test fun onlyFreshReadableDevicesCanNotifyOnce() {
        val notices = TvUtilities.MountNotices()
        val uri = Uri.parse("file:///storage/usb1")
        val mount = Intent(Intent.ACTION_MEDIA_MOUNTED, uri)
        assertNull(notices.begin(mount, true))
        val first = notices.begin(mount, false)!!
        assertNull(notices.begin(mount, false))
        notices.begin(Intent(Intent.ACTION_MEDIA_EJECT, uri), false)
        assertFalse(notices.visible(first, 5000L))
        val second = notices.begin(mount, false)!!
        assertTrue(notices.visible(second, 5001L))
        assertFalse(notices.visible(second, 5100L))
        notices.reset()
        assertFalse(notices.visible(second, 9000L))
        assertTrue(TvUtilities.readable(true, false, "mounted_ro"))
        assertFalse(TvUtilities.readable(true, true, "mounted"))
        assertFalse(TvUtilities.readable(true, false, "removed"))
    }
}
