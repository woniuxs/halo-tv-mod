package app.orchard.tv.ui.home

import java.io.ByteArrayInputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class VideoRangeTest {
    @Test fun completeAndFinalRanges() {
        val first = ByteArray(524288) { it.toByte() }
        val (bytes, length) = VideoRange.read(0, "bytes 0-524287/524291", -1, null, first.inputStream())
        assertArrayEquals(first, bytes)
        val tail = byteArrayOf(2, 3, 4)
        assertArrayEquals(tail, VideoRange.read(1, "bytes 524288-524290/524291", 3, length, tail.inputStream()).first)
    }
    @Test fun neverReadsOutsideOneBlock() {
        val body = ByteArrayInputStream(ByteArray(100))
        for (range in listOf(null, "", "bytes 10-12/13", "bytes 0-999999/1000000", "bytes 0-1/12", "bytes 0-1/*")) {
            assertThrows(IOException::class.java) { VideoRange.read(0, range, -1, null, body) }
        }
        assertThrows(IOException::class.java) { VideoRange.read(0, "bytes 0-2/3", 4, null, body) }
        assertThrows(IOException::class.java) { VideoRange.read(0, "bytes 0-2/3", 3, 4L, body) }
        assertEquals(100, body.available())
    }
    @Test fun rejectsTruncatedAndUnexpectedChunkedData() {
        for (n in listOf(0, 2, 4)) {
            assertThrows(IOException::class.java) {
                VideoRange.read(0, "bytes 0-2/3", -1, null, ByteArray(n).inputStream())
            }
        }
    }
}
