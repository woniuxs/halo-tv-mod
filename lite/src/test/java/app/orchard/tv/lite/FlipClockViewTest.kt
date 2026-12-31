package app.orchard.tv.lite

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlipClockViewTest {
    @Test fun restingDigitsHaveNoHorizontalCut() {
        for (legacy in listOf(false, true)) {
            val clock=FlipClockView(RuntimeEnvironment.getApplication(), outlineLargeDigits=legacy)
            clock.layout(0,0,960,540)
            clock.setContents("8888", "", null)
            org.robolectric.util.ReflectionHelpers.setField(clock,"progress",1f)
            val bitmap=Bitmap.createBitmap(960,540,Bitmap.Config.ARGB_8888)
            try {
                clock.draw(Canvas(bitmap))
                for (y in 237..246) {
                    assertTrue("missing ink at y=$y", (83..260).any { x -> Color.red(bitmap.getPixel(x,y)) > 128 })
                }
            } finally { bitmap.recycle() }
        }
    }

    @Test fun mainDigitsShareVisibleTopAndBottomWithNumericSeconds() {
        val clock = FlipClockView(RuntimeEnvironment.getApplication(), outlineLargeDigits = false)
        val times = listOf("2047", "2050", "1658", "2309")
        for ((width, height) in listOf(960 to 540, 1920 to 1080)) {
            clock.layout(0, 0, width, height)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(width * height)
            try {
                val visibleRows = times.flatMap { time ->
                    clock.setContents(time, "", "11")
                    org.robolectric.util.ReflectionHelpers.setField(clock, "progress", 1f)
                    clock.draw(Canvas(bitmap))
                    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                    // The four main cards span 83% of Lite's screen.
                    listOf(0.085f, 0.2835f, 0.526f, 0.7245f).map { left ->
                        val columns = (width * left).toInt() until (width * (left + 0.1905f)).toInt()
                        val rows = (0 until height).filter { y ->
                            columns.any { x -> Color.red(pixels[y * width + x]) > 200 }
                        }
                        assertTrue("No main digit ink at $time, x=$left", rows.size > height / 7)
                        rows.first()..rows.last()
                    }
                }
                assertTrue("Digit tops vary at ${width}x$height: $visibleRows",
                    visibleRows.maxOf { it.first } - visibleRows.minOf { it.first } <= 2)
                assertTrue("Digit bottoms vary at ${width}x$height: $visibleRows",
                    visibleRows.maxOf { it.last } - visibleRows.minOf { it.last } <= 2)
            } finally { bitmap.recycle() }
        }
    }

    @Test fun colonRemainsWithSecondsOnOffAndOnOddTicks() {
        val clock = FlipClockView(RuntimeEnvironment.getApplication())
        clock.layout(0, 0, 960, 540)
        val bitmap = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        fun pixels(): Int {
            bitmap.eraseColor(android.graphics.Color.BLACK)
            clock.draw(Canvas(bitmap))
            return (470..490).sumOf { x -> (180..320).count { y -> android.graphics.Color.red(bitmap.getPixel(x, y)) > 200 } }
        }
        try {
            for (seconds in listOf("30","31",null)) {
                clock.setContents("1215", "Date", seconds)
                assertTrue(pixels() > 0)
                val rightInk = (851..949).sumOf { x -> (280..385).count { y -> android.graphics.Color.red(bitmap.getPixel(x,y))>200 } }
                if (seconds != null) assertTrue(rightInk > 0)
            }
        } finally { bitmap.recycle() }
    }
    @Test fun shortAndNormalCanvasesRenderWithoutAnInvalidFontRange() {
        val clock = FlipClockView(RuntimeEnvironment.getApplication())
        clock.setContents("0915", "日期 · 农历 · 天气", "30")
        for ((width, height) in listOf(320 to 180, 720 to 400, 800 to 480, 960 to 540, 1280 to 720)) {
            clock.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            clock.layout(0, 0, width, height)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try { clock.draw(Canvas(bitmap)) } finally { bitmap.recycle() }
        }
    }

    @Test fun secondsAndLongInfoCanRedrawTheSameCanvas() {
        val clock = FlipClockView(RuntimeEnvironment.getApplication())
        clock.layout(0, 0, 960, 540)
        val bitmap = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            for (seconds in listOf("58", "59", "00")) {
                clock.setContents("1215", "很长的日期与天气信息。".repeat(30), seconds)
                clock.draw(canvas)
            }
            clock.setContents("1215", "短信息")
            clock.draw(canvas)
        } finally { bitmap.recycle() }
    }

    @Test fun legacyRasterDrawsEveryCardAt1080pAnd4kAndKeepsTheFlipVisible() {
        val clock = FlipClockView(RuntimeEnvironment.getApplication(), outlineLargeDigits = true)
        for ((width, height) in listOf(1920 to 1080, 3840 to 2160)) {
            clock.layout(0, 0, width, height)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                fun checkFrame(progress: Float) {
                    org.robolectric.util.ReflectionHelpers.setField(clock, "progress", progress)
                    clock.draw(Canvas(bitmap))
                    for (center in listOf(0.18f, 0.39f, 0.61f, 0.82f)) {
                        val pixels = ((width * (center - 0.05f)).toInt()..(width * (center + 0.05f)).toInt() step 6).sumOf { x ->
                            ((height * 0.26f).toInt()..(height * 0.64f).toInt() step 6).count { y ->
                                android.graphics.Color.red(bitmap.getPixel(x, y)) > 215
                            }
                        }
                        assertTrue("blank card at $center for ${width}x$height (progress $progress)", pixels > 100)
                    }
                }
                clock.setContents("1259", "Date", "59")
                checkFrame(1f)
                clock.setContents("1300", "Date", "00")
                checkFrame(0.25f)
                checkFrame(0.75f)
                checkFrame(1f)
            } finally {
                bitmap.recycle()
            }
        }
    }
}
