package app.orchard.tv.apps

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import app.orchard.tv.wallpaper.Images
import app.orchard.tv.wallpaper.replaceWithOutput
import java.io.File
import java.io.InputStream

/**
 * Pictures the owner chose for app tiles, sent from the phone page. Each is cropped to the tile's
 * 16:9 and kept by package name in files/icons; a tile with one draws it instead of the app's own
 * artwork (AppCatalog). Only the owner's own uploads live here, and removing one only ever deletes
 * that app's file.
 */
object CustomIcons {
    /** 1280×720: sharp on a 4K UI's 704 px tile, small enough to decode on every app reload. */
    private const val W = 1280
    private const val H = 720

    /** Bumped on every change, so Home reloads its tiles. */
    var version by mutableIntStateOf(0); private set

    /**
     * Told of every change on the main thread, even while Home's Compose window is stopped (an
     * upload from the phone, PR #997). A plain callback: this file is shared with Lite, which has
     * no coroutines.
     */
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    fun onChange(listener: () -> Unit) { listeners += listener }

    fun removeOnChange(listener: () -> Unit) { listeners -= listener }

    @Volatile private lateinit var dir: File

    @Synchronized fun init(context: Context) {
        val target = File(context.filesDir, "icons")
        if (::dir.isInitialized && dir == target) return
        // A new storage context must not inherit another root's icon metadata.
        target.mkdirs()
        presence.clear()
        inputChanges.clear()
        dir = target
    }

    /** By package name; a pinned input's key holds slashes, so it goes by a hash of the key. */
    private fun fileFor(pkg: String) = if (isValidKey(pkg)) File(dir, "$pkg.png") else File(dir, "input-${hash(pkg)}.png")

    // Identical lower-case file names, without creating 20 Formatters per input and lookup.
    private fun hash(key: String): String {
        val bytes = java.security.MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        val hex = "0123456789abcdef"
        return buildString(bytes.size * 2) {
            for (b in bytes) {
                val n = b.toInt() and 255
                append(hex[n ushr 4])
                append(hex[n and 15])
            }
        }
    }

    fun has(pkg: String): Boolean = ::dir.isInitialized && fileFor(pkg).exists()

    // Reuse metadata that the catalogue already reads. putIfAbsent prevents a
    // concurrent old scan from overriding a later explicit save or clear.
    private val presence = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    fun cachedPresence(pkg: String): Boolean? = presence[pkg]

    // Input art is looked up on every rearrangement. An app upload must not invalidate all
    // HDMI tiles. Identity tokens also distinguish same-timestamp replacements and removals.
    private val inputChanges = java.util.concurrent.ConcurrentHashMap<String, Any>()
    internal fun inputRevision(key: String): Any? = inputChanges[key] ?: if (::dir.isInitialized) dir else null
    private fun recordChange(pkg: String, present: Boolean) {
        presence[pkg] = present
        if (pkg.startsWith("input:")) inputChanges[pkg] = Any()
    }

    /** When the app's picture last changed; 0 without one. Part of the tile cache's key. */
    fun stamp(pkg: String): Long {
        if (!::dir.isInitialized) return 0L
        return fileFor(pkg).lastModified().also { presence.putIfAbsent(pkg, it != 0L) }
    }

    /** The app's picture at a size sufficient for this TV's tile, or null. Off the main thread. */
    fun load(pkg: String): Bitmap? {
        if (!::dir.isInitialized) return null
        val file = fileFor(pkg)
        val available = file.isFile
        presence.putIfAbsent(pkg, available)
        return if (available) decodeTileFile(file) else null
    }

    /** Stores [input] as the app's picture. Off the main thread; false if it is not an image. */
    fun save(pkg: String, input: InputStream, cacheDir: File): Boolean {
        val tmp = File.createTempFile("icon", ".bin", cacheDir)
        return try {
            tmp.outputStream().use { input.copyTo(it) }
            val bmp = Images.decodeCover(tmp, W, H) ?: return false
            try {
                fileFor(pkg).replaceWithOutput { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    .also { if (it) recordChange(pkg, true) }
            } finally {
                bmp.recycle()
            }
        } finally {
            tmp.delete()
        }
    }

    fun clear(pkg: String) {
        val file = fileFor(pkg)
        if (file.delete() || !file.isFile) recordChange(pkg, false) else presence[pkg] = true
    }

    /** Called on the main thread after a save or clear. */
    fun changed() {
        version++
        for (listener in listeners) listener()
    }

    /** A package name, kept as a plain file name. */
    private val packagePattern = Regex("^[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)+$")
    fun isValidKey(pkg: String): Boolean = packagePattern.matches(pkg)
}
