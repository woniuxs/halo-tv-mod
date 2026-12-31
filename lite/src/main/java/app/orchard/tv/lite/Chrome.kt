package app.orchard.tv.lite

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.text.format.DateFormat
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The time as the full app shows it: 24- or 12-hour as chosen in Personalize, and with the setting
 * left to the TV, 24-hour unless the TV says 12 (TCL 65S515D, #15). No AM/PM, as in the full app.
 */
fun timeText(context: Context, millis: Long = System.currentTimeMillis()): String {
    val twelve = when (LiteSettings.clockHours) {
        ClockHours.H24 -> false
        ClockHours.H12 -> true
        ClockHours.System -> runCatching { android.provider.Settings.System.getString(context.contentResolver, android.provider.Settings.System.TIME_12_24) }.getOrNull() == "12"
    }
    return SimpleDateFormat(if (twelve) "h:mm" else "H:mm", Locale.getDefault()).format(Date(millis))
}

/** The date as the full app's dateText: the locale's month, day and weekday, the weekday spaced off. */
fun dateText(millis: Long = System.currentTimeMillis()): String {
    val locale = Locale.getDefault()
    val pattern = if (Build.VERSION.SDK_INT >= 18) {
        DateFormat.getBestDateTimePattern(locale, "MMMMdEEEE")
            .replace(Regex("(?<=[^\\s,，'])EEEE"), " EEEE")
            .replace(Regex("EEEE(?=[^\\s,，'])"), "EEEE ")
    } else when (locale.language) {
        "zh" -> "M月d日 EEEE"
        "en" -> "EEEE, MMMM d"
        else -> "EEEE, d MMMM"
    }
    return SimpleDateFormat(pattern, locale).format(Date(millis))
}

/** The weather beside the clock, once known: its glyph, the temperature, and the rest dimmed. */
class WeatherLine(val glyph: Glyph, val celsius: Int, val place: String?, val condition: String, val detail: String)

/** A compact desktop button. HomeView coordinates D-pad selection for the entire bar. */
class StatusPill @JvmOverloads constructor(context: Context, private var glyph: Glyph = Glyph.HaloSystemSettings) : View(context) {
    internal val restingGearRightInset: Int
        get() {
            val size = Ui.pxi(20f)
            // The gear symbol's optical right edge is at 90% of the centered glyph box.
            return Math.round((Ui.pxi(40f) - size) / 2f + size * .10f)
        }

    override fun hasOverlappingRendering() = false
    var restingInk = Ui.WHITE
        set(value) { if (field != value) { field = value; invalidate() } }
    var focusedLook = false
        set(v) { if (field != v) { field = v; invalidate() } }

    fun updateNetwork(status: NetStatus) {
        val next = status.shortcutGlyph
        if (glyph == next) return
        glyph = next
        invalidate()
    }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(Ui.pxi(40f), Ui.pxi(40f))
    }

    override fun onDraw(canvas: Canvas) {
        if (focusedLook || glyph == Glyph.HaloGift) {
            bg.color = if (focusedLook) Ui.FOCUS else 0xFFCC314D.toInt()
            canvas.drawCircle(width / 2f, height / 2f, Ui.px(17f), bg)
        }
        val size = Ui.pxi(20f)
        val ink = if (focusedLook) Ui.ON_FOCUS else if (glyph == Glyph.HaloGift) Ui.WHITE else restingInk
        canvas.drawBitmap(Glyphs.image(glyph, size, ink, resources = resources),
            (width - size) / 2f, (height - size) / 2f, bitmapPaint)
    }
}
