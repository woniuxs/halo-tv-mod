package app.orchard.tv.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import app.orchard.tv.ui.components.GlassEdge
import android.graphics.Shader
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.roundToInt

/** One soft-edged texture behind the main Control Center, shared by the Compose and Lite UIs. */
internal object ControlCenterFrost {
    // On the reference TV canvas the panel starts just past the fourth of six default Dock tiles.
    const val METER_TOP = 15f
    const val METER_SIZE = 21f
    const val PANEL_WIDTH = 374f
    const val END_INSET = 37f
    const val ROW_HORIZONTAL_PADDING = 10f
    const val ROW_ICON_SIZE = 20f
    const val ROW_ICON_GAP = 6f
    const val STATUS_DOT_SIZE = 7f
    const val UPDATE_DOT_RADIUS = 3f
    const val UPDATE_DOT_X = 16f
    const val UPDATE_DOT_Y = 11f
    // Five equal columns span the 370dp content area. The two meters occupy columns four and five.
    const val QUICK_CONTROL_SIZE = 66f
    const val COLUMN_GAP = 10f
    const val TOP_PAIR_HEIGHT = 69f
    const val METER_HEIGHT = 66f + 8f + TOP_PAIR_HEIGHT
    const val QUICK_ICON_SIZE = 23f
    const val QUICK_CAPTION_HEIGHT = 21f
    // Shapes, not backdrop filters. Reused at the same size while the control is attached.
    class Lens(val width: Int, val height: Int, dp: Float, val flat: Boolean) {
        private val bounds = RectF(0f, 0f, width.toFloat(), height.toFloat())
        private val wide = width > 3 * height
        private val stroke = ((if (wide) .7f else .82f) * dp).coerceAtLeast(1f)
        private val rim = RectF(bounds).apply { inset(stroke / 2, stroke / 2) }
        // A static edge reflection, not a shader sampling the window per button.
        private val wash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            if (flat) color = 0x3E8A93AA
            else shader = LinearGradient(0f, 0f, 0f, height.toFloat(),
                intArrayOf(0x3CCDCEE4, 0x379A99B2, 0x33454060, 0x3017102A, 0x33211A33, 0x37554961, 0x39857995),
                floatArrayOf(0f, .11f, .3f, .51f, .7f, .89f, 1f), Shader.TileMode.CLAMP)
        }
        private val shine = if (flat) null else Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            shader = GlassEdge.shader(width.toFloat(), height.toFloat())
            alpha = if (wide) 159 else 217
        }
        private val light = if (flat) null else Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, height.toFloat(),
                intArrayOf(Color.WHITE, 0xFFE1E9FB.toInt(), 0xFFFAFBFF.toInt()), null, Shader.TileMode.CLAMP)
        }
        fun draw(canvas: Canvas, radius: Float, active: Boolean = false) {
            val fill = if (active && light != null) light else wash
            canvas.drawRoundRect(bounds, radius, radius, fill)
            drawRim(canvas, radius)
        }
        private var customRim: android.graphics.Path? = null
        private var customRadius = -1f
        fun drawBannerRim(canvas: Canvas, radius: Float,
            outline: (RectF, Float) -> android.graphics.Path) {
            val paint = shine ?: return
            if (customRim == null || customRadius != radius) {
                customRim = outline(rim, (radius - stroke / 2).coerceAtLeast(0f))
                customRadius = radius
            }
            customRim?.let { canvas.drawPath(it, paint) }
        }
        private fun drawRim(canvas: Canvas, radius: Float) {
            val r = maxOf(0f, radius - stroke / 2f)
            if (shine != null) canvas.drawRoundRect(rim, r, r, shine)
        }
    }

    // This is the entire panel
    // backdrop on old hardware: one gradient, no window capture or blur buffer.
    fun veil(width: Float) = LinearGradient(0f, 0f, width.coerceAtLeast(1f), 0f,
        intArrayOf(0x03121E39, 0x24111B34, 0xF20C1A37.toInt(), 0xF7101C37.toInt()),
        floatArrayOf(0f, .29f, .57f, 1f), Shader.TileMode.CLAMP)

    private const val START = .211f
    private const val SPAN = .372f

    private fun coverage(x: Float): Float {
        val f = ((x - START) / SPAN).coerceIn(0f, 1f)
        return f * f * (3f - 2f * f)
    }

    /**
     * The diffuse frame already contains the exact coverage mask. Tint its RGB from
     * the fallback wash to the sampled wallpaper with SRC_ATOP, preserving that alpha.
     * The handoff needs one bitmap draw, no saveLayer or per-frame gradient rebuild.
     */
    class Backdrop {
        private val wash = Paint()
        private val image = Paint(Paint.FILTER_BITMAP_FLAG)
        private val source = Rect()
        private val bounds = RectF()
        private var lastWidth = 0f
        private var lastStatic = false
        private var lastTint = 0

        fun draw(canvas: Canvas, width: Float, height: Float, opacity: Float, frame: Bitmap?,
                 progress: Float, static: Boolean) {
            if (opacity <= 0f || width <= 0f || height <= 0f) return
            val alpha = (255f * opacity.coerceAtMost(1f)).roundToInt()
            if (alpha == 0) return
            if (static || frame == null || frame.isRecycled || progress <= 0f) {
                if (width != lastWidth || static != lastStatic) {
                    lastWidth = width
                    lastStatic = static
                    wash.shader = if (static) veil(width) else {
                        val stops = IntArray(33) { i ->
                            val a = coverage(START + SPAN * i / 32)
                            Color.argb((255f * a).roundToInt(), 22, 19, 31)
                        }
                        LinearGradient(width * START, 0f, width * (START + SPAN), 0f,
                            stops, null, Shader.TileMode.CLAMP)
                    }
                }
                wash.alpha = alpha
                canvas.drawRect(if (static) 0f else width * START, 0f, width, height, wash)
                return
            }
            val tint = (255f * (1f - progress.coerceAtMost(1f))).roundToInt()
            if (tint != lastTint) {
                image.colorFilter = if (tint == 0) null else
                    PorterDuffColorFilter(Color.argb(tint, 22, 19, 31), PorterDuff.Mode.SRC_ATOP)
                lastTint = tint
            }
            // Keep a texel of transparent padding for bilinear sampling. Matching
            // the two rectangles leaves the panel at its original screen location.
            val first = ((frame.width * START).toInt() - 1).coerceAtLeast(0)
            source.set(first, 0, frame.width, frame.height)
            bounds.set(width * first / frame.width, 0f, width, height)
            image.alpha = alpha
            canvas.drawBitmap(frame, source, bounds, image)
        }
    }

    // The two renderers share ink on both the white focus plate and the dark idle plate.
    fun accent(icon: String, focused: Boolean): Int = when (icon) {
        "HaloVolume" -> if (focused) 0xff005893 else 0xff86e5ff
        "HaloBrightness" -> if (focused) 0xffa44b00 else 0xffffce5c
        "Pencil" -> if (focused) 0xff6442b6 else 0xffc6aeff
        "HaloPower" -> if (focused) 0xffc82f3f else 0xffff8987
        "HaloClearBackground", "HaloDesktopGuard", "HaloScanSettings" -> if (focused) 0xff007653 else 0xff5ff5be
        "HaloSignalSource", "HaloChildMode" -> if (focused) 0xffb9520b else 0xffffbf67
        "HaloSettings", "HaloSystemSettings" -> if (focused) 0xff4b5f83 else 0xffcbd6f8
        "HaloElderMode", "HaloChangeWallpaper" -> if (focused) 0xff7841c7 else 0xffceb0ff
        "HaloSupportAuthor" -> if (focused) 0xffbd2469 else 0xffff90bb
        else -> if (focused) 0xff0665be else 0xff77ceff
    }.toInt()

    // Short buttons have rounder ends. Long rows use the smaller continuous corner
    // of the 128px-high reference slider. A half-height radius would turn off the
    // curve transitions in both mask renderers. The five round keys stay circular.
    fun capsuleRadius(width: Float, height: Float): Float {
        val heightLimit = minOf(width, height).coerceAtLeast(0f)
        return heightLimit * when {
            width <= height * 1.1f -> .5f
            width < height * 3.5f -> .455f
            else -> .365f
        }
    }

    data class Tile(val art: Bitmap, val bounds: RectF, val opacity: Float = 1f)

    /**
     * Bake the wallpaper and the color of the tiles at their desktop positions. The result is
     * already tinted, so even old GPUs only stretch one small image while open.
     */
    fun bake(
        screenWidth: Float,
        screenHeight: Float,
        wallpaper: Bitmap?,
        tiles: List<Tile>,
        wallpaperOnly: Boolean = false,
        ambient: Bitmap? = null,
    ): Bitmap {
        val width = 320
        val height = 180
        val texture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        texture.eraseColor(Color.rgb(23, 33, 45))
        val canvas = Canvas(texture)
        canvas.scale(width / screenWidth, height / screenHeight)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (wallpaper != null && !wallpaper.isRecycled) {
            canvas.drawBitmap(wallpaper, null, RectF(0f, 0f, screenWidth, screenHeight), paint)
        }
        if (!wallpaperOnly) for (tile in tiles) {
            if (tile.art.isRecycled) continue
            val bounds = tile.bounds
            if (bounds.right <= 0 || bounds.left >= screenWidth || bounds.bottom <= 0 || bounds.top >= screenHeight) continue
            paint.alpha = (tile.opacity * 165).roundToInt()
            canvas.drawBitmap(tile.art, null, bounds, paint)
        }
        // A tiny sample spreads the selected app's hue under reactive wallpapers.
        // Never sample the full screen or paint a sharp tile behind the controls.
        if (wallpaperOnly && ambient != null && !ambient.isRecycled) {
            paint.alpha = if (wallpaper == null) 152 else 65
            canvas.drawBitmap(ambient, null, RectF(-screenWidth * .12f, screenHeight * .08f,
                screenWidth * .49f, screenHeight * 1.14f), paint)
        }
        if (wallpaperOnly) {
            // Older firmware (or a protected window): use the low-res wallpaper only.
            return diffuse(texture)
        }
        val pixels = IntArray(width * height)
        texture.getPixels(pixels, 0, width, 0, 0, width, height)
        BoxBlur.apply(pixels, width, height, 4, passes = 2)
        for (i in pixels.indices) {
            val c = pixels[i]
            pixels[i] = Color.argb(if (wallpaper == null) 183 else 226,
                8 + Color.red(c) * 69 / 100, 12 + Color.green(c) * 69 / 100, 34 + Color.blue(c) * 74 / 100)
        }
        texture.setPixels(pixels, 0, width, 0, 0, width, height)
        return texture
    }



    /** Copy only our own visible window on entry. Never save or sample another window. */
    fun sample(window: android.view.Window?, ready: (Bitmap?) -> Unit) {
        if (window == null || android.os.Build.VERSION.SDK_INT < 26 ||
            window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0 ||
            !window.decorView.isShown || !window.decorView.hasWindowFocus()) {
            ready(null)
            return
        }
        Capture.request(window, ready)
    }

    @android.annotation.TargetApi(26)
    private object Capture {
        fun request(window: android.view.Window, ready: (Bitmap?) -> Unit) {
            val bitmap = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            var delivered = false
            val timeout = Runnable { delivered = true; ready(null) }
            handler.postDelayed(timeout, 180L)
            try {
                android.view.PixelCopy.request(window, bitmap, { status ->
                    handler.removeCallbacks(timeout)
                    if (delivered || status != android.view.PixelCopy.SUCCESS) {
                        bitmap.recycle()
                        if (!delivered) ready(null)
                    } else ready(bitmap)
                }, handler)
            } catch (_: RuntimeException) {
                handler.removeCallbacks(timeout)
                bitmap.recycle()
                ready(null)
            }
        }
    }

    /**
     * Two separable, variable-radius passes on a tiny, private image. The trailing
     * horizontal lobe lengthens towards the controls while the left edge stays live.
     * A prefix sum per scanline keeps the work independent of the blur radius.
     */
    fun diffuse(texture: Bitmap): Bitmap {
        val w = texture.width
        val h = texture.height
        val mix = FloatArray(w) { x -> coverage(x / w.toFloat()) }
        val r = IntArray(maxOf(w, h) + 1)
        val g = IntArray(r.size)
        val b = IntArray(r.size)
        // Radii depend only on x. Compute them once per column, not for every
        // pixel of each pass. Keep the original directional falloff and rounding.
        val left = IntArray(w)
        val right = IntArray(w)
        val radius = IntArray(w)
        for (x in 0 until w) {
            val a = mix[x] * (.54f + .46f * x / w)
            left[x] = maxOf(0, x - (24f * a).roundToInt())
            right[x] = minOf(w, x + 1 + (10f * a).roundToInt())
            radius[x] = (7f * a).roundToInt()
        }
        // The left part is transparent. Retain any neighbours needed by a blur
        // kernel that reaches into it on a narrow input. Those columns have
        // zero radius, so the two passes do not expand this range further.
        val first = (w * START).toInt()
        var start = first
        for (x in first until w) start = minOf(start, left[x])
        val span = w - start
        val pixels = IntArray(span * h)
        texture.getPixels(pixels, 0, span, start, 0, span, h)
        // Each row/column is entirely in the prefix sums before the first write,
        // so the next pass can reuse pixels without a second 320 x 180 buffer.
        fun sweep(vertical: Boolean) {
            val length = if (vertical) h else span
            val stride = if (vertical) span else 1
            for (line in 0 until (if (vertical) span else h)) {
                val reach = if (vertical) radius[line + start] else 0
                if (vertical && reach == 0) continue
                val base = if (vertical) line else line * span
                for (pos in 0 until length) {
                    val c = pixels[base + pos * stride]
                    r[pos+1] = r[pos] + Color.red(c)
                    g[pos+1] = g[pos] + Color.green(c)
                    b[pos+1] = b[pos] + Color.blue(c)
                }
                for (pos in 0 until length) {
                    val lo = if (vertical) maxOf(0, pos - reach) else left[pos + start] - start
                    val hi = if (vertical) minOf(h, pos + 1 + reach) else right[pos + start] - start
                    if (hi == lo + 1) continue
                    val n = hi - lo
                    pixels[base + pos * stride] = Color.rgb((r[hi]-r[lo])/n, (g[hi]-g[lo])/n, (b[hi]-b[lo])/n)
                }
            }
        }
        repeat(2) { sweep(false); sweep(true) }
        // Fade out the Dock's bright streak before the status line. Leave the clock
        // completely live: even a weak second copy makes small numerals appear bold.
        for (row in 0 until h) {
            val t = ((row / h.toFloat() - .655f) / .16f).coerceIn(0f, 1f)
            val foot = t * t * (3f - 2f * t)
            for (x in start until w) {
                val i = row * span + x - start
                val m = mix[x]
                val c = pixels[i]
                val red = Color.red(c)
                val green = Color.green(c)
                val blue = Color.blue(c)
                val y = (red * 54 + green * 183 + blue * 19) shr 8
                val gain = minOf(.66f, 52f / maxOf(1, y)) * (1f - foot * .89f)
                val weight = gain + (.78f - gain) * (1f - m) * (1f - m)
                val opacity = (255f * m).roundToInt()
                pixels[i] = Color.argb(opacity,
                    10 + (red * weight).roundToInt(), 7 + (green * weight).roundToInt(),
                    20 + (blue * weight).roundToInt())
            }
        }
        if (start > 0) texture.eraseColor(Color.TRANSPARENT)
        texture.setPixels(pixels, 0, span, start, 0, span, h)
        return texture
    }
}
