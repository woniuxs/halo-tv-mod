package app.orchard.tv.system

import android.graphics.*
import kotlin.math.*

/** A repeating tilted wall. Each app owns a cell so movement keeps the neighbours in place. */
internal class BlockScene {
    companion object {
        const val COUNT = 20
        // The first six cells form a loose ring, matching the six-icon shelf.
        private val spots = intArrayOf(0,16,2,6,5,4,1,15,19,9,10,11,7,12,17,18,3,8,13,14)
        private val ids = IntArray(COUNT) { spots.indexOf(it) }
        private fun mod(x: Int, n: Int) = (x % n + n) % n
        fun cell(x: Int, y: Int) = ids[mod(x,5) + 5*mod(y,4)]
        fun nearest(value: Float, slot: Int, n: Int) = slot + n * round((value-slot)/n)
        fun target(index: Int, x: Float, y: Float): Pair<Float,Float> {
            val spot = spots[index]
            return nearest(x,spot%5,5) to nearest(y,spot/5,4)
        }
        fun pulse(ms: Long) = .5f - .5f*cos((ms%8400L)*(.00074799825f))
        // Fade tiles in the full clock/weather column and behind the top shortcuts.
        fun visibility(x: Float, y: Float, clock: Int, dock: Float, edge: Float = 0f): Float {
            val margin = when (clock) {
                1 -> (856f-x)/246f
                2 -> (abs(x-720f)-max(264f,edge-720f+56f))/162f
                3 -> (y-92f)/170f
                else -> (x-max(584f,edge+53f))/240f
            }
            val header = if (x > 1235f) (y-197f)/100f else if (x > 1060f || x < 300f) (y-110f)/130f else 1f
            return minOf(margin,header,(dock+40f-y)/205f).coerceIn(0f,1f)
        }
    }

    /** Two small alpha fields shared by all tiles. Anisotropic tails spill between
     * neighbouring cells, with no circular stop or full-screen blur per frame. */
    private object Light {
        fun bake(mirror: Boolean): Bitmap {
            val w=176; val h=136
            val bytes=java.nio.ByteBuffer.allocate(w*h)
            for (j in 0 until h) for (i in 0 until w) {
                val x=((i+.5f)/w-.5f)*2f
                val y=((j+.5f)/h-.5f)*2f*(if(mirror) -1f else 1f)
                val u=x+.17f*y+.035f*sin(7f*y)
                val v=y-.21f*x+.066f*sin(4.6f*x)
                // Crossed streaks, displaced feather and asymmetrical spill. No hard
                // outer radius. The opposite diagonal comes in as the hue changes.
                val beam=exp(-u*u*2.9f-v*v*76f)
                val fold=exp(-(x+.41f*y)*(x+.41f*y)*59f-y*y*3.8f)
                val flare=exp(-(x-.68f*y)*(x-.68f*y)*74f-y*y*4.2f)
                val tail=exp(-6f*(x-.12f)*(x-.12f)-8f*(y+.04f)*(y+.04f))
                val edge=(1f-x*x)*(1f-y*y)
                bytes.put((255f*edge*(.33f*tail+.54f*beam+.49f*fold+.32f*flare)).toInt().coerceIn(0,255).toByte())
            }
            bytes.rewind()
            return Bitmap.createBitmap(w,h,Bitmap.Config.ALPHA_8).apply { copyPixelsFromBuffer(bytes) }
        }
        val leading=bake(false)
        val trailing=bake(true)
    }
    class Tile(val face: MagicAppView.Companion.Face) {
        val color: Int
        val shift: Int
        init {
            Light.leading // Initialise shared masks on the artwork worker.
            val hsv=FloatArray(3)
            Color.colorToHSV(face.color,hsv)
            if(hsv[1]<.16f) hsv[0]=209f
            hsv[1]=hsv[1].coerceIn(.45f,.84f)
            hsv[2]=1f
            color=Color.HSVToColor(hsv)
            hsv[0]=(hsv[0]+51f)%360f
            hsv[1]*=.81f
            shift=Color.HSVToColor(hsv)
        }
    }

