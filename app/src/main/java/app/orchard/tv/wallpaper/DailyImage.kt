package app.orchard.tv.wallpaper

import android.graphics.BitmapFactory
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile

internal object DailyImage {
    private const val MAX_PHOTO = 32 * 1024 * 1024

    // Some camera/CDN JPEGs carry alignment padding after EOI. Only accept a bounded run
    // of zeroes or ASCII whitespace, never an arbitrary earlier marker in the image data.
    private fun complete(file: RandomAccessFile): Boolean {
        if (file.readUnsignedShort() != 0xffd8) return false
        val length = file.length()
        file.seek(length - 2)
        if (file.readUnsignedShort() == 0xffd9) return true
        val tail = ByteArray(minOf(length, 4098L).toInt())
        file.seek(length - tail.size)
        file.readFully(tail)
        var i = tail.lastIndex
        while (i > 0) {
            when (tail[i].toInt()) {
                0, 9, 10, 13, 32 -> i--
                else -> break
            }
        }
        return i > 0 && tail[i] == 0xd9.toByte() && tail[i - 1] == 0xff.toByte()
    }

    fun valid(file: File): Boolean {
        if (!file.isFile || file.length() !in 4L..MAX_PHOTO.toLong()) return false
        return runCatching {
            val complete = RandomAccessFile(file, "r").use(::complete)
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (complete) BitmapFactory.decodeFile(file.path, size)
            complete && size.outWidth in 1..16384 && size.outHeight in 1..16384 && size.outMimeType == "image/jpeg"
        }.getOrDefault(false)
    }

    private fun downloadPart(path: String, part: File, limit: Int) {
        part.outputStream().use { stream -> transfer(path, limit, stream); stream.fd.sync() }
    }

