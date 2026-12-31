package app.orchard.tv.announcements

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class HolidayTest {
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val feed = """{"schema":1,"enabled":true,"announcements":[],"holiday":{
        "enabled":true,"id":"winter-2026","startsAt":"2026-12-23T16:00:00Z","endsAt":"2026-12-24T16:00:00Z",
        "small":{"file":"low.mp4","sha256":"$hash"},"standard":{"file":"high.mp4","sha256":"$hash"}}}"""

    @Test fun textNoticesAndPlaybackAreIndependent() {
        assertTrue(AnnouncementFeed.parse(feed).isEmpty())
        val high = requireNotNull(Holiday.read(feed, false))
        val low = requireNotNull(Holiday.read(feed, true))
        assertEquals("low.mp4", low.file)
        assertEquals("high.mp4", high.file)
        assertEquals(high.receipt, low.receipt)
        assertEquals(high.receipt, Holiday.read(feed.replace("high.mp4", "rev2.mp4"), false)?.receipt)
        assertFalse(high.sound)
        assertFalse(high.live(high.start - 1))
        assertTrue(high.live(high.start))
        assertTrue(high.live(high.end - 1))
        assertFalse(high.live(high.end))
        assertEquals(Holiday.DAY, high.end - high.start)
    }

    @Test fun disabledExpiredFormatAndBadResourcesFailClosed() {
        for (bad in listOf(feed.replaceFirst("true", "false"), feed.replace("true", "false"),
            feed.replace("2026-12-24", "2026-12-23"), feed.replace("2026-12-24", "2026-12-31"),
            feed.replace("2026-12-24", "2026-02-30"), feed.replace(hash, "123"),
            feed.replace("low.mp4", "../file.mp4"), feed.replace("low.mp4", "https://outside.invalid/x.mp4"),
            feed.replace("low.mp4", "x.mp4?more"), feed.replace("low.mp4", "x.apk"), "{}")) {
            assertNull(Holiday.read(bad, true))
        }
    }

    @Test fun checksumBoundAndCancellation() {
        val output = ByteArrayOutputStream()
        assertTrue(Holiday.verify("abc".byteInputStream(), output, hash) { true })
        assertEquals("abc", output.toString())
        assertFalse(Holiday.verify("abcd".byteInputStream(), null, hash) { true })
        assertFalse(Holiday.verify("abc".byteInputStream(), null, hash) { false })
        assertFalse(Holiday.verify("".byteInputStream(), null, hash) { true })
        val sink = object : java.io.OutputStream() {
            var size = 0
            override fun write(b: Int) { size++ }
            override fun write(b: ByteArray, off: Int, len: Int) { size += len }
        }
        assertFalse(Holiday.verify(ByteArray(Holiday.LIMIT + 1).inputStream(), sink, hash) { true })
        assertEquals(Holiday.LIMIT, sink.size)
    }
}
