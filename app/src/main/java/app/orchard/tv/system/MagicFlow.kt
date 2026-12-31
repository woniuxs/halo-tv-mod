package app.orchard.tv.system

import android.graphics.*
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Untinted silk light field. Red is the accent energy, green the pale highlights.
 * Build only on the texture/preview worker. Focus and weather reuse the field.
 * No full frame scratch array, video decoder, mesh, tile repetition or JPEG.
 */
internal object MagicFlow {
    private val paths = arrayOf(
        floatArrayOf(636f,591f,570f,569f,564f,559f,512f,395f,322f,290f,271f,231f,177f),
        floatArrayOf(70f,55f,45f,69f,151f,264f,423f,539f,591f,610f,629f,691f,790f),
        floatArrayOf(805f,771f,741f,695f,642f,609f,583f,575f,568f,516f,443f,345f,272f)
    )
    private val energy = arrayOf(
        floatArrayOf(.91f,.67f,.25f,.32f,.24f,.14f,.32f,.83f,.26f,.12f,.06f,.35f,.81f),
        floatArrayOf(.01f,.01f,.01f,.02f,.13f,.46f,.96f,.74f,.88f,.55f,.39f,.17f,.13f),
        floatArrayOf(.04f,.16f,.12f,.23f,.25f,.21f,.20f,.62f,.49f,.54f,.61f,.88f,.56f)
    )

    private fun spline(values: FloatArray, x: Float): Float {
        val u = x.coerceIn(0f,1f) * values.lastIndex
        val i = u.toInt().coerceAtMost(values.lastIndex-1)
        val t = u-i
        val b = values[i]
        val c = values[i+1]
        val a = if (i == 0) 2*b-c else values[i-1]
        val d = if (i+2 < values.size) values[i+2] else 2*c-b
        return b + .5f*t*(c-a+t*(2*a-5*b+4*c-d+t*(3*(b-c)+d-a)))
    }

    private fun light(canvas: Canvas, brush: Paint, x: Int, y: Int, w: Int, h: Int, k: Float, deep: Boolean = false) {
        fun rgb(f: Float) = Color.rgb(((if (deep) 208 else 255)*k*f).roundToInt(),
            ((if (deep) 8 else 33)*k*f).roundToInt(),0)
        canvas.save()
        canvas.translate(x.toFloat(), y.toFloat())
        canvas.scale(w.toFloat(),h.toFloat())
        brush.shader = RadialGradient(0f,0f,1f,intArrayOf(rgb(1f),rgb(.39f),Color.BLACK),
            floatArrayOf(0f,.52f,1f), Shader.TileMode.CLAMP)
        canvas.drawRect(-1f,-1f,1f,1f,brush)
        canvas.restore()
    }

