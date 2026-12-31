package app.orchard.tv.system

import android.content.Context
import android.graphics.*
import app.orchard.tv.R
import kotlin.math.*

/** The original cinema pair. Mesh coordinates use the 1536 x 1024 source sheet, independent
 * of the decode size. Eyes use the same projected facial plane as the head. */
internal class DuoScene(context: Context, sample: Int = 1) {
    companion object {
        fun center(clock: Int, edge: Float = 0f, size: Float = 1f): Float {
            val base=when(clock) { 1 -> 431f; 2 -> 1203f; 3 -> 820f; else -> 1005f }
            if (edge <= 0f) return base
            return max(base,edge+28f+380f*size).coerceAtMost(1410f-380f*size)
        }
        fun table(dock: Float) = (dock-115f).coerceIn(222f,550f)
        fun scale(clock: Int, dock: Float, edge: Float = 0f): Float {
            val ceiling = if (clock==3) 142f else 104f
            return minOf(if (clock==2) .56f else 1f,(table(dock)-ceiling)/393f,(1382f-edge)/760f).coerceAtLeast(.2f)
        }
        private fun smooth(value: Float) = value.coerceIn(0f,1f).let { it*it*(3f-2f*it) }
        private fun bulge(x: Float,y: Float): Float {
            val r=(1f-.56f*(x*x+y*y)).coerceAtLeast(0f)
            return r*sqrt(r)
        }
        private fun load(context: Context, res: Int, sample: Int): Bitmap =
            checkNotNull(BitmapFactory.decodeResource(context.resources,res,BitmapFactory.Options().apply {
                inScaled=false; inSampleSize=sample
            }))
    }
    private val kitten = Pet(false,load(context,R.drawable.duo_cat,sample),load(context,R.drawable.duo_cat_paws,sample))
    private val puppy = Pet(true,load(context,R.drawable.duo_pup,sample),load(context,R.drawable.duo_pup_paws,sample))
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var target = 720f
    private var since = -2000L
    private var first = true

    fun look(at: Float, now: Long, animate: Boolean) {
        if (!first && at == target && animate) return
        since=if (first || !animate) now-2000L else now
        target=at
        first=false
        kitten.start(); puppy.start()
    }
    fun delay(ms: Long): Long {
        if (ms-since<825L) return 33L
        // The settled pose is stationary. Wake just before the next blink.
        // Focus and weather can invalidate earlier without moving the heads.
        val cat = 3600L - ms%4270L
        val dog = 3600L - (ms+1350L)%5130L
        if (cat in -145L..175L || dog in -145L..175L) return 34L
        val next = minOf(if(cat<0) cat+4270L else cat, if(dog<0) dog+5130L else dog)
        return (next-158L).coerceAtLeast(34L)
    }
    // Draw the unchanging sky once during worker preparation. The actors and
    // weather remain native layers; small dithered gradients scale independently.
    private val skyLayer = Bitmap.createBitmap(384,216,Bitmap.Config.ARGB_8888).also {
        val c = Canvas(it)
        c.scale(384f/1440f,216f/810f)
        ink.shader=LinearGradient(0f,500f,1350f,20f,0xffe2f2fe.toInt(),0xff8dbbe4.toInt(),Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,1440f,810f,ink)
        ink.shader=RadialGradient(330f,430f,724f,0x8affffff.toInt(),0x00ffffff,Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,1440f,810f,ink)
        ink.shader=null
        it.setHasAlpha(false)
    }
    private val skyBounds=RectF(0f,0f,1440f,810f)
    fun background(c: Canvas) { ink.color=Color.WHITE; ink.shader=null; c.drawBitmap(skyLayer,null,skyBounds,ink) }

