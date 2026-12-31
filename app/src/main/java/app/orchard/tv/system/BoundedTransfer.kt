package app.orchard.tv.system

import java.io.InputStream
import java.io.OutputStream
import java.io.IOException

/** The response can be chunked, compressed or larger than the advertised length. */
internal fun copyLimited(input: InputStream, output: OutputStream, limit: Int, checkActive: () -> Unit = {}): Int {
    require(limit >= 0)
    val buffer = ByteArray(16 * 1024)
    var count = 0
    while (true) {
        checkActive()
        val n = input.read(buffer)
        if (n < 0) return count
        if (n == 0 || n > limit - count) throw IOException("Invalid or oversized response")
        output.write(buffer, 0, n)
        count += n
    }
}
