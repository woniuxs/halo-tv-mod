package app.orchard.tv.wallpaper

import android.graphics.Bitmap

/** Separable edge-clamped blur. Rolling sums preserve the old pixels without rereading each kernel. */
internal object BoxBlur {
    /** Worker only. If a reactive desktop has no still, use a soft dusk palette. */
    fun clockSample(source: Bitmap?): Bitmap? = runCatching {
        if (source != null && !source.isRecycled) frost(source, 160, 90) else null
    }.getOrNull() ?: runCatching {
        Bitmap.createBitmap(intArrayOf(0xff5377bb.toInt(), 0xff345c79.toInt(), 0xff654588.toInt(),
            0xff283157.toInt(), 0xff886480.toInt(), 0xff426288.toInt()), 3, 2, Bitmap.Config.ARGB_8888)
    }.getOrNull()

    /** Never write through a borrowed frame. Android can return the input for a 1:1 scale. */
    fun frost(source: Bitmap, w: Int, h: Int): Bitmap {
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        var output: Bitmap? = null
        try {
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            apply(pixels, w, h, 7, passes = 3)
            // Reuse a private mutable downsample. Copying it just to overwrite every
            // pixel would allocate another 225 KiB for each 320 x 180 glass sample.
            val target = if (scaled !== source && scaled.isMutable && scaled.config == Bitmap.Config.ARGB_8888) {
                scaled
            } else scaled.copy(Bitmap.Config.ARGB_8888, true) ?: throw OutOfMemoryError("wallpaper glass")
            target.setPixels(pixels, 0, w, 0, 0, w, h)
            output = target
            return target
        } finally {
            if (scaled !== source && scaled !== output) scaled.recycle()
        }
    }

    fun apply(pixels: IntArray, width: Int, height: Int, radius: Int, passes: Int = 1,
              workspace: IntArray? = null) {
        require(width > 0 && height > 0 && width.toLong() * height == pixels.size.toLong())
        require(radius in 0..1024 && passes >= 0)
        if (radius == 0 || passes == 0) return
        val scratch = workspace ?: IntArray(pixels.size)
        require(scratch !== pixels && scratch.size >= pixels.size)
        repeat(passes) {
            pass(pixels, scratch, width, height, radius, horizontal = true)
            pass(scratch, pixels, width, height, radius, horizontal = false)
        }
    }

    private fun pass(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int, horizontal: Boolean) {
        val lines = if (horizontal) height else width
        val length = if (horizontal) width else height
        val stride = if (horizontal) 1 else width
        val count = radius * 2 + 1
        for (line in 0 until lines) {
            val base = if (horizontal) line * width else line
            var alpha = 0; var red = 0; var green = 0; var blue = 0
            for (offset in -radius..radius) {
                val c = src[base + offset.coerceIn(0, length - 1) * stride]
                alpha += c ushr 24; red += (c ushr 16) and 255; green += (c ushr 8) and 255; blue += c and 255
            }
            for (i in 0 until length) {
                dst[base + i * stride] = ((alpha / count) shl 24) or ((red / count) shl 16) or
                    ((green / count) shl 8) or (blue / count)
                if (i == length - 1) continue
                val before = src[base + (i - radius).coerceIn(0, length - 1) * stride]
                val after = src[base + (i + radius + 1).coerceIn(0, length - 1) * stride]
                alpha += (after ushr 24) - (before ushr 24)
                red += ((after ushr 16) and 255) - ((before ushr 16) and 255)
                green += ((after ushr 8) and 255) - ((before ushr 8) and 255)
                blue += (after and 255) - (before and 255)
            }
        }
    }
}
