@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.orchard.tv.wallpaper

import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.EOFException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class LegacyAerialHttpsSourceTest {
    private val url = "https://sylvan.apple.com/Videos/test.mov"
    private class Reply(url: String, val code: Int, val range: String?, val bytes: ByteArray, val lengthHeader: Int? = null) : HttpsURLConnection(URL(url)) {
        var closed = false
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun connect() = Unit
        override fun getResponseCode() = code
        override fun getCipherSuite() = "TLS"
        override fun getLocalCertificates(): Array<java.security.cert.Certificate>? = null
        override fun getServerCertificates(): Array<java.security.cert.Certificate> = emptyArray()
        override fun getHeaderField(name: String?) = when (name) {
            "Content-Range" -> range
            "Content-Length" -> lengthHeader?.toString()
            else -> null
        }
        override fun getInputStream() = bytes.inputStream()
    }
    private fun spec() = DataSpec.Builder().setUri(url).setPosition(4).setLength(3).build()
    @Test fun movieMetadataCanSeekWithoutDownloadingFromTheBeginning() {
        val reply = Reply(url, 206, "bytes 4-6/99", byteArrayOf(4,5,6))
        val source = LegacyAerialHttpsSource { reply }
        assertEquals(3L, source.open(spec())); assertEquals("bytes=4-6", reply.getRequestProperty("Range"))
        val block = ByteArray(6)
        assertEquals(3, source.read(block,1,4)); assertArrayEquals(byteArrayOf(0,4,5,6,0,0), block)
        assertEquals(C.RESULT_END_OF_INPUT, source.read(block,0,1))
        source.close(); assertTrue(reply.closed); assertNull(source.getUri())
    }
    @Test fun ignoredRangesAndTruncatedReadsAreNotAcceptedAsValidMedia() {
        for ((code, range) in listOf(200 to null, 206 to "bytes 0-2/99", 302 to null)) {
            val reply = Reply(url, code, range, byteArrayOf())
            assertTrue(runCatching { LegacyAerialHttpsSource { reply }.open(spec()) }.isFailure)
            assertTrue(reply.closed)
        }
        val reply = Reply(url,206,"bytes 4-6/99",byteArrayOf(4))
        val source = LegacyAerialHttpsSource { reply }
        source.open(spec()); assertEquals(1, source.read(ByteArray(3),0,3))
        assertTrue(runCatching { source.read(ByteArray(3),0,3) }.exceptionOrNull() is EOFException)
        source.close()
    }

    private fun openEnded() = DataSpec.Builder().setUri(url).setPosition(4).build()

    @Test fun partialResponseLengthCannotMarkTheEndOfTheMovie() {
        val source = LegacyAerialHttpsSource { Reply(url, 206, "bytes 4-6/99", byteArrayOf(4, 5, 6), 3) }
        val bytes = ByteArray(4)
        assertEquals(95L, source.open(openEnded()))
        assertEquals(3, source.read(bytes, 0, 4))
        assertThrows(EOFException::class.java) { source.read(bytes, 0, 1) }
        source.close()
    }

    @Test fun completeResponseAndKnownEndAreNotReportedAsTruncated() {
        val bytes = byteArrayOf(1, 2, 3)
        for ((status, range) in listOf(200 to null, 206 to "bytes 4-6/7", 206 to "bytes 4-6/*", 416 to "bytes */4")) {
            val source = LegacyAerialHttpsSource { Reply(url, status, range, bytes, bytes.size) }
            val spec = if (status == 200) DataSpec.Builder().setUri(url).build() else openEnded()
            assertEquals(if (status == 416) 0L else 3L, source.open(spec))
            if (status != 416) assertEquals(3, source.read(ByteArray(4), 0, 4))
            assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(4), 0, 4))
            source.close()
        }
    }

    @Test fun shortSegmentCanResumeAtTheNextByteWithoutDuplicatingCachedBytes() {
        val replies = listOf(
            Reply(url, 206, "bytes 4-6/9", byteArrayOf(4, 5, 6), 3),
            Reply(url, 206, "bytes 7-8/9", byteArrayOf(7, 8), 2),
        )
        var calls = 0
        val source = LegacyAerialHttpsSource { replies[calls++] }
        val data = ByteArray(9) { if (it < 4) it.toByte() else 0 }
        assertEquals(5L, source.open(openEnded()))
        assertEquals(3, source.read(data, 4, 5))
        assertThrows(EOFException::class.java) { source.read(data, 7, 2) }
        source.close()
        assertEquals(2L, source.open(DataSpec.Builder().setUri(url).setPosition(7).build()))
        assertEquals(2, source.read(data, 7, 2))
        assertEquals(C.RESULT_END_OF_INPUT, source.read(data, 0, 1))
        source.close()
        assertEquals(2, calls)
        assertTrue(replies.all { it.closed })
        assertArrayEquals(ByteArray(9) { it.toByte() }, data)
    }

    @Test fun invalidRangeBoundsAreRejectedAndClosed() {
        for (range in listOf("bytes 4-2/9", "bytes 4-6/6", "bytes 4-8/9", "bytes 4-6/unknown")) {
            val reply = Reply(url, 206, range, byteArrayOf(4, 5, 6), 3)
            assertThrows(java.io.IOException::class.java) { LegacyAerialHttpsSource { reply }.open(openEnded()) }
            assertTrue(reply.closed)
        }
    }
}
