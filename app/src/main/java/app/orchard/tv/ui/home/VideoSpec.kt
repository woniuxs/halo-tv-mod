@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package app.orchard.tv.ui.home

import androidx.media3.common.C
import androidx.media3.common.Format
import app.orchard.tv.wallpaper.Wallpapers
import java.io.File

internal object VideoSpec {
    fun describe(f: Format): String = buildList {
        add(when (f.sampleMimeType) {
            "video/avc" -> "H.264"
            "video/hevc" -> "H.265"
            "video/av01" -> "AV1"
            else -> f.sampleMimeType?.substringAfter('/') ?: "—"
        })
        if (f.width > 0 && f.height > 0) add(f.width.toString()+"×"+f.height)
        if (f.frameRate > 0) add(java.lang.Math.round(f.frameRate).toString()+" fps")
        if (f.bitrate > 0) add((f.bitrate / 100000).let { "${it / 10}.${it % 10} Mbps" })
        if (hdr(f)) add("HDR")
    }.joinToString("  ")

    private fun hdr(f: Format) = when (f.colorInfo?.colorTransfer) {
        C.COLOR_TRANSFER_ST2084, C.COLOR_TRANSFER_HLG -> true
        else -> false
    }

    // Metadata can justify a heads-up before applying a demanding clip, never a playback verdict.
    // A single common property (4K30, HDR, 1080p60 or a bitrate estimate) is insufficient.
    fun demanding(f: Format): Boolean {
        val pixels = if (f.width > 0 && f.height > 0) f.width.toLong() * f.height else 0L
        val fast = f.frameRate.isFinite() && f.frameRate > 50f
        val heavy = f.bitrate > 40_000_000
        return pixels > 4096L * 2160 || f.bitrate > 80_000_000 ||
            (pixels >= 3840L * 2160 && (fast || heavy || hdr(f))) || (fast && heavy)
    }

    fun warning(file: File): String? = runCatching {
        LocalVideoSurfacePolicy.probe(file, estimateRate = true)?.takeIf(::demanding)?.let(::describe)
    }.getOrNull()

    // Cap work on a rotation. Absence of a warning is not a compatibility guarantee.
    fun inspect(id: String): String? = runCatching {
        if (!Wallpapers.isVideo(id) || Wallpapers.items.none { it.id == id } && id != Wallpapers.VIDEOS) null
        else Wallpapers.videoFilms(id).take(3).firstNotNullOfOrNull { warning(it.file) }
    }.getOrNull()
}
