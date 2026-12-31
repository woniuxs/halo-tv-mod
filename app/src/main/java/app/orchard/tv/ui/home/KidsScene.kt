package app.orchard.tv.ui.home

import android.content.Context
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import app.orchard.tv.R
import java.lang.ref.WeakReference
import java.util.concurrent.Executors
import kotlin.math.*

/** 960 × 540 TV safe area. The illustration is the only sizeable bitmap. */
internal class KidsScene(context: Context, private val night: Boolean = false,
                        private val banner: Boolean = false) : View(context) {
    constructor(context: Context) : this(context,false,false)

    companion object {
        val ink = 0xff122850.toInt()
        val blue = 0xff265ef6.toInt()
        val good = 0xff00654e.toInt()
        val wrong = 0xff9c390f.toInt()
        val badge = intArrayOf(0xff008478.toInt(), blue, 0xff7840d2.toInt(), 0xffbb480a.toInt())
        private val loader by lazy { Executors.newSingleThreadExecutor() }
        private val art = mutableMapOf<Int, WeakReference<Bitmap>>()
        private fun load(ctx: Context, id: Int, sample: Int): Bitmap? {
            val key = id xor (sample shl 24)
            art[key]?.get()?.let { return it }
            return try {
                BitmapFactory.decodeResource(ctx.resources, id, BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inScaled = false
                })?.also { art[key] = WeakReference(it) }
            } catch (_: OutOfMemoryError) { null }
        }
    }

    private var fox: Bitmap? = null
    private var logo: Bitmap? = null
    private var generation = 0
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val token = ++generation
        val ctx = context.applicationContext
        val sample = if (banner) 4 else if (resources.displayMetrics.widthPixels < 960) 2 else 1
        val resource = if (night || banner) R.drawable.kids_scene_rest else R.drawable.kids_scene_fox
        val target = WeakReference(this)
        val needsBrand = !banner
        loader.execute {
            val image = load(ctx, resource, sample)
            val brand = if (needsBrand) load(ctx, R.mipmap.halo_phone, 2) else null
            target.get()?.let { view ->
                view.post {
                    if (view.generation == token) {
                        view.fox = image
                        view.logo = brand
                        view.invalidate()
                    }
                }
            }
        }
    }
    override fun onDetachedFromWindow() {
        generation++
        fox = null
        logo = null
        super.onDetachedFromWindow()
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val box = RectF()
    private val path = Path()
    private val grad = LinearGradient(0f,0f,960f,540f, if (night)
        intArrayOf(0xff0e1836.toInt(),0xff202e61.toInt(),0xff514487.toInt())
        else intArrayOf(0xffe1f4ff.toInt(),0xffe9f3ff.toInt(),0xffdcdffe.toInt(),0xfff9dfed.toInt()),null,Shader.TileMode.CLAMP)
    private val glow = RadialGradient(772f,307f,314f,if (night) 0x42f4a48b else 0xcffff7e2.toInt(),0x00fff4d6,Shader.TileMode.CLAMP)
    private val titleColor = if (night || banner) Color.WHITE else ink
    private val muted = if (night || banner) 0xffcfdbfa.toInt() else 0xff435d85.toInt()
    private val lines = ArrayList<Line>()
    private data class Line(val text: StaticLayout, val x: Float, val y: Float)
    private var current = 0
    private var total = 0
    private var question = false
    private var success = false
    private var time = ""
    private var fraction = 0f
    private val clock = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.DEFAULT_BOLD
        color = Color.WHITE
    }
    @Suppress("DEPRECATION")
    private fun label(text: String, x: Int, y: Int, w: Int, h: Int, size: Int, color: Int = titleColor,
                      rows: Int = 1, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL) {
        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; typeface = Typeface.DEFAULT_BOLD }
        var font = size
        var layout: StaticLayout
        do {
            body.textSize = font--.toFloat()
            layout = StaticLayout(text, body, w, align, 1f, 0f, false)
        } while (font >= 10 && (layout.lineCount > rows || layout.height > h))
        lines += Line(layout, x.toFloat(), y + (h - layout.height) * .5f)
    }
    private fun brand(title: Int) {
        label("HaloTV",92,31,75,37,20)
        label(context.getString(title),184,31,178,37,17)
    }
    fun quiz(q: QuizQuestion, index: Int, count: Int, score: Int, pass: Int, answers: Set<Int>?, drawPrompt: Boolean = true) {
        question = true
        current = index
        total = count
        brand(R.string.quiz_title)
        label(context.getString(R.string.quiz_position,index+1,count),354,36,102,29,16,ink,1,Layout.Alignment.ALIGN_OPPOSITE)
        label(context.getString(R.string.scene_score,score,pass),700,32,204,36,15,ink,2,Layout.Alignment.ALIGN_OPPOSITE)
        label(context.getString(QuizOptions.subjectLabel(q.subject)),60,115,73,26,15,blue,1,Layout.Alignment.ALIGN_CENTER)
        label(context.getString(if (q.answers.size == 1) R.string.scene_single else R.string.scene_multi),143,112,377,32,16,muted)
        if (drawPrompt) label(q.prompt,60,146,504,77,42,ink,3)
        if (answers != null) {
            val correct = q.answers.sorted().joinToString("  /  ") { ('A' + it).toString() + " · " + q.choices[it] }
            val feedback = if (answers == q.answers) context.getString(R.string.scene_win) + " " + correct
                else context.getString(R.string.scene_answer,correct)
            val note = if (q.subject != QuizOptions.SCIENCE) null else when (q.prompt) {
                "哪颗行星离太阳最近？" -> "从太阳向外数，第一颗是水星，第二颗是金星。"
                "下面哪些是行星？" -> "太阳是恒星，月球是地球的天然卫星。"
                else -> null
            }
            if (note == null) label(feedback,60,378,502,70,22,good,4)
            else {
                label(feedback,60,379,502,35,22,good,1)
                label(note,60,415,502,29,16,muted)
            }
        }
        contentDescription = lines.joinToString("，") { it.text.text } + " " +
            context.getString(R.string.quiz_goal,pass)
    }
    fun result(passed: Boolean, score: Int, count: Int, pass: Int, reward: String?, limit: String?) {
        brand(R.string.halo_kids_mode)
        success = passed
        label(if (passed) context.getString(R.string.quiz_pass) else context.getString(R.string.quiz_retry,pass),
            76,182,435,76,51,ink,2)
        label(context.getString(R.string.quiz_score,score,count),76,258,429,36,21,muted)
        reward?.let { label(it,76,297,434,52,25,blue,2) }
        limit?.let { label(it,76,347,434,36,15,muted,2) }
        contentDescription = lines.joinToString("，") { it.text.text }
    }
    fun rest(seconds: Long, durationMinutes: Int) {
        if (lines.isEmpty()) {
            brand(R.string.halo_kids_mode)
            label(context.getString(R.string.kids_lock_break),100,111,354,33,19,0xffffe5a0.toInt())
            label(context.getString(R.string.scene_eyes),76,153,436,66,49)
            label(context.getString(R.string.scene_relax),76,221,425,56,19,muted,2)
            label(context.getString(R.string.scene_wait),76,405,439,37,17,muted)
        }
        val left = seconds.coerceAtLeast(0)
        time = "%02d:%02d".format(left/60,left%60)
        clock.textSize = if (time.length > 5) 71f else 85f
        fraction = (1f - left / (durationMinutes.coerceAtLeast(1) * 60f)).coerceIn(0f,1f)
        contentDescription = context.getString(R.string.kids_lock_break_sub,time)
        invalidate()
    }
    fun notice(message: String) {
        lines.clear()
        label(message,73,7,194,31,18)
        label(context.getString(R.string.scene_soon),73,36,194,23,14,muted)
        contentDescription = message
        invalidate()
    }
    private fun Canvas.pill(x: Float,y: Float,w: Float,h: Float,color: Int) {
        paint.color = color
        box.set(x,y,x+w,y+h)
        drawRoundRect(box,h/2,h/2,paint)
    }
    private fun Canvas.star(x: Float,y: Float,r: Float,color: Int) {
        path.reset()
        for (i in 0..9) {
            val a = i * PI / 5
            val d = if (i%2==0) r else r*.54f
            if (i == 0) path.moveTo(x,y-r) else path.lineTo(x+d*sin(a).toFloat(), y-d*cos(a).toFloat())
        }
        path.close()
        paint.color = color
        drawPath(path,paint)
    }
    private fun Canvas.picture(bitmap: Bitmap?, x: Float,y: Float,size: Float) {
        bitmap ?: return
        box.set(x,y,x+size,y+size)
        paint.color = Color.WHITE
        drawBitmap(bitmap,null,box,paint)
    }
    // Shared with API 14 Lite, where AndroidX Canvas extensions are unavailable.
    @android.annotation.SuppressLint("UseKtx")
    override fun onDraw(canvas: Canvas): Unit = with(canvas) {
        val w = if (banner) 280f else 960f
        val h = if (banner) 70f else 540f
        val scale = min(width/w,height/h)
        save()
        translate((width-w*scale)*.5f,(height-h*scale)*.5f)
        scale(scale,scale)
        if (banner) {
            pill(0f,0f,w,h,0xe61c2954.toInt())
            picture(fox,6f,6f,58f)
        } else {
            paint.color = Color.WHITE
            paint.shader = grad
            drawPaint(paint)
            paint.shader = glow
            drawPaint(paint)
            paint.shader = null
            save()
            rotate(-33f,775f,257f)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.4f
            for (i in 0..1) {
                paint.color = if (night) 0x20ffffff else 0x94ffffff.toInt()
                box.set(517f-i*46,167f-i*25,1033f+i*46,347f+i*25)
                drawOval(box,paint)
            }
            paint.style = Paint.Style.FILL
            restore()
            repeat(if (night) 55 else 16) { i ->
                paint.color = if (night) 0x70ffffff else 0x94ffffff.toInt()
                drawCircle((i*113%960).toFloat(),(i*i*43%540).toFloat(),if (i%4==0) 1.5f else .85f,paint)
            }
            path.reset()
            path.moveTo(-180f,462f)
            path.cubicTo(522f,488f,457f,565f,1140f,418f)
            path.lineTo(1140f,720f);path.lineTo(-180f,720f);path.close()
            paint.color = if (night) 0x54495799 else 0x33958add
            drawPath(path,paint)
            path.reset()
            path.moveTo(-180f,516f)
            path.cubicTo(449f,377f,600f,596f,1140f,470f)
            path.lineTo(1140f,720f);path.lineTo(-180f,720f);path.close()
            paint.color = if (night) 0x90162754.toInt() else 0x49ffffff
            drawPath(path,paint)
            picture(logo,54f,34f,31f)
            pill(171f,41f,1f,17f,if (night) 0x66ffffff else 0x40243a62)
            if (question) picture(fox,577f,101f,345f) else picture(fox,528f,76f,391f)
            val gold = 0xffffb316.toInt()
            when {
                night -> {
                    star(85f,127f,10f,0xffffe5a0.toInt())
                    drawText(time,73f,360f,clock)
                    pill(76f,386f,240f,7f,0x38ffffff)
                    if (fraction>0) pill(76f,386f,max(7f,240f*fraction),7f,0xffffdf83.toInt())
                }
                question -> {
                    star(681f,50f,10f,gold)
                    val step = 119f/total
                    repeat(total) { i ->
                        pill(468f+i*step,48f,step*.80f,6f,when {
                            i < current -> 0xff08aa90.toInt()
                            i == current -> blue
                            else -> 0x286287be
                        })
                    }
                    pill(60f,115f,73f,26f,0x212660ff)
                }
                else -> repeat(3) { i ->
                    star(95f+50*i,if (i==1) 133f else 150f,if (i==1) 25f else 19f,
                        if (success || i==0) gold else 0x447382ae)
                }
            }
        }
        for (line in lines) {
            save()
            translate(line.x,line.y)
            line.text.draw(this)
            restore()
        }
        restore()
    }
}

internal class QuizMark(context: Context, private val right: Boolean, tone: Int) : View(context) {
    constructor(context: Context) : this(context,true,KidsScene.good)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tone; strokeCap = Paint.Cap.ROUND }
    override fun onDraw(canvas: Canvas) {
        drawQuizMark(canvas,pen,0f,0f,width.toFloat(),right)
    }
}
internal fun drawQuizMark(c: Canvas,p: Paint,x: Float,y: Float,d: Float,yes: Boolean) {
    p.strokeWidth = d*.11f
    p.strokeCap = Paint.Cap.ROUND
    if (yes) {
        c.drawLine(x+d*.14f,y+d*.52f,x+d*.39f,y+d*.78f,p)
        c.drawLine(x+d*.39f,y+d*.78f,x+d*.89f,y+d*.23f,p)
    } else {
        c.drawLine(x+d*.2f,y+d*.2f,x+d*.8f,y+d*.8f,p)
        c.drawLine(x+d*.8f,y+d*.2f,x+d*.2f,y+d*.8f,p)
    }
}
