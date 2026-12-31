package app.orchard.tv.system

import android.app.ActivityManager
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import app.orchard.tv.R
import app.orchard.tv.apps.CustomIcons
import app.orchard.tv.apps.IconLibrary
import app.orchard.tv.ui.home.MagicWeatherLayer
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Borrow only visible artwork. The album image never enters this cache. */
internal data class StoryArt(val name: String, val back: Bitmap? = null, val front: Bitmap? = null, val area: RectF? = null, val revision:Long=0)

internal class StoryView(context: Context) : View(context) {
    companion object {
        private val worker by lazy { ThreadPoolExecutor(0,1,10,TimeUnit.SECONDS,LinkedBlockingQueue<Runnable>()) }
        private fun fallback(context: Context): Bitmap =
            BitmapFactory.decodeResource(context.resources,R.drawable.halo_tv_icon,
                BitmapFactory.Options().apply { inSampleSize=4; inScaled=false })

        // Only needed for a player hidden from the desktop, or one inside a folder.
        private fun packageIcon(context: Context, name: String, side: Int): Bitmap? = runCatching {
            val icon=context.packageManager.getApplicationIcon(name).mutate()
            val bitmap=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888)
            icon.setBounds(0,0,side,side)
            icon.draw(Canvas(bitmap))
            bitmap
        }.getOrNull()

        fun selection(names: List<String>, focused: Int, music: String?): Int =
            if (music.isNullOrEmpty()) focused.coerceIn(0,names.lastIndex.coerceAtLeast(0))
            else names.indexOf(music).let { if(it<0) names.size else it }