    // Short one-dimensional falloff tables. Integrate across the pixel footprint
    // at the thin bright edge to avoid stairs on both the 320 and 1280 fields.
    private const val CENTER = 528*4
    private class Profile {
        val body = FloatArray(CENTER*2+1)
        val tail = FloatArray(body.size)
        val spec = FloatArray(body.size)
        init {
            for (i in body.indices) {
                val d = (i-CENTER)*.25
                val q = abs(d)
                val fade = ((520-q)/108).coerceIn(0.0,1.0)
                val rim = exp(-q/1.05)
                val haze = .12*exp(-q/73)+.15*exp(-q/22)+.09*exp(-q/6)
                val silk = if (d>0) .29*exp(-q/123)+.35*exp(-q/55)+.25*exp(-q/15) else 0.0
                body[i] = ((haze+silk+rim*.39)*fade).toFloat()
                tail[i] = if (d>0) (.10*exp(-q/99)*fade).toFloat() else 0f
                spec[i] = ((.33*exp(-q/2.1)+.60*rim)*.78).toFloat()
            }
        }
    }
    private val profile by lazy { Profile() }
    private var field = WeakReference<Bitmap>(null)
    private var small = WeakReference<Bitmap>(null)
    @Synchronized fun texture(width: Int): Bitmap {
        require(width == 1280 || width == 640 || width == 320)
        val cache = if (width == 320) small else field
        cache.get()?.let { if (!it.isRecycled && it.width == width) return it }
        val output = Bitmap.createBitmap(width,width*9/16, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(output)
            canvas.drawColor(Color.rgb(3,2,0))
            canvas.scale(width/1920f,width/1920f)
            val brush = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN) }
            light(canvas,brush,290,181,974,958,.071f)
            light(canvas,brush,1733,372,836,648,.22f,true)
            light(canvas,brush,1263,430,883,666,.09f)
            light(canvas,brush,318,722,878,357,.075f,true)
            light(canvas,brush,1374,403,491,477,.42f)
            light(canvas,brush,1474,489,329,398,.42f)
            light(canvas,brush,781,573,362,343,.135f)
            light(canvas,brush,1064,1062,1078,253,.093f)
            ribbons(output)
            if (width == 320) small = WeakReference(output) else field = WeakReference(output)
            return output
        } catch (error: Throwable) {
            output.recycle()
            throw error
        }
    }

    // A 16-column strip costs at most 45 KiB at 720p, while reducing the 1280
    // field from 2560 JNI calls to 160. Keep x/k/y order for deterministic noise.
    internal fun ribbons(bitmap: Bitmap, strip: Int = 16) {
        require(strip in 1..16)
        val w = bitmap.width
        val h = bitmap.height
        val scale = 1920f/w
        val levels = FloatArray(h)
        val fade = FloatArray(h)
        for (y in 0 until h) {
            val height = (y+.5f)*scale
            levels[y] = height
            fade[y] = ((980-height)/104).coerceIn(0f,1f)*(height/82).coerceIn(0f,1f)
        }
        val pixels = IntArray(h * strip)
        val body = profile.body
        val tail = profile.tail
        val spec = profile.spec
        val sub = FloatArray(4)
        var seed = 0x5129736d
        for (start in 0 until w step strip) {
            val count = minOf(strip, w - start)
            bitmap.getPixels(pixels, 0, strip, start, 0, count, h)
            for (column in 0 until count) {
                val x = start + column
                val t = ((x+.5f)*scale+85)/2090
                for (k in 0..2) {
                    val level = spline(paths[k],t)
                    val strength = spline(energy[k],t).coerceAtLeast(0f)
                    val mix = .33f+.33f*sin(8*t+2*k)
                    val r = 255-47*mix
                    val g = 33-25*mix
                    val base = .015f+.785f*strength
                    val gain = if (k==2) .38f else 1f
                    val sign = if (k==0) -1f else 1f
                    for (i in 0..3) sub[i] = spline(paths[k],t+(i-1.5f)*scale/8360)
                    val top = ((level-525)/scale).toInt().coerceAtLeast(0)
                    val bottom = ((level+525)/scale).toInt().coerceAtMost(h-1)
                    for (y in top..bottom) {
                        val d = sign*(levels[y]-level)
                        val f = fade[y]*gain
                        if (f == 0f) continue
                        var m: Float
                        var hot: Float
                        if (abs(d) < 12f) {
                            m = 0f
                            hot = 0f
                            for (i in 0..3) for (j in 0..3) {
                                val q = (CENTER+.5f+sign*((levels[y]-sub[i])*4+(j-1.5f)*scale)).toInt()
                                m += body[q]*base+tail[q]
                                hot += spec[q]*strength
                            }
                            m *= f/16
                            hot *= f/16
                        } else {
                            val q = (CENTER+.5f+d*4).toInt()
                            m = (body[q]*base+tail[q])*f
                            hot = spec[q]*strength*f
                        }
                        val at = y * strip + column
                        val c = pixels[at]
                        val red = c ushr 16 and 255
                        val green = c ushr 8 and 255
                        seed = seed xor (seed shl 13)
                        seed = seed xor (seed ushr 17)
                        seed = seed xor (seed shl 5)
                        val noise = ((seed ushr 16)-32768)/131072f
                        val rr = red+((r*m+hot*255)*(255-red)/255+.5f+noise).toInt()
                        val gg = green+((g*m+hot*225)*(255-green)/255+.5f+noise*.45f).toInt()
                        pixels[at] = Color.rgb(rr.coerceAtMost(255),gg.coerceAtMost(255),0)
                    }
                }
            }
            bitmap.setPixels(pixels, 0, strip, start, 0, count, h)
        }
    }
}
