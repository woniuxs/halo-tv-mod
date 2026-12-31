package app.orchard.tv.lite

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ClockRenderingTest {
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun dateAndLunarShareOneLineBelowTimeAtEveryAlignment() {
        val app = RuntimeEnvironment.getApplication()
        Ui.init(app)
        LiteSettings.init(app)
        LiteSettings.chooseShowHomeGreeting(false)
        LiteSettings.chooseShowHomeTime(true)
        LiteSettings.chooseShowHomeDate(true)
        LiteSettings.chooseShowLunarDate(true)
        val clock = HaloClockView(app)
        clock.layout(0, 0, 600, 300)
        val runs = mutableListOf<ClockLine>()
        val canvas = object : Canvas() {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                runs += ClockLine(text, x, x + paint.measureText(text), y, paint.style)
            }

            override fun drawTextRun(
                text: CharSequence, start: Int, end: Int, contextStart: Int, contextEnd: Int,
                x: Float, y: Float, isRtl: Boolean, paint: Paint,
            ) {
                fun advance(offset: Int) =
                    paint.getRunAdvance(text, contextStart, contextEnd, contextStart, contextEnd, isRtl, offset)
                runs += ClockLine(text.subSequence(start, end).toString(), x, x + advance(end) - advance(start), y, paint.style)
            }
        }
        fun lines() = runs.groupBy { it.baseline }.values.map { line ->
            ClockLine(line.joinToString("") { it.text }, line.minOf { it.left }, line.maxOf { it.right }, line.first().baseline)
        }
        for ((position, edge) in listOf(
            0 to { line: ClockLine -> line.left },
            2 to { line: ClockLine -> (line.left + line.right) / 2f },
        )) {
            clock.alignCenter = position == 2
            runs.clear()
            clock.draw(canvas)
            val lines = lines()
            assertEquals(2, lines.size)
            val (time, date) = lines
            assertTrue(date.text.startsWith(dateText() + " · "))
            assertTrue(date.baseline > time.baseline)
            // Text-run advances retain fractions below the whole-line width's pixel rounding.
            assertEquals(edge(time), edge(date), 0.5f)
            assertTrue(runs.any { it.baseline == date.baseline && it.style == Paint.Style.FILL_AND_STROKE })
            assertTrue(runs.filter { it.baseline == time.baseline }.all { it.style == Paint.Style.FILL })
        }
        LiteSettings.chooseShowLunarDate(false)
        runs.clear()
        clock.draw(canvas)
        assertEquals(dateText(), lines().last().text)
    }

    @Test fun statusClockShowsTimeCivilDateAndConditionOnOneRow() {
        val app = RuntimeEnvironment.getApplication()
        Ui.init(app)
        LiteSettings.init(app)
        LiteSettings.chooseCustomGreeting("Only for the full clock")
        LiteSettings.chooseShowHomeTime(true)
        LiteSettings.chooseShowHomeDate(true)
        LiteSettings.chooseShowLunarDate(true)
        LiteSettings.chooseShowWeather(true)
        LiteSettings.chooseShowDeviceCapacity(true)
        val condition = app.getString(R.string.weather_rain)
        val clock = HaloClockView(app).apply {
            compactStatus = true
            sizeMode = 2
            weather = WeatherLine(Glyph.CloudRain, 17, "City", condition, "$condition · 17°")
            layout(0, 0, 600, preferredHeight)
        }
        val lines = mutableListOf<ClockLine>()
        clock.draw(object : Canvas() {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                lines += ClockLine(text, x, x + paint.measureText(text), y)
            }
        })
        assertEquals(listOf(timeText(app), dateText(), condition), lines.map { it.text })
        assertTrue(lines.zipWithNext().all { (left, right) -> left.right < right.left })
        assertTrue(lines.maxOf { it.baseline } - lines.minOf { it.baseline } <= Ui.px(4f))
    }

    private data class ClockLine(
        val text: String, val left: Float, val right: Float, val baseline: Float,
        val style: Paint.Style = Paint.Style.FILL,
    )

    @Test fun drawingAndRefreshNeverQueryActivityManager() {
        val app = RuntimeEnvironment.getApplication()
        Ui.init(app)
        LiteSettings.init(app)
        var reads = 0
        val context = object : ContextWrapper(app) {
            override fun getSystemService(name: String): Any? {
                if (name == Context.ACTIVITY_SERVICE) reads++
                return super.getSystemService(name)
            }
        }
        val before = LiteSettings.showDeviceCapacity
        try {
            LiteSettings.chooseShowDeviceCapacity(true)
            val clock = HaloClockView(context)
            clock.layout(0, 0, 600, 300)
            val bitmap = Bitmap.createBitmap(600, 300, Bitmap.Config.ARGB_8888)
            clock.draw(Canvas(bitmap))
            repeat(3) { clock.refresh(); clock.draw(Canvas(bitmap)) }
            assertEquals(0, reads)
            DeviceCapacitySnapshot.read(context, includeStorage = false)
            assertEquals(1, reads)
            bitmap.recycle()
        } finally { LiteSettings.chooseShowDeviceCapacity(before) }
    }
}
