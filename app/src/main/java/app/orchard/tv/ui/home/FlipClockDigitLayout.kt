package app.orchard.tv.ui.home

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.ceil

/** Fit all four cards to the same visible height and the same vertical stretch. */
internal class FlipClockDigitLayout(typeface: Typeface) {
    private data class Glyph(val text: String, val ink: Rect)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        this.typeface = typeface
        textAlign = Paint.Align.LEFT
        textSize = PROBE_SIZE
    }
    private val glyphs = Array(10) { index ->
        val text = index.toString()
        val ink = Rect()
        paint.getTextBounds(text, 0, text.length, ink)
        if (ink.isEmpty) {
            val advance = paint.measureText(text).takeIf { it > 0f } ?: (PROBE_SIZE * 0.6f)
            ink.set(0, -(PROBE_SIZE * 0.74f).toInt(), ceil(advance).toInt(), 0)
        }
        Glyph(text, ink)
    }
    private val shortestInkHeightPerEm = glyphs.minOf { it.ink.height() } / PROBE_SIZE
    private val widestInkAspect = glyphs.maxOf { it.ink.width().toFloat() / it.ink.height() }
    private var lastWidth = -1f
    private var lastHeight = -1f
    private var inkHeight = 0f

    fun prepare(cardWidth: Float, cardHeight: Float) {
        if (cardWidth == lastWidth && cardHeight == lastHeight) return
        lastWidth = cardWidth
        lastHeight = cardHeight
        inkHeight = fittedFlipDigitHeight(cardWidth, cardHeight, shortestInkHeightPerEm, widestInkAspect)
    }

    fun draw(canvas: Canvas, card: RectF, digit: Char, color: Int) {
        val glyph = glyphs.getOrNull(digit - '0') ?: return
        val scale = inkHeight / glyph.ink.height()
        paint.color = color
        val checkpoint = canvas.save()
        canvas.translate(card.centerX(), card.centerY())
        canvas.scale(scale / FLIP_CLOCK_DIGIT_VERTICAL_STRETCH, scale)
        canvas.drawText(glyph.text, -glyph.ink.exactCenterX(), -glyph.ink.exactCenterY(), paint)
        canvas.restoreToCount(checkpoint)
    }

    private companion object {
        const val PROBE_SIZE = 256f
    }
}