    private val paint = Paint(Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val dest = RectF()
    private val night = LinearGradient(0f,0f,1100f,810f,
        intArrayOf(0xff111424.toInt(),0xff060914.toInt(),0xff0c1224.toInt()),null,Shader.TileMode.CLAMP)
    private var icons = emptyList<Tile>()
    private var id = -1
    private var startX = 0f
    private var startY = 0f
    private var endX = 0f
    private var endY = 0f
    private var x = 0f
    private var y = 0f
    private var start = -1000L
    private var previous: Tile? = null
    private var singing = false

    fun move(list: List<Tile>, index: Int, music: Boolean, time: Long, animate: Boolean) {
        if (list.isEmpty()) return
        singing = music
        val next = index.coerceIn(0,list.lastIndex)
        // Background icons arrive in batches. Keep the current path and glow when
        // the highlighted artwork is unchanged, but still replace its neighbours.
        if (animate && id == next && icons[id] === list[next]) {
            icons = list
            return
        }
        previous = icons.getOrNull(id)
        val destination = target(next,x,y)
        startX=x; startY=y
        endX=destination.first; endY=destination.second
        start = if (animate && id >= 0) time else time-1000L
        icons=list
        id=next
    }

    fun delay(ms: Long): Long = when {
        ms-start < 520L -> 32L
        singing -> 84L
        else -> 0L
    }

    // Composite only the soft light at low resolution. The output is opaque, so a
    // single filtered draw replaces a full-screen gradient and up to three blends.
    // The two high-frequency layers (icons and weather) stay at the TV resolution.
    private val field = Bitmap.createBitmap(192,108,Bitmap.Config.ARGB_8888).apply { setHasAlpha(false) }
    private val light = Canvas(field).apply { scale(192f/1440f,108f/810f) }
    private val viewport = RectF(0f,0f,1440f,810f)
    private var still: Tile? = null
    private var lastCenter = 0f
    private var lastHeight = 0f
    private var lastScale = 0f
    private var lastX = 0f

    private fun scatter(c: Canvas, rgb: Int, phase: Float, opacity: Float, secondary: Boolean) {
        if (opacity < .004f) return
        // Push the long rays past the second ring of tiles while keeping the
        // existing small alpha maps. No blurred screen-sized bitmap to allocate.
        val spread=if (secondary) 864f+116f*phase else 926f-74f*phase
        val offset=if (secondary) 33f*phase-14f else -24f*phase
        dest.set(-spread+offset,-spread*.75f+offset,spread+offset,spread*.75f+offset)
        paint.color=rgb
        paint.alpha=(opacity*255).toInt().coerceIn(0,255)
        c.drawBitmap(if(secondary) Light.trailing else Light.leading,null,dest,paint)
        paint.color=Color.WHITE
    }

    fun draw(c: Canvas, ms: Long, clock: Int, dock: Float, edge: Float = 0f,
             weather: MagicAppView.Atmosphere? = null, weatherMs: Long = ms) {
        val main = icons.getOrNull(id) ?: return
        val progress = ((ms-start)/520f).coerceIn(0f,1f)
        val remaining = 1f-progress
        val lag = remaining*remaining*remaining*(1f+2f*progress)
        x = endX+(startX-endX)*lag
        y = endY+(startY-endY)*lag
        val preferred = when(clock) { 1 -> 427f; 2 -> 1204f; 3 -> 842f; else -> 1012f }
        val center = max(preferred,edge+223f).coerceAtMost(1250f)
        val height = min(when(clock) { 2,3 -> 348f; else -> 308f },dock*.54f)
        val scale = minOf(if (clock == 2) .86f else 1f,(dock-158f)/352f,(center-edge)/175f).coerceAtLeast(.44f)
        val phase = if (singing) pulse(ms) else 0f
        val dx = (endX-x)*180f
        val dy = (endY-y)*180f
        val limit = if (clock==2) 78f else 168f
        val drag = min(1f,limit/max(1f,sqrt(dx*dx+dy*dy)))
        val travelY = (dy*drag).coerceIn(-height*.25f,height*.25f)
        val safeX = max(dx*drag,(edge+32f-center)/scale+136f+.24f*abs(travelY))
        val settled = progress == 1f && !singing
        if (progress == 1f) previous = null
        if (!settled || still !== main || center != lastCenter || height != lastHeight ||
            scale != lastScale || safeX != lastX) {
            val gain = .55f+.45f*(1f-lag)
            paint.shader = night
            paint.alpha = 255
            light.drawRect(viewport,paint)
            paint.shader = null
            light.save()
            light.translate(center,height)
            light.rotate(-13.46f)
            light.scale(scale,scale)
            light.translate(safeX,travelY)
            previous?.let { scatter(light,it.color,0f,.58f*lag,true) }
            scatter(light,main.color,phase,(.94f-.48f*phase)*gain,false)
            scatter(light,main.shift,phase,(.24f+.64f*phase)*gain,true)
            light.restore()
            still = if (settled) main else null
            lastCenter=center; lastHeight=height; lastScale=scale; lastX=safeX
        }
        paint.color=Color.WHITE
        c.drawBitmap(field,null,viewport,paint)
        if (weather!=null) {
            c.save(); c.scale(.75f,.75f); weather.draw(c,weatherMs); c.restore()
        }
        c.save()
        c.translate(center,height)
        c.rotate(-13.46f)
        c.scale(scale,scale)
        val cx = x.roundToInt()
        val cy = y.roundToInt()
        for (b in cy-5..cy+5) for (a in cx-6..cx+6) {
            val key = cell(a,b)
            val dx = (a-x)*180f
            val dy = (b-y)*180f
            val d2 = dx*dx+dy*dy
            if (key == id && d2 < 400f*400f) continue
            if (d2>1440000f && scale>.75f) continue
            val weight = 1f/(1f+d2*.000008f)
            val push = 1f+.21f*weight*weight
            val px = dx*push
            val py = dy*push
            val sx = center+scale*(px*.9725f+py*.2328f)
            val sy = height+scale*(py*.9725f-px*.2328f)
            if (sx < -105 || sx > 1545 || sy < -105 || sy > 915) continue
            val fade = visibility(sx,sy,clock,dock,edge)
            if (fade <= .01f) continue
            val tile = icons[key % icons.size]
            val half = 66f + 6f*weight
            dest.set(px-half,py-half,px+half,py+half)
            paint.alpha = (fade*(35f+131f*weight)).toInt()
            c.drawBitmap(tile.face.image,null,dest,paint)
        }
        c.translate(safeX,travelY)
        val radiusTile = 71f+36f*(1f-lag)+phase*1.6f
        dest.set(-radiusTile,-radiusTile,radiusTile,radiusTile)
        paint.alpha = 255
        c.drawBitmap(main.face.image,null,dest,paint)
        c.restore()
    }
}
