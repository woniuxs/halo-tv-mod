package app.orchard.tv.wallpaper

import android.content.Context
import app.orchard.tv.R
import android.graphics.*
import android.view.KeyEvent
import android.view.View
import android.view.MotionEvent

/** One focus stop. Only a confirmed choice can invalidate a full wallpaper. */
internal class FamilyStrip(context:Context):View(context) {
    companion object {
        fun wrap(i:Int,count:Int)=((i%count)+count)%count
        fun step(i:Int,d:Int,count:Int)=if(count>0)wrap(i+d,count) else 0
        fun size(bottom:Int,compact:Boolean):Pair<Int,Int>{
            val h=if(compact || bottom<283) 51 else 76
            return (h*4+18) to h
        }
    }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val box=RectF()
    private val transform=Matrix()
    private var photos=emptyList<BitmapShader?>()
    private var images=emptyList<Bitmap?>()
    @Volatile private var choice = 0
    private var cursor=0
    private var armed=-1
    private var album = ""
    private var requested = ""
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (album != requested) bind(requested)
    }
    @Volatile private var generation = 0
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    override fun onDetachedFromWindow() {
        generation++
        armed = -1
        if (photos.isEmpty()) album = ""
        super.onDetachedFromWindow()
    }
    var browsing=false
        set(v){if(v!=field){field=v;armed=-1;invalidate()}}
    var changed:()->Unit={}
    fun bind(id:String){
        requested = id
        if(album==id)return
        val ticket = ++generation
        armed = -1
        album=id;photos=emptyList();images=emptyList();invalidate()
        if(id.isEmpty())return
        val app=context.applicationContext
        FamilyAlbum.jobs.execute {
            if (ticket != generation) return@execute
            val frames = ArrayList<Bitmap?>()
            for (item in FamilyAlbum.saved(app)) {
                if (ticket != generation) break
                frames.add(runCatching { FamilyAlbum.thumb(item.file) }.getOrNull())
            }
            main.post {
                if (ticket != generation || album != id || id != FamilyAlbum.revision(app) || frames.size !in 3..10) {
                    frames.forEach { it?.recycle() }
                } else {
                    images=frames
                    photos=frames.map { it?.let { b->BitmapShader(b,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP) } }
                    cursor=FamilyAlbum.slide(app).coerceIn(frames.indices)
                    invalidate()
                }
            }
        }
    }
    fun move(d:Int){cursor=step(cursor,d,photos.size);invalidate()}
    private fun applyImage(){
        val ticket = ++choice
        val index = cursor
        if (images.getOrNull(index) == null || Wallpapers.selectedId != FamilyAlbum.ID ||
            FamilyAlbum.slide(context) == index) return
        val version = generation
        val requestedAlbum = album
        val layout = Wallpapers.familyLayout()
        val app = context.applicationContext
        fun active() = ticket == choice && version == generation
        FamilyAlbum.jobs.execute {
            if (!active()) return@execute
            val ready = FamilyAlbum.prepareSlide(app, requestedAlbum, index, layout, ::active)
            main.post {
                if (!active() || Wallpapers.selectedId != FamilyAlbum.ID || layout != Wallpapers.familyLayout() ||
                    requestedAlbum != FamilyAlbum.revision(app)) return@post
                if (ready && FamilyAlbum.selectSlide(app, requestedAlbum, index, layout)) changed()
                else {
                    cursor = FamilyAlbum.slide(app)
                    android.widget.Toast.makeText(app, R.string.family_failed, android.widget.Toast.LENGTH_SHORT).show()
                }
                invalidate()
            }
        }
    }
    fun handle(e:KeyEvent):Boolean{
        when(e.keyCode){
            KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_DPAD_RIGHT->{
                if(e.action==KeyEvent.ACTION_DOWN){armed=-1;move(if(e.keyCode==KeyEvent.KEYCODE_DPAD_LEFT)-1 else 1)}
            }
            KeyEvent.KEYCODE_ENTER,KeyEvent.KEYCODE_NUMPAD_ENTER,KeyEvent.KEYCODE_DPAD_CENTER->{
                if(e.action==KeyEvent.ACTION_DOWN && e.repeatCount==0)armed=e.keyCode
                if(e.action==KeyEvent.ACTION_UP){
                    if(armed==e.keyCode && !e.isCanceled)applyImage()
                    armed=-1
                }
            }
            else->return false
        }
        return true
    }
    override fun onTouchEvent(e:MotionEvent):Boolean{
        if(e.actionMasked==MotionEvent.ACTION_UP && width>0){
            move((3*e.x/width).toInt().coerceIn(0,2)-1)
            applyImage()
        }
        return true
    }
    override fun onDraw(c:Canvas){
        if(photos.size<3)return
        val cell=width/3f
        val u=height/72f
        for(j in 0..2){
            val idx=wrap(cursor+j-1,photos.size)
            val lit=j==1 && browsing
            val pad=if(lit)3*u else 7*u
            box.set(cell*j+pad,pad,cell*(j+1)-pad,height-pad)
            val bitmap=images[idx]
            val shader=photos[idx]
            if(bitmap!=null && shader!=null){
                val s=maxOf(box.width()/bitmap.width,box.height()/bitmap.height)
                transform.setScale(s,s)
                transform.postTranslate(box.centerX()-bitmap.width*s/2,box.centerY()-bitmap.height*s/2)
                shader.setLocalMatrix(transform)
            }
            paint.style=Paint.Style.FILL
            paint.color=if(shader==null)0xff546170.toInt() else Color.WHITE
            paint.shader=shader
            c.drawRoundRect(box,10*u,10*u,paint)
            paint.shader=null;paint.style=Paint.Style.STROKE
            paint.strokeWidth=if(lit)6*u else 2*u
            paint.color=if(lit)0xff0a77ef.toInt() else 0x55ffffff
            c.drawRoundRect(box,10*u,10*u,paint)
            paint.strokeWidth=if(lit)3.6f*u else 1.4f*u
            paint.color=if(lit)Color.WHITE else 0xc0ffffff.toInt()
            c.drawRoundRect(box,10*u,10*u,paint)
        }
    }
}
