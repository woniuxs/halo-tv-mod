package app.orchard.tv.lite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import java.util.Calendar

/** Halo's home header, drawn once per minute in a single lightweight View. */
class HaloClockView(context: Context) : View(context) {
    var large = true
    var essentialsOnly = false
        set(value) { if (field != value) { field = value; requestLayout(); invalidate() } }
    var ink = DesktopText.ink(LiteSettings.desktopTextColor)
        set(value) { if (field != value) { field = value; lightInk = DesktopText.light(value); invalidate() } }
    private var lightInk = DesktopText.light(ink)
    private val lightWeight get() = LiteSettings.clockLight && !essentialsOnly && !Kids.elderHome
    private val timeFont get() = if (lightWeight) Ui.font(500, 32f) else largeTimeFont
    var sizeMode = 0
        set(value) { field = value.coerceIn(0, 2); requestLayout(); invalidate() }
    var alignCenter = false
    var alignRight = false
        set(value) { field = value; invalidate() }
    var compactStatus = false
        set(value) { field = value; requestLayout(); invalidate() }
    var inlineAvatar = true
        set(value) {
            if (field == value) return
            field = value
            if (!value) avatarCircle.clear()
            requestLayout()
            invalidate()
        }
    var weather: WeatherLine? = null
        set(value) {
            field = value
            invalidate()
        }