        /** Off-thread thumbnails have no observers, music query or animation timer. */
        fun preview(context: Context, variant: Int, w: Int, h: Int, clock: Int): Bitmap? {
            if (variant != Landscapes.WALL && variant != Landscapes.PAWS) return null
            val (width,height)=Landscapes.size(w,h)
            val image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
            val c=Canvas(image)
            c.scale(width/1440f,height/810f)
            if (variant == Landscapes.PAWS) {
                val pets=DuoScene(context,if(width<=400)2 else 1)
                pets.look(840f,0,false)
                pets.background(c); pets.draw(c,0,clock,600f,false)
            } else {
                val logo=fallback(context)
                val blocks=BlockScene()
                val tiles=listOf(BlockScene.Tile(MagicAppView.face(logo,null,null,112,1)))
                blocks.move(tiles,0,false,0,false)
                blocks.draw(c,0,clock,600f)
            }
            return image
        }
    }

    val mist = SceneFrost(this) { render(it,true) }
    private val main = Handler(Looper.getMainLooper())
    private val lean = Build.VERSION.SDK_INT < 19 || Runtime.getRuntime().maxMemory()<128L*1024*1024 ||
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    private var active=false
    private var attached=false
    private var motion=false
    private var clock=0
    private var dock=600f
    private var textEdge=0f
    private var sight=720f
    private var weather: MagicAppView.Atmosphere?=null
    private var duo=false
    private var pets: DuoScene?=null
    private var wall: BlockScene?=null
    private var index=0
    private var music=false
    private var art=emptyList<StoryArt>()
    private var prepared=emptyList<StoryArt>()
    private var tiles=emptyList<BlockScene.Tile>()
    private var last=0L
    private var elapsed=0L
    @Volatile private var revision=0
    private var pending=false
    private val next=Runnable { if(running()) invalidate() }
    private val trim=Runnable { if (!running()) clear() }
    private fun running()=attached && active && isShown && windowVisibility==VISIBLE
    private fun clear() {
        mist.cancel()
        revision++
        pending=false; pets=null; wall=null
        prepared=emptyList(); tiles=emptyList()
    }
    fun pause() {
        if (!active) return
        active=false
        schedule()
    }
    fun bind(pair: Boolean, focusX: Float, sources: List<StoryArt>, selected: Int, player: Boolean,
             position: Int, dockTop: Float, atmosphere: MagicAppView.Atmosphere?, animate: Boolean, playing: Boolean, right: Float = 0f) {
        val switch=duo!=pair
        if (switch) clear()
        val moved=switch || index!=selected || sight!=focusX || music!=player || motion!=animate
        val resumed=playing && !active
        val edge=if (position==0 || position==2) right.coerceIn(0f,.8f)*1440f else 0f
        val top=(dockTop*810f).coerceIn(290f,780f)
        val geometry=textEdge!=edge || dock!=top || position!=clock || atmosphere!==weather
        if (!moved && !geometry &&
            active==playing && art==sources && (pending || (if(pair) pets!=null else wall!=null && prepared==art))) return
        duo=pair; sight=focusX; index=selected; music=player
        textEdge=edge
        clock=position; dock=top
        weather=atmosphere
        motion=animate; active=playing
        if (sources!=art) {
            revision++
            art=sources
            pending=false
        }
        if (moved) followSelection()
        if (playing && (if (duo) pets!=null else wall!=null && prepared==art)) {
            if (geometry || (!duo && moved)) mist.refresh()
            else if (resumed) mist.resume()
        } else if (!playing && (geometry || (!duo && moved))) mist.cancel()
        schedule()
    }

    private fun followSelection() {
        // The previous blink or weather frame may be far in the past. Consume
        // that idle interval before starting a new turn or tile movement.
        if (last!=0L && running()) advance(SystemClock.uptimeMillis())
        pets?.look(sight,elapsed,motion)
        if (prepared==art) wall?.move(tiles,index,music,elapsed,motion)
    }

    private fun cancelNext() {
        // Pre-Jelly Bean posts via our Handler, not ViewRoot's handler.
        if (Build.VERSION.SDK_INT>=16) removeCallbacks(next) else main.removeCallbacks(next)
    }

    private fun schedule() {
        cancelNext()
        main.removeCallbacks(trim)
        if (!running()) {
            mist.pause()
            last=0L
            if(attached) main.postDelayed(trim,15_000L)
            return
        }
        if (!pending && (if(duo) pets==null else wall==null || prepared!=art)) load()
        invalidate()
    }

    private fun load() {
        val version=++revision
        val pair=duo
        val input=art
        val oldArt=prepared
        val oldTiles=tiles
        val needsWall=!pair && wall==null
        val compact=width in 1..960
        val side=if(lean || compact)128 else 192
        pending=true
        worker.execute {
            if (revision!=version) return@execute
            val result=ArrayList<BlockScene.Tile>()
            var actors: DuoScene?=null
            var newWall: BlockScene?=null
            try {
                if(pair) actors=DuoScene(context.applicationContext,if(lean || compact)2 else 1)
                else {
                    for(source in input.ifEmpty { listOf(StoryArt("")) }) {
                        if (revision!=version) return@execute
                        val cached=oldTiles.getOrNull(oldArt.indexOf(source))
                        if (cached!=null) { result.add(cached); continue }
                        // The shelf has already resolved overrides. A wide custom picture is
                        // not a generic TV banner. A player outside the shelf can lack artwork.
                        val original=source.back?.takeUnless { it.isRecycled }
                        val name=source.name
                        val wide=source.front==null && (original==null || original.width>original.height*1.45f)
                        val custom=wide && name.isNotEmpty() && (CustomIcons.cachedPresence(name) ?: CustomIcons.has(name))
                        val library=wide && !custom && name.isNotEmpty() && IconLibrary.uses(name) && IconLibrary.has(name)
                        val loaded=if(original==null && name.isNotEmpty()) runCatching {
                            if(custom) CustomIcons.load(name) else if(library) IconLibrary.load(name) else null
                        }.getOrNull() else null
                        val mark=if (loaded==null && wide && name.isNotEmpty() && (original==null || (!custom && !library)))
                            packageIcon(context,name,side) else null
                        val back=loaded ?: mark ?: original ?: fallback(context)
                        val f=runCatching { MagicAppView.face(back,source.front,source.area,side,1,custom) }
                            .getOrElse { MagicAppView.face(fallback(context),null,null,side,1) }
                        result.add(BlockScene.Tile(f))
                    }
                    // Create the light bitmap and its canvas away from the UI thread.
                    if (needsWall && revision==version) newWall=BlockScene()
                }
            } catch (_: OutOfMemoryError) {
                // Retain the last good frame on budget TVs. Retry on the next bind.
            } catch (_: RuntimeException) {
                // An app package may have disappeared during the icon lookup.
            }
            main.post {
                if (revision!=version) return@post
                pending=false
                if (!attached) return@post
                if (pair && actors!=null) {
                    pets=actors; pets?.look(sight,elapsed,false)
                } else if(!pair && result.size==input.size.coerceAtLeast(1)) {
                    wall=wall ?: newWall ?: return@post
                    prepared=input; tiles=result
                    followSelection()
                }
                if (pets!=null || wall!=null) {
                    if (running()) mist.refresh() else mist.cancel()
                }
                invalidate()
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached=true; schedule()
    }
    override fun onDetachedFromWindow() {
        attached=false
        schedule(); clear()
        super.onDetachedFromWindow()
    }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (attached) { if (running()) mist.resume(); schedule() }
    }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView,visibility)
        if (attached) { if (running()) mist.resume(); schedule() }
    }
    private fun advance(now: Long) {
        if(last!=0L) elapsed+=(now-last).coerceIn(0L,if(duo) Long.MAX_VALUE else 180L)
        last=now
    }
    override fun onDraw(c: Canvas) = render(c,false)
    private fun render(c: Canvas,sample:Boolean) {
        val moving=!sample && motion && running()
        if(moving) {
            advance(SystemClock.uptimeMillis())
        } else if (!sample) last=0L
        c.save(); c.scale(width/1440f,height/810f)
        val pair=pets
        val blocks=wall
        val weatherMs=if(motion) elapsed else 0L
        if (blocks!=null) {
            blocks.draw(c,elapsed,clock,dock,textEdge,weather,weatherMs)
        } else if (pair!=null) {
            // The tabletop fully covers the lower sky and its weather.
            c.save()
            c.clipRect(0f,0f,1440f,DuoScene.table(dock)+1f)
            pair.background(c)
            weather?.let {
                c.save(); c.scale(.75f,.75f); it.draw(c,weatherMs); c.restore()
            }
            c.restore()
            pair.draw(c,elapsed,clock,dock,motion,textEdge)
        } else c.drawColor(if(duo) 0xffbeddfa.toInt() else 0xff0b1020.toInt())
        c.restore()
        if(!moving) return
        var delay=pair?.delay(elapsed) ?: blocks?.delay(elapsed) ?: 0L
        val skyDelay = weather?.let { if (it is MagicWeatherLayer && it.count==0) (if(duo) 240L else 160L) else 66L }
        if (skyDelay!=null && (delay==0L || delay>skyDelay)) delay=skyDelay
        cancelNext()
        if(delay==0L) last=0L
        if(delay>0) {
            val interval=if(lean) maxOf(80L,delay) else delay
            // Align activity with vsync rather than adding a message-loop wait to every frame.
            if (Build.VERSION.SDK_INT>=16) postOnAnimationDelayed(next,interval-12L)
            else main.postDelayed(next,interval)
        }
    }
}
