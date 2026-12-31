package app.orchard.tv.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.LinearGradient
import app.orchard.tv.ui.components.GlassEdge
import android.graphics.RadialGradient
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils
import app.orchard.tv.ui.theme.drawWithHanWeight
import app.orchard.tv.ui.theme.interTypeface
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import kotlin.math.abs

// drawBitmapMesh does not antialias its outer triangles. Keep the *visible* edge inside
// the texture so bilinear sampling blends its alpha with clear texels on both sides.
// This is physical-pixel padding, never part of layout, the radius or focus coordinates.
internal const val DOCK_GUTTER = 2
private const val MESH_COLUMNS = 192
private const val MESH_ROWS = 4

/** Shorten both shoulders together near the ends. The peak remains over the focused tile. */
internal fun dockWaveHalfWidth(width: Float, center: Float, tileWidth: Float): Float =
    minOf(tileWidth * 1.06f, minOf(center, width - center) - tileWidth * 0.10f).coerceAtLeast(0f)

/** The shoulders have zero slope and curvature where they rejoin the original outline. */
internal fun dockWaveRise(distance: Float, halfWidth: Float, height: Float): Float {
    if (halfWidth <= 0f) return 0f
    val u = (abs(distance) / halfWidth).coerceAtMost(1f)
    val v = 1f - u
    return height * v * v * v * (1f + u * (3f + 6f * u))
}

/**
 * One colour per occupied cell and two short edge highlights. Baked into the
 * existing plate texture. No bitmap readback or shimmer thread on focus changes.
 */
// Shared by both preview renderers. Only the rim and the small pool of light
// below each icon should change the wallpaper substantially.
internal const val CLEAR_DOCK_PREVIEW = 0x08FFFFFF
internal const val FROST_DOCK_PREVIEW = 0xAA35425D.toInt()
internal data class DockReflection(val center: Float, val color: Int)
internal data class DockFinish(val width: Float, val cells: List<DockReflection>) {
    fun paint(canvas: Canvas, path: Path, w: Float, h: Float, stroke: Float) {
        val outer = canvas.save()
        // Mesh interpolation samples the gutter. A wide glint must never enter it.
        canvas.clipRect(0f, 0f, w, h)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h,
            intArrayOf(0x16FFFFFF, 0x02FFFFFF, 0x00FFFFFF, 0x06FFFFFF),
            floatArrayOf(0f, .18f, .70f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(path, p)
        val saved = canvas.save()
        canvas.clipPath(path)
        if (width > 0f) {
            val radius = minOf(width * .70f, h * 1.22f)
            val bottom = h * .98f
            canvas.scale(1f, .40f, 0f, bottom)
            for (cell in cells) {
                val c = cell.color and 0xffffff
                p.shader = RadialGradient(cell.center, bottom, radius,
                    intArrayOf(0x24000000 or c, 0x0C000000 or c, c),
                    floatArrayOf(0f, .43f, 1f), Shader.TileMode.CLAMP)
                canvas.drawRect(cell.center - radius, bottom - radius, cell.center + radius, bottom + radius, p)
            }
        }
        canvas.restoreToCount(saved)
        p.style = Paint.Style.STROKE
        p.strokeWidth = stroke
        p.shader = GlassEdge.shader(w, h)
        canvas.drawPath(path, p)
        canvas.restoreToCount(outer)
    }
}

/** Shared by the textured plate, solid tint and lit edge. All images include DOCK_GUTTER. */
internal class DockFocusWave {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private val vertices = FloatArray((MESH_COLUMNS + 1) * (MESH_ROWS + 1) * 2)
    private val colors = IntArray(vertices.size / 2)
    private var lastColor = 0
    private var lastTint = Color.WHITE
    private var tintFilter: PorterDuffColorFilter? = null
    private var meshLeft = Float.NaN
    private var meshTop = Float.NaN
    private var meshW = Float.NaN
    private var meshH = Float.NaN
    private var lastCenter = Float.NaN
    private var lastHalf = Float.NaN
    private var lastRise = Float.NaN

