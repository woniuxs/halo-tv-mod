package app.orchard.tv.apps

import java.io.File
import java.io.IOException

/** Only managed catalog pictures are eligible for collection. Never touch external user art. */
internal object IconCache {
    const val INDEX_LIMIT = 4_000_000
    const val IMAGE_LIMIT = 8_000_000
    const val CHOICES = 64

    fun plausible(w: Int, h: Int) = w in 1..8192 && h in 1..8192 && w.toLong() * h <= 16_777_216L

    fun publish(dir: File, text: String): Boolean {
        return try {
            val part = File.createTempFile("index-", ".part", dir)
            try {
                part.writeText(text)
                part.renameTo(File(dir, "index.json"))
            } finally { part.delete() }
        } catch (_: IOException) { false }
    }

    fun prune(dir: File, keep: Set<String>, cutoff: Long) {
        if (keep.isEmpty() || keep.any { name ->
                val file = File(dir, name)
                !file.isFile || file.length() !in 1L..IMAGE_LIMIT.toLong()
            }) return
        dir.listFiles()?.forEach { f ->
            if (f.isFile && f.name !in keep && f.lastModified() <= cutoff &&
                f.extension.lowercase() in setOf("png","jpg","jpeg","webp","part")) f.delete()
        }
    }
}
