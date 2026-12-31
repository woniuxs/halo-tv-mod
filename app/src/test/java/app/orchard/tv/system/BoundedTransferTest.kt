package app.orchard.tv.system

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class BoundedTransferTest {
    @Test fun exactAndChunkedOversizeNeverExceedBudget() {
        val src = ByteArray(48_037) { it.toByte() }
        val out = ByteArrayOutputStream()
        assertEquals(src.size, copyLimited(src.inputStream(), out, src.size))
        assertArrayEquals(src, out.toByteArray())
        out.reset()
        try { copyLimited(src.inputStream(), out, src.size - 1); fail() }
        catch (_: IOException) { assertTrue(out.size() < src.size) }
    }

    @Test fun cancelledTransferStopsBetweenChunks() {
        val out = ByteArrayOutputStream()
        val src = ByteArray(65536)
        try {
            copyLimited(src.inputStream(), out, src.size) {
                if (out.size() > 0) throw CancellationException()
            }
            fail()
        } catch (_: CancellationException) { assertEquals(16 * 1024, out.size()) }
    }
}
