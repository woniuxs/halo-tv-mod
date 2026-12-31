@file:Suppress("UseKtx") // Both drawing paths also compile in Lite without AndroidX.

package app.orchard.tv.system

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The palette belongs to the displayed artwork, never to a package name or an app slot. */
internal data class FocusLight(val base: Int, val accent: Int, val dx: Int, val dy: Int) {
    companion object {
        val neutral = FocusLight(0xff9cbedc.toInt(), 0xffd5e4f5.toInt(), -1, -1)
    }
}

/** Sample the final tile on its artwork loader, including the cropped foreground on a disk hit.
 * Reuse a tiny scratch buffer. No Bitmap, package name or user data is retained by the sampler. */
internal object IconLight {
    private const val W = 48
    private const val H = 28
    private const val N = 36
    private val scratch = object : ThreadLocal<Sampler>() {
        override fun initialValue() = Sampler()
    }

    fun read(back: Bitmap, front: Bitmap? = null, left: Float = 0f, top: Float = 0f,
             right: Float = 1f, bottom: Float = 1f): FocusLight {
        if (back.isRecycled || front?.isRecycled == true) return FocusLight.neutral
        return try {
            scratch.get()!!.sample(back, front, left, top, right, bottom)
        } catch (_: IllegalArgumentException) { FocusLight.neutral } // hardware-only drawables
    }

    private class Sampler {
        val image = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val canvas = Canvas(image)
        val dst = RectF()
        val pixels = IntArray(W * H)
        val bands = FloatArray(N * 6)

        fun sample(back: Bitmap, front: Bitmap?, left: Float, top: Float, right: Float, bottom: Float): FocusLight {
            image.eraseColor(0)
            dst.set(0f, 0f, W.toFloat(), H.toFloat())
            canvas.drawBitmap(back, null, dst, paint)
            if (front != null) {
                dst.set(left * W, top * H, right * W, bottom * H)
                canvas.drawBitmap(front, null, dst, paint)
            }
            image.getPixels(pixels, 0, W, 0, 0, W, H)
            bands.fill(0f)
            for (i in pixels.indices) {
                val p = pixels[i]
                if (p ushr 24 < 190) continue
                val r = p ushr 16 and 255
                val g = p ushr 8 and 255
                val b = p and 255
                val peak = max(r, max(g, b))
                val d = peak - min(r, min(g, b))
                if (d < 20 || peak < 33) continue
                val hue = when (peak) {
                    r -> (g - b).toFloat() / d
                    g -> 2f + (b - r).toFloat() / d
                    else -> 4f + (r - g).toFloat() / d
                }
                val bin = ((hue * 6f).roundToInt() + N) % N * 6
                val sat = d / 255f
                val q = sat * kotlin.math.sqrt(sat) * (.4f + .6f * peak / 255f)
                bands[bin] += q
                bands[bin+1] += q * r
                bands[bin+2] += q * g
                bands[bin+3] += q * b
                bands[bin+4] += q * (i % W)
                bands[bin+5] += q * (i / W)
            }
            val first = strongest(-1)
            val weight = sum(first, 0)
            if (weight < 4f) return FocusLight.neutral
            val base = vivid(first, weight)
            val second = strongest(first)
            val other = sum(second, 0)
            if (other > weight * .24f) {
                val x = (sum(second,4)/other - sum(first,4)/weight) / W
                val y = (sum(second,5)/other - sum(first,5)/weight) / H
                val distance = kotlin.math.sqrt(x*x + y*y)
                if (distance > .1f) return FocusLight(base, vivid(second, other),
                    (x * 16 / distance).roundToInt(), (y * 16 / distance).roundToInt())
            }
            return FocusLight(base, mix(base, 0xffb9e8ff.toInt(), .25f), -1, -1)
        }

        private fun sum(center: Int, channel: Int): Float {
            var value = 0f
            for (j in -2..2) value += bands[((center + j + N) % N) * 6 + channel]
            return value
        }
        private fun strongest(except: Int): Int {
            var best = 0
            var score = -1f
            for (i in 0 until N) {
                val d = abs(i - except)
                if (except >= 0 && min(d, N - d) <= 6) continue
                val strength = sum(i, 0)
                if (strength > score) { best = i; score = strength }
            }
            return best
        }
        private fun vivid(index: Int, weight: Float): Int {
            val r = sum(index,1) / weight
            val g = sum(index,2) / weight
            val b = sum(index,3) / weight
            val bottom = min(r, min(g, b))
            val scale = 240f / (max(r, max(g, b)) - bottom).coerceAtLeast(1f)
            val red = ((r-bottom)*scale).roundToInt() + 15
            val blue = ((b-bottom)*scale).roundToInt() + 15
            val green = ((g-bottom)*scale).roundToInt() + 15
            return Color.rgb(red, if (blue == 255 && red < 80 && green < 100) green+36 else green, blue)
        }
    }
}

private fun mix(c: Int, d: Int, p: Float): Int {
    fun channel(shift: Int): Int {
        val a = c ushr shift and 255
        return (a + ((d ushr shift and 255) - a)*p).roundToInt()
    }
    return Color.rgb(channel(16),channel(8),channel(0))
}

/** A small reflection centred at the foot of the selected icon. No side or top lighting.
 * The lower half is transparent outside the chosen reach, even during the zoom animation. */
internal object MagicGlow {
    const val DEPTH = 14
    private const val DENSITY = 2
    private const val COMPACT_REACH = 4f
    private data class Key(val light: FocusLight, val width: Int, val round: Boolean, val compact: Boolean)
    private val cache = object : LruCache<Key, Bitmap>(512 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap) = value.rowBytes * value.height
    }
    fun trim() = cache.evictAll()

    fun image(light: FocusLight, w: Float, h: Float, radius: Float, captionBelow: Boolean): Bitmap {
        val key = Key(light, w.roundToInt().coerceIn(1, 240), abs(w - h) < 1f && radius >= h / 2f - .5f, captionBelow)
        return cache.get(key) ?: render(key).also { cache.put(key, it) }
    }

    private fun render(key: Key): Bitmap {
        val (light, width, round, compact) = key
        val map = Bitmap.createBitmap(width * DENSITY, 2 * DEPTH * DENSITY, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(map)
        canvas.scale(DENSITY.toFloat(), DENSITY.toFloat())
        canvas.translate(width * .5f, DEPTH.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        // Pick more of the lower colour on split artwork. A pale core keeps the pool
        // distinct on dark glass without drawing a border on the icon itself.
        val weight = if (abs(light.dy) <= abs(light.dx)) .24f else if (light.dy > 0) .72f else .1f
        val foot = mix(light.base, light.accent, weight)
        val half = width * if (round) .40f else .49f
        val reach = if (compact) COMPACT_REACH else 12.5f
        fun pool(y: Float, wide: Float, deep: Float, color: Int, opacity: Int) {
            canvas.save()
            canvas.translate(0f, y)
            canvas.scale(half * wide, deep)
            paint.shader = RadialGradient(0f, 0f, 1f, color, color and 0xffffff, Shader.TileMode.CLAMP)
            paint.alpha = opacity
            canvas.drawCircle(0f, 0f, 1f, paint)
            canvas.restore()
        }
        pool(0f, 1f, reach, foot, 157)
        pool(reach * .09f, .88f, reach * .85f, foot, 193)
        pool(reach * .17f, .75f, reach * .55f, mix(foot, Color.WHITE, .35f), 188)
        pool(if (compact) .6f else 1.15f, .56f, if (compact) 1.4f else 2.3f, mix(foot, Color.WHITE, .76f), 239)
        canvas.setBitmap(null)
        return map
    }
}
