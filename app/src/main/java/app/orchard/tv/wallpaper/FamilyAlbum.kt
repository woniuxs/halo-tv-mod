package app.orchard.tv.wallpaper

import android.content.Context
import android.graphics.*
import app.orchard.tv.settings.DockSize
import java.io.File
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

internal object FamilyAlbum {
    // Older albums keep their template and source copies until the user applies a new one.
    const val PANORAMA=4
    const val TRIPTYCH=5
    const val JOURNAL=6
    const val ID = "family:album"
    val jobs = ThreadPoolExecutor(0, 1, 15L, TimeUnit.SECONDS, LinkedBlockingQueue<Runnable>())
    data class Crop(val file:File, val x:Float=.5f, val y:Float=.5f, val source:String="")
    data class Layout(val position:Int,val bottom:Int,val low:Boolean,val large:Boolean,val weather:Boolean=true,val clock:Int=1,val island:Boolean=false) {
        val key get() = "v5-a-$position-$bottom-$low-$large-$weather-$clock-$island"
    }
    fun layout(c:Context,pos:Int,cols:Int,shape:Int,size:Int,one:Boolean,plate:Boolean,names:Boolean,peek:Boolean,large:Boolean,magic:Boolean,weather:Boolean,clock:Int,island:Boolean=false):Layout {
        val ht=DockSize.tileHeight(DockSize.tileWidth(960f,cols,size,shape),shape)
        val shelf=DockSize.Shelf(540f,ht,size,one,plate && names,peek,plate,large)
        val y=(shelf.top-shelf.lift-(if(magic) 72f else 20f)).toInt().coerceIn(136,401)
        val heap=Runtime.getRuntime().maxMemory()
        val manager=c.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val low=heap<=96L*1024*1024 || manager.memoryClass<=96 ||
            (android.os.Build.VERSION.SDK_INT>=19 && manager.isLowRamDevice)
        return Layout(pos,y,low,large,weather,clock,island)
    }
    private fun root(c:Context)=File(c.filesDir,"family-album")
    // A clear switches the upload destination immediately. Only the old directory
    // is owned by the delayed cleanup, even if more photos arrive before it runs.
    private val uuid = Regex("[a-f0-9-]{36}")
    private fun inbox(c: Context): File {
        val id = pointer(c).getString("inbox_id", null)?.takeIf { uuid.matches(it) }
        return File(root(c), if (id == null) "inbox" else "inbox-$id")
    }
    private fun pointer(c:Context)=c.getSharedPreferences("family_album",Context.MODE_PRIVATE)
    private fun current(c:Context)=pointer(c).getString("active",null)?.takeIf { uuid.matches(it) }?.let{File(root(c),it)}
    fun revision(c:Context)=pointer(c).getString("active","").orEmpty()
    // The active directory is immutable. Validate once per pointer change rather than stat
    // the layout on every focus movement. A failed read never destroys the previous album.
    @Volatile private var validDir: File? = null
    fun exists(c:Context): Boolean {
        val dir = current(c) ?: return false
        if (dir == validDir) return true
        if (!dir.isDirectory || File(dir, "layout.json").length() <= 0) return false
        validDir = dir
        return true
    }
    fun style(c:Context)=pointer(c).getInt("style",PANORAMA).coerceIn(0,JOURNAL)
    fun slide(c:Context)=pointer(c).getInt("slide",0).coerceIn(0,9)
    fun cacheToken(c:Context)=revision(c)+"-"+style(c)+"-"+slide(c)
    fun panorama(c:Context)=exists(c) && style(c)==PANORAMA
    /** Build the exact requested slide on the album worker. No pointer changes on failure. */
    @Synchronized internal fun prepareSlide(c: Context, album: String, index: Int, layout: Layout,
                                            active: () -> Boolean): Boolean {
        val dir = current(c) ?: return false
        if (dir.name != album || !panorama(c) || !active()) return false
        return runCatching {
            val photos = read(dir)
            check(index in photos.indices && photos[index].file.isFile)
            val target = File(dir, outputName(layout, index))
            if (!validImage(target)) generate(dir, PANORAMA, layout, index, active, keepPrevious = true)
            active() && validImage(target)
        }.getOrDefault(false)
    }

