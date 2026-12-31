package app.orchard.tv.lite

import android.content.res.Resources
import android.graphics.Bitmap
import android.util.LruCache
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

object Glyphs {
    private data class Key(val id: Int, val size: Int, val color: Int)
    private val images = object : LruCache<Key, Bitmap>(512 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap) = value.byteCount
    }

    /** Views may still display the returned bitmaps. Drop only the cache's references. */
    internal fun trimMemory() = images.evictAll()

    @Suppress("UNUSED_PARAMETER")
    fun image(glyph: Glyph, size: Int, color: Int, level: Float = 1f, fit: Boolean = false,
              resources: Resources, control: Boolean = false): Bitmap {
        val key = Key(glyph.resource(level), size.coerceAtLeast(1), color)
        images.get(key)?.let { return it }
        val raster = Bitmap.createBitmap(key.size, key.size, Bitmap.Config.ARGB_8888)
        draw(resources, Canvas(raster), key.id, key.size.toFloat(), color)
        images.put(key, raster)
        return raster
    }

    fun draw(res: Resources, canvas: Canvas, id: Int, size: Float, tint: Int) {
        val ink = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
        }
        val mask = ControlSymbols.mask(res, id, ceil(size).toInt().coerceAtLeast(1))
        canvas.drawBitmap(mask, null, RectF(0f, 0f, size, size), ink)
    }
}

/**
 * SVG path data to an android.graphics.Path, every command (arcs as cubic Béziers). Android's own
 * parser is hidden before API 26 in androidx only, and Lite carries no AndroidX.
 */
object SvgPath {
    fun parse(d: String): Path {
        val path = Path()
        val t = Tokens(d)
        var cx = 0f; var cy = 0f // current point
        var sx = 0f; var sy = 0f // subpath start
        var lcx = 0f; var lcy = 0f // last control point
        var last = ' '
        var cmd = ' '
        while (true) {
            t.skipSeparators()
            if (t.done()) break
            if (t.atCommand()) cmd = t.command() else if (cmd == 'M') cmd = 'L' else if (cmd == 'm') cmd = 'l'
            val rel = cmd.isLowerCase()
            val ox = if (rel) cx else 0f
            val oy = if (rel) cy else 0f
            when (cmd.uppercaseChar()) {
                'M' -> { cx = ox + t.num(); cy = oy + t.num(); path.moveTo(cx, cy); sx = cx; sy = cy }
                'L' -> { cx = ox + t.num(); cy = oy + t.num(); path.lineTo(cx, cy) }
                'H' -> { cx = ox + t.num(); path.lineTo(cx, cy) }
                'V' -> { cy = oy + t.num(); path.lineTo(cx, cy) }
                'C' -> {
                    val x1 = ox + t.num(); val y1 = oy + t.num(); val x2 = ox + t.num(); val y2 = oy + t.num()
                    cx = ox + t.num(); cy = oy + t.num()
                    path.cubicTo(x1, y1, x2, y2, cx, cy); lcx = x2; lcy = y2
                }
                'S' -> {
                    val x1 = if (last.uppercaseChar() in "CS") 2 * cx - lcx else cx
                    val y1 = if (last.uppercaseChar() in "CS") 2 * cy - lcy else cy
                    val x2 = ox + t.num(); val y2 = oy + t.num()
                    cx = ox + t.num(); cy = oy + t.num()
                    path.cubicTo(x1, y1, x2, y2, cx, cy); lcx = x2; lcy = y2
                }
                'Q' -> {
                    val x1 = ox + t.num(); val y1 = oy + t.num()
                    cx = ox + t.num(); cy = oy + t.num()
                    path.quadTo(x1, y1, cx, cy); lcx = x1; lcy = y1
                }
                'T' -> {
                    val x1 = if (last.uppercaseChar() in "QT") 2 * cx - lcx else cx
                    val y1 = if (last.uppercaseChar() in "QT") 2 * cy - lcy else cy
                    cx = ox + t.num(); cy = oy + t.num()
                    path.quadTo(x1, y1, cx, cy); lcx = x1; lcy = y1
                }
                'A' -> {
                    val rx = t.num(); val ry = t.num(); val rot = t.num()
                    val large = t.flag(); val sweep = t.flag()
                    val x = ox + t.num(); val y = oy + t.num()
                    arc(path, cx, cy, x, y, rx, ry, rot, large, sweep)
                    cx = x; cy = y
                }
                'Z' -> { path.close(); cx = sx; cy = sy }
                else -> break
            }
            last = cmd
        }
        return path
    }

