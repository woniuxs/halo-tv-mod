package app.orchard.tv.wallpaper

import java.io.File
import java.io.FileOutputStream

/** Publish complete cache files in one rename, so concurrent readers never see half a JSON/photo. */
internal fun File.replaceContents(bytes: ByteArray) {
    val temporary = File.createTempFile(name.padEnd(3, '_'), ".part", parentFile)
    try {
        FileOutputStream(temporary).use { output -> output.write(bytes); output.fd.sync() }
        check(temporary.renameTo(this)) { "Could not publish ${name}" }
    } finally {
        temporary.delete()
    }
}

/** Publish a streamed value only after the writer confirms success and the file is synced. */
internal fun File.replaceWithOutput(writer: (java.io.OutputStream) -> Boolean): Boolean {
    val temporary = File.createTempFile(name.padEnd(3, '_'), ".part", parentFile)
    try {
        val written = FileOutputStream(temporary).use { output ->
            val ok = writer(output)
            if (ok) output.fd.sync()
            ok
        }
        if (!written || temporary.length() == 0L) return false
        check(temporary.renameTo(this)) { "Could not publish ${name}" }
        return true
    } finally {
        temporary.delete()
    }
}

/** Phone uploads and online saves share a gallery. Never overwrite a previous photo, even
 * if the clock has been reset or two requests finish in the same millisecond. */
internal object PhotoImport {
    @Synchronized
    fun store(directory: File, now: Long = System.currentTimeMillis(),
              encode: (java.io.OutputStream) -> Boolean): String? {
        var stamp = now
        var name: String
        var target: File
        do {
            name = (stamp++).toString(36)
            target = File(directory, "$name.jpg")
        } while (target.exists())
        return try {
            if (target.replaceWithOutput(encode)) name else null
        } catch (_: java.io.IOException) {
            null
        }
    }
}
