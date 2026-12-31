package app.orchard.tv.ui.home

import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/** A retriever expects fixed, correctly addressed blocks, apart from the final tail.
 * HTTP 206 alone says nothing about where the response starts or how large it is.
 */
internal object VideoRange {
    const val BLOCK = 512 * 1024L
    private val header = Regex("""bytes (\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)

    fun read(index: Long, range: String?, length: Int, expected: Long?, input: InputStream): Pair<ByteArray, Long> {
        val parts = range?.trim()?.let(header::matchEntire)?.groupValues ?: throw IOException("Missing video range")
        val first = parts[1].toLongOrNull() ?: throw IOException("Invalid range start")
        val last = parts[2].toLongOrNull() ?: throw IOException("Invalid range end")
        val total = parts[3].toLongOrNull() ?: throw IOException("Invalid video size")
        if (total <= first || first % BLOCK != 0L || first / BLOCK != index ||
            (expected != null && total != expected)) throw IOException("Video range changed")
        val size = minOf(BLOCK, total - first).toInt()
        if (last != first + size - 1 || (length >= 0 && length != size)) throw IOException("Invalid block length")
        val bytes = ByteArray(size)
        var n = 0
        while (n < size) {
            val read = input.read(bytes, n, size - n)
            if (read <= 0) throw EOFException("Truncated video range")
            n += read
        }
        if (length < 0 && input.read() != -1) throw IOException("Excess video data")
        return bytes to total
    }
}
