package app.orchard.tv.lite

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator

class FlipClockView internal constructor(
    context: Context,
    outlineLargeDigits: Boolean,
) : View(context) {
    constructor(context: Context) : this(context, Build.VERSION.SDK_INT in 21..22)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val digitTypeface = Ui.font(FLIP_CLOCK_DIGIT_WEIGHT, 32f, context)
    private val legacyDigits = if (outlineLargeDigits) LegacyFlipClockDigits(context, digitTypeface, false) else null
    private val digitLayout = if (legacyDigits == null) FlipClockDigitLayout(digitTypeface) else null
    private val textTypeface = interTypeface(context, 400)
    private val metrics = Paint.FontMetrics()
    private val card = RectF()
    private val topHalf = RectF()
    private val bottomHalf = RectF()
    private var current = "0000"
    private var previous = current
    private var initialized = false
    private var info = ""
    private var seconds: String? = null
    private var lowBrightness = false
    private val digitColor get() = if (lowBrightness) FLIP_CLOCK_DIM_COLOR else Color.rgb(244, 244, 244)
    private var progress = 1f
    private var animator: ValueAnimator? = null

    fun setContents(time: String, newInfo: String, newSeconds: String? = null, dimText: Boolean = false) {
        val brightnessChanged = lowBrightness != dimText
        lowBrightness = dimText
        val secondChanged = seconds != newSeconds
        seconds = newSeconds
        if (!initialized) {
            current = time
            previous = time
            initialized = true
        } else if (time != current) {
            animator?.cancel()
            previous = current
            current = time
            progress = 0f
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 620L
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { progress = it.animatedValue as Float; invalidate() }
                start()
            }
        } else if (info == newInfo && !secondChanged && !brightnessChanged) return
        info = newInfo
        invalidate()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Keep the clock within 83% of the canvas and centered vertically.
        val cardSize = minOf(w * 0.22f, h * 0.42f, w * 0.90f / 2.14f)
        val infoMax = h * 0.043f
        val infoSize = (cardSize * 0.082f).coerceIn(minOf(18f, infoMax), infoMax)
        val infoGap = cardSize * 0.13f
        val infoHeight = infoSize * 1.30f
        val startY = (h - cardSize - infoGap - infoHeight) * 0.5f
        val clockWidth = w * if (seconds == null) .83f else .74f
        val smallGap = w * 0.008f
        val middleGap = w * 0.052f
        val digitWidth = (clockWidth - middleGap - 2f * smallGap) / 4f
        val digitCenterY = startY + cardSize * 0.485f
        val digitHalfHeight = cardSize * 1.17f * 0.45f
        val top = (digitCenterY - digitHalfHeight).coerceAtLeast(0f)
        val bottom = digitCenterY + digitHalfHeight
        legacyDigits?.prepare(digitWidth, bottom - top, canvas.isHardwareAccelerated)
        digitLayout?.prepare(digitWidth, bottom - top)
        var x = (w - clockWidth) * 0.5f
        for (index in 0..3) {
            card.set(x, top, x + digitWidth, bottom)
            drawDigit(canvas, card, previous[index], current[index])
            x += digitWidth + if (index == 1) middleGap else smallGap
        }

        paint.color = digitColor
        val radius = middleGap * .128f
        canvas.drawCircle(w / 2, digitCenterY - (bottom - top) * .13f, radius, paint)
        canvas.drawCircle(w / 2, digitCenterY + (bottom - top) * .13f, radius, paint)
        seconds?.let {
            paint.typeface = digitTypeface
            paint.color = if (lowBrightness) Color.rgb(177, 177, 177) else Color.rgb(204, 204, 212)
            paint.textSize = cardSize * .20f
            paint.textAlign = Paint.Align.LEFT
            paint.getFontMetrics(metrics)
            val x0 = minOf(card.right + w * .014f, w * .96f - paint.measureText("88"))
            drawWithHanWeight(canvas, it, x0, bottom - metrics.descent, paint)
        }
        paint.typeface = textTypeface
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(158, 158, 158)
        paint.textSize = infoSize
        while (paint.measureText(info) > w * 0.86f && paint.textSize > 16f) paint.textSize -= 1f
        val infoCenterY = startY + cardSize + infoGap + infoHeight * 0.5f
        paint.getFontMetrics(metrics)
        val baseline = infoCenterY - (metrics.ascent + metrics.descent) * 0.5f
        drawWithHanWeight(canvas, info, w * 0.5f, baseline, paint)
    }

    private fun drawDigit(canvas: Canvas, card: RectF, old: Char, next: Char) {
        if (old == next || progress >= 1f) {
            drawHalf(canvas, card, next, card)
            return
        }
        val hingeY = card.centerY()
        topHalf.set(card.left, card.top, card.right, hingeY)
        bottomHalf.set(card.left, hingeY, card.right, card.bottom)
        val top = topHalf
        val bottom = bottomHalf
        if (progress < 0.5f) {
            drawHalf(canvas, card, next, top)
            drawHalf(canvas, card, old, bottom)
            drawHalf(canvas, card, old, top, (1f - progress * 2f).coerceAtLeast(0.02f))
        } else {
            drawHalf(canvas, card, next, top)
            drawHalf(canvas, card, old, bottom)
            drawHalf(canvas, card, next, bottom, ((progress - 0.5f) * 2f).coerceAtLeast(0.02f))
        }
    }

    private fun drawHalf(canvas: Canvas, card: RectF, digit: Char, clip: RectF, fold: Float = 1f) {
        canvas.save()
        canvas.clipRect(clip)
        if (fold != 1f) canvas.scale(1f, fold, card.centerX(), card.centerY())
        if (legacyDigits != null) {
            legacyDigits.draw(canvas, card, digit, lowBrightness)
        } else {
            digitLayout?.draw(canvas, card, digit, digitColor)
        }
        canvas.restore()
    }
}
