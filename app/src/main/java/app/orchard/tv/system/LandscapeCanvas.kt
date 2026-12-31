package app.orchard.tv.system

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Native, resolution-independent masters. Called only by wallpaper and thumbnail workers.
 * A single mutable target goes directly to the existing frost/shade pipeline. No source
 * texture, full-size intermediate layer, GPU readback or per-frame landscape rendering.
 */
internal class LandscapeCanvas(private val canvas: Canvas, private val clock: Int) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val path = Path()
    private val pine = Path().apply {
        val xy = intArrayOf(-2,1,-2,-12,-22,-9,-12,-27,-19,-24,-9,-43,-15,-41,-6,-62,-10,-61,
            0,-100,10,-61,6,-62,14,-42,9,-44,18,-25,12,-27,23,-9,2,-12,2,1)
        moveTo(-2f,1f)
        for (i in 2 until xy.size step 2) lineTo(xy[i].toFloat(),xy[i+1].toFloat())
        close()
    }
    // Same 32-bit sequence at every size. Desktop, phone and TV previews share geometry.
    private class Sequence(private var seed: Int) {
        operator fun invoke(): Double {
            seed = seed * 1664525 + 1013904223
            return (seed.toLong() and 0xffffffffL) / 4294967296.0
        }
    }
    private fun solid(rgb: Int, alpha: Double = 1.0): Paint {
        paint.shader = null
        paint.color = rgb or ((alpha * 255).roundToInt().coerceIn(0,255) shl 24)
        return paint
    }
    private fun gradient(y: Int, end: Int, vararg colors: Int, endX: Int = 0): Paint {
        paint.alpha = 255
        for (i in colors.indices) colors[i] = colors[i] or -0x1000000
        paint.shader = LinearGradient(0f,y.toFloat(),endX.toFloat(),end.toFloat(),colors,null,Shader.TileMode.CLAMP)
        return paint
    }
    private fun rect(x: Double, y: Double, w: Double, h: Double, brush: Paint) {
        canvas.drawRect(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat(),brush)
    }
    private fun dot(x: Double, y: Double, r: Double, brush: Paint) =
        canvas.drawCircle(x.toFloat(),y.toFloat(),r.toFloat(),brush)
    private fun sheen(x: Int, y: Int, w: Int, h: Int, rgb: Int, alpha: Double) {
        canvas.save()
        canvas.translate(x.toFloat(),y.toFloat())
        canvas.scale(w.toFloat(),h.toFloat())
        paint.alpha = 255
        paint.shader = RadialGradient(0f,0f,1f,intArrayOf(rgb or ((255*alpha).roundToInt() shl 24),
            rgb or ((255*alpha*.39).roundToInt() shl 24),rgb),floatArrayOf(0f,.52f,1f),Shader.TileMode.CLAMP)
        canvas.drawRect(-1f,-1f,1f,1f,paint)
        canvas.restore()
    }
    private fun begin(x: Double, y: Double) {
        path.rewind()
        path.moveTo(x.toFloat(),y.toFloat())
    }
    private fun fill(brush: Paint) {
        path.close()
        canvas.drawPath(path,brush)
    }
    private fun polygon(color: Int, vararg xy: Int) {
        begin(xy[0].toDouble(),xy[1].toDouble())
        for (i in 2 until xy.size step 2) path.lineTo(xy[i].toFloat(),xy[i+1].toFloat())
        fill(solid(color))
    }
    private fun star(x: Double, y: Double, size: Float) {
        canvas.save()
        canvas.translate(x.toFloat(),y.toFloat())
        canvas.scale(size,size)
        begin(0.0,-1.0)
        path.quadTo(.04f,-.06f,.9f,0f)
        path.quadTo(.04f,.06f,0f,1f)
        path.quadTo(-.04f,.06f,-.9f,0f)
        path.quadTo(-.04f,-.06f,0f,-1f)
        fill(solid(0xffffff))
        canvas.restore()
    }
    private fun stars(count: Int, limit: Int, seed: Int) {
        val r = Sequence(seed)
        repeat(count) { i ->
            val x = r()*1280
            val y = r()*limit
            dot(x,y,.4+r().pow(5)*1.45,solid(0xf1f7ff,.25+.65*r()))
            if (i%47 == 0) {
                sheen(x.roundToInt(),y.roundToInt(),19,19,0xd6ddff,.2)
                star(x,y,4.8f)
            }
        }
    }
    private fun clouds(seed: Int, limit: Int, color: Int) {
        val r = Sequence(seed)
        repeat(36) {
            val x = (r()*1450).toFloat()
            val y = (20+r()*limit).toFloat()
            val w = (50+320*r()).toFloat()
            val h = (1+10*r()).toFloat()
            path.rewind()
            path.moveTo(x-w,y-h)
            path.quadTo(x-w*.18f,y-h*1.4f,x+w,y+h*1.3f)
            path.quadTo(x+w*.25f,y+h*1.6f,x-w,y-h)
            fill(solid(color,.025+r()*.046))
        }
    }
    private fun birds(x: Int, y: Int, scale: Float, color: Int) {
        canvas.save()
        canvas.translate(x.toFloat(),y.toFloat())
        canvas.scale(scale,scale)
        val flock = floatArrayOf(0f,0f,1f,42f,-25f,.6f,72f,-11f,.46f,-45f,12f,.67f,-17f,31f,.44f)
        begin(-17.0,-7.0)
        path.quadTo(-7f,-9f,0f,-2f)
        path.quadTo(6f,-10f,17f,-9f)
        path.quadTo(7f,-7f,0f,2f)
        path.quadTo(-7f,-6f,-17f,-7f)
        for (i in flock.indices step 3) {
            canvas.save()
            canvas.translate(flock[i],flock[i+1])
            canvas.scale(flock[i+2],flock[i+2])
            canvas.drawPath(path,solid(color,.78))
            canvas.restore()
        }
        canvas.restore()
    }
    private fun peaks(band: Int, y: Int, amp: Int, brush: Paint, base: Int, slope: Int) {
        val r = Sequence(371+band)
        var noise = r()*8
        begin(-2.0,base.toDouble())
        for (x in -2..1283 step 2) {
            noise = .81*noise+r()*2-1
            val z = x+band*1.8*192
            val h = .36*sin(z*.009)+.26*sin(z*.022)+.115*sin(z*.063)+.041*cos(z*.15)+.02*noise+.43*sin(z*.004)
            path.lineTo(x.toFloat(),(y+amp*h+slope*(x-640)/640.0).toFloat())
        }
        path.lineTo(1283f,base.toFloat())
        fill(brush)
    }
    private fun shade() {
        val a = .46
        paint.alpha = 255
        paint.shader = LinearGradient(0f,110f,740f,170f,intArrayOf(0x080d23 or ((a*255).roundToInt() shl 24),
            0x0c1126 or ((a*255*.67).roundToInt() shl 24),0x081325),null,Shader.TileMode.CLAMP)
        canvas.drawRect(0f,0f,1280f,720f,paint)
        paint.shader = LinearGradient(0f,430f,0f,720f,0x020421,0xa804081b.toInt(),Shader.TileMode.CLAMP)
        canvas.drawRect(0f,430f,1280f,720f,paint)
    }
    private fun fir(x: Double, y: Double, height: Double, color: Int) {
        canvas.save()
        canvas.translate(x.toFloat(),y.toFloat())
        val scale = (height*.01).toFloat()
        canvas.scale(scale,scale)
        canvas.drawPath(pine,solid(color))
        canvas.restore()
    }
    // Keep the lighthouse and keeper's house on one shelf. The coastline has
    // up to three units of jitter, so overlap the buildings by four units.
    private val lighthouseX = 1045.0
    private val shelfY = eastRidge(lighthouseX)
    private fun eastRidge(x: Double) =
        477-(x-704)*.26+cos(x*.014)*22+sin(x*.09)*2-25*exp(-(x-1042)*(x-1042)/5000)

    private fun coast(x: Double, east: Boolean): Double {
        if (!east) return 304+164*x/610+sin(x*.024)*14+cos(x*.08)*3
        if (x >= lighthouseX || x <= lighthouseX - 104) return eastRidge(x)
        if (x >= lighthouseX - 66) return shelfY
        val t = (x - (lighthouseX - 104)) / 38
        return shelfY + (eastRidge(x) - shelfY) * (1 - t*t*(3 - 2*t))
    }

    private fun sea(k: Int, c: IntArray) {
        val night = k == Landscapes.NIGHT
        val snow = k == Landscapes.SNOW
        val r = Sequence(356)
        val xSun = Landscapes.sunX(k,clock)
        val ySun = Landscapes.sunY(k,clock)
        canvas.drawRect(0f,0f,1280f,411f,gradient(0,411,c[0],c[1],c[2],c[3]))
        if (night) stars(90,245,4441)
        sheen(xSun,ySun,530,345,if (night) 0x61aff6 else if (snow) 0xf1f2fa else 0xffa249,.68)
        sheen(xSun,ySun,215,199,if (night) 0x7fcbff else 0xffe393,.66)
        val sun = xSun.toDouble()
        if (night) {
            dot(sun,ySun.toDouble(),41.0,solid(0xb7dbfb))
            dot(sun-13,ySun-10.0,38.0,solid(0x608cb4))
        } else {
            dot(sun,ySun.toDouble(),if (k==1) 72.0 else 55.0,gradient(ySun-60,ySun+70,0xfffef6,if (snow) 0xd6eaf8 else 0xffe392))
        }
        clouds(204,310,if (snow) 0xffffff else if (night) 0x082139 else 0xfff4d2)
        if (!night && !snow) birds(if (clock == 2) 226 else xSun-112,245,.68f,0x26122e)
        peaks(1,332,67,gradient(256,420,c[4],c[3]),422,8)
        peaks(8,351,46,gradient(306,438,c[5],c[4]),420,11)
        sheen(xSun,365,420,112,if (night) 0xaacff0 else 0xffb059,.5)
        peaks(4,394,29,gradient(359,422,c[5],c[4]),422,16)
        canvas.drawRect(0f,411f,1280f,720f,gradient(411,720,c[8],c[9],c[10]))
        sheen(xSun,438,190,224,if (night) 0x63aaec else if (snow) 0xe9f6ff else 0xffc966,.65)
        repeat(1280) {
            val x = r()*1280
            val y = 411+r().pow(1.5)*309
            val brush = if (r()>.53) solid(0xfff8dd,54/255.0) else solid(0x1b1946,40/255.0)
            rect(x,y,(4+76*r())*(.36+(y-411)/245),.4+1.1*r(),brush)
        }
        repeat(258) {
            val t = r().pow(1.6)
            val x = sun+(r()+r()-1)*(38+170*t)
            val brush = solid(if (night) 0xc0e0ff else 0xfff7b9,(.16+.72*r())*(1-t*.86))
            rect(x-r()*22,411+230*t,2+40*r(),1+r()*2.1,brush)
        }
        repeat(2) { side ->
            val east = side == 1
            val start = if (east) 718 else 0
            val end = if (east) 1285 else 606
            // Both headlands taper into the water. Start at the tip of the
            // eastern cape so the closing edge cannot cut vertically across it.
            val tip = if (east) start else end
            val water = if (east) 479f else 476f
            begin(start.toDouble(),if (east) water.toDouble() else coast(0.0,false))
            for (x in start until end step 3) {
                val t = (kotlin.math.abs(x-tip)/106.0).coerceAtMost(1.0)
                val ridge = coast(x.toDouble(),east)+r()*3
                path.lineTo(x.toFloat(),(water+(ridge-water)*t*(2-t)).toFloat())
            }
            // A broken reflection line recedes into the distance towards the tips.
            for (x in end downTo start step 3) {
                val t = kotlin.math.abs(x-tip)/600.0
                val bank = water + (if (east) 45 else 56)*t*t +
                    (sin(x*.029)*4.2 + sin(x*.105)*1.7 + cos(x*.67)*1.1)*minOf(t*6,1.0)
                path.lineTo(x.toFloat(),bank.toFloat())
            }
            fill(gradient(290,499,c[6],c[7]))
            var x = start.toDouble()
            while (x < end) {
                val u = if (east) (x-718)/568 else 1-x/end
                if (!east || x <= 983 || x >= 1110) {
                    val height = (.33+.9*r())*(7+u*u*102)
                    if (kotlin.math.abs(x-tip) > 106) fir(x,coast(x,east)+4,height,c[6])
                }
                x += 2+r()*4
            }
            if (snow) for (i in start until end step 7) if (kotlin.math.abs(i-tip) > 106) rect(i.toDouble(),coast(i.toDouble(),east),11.0,3.0,solid(0xb5c6e0))
        }
        canvas.save()
        canvas.translate(lighthouseX.toFloat(),shelfY.toFloat()+4)
        polygon(if (night) 0x7896ae else 0xffe4bf,-16,0,-9,-75,10,-75,18,0)
        polygon(c[6],-3,0,-1,-75,11,-75,18,0)
        canvas.drawRect(-13f,-45f,14f,-31f,solid(0xaa4835))
        canvas.drawRect(-17f,-78f,18f,-73f,solid(c[7]))
        canvas.drawRect(-9f,-97f,10f,-78f,solid(c[7]))
        canvas.drawRect(-7f,-95f,8f,-79f,solid(0xffeaba))
        canvas.drawRect(-1f,-113f,1f,-97f,solid(c[7]))
        polygon(0x682d31,-15,-96,0,-107,15,-96)
        canvas.drawRect(-58f,-18f,-16f,2f,solid(c[7]))
        canvas.drawRect(-49f,-14f,-41f,-6f,solid(0xffbd74))
        polygon(0x773032,-64,-17,-52,-29,-24,-29,-12,-17)
        if (night || k == 1) {
            paint.shader = LinearGradient(0f,0f,-403f,0f,0x79fff5ca,0x00fff5ca,Shader.TileMode.CLAMP)
            begin(0.0,-90.0)
            path.lineTo(-460f,-138f)
            path.lineTo(-450f,0f)
            path.lineTo(0f,-84f)
            fill(paint)
            sheen(0,-87,65,56,0xffb541,.9)
            star(0.0,-87.0,12f)
        }
        canvas.restore()
        repeat(40) {
            val x = 824+r()*375
            val edge = coast(x,true)
            dot(x,edge+(480-edge)*(.46+r()*.4),1+1.5*r(),if (night || k==1) solid(0xffcb76) else solid(0x8699b3,.47))
        }
        begin(0.0,457.0)
        path.quadTo(186f,506f,239f,553f)
        path.quadTo(292f,600f,640f,680f)
        path.lineTo(640f,720f)
        path.lineTo(0f,720f)
        fill(solid(c[7]))
        begin(1280.0,446.0)
        path.quadTo(1098f,491f,1024f,598f)
        path.quadTo(950f,705f,530f,695f)
        path.lineTo(530f,720f)
        path.lineTo(1280f,720f)
        fill(solid(c[7]))
        repeat(58) {
            val x = r()*157
            fir(x,545.0,234*(1-x/194)*(.5+.55*r()),c[7])
        }
    }

    private fun draw(scene: Int) {
        val scale = maxOf(canvas.width/1280f,canvas.height/720f)
        canvas.translate((canvas.width-1280*scale)*.5f,(canvas.height-720*scale)*.5f)
        canvas.scale(scale,scale)
        sea(scene,colors[scene])
        shade()
        // One feathered tint per bake. Leave the Dock and the artwork outside the
        // reading zones untouched. No additional view, bitmap, blur or per-frame work.
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f,0f,0f,if (clock == 3) 211f else 192f,
            intArrayOf(0x8c020a1c.toInt(),0x70020a1c,0x00020a1c),floatArrayOf(0f,.55f,1f),Shader.TileMode.CLAMP)
        paint.alpha = 255
        canvas.drawRect(0f,0f,1280f,216f,paint)
        if (clock != 3) {
            canvas.save()
            canvas.translate(if (clock == 2) 640f else 235f,201f)
            canvas.scale(if (clock == 2) 520f else 640f,402f)
            paint.shader = RadialGradient(0f,0f,1f,intArrayOf(0xb0030b1d.toInt(),0x99030b1d.toInt(),0x00030b1d),
                floatArrayOf(0f,.55f,1f),Shader.TileMode.CLAMP)
            canvas.drawRect(-1f,-1f,1f,1f,paint)
            canvas.restore()
        }
    }

    companion object {
        /** Each render owns its canvas. The existing wallpaper caches own the result. */
        fun render(scene: Int, width: Int, height: Int, clock: Int): Bitmap {
            val output = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
            try {
                val surface = Canvas(output)
                if (clock == 1) surface.scale(-1f, 1f, width * .5f, height * .5f)
                LandscapeCanvas(surface,if (clock == 1) 0 else clock).draw(scene)
                return output
            } catch (failure: Throwable) {
                output.recycle()
                throw failure
            }
        }

        private val colors = arrayOf(
            intArrayOf(0x203873,0x5a94bc,0xedada2,0xffe0ac,0x526da0,0x284879,0x102e51,0x0c1b36,0xe4ac98,0x4176a5,0x192d53),
            intArrayOf(0x292458,0x934875,0xf48462,0xffcb82,0x93456a,0x512955,0x281e48,0x120f2b,0xff935b,0x9a4067,0x201c49),
            intArrayOf(0x070f20,0x102947,0x34618c,0x87aecf,0x33516b,0x182f51,0x0a1c32,0x051326,0x456789,0x163453,0x071526),
            intArrayOf(0x455982,0x7499bf,0xabcde2,0xf6efde,0x8ea2c3,0x537698,0x2c4869,0x0f2542,0xbed4df,0x698daf,0x2c4c6a),
            intArrayOf(0x064877,0x2887bb,0x71c6de,0xfff0c9,0x437ea0,0x255979,0x133e5f,0x0c283f,0x55b8c2,0x0f748e,0x092743),
        )
    }
}
