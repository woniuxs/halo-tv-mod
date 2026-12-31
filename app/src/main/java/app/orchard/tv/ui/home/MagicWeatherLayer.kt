package app.orchard.tv.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import app.orchard.tv.system.MagicAppView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import app.orchard.tv.system.Landscapes

internal enum class MagicSky {
    Sun, Rain, Snow, Moonlight, Clouds, Mist, Haze;

    companion object {
        fun fromKind(kind: String?, day: Boolean): MagicSky? = when (kind) {
            "Clear" -> if (day) Sun else Moonlight
            "PartlyCloudy" -> Haze
            "Cloudy" -> Clouds
            "Fog" -> Mist
            "Rain", "Thunder" -> Rain
            "Snow" -> Snow
            else -> null
        }
    }
}

/**
 * Uses the existing 1920 x 1080 logical canvas, beneath the floating app icons.
 * No offscreen layer, per-frame bitmap, timer, or redraw requests. Motion time belongs to
 * MagicAppView so menus, screen-off, app switching and navigation also pause this layer.
 */
internal class MagicWeatherLayer(
    private val sky: MagicSky,
    compact: Boolean,
    private val clockPosition: Int,
    dockTop: Float,
    private val scenery: Int = -1,
) : MagicAppView.Atmosphere {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        color = 0xffd3edff.toInt()
    }
    private val dst = RectF()
    private val bottom = (1080f * dockTop - 14f).coerceIn(260f, 810f)
    private val rain = sky == MagicSky.Rain
    internal val count = when (sky) {
        MagicSky.Rain -> if (compact) 32 else 72
        MagicSky.Snow -> if (compact) 18 else 42
        else -> 0
    }
    private val stamp = when (sky) {
        MagicSky.Sun -> if (scenery == Landscapes.NIGHT || scenery == Landscapes.SNOW) null else sunlight()
        MagicSky.Snow -> snowflake()
        MagicSky.Rain -> null
        else -> diffuseLight()
    }
    // One batch per opacity/width. Even if every drop lands in one batch, no resizing is needed.
    private val lines = Array(if (rain) 6 else 0) { FloatArray(count * 4) }
    private val used = IntArray(lines.size)
    private val particles = FloatArray(count * 6)

    init {
        var seed = 124
        fun random(): Float {
            seed = seed * 1664525 + 1013904223
            return (seed ushr 8) / 16777216f
        }
        for (i in 0 until count) {
            val j = i * 6
            val depth = random()
            particles[j] = (i % 9 + random()) * 220f
            particles[j + 1] = random() * (bottom + 100f)
            particles[j + 2] = if (rain) 485f + depth * 412f else 34f + depth * 63f
            particles[j + 3] = if (rain) 20f + depth * 34f else 7f + depth * 16f
            particles[j + 4] = if (rain) .25f + depth * .42f else .46f + depth * .45f
            particles[j + 5] = 6.28f * random()
        }
    }

    override fun draw(canvas: Canvas, elapsedMs: Long) {
        val t = elapsedMs * .001f
        if (sky == MagicSky.Sun) {
            // Keep the brightest part clear of the clock, status pills and shortcut buttons.
            // Strengthen the existing sun instead of introducing a second light source.
            if (stamp == null) return
            val x = if (scenery >= 0) (if (clockPosition == 1) 1280 - Landscapes.sunX(scenery,0) else Landscapes.sunX(scenery,clockPosition))*1.5f
                else (when (clockPosition) { 1 -> 698f; 2 -> 239f; else -> 1222f }) + 12f * sin(t * .127f)
            val y = if (scenery >= 0) Landscapes.sunY(scenery,clockPosition)*1.5f
                else (if (clockPosition == 3) 357f else 282f) + 9f * cos(t * .14f)
            val radius = (if (scenery >= 0) 388f else 301f) + 15f * sin(t * .31f)
            paint.alpha = ((if (scenery >= 0) 134 else 232) + 9 * sin(t * .48f)).toInt()
            dst.set(x - radius, y - radius, x + radius, y + radius)
            canvas.drawBitmap(stamp, null, dst, paint)
            return
        }
        if (count == 0) {
            // A single reusable feathered stamp, away from the clock. No per-frame gradient allocation.
            val moon = sky == MagicSky.Moonlight
            val fog = sky == MagicSky.Mist
            val x = (when (clockPosition) { 1 -> 490f; 2 -> 1570f; else -> 1370f }) + 54f * sin(t * .12f)
            val y = (if (fog) bottom * .76f else 316f) + 13f * cos(t * .24f)
            val rx = if (moon) 410f else if (fog) 1260f else 740f
            val ry = if (moon) 370f else if (fog) 216f else 245f
            paint.alpha = if (moon) 125 else if (fog) 108 else 88
            dst.set(x-rx, y-ry, x+rx, y+ry)
            canvas.drawBitmap(stamp!!, null, dst, paint)
            if (!moon) {
                paint.alpha = 62
                dst.offset(-460f + 75f * sin(t * .19f), 97f)
                canvas.drawBitmap(stamp, null, dst, paint)
            }
            return
        }
        if (rain) used.fill(0)
        for (i in 0 until count) {
            val j = i * 6
            val y = (particles[j + 1] + t * particles[j + 2]) % (bottom + 100f) - 64f
            if (y < -13f || y >= bottom) continue
            val size = particles[j + 3]
            val phase = particles[j + 5]
            val drift = if (rain) -.204f * y else 41f * sin(t * .63f + phase) + 12f * cos(t * .2f + phase)
            val x = (particles[j] + drift + 2000f) % 2000f - 40f
            val strength = particles[j + 4] * visibility(x, y)
            if (rain) {
                val band = minOf(lines.lastIndex, (strength * 9f + .5f).toInt() - 1)
                if (band < 0) continue
                val buffer = lines[band]
                val p = used[band]
                buffer[p] = x
                buffer[p + 1] = y
                buffer[p + 2] = x + size * .204f
                buffer[p + 3] = y - size
                used[band] = p + 4
            } else {
                val alpha = (strength * 255).toInt()
                if (alpha == 0) continue
                paint.alpha = alpha
                val half = size * .5f
                dst.set(x - half, y - half, x + half, y + half)
                canvas.save()
                canvas.rotate(t * 20.6f + phase * 57.3f, x, y)
                canvas.drawBitmap(stamp!!, null, dst, paint)
                canvas.restore()
            }
        }
        for (i in lines.indices) {
            if (used[i] == 0) continue
            paint.alpha = (i + 1) * 28
            paint.strokeWidth = 1.2f + i * .26f
            canvas.drawLines(lines[i], 0, used[i], paint)
        }
    }

    private fun visibility(x: Float, y: Float): Float {
        val headerMargin = when (clockPosition) {
            1 -> smooth((894f-x)/158f)
            2 -> smooth((abs(x-960f)-526f)/124f)
            3 -> 1f
            else -> smooth((x-1026f)/158f)
        }
        val header = maxOf(headerMargin, smooth((y-642f)/98f))
        val upper = smooth((y-(if (clockPosition == 3 || x>1290f || x<535f) 296f else 200f))/80f)
        return header*upper*smooth((bottom-y)/105f)
    }

    private fun smooth(value: Float): Float {
        val v = value.coerceIn(0f, 1f)
        return v * v * (3f - 2f * v)
    }

    private fun diffuseLight(): Bitmap {
        val rgb = when (sky) {
            MagicSky.Moonlight -> 0x95bfff
            MagicSky.Clouds -> 0xb0c4db
            MagicSky.Haze -> 0xffe0a6
            else -> 0xd0e3ee
        }
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val brush = Paint(Paint.DITHER_FLAG).apply {
            shader = RadialGradient(48f,48f,48f,
                intArrayOf(rgb or 0xff000000.toInt(), rgb or 0x64000000, rgb),
                floatArrayOf(0f,.45f,1f), Shader.TileMode.CLAMP)
        }
        Canvas(bitmap).drawRect(0f,0f,96f,96f,brush)
        return bitmap
    }

    private fun sunlight(): Bitmap {
        val bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val brush = Paint(Paint.DITHER_FLAG).apply {
            shader = RadialGradient(64f, 64f, 64f,
                intArrayOf(0xfffffeea.toInt(), 0xebfff5d6.toInt(), 0xcffff3b6.toInt(),
                    0x96ffda80.toInt(), 0x70ffb552, 0x36ff9d35, 0x00ff8120),
                floatArrayOf(0f, .09f, .135f, .18f, .3f, .59f, 1f), Shader.TileMode.CLAMP)
        }
        Canvas(bitmap).drawRect(0f, 0f, 128f, 128f, brush)
        return bitmap
    }

    private fun snowflake(): Bitmap {
        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xfff4fbff.toInt()
            strokeWidth = 2.65f
            strokeCap = Paint.Cap.ROUND
        }
        val canvas = Canvas(bitmap)
        canvas.translate(16f, 16f)
        repeat(6) {
            canvas.drawLine(0f, 0f, 0f, -13f, brush)
            canvas.drawLine(-4f, -11f, 0f, -7f, brush)
            canvas.drawLine(4f, -11f, 0f, -7f, brush)
            canvas.rotate(60f)
        }
        return bitmap
    }
}
