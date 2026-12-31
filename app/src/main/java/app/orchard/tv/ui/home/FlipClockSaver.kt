package app.orchard.tv.ui.home

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import app.orchard.tv.wallpaper.BoxBlur
import app.orchard.tv.wallpaper.Wallpapers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import app.orchard.tv.island.SaverMusicIsland
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.R
import app.orchard.tv.ui.theme.drawWithHanWeight
import app.orchard.tv.ui.theme.interTypeface
import app.orchard.tv.weather.Weather
import app.orchard.tv.weather.WeatherKind
import java.time.LocalDateTime
import java.util.Locale

/** Clean Your TV's large, unboxed flip digits and its stationary one-line date and weather. */
@Composable
fun FlipClockSaver(now: LocalDateTime, picture: ImageBitmap? = null) {
    val use24 = if (!AerialSettings.flipFollows) AerialSettings.flipClock24Hour else when (AerialSettings.clockHours.key) {
        "24" -> true
        "12" -> false
        else -> android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)
    }
    val hour = if (use24) now.hour else (now.hour % 12).let { if (it == 0) 12 else it }
    val time = String.format(Locale.ROOT, "%02d%02d", hour, now.minute)
    val reading = Weather.now
    val weather = if (reading != null) {
        val condition = when (reading.kind) {
            WeatherKind.Clear -> R.string.weather_clear
            WeatherKind.PartlyCloudy -> R.string.weather_partly_cloudy
            WeatherKind.Cloudy -> R.string.weather_cloudy
            WeatherKind.Fog -> R.string.weather_fog
            WeatherKind.Rain -> R.string.weather_rain
            WeatherKind.Snow -> R.string.weather_snow
            WeatherKind.Unknown -> R.string.weather_unknown
            WeatherKind.Thunder -> R.string.weather_thunder
        }
        listOfNotNull(Weather.place, "${reading.celsius}°", stringResource(condition)).joinToString(" · ")
    } else Weather.place.orEmpty()
    val lunar = Lunar.text(now.toLocalDate())?.let { stringResource(R.string.lunar_date_value, it) }
    val info = listOfNotNull(dateText(now), lunar, weather.takeIf { it.isNotBlank() }).joinToString("    ·    ")
    val drift = saverDrift(now)
    BoxWithConstraints(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).clipToBounds()) {
        if (AerialSettings.flipClockMagic) {
            // Freeze the source for this visit. A new minute or music event never rebakes it.
            val glass = remember { Wallpapers.selectionFilmFrost ?: Wallpapers.frosted }
            val start = remember { picture }
            val mist = produceState<ImageBitmap?>(glass, glass, start) {
                if (glass == null) value = withContext(Dispatchers.Default) {
                    BoxBlur.clockSample(start?.asAndroidBitmap())?.asImageBitmap()
                }
            }
            mist.value?.let {
                Image(it, null, Modifier.fillMaxSize(), alpha = .52f, contentScale = ContentScale.Crop)
            }
        }
        AndroidView(
            factory = { FlipClockView(it) },
            update = {
                it.setContents(time, info, AerialSettings.flipClockSeconds,
                    dimText = AerialSettings.flipClockDimText)
            },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                translationX = drift.x.toPx()
                translationY = drift.y.toPx()
            },
        )
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val infoBottom = with(this@BoxWithConstraints) { maxHeight * (flipInfoBottom(w, h) / h.coerceAtLeast(1f)) }
        SaverMusicIsland(Modifier.align(Alignment.TopCenter).offset(y = infoBottom + 18.dp)
            .graphicsLayer { translationX = drift.x.toPx(); translationY = drift.y.toPx() },
            dim = AerialSettings.flipClockDimText)
    }
}

private fun flipCardSize(w: Float, h: Float) = minOf(w * .22f, h * .42f, w * .90f / 2.14f)
private fun flipInfoSize(card: Float, h: Float) = maxOf(18f, card * .082f).coerceAtMost(h * .043f)
internal fun flipInfoBottom(w: Float, h: Float): Float {
    val card = flipCardSize(w, h)
    return (h + card * 1.13f + flipInfoSize(card, h) * 1.30f) * .5f
}

