package app.orchard.tv.wallpaper

import app.orchard.tv.ui.components.HaloSettingsMaterial
import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import app.orchard.tv.R
import app.orchard.tv.settings.ControlSymbols
import app.orchard.tv.system.MagicAppView
import app.orchard.tv.system.SceneCards
import java.io.File
import kotlin.math.roundToInt

/** All editions use the same TV-only editor. No background work until opened. */
internal class FamilyEditor(c:Context, private val unlocked:()->Boolean, private val applyId:(String)->Unit):
    Dialog(c,android.R.style.Theme_Translucent_NoTitleBar_Fullscreen) {
    private val ui=Handler(Looper.getMainLooper())
    private val root=FrameLayout(c)
    private val scale=minOf(c.resources.displayMetrics.widthPixels/960f,c.resources.displayMetrics.heightPixels/540f)
    private fun px(dp:Int)=(dp*scale).roundToInt()
    private val selection=ArrayList<FamilyAlbum.Crop>()
    private val styles=intArrayOf(R.string.album_panorama,R.string.album_triptych,R.string.album_journal)
    private var style=FamilyAlbum.style(c).coerceAtLeast(FamilyAlbum.PANORAMA)
    private var photos=listOf<File>()
    private var saved=listOf<FamilyAlbum.Crop>()
    private var page=0
    private var mode=0
    private var cropIndex=0
    private var before:FamilyAlbum.Crop?=null
    private var busy=false
    @Volatile private var generation=0
    @Volatile private var open=false
    @Volatile private var stamp=0
    private var preview:ImageView?=null
    private var pending:Runnable?=null
    private lateinit var hint:TextView
    private fun label(id:Int)=context.getString(id)
    private fun shape(fill:Int,r:Int=18)=GradientDrawable().apply{cornerRadius=px(r).toFloat();setColor(fill)}
    private fun <T:View> put(v:T,x:Int,y:Int,w:Int,h:Int):T {
        root.addView(v,FrameLayout.LayoutParams(px(w),px(h)).apply{leftMargin=px(x);topMargin=px(y)})
        return v
    }
    private fun text(s:String,x:Int,y:Int,w:Int,h:Int,size:Int=15)=put(TextView(context).apply{
        text=s;gravity=Gravity.CENTER_VERTICAL;setTextColor(0xff24334a.toInt())
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(size).toFloat());includeFontPadding=false
    },x,y,w,h)
    private fun button(s:String,x:Int,y:Int,w:Int,marked:Boolean=false,height:Int=43,run:()->Unit):TextView {
        val v=text(s,x,y,w,height,15)
        v.isFocusable=true;v.gravity=Gravity.CENTER
        v.setPadding(px(6),0,px(6),0)
        v.setTextColor(android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused),intArrayOf()),intArrayOf(Color.WHITE,0xff152741.toInt())))
        v.setBackgroundDrawable(StateListDrawable().apply{
            addState(intArrayOf(android.R.attr.state_focused),HaloSettingsMaterial.selection(px(HaloSettingsMaterial.rowRadius.toInt()).toFloat()))
            addState(intArrayOf(),shape(if(marked)HaloSettingsMaterial.activeRow else HaloSettingsMaterial.row, HaloSettingsMaterial.rowRadius.toInt()))
        })
        v.setOnClickListener{if(open && !busy && unlocked())run()}
        return v
    }
    override fun show(){
        if(!unlocked())return
        setContentView(root)
        setCanceledOnTouchOutside(false)
        window?.apply{
            setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT)
            decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                (if(android.os.Build.VERSION.SDK_INT>=19) View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY else 0)
        }
        open=true;super.show()
        window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT)
        root.setBackgroundDrawable(HaloSettingsMaterial.background())
        setOnDismissListener {
            open = false
            generation++
            // Leave completion handlers alive to dispose of their bitmaps/staging folders.
            pending?.let { ui.removeCallbacks(it) }
            pending = null
            thumbnails.evictAll()
            root.removeAllViews()
        }
        load(true)
    }
    private fun load(first:Boolean){
        val ticket=++generation
        FamilyAlbum.jobs.execute{
            val old=FamilyAlbum.saved(context)
            val files=FamilyAlbum.available(context, old)
            ui.post{
                if(!open||ticket!=generation)return@post
                saved=old
                if(first)selection.addAll(old)
                photos=(old.map{it.file}+files).distinct()
                if(first)main() else picker()
            }
        }
    }
    private fun reset(next:Int){
        pending?.let { ui.removeCallbacks(it) }
        pending = null
        generation++;stamp++;mode=next;preview=null
        root.removeAllViews()
        root.setBackgroundDrawable(HaloSettingsMaterial.background())
        text(label(R.string.family_wall),38,16,690,58,27).paint.isFakeBoldText=true
        text("${selection.size} / 10",816,25,106,38,16).apply{
            gravity=Gravity.CENTER
            setBackgroundDrawable(shape(0xbaffffff.toInt(),19))
            setTextColor(0xff2257a5.toInt())
        }
    }
    private fun photo(x:Int,y:Int,w:Int,h:Int,r:Int):ImageView = put(ImageView(context).apply{
        setBackgroundDrawable(shape(0xffd1e0ef.toInt(),r))
        if(android.os.Build.VERSION.SDK_INT>=21)clipToOutline=true
        scaleType=ImageView.ScaleType.CENTER_CROP
    },x,y,w,h)
    // Reordering or changing a template rebinds all the same photos. Keep a
    // small, editor-only cache. The key includes source metadata, read off the UI thread.
    private val thumbnails = object : android.util.LruCache<String, Bitmap>(1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private fun thumb(file: File, image: ImageView) {
        val ticket = stamp
        FamilyAlbum.jobs.execute {
            if (!open || ticket != stamp) return@execute
            val key = "${file.path}:${file.length()}:${file.lastModified()}"
            val cached = thumbnails.get(key)
            val b = cached ?: runCatching { FamilyAlbum.thumb(file) }.getOrNull() ?: return@execute
            ui.post {
                if (open && ticket == stamp) {
                    if (cached == null) thumbnails.put(key, b)
                    image.setImageBitmap(b)
                } else if (cached == null) b.recycle()
            }
        }
    }
    // Small vector samples reuse the template geometry. No full-size preview per button.
    private fun motif(kind:Int,x:Int,y:Int,w:Int,h:Int){
        put(object:View(context){
            val ink=Paint(Paint.ANTI_ALIAS_FLAG)
            private val rect=RectF()
            val palette=intArrayOf(0xff83bbec.toInt(),0xff83daca.toInt(),0xffffb983.toInt(),0xffb4a4ed.toInt())
            override fun onDraw(c:Canvas){
                val w=width.toFloat();val h=height.toFloat()
                fun tile(i:Int,x:Float,y:Float,r:Float,b:Float,rotation:Float=0f){
                    c.save();c.rotate(rotation,w*(x+r)/2,h*(y+b)/2)
                    ink.color=palette[i]
                    rect.set(x*w,y*h,r*w,b*h)
                    c.drawRoundRect(rect,scale*2,scale*2,ink);c.restore()
                }
                when(kind){
                    0->{tile(0,0f,0f,1f,1f);for(i in 0..2) tile(i+1,.06f+i*.18f,.59f,.21f+i*.18f,.85f)}
                    1->{tile(0,0f,0f,.48f,1f);tile(1,.51f,0f,.73f,1f);tile(2,.76f,0f,1f,1f)}
                    else->{tile(2,.05f,.32f,.4f,.85f,-10f);tile(1,.61f,.2f,.95f,.82f,10f);tile(0,.29f,.03f,.7f,.94f,3f)}
                }
            }
        },x,y,w,h)
    }
    private fun main(focus:Int=-1){
        reset(0)
        put(View(context).apply { setBackgroundDrawable(shape(0xbaffffff.toInt(),26)) },32,80,572,430)
        preview=photo(44,92,548,308,18)
        hint=text(label(if(selection.size<3)R.string.family_upload else if(style==FamilyAlbum.PANORAMA) R.string.album_browse else R.string.album_group),52,452,530,54,14)
        hint.setTextColor(0xff415677.toInt())
        if (selection.isNotEmpty()) {
            val step=minOf(84,538/selection.size)
            val x=318-step*selection.size/2
            selection.forEachIndexed{i,item->thumb(item.file,photo(x+i*step+3,410,step-6,40,10))}
        }
        val choose=button(label(R.string.family_pick),620,80,304,false,48){page=0;load(false)}
        var active=choose
        for(i in styles.indices){
            val x=620
            val y=139+i*65
            val kind=i+FamilyAlbum.PANORAMA
            val card=button(label(styles[i]),x,y,304,kind==style,56){
                style=kind;main(i)
            }
            card.setPadding(px(77),0,px(24),0)
            card.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,px(14).toFloat())
            motif(i,x+12,y+9,69,38)
            if(style==kind) put(object:View(context) {
                private val ink=Paint(Paint.ANTI_ALIAS_FLAG)
                private val checkPath=Path()
                override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
                    checkPath.rewind()
                    checkPath.moveTo(w*.23f,h*.52f)
                    checkPath.lineTo(w*.43f,h*.70f)
                    checkPath.lineTo(w*.78f,h*.31f)
                }
                override fun onDraw(canvas:Canvas) {
                    ink.style=Paint.Style.FILL
                    ink.color=Color.WHITE
                    canvas.drawCircle(width*.5f,height*.5f,width*.5f,ink)
                    ink.color=HaloSettingsMaterial.focus;ink.style=Paint.Style.STROKE
                    ink.strokeCap=Paint.Cap.ROUND;ink.strokeWidth=px(2).toFloat()
                    canvas.drawPath(checkPath,ink)
                }
            },x+274,y+18,19,19)
            if(i==focus)active=card
        }
        button(label(R.string.family_shuffle),620,340,147){
            if(selection.size>=3){selection.add(0,selection.removeAt(selection.lastIndex));main(4)}
        }.also{if(focus==4)active=it}
        button(label(R.string.family_crop),777,340,147){
            if(selection.size>=3){cropIndex=0;cropMenu()}
        }
        button(label(R.string.family_apply),620,396,304,true,53){if(selection.size>=3) save() else load(false)}.apply{
            paint.isFakeBoldText=true
            setTextColor(Color.WHITE)
            setBackgroundDrawable(StateListDrawable().apply{
                addState(intArrayOf(android.R.attr.state_focused),HaloSettingsMaterial.selection(px(26).toFloat()))
                addState(intArrayOf(),shape(0xff1b345a.toInt(),26))
            })
        }
        button(label(R.string.family_clear),620,467,304){confirm()}.apply{
            setTextColor(android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused),intArrayOf()),intArrayOf(Color.WHITE,0xff964559.toInt())))
        }
        active.requestFocus()
        if(selection.size>=3)render()
        else {
            val target=preview
            val stampNow=stamp
            FamilyAlbum.jobs.execute {
                val sample=runCatching { SceneCards.image(context,FamilyAlbum.ID) }.getOrNull()
                ui.post { if(open && stampNow==stamp && sample!=null) target?.setImageBitmap(sample) }
            }
            if(selection.isEmpty()) text(label(R.string.family_hint),50,406,536,43,16).apply {
                gravity=Gravity.CENTER
                paint.isFakeBoldText=true
            }
        }
    }
    private fun render(){
        pending?.let { ui.removeCallbacks(it) }
        val task=Runnable { if(open && !busy) previewNow() }
        pending=task
        ui.postDelayed(task,if(mode==4)100L else 36L)
    }
    private fun previewNow(){
        val target=preview?:return
        val ticket=++generation
        val kind=style
        val snapshot=if(kind==FamilyAlbum.PANORAMA && (mode==2 || mode==4))
            listOf(selection.getOrNull(cropIndex) ?: return)
        else selection.toList()
        val layout=Wallpapers.familyLayout()
        FamilyAlbum.jobs.execute {
            if(!open||ticket!=generation)return@execute
            val b=runCatching{FamilyAlbum.render(snapshot,kind,layout,if(layout.low)720 else 960){open&&ticket==generation}}.getOrNull()
            ui.post{
                if(!open||ticket!=generation){b?.recycle();return@post}
                if(b==null)hint.text=label(R.string.family_failed) else target.setImageBitmap(b)
            }
        }
    }
    private fun save(){
        if(selection.size !in 3..10){hint.text=label(R.string.family_hint);return}
        val snapshot=selection.toList();val kind=style;val layout=Wallpapers.familyLayout()
        val prev=Wallpapers.selectedId;val revision=FamilyAlbum.revision(context)
        val ticket=++generation
        preview?.setImageDrawable(null)
        busy=true;hint.text=label(R.string.family_busy)
        FamilyAlbum.jobs.execute{
            val dir=runCatching{FamilyAlbum.prepare(context,snapshot,kind,layout){open&&ticket==generation}}.getOrNull()
            ui.post{
                busy=false
                if(dir==null||!open||!isShowing||ticket!=generation||!unlocked()||prev!=Wallpapers.selectedId||
                    revision!=FamilyAlbum.revision(context)||layout!=Wallpapers.familyLayout()){
                    if(dir!=null)FamilyAlbum.jobs.execute{dir.deleteRecursively()}
                    if(open)hint.text=label(R.string.family_failed)
                    return@post
                }
                FamilyAlbum.activate(context,dir,kind)
                Wallpapers.familyChanged()
                applyId(FamilyAlbum.ID)
                dismiss()
            }
        }
    }
    private fun confirm(){
        reset(3)
        text(label(R.string.family_confirm),180,140,600,130,20).gravity=Gravity.CENTER
        button(label(R.string.family_cancel),258,303,210){main()}.requestFocus()
        button(label(R.string.family_clear),488,303,210){
            if(Wallpapers.selectedId==FamilyAlbum.ID)applyId(MagicAppView.STILL)
            FamilyAlbum.clear(context);Wallpapers.familyChanged();dismiss()
        }
    }
    private fun picker(){
        reset(1)
        hint=text(label(if(photos.isEmpty())R.string.family_upload else R.string.family_hint),46,71,850,62)
        val pages=maxOf(1,(photos.size+9)/10)
        val cells=ArrayList<Pair<File,TextView>>()
        fun numbers(){
            cells.forEach{(file,v)->
                val i=selection.indexOfFirst{it.file==file}
                v.isSelected = i >= 0
                v.text = if (i < 0) ControlSymbols.inline(v.resources, R.drawable.ph_plus, "+")
                    else ControlSymbols.inline(v.resources, R.drawable.ph_check, "✓  " + (i + 1))
            }
            (root.getChildAt(1) as TextView).text="${selection.size} / 10"
        }
        photos.drop(page*10).take(10).forEachIndexed{i,file->
            val x=46+(i%5)*175;val y=140+i/5*142
            val image=photo(x,y,160,85,14)
            val v=button("",x,y+87,160){
                val k=selection.indexOfFirst{it.file==file}
                if(k>=0)selection.removeAt(k) else if(selection.size<10)selection.add(saved.find{it.file==file}?:FamilyAlbum.Crop(file))
                numbers()
            }
            cells.add(file to v)
            thumb(file,image)
        }
        numbers()
        if(page>0)button("‹",46,446,80){page--;picker()}
        text("${page+1} / $pages",140,446,90,43)
        if(page+1<pages)button("›",240,446,80){page++;picker()}
        button(label(R.string.family_pick),420,446,216){page=0;load(false)}
        val done=button(label(R.string.family_done),648,446,258,true){main()}
        (cells.firstOrNull()?.second?:done).requestFocus()
    }
    private fun cropMenu(){
        reset(2)
        preview=photo(46,93,580,326,18)
        hint=text(label(R.string.family_move),46,431,840,65)
        selection.forEachIndexed{i,_->
            val v=button((i+1).toString(),662+i%2*121,102+i/2*52,109,i==cropIndex){
                cropIndex=i;before=selection[i];mode=4
                if(style==FamilyAlbum.PANORAMA)render()
                hint.text=(i+1).toString()+"   "+label(R.string.family_move)
            }
            if(i==cropIndex)v.requestFocus()
        }
        button(label(R.string.family_done),662,379,230){main()}
        render()
    }
    override fun onStop() {
        open=false;generation++
        pending?.let { ui.removeCallbacks(it) }
        super.onStop()
    }
    override fun dispatchKeyEvent(event:KeyEvent):Boolean{
        val key=event.keyCode
        if(key==KeyEvent.KEYCODE_BACK){
            if(event.action==KeyEvent.ACTION_UP && !event.isCanceled){
                when(mode){
                    4->{before?.let{selection[cropIndex]=it};cropMenu()}
                    0->{open=false;generation++;dismiss()}
                    else->main()
                }
            }
            return true
        }
        if(mode!=4)return super.dispatchKeyEvent(event)
        if(event.action==KeyEvent.ACTION_DOWN){
            val b=selection[cropIndex]
            val dx=when(key){21->-.1f;22->.1f;else->0f}
            val dy=when(key){19->-.1f;20->.1f;else->0f}
            if(dx!=0f||dy!=0f){
                selection[cropIndex]=b.copy(x=(b.x+dx).coerceIn(0f,1f),y=(b.y+dy).coerceIn(0f,1f))
                render()
            }
        }else if(event.action==KeyEvent.ACTION_UP && (key==23||key==66))cropMenu()
        return true
    }
}
