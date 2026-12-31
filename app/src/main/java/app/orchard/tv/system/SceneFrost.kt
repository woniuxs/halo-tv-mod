package app.orchard.tv.system

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.View
import app.orchard.tv.wallpaper.BoxBlur
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** At rest, record the wallpaper alone, without clock, Dock, user names or controls.
 * One 144 x 81 sample replaces full-screen readback in the first scrolling frame. */
internal class SceneFrost(private val source: View, private val render: (Canvas) -> Unit) {
    private companion object {
        val io by lazy { ThreadPoolExecutor(0,1,8,TimeUnit.SECONDS,LinkedBlockingQueue<Runnable>()) }
        const val W=144
        const val H=81
        // Owned by the one blur worker. Both buffers go away on its idle timeout.
        val buffers = object : ThreadLocal<Pair<IntArray, IntArray>>() {
            override fun initialValue() = IntArray(W*H) to IntArray(W*H)
        }
    }
    var publish: ((Bitmap)->Unit)?=null
    private val ui=Handler(Looper.getMainLooper())
    @Volatile private var ticket=0
    private var ready=false
    private var stale=true
    // Only a change in the scene needs a new software raster. A round trip
    // through the grid can reuse the last published sample.
    fun resume() { if (stale) refresh() }
    fun pause() {
        ticket++
        ui.removeCallbacks(sample)
    }
    private val sample=Runnable {
        if (publish==null || source.width<=0 || source.height<=0 ||
            source.windowVisibility!=View.VISIBLE || !source.isShown) return@Runnable
        val token=ticket
        val bitmap=runCatching {
            Bitmap.createBitmap(W,H,Bitmap.Config.ARGB_8888).also { b ->
                val canvas=Canvas(b)
                canvas.scale(W.toFloat()/source.width,H.toFloat()/source.height)
                render(canvas)
            }
        }.getOrNull() ?: return@Runnable
        io.execute {
            val success=runCatching {
                if(token!=ticket) return@runCatching false
                val (pixels, scratch) = checkNotNull(buffers.get())
                bitmap.getPixels(pixels,0,W,0,0,W,H)
                BoxBlur.apply(pixels, W, H, 5, passes = 3, workspace = scratch)
                bitmap.setPixels(pixels,0,W,0,0,W,H)
                true
            }.getOrDefault(false)
            ui.post {
                val callback=publish
                if(success && token==ticket && callback!=null && source.windowToken!=null) {
                    ready=true
                    stale=false
                    callback(bitmap)
                } else bitmap.recycle()
            }
        }
    }
    fun refresh(delay: Long=420L) {
        stale=true
        if (publish==null) return
        ticket++
        ui.removeCallbacks(sample)
        ui.postDelayed(sample,if(ready) delay else 90L)
    }
    fun cancel() {
        ticket++
        ui.removeCallbacks(sample)
        ready=false
        stale=true
    }
}