    /**
     * The daily cache is shared by Home and the photo saver. Stage a market change before
     * replacing any photos. An empty feed or a late network failure must leave the old
     * index, pictures and market marker usable offline. All callers are worker threads.
     */
    @Synchronized
    internal fun updateDaily(
        directory: File, images: JSONArray, market: String, oldMarket: String, uhd: Boolean,
        selected: () -> String, download: ((String, File) -> Unit)? = null,
    ): Boolean {
        // Called under the per-process batch lock. Don't reclaim pinned JPEGs or
        // change the previous index if the new batch cannot fit.
        directory.listFiles()?.forEach {
            if (it.name.startsWith("daily-") && it.name.endsWith(".part") && it.isFile &&
                System.currentTimeMillis() - it.lastModified() > 86_400_000L) it.delete()
        }
        var remaining = 64L * 1024 * 1024
        val dates = HashSet<String>()
        val dayPattern = Regex("[0-9]{8}")
        val index = JSONArray()
        val marker = File(directory, "market")
        val indexFile = File(directory, "index.json")
        val previous = if (indexFile.isFile) indexFile.readText() else ""
        val replaceMarket = (if (marker.isFile) marker.readText() else oldMarket) != market
        val oldEntries = runCatching { JSONArray(previous) }.getOrNull()
        val oldByDate = HashMap<String, JSONObject>()
        if (oldEntries != null) for (i in 0 until oldEntries.length()) {
            val entry = oldEntries.optJSONObject(i) ?: continue
            oldByDate[entry.optString("date")] = entry
        }
        val pending = HashMap<String, Int>()
        val replacements = LinkedHashMap<File, File>()
        try {
            // The request asks for up to eight days. Reject malformed or duplicate dates
            // instead of publishing an empty or ambiguous list to the picker.
            if (images.length() !in 1..8) throw IOException("Invalid daily wallpaper list")
            for (i in 0 until images.length()) {
                val image = images.getJSONObject(i)
                val day = image.getString("startdate")
                if (!dayPattern.matches(day) || !dates.add(day)) throw IOException("Invalid daily wallpaper date")
                val file = File(directory, "$day.jpg")
                val replace = replaceMarket || oldByDate[day]?.optBoolean("pendingMarket") == true
                if (replace) pending[day] = i
                if ((replace && selected() != "daily:$day") || !valid(file)) {
                    val path = if (uhd) image.getString("urlbase") + "_UHD.jpg" else image.getString("url")
                    val part = File.createTempFile("daily-", ".part", directory)
                    replacements[file] = part
                    val free = directory.usableSpace
                    val space = if (free > 0L) free - 16L * 1024 * 1024 else remaining
                    val limit = minOf(remaining, space, MAX_PHOTO.toLong())
                    if (limit < 4) throw IOException("Daily staging budget exhausted")
                    if (download == null) downloadPart(path, part, limit.toInt()) else download(path, part)
                    if (part.length() > limit) throw IOException("Daily staging budget exceeded")
                    remaining -= part.length()
                    if (!valid(part)) throw IOException("Invalid daily wallpaper")
                }
                val copyright = image.optString("copyright")
                val title = image.optString("title").ifBlank { copyright.substringBefore(" (").ifBlank { day } }
                index.put(JSONObject().put("date", day).put("title", title).put("caption", copyright)
                    .put("start", image.optString("fullstartdate")))
            }
            // The user can select yesterday's photo while the downloads are in flight.
            val id = selected()
            val pin = id.removePrefix("daily:")
            if (id.startsWith("daily:") && dayPattern.matches(pin) && pin !in dates &&
                File(directory, "$pin.jpg").isFile) {
                oldByDate[pin]?.let { item ->
                    dates.add(pin)
                    if (replaceMarket) item.put("pendingMarket", true)
                    index.put(item)
                }
            }
            // Never attach the new market's caption to a still-pinned file.
            for ((day, i) in pending) {
                val file = File(directory, "$day.jpg")
                if (valid(file) && (day == pin || file !in replacements)) {
                    val item = oldByDate[day] ?: JSONObject().put("date", day).put("title", day)
                    index.put(i, item.put("pendingMarket", true))
                }
            }
            for ((target, part) in replacements) {
                if (target.nameWithoutExtension == pin && valid(target)) continue
                if (!part.renameTo(target)) throw IOException("Could not publish daily wallpaper")
            }
            val content = index.toString()
            if (previous != content) indexFile.replaceContents(content.toByteArray())
            if (replaceMarket || !marker.exists()) marker.replaceContents(market.toByteArray())
            directory.listFiles()?.forEach { file ->
                val day = file.nameWithoutExtension
                if (file.extension == "jpg" && dayPattern.matches(day) && day !in dates && day != pin) file.delete()
            }
            return previous != content || replacements.isNotEmpty()
        } finally {
            replacements.values.forEach { it.delete() }
        }
    }

    fun <T> withPhoto(dir: File, path: String, consume: (File) -> T): T {
        val part = File.createTempFile("halo-day-", ".part", dir)
        return try {
            part.outputStream().use { transfer(path, 8_000_000, it) }
            consume(part)
        } finally { part.delete() }
    }

    fun bytes(path: String, limit: Int): ByteArray =
        ByteArrayOutputStream().apply { transfer(path, limit, this) }.toByteArray()

    private fun transfer(path: String, limit: Int, output: OutputStream) {
        if (!path.startsWith("/") || path.startsWith("//")) throw IOException("Invalid Bing path")
        val address = "https://cn.bing.com$path"
        val c = app.orchard.tv.system.CompatibleHttp.open(address)
        try {
            c.instanceFollowRedirects = false
            if (c.responseCode != 200 || c.contentLength > limit) throw IOException("Invalid Bing response")
            val start = SystemClock.elapsedRealtime()
            var length = 0L
            c.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    length += n
                    if (length > limit || SystemClock.elapsedRealtime() - start > 120_000)
                        throw IOException("Bing download limit exceeded")
                    output.write(buffer, 0, n)
                }
            }
            if (c.contentLength >= 0 && c.contentEncoding.isNullOrEmpty() && length != c.contentLength.toLong())
                throw IOException("Incomplete Bing response")
        } finally { c.disconnect() }
    }
}