    // The table moves with the Dock. Prepare its vertical ramp and two soft
    // lights once, off the UI thread. Only their transforms change on a key.
    private val tabletop=Bitmap.createBitmap(4,592,Bitmap.Config.ARGB_8888).also {
        ink.shader=LinearGradient(0f,0f,0f,422f,
            intArrayOf(0xffeff7ff.toInt(),0xff8dbbe4.toInt(),0xff649dd6.toInt()),null,Shader.TileMode.CLAMP)
        Canvas(it).drawRect(0f,0f,4f,592f,ink)
        ink.shader=null
        it.setHasAlpha(false)
    }
    private val tableBounds=RectF(0f,0f,1440f,592f)
    private fun light(color: Int, side: Int) = Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888).also {
        val r=side*.5f
        ink.shader=RadialGradient(r,r,r,color,color and 0x00ffffff,Shader.TileMode.CLAMP)
        Canvas(it).drawRect(0f,0f,side.toFloat(),side.toFloat(),ink)
        ink.shader=null
    }
    private val reflection=light(0x50ffffff,112)
    private val glintBounds=RectF()
    private val shade=light(0x503c1e38,64)
    private val shadeBounds=RectF()
    private fun shadow(c: Canvas, x: Float, width: Float) {
        shadeBounds.set(x-width,493f,x+width,539f)
        c.drawBitmap(shade,null,shadeBounds,ink)
    }
    fun draw(c: Canvas, ms: Long, clock: Int, dock: Float, animate: Boolean, textEdge: Float = 0f) {
        val top = table(dock)
        val size = scale(clock,dock,textEdge)
        val mid = center(clock,textEdge,size)
        val age = if (animate) (ms-since).coerceIn(0L,1000L)*.001f else 1f
        kitten.pose(ms,age,target,mid,size,animate)
        puppy.pose(ms,age,target,mid,size,animate)
        c.save()
        c.translate(0f,top)
        ink.shader=null; ink.color=Color.WHITE
        c.drawBitmap(tabletop,null,tableBounds,ink)
        ink.color=0x8affffff.toInt()
        c.drawRect(0f,0f,1440f,3f,ink)
        ink.color=Color.WHITE
        c.save()
        c.clipRect(0f,0f,1440f,420f)
        glintBounds.set(kitten.follow-265f,-110f,kitten.follow+265f,420f)
        c.drawBitmap(reflection,null,glintBounds,ink)
        c.restore()
        c.translate(mid,0f); c.scale(size,size); c.translate(-1005f,-512f)
        shadow(c,1005f,334f); shadow(c,842f,153f); shadow(c,1141f,167f)
        ink.shader=null
        puppy.body.draw(c,ink); kitten.body.draw(c,ink)
        puppy.draw(c,ink); kitten.draw(c,ink)
        c.restore()
    }

    private class Pet(val dog: Boolean, fur: Bitmap, feet: Bitmap) {
        private val head = Mesh(fur,dog,false)
        val body = Mesh(feet,dog,true)
        private val eyes = if (dog) arrayOf(Eye(2,1014f,315f,30f,32f), Eye(3,1213f,304f,30f,32f))
            else arrayOf(Eye(0,340f,433f,36f,38f),Eye(1,542f,433f,34f,37f))
        var follow=720f
        private var aim=720f
        private var old=720f
        private var oldEye=720f
        private var gaze=0f
        private var blink=0f
        private var settledAt=Float.NaN
        private var settledCenter=Float.NaN
        private var nod=0f
        private var ear=0f
        private var oldNod=0f
        private var oldEar=0f
        fun start() {
            old=follow; oldEye=aim
            oldNod=nod; oldEar=ear
        }
        fun pose(ms: Long,age: Float,target: Float,mid: Float,size: Float,motion: Boolean) {
            val lead = ((age-if (dog) .106f else .045f)/if (dog) .70f else .57f).coerceIn(0f,1f)
            val faceCenter=mid+size*(if(dog)115f else -165f)
            val cycle=if(dog)(ms+1350L)%5130L else ms%4270L
            blink=if(motion)(1.20f-abs(cycle-3600L)*.009f).coerceIn(0f,1f) else 0f
            // Weather and blinks keep the same meshes and projected eye planes.
            if (lead==1f && settledAt==target && settledCenter==faceCenter) return
            val q=1f-lead
            val e=1f-(age/.16f).coerceIn(0f,1f)
            aim=target+(oldEye-target)*e*e*e
            follow=target+(old-target)*q*q*q*cos(lead*4.4f)
            val side=((follow-758f)/616f).coerceIn(-1f,1f)
            gaze=((aim-faceCenter)/688f).coerceIn(-1f,1f)
            settledAt=if(lead==1f) target else Float.NaN
            settledCenter=faceCenter
            val sweep=if(lead==1f) 0f else sin(PI.toFloat()*lead)
            nod=oldNod*q*q+sweep*sin(4.86947f*lead)
            ear=oldEar*q*q+sweep*sin(7.53f*lead)*(if(dog).18f else .21f)
            val yaw=if(dog) .208f*side-.006f else .248f*side-.079f
            val pitch=(if(dog).022f else .012f)+.11f*nod+.082f*(.6f-abs(follow-faceCenter)/870f)
            val tilt=(if(dog)-.225f+side*.205f else .118f+side*.225f)+.086f*nod
            body.projectPaws(yaw)
            head.projectHead(yaw,pitch,tilt,ear,nod*11,side,nod)
            for (eye in eyes) eye.project(head)
        }
        fun draw(c: Canvas, ink: Paint) {
            head.draw(c,ink)
            // Older hardware canvases do not clip paths. The source itself has finished eyes.
            if (!c.isHardwareAccelerated || android.os.Build.VERSION.SDK_INT >= 18)
                for (eye in eyes) eye.draw(c,gaze,blink)
        }
    }

    // Precompute facial volume, ear weights and shoulder falloff. Only the projected vertices
    // change; no bitmap is written or uploaded again when the viewer changes focus.
    private class Mesh(val bitmap: Bitmap, val dog: Boolean, val paws: Boolean) {
        private val nx=if(paws) 8 else 20
        private val ny=if(paws) 4 else 17
        private val width=if(dog)796f else 740f
        private val origin=if(dog)740f else 0f
        private val count=(nx+1)*(ny+1)
        private val points=FloatArray(count*2)
        private val base=FloatArray(count*5)
        private val scale=if(paws) { if(dog).55f else .51f } else if(dog).487f else .47f
        init {
            for(i in 0 until count) {
                val x=origin+(i%(nx+1))*width/nx-(if(paws){if(dog)1111f else 397f}else if(dog)1130f else 394f)
                val y=if(paws) (i/(nx+1))*333f/ny-273f else (i/(nx+1))*691f/ny-(if(dog)311f else 351f)
                val k=i*5
                base[k]=x; base[k+1]=y
                if(paws) {
                    base[k+3]=1f-smooth((y+249f)/167f)
                    points[2*i+1]=512f+y*scale
                    continue
                }
                val nose=if(dog)94f*bulge((x+10f)/109f,(y-95f)/94f) else 48f*bulge((x-49f)/109f,(y-146f)/94f)
                val tongue=if(dog)bulge((x+1f)/51f,(y-211f)/57f)*smooth((y-140f)/63f) else 0f
                base[k+2]=180f*bulge(x/338f,y/314f)+nose+33f*tongue
                base[k+3]=if(dog)smooth((abs(x)-145f)/139f)*smooth((y+204f)/397f)
                    else smooth((-y-45f)/180f)*smooth((abs(x)-35f)/154f)*(if(x>0)1f else -.42f)
                base[k+4]=tongue
            }
        }
        // The paws stay on the tabletop. A turn moves the shoulders horizontally only.
        fun projectPaws(yaw: Float) {
            val ox=if(dog)1132f else 845f
            val shift=yaw*45f
            for(i in 0 until count) {
                val k=i*5
                points[2*i]=ox+(base[k]+shift*base[k+3])*scale
            }
        }
        fun projectHead(yaw: Float,pitch: Float,roll: Float,ear: Float,tongue: Float,side: Float,nod: Float) {
            val cy=cos(yaw); val sy=sin(yaw); val cp=cos(pitch); val sp=sin(pitch)
            val cr=cos(roll); val sr=sin(roll)
            val ox=if(dog)1127f+18f*side else 844f+17f*side
            val oy=if(dog)285f+7f*nod else 330f+6f*nod
            for(i in 0 until count) {
                val k=i*5
                val u=base[k]; val v=base[k+1]
                val a=ear*base[k+3]
                val x=u+if(dog)a*186f else -a*(v+98f)
                val y=v+if(dog)a*61f*sign(u)+base[k+4]*tongue else a*(u-sign(u)*173f)
                val z=base[k+2]
                val dx=cy*x+sy*z
                val dy=cp*y+sp*(cy*z-sy*x)
                points[2*i]=ox+(dx*cr-dy*sr)*scale
                points[2*i+1]=oy+(dx*sr+dy*cr)*scale
            }
        }
        fun draw(c: Canvas, ink: Paint) = c.drawBitmapMesh(bitmap,nx,ny,points,0,null,0,ink)
        fun projectEye(x: Float,y: Float,out: FloatArray,offset: Int) {
            val a=(x-origin)*nx/width; val b=y*ny/691f
            val k=2*(a.toInt()+b.toInt()*(nx+1))
            val f=a-a.toInt(); val g=b-b.toInt()
            for(i in 0..1) {
                val t=k+i; val l=t+2*(nx+1)
                out[offset+i]=(points[t]*(1-f)+points[t+2]*f)*(1-g)+(points[l]*(1-f)+points[l+2]*f)*g
            }
        }
    }

    private class Eye(val number: Int,val x: Float,val y: Float,val rx: Float,val ry: Float) {
        val dog=number>1
        val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        val matrix=Matrix()
        val corners=floatArrayOf(x-48f,y-42f,x+48f,y-42f,x-48f,y+42f,x+48f,y+42f)
        val screen=FloatArray(8)
        val shape=Path().apply {
            when(number) {
                0 -> { moveTo(284f,432f); cubicTo(293f,400f,337f,384f,369f,409f); quadTo(397f,433f,391f,468f); quadTo(388f,473f,362f,471f); cubicTo(323f,471f,283f,463f,284f,432f) }
                1 -> { moveTo(496f,464f); cubicTo(490f,422f,526f,381f,566f,402f); quadTo(598f,414f,587f,446f); cubicTo(578f,466f,548f,472f,501f,470f) }
                2 -> { moveTo(980f,299f); cubicTo(995f,254f,1059f,273f,1052f,330f); cubicTo(1044f,362f,1004f,362f,986f,344f); quadTo(970f,328f,980f,299f) }
                else -> { moveTo(1176f,285f); cubicTo(1191f,249f,1241f,257f,1252f,296f); cubicTo(1266f,350f,1192f,363f,1176f,319f); quadTo(1171f,304f,1176f,285f) }
            }
            close()
        }
        val lid=Path()
        val white=RadialGradient(x,y,rx*1.6f,0xfffffaf9.toInt(),0xffcfb7af.toInt(),Shader.TileMode.CLAMP)
        val iris=LinearGradient(0f,-ry,0f,ry,if(dog)0xff28130d.toInt() else 0xff0a2640.toInt(),
            if(dog)0xffa75c22.toInt() else 0xff529fcc.toInt(),Shader.TileMode.CLAMP)
        fun project(mesh: Mesh) {
            for(i in 0..3) mesh.projectEye(corners[2*i],corners[2*i+1],screen,i*2)
            matrix.setPolyToPoly(corners,0,screen,0,4)
        }
        fun draw(c: Canvas,look: Float,blink: Float) {
            c.save(); c.concat(matrix); c.clipPath(shape)
            paint.shader=white; paint.alpha=255; c.drawRect(x-72,y-64,x+72,y+64,paint)
            c.save(); c.translate(x+rx*(.60f*look+(if(number%2==0).11f else -.11f)),y+ry*(.445f-.12f*abs(look)))
            paint.shader=iris; c.drawCircle(0f,0f,rx,paint)
            paint.shader=null; paint.color=if(dog)0xff170c0a.toInt() else 0xff0e111a.toInt()
            c.drawCircle(0f,ry*.05f,rx*.69f,paint)
            paint.color=Color.WHITE; c.drawCircle(rx*(.32f-.15f*look),-ry*.53f,rx*.13f,paint)
            paint.alpha=160; c.drawCircle(-rx*.28f,-ry*.16f,rx*.054f,paint); c.restore()
            if(blink>.002f) {
                val h=y-60f+blink*76f
                lid.reset(); lid.moveTo(x-76f,h-20f); lid.quadTo(x,h+22f,x+76f,h-20f)
                paint.style=Paint.Style.STROKE; paint.strokeWidth=7f
                paint.color=if(dog)0xff4b2616.toInt() else 0xff573c3b.toInt(); c.drawPath(lid,paint)
                lid.lineTo(x+76,y-74); lid.lineTo(x-76,y-74); lid.close()
                paint.style=Paint.Style.FILL; paint.color=if(dog)0xffe9a970.toInt() else 0xffefd6ce.toInt()
                c.drawPath(lid,paint); c.drawRect(x-76f,y+63f-blink*45f,x+76f,y+78f,paint)
            }
            c.restore()
        }
    }
}
