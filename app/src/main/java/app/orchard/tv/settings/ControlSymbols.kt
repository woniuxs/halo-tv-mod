package app.orchard.tv.settings

import android.content.res.Resources
import app.orchard.tv.R
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.util.LruCache
import androidx.core.graphics.PathParser
import org.xmlpull.v1.XmlPullParser

/** Small shared bitmap for the two settings headers. Use the dimensions of the
 * merged resource (independent builds supply smaller artwork than main). */
internal object SettingsBadge {
    @Volatile var cached: Bitmap? = null
        private set

    @Synchronized fun load(res: Resources): Bitmap? {
        cached?.let { return it }
        val opts = android.graphics.BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            inScaled = false
        }
        android.graphics.BitmapFactory.decodeResource(res, R.drawable.halo_tv_icon, opts)
        opts.inJustDecodeBounds = false
        // The larger badge spans 148 px on a 4K television. Keep at least that
        // many pixels when available; sample only by powers of two.
        val side = minOf(opts.outWidth, opts.outHeight)
        opts.inSampleSize = Integer.highestOneBit((side / 148).coerceAtLeast(1))
        return android.graphics.BitmapFactory.decodeResource(res, R.drawable.halo_tv_icon, opts)
            ?.also { cached = it }
    }
}

/** White masks only. Views may change their own tint without affecting other focus states. */
internal object ControlSymbols {
    private data class Key(val id: Int, val side: Int)
    private val masks = object : LruCache<Key, Bitmap>(1536 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap) = value.byteCount
    }

    // Retained drawables may still use these masks. Evict references, never recycle here.
    fun trimMemory() = masks.evictAll()

    /** A single icon in a TextView. Its tint follows that view's existing ColorStateList. */
    fun inline(res: Resources, id: Int, text: String, end: Int = 1): CharSequence {
        var cached: BitmapDrawable? = null
        val span = object : android.text.style.ReplacementSpan() {
            override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int,
                                 fm: Paint.FontMetricsInt?) = paint.textSize.toInt().coerceAtLeast(1)

            override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float,
                              top: Int, y: Int, bottom: Int, paint: Paint) {
                val side = paint.textSize.toInt().coerceAtLeast(1)
                val image = cached?.takeIf { it.bitmap.width == side } ?: drawable(res, id, side).also { cached = it }
                val center = y + (paint.ascent() + paint.descent()) / 2f
                val saved = canvas.save()
                canvas.translate(x, center - side / 2f)
                image.setBounds(0, 0, side, side)
                image.setColorFilter(paint.color, android.graphics.PorterDuff.Mode.SRC_IN)
                image.draw(canvas)
                canvas.restoreToCount(saved)
            }
        }
        return android.text.SpannableString(text).apply {
            setSpan(span, 0, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    fun drawable(res: Resources, id: Int, side: Int = 96) =
        BitmapDrawable(res, mask(res, id, side)).apply { setFilterBitmap(true) }

    @Suppress("DEPRECATION")
    fun mask(res: Resources, id: Int, side: Int = 96): Bitmap {
        val key = Key(id, side)
        masks.get(key)?.let { return it }
        // A single bilinear shrink of a 96px texture skips thin strokes on small
        // icons. Average 2x2 coverage at each step, caching only the final mask.
        val raster = side * when { side <= 64 -> 4; side <= 144 -> 2; else -> 1 }
        var out = Bitmap.createBitmap(raster, raster, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (Build.VERSION.SDK_INT >= 21) {
            res.getDrawable(id).mutate().apply {
                // The USB shaft reaches both boundaries in the upstream 256-unit viewport.
                val inset = if (id == R.drawable.ph_usb) maxOf(1, raster / 32) else 0
                setBounds(inset, inset, raster - inset, raster - inset)
                draw(canvas)
            }
        } else {
            canvas.scale(raster / 256f, raster / 256f)
            canvas.drawPath(path(res, id), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1 })
        }
        while (out.width > side) {
            val half = out.width / 2
            val next = Bitmap.createScaledBitmap(out, half, half, true)
            out.recycle()
            out = next
        }
        masks.put(key, out)
        return out
    }

    // Only the importer’s single-path 256-unit icons are accepted here.
    fun data(res: Resources, id: Int): String {
        val reader = res.getXml(id)
        try {
            while (reader.next() != XmlPullParser.END_DOCUMENT) {
                if (reader.eventType == XmlPullParser.START_TAG && reader.name == "path") {
                    return requireNotNull(reader.getAttributeValue("http://schemas.android.com/apk/res/android", "pathData"))
                }
            }
            error("Missing path in icon $id")
        } finally {
            reader.close()
        }
    }

    fun path(res: Resources, id: Int): Path = PathParser.createPathFromPathData(data(res, id)).apply {
        if (id == R.drawable.ph_usb) transform(android.graphics.Matrix().apply {
            setScale(.9375f, .9375f, 128f, 128f)
        })
    }

    // The phone UI reuses the same local vectors. Only these fixed names reach the page.
    private val web = mapOf(
        "arrow-down" to R.drawable.ph_arrow_down,
        "arrow-left" to R.drawable.ph_arrow_left,
        "arrow-right" to R.drawable.ph_arrow_right,
        "arrow-up" to R.drawable.ph_arrow_up,
        "arrows-clockwise" to R.drawable.ph_arrows_clockwise,
        "baby" to R.drawable.ph_baby,
        "backspace" to R.drawable.ph_backspace,
        "caret-left" to R.drawable.ph_caret_left,
        "caret-right" to R.drawable.ph_caret_right,
        "check" to R.drawable.ph_check,
        "chat-circle-dots" to R.drawable.ph_chat_circle_dots,
        "list" to R.drawable.ph_list,
        "x-circle" to R.drawable.ph_x_circle,
        "check-circle" to R.drawable.ph_check_circle,
        "users-three" to R.drawable.ph_users_three,
        "stack" to R.drawable.ph_stack,
        "eye-slash" to R.drawable.ph_eye_slash,
        "image-square" to R.drawable.ph_image_square,
        "plus-circle" to R.drawable.ph_plus_circle,
        "clock" to R.drawable.ph_clock,
        "cloud-arrow-up" to R.drawable.ph_cloud_arrow_up,
        "coffee" to R.drawable.ph_coffee,
        "exam" to R.drawable.ph_exam,
        "eyeglasses" to R.drawable.ph_eyeglasses,
        "first-aid-kit" to R.drawable.ph_first_aid_kit,
        "game-controller" to R.drawable.ph_game_controller,
        "gear-six" to R.drawable.ph_gear_six,
        "image" to R.drawable.ph_image,
        "images" to R.drawable.ph_images,
        "info" to R.drawable.ph_info,
        "monitor-arrow-up" to R.drawable.ph_monitor_arrow_up,
        "monitor-play" to R.drawable.ph_monitor_play,
        "music-notes" to R.drawable.ph_music_notes,
        "palette" to R.drawable.ph_palette,
        "play-circle" to R.drawable.ph_play_circle,
        "plus" to R.drawable.ph_plus,
        "sliders-horizontal" to R.drawable.ph_sliders_horizontal,
        "squares-four" to R.drawable.ph_squares_four,
        "user" to R.drawable.ph_user,
        "x" to R.drawable.ph_x,
    )

    fun sprite(res: Resources): String = buildString {
        append("""<svg xmlns="http://www.w3.org/2000/svg" aria-hidden="true" style="position:absolute;width:0;height:0"><defs>""")
        for ((name, id) in web) {
            append("""<path id="ph-$name" d="${data(res, id)}"/>""")
        }
        append("</defs></svg>")
    }
}
