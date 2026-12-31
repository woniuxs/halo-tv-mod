package app.orchard.tv.wallpaper

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.pow

/** Read a few pixels of the already decoded poster. Never attach a sampler to a video frame loop. */
internal object DesktopText {
    const val AUTO = 3

    fun ink(mode: Int, wallpaper: Int? = null): Int = when (mode) {
        1 -> 0xFF252A30.toInt()
        2 -> Color.BLACK
        AUTO -> wallpaper?.let(::tintedContrast) ?: Color.WHITE
        else -> Color.WHITE
    }

    /** Coordinates in the visible desktop, after the wallpaper crop and the header transform. */
    data class Area(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        fun including(other: Area?) = if (other == null) this else Area(
            minOf(left, other.left), minOf(top, other.top), maxOf(right, other.right), maxOf(bottom, other.bottom),
        )
    }

    /** Measure inside the glyph run, leaving the outer padding out of the average. */
    fun sample(picture: Bitmap?, area: Area?): Int? {
        if (picture == null || picture.isRecycled || area == null) return null
        if (area.right <= area.left || area.bottom <= area.top) return null
        return runCatching {
            average(picture, (area.left + area.right) * .5f, (area.top + area.bottom) * .5f,
                (area.right - area.left) * .34f, (area.bottom - area.top) * .32f)
        }.getOrNull()
    }

    // Compare actual runs separately. Sampling one enclosing rectangle can pick up
    // unrelated highlights in the empty space to the right of the clock.
    fun sampleHeader(picture: Bitmap?, clock: Area?, weather: Area?): Int? {
        val main = sample(picture, clock) ?: return sample(picture, weather)
        if (weather == null || weather == clock) return main
        val other = sample(picture, weather) ?: return main
        val a = luminance(main)
        val b = luminance(other)
        // Choose the stronger worst-case contrast. Preserve the clock's tint when
        // both text runs already agree, or a close decision would cause flicker.
        val white = 1.05 / (maxOf(a, b) + .05)
        val black = (minOf(a, b) + .05) / .05
        return if (a < .179 && black > white * 1.15 || a >= .179 && white > black * 1.15) other else main
    }

    // These are tiny values, never references to posters. A toolbar and a metric
    // can sit on opposite sides of a bright horizon even on the same wallpaper.
    data class Zones(val main: Int, val metrics: Int, val toolbar: Int)
    data class Samples(val main: Int?, val metrics: Int?, val toolbar: Int?)
    fun fixed(mode: Int): Zones = ink(mode).let { Zones(it, it, it) }
    fun samples(picture: Bitmap?, clock: Area?, weather: Area?, metrics: Area?, toolbar: Area?, anchor: Int): Samples {
        val main = if (clock == null) sample(picture, anchor) else sampleHeader(picture, clock, weather)
        return Samples(main, sample(picture, metrics), sample(picture, toolbar))
    }

    class StableZones(initial: Samples) {
        private val main = StableInk(initial.main)
        private val metrics = StableInk(initial.metrics)
        private val toolbar = StableInk(initial.toolbar)
        fun update(s: Samples, at: Long) = Zones(main.update(s.main, at),
            metrics.update(s.metrics, at), toolbar.update(s.toolbar, at))
    }

    fun colors(s: Samples) = Zones(ink(AUTO, s.main), ink(AUTO, s.metrics), ink(AUTO, s.toolbar))

    /** Sparse glass captures may be several seconds apart. Require at least two
     * independent samples for strong changes, three for borderline or rapid changes. */
    class StableInk(initial: Int?) {
        private var current = ink(AUTO, initial)
        private var count = 0

        private var strongAt: Long? = null

        fun update(background: Int?, sampleMs: Long? = null): Int {
            val level = background?.let(::luminance)
            val crossed = level != null && (if (light(current)) level >= .26 else level <= .115)
            count = if (crossed) count + 1 else 0
            val strong = crossed && (level >= .44 || level <= .055)
            val previous = strongAt
            strongAt = if (strong) sampleMs else null
            if (count >= 3 || (previous != null && strong && sampleMs != null && sampleMs - previous in 1500L..15000L)) {
                current = ink(AUTO, background)
                strongAt = null
                count = 0
            }
            return current
        }
    }

    fun sample(picture: Bitmap?, anchor: Int): Int? {
        if (picture == null || picture.isRecycled) return null
        val center = when (anchor) {
            1 -> 0.77f
            2 -> 0.50f
            else -> 0.19f
        }
        val centerY = when (anchor) {
            1 -> 0.37f
            3 -> 0.08f
            else -> 0.27f
        }
        return runCatching { average(picture, center, centerY, 0.08f, 0.07f) }.getOrNull()
    }

    private fun average(bitmap: Bitmap, x: Float, y: Float, dx: Float, dy: Float): Int {
        var red = 0
        var green = 0
        var blue = 0
        for (col in -1..1) for (row in -1..1) {
            val pixel = bitmap.getPixel(
                ((x + col * dx).coerceIn(0f, 1f) * (bitmap.width - 1)).toInt(),
                ((y + row * dy).coerceIn(0f, 1f) * (bitmap.height - 1)).toInt(),
            )
            val alpha = Color.alpha(pixel)
            red += Color.red(pixel) * alpha
            green += Color.green(pixel) * alpha
            blue += Color.blue(pixel) * alpha
        }
        val weight = 9 * 255
        return Color.rgb(red / weight, green / weight, blue / weight)
    }

    fun tint(color: Int, remaining: Float, base: Int): Int {
        fun channel(value: Int) = (base + (value - base) * remaining).toInt().coerceIn(0, 255)
        return Color.rgb(channel(Color.red(color)), channel(Color.green(color)), channel(Color.blue(color)))
    }

    private fun tintedContrast(background: Int): Int {
        val light = tint(background, 0.20f, 255)
        val dark = tint(background, 0.23f, 0)
        val surface = luminance(background)
        val lightRatio = (luminance(light) + 0.05) / (surface + 0.05)
        val darkRatio = (surface + 0.05) / (luminance(dark) + 0.05)
        return when {
            lightRatio >= 4.5 && lightRatio >= darkRatio -> light
            darkRatio >= 4.5 -> dark
            surface < 0.179 -> Color.WHITE
            else -> Color.BLACK
        }
    }

    fun light(color: Int) = luminance(color) > 0.5

    private fun luminance(color: Int): Double {
        fun linear(channel: Int): Double {
            val s = channel / 255.0
            return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(Color.red(color)) + 0.7152 * linear(Color.green(color)) +
            0.0722 * linear(Color.blue(color))
    }
}
