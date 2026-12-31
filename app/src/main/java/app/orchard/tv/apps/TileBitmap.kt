package app.orchard.tv.apps

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import app.orchard.tv.settings.DockSize
import kotlin.math.abs
import java.io.File

/** Keep the focused tile sharp without decoding a source picture at poster resolution. */
internal fun tileSample(width: Int, height: Int, target: Int): Int {
    val edge = maxOf(width, height)
    var sample = 1
    while (edge / 2 / sample >= target.coerceAtLeast(1)) sample *= 2
    return sample
}

internal fun decodeTileFile(file: File): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    options.inSampleSize = tileSample(options.outWidth, options.outHeight, TileArtFactory.W)
    options.inJustDecodeBounds = false
    return BitmapFactory.decodeFile(file.path, options)
}

/**
 * Measure the empty margins of a TV banner once, when baking the face. A centred logo
 * should use the space available in a compact mask. On busy artwork, keep the entire
 * banner. Never change the aspect ratio or crop a side with a label or badge.
 */
internal fun compactArtScale(src: Bitmap, w: Int, h: Int, shape: Int): Float {
    val fit = DockSize.artScale(w, h, src.width, src.height, shape)
    if (src.width <= src.height || src.width < 16) return fit
    val sw = minOf(src.width, 96)
    val sh = (src.height.toLong() * sw / src.width).toInt().coerceAtLeast(1)
    val sample = try {
        Bitmap.createScaledBitmap(src, sw, sh, true)
    } catch (_: IllegalArgumentException) {
        return fit
    }
    val pixels = IntArray(sw * sh)
    try {
        sample.getPixels(pixels, 0, sw, 0, 0, sw, sh)
    } catch (_: IllegalStateException) {
        return fit
    } finally {
        if (sample !== src) sample.recycle()
    }
    // Estimate each row separately. A horizontal or diagonal colour ramp on a
    // plain banner is empty space, but a badge against it must still be preserved.
    var extent = 0f
    var found = false
    val aspect = src.height.toFloat() / src.width
    for (y in 0 until sh) {
        val row = y * sw
        val bg = pixels[row]
        val end = pixels[row + sw - 1]
        if (bg ushr 24 < 250 || end ushr 24 < 250) return fit
        val dy = (abs((2f * y + 1f) - sh) + 3f) * aspect / sh
        for (x in 1 until sw - 1) {
            val expected = if (bg == end) bg else rowColor(bg, end, x, sw - 1)
            if (colorDelta(expected, pixels[row + x]) <= 20) continue
            if (x <= 2 || x >= sw - 3) return fit
            found = true
            val dx = (abs((2f * x + 1f) - sw) + 3f) / sw
            val d = if (shape == 2) dx * dx + dy * dy else maxOf(dx, dy) * maxOf(dx, dy)
            extent = maxOf(extent, d)
        }
    }
    val cover = h.toFloat() / src.height
    if (!found) return cover
    val margin = if (shape == 2) .88f else .86f
    return (minOf(w, h) * margin / (src.width * kotlin.math.sqrt(extent))).coerceIn(fit, cover)
}

private fun colorDelta(a: Int, b: Int): Int = maxOf(
    abs((a ushr 24) - (b ushr 24)),
    abs((a shr 16 and 255) - (b shr 16 and 255)),
    abs((a shr 8 and 255) - (b shr 8 and 255)),
    abs((a and 255) - (b and 255)),
)

private fun rowColor(left: Int, right: Int, x: Int, span: Int): Int {
    fun channel(bits: Int) =
        ((left ushr bits and 255) * (span - x) + (right ushr bits and 255) * x + span / 2) / span
    return (255 shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

/** Bake once, before drawing the rim. Limit the four-sample pass to small downscaled
 * faces, never allocating a full-size copy of a banner or an extra layer per frame. */
internal fun drawTileArtwork(target: Bitmap, source: Bitmap, shape: Int, outline: Path) {
    val w = target.width
    val h = target.height
    val sx = if (shape == 0) w.toFloat() / source.width else compactArtScale(source, w, h, shape)
    val sy = if (shape == 0) h.toFloat() / source.height else sx
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(sx, sy)
                postTranslate((w - source.width * sx) / 2f, (h - source.height * sy) / 2f)
            })
        }
    }
    if (maxOf(w, h) > 256 || minOf(sx, sy) >= .7f) {
        Canvas(target).drawPath(outline, paint)
        return
    }
    val scratch = Bitmap.createBitmap(w * 2, h * 2, Bitmap.Config.ARGB_8888)
    try {
        Canvas(scratch).apply {
            scale(2f, 2f)
            drawPath(outline, paint)
        }
        paint.shader = null
        Canvas(target).drawBitmap(scratch, null, Rect(0, 0, w, h), paint)
    } finally {
        scratch.recycle()
    }
}
