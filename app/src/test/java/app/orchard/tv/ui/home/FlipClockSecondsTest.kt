package app.orchard.tv.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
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
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlipClockSecondsTest {
    @Test fun detachingMidFlipLeavesTheCurrentMinuteFullyVisible() {
        val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup()
        try {
            val root = android.widget.FrameLayout(activity.get())
            activity.get().setContentView(root)
            val view = FlipClockView(activity.get())
            root.addView(view)
            assertTrue(view.isAttachedToWindow)
            view.setContents("1259", "", false)
            view.setContents("1300", "", false)
            org.robolectric.util.ReflectionHelpers.setField(view, "progress", .35f)
            root.removeView(view)
            root.addView(view)
            assertEquals(1f, org.robolectric.util.ReflectionHelpers.getField<Float>(view, "progress"), 0f)
        } finally { activity.close() }
    }

    @Test fun mainDigitsShareVisibleTopAndBottomWithNumericSeconds() {
        val clock = FlipClockView(RuntimeEnvironment.getApplication(), outlineLargeDigits = false) { 11 }
        val times = listOf("2047", "2050", "1658", "2309")
        for ((width, height) in listOf(960 to 540, 1920 to 1080)) {
            clock.layout(0, 0, width, height)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(width * height)
            try {
                val visibleRows = times.flatMap { time ->
                    clock.setContents(time, "", true)
                    org.robolectric.util.ReflectionHelpers.setField(clock, "progress", 1f)
                    bitmap.eraseColor(Color.BLACK)
                    clock.draw(Canvas(bitmap))
                    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                    // Main cards occupy 74% of the screen when numeric seconds are visible.
                    listOf(0.130f, 0.306f, 0.526f, 0.702f).map { left ->
                        val columns = (width * left).toInt() until (width * (left + 0.168f)).toInt()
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

    @Test fun colonAlwaysVisibleAndSecondsOnlyAppearOnTheRight() {
        var second = 30
        val clock = FlipClockView(RuntimeEnvironment.getApplication()) { second }
        clock.layout(0, 0, 960, 540)
        val bitmap = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
        fun centerPixels(): Int {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.BLACK)
            clock.draw(canvas)
            return (470..490).sumOf { x -> (180..320).count { y -> Color.red(bitmap.getPixel(x, y)) > 200 } }
        }
        try {
            fun rightInk() = (851..949).sumOf { x -> (280..385).count { y -> Color.red(bitmap.getPixel(x, y)) > 200 } }
            clock.setContents("1215", "Date · Weather", true)
            assertTrue(centerPixels() > 0)
            assertTrue(rightInk() > 0)
            clock.setContents("1215", "Date · Weather", false)
            assertTrue(centerPixels() > 0)
            assertEquals("No seconds beyond the right edge of the four digits", 0,
                (892..949).sumOf { x -> (280..385).count { y -> Color.red(bitmap.getPixel(x, y)) > 200 } })
            second = 31
            clock.setContents("1215", "Date · Weather", true)
            assertTrue(centerPixels() > 0)
            assertTrue(rightInk() > 0)
        } finally { bitmap.recycle() }
    }

    @Test fun dimTextUpdatesDigitsWithoutWaitingForTheNextMinute() {
        val context = RuntimeEnvironment.getApplication()
        for (legacy in listOf(false, true)) {
            val view = FlipClockView(context, outlineLargeDigits = legacy)
            view.layout(0, 0, 960, 540)
            val bitmap = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(960 * 540)
            try {
                fun render(dim: Boolean): Int {
                    view.setContents("1216", "Date · Weather", false, dimText = dim)
                    bitmap.eraseColor(Color.BLACK)
                    view.draw(Canvas(bitmap))
                    bitmap.getPixels(pixels, 0, 960, 0, 0, 960, 540)
                    return pixels.maxOf(Color::red)
                }
                assertTrue(render(false) >= 240)
                assertEquals(202, render(true))
                assertTrue(render(false) >= 240)
            } finally { bitmap.recycle() }
        }
    }

    @Test fun legacyPathsGiveEveryCardInkAtPreviewAndFullScreenSizes() {
        val context = RuntimeEnvironment.getApplication()
        for ((width, height) in listOf(960 to 540, 1920 to 1080)) {
            val view = FlipClockView(context, outlineLargeDigits = true)
            view.layout(0, 0, width, height)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                fun frame(progress: Float) {
                    org.robolectric.util.ReflectionHelpers.setField(view, "progress", progress)
                    val canvas = Canvas(bitmap)
                    canvas.drawColor(Color.BLACK)
                    view.draw(canvas)
                    val positions = listOf(0.18f, 0.39f, 0.61f, 0.82f)
                    for (center in positions) {
                        val x = (width * (center - 0.062f)).toInt()
                        val w = (width * 0.124f).toInt()
                        val y = (height * 0.24f).toInt()
                        val h = (height * 0.47f).toInt()
                        val pixels = IntArray(w * h)
                        bitmap.getPixels(pixels, 0, w, x, y, w, h)
                        assertTrue("no glyph at $center for $width x $height (progress $progress)",
                            pixels.count { Color.red(it) > 215 } > 300)
                    }
                }
                view.setContents("2313", "Date · Weather", false)
                frame(1f)
                view.setContents("0000", "Date · Weather", false)
                frame(0.25f)
                frame(0.75f)
                frame(1f)
            } finally { bitmap.recycle() }
        }
    }
}
