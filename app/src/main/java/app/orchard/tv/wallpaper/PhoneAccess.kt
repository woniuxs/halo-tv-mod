package app.orchard.tv.wallpaper

import android.content.Context
import java.security.SecureRandom
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** The 3.6 pairing format is shared by the standard, guard and lite servers. */
internal object PhoneAccess {
    // Keep the settings address stable so it can be bookmarked on the same network.
    @Synchronized fun token(context: Context): String {
        val prefs = context.getSharedPreferences("phone_page", Context.MODE_PRIVATE)
        prefs.getString("token", null)?.takeIf { it.length == 8 }?.let { return it }
        return newToken().also { prefs.edit().putString("token", it).apply() }
    }

    /** A TV-only action. Ordinary upgrades and restarts keep existing bookmarks. */
    @Synchronized fun replace(context: Context): String? {
        val old = token(context)
        val prefs = context.getSharedPreferences("phone_page", Context.MODE_PRIVATE)
        var next = newToken()
        while (next == old) next = newToken()
        if (prefs.edit().putString("token", next).commit()) return next
        prefs.edit().putString("token", old).apply()
        return null
    }

    private fun newToken(): String {
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val rnd = SecureRandom()
        return (1..8).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
    }

    // Keep the 3.6 bitmap intact, with a white border supplied by the TV view.
    fun qrSide(bitmapSide: Int, availableSide: Int): Int {
        val modules = bitmapSide / 8
        return if (modules > 0 && availableSide >= modules + 8) availableSide / (modules + 8) * modules
        else availableSide.coerceAtLeast(0) * modules / (modules + 8)
    }
}

/** A single raw binary stream, after both link and parental authentication. This file is
 * shared with native Lite. Never parse a multipart filename or keep the pack in memory. */
internal object PhoneVoiceUpload {
    const val PATH = "/api/kids/voice-pack.bin"
    const val MAX_BYTES = 25L * 1024 * 1024
    private val writing = AtomicBoolean()

    fun receive(cache: File, headers: Map<String, String>, input: InputStream, install: (File) -> Boolean): String {
        val length = headers["content-length"]?.toLongOrNull() ?: return "size"
        if (length !in 1L..MAX_BYTES || headers.containsKey("transfer-encoding")) return "size"
        if (headers["content-type"]?.substringBefore(';')?.trim()?.equals("application/octet-stream", true) != true)
            return "invalid"
        if (!writing.compareAndSet(false, true)) return "busy"
        // Reuse a private slot so even an interrupted process cannot accumulate partial files.
        val part = File(cache, "quiz-voice-upload.bin")
        return try {
            var remaining = length
            val buffer = ByteArray(32 * 1024)
            part.outputStream().use { out ->
                while (remaining > 0) {
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (read <= 0) return "interrupted"
                    out.write(buffer, 0, read)
                    remaining -= read
                }
            }
            // Success requires the built-in pack verifier AND the atomic installation to succeed.
            if (install(part)) "ready" else "invalid"
        } catch (_: IOException) {
            "io"
        } finally {
            try { part.delete() } finally { writing.set(false) }
        }
    }
}
