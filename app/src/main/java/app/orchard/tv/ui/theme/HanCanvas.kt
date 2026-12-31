package app.orchard.tv.ui.theme

import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import java.text.Bidi

/** Skip the CharArray allocation for typical TV captions. Mixed or directional text
 * still goes through the platform Unicode bidi check before any run is split. */
internal fun needsBidiLayout(text: String): Boolean {
    for (c in text) {
        if (c.code < 0x0590 || c in '\u3000'..'\u303f' || c in '\u3400'..'\u9fff' ||
            c in '\uff01'..'\uff60') continue
        return Bidi.requiresBidi(text.toCharArray(), 0, text.length)
    }
    return false
}

/** Draw a single line with stronger Han strokes and the original glyph advances. */
internal fun drawWithHanWeight(canvas: Canvas, text: String, x: Float, baseline: Float, paint: Paint) {
    if (!hasHan(text) || needsBidiLayout(text)) {
        canvas.drawText(text, x, baseline, paint)
        return
    }

    val alignment = paint.textAlign
    val style = paint.style
    val strokeWidth = paint.strokeWidth
    val left = when (alignment) {
        Paint.Align.LEFT -> x
        Paint.Align.CENTER -> x - paint.measureText(text) / 2f
        Paint.Align.RIGHT -> x - paint.measureText(text)
        else -> x
    }

    fun drawRun(start: Int, end: Int, han: Boolean) {
        if (start == end) return
        val advance = if (start == 0) 0f else if (Build.VERSION.SDK_INT >= 23)
            paint.getRunAdvance(text, 0, text.length, 0, text.length, false, start)
        else paint.measureText(text, 0, start)
        paint.style = if (han) Paint.Style.FILL_AND_STROKE else style
        paint.strokeWidth = if (han) paint.textSize * HAN_STROKE_EM else strokeWidth
        if (Build.VERSION.SDK_INT >= 23) {
            canvas.drawTextRun(text, start, end, 0, text.length, left + advance, baseline, false, paint)
        } else {
            canvas.drawText(text, start, end, left + advance, baseline, paint)
        }
    }

    try {
        paint.textAlign = Paint.Align.LEFT
        var start = 0
        forEachHanRun(text) { hanStart, hanEnd ->
            drawRun(start, hanStart, han = false)
            drawRun(hanStart, hanEnd, han = true)
            start = hanEnd
        }
        drawRun(start, text.length, han = false)
    } finally {
        paint.textAlign = alignment
        paint.style = style
        paint.strokeWidth = strokeWidth
    }
}
