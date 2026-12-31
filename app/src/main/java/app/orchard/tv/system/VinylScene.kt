package app.orchard.tv.system

import android.graphics.*
import kotlin.math.*

/**
 * The jacket and the lacquer are small, reusable square textures. Focus changes only
 * sample the incoming tile and fade the light behind it. No album fetch or decoder.
 */
internal class VinylScene(side: Int) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val sleeve = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    private val record = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    private val square = RectF(-256f,-256f,256f,256f)
    private val shadow = RadialGradient(0f,0f,340f,0xc9000006.toInt(),0x00000006,Shader.TileMode.CLAMP)
    private val viewport = RectF(0f, 0f, 1920f, 1080f)

    // Only the low-frequency light is downsampled. Disc grooves, the jacket, its
    // lettering, album art and the weather are always drawn at their original size.
    class Light(val clock: Int, val bitmap: Bitmap)

    private class Lighting {
        private val background = RadialGradient(0f,0f,1210f,
            intArrayOf(0xfffe4400.toInt(),0xff982800.toInt(),0xff391300.toInt(),0xff180900.toInt()),
            floatArrayOf(0f,.35f,.73f,1f),Shader.TileMode.CLAMP)
        private val shade = LinearGradient(0f,0f,0f,1080f,
            intArrayOf(0xb8070b17.toInt(),0x01070b17,0x24030a15,0xd6040612.toInt()),
            floatArrayOf(0f,.32f,.56f,1f),Shader.TileMode.CLAMP)
        fun draw(canvas: Canvas, ink: Paint, tint: ColorFilter, clock: Int) {
            val x = centerX(clock)
            val y = centerY(clock)
            canvas.save()
            canvas.translate(x, y)
            ink.colorFilter = tint
            ink.shader = background
            canvas.drawRect(-x, -y, 1920f - x, 1080f - y, ink)
            ink.colorFilter = null
            canvas.restore()
            ink.shader = shade
            canvas.drawRect(0f, 0f, 1920f, 1080f, ink)
            ink.shader = null
        }
    }

    private val fallback by lazy(LazyThreadSafetyMode.NONE) { Lighting() }
    init {
        val size = side/512f
        val disc = Canvas(record)
        disc.scale(size,size)
        disc.translate(256f,256f)
        ink.shader = SweepGradient(0f,0f,intArrayOf(
            0xff0b0a12.toInt(),0xff35323b.toInt(),0xff111017.toInt(),0xff06060c.toInt(),
            0xff68636a.toInt(),0xff100f15.toInt(),0xff040408.toInt(),0xff403e46.toInt(),0xff0b0a12.toInt()),
            floatArrayOf(0f,.10f,.15f,.31f,.406f,.46f,.72f,.90f,1f))
        disc.drawCircle(0f,0f,254f,ink)
        ink.shader = null
        ink.style = Paint.Style.STROKE
        for (i in 0..71) {
            ink.strokeWidth = if (i % 14 == 0) 1.55f else .9f
            ink.color = if (i % 14 == 0) 0x49ffffff else 0x1effffff
            disc.drawCircle(0f,0f,90f + 2.29f*i,ink)
        }
        ink.style = Paint.Style.FILL
        ink.color = 0xffedbc82.toInt()
        disc.drawCircle(0f,0f,81f,ink)
        ink.color = 0xffbd543a.toInt()
        disc.drawCircle(0f,0f,76f,ink)
        ink.color = 0xffffe6b7.toInt()
        disc.drawCircle(0f,-22f,27f,ink)
        ink.color = 0xff15212e.toInt()
        disc.drawArc(RectF(-76f,-76f,76f,76f),0f,180f,true,ink)
        ink.color = Color.BLACK
        disc.drawCircle(0f,0f,8f,ink)

        // Two-channel print. Red is ink coverage, green is the uncoloured paper.
        val c = Canvas(sleeve)
        c.scale(size,size)
        fun paper(red: Int, green: Int) = Color.rgb(red,green,0)
        ink.color = paper(255,234)
        c.drawRoundRect(RectF(1f,1f,511f,511f),5f,5f,ink)
        c.clipRect(14f,14f,498f,498f)
        ink.shader = LinearGradient(0f,12f,0f,358f,paper(228,38),paper(255,127),Shader.TileMode.CLAMP)
        c.drawPaint(ink)
        ink.shader = null
        ink.color = paper(255,232)
        c.drawCircle(285f,253f,96f,ink)
        val ridge = Path()
        for (i in 0..2) {
            ridge.rewind()
            ridge.moveTo(0f,330f)
            ridge.lineTo(0f,202f+32*i)
            ridge.cubicTo(154f,139f+35*i,246f,352f-20*i,512f,172f+21*i)
            ridge.lineTo(512f,330f)
            ridge.close()
            ink.color = paper(183-46*i,28-i*6)
            c.drawPath(ridge,ink)
        }
        ink.color = paper(42,16)
        c.drawRect(0f,266f,512f,512f,ink)
        for (i in 0..28) {
            val x = 269f + 34f*sin(i*1.6f)
            val w = 212f - 6*i
            ink.strokeWidth = 1f + i%3*.6f
            ink.color = paper(155-i*3,98-i*3)
            c.drawLine(x-w,270f+i*4,x+w,270f+i*4,ink)
        }
        ink.color = paper(22,13)
        ridge.rewind()
        ridge.moveTo(0f,296f)
        ridge.cubicTo(142f,279f,230f,505f,512f,307f)
        ridge.lineTo(512f,512f)
        ridge.lineTo(0f,512f)
        ridge.close()
        c.drawPath(ridge,ink)
        ink.color = paper(255,240)
        ridge.rewind()
        ridge.moveTo(380f,302f)
        ridge.lineTo(399f,266f)
        ridge.lineTo(398f,302f)
        ridge.moveTo(403f,302f)
        ridge.lineTo(402f,275f)
        ridge.lineTo(415f,302f)
        c.drawPath(ridge,ink)
        ink.strokeWidth = 3f
        c.drawLine(376f,307f,417f,307f,ink)
        ink.textSize = 16f
        ink.typeface = Typeface.DEFAULT_BOLD
        c.drawText("H A L O    R E C O R D S",39f,59f,ink)
        c.drawText("33 RPM",408f,59f,ink)
        ink.strokeWidth = 1f
        c.drawLine(38f,72f,472f,72f,ink)
        ink.typeface = Typeface.create(Typeface.SERIF,Typeface.ITALIC)
        ink.textSize = 70f
        c.drawText("Afterglow",33f,139f,ink)
        ink.typeface = Typeface.DEFAULT
        ink.textSize = 16f
        c.drawText("S U N S E T    R A D I O     /     V O L .   0 1",37f,469f,ink)
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = 2f
        for (i in 0..2) c.drawCircle(430f + i*11,447f,26f,ink)
        ink.style = Paint.Style.FILL
    }

    // Center crop once at the design size. The two surfaces share the same pixels
    // and shader, including while the label rotates with the record.
    class Print(val image: Bitmap) {
        val shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            val k = 512f / min(image.width, image.height)
            setLocalMatrix(Matrix().apply {
                setScale(k, k)
                postTranslate(-image.width * k / 2f, -image.height * k / 2f)
            })
        }
    }

    fun draw(canvas: Canvas, tint: ColorFilter, clock: Int, time: Float, ratio: Float,
             weather: MagicAppView.Atmosphere? = null, elapsed: Long = 0L, album: Print? = null,
             light: Light? = null, previous: Light? = null, blend: Float = 1f) {
        val cx = centerX(clock)
        val cy = centerY(clock)
        if (light == null || light.clock != clock) {
            // Preview, a clock reposition, or insufficient memory for the optional cache.
            fallback.draw(canvas, ink, tint, clock)
        } else {
            if (previous != null && previous.clock == clock && blend < 1f) {
                canvas.drawBitmap(previous.bitmap, null, viewport, ink)
                ink.alpha = (blend * 255f).roundToInt().coerceIn(0, 255)
            }
            canvas.drawBitmap(light.bitmap, null, viewport, ink)
            ink.alpha = 255
        }
        weather?.draw(canvas, elapsed)
        canvas.save()
        canvas.translate(cx,cy)
        val k = when (clock) { 2 -> .60f; 3 -> .68f; else -> .74f }
        canvas.scale(k*min(1f,1f/ratio), k*min(1f,ratio))
        ink.shader = shadow
        canvas.save()
        canvas.translate(158f,32f)
        canvas.drawCircle(0f,0f,340f,ink)
        canvas.restore()
        ink.shader = null
        canvas.save()
        canvas.translate(152f,0f)
        canvas.rotate((time*7.5f)%360f)
        canvas.drawBitmap(record,null,square,ink)
        if (album != null) {
            canvas.save()
            canvas.scale(76f/256f,76f/256f)
            ink.shader = album.shader
            canvas.drawCircle(0f,0f,256f,ink)
            ink.shader = null
            canvas.restore()
            ink.color = Color.BLACK
            canvas.drawCircle(0f,0f,8f,ink)
            ink.color = Color.WHITE
        }
        canvas.restore()
        canvas.translate(-134f,0f)
        canvas.rotate(-6f)
        ink.shader = shadow
        canvas.save()
        canvas.translate(14f,32f)
        canvas.scale(1.15f,1.19f)
        canvas.drawCircle(0f,0f,340f,ink)
        canvas.restore()
        ink.shader = null
        if (album == null) {
            ink.colorFilter = tint
            canvas.drawBitmap(sleeve,null,square,ink)
            ink.colorFilter = null
        } else {
            ink.color = 0xfffaf7f1.toInt()
            canvas.drawRoundRect(square,5f,5f,ink)
            ink.color = Color.WHITE
            ink.shader = album.shader
            canvas.drawRect(-245f,-245f,245f,245f,ink)
            ink.shader = null
        }
        canvas.restore()
    }

    companion object {
        private fun centerX(clock: Int) = when (clock) { 1 -> 566f; 2 -> 1614f; else -> 1354f }
        private fun centerY(clock: Int) = when (clock) { 2 -> 475f; 3 -> 485f; else -> 454f }

        // Worker only. Keep its Paint and shaders independent of the live View.
        fun bakeLight(tint: ColorFilter, clock: Int, compact: Boolean): Light {
            val w = if (compact) 256 else 384
            val image = Bitmap.createBitmap(w, w * 9 / 16, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image)
            canvas.scale(w / 1920f, w / 1920f)
            Lighting().draw(canvas, Paint(Paint.DITHER_FLAG), tint, clock)
            image.setHasAlpha(false)
            return Light(clock, image)
        }

        fun preview(w: Int, h: Int, clock: Int): Bitmap {
            val out = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            c.scale(w/1920f,h/1080f)
            VinylScene(min(448,max(128,w/3))).draw(c,MagicAppView.tint(0xffee612c.toInt()),clock,0f,w*9f/(h*16))
            return out
        }
        // Ignore the centre logo and transparent corners. Sample a fixed number of pixels
        // on the worker even when the owner has supplied a very large custom icon.
        fun accent(tile: Bitmap?): Int {
            if (tile == null) return 0xffed6b37.toInt()
            val sample = Bitmap.createBitmap(20,12,Bitmap.Config.ARGB_8888)
            Canvas(sample).drawBitmap(tile,null,Rect(0,0,20,12),Paint(Paint.FILTER_BITMAP_FLAG))
            val pixels = IntArray(240)
            sample.getPixels(pixels,0,20,0,0,20,12)
            var red = 0
            var green = 0
            var blue = 0
            var n = 0
            for (i in pixels.indices) {
                if (i%20 in 4..15 && i/20 in 3..8) continue
                val c = pixels[i]
                if (Color.alpha(c) < 168) continue
                n++
                red += Color.red(c)
                green += Color.green(c)
                blue += Color.blue(c)
            }
            val value = if (n < 10) MagicAppView.accent(sample) else Color.rgb(red/n, green/n, blue/n)
            sample.recycle()
            val hsv = FloatArray(3)
            Color.colorToHSV(value,hsv)
            hsv[2] = hsv[2].coerceIn(.55f,.95f)
            return Color.HSVToColor(hsv)
        }
    }
}