    fun selectSlide(c:Context,album:String,index:Int,layout:Layout? = null):Boolean {
        if(!panorama(c) || revision(c)!=album || index !in 0..9 || index==slide(c)) return false
        val dir = current(c) ?: return false
        val target = File(dir, outputName(layout ?: Wallpapers.familyLayout(),index))
        if (target.length() <= 0L) return false
        pointer(c).edit().putInt("slide",index).apply()
        checkpoint(c, dir, index) { synchronized(this) { prune(dir, target.name) } }
        Wallpapers.familyChanged()
        Wallpapers.select(ID)
        return true
    }
    fun personal(c:Context,f:File) = f.parentFile==inbox(c)
    // Match a saved crop to a still-present source without decoding either photo.
    // Never resolve the label as a path. A removed or replaced source keeps its private copy.
    private fun label(f: File) = "${f.parentFile?.name}/${f.name}:${f.length()}:${f.lastModified()}"
    fun available(c:Context, saved:List<Crop> = emptyList()):List<File> {
        val original = saved.mapTo(HashSet()) { it.source }
        return (inbox(c).listFiles()?.filter{it.extension=="jpg"}?.sortedByDescending { it.lastModified() }.orEmpty() +
        File(c.filesDir,"photos").listFiles()?.filter{it.extension=="jpg" && it.name!="bingrotation.jpg"}?.sortedByDescending{it.lastModified()}.orEmpty()).filterNot { label(it) in original }
    }
    private fun decode(file:File,edge:Int):Bitmap? {
        val opt=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeFile(file.path,opt)
        if(opt.outWidth<=0 || opt.outHeight<=0 || maxOf(opt.outWidth,opt.outHeight)>32768)return null
        opt.inJustDecodeBounds=false
        // Avoid a second half-size step for images already close to the requested size.
        val n=maxOf(opt.outWidth,opt.outHeight)
        var step=1
        while(n.toLong()>step.toLong()*edge*3/2 ||
            opt.outWidth.toLong()*opt.outHeight > 4000000L*step*step) step*=2
        opt.inSampleSize=step
        if(n/step>edge){
            opt.inScaled=true
            opt.inDensity=n/step
            opt.inTargetDensity=edge
        }
        opt.inPreferredConfig=Bitmap.Config.ARGB_8888
        val b=BitmapFactory.decodeFile(file.path,opt)?:return null
        return try { Images.upright(b,Images.exifOrientation(file)) } catch(t:Throwable){ b.recycle();throw t }
    }
    fun thumb(file:File)=decode(file,180)
    private fun write(bitmap:Bitmap,target:File) {
        val tmp=File(target.parentFile,"."+target.name+".part")
        try {
            tmp.outputStream().buffered().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,96,it)) }
            check(tmp.renameTo(target))
        }finally{tmp.delete()}
    }
    // NanoHTTPD can append the multipart file ordinal to the field name.
    // Only use the server temporary paths, never a client-supplied filename.
    private val photoField = Regex("photo[0-9][0-9]?")
    fun uploads(parts: Map<String,String>): List<File> = parts.entries
        .filter { photoField.matches(it.key) }
        .sortedBy { it.key[5] }
        .map { File(it.value) }

    @Synchronized fun receive(c:Context,files:List<File>):Int {
        if(files.size !in 1..10)return 0
        val dir=inbox(c);dir.mkdirs()
        // Interrupted encodes are never photos and must not occupy an upload slot.
        val entries = dir.listFiles().orEmpty()
        entries.filter { it.name.endsWith(".jpg.part") }.forEach { it.delete() }
        val left = (10 - entries.count { it.extension == "jpg" }).coerceAtLeast(0)
        var added=0
        for(f in files.take(left)){
            if(f.length() !in 1..25165824L)continue
            try{
                val b=decode(f,1920)?:continue
                try{write(b,File(dir,UUID.randomUUID().toString()+".jpg"));added++}finally{b.recycle()}
            }catch(_:Exception){}catch(_:OutOfMemoryError){break}
        }
        return added
    }
    private fun read(dir:File):List<Crop>{
        val a=JSONArray(File(dir,"layout.json").readText())
        require(a.length() in 3..10)
        return List(a.length()){i->
            val v=a.getJSONObject(i)
            Crop(File(dir,"$i.jpg"),v.getDouble("x").toFloat(),v.getDouble("y").toFloat(), v.optString("source"))
        }
    }
    fun saved(c:Context)=current(c)?.let{runCatching{read(it)}.getOrNull()}.orEmpty()
    @Synchronized fun prepare(c:Context,list:List<Crop>,style:Int,layout:Layout,active:()->Boolean):File{
        require(list.size in 3..10 && style in 0..JOURNAL)
        val dir=File(root(c),UUID.randomUUID().toString());check(dir.mkdirs())
        try {
            val a=JSONArray()
            list.forEachIndexed{i,v->
                check(active())
                val dest=File(dir,"$i.jpg")
                if(v.file.parentFile==current(c)||personal(c,v.file)) v.file.copyTo(dest)
                else {
                    val b=checkNotNull(decode(v.file,1920))
                    try{write(b,dest)}finally{b.recycle()}
                }
                a.put(JSONObject().put("x",v.x.toDouble()).put("y",v.y.toDouble())
                    .put("source", v.source.ifEmpty { label(v.file) }))
            }
            File(dir,"layout.json").writeText(a.toString())
            generate(dir,style,layout,0,active)
            check(validImage(File(dir,outputName(layout,0))) && read(dir).all { it.file.length() > 0L })
            check(active())
            return dir
        }catch(t:Throwable){dir.deleteRecursively();throw t}
    }
    fun activate(c:Context,dir:File,style:Int) {
        val old=current(c)
        pointer(c).edit().putString("active",dir.name).putInt("style",style).remove("slide").apply()
        validDir = dir
        if (old != null && old != dir) checkpoint(c, dir, 0) { old.deleteRecursively() }
    }
    // SharedPreferences.apply can return before the pointer reaches disk. Queue a real write
    // behind it on our worker. If the write fails keep the old files intact for recovery.
    private fun checkpoint(c: Context, dir: File, index: Int, cleanup: () -> Unit) {
        val app = c.applicationContext
        jobs.execute {
            fun currentChoice() = dir == current(app) && index == slide(app)
            if (!currentChoice()) return@execute
            val persisted = runCatching {
                // Need the Boolean result of commit (the KTX edit helper returns Unit).
                val writer = pointer(app).edit()
                writer.putString("checkpoint", UUID.randomUUID().toString())
                writer.commit()
            }.getOrDefault(false)
            if (persisted && currentChoice()) cleanup()
        }
    }

    fun clear(c:Context){
        validDir = null
        val old=current(c)
        val removedInbox = inbox(c)
        pointer(c).edit().clear().putString("inbox_id", UUID.randomUUID().toString()).apply()
        jobs.execute {
            old?.deleteRecursively()
            synchronized(this) { removedInbox.deleteRecursively() }
        }
    }
    @Synchronized fun file(c:Context,layout:Layout):File? {
        val dir=current(c)?:return null
        val selected=slide(c)
        val result=File(dir,outputName(layout,selected))
        if(validImage(result)) return result
        return runCatching {
            generate(dir,style(c),layout,selected,{dir==current(c) && selected==slide(c)})
            result.takeIf { dir==current(c) && selected==slide(c) && validImage(it) }
        }.getOrNull()
    }
    private fun validImage(file: File): Boolean {
        if (!file.isFile || file.length() == 0L) return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return bounds.outWidth > 0 && bounds.outHeight > 0
    }
    private fun outputName(layout:Layout,i:Int)=layout.key+(if(i==0) "" else "-p$i")+".jpg"
    private fun generate(dir:File,style:Int,l:Layout,selected:Int,active:()->Boolean,keepPrevious:Boolean=false){
        val all=read(dir)
        val input=if(style==PANORAMA) listOf(all[selected]) else all
        val b=try { render(input,style,l,if(l.low)1280 else 1920,active) }
            catch(e:OutOfMemoryError) {
                if(l.low || !active()) throw e
                render(input,style,l.copy(low=true),1280,active)
            }
        try{check(active());write(b,File(dir,outputName(l,selected)))}finally{b.recycle()}
        if (!keepPrevious && active()) prune(dir,outputName(l,selected))
    }
    private fun prune(dir: File, keep: String) {
        dir.listFiles()?.filter{(it.name.startsWith("v3-") || it.name.startsWith("v4-") || it.name.startsWith("v5-"))&&it.extension=="jpg"&&it.name!=keep}?.forEach{it.delete()}
    }
    fun render(list:List<Crop>,style:Int,l:Layout,w:Int,active:()->Boolean):Bitmap{
        require((list.size in 3..10 || style==PANORAMA && list.size==1) && w in 16..1920)
        val h=w*9/16
        val out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        try {
            val canvas=Canvas(out)
            val p=Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            if(style>=PANORAMA){
                composeScene(canvas,p,list,style,l,w,h,active)
                return out
            }
            val first=checkNotNull(decode(list.first().file,18))
            val sampled=try{
                // A soft colour echo fills the margins, never the foreground photos.
                canvas.drawBitmap(first,null,Rect(0,0,w,h),p)
                var r=0;var g=0;var blue=0
                for(x in 0 until first.width)for(y in 0 until first.height){
                    val v=first.getPixel(x,y);r+=Color.red(v);g+=Color.green(v);blue+=Color.blue(v)
                }
                val count=first.width*first.height
                Color.rgb(r/count,g/count,blue/count)
            }finally{first.recycle()}
            val colors=when(style){
                FamilyLayout.GALLERY -> intArrayOf(0xff102335.toInt(),0xff264253.toInt(),sampled,0xff171e2b.toInt())
                FamilyLayout.FRAGMENTS -> intArrayOf(0xfff9f6ed.toInt(),0xffe6eee7.toInt(),0xffc1d2c8.toInt())
                FamilyLayout.PRINTS -> intArrayOf(0xffeddbc4.toInt(),0xfffff4e2.toInt(),0xffc9a68a.toInt())
                else -> intArrayOf(0xffedf8fc.toInt(),0xffc1dff2.toInt(),0xffe1d8f3.toInt())
            }
            p.shader=LinearGradient(0f,0f,w.toFloat(),h*.44f,colors,null,Shader.TileMode.CLAMP)
            p.alpha=if(style==FamilyLayout.GALLERY) 224 else 231
            canvas.drawPaint(p);p.shader=null;p.alpha=255
            // Soft window light, baked into the JPEG once. No shader on the Home screen.
            fun light(x:Float,y:Float,r:Float,tint:Int) {
                p.shader=RadialGradient(w*x,h*y,w*r,tint,tint and 0xffffff,Shader.TileMode.CLAMP)
                canvas.drawPaint(p)
            }
            when (style) {
                FamilyLayout.GALLERY -> light(.79f,.15f,.57f,0x60ffbc86)
                FamilyLayout.FRAGMENTS -> {
                    light(.2f,.88f,.40f,0x60ffbf70)
                    light(.88f,.06f,.46f,0x55ffffff)
                }
                FamilyLayout.PRINTS -> {
                    p.shader=LinearGradient(0f,0f,w*.15f,h*.117f,
                        intArrayOf(0x00ffffff,0x218d582a,0x048d582a,0x00ffffff),
                        floatArrayOf(0f,.24f,.57f,1f),Shader.TileMode.REPEAT)
                    canvas.drawPaint(p)
                }
                else -> {
                    light(.91f,.79f,.57f,0x7cffe1aa)
                    light(.24f,.64f,.4f,0x69fbfffc)
                }
            }
            p.shader=null
            val bottom=h*l.bottom/540f
            fun group(start:Int,count:Int,left:Float,top:Float,right:Float,base:Float,edge:Float=1f,notch:Float=0f){
                if(count==0)return
                val frames=FamilyLayout.frames(style,count,right-left,base-top,edge,notch)
                for(j in frames.indices.reversed()){
                    check(active())
                    val a=frames[j]
                    val box=RectF(left+a.x,top+a.y,left+a.x+a.w,top+a.y+a.h)
                    val crop=list[start+j]
                    val maxEdge=if(w<=960)960 else if(l.low)1280 else 1920
                    val bmp=checkNotNull(decode(crop.file,(maxOf(a.w,a.h)*2f).toInt().coerceIn(128,maxEdge)))
                    canvas.save()
                    try{draw(canvas,p,box,a,style,bmp,crop,w)}finally{canvas.restore();p.shader=null;bmp.recycle()}
                }
            }
            val n=list.size
            val safe=minOf(h*.222f,bottom*.52f)
            val top=minOf(h*.051f,bottom*.13f)
            when(l.position) {
                2 -> {
                    // Preserve the complete central information column.
                    val width=if(l.large || l.clock==2) .245f else .266f
                    group(0,(n+1)/2,w*.029f,top,w*(.029f+width),bottom)
                    group((n+1)/2,n/2,w*(.971f-width),safe,w*.971f,bottom)
                }
                3 -> group(0,n,w*.033f,safe,w*.967f,bottom)
                else -> {
                    val margin=when {
                        l.large || l.clock==2 -> .533f
                        l.weather -> .491f
                        l.island -> .445f
                        else -> .397f
                    }
                    // A single composition with stepped top edge. Never squeeze the last
                    // portrait into the thin space directly below the weather or music.
                    val right=.968f
                    val edge=(.714f-margin)/(right-margin)
                    group(0,n,w*margin,top,w*right,bottom,edge,(safe-top)/(bottom-top))
                }
            }
            return out
        }catch(t:Throwable){out.recycle();throw t}
    }
    private fun composeScene(c:Canvas,p:Paint,list:List<Crop>,style:Int,l:Layout,w:Int,h:Int,active:()->Boolean){
        val width=w.toFloat()
        val height=h.toFloat()
        fun place(index:Int,box:RectF,angle:Float=0f,print:Boolean=false){
            check(active())
            val crop=list[index]
            val edge=(maxOf(box.width(),box.height())*1.65f).toInt().coerceIn(128,if(l.low)1280 else 1920)
            val b=checkNotNull(decode(crop.file,edge))
            c.save()
            try {
                if(print) draw(c,p,box,FamilyLayout.Frame(box.left,box.top,box.width(),box.height(),angle),FamilyLayout.PRINTS,b,crop,w)
                else {
                    c.clipRect(box)
                    val scale=maxOf(box.width()/b.width,box.height()/b.height)
                    val x=box.left+(box.width()-b.width*scale)*crop.x
                    val y=box.top+(box.height()-b.height*scale)*crop.y
                    c.drawBitmap(b,null,RectF(x,y,x+b.width*scale,y+b.height*scale),p)
                }
            }finally{c.restore();p.shader=null;b.recycle()}
        }
        if(style==PANORAMA){place(0,RectF(0f,0f,width,height));return}
        if(style==TRIPTYCH){
            val gap=width*.005f
            c.drawColor(0xfff7efe1.toInt())
            val left=if(l.position==2) .24f else .52f
            val right=if(l.position==2) .76f else .765f
            place(if(l.position==2)1 else 0,RectF(0f,0f,width*left-gap/2,height))
            place(if(l.position==2)0 else 1,RectF(width*left+gap/2,0f,width*right-gap/2,height))
            place(2,RectF(width*right+gap/2,0f,width,height))
            return
        }
        p.shader=LinearGradient(0f,0f,width,height,intArrayOf(0xffddd1bd.toInt(),0xfff8f1e4.toInt(),0xffeadac2.toInt(),0xffdbc2a2.toInt()),null,Shader.TileMode.CLAMP)
        c.drawPaint(p)
        p.shader=LinearGradient(0f,0f,width*.44f,height*.41f,intArrayOf(0x00ffffff,0x18ad835e,0x00ffffff,0x34ffffff),floatArrayOf(0f,.35f,.53f,1f),Shader.TileMode.MIRROR)
        c.drawPaint(p);p.shader=null
        val floor=height*l.bottom/540f
        fun print(i:Int,x:Float,y:Float,r:Float,b:Float,angle:Float){
            place(i,RectF(width*x,floor*y,width*r,floor*b),angle,true)
        }
        when(l.position){
            2->{print(1,.035f,.13f,.224f,.61f,-7f);print(2,.064f,.57f,.235f,.96f,5f);print(0,.766f,.32f,.969f,.96f,4f)}
            3->{print(1,.078f,.34f,.365f,.94f,-5f);print(2,.64f,.35f,.93f,.94f,6f);print(0,.341f,.29f,.656f,.96f,1f)}
            else->{
                val tall=l.clock==2 || l.bottom<278
                if(tall)print(1,.54f,.10f,.72f,.54f,-6f)
                else print(1,.36f,.705f,.582f,.985f,-6f)
                print(2,.766f,.36f,.953f,.93f,8f)
                if(tall)print(0,.558f,.4f,.797f,.97f,2f)
                else print(0,.522f,.12f,.806f,.937f,2f)
            }
        }
    }
    private fun draw(c:Canvas,p:Paint,b:RectF,frame:FamilyLayout.Frame,style:Int,bmp:Bitmap,photo:Crop,w:Int){
        c.rotate(frame.angle,b.centerX(),b.centerY())
        val radius=minOf(b.width(),b.height())*.092f
        val path=Path()
        if(style==FamilyLayout.PRINTS) {
            p.color=0xfffffdf8.toInt()
            p.setShadowLayer(w*.009f,0f,w*.0042f,0x53382012)
            c.drawRoundRect(b,radius*.13f,radius*.13f,p)
            p.clearShadowLayer()
            val pad=minOf(b.width(),b.height())*.046f
            b.inset(pad,pad);b.bottom-=pad*2.55f
            path.addRoundRect(b,radius*.06f,radius*.06f,Path.Direction.CW)
        } else if(style==FamilyLayout.BUBBLES) {
            path.addOval(b,Path.Direction.CW)
        } else if(frame.contour!=null) {
            frame.contour.forEachIndexed { i,(u,v) ->
                val x=b.left+u*b.width(); val y=b.top+v*b.height()
                if(i==0) path.moveTo(x,y) else path.lineTo(x,y)
            }
            path.close()
            p.pathEffect=CornerPathEffect(radius*.64f)
        } else path.addRoundRect(b,radius,radius,Path.Direction.CW)
        if (style!=FamilyLayout.PRINTS) {
            p.color=if(style==FamilyLayout.GALLERY)0xff30475a.toInt() else 0xfff8faf8.toInt()
            p.setShadowLayer(w*.007f,0f,w*.003f,if(style==FamilyLayout.GALLERY)0x58000000 else 0x30314151)
            c.drawPath(path,p);p.clearShadowLayer()
        }
        val scale=maxOf(b.width()/bmp.width,b.height()/bmp.height)
        p.color=Color.WHITE
        p.shader=BitmapShader(bmp,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP).apply{
            setLocalMatrix(Matrix().apply{setScale(scale,scale);postTranslate(b.left+(b.width()-bmp.width*scale)*photo.x,b.top+(b.height()-bmp.height*scale)*photo.y)})
        }
        c.drawPath(path,p)
        p.shader=null
        if(style!=FamilyLayout.PRINTS) {
            p.style=Paint.Style.STROKE
            p.strokeWidth=w*(if(style==FamilyLayout.BUBBLES) .0036f else .0012f)
            p.color=if(style==FamilyLayout.GALLERY)0x73ffffff else 0xcfffffff.toInt()
            c.drawPath(path,p)
            p.style=Paint.Style.FILL
        }
        p.pathEffect=null
        p.color=Color.WHITE
    }
}