    private class Tokens(val s: String) {
        var i = 0
        fun done() = i >= s.length
        fun skipSeparators() { while (i < s.length && (s[i] == ' ' || s[i] == ',' || s[i] == '\n' || s[i] == '\t')) i++ }
        fun atCommand() = s[i].isLetter() && s[i] != 'e' && s[i] != 'E'
        fun command() = s[i++]
        fun flag(): Boolean { skipSeparators(); return s[i++] == '1' }
        fun num(): Float {
            skipSeparators()
            val start = i
            if (i < s.length && (s[i] == '-' || s[i] == '+')) i++
            var dot = false
            while (i < s.length) {
                val c = s[i]
                if (c.isDigit()) i++
                else if (c == '.' && !dot) { dot = true; i++ }
                else if ((c == 'e' || c == 'E') && i + 1 < s.length) { i++; if (s[i] == '-' || s[i] == '+') i++ }
                else break
            }
            return s.substring(start, i).toFloat()
        }
    }

    /** An SVG elliptical arc as cubic Béziers (the SVG spec's endpoint-to-center conversion). */
    private fun arc(path: Path, x0: Float, y0: Float, x: Float, y: Float, rxIn: Float, ryIn: Float, angle: Float, large: Boolean, sweep: Boolean) {
        if (x0 == x && y0 == y) return
        var rx = abs(rxIn).toDouble(); var ry = abs(ryIn).toDouble()
        if (rx == 0.0 || ry == 0.0) { path.lineTo(x, y); return }
        val phi = Math.toRadians(angle.toDouble())
        val cosP = cos(phi); val sinP = sin(phi)
        val dx = (x0 - x) / 2.0; val dy = (y0 - y) / 2.0
        val x1 = cosP * dx + sinP * dy
        val y1 = -sinP * dx + cosP * dy
        val lambda = (x1 * x1) / (rx * rx) + (y1 * y1) / (ry * ry)
        if (lambda > 1) { rx *= sqrt(lambda); ry *= sqrt(lambda) }
        val num = rx * rx * ry * ry - rx * rx * y1 * y1 - ry * ry * x1 * x1
        val den = rx * rx * y1 * y1 + ry * ry * x1 * x1
        var coef = sqrt(maxOf(0.0, num / den))
        if (large == sweep) coef = -coef
        val cxp = coef * rx * y1 / ry
        val cyp = -coef * ry * x1 / rx
        val cx = cosP * cxp - sinP * cyp + (x0 + x) / 2.0
        val cy = sinP * cxp + cosP * cyp + (y0 + y) / 2.0
        val theta1 = atan2((y1 - cyp) / ry, (x1 - cxp) / rx)
        var delta = atan2((-y1 - cyp) / ry, (-x1 - cxp) / rx) - theta1
        if (!sweep && delta > 0) delta -= 2 * PI
        if (sweep && delta < 0) delta += 2 * PI
        val segments = ceil(abs(delta) / (PI / 2)).toInt().coerceAtLeast(1)
        val step = delta / segments
        val k = 4.0 / 3.0 * tan(step / 4)
        var t = theta1
        for (n in 0 until segments) {
            val c1 = cos(t); val s1 = sin(t)
            val c2 = cos(t + step); val s2 = sin(t + step)
            fun px(ex: Double, ey: Double) = (cx + rx * ex * cosP - ry * ey * sinP).toFloat()
            fun py(ex: Double, ey: Double) = (cy + rx * ex * sinP + ry * ey * cosP).toFloat()
            path.cubicTo(
                px(c1 - k * s1, s1 + k * c1), py(c1 - k * s1, s1 + k * c1),
                px(c2 + k * s2, s2 - k * c2), py(c2 + k * s2, s2 - k * c2),
                px(c2, s2), py(c2, s2),
            )
            t += step
        }
    }
}
