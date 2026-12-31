package app.orchard.tv.apps

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import app.orchard.tv.BuildConfig
import app.orchard.tv.system.DiskCacheBudget
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Tiles as drawn at an earlier start, one file per app, so a cold start shows them at once. Drawing
 * them took a cold start 1.3 s for 24 apps on Xiaomi MiTV-MFTR0, and Home stood without tiles
 * meanwhile, longer on slower TVs (issue #294); reading one back is a few small PNG decodes.
 *
 * A file is used only while its key matches: the app's update time and custom picture, the tile
 * size, the icon style, the language (the label is in it) and Aerial's version (the drawing may
 * change between versions).
 */
object TileDiskCache {
    private const val TAG = "AerialTiles"
    // The largest banner the factory draws is 1776 x 999 (twice the maximum tile width).
    private const val MAX_PNG_BYTES = 8 * 1024 * 1024
    private const val MAX_WIDTH = 2048
    private const val MAX_HEIGHT = 1152
    // Serialize both writes and removals in submission order. Readers see the old or new
    // complete file via rename, and never wait for another package's PNG compression.
    private val mutations = Executors.newSingleThreadExecutor { task ->
        Thread(task, "HaloTV-TileCache").apply { isDaemon = true }
    }
    private lateinit var dir: File

    fun init(context: Context) {
        if (::dir.isInitialized) return
        dir = File(context.cacheDir, "tiles").apply { mkdirs() }
    }

    /** Bumped when tiles are drawn differently, so a build with the same version code redraws them. */
    private const val ART = 5

    fun key(stamp: Long): String =
        "$stamp|${TileArtFactory.W}|${TileArtFactory.unified}|${Locale.getDefault().toLanguageTag()}|${BuildConfig.VERSION_CODE}|$ART"

    private fun file(pkg: String) = File(dir, "$pkg.tile")

    /** The label and tile kept for [pkg] under [key], or null. Off the main thread. */
    fun read(pkg: String, key: String): Pair<String, TileArt>? {
        if (!::dir.isInitialized) return null
        val f = file(pkg).takeIf { it.exists() } ?: return null
        return runCatching {
            DataInputStream(f.inputStream().buffered()).use { input ->
                if (input.readUTF() != key) return null
                val label = input.readUTF()
                val tint = Color(input.readInt())
                val foreAt = Rect(input.readFloat(), input.readFloat(), input.readFloat(), input.readFloat())
                var bytes = ByteArray(0)
                fun image(): Bitmap? {
                    val size = input.readInt()
                    if (size == 0) return null
                    // This stream wraps a local file: available() includes buffered and unread file bytes.
                    require(size in 1..MAX_PNG_BYTES && size <= input.available()) { "invalid picture length" }
                    if (size > bytes.size) bytes = ByteArray(size)
                    input.readFully(bytes, 0, size)
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, size, options)
                    require(options.outWidth in 1..MAX_WIDTH && options.outHeight in 1..MAX_HEIGHT) { "invalid picture dimensions" }
                    options.inJustDecodeBounds = false
                    return BitmapFactory.decodeByteArray(bytes, 0, size, options) ?: error("undecodable picture")
                }
                val back = image() ?: return null
                val fore = image()
                val backdrop = image() ?: return null
                label to TileArt(back.asImageBitmap(), fore?.asImageBitmap(), foreAt, tint, backdrop.asImageBitmap())
            }
        }.onFailure { Log.w(TAG, "could not read the kept tile of $pkg", it) }.getOrNull()
    }

    /** Only the label and color kept for [pkg] under [key], or null: the few bytes at the file's start. */
    fun readHeader(pkg: String, key: String): Pair<String, Color>? {
        if (!::dir.isInitialized) return null
        val f = file(pkg).takeIf { it.exists() } ?: return null
        return runCatching {
            DataInputStream(f.inputStream().buffered(512)).use { input ->
                if (input.readUTF() != key) return null
                input.readUTF() to Color(input.readInt())
            }
        }.getOrNull()
    }

    // Rapid changes of the grid size or artwork can enqueue several complete sets of
    // bitmaps while the worker is still compressing the first set. Keep only the last
    // not-yet-started write per package. Queue tickets never capture a bitmap.
    private class Pending(val key: String, val label: String, val art: TileArt, val ticket: Any)
    private val pending = HashMap<String, Pending>()

    fun write(pkg: String, key: String, label: String, art: TileArt) {
        if (!::dir.isInitialized) return
        val ticket = Any()
        synchronized(pending) {
            pending[pkg] = Pending(key, label, art, ticket)
            mutations.execute { writeCurrent(pkg, ticket) }
        }
    }

    private fun writeCurrent(pkg: String, ticket: Any) {
        val request = synchronized(pending) {
            if (pending[pkg]?.ticket !== ticket) return
            pending.remove(pkg) ?: return
        }
        val art = request.art
        val tmp = File(dir, "$pkg.tmp")
        runCatching {
            DataOutputStream(tmp.outputStream().buffered()).use { out ->
                out.writeUTF(request.key)
                out.writeUTF(request.label)
                out.writeInt(art.tint.toArgb())
                art.foreAt.run { out.writeFloat(left); out.writeFloat(top); out.writeFloat(right); out.writeFloat(bottom) }
                val png = ByteArrayOutputStream(8192)
                for (image in listOf(art.back, art.fore, art.backdrop)) {
                    if (image == null) {
                        out.writeInt(0)
                        continue
                    }
                    png.reset()
                    check(image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, png) && png.size() in 1..MAX_PNG_BYTES) {
                        "could not encode picture"
                    }
                    out.writeInt(png.size())
                    png.writeTo(out)
                }
            }
            check(tmp.renameTo(file(pkg))) { "could not replace cached tile" }
        }.onFailure { Log.w(TAG, "could not keep the tile of $pkg", it) }
        tmp.delete()
    }

    /** Drops old tiles after all writes submitted for this catalog load. */
    fun keepOnly(packages: Set<String>) {
        if (!::dir.isInitialized) return
        synchronized(pending) {
            pending.keys.retainAll(packages)
            mutations.execute {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && (f.extension == "tmp" || f.name.removeSuffix(".tile") !in packages)) f.delete()
                }
                DiskCacheBudget.trimTiles(dir, "tile")
            }
        }
    }
}