    private var time = ""
    private var date = ""
    private var greeting = ""
    private var lunar: String? = null
    private var capacityLabel: String? = null
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val largeTimeFont by lazy {
        if (Build.VERSION.SDK_INT >= 26) Ui.font(650, 32f)
        else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val icon = Paint(Paint.FILTER_BITMAP_FLAG)
    private val avatarCircle = AvatarCircle()
    private val avatar get() = DesktopAvatar.bitmap.takeIf { inlineAvatar && LiteSettings.showHomeAvatar }
    internal val hasAvatar get() = avatar != null
    private val greetingExtra get() = if (!essentialsOnly && avatar != null) 8f else 0f

    private data class DigitsStyle(val time: String, val size: Float, val color: Int, val font: Typeface?)
    private var digitsStyle: DigitsStyle? = null
    private var digitsBitmap: Bitmap? = null
    private val scale get() = when (sizeMode) { 1 -> 1.2f; 2 -> 1.4f; else -> 1f }
    private var allowance: String? = null

    fun refresh() {
        allowance = if (Kids.kidsActive) kidsTimeLine(context) else null
        val now = Calendar.getInstance()
        time = timeText(context, now.timeInMillis)
        date = dateText(now.timeInMillis)
        if (!compactStatus) {
            lunar = Lunar.text(now)
            greeting = if (LiteSettings.useCustomGreeting) LiteSettings.customGreeting
                else context.getString(homeGreetingLabel(now.get(Calendar.HOUR_OF_DAY)))
        }
        if (avatar == null) avatarCircle.clear()
        invalidate()
    }

    internal fun updateCapacity(sample: DeviceCapacitySnapshot?) {
        val label = sample.detailedLabel(context)
        if (capacityLabel == label) return
        capacityLabel = label
        if (detailedCapacity) invalidate()
    }

    private val detailedCapacity get() = !essentialsOnly && LiteSettings.deviceCapacityDisplay == DeviceCapacityDisplay.Detailed

    override fun hasOverlappingRendering() = false

    internal val preferredWidth get() = minOf((Ui.screenW - Ui.pxi(112f)).coerceAtLeast(1),
        Ui.pxi((if (compactStatus) 680f else 450f) * scale))
    internal val preferredHeight: Int
        get() {
            if (compactStatus) return Ui.pxi(40f + if (detailedCapacity) 22f * scale else 0f)
            var height = 6f
            if (!essentialsOnly && (LiteSettings.showHomeGreeting || avatar != null)) height += 22f + greetingExtra
            if (essentialsOnly || LiteSettings.showHomeTime) height += 46f
            if (essentialsOnly || LiteSettings.showHomeDate || LiteSettings.showLunarDate) height += 22f
            if (essentialsOnly || LiteSettings.showWeather) height += 27f
            if (detailedCapacity) height += 22f
            return Ui.pxi(height * scale)
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(resolveSize(preferredWidth, widthMeasureSpec), resolveSize(preferredHeight, heightMeasureSpec))
    }

    private fun style(size: Float, weight: Int, alpha: Int = 255) =
        style(size, Ui.font(when {
            lightWeight -> if (weight <= 400) 375 else 400
            sizeMode == 2 -> 700
            else -> weight
        }), alpha)

    private fun drawHeaderText(canvas: Canvas, value: String, x: Float, y: Float, paint: Paint) {
        if (lightWeight) canvas.drawText(value, x, y, paint)
        else drawWithHanWeight(canvas, value, x, y, paint)
    }

    private fun style(size: Float, font: Typeface, alpha: Int = 255) {
        text.textSize = Ui.px(size * scale)
        text.typeface = font
        setInk(ink, alpha)
    }

    private fun setInk(color: Int, alpha: Int = 255) {
        text.color = (color and 0x00FFFFFF) or (alpha shl 24)
        val bright = if (color == ink) lightInk else DesktopText.light(color)
        if (bright) text.setShadowLayer(Ui.px(4f), 0f, Ui.px(1f), 0x69000000)
        else if (LiteSettings.desktopTextColor == DesktopText.AUTO)
            text.setShadowLayer(Ui.px(2f), 0f, 0f, 0x70FFFFFF)
        else text.clearShadowLayer()
    }

    private fun start(width: Float): Float = when { alignCenter -> (this.width - width) / 2f; alignRight -> this.width - width; else -> 0f }

    private fun label(canvas: Canvas, value: String, size: Float, weight: Int, y: Float,
                      alpha: Int = 255) {
        style(size, weight, alpha)
        setInk(ink, alpha)
        drawHeaderText(canvas, value, start(text.measureText(value)), Ui.px(y * scale), text)
    }

    /** Cache just the large digits on GLES 2 devices with jagged hardware text (Aerial #1658). */
    private fun drawLargeTime(canvas: Canvas, y: Float) {
        style(54f, timeFont)
        val spacing = 0.035f
        val width = Ui.width(time, text, spacing)
        val baseline = Ui.px(y * scale)
        if (!Ui.needsSoftwareClockDigits || !canvas.isHardwareAccelerated) {
            Ui.draw(canvas, time, start(width), baseline, text, spacing)
            return
        }
        val key = DigitsStyle(time, text.textSize, text.color, text.typeface)
        val pad = Ui.pxi(8f).toFloat()
        val ascent = text.ascent()
        val bitmap = digitsBitmap?.takeIf { digitsStyle == key } ?: Bitmap.createBitmap(
            kotlin.math.ceil(width + pad * 2).toInt().coerceAtLeast(1),
            kotlin.math.ceil(text.descent() - ascent + pad * 2).toInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        ).also {
            Ui.draw(Canvas(it), time, pad, pad - ascent, text, spacing)
            digitsStyle = key
            digitsBitmap = it
        }
        canvas.drawBitmap(bitmap, start(width) - pad, baseline + ascent - pad, icon)
    }

    override fun onDraw(canvas: Canvas) {
        if (time.isEmpty()) refresh()
        if (compactStatus) {
            drawCompact(canvas)
            if (detailedCapacity) drawCapacity(canvas, Ui.px(40f + 14f * scale))
        } else drawHeader(canvas)
    }

    private fun drawHeader(c: Canvas) {
        var y = 0f
        if (!essentialsOnly && (LiteSettings.showHomeGreeting || avatar != null)) {
            y += drawGreeting(c)
        }
        if (essentialsOnly || LiteSettings.showHomeTime) {
            y += 46f
            drawLargeTime(c, y)
        }
        if (essentialsOnly && Kids.active) {
            val summary = allowance
            if (summary != null) label(c, summary, 16f, 500, y + 30f)
            else if (weather != null) drawWeather(c, y + 30f)
            return
        }
        val civilDate = date.takeIf { essentialsOnly || LiteSettings.showHomeDate }
        val lunarDate = lunar?.takeIf { LiteSettings.showLunarDate }?.let { context.getString(R.string.lunar_date_value, it) }
        if (civilDate != null || lunarDate != null) {
            y += 22f
            style(14f, 400, 225)
            val dateLine = TextUtils.ellipsize(
                listOfNotNull(civilDate, lunarDate).joinToString(" · "), text, width.toFloat(), TextUtils.TruncateAt.END,
            ).toString()
            drawHeaderText(c, dateLine, start(text.measureText(dateLine)), Ui.px(y * scale), text)
        }
        if (essentialsOnly || LiteSettings.showWeather && weather != null) {
            y += 27f
            if (weather != null) drawWeather(c, y)
            else label(c, context.getString(R.string.weather_unknown), 17f, 500, y)
        }
        if (detailedCapacity) drawCapacity(c, Ui.px((y + 18f) * scale))
    }

    private fun drawCapacity(canvas: Canvas, baseline: Float) {
        val capacity = capacityLabel ?: return
        style(12f, 400)
        val line = TextUtils.ellipsize(capacity, text, width.toFloat(), TextUtils.TruncateAt.END).toString()
        drawHeaderText(canvas, line, start(text.measureText(line)), baseline, text)
    }

    /** Same layout offsets as drawHeader/drawCompact. The extra width of the View is not painted. */
    internal fun textAreas(x: Int, y: Int, availableWidth: Int): Pair<DesktopText.Area, DesktopText.Area> {
        val sw = Ui.screenW.coerceAtLeast(1).toFloat()
        val sh = Ui.screenH.coerceAtLeast(1).toFloat()
        fun area(left: Float, top: Float, w: Float, h: Float) =
            DesktopText.Area((x + left) / sw, (y + top) / sh, (x + left + w) / sw, (y + top + h) / sh)
        if (compactStatus) {
            val gap = Ui.px(8f * scale)
            val start = if (avatar != null) Ui.px(24f) + gap else 0f
            var end = start
            if (LiteSettings.showHomeTime) {
                style(16f, 500)
                end += text.measureText(time) + gap
            }
            style(13f, 400)
            if (LiteSettings.showHomeDate) end += text.measureText(date) + gap
            return area(start, Ui.px(8f), (end - start).coerceAtLeast(gap), Ui.px(24f)) to
                area(end, Ui.px(8f), (availableWidth - end).coerceIn(1f, Ui.px(110f * scale)), Ui.px(24f))
        }
        val top = if (!essentialsOnly && (LiteSettings.showHomeGreeting || avatar != null)) 22f + greetingExtra else 0f
        val clockH = (if (essentialsOnly || LiteSettings.showHomeTime) 46f else 0f) +
            (if (essentialsOnly || LiteSettings.showHomeDate || LiteSettings.showLunarDate) 22f else 0f)
        fun row(top: Float, w: Float, h: Float): DesktopText.Area {
            val width = minOf(availableWidth.toFloat(), w)
            return area(when { alignCenter -> (availableWidth - width) / 2f; alignRight -> availableWidth - width; else -> 0f },
                Ui.px(top * scale), width, Ui.px(h * scale))
        }
        style(54f, timeFont)
        val timeWidth = if (essentialsOnly || LiteSettings.showHomeTime) Ui.width(time, text, .035f) else 0f
        val clock = row(if (clockH > 0f) top else 0f, timeWidth.coerceAtLeast(Ui.px(116f * scale)), clockH.coerceAtLeast(18f))
        val weatherWidth = if (Landscapes.story(Wallpapers.selectedId) && weather != null)
            drawWeather(null,0f,availableWidth) else Ui.px((if (LiteSettings.simpleWeather) 120f else 214f) * scale)
        val weather = row(top + clockH + 4f, weatherWidth, 24f)
        return clock to weather
    }

    internal data class GreetingGeometry(val centerY: Float, val width: Int, val blockHeight: Int)

    internal fun greetingGeometry(availableWidth: Int): GreetingGeometry? {
        if (essentialsOnly || compactStatus || !LiteSettings.showHomeGreeting) return null
        style(13f, 500, 200)
        val picture = avatar
        val side = if (picture != null) Ui.px(32f * scale) else 0f
        val inkWidth = side + text.measureText(greeting)
        return GreetingGeometry(
            greetingBaseline(picture) + (text.ascent() + text.descent()) / 2f,
            kotlin.math.ceil(inkWidth.toDouble()).toInt().coerceAtMost(availableWidth),
            Ui.pxi((22f + greetingExtra) * scale),
        )
    }

    private fun greetingBaseline(picture: Bitmap?): Float = when {
        picture != null -> (Ui.px(24f * scale) - text.ascent() - text.descent()) / 2f
        LiteSettings.useCustomGreeting -> Ui.px(13f * scale)
        else -> Ui.px(12f * scale)
    }

    private fun drawGreeting(c: Canvas): Float {
        val picture = avatar
        val side = Ui.px(24f * scale)
        val space = width.toFloat()
        val iconWidth = if (picture != null) side + if (LiteSettings.showHomeGreeting) Ui.px(8f * scale) else 0f else 0f
        style(13f, 500, 200)
        val line = if (LiteSettings.showHomeGreeting)
            TextUtils.ellipsize(greeting, text, (space - iconWidth).coerceAtLeast(0f), TextUtils.TruncateAt.END).toString()
            else ""
        val groupWidth = iconWidth + text.measureText(line)
        val x = start(groupWidth).coerceAtLeast(0f)
        var textX = x
        if (picture != null) {
            avatarCircle.draw(c, picture, x, 0f, side)
            textX += iconWidth
        }
        if (LiteSettings.showHomeGreeting) {
            drawHeaderText(c, line, textX, greetingBaseline(picture), text)
        }
        return 22f + greetingExtra
    }

    private fun drawWeather(c: Canvas?, baseline: Float, width: Int = this.width): Float {
        if (!LiteSettings.showWeather && !essentialsOnly) return 0f
        val w = weather ?: return 0f
        val simple = LiteSettings.simpleWeather
        val range = Weather.now?.takeUnless { simple }?.let { now ->
            if (now.high != null && now.low != null) context.getString(R.string.weather_high_low, now.high, now.low) else null
        }
        val current = context.getString(if (simple) R.string.weather_simple_temperature else R.string.weather_current_temperature, w.celsius)
        val value = listOfNotNull(w.place?.takeIf(String::isNotBlank), current).joinToString("  ")
        val glyph = Ui.pxi(24f * scale)
        val gap = Ui.px(6f * scale)
        val split = if (range == null) 0f else Ui.px(9f * scale)
        style(13f, 400)
        val rangeLabel = range?.let { TextUtils.ellipsize("·  $it", text, width * 0.48f, TextUtils.TruncateAt.END).toString() }.orEmpty()
        val rangeWidth = text.measureText(rangeLabel)
        style(17f, 500)
        val currentLabel = TextUtils.ellipsize(value, text, (width - glyph - gap - split - rangeWidth).coerceAtLeast(0f), TextUtils.TruncateAt.END).toString()
        val currentWidth = text.measureText(currentLabel)
        val measured = glyph + gap + currentWidth + split + rangeWidth
        // Keep the full temperature range readable, including a long city after an async update.
        val fit = if (alignCenter && Kids.effectiveWallpaper == Landscapes.LETTER)
            (Ui.px(Landscapes.LETTER_WEATHER_WIDTH) / (measured * scaleX).coerceAtLeast(1f)).coerceAtMost(1f)
            else 1f
        if (c == null) return measured * fit
        if (fit < 1f) {
            c.save()
            c.scale(fit, fit, this.width * .5f, Ui.px((baseline - 7f) * scale))
        }
        val x = start(measured)
        val y = Ui.px(baseline * scale)
        setInk(ink)
        c.drawBitmap(Glyphs.image(w.glyph, glyph, ink, resources = resources), x, Ui.px((baseline - 18f) * scale), icon)
        drawHeaderText(c, currentLabel, x + glyph + gap, y, text)
        if (rangeLabel.isNotEmpty()) {
            style(13f, 400)
            setInk(ink)
            drawHeaderText(c, rangeLabel, x + glyph + gap + currentWidth + split, y, text)
        }
        if (fit < 1f) c.restore()
        return measured * fit
    }

    private fun drawCompact(c: Canvas) {
        val center = Ui.px(20f)
        val gap = Ui.px(8f * scale)
        var x = 0f
        avatar?.let { picture ->
            val side = Ui.px(24f)
            avatarCircle.draw(c, picture, 0f, center - side / 2f, side)
            x += side + gap
        }
        fun add(textValue: String) {
            if (textValue.isBlank() || x >= width) return
            val visible = TextUtils.ellipsize(textValue, text, (width - x).coerceAtLeast(0f),
                TextUtils.TruncateAt.END).toString()
            drawHeaderText(c, visible, x, center - (text.descent() + text.ascent()) / 2f, text)
            x += text.measureText(visible) + gap
        }
        if (!essentialsOnly && LiteSettings.showHomeGreeting) {
            style(13f, 500)
            add(TextUtils.ellipsize(greeting, text, minOf(Ui.px(128f), width * .23f), TextUtils.TruncateAt.END).toString())
        }
        if (LiteSettings.showHomeTime) {
            style(16f, 500)
            add(time)
        }
        style(13f, 400)
        if (LiteSettings.showHomeDate) add(date)
        val weather = weather.takeIf { LiteSettings.showWeather } ?: return
        val glyph = Ui.pxi(15f * scale)
        if (x + glyph + gap < width) {
            setInk(ink)
            c.drawBitmap(Glyphs.image(weather.glyph, glyph, ink, resources = resources), x, center - glyph / 2f, icon)
            x += glyph + Ui.px(5f * scale)
            if (LiteSettings.simpleWeather) {
                val current = context.getString(R.string.weather_simple_temperature, weather.celsius)
                val separator = "  "
                val placeRoom = (width - x - text.measureText(separator + current)).coerceAtLeast(0f)
                val place = TextUtils.ellipsize(weather.place.orEmpty(), text, placeRoom, TextUtils.TruncateAt.END)
                add(if (place.isEmpty()) current else place.toString() + separator + current)
            } else add(weather.condition)
        }
    }
}

/** Use the already loaded avatar and reuse the sampling matrix until its bounds change. */
internal class AvatarCircle {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val matrix = Matrix()
    private var bitmap: Bitmap? = null
    private var left = Float.NaN
    private var top = Float.NaN
    private var side = Float.NaN

    fun clear() {
        bitmap = null
        paint.shader = null
    }

    fun draw(canvas: Canvas, picture: Bitmap, x: Float, y: Float, size: Float) {
        val changedPicture = bitmap !== picture
        if (changedPicture) {
            bitmap = picture
            paint.shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        if (changedPicture || x != left || y != top || size != side) {
            val ratio = size / picture.width
            matrix.setScale(ratio, ratio)
            matrix.postTranslate(x, y)
            paint.shader?.setLocalMatrix(matrix)
            left = x
            top = y
            side = size
        }
        canvas.drawCircle(x + size / 2f, y + size / 2f, size / 2f, paint)
    }
}