    fun draw(
        canvas: Canvas,
        bitmap: Bitmap,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        centerX: Float,
        tileWidth: Float,
        amount: Float,
        alpha: Int = 255,
        tint: Int = Color.WHITE,
    ) {
        if (width <= 0f || height <= 0f || alpha <= 0) return
        val dx = DOCK_GUTTER * width / (bitmap.width - 2 * DOCK_GUTTER)
        val dy = DOCK_GUTTER * height / (bitmap.height - 2 * DOCK_GUTTER)
        val x0 = left - dx
        val y0 = top - dy
        val w = width + 2f * dx
        val h = height + 2f * dy
        val center = centerX - left
        val halfWidth = dockWaveHalfWidth(width, center, tileWidth)
        val peakHeight = minOf(tileWidth * 0.09f, height * 0.12f) * amount
        // Reduce height with width so the end tiles have the same gentle slope as the middle.
        val rise = peakHeight * (halfWidth / (tileWidth * 1.06f).coerceAtLeast(1f))
        val opacity = alpha.coerceAtMost(255)
        if (rise <= 0f) {
            // The untinted rim follows the fill. Clear paint state but keep the cached fill filter.
            if (tint != Color.WHITE && lastTint != tint) {
                lastTint = tint
                tintFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
            }
            paint.colorFilter = if (tint == Color.WHITE) null else tintFilter
            paint.alpha = opacity
            bounds.set(x0, y0, x0 + w, y0 + h)
            canvas.drawBitmap(bitmap, null, bounds, paint)
            return
        }
        val changed = x0 != meshLeft || y0 != meshTop || w != meshW || h != meshH
        if (changed) {
            meshLeft = x0
            meshTop = y0
            meshW = w
            meshH = h
            for (row in 0..MESH_ROWS) {
                val y = y0 + h * row / MESH_ROWS
                for (column in 0..MESH_COLUMNS) {
                    val at = (row * (MESH_COLUMNS + 1) + column) * 2
                    vertices[at] = x0 + w * column / MESH_COLUMNS
                    vertices[at + 1] = y
                }
            }
        }
        // The glass, shadow and rim may be drawn several times with the same geometry.
        if (changed || center != lastCenter || halfWidth != lastHalf || rise != lastRise) {
            lastCenter = center
            lastHalf = halfWidth
            lastRise = rise
            // Move the first band as a unit. Stretching the very first texels thickened
            // the highlight differently on the two shoulders and at the crest.
            val second = y0 + h / MESH_ROWS
            for (column in 0..MESH_COLUMNS) {
                val lift = dockWaveRise(vertices[column * 2] - centerX, halfWidth, rise)
                val at = column * 2 + 1
                vertices[at] = y0 - lift
                vertices[at + 2 * (MESH_COLUMNS + 1)] = second - lift
            }
        }
        // On some renderers drawBitmapMesh ignores Paint.alpha, or drops the texture
        // when a colour filter is present. Modulate the ARGB pixels with vertex colours
        // instead. Reset both paint properties so working renderers never apply them twice.
        paint.alpha = 255
        paint.colorFilter = null
        val color = (opacity shl 24) or (tint and 0x00ffffff)
        val modulation = if (color == Color.WHITE) null else {
            if (color != lastColor) {
                colors.fill(color)
                lastColor = color
            }
            colors
        }
        canvas.drawBitmapMesh(bitmap, MESH_COLUMNS, MESH_ROWS, vertices, 0, modulation, 0, paint)
    }
}

/**
 * First-row label shared by Compose and native Lite. The tip tracks the tile even when a
 * long label has to slide inwards. Sample the existing wallpaper frost, never the video.
 */
/** Start every move at the last painted geometry, including interrupted reversals. */
internal class BubbleBounds {
    var left = 0f
    var right = 0f
    var tip = 0f
    private var startLeft = 0f
    private var startRight = 0f
    private var startTip = 0f
    private var target = Float.NaN
    fun place(x: Float, w: Float, point: Float, progress: Float) {
        if (target != point) {
            val first = target.isNaN()
            startLeft = if (first) x else left
            startRight = if (first) x + w else right
            startTip = if (first) point else tip
            target = point
        }
        val f = progress.coerceIn(0f, 1f)
        left = startLeft + (x - startLeft) * f
        right = startRight + (x + w - startRight) * f
        tip = startTip + (point - startTip) * f
    }
}

internal class DockNameBubble(context: Context, private val unit: Float, filter: android.graphics.ColorFilter? = null) {
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = interTypeface(context, 600)
        textSize = 17f * unit
        textAlign = Paint.Align.CENTER
        color = Color.WHITE
    }
    private val glass = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = filter }
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x85FFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeWidth = .85f * unit
    }
    private val shape = Path()
    private val matrix = Matrix()
    private var sample: Bitmap? = null
    private var previous: String? = null
    private val bounds = BubbleBounds()
    private var previousWidth = 0f
    private var previousMin = 0f
    private var text = ""
    private var width = 0f

    fun draw(canvas: Canvas, name: String, centerX: Float, top: Float, screenW: Float, screenH: Float, frost: Bitmap?,
             sampleOpacity: Float = .84f, fill: Int = Color.TRANSPARENT, rim: Int = 0x42FFFFFF, stroke: Float = 1.2f,
             margin: Float = 24f * unit, edgeSlot: Int = 0, anchor: Float = centerX, ink: Int = Color.WHITE, progress: Float = 1f) {
        val tipReach = if (edgeSlot == 0) 0f else minOf(anchor, screenW - anchor) - margin + 29f * unit
        val minWidth = maxOf(64f * unit, tipReach)
        val maxWidth = minOf(screenW - 2 * margin, 256f * unit)
        if (maxWidth < 64f * unit) return
        if (name != previous || maxWidth != previousWidth || previousMin != minWidth) {
            previousMin = minWidth
            previous = name
            previousWidth = maxWidth
            val single = name.replace('\n', ' ').replace('\r', ' ')
            text = TextUtils.ellipsize(single, label, maxWidth - 34f * unit, TextUtils.TruncateAt.END).toString()
            width = (label.measureText(text) + 34f * unit).coerceIn(minWidth.coerceAtMost(maxWidth), maxWidth)
        }
        val destination = when (edgeSlot) {
            1 -> margin
            -1 -> screenW - margin - width
            else -> (centerX - width / 2f).coerceIn(margin, (screenW - margin - width).coerceAtLeast(margin))
        }
        bounds.place(destination, width, anchor, progress)
        val left = bounds.left
        val right = bounds.right
        val y = unit
        val bottom = 36f * unit
        val radius = 17.5f * unit
        val middle = y + radius
        val tip = bounds.tip.coerceIn(left + 29f * unit, right - 29f * unit)
        shape.reset()
        shape.moveTo(left + radius, y)
        shape.lineTo(right - radius, y)
        shape.cubicTo(right + radius * .33f, y, right + radius * .33f, bottom, right - radius, bottom)
        shape.lineTo(tip + 11f * unit, bottom)
        shape.cubicTo(tip + 6f * unit, bottom, tip + 3f * unit, 43f * unit, tip, 43f * unit)
        shape.cubicTo(tip - 3f * unit, 43f * unit, tip - 6f * unit, bottom, tip - 11f * unit, bottom)
        shape.lineTo(left + radius, bottom)
        shape.cubicTo(left - radius * .33f, bottom, left - radius * .33f, y, left + radius, y)
        shape.close()
        val current = frost?.takeUnless { it.isRecycled || sampleOpacity <= 0f }
        glass.alpha = (255f * sampleOpacity + .5f).toInt().coerceIn(0, 255)
        label.color = ink
        tint.color = fill
        edge.color = rim
        edge.strokeWidth = (stroke * unit).coerceAtLeast(1f)
        if (sample !== current) {
            sample = current
            glass.shader = current?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        }
        if (current != null) {
            matrix.setScale(screenW / current.width, screenH / current.height)
            matrix.postTranslate(0f, -top)
            glass.shader?.setLocalMatrix(matrix)
            canvas.drawPath(shape, glass)
        }
        if (tint.alpha > 0) canvas.drawPath(shape, tint)
        canvas.drawPath(shape, edge)
        // A new, longer label may arrive while the body is still narrow. Fit it as
        // a whole around its centre so the first and last characters stay visible.
        val midX = (left + right) / 2f
        val textWidth = width - 34f * unit
        val room = right - left - 20f * unit
        val fit = if (textWidth > room) (room / textWidth).coerceIn(0f, 1f) else 1f
        if (fit < 1f) {
            canvas.save()
            canvas.scale(fit, fit, midX, middle)
        }
        drawWithHanWeight(canvas, text, midX, kotlin.math.round(middle - (label.ascent() + label.descent()) / 2f), label)
        if (fit < 1f) canvas.restore()
    }

    companion object {
        const val HEIGHT = 44f
    }
}