internal class FlipClockView(
    context: Context,
    outlineLargeDigits: Boolean = Build.VERSION.SDK_INT <= 22,
    private val secondNow: () -> Int = { LocalDateTime.now().second },
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val digitTypeface = interTypeface(context, FLIP_CLOCK_DIGIT_WEIGHT, display = true)
    private val textTypeface = interTypeface(context, 400)
    private val digitBounds = RectF()
    private val topHalf = RectF()
    private val bottomHalf = RectF()
    private val metrics = Paint.FontMetrics()
    // Android 5.x HWUI can drop these large glyphs when they cannot fit in its text atlas.
    private val legacyDigits = if (outlineLargeDigits) LegacyFlipClockDigits(context, digitTypeface, true) else null
    private val digitLayout = if (legacyDigits == null) FlipClockDigitLayout(digitTypeface) else null
    private var fittedInfo = ""
    private var fittedInfoWidth = -1f
    private var fittedInfoSize = -1f
    private var infoTextSize = 0f
    private var secondText = ""
    private var current = "0000"
    private var previous = current
    private var initialized = false
    private var info = ""
    private var progress = 1f
    private var animator: ValueAnimator? = null

    private var lowBrightness = false
    private val digitColor get() = if (lowBrightness) FLIP_CLOCK_DIM_COLOR else Color.rgb(244, 244, 244)
    private var showSeconds = false
    private fun refreshSecond() {
        val second = secondNow()
        secondText = if (second < 10) "0$second" else second.toString()
    }
    private val secondTick = object : Runnable {
        override fun run() {
            if (!showSeconds || !isAttachedToWindow || windowVisibility != VISIBLE) return
            refreshSecond()
            invalidate()
            postDelayed(this, 1000 - System.currentTimeMillis() % 1000)
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(secondTick); if (showSeconds) post(secondTick) }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        removeCallbacks(secondTick)
        if (visibility == VISIBLE && showSeconds) post(secondTick)
    }
    fun setContents(time: String, newInfo: String, seconds: Boolean, dimText: Boolean = false) {
        val brightnessChanged = lowBrightness != dimText
        lowBrightness = dimText
        if (showSeconds != seconds) {
            showSeconds = seconds
            if (seconds) refreshSecond()
            removeCallbacks(secondTick)
            if (seconds) post(secondTick)
            invalidate()
        }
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
        } else if (info == newInfo && !brightnessChanged) return
        info = newInfo
        invalidate()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        // A reused view may reattach within the same minute, with no new setContents call.
        progress = 1f
        removeCallbacks(secondTick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Match the original ClockView's 83% width and centered vertical rhythm.
        val cardSize = flipCardSize(w, h)
        val infoSize = flipInfoSize(cardSize, h)
        val infoGap = cardSize * 0.13f
        val infoHeight = infoSize * 1.30f
        val startY = (h - cardSize - infoGap - infoHeight) * 0.5f
        val clockWidth = w * if (showSeconds) 0.74f else 0.83f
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
            digitBounds.set(x, top, x + digitWidth, bottom)
            drawDigit(canvas, digitBounds, previous[index], current[index])
            x += digitWidth + if (index == 1) middleGap else smallGap
        }

        paint.color = digitColor
        val radius = middleGap * .128f
        canvas.drawCircle(w / 2, digitCenterY - (bottom - top) * .13f, radius, paint)
        canvas.drawCircle(w / 2, digitCenterY + (bottom - top) * .13f, radius, paint)
        if (showSeconds) {
            paint.typeface = digitTypeface
            paint.color = digitColor
            paint.textSize = cardSize * 0.20f
            paint.textAlign = Paint.Align.LEFT
            paint.getFontMetrics(metrics)
            val secondsStart = x + w * 0.006f
            val inset = w * 0.04f
            canvas.drawText(secondText, minOf(secondsStart, w - inset - paint.measureText("88")),
                bottom - metrics.descent, paint)
        }
        paint.typeface = textTypeface
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(158, 158, 158)
        if (fittedInfo != info || fittedInfoWidth != w || fittedInfoSize != infoSize) {
            fittedInfo = info
            fittedInfoWidth = w
            fittedInfoSize = infoSize
            paint.textSize = infoSize
            while (paint.measureText(info) > w * 0.86f && paint.textSize > 16f) paint.textSize -= 1f
            infoTextSize = paint.textSize
        }
        paint.textSize = infoTextSize
        paint.getFontMetrics(metrics)
        val infoCenterY = startY + cardSize + infoGap + infoHeight * 0.5f
        val baseline = infoCenterY - (metrics.ascent + metrics.descent) * 0.5f
        drawWithHanWeight(canvas, info, w * 0.5f, baseline, paint)
    }

    private fun drawDigit(canvas: Canvas, card: RectF, old: Char, next: Char) {
        if (old == next || progress >= 1f) {
            drawHalf(canvas, card, next, card)
        } else {
            drawFlip(canvas, card, old, next)
        }
    }

    private fun drawFlip(canvas: Canvas, card: RectF, old: Char, next: Char) {
        val hingeY = card.centerY()
        val top = topHalf.apply { set(card.left, card.top, card.right, hingeY) }
        val bottom = bottomHalf.apply { set(card.left, hingeY, card.right, card.bottom) }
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
        drawGlyph(canvas, card, digit)
        canvas.restore()
    }

    private fun drawGlyph(canvas: Canvas, card: RectF, digit: Char) {
        if (legacyDigits != null) {
            legacyDigits.draw(canvas, card, digit, lowBrightness)
        } else {
            digitLayout?.draw(canvas, card, digit, digitColor)
        }
    }
}
