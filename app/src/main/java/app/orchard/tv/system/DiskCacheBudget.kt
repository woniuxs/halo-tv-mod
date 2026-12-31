package app.orchard.tv.system

import java.io.File

/** Disk space for reusable cache files. Upload staging and pending installs have their own lifetimes. */
internal object DiskCacheBudget {
    const val LIMIT_BYTES = 1_000_000_000L
    const val TILE_BYTES = 64_000_000L

    // Reserve room for the online preview, saver fallback, wallpaper index and cache metadata.
    const val AERIAL_BYTES = LIMIT_BYTES - TILE_BYTES - 48_000_000L

    /** Call after a tile batch is published. A missing tile is redrawn from the original artwork. */
    fun trimTiles(directory: File, extension: String, limit: Long = TILE_BYTES) {
        val tiles = directory.listFiles { file -> file.isFile && file.extension == extension } ?: return
        var bytes = tiles.sumOf { it.length() }
        if (bytes <= limit) return
        // One stat per timestamp, rather than two filesystem calls for every comparison.
        val dates = tiles.associateWith { it.lastModified() }
        for (file in tiles.sortedWith(compareBy({ dates.getValue(it) }, File::getName))) {
            val length = file.length()
            if (file.delete()) bytes -= length
            if (bytes <= limit) return
        }
    }

    /** Only temporary files left by interrupted requests. Never traverse user media or Media3's cache. */
    fun clearStaleTemporaryFiles(directory: File, now: Long = System.currentTimeMillis()): Long {
        val cutoff = now - 60 * 60 * 1_000L
        val files = directory.listFiles { file ->
            file.isFile && when {
                file.name.startsWith("NanoHTTPD-") -> true
                file.extension == "bin" -> file.name.startsWith("upload") || file.name.startsWith("icon")
                file.extension == "part" -> file.name.startsWith("avatar-") || file.name.startsWith("bing-saver-") ||
                    file.name == "phone-bing-index.json.part"
                else -> false
            }
        } ?: return 0L
        var removed = 0L
        for (file in files) {
            val length = file.length()
            if (file.lastModified() < cutoff && file.delete()) removed += length
        }
        return removed
    }
}
