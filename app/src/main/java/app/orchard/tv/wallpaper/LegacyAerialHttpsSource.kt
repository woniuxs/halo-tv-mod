@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.orchard.tv.wallpaper

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import app.orchard.tv.system.CompatibleHttp
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import javax.net.ssl.HttpsURLConnection

/** Old Android ignores network_security_config. Use the same host-scoped CA as the film posters. */
internal class LegacyAerialHttpsSource(
    private val openConnection: (String) -> HttpsURLConnection,
) : BaseDataSource(true) {
    constructor(context: Context) : this({ url -> CompatibleHttp.openAerialThumbnail(context, url) })

    private companion object {
        val contentRange = Regex("""bytes ([0-9]+)-([0-9]+)/([0-9]+|\*)""", RegexOption.IGNORE_CASE)
    }
    private var connection: HttpsURLConnection? = null
    private var stream: InputStream? = null
    private var address: Uri? = null
    private var left = C.LENGTH_UNSET.toLong()

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        val c = openConnection(dataSpec.uri.toString())
        connection = c
        try {
            c.connectTimeout = 5_000
            c.readTimeout = 8_000
            c.setRequestProperty("Accept-Encoding", "identity")
            val start = dataSpec.position
            val length = dataSpec.length
            val end = if (length == C.LENGTH_UNSET.toLong()) "" else (start + length - 1).toString()
            if (start > 0 || end.isNotEmpty()) c.setRequestProperty("Range", "bytes=$start-$end")
            val status = c.responseCode
            val range = c.getHeaderField("Content-Range")?.trim().orEmpty()
            if (status == 416 && range == "bytes */$start") {
                left = 0
            } else {
                val body = c.getHeaderField("Content-Length")?.toLongOrNull()?.takeIf { it >= 0 }
                val available = when (status) {
                    200 -> {
                        if (start != 0L) throw IOException("Film server ignored seek")
                        body
                    }
                    206 -> {
                        val parts = contentRange.matchEntire(range)?.groupValues
                            ?: throw IOException("Invalid film range")
                        val last = parts[2].toLongOrNull() ?: throw IOException("Invalid film range end")
                        val total = parts[3].toLongOrNull()
                        if (parts[1].toLongOrNull() != start || last < start ||
                            (parts[3] != "*" && (total == null || last >= total)) ||
                            (body != null && body - 1 != last - start)) throw IOException("Inconsistent film range")
                        // An open-ended read consumed by Media3 describes the remaining
                        // document, not just this response. A short body must be retried.
                        total?.minus(start) ?: body
                    }
                    else -> throw IOException("Film HTTP $status")
                }
                left = if (length != C.LENGTH_UNSET.toLong()) length else available ?: C.LENGTH_UNSET.toLong()
                stream = c.inputStream
            }
            address = dataSpec.uri
            transferStarted(dataSpec)
            return left
        } catch (e: Exception) {
            c.disconnect()
            connection = null
            throw e
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (left == 0L) return C.RESULT_END_OF_INPUT
        val n = requireNotNull(stream).read(buffer, offset, if (left < 0) length else minOf(left, length.toLong()).toInt())
        if (n < 0 && left > 0) throw EOFException("Incomplete film range")
        if (n > 0) {
            if (left > 0) left -= n
            bytesTransferred(n)
        }
        return n
    }

    override fun getResponseHeaders(): Map<String, List<String>> =
        connection?.headerFields?.entries?.filter { it.key != null }?.associate { it.key to it.value }.orEmpty()

    override fun getUri(): Uri? = address
    override fun close() {
        try { stream?.close() } finally {
            stream = null
            connection?.disconnect()
            connection = null
            if (address != null) { address = null; transferEnded() }
        }
    }
}
