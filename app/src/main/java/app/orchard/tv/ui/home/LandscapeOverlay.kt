package app.orchard.tv.ui.home

import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import androidx.core.graphics.withScale
import androidx.core.graphics.withTranslation
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.system.Landscapes
import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.wallpaper.Wallpapers
import app.orchard.tv.weather.Weather
import kotlinx.coroutines.delay
import kotlin.math.sin

@Composable
internal fun LandscapeOverlay(id: String, paused: Boolean, clockPosition: Int, lastInput: () -> Long) {
    val linked = AerialSettings.builtinWeather
    val report = if (linked) Weather.now else null
    val sky = report?.kind?.name
    val sea = id == Landscapes.SEA
    if (!sea && !Landscapes.quiet(id) && report == null) return
    val effect = MagicSky.forReport(report)
    var scene by remember(id, sky) { mutableIntStateOf(if (sea) Landscapes.variant(id, sky) else -1) }
    if (sea) LaunchedEffect(id, sky) {
        while (true) {
            scene = Landscapes.variant(id, sky)
            delay(60_000L - System.currentTimeMillis().mod(60_000L))
        }
    }
    if (sea || id == Landscapes.FIRE) LaunchedEffect(id,scene,clockPosition) { Wallpapers.refreshScene(id) }
    val lean = AerialSettings.lowEnd || ResourceBudget.current == ResourceBudget.SMALL
    val weather = remember(effect, lean, scene, clockPosition) {
        effect?.let { MagicWeatherLayer(it, lean, clockPosition, .78f, scene) }
    }
    // Rain and snow replace glints particles. No second redraw loop.
    val glints = remember(id, scene, effect, lean, clockPosition) {
        if (id != Landscapes.SEA || lean || effect == MagicSky.Rain || effect == MagicSky.Snow) null
        else SeaGlints(scene, clockPosition)
    }
    val quiet = remember(id, clockPosition, lean, effect) {
        when {
            lean -> null
            id == Landscapes.FIRE -> CampLights(clockPosition == 2)
            id == Landscapes.LETTER && effect != MagicSky.Rain && effect != MagicSky.Snow -> YarnSnow(clockPosition == 2)
            else -> null
        }
    }
    if (weather == null && glints == null && quiet == null) return
    var elapsed by remember(id) { mutableLongStateOf(0L) }
    val recentInput by rememberUpdatedState(lastInput)
    LaunchedEffect(paused, lean, effect, id) {
        if (!paused && !lean) {
            var last = SystemClock.uptimeMillis()
            while (true) {
                delay(when {
                    effect == MagicSky.Rain -> 50L
                    quiet != null -> if (id == Landscapes.FIRE) 64L else 100L
                    id == Landscapes.SEA && weather == null -> 115L
                    weather?.count == 0 && glints == null -> 350L
                    else -> 80L
                })
                val now = SystemClock.uptimeMillis()
                // Keep the last painted frame during key bursts. Never catch up with a jump.
                val wait = recentInput() + 320L - now
                if (wait > 0L) {
                    delay(wait)
                    last = SystemClock.uptimeMillis()
                    continue
                }
                elapsed += (now - last).coerceIn(0L, 125L)
                last = now
            }
        }
    }
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val canvas = drawContext.canvas.nativeCanvas
        glints?.draw(canvas, elapsed, size.width, size.height)
        quiet?.draw(canvas, elapsed, size.width, size.height, lastInput())
        if (weather != null) {
            canvas.save()
            canvas.scale(size.width / 1920f, size.height / 1080f)
            weather.draw(canvas, elapsed)
            canvas.restore()
        }
    }
}

/** Only the small highlights on the water move. Mountains, sky and reflections are baked once. */
internal class SeaGlints(scene: Int, clock: Int) {
    private val center = Landscapes.sunX(scene, clock)
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xfff2f9ff.toInt()
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.25f
    }
    fun draw(canvas: Canvas, ms: Long, width: Float, height: Float) {
        val time = ms / 1000f
        canvas.save()
        canvas.scale(width / 1280f, height / 720f)
        for (i in 0 until 29) {
            val u = center + (i * 109 % 134) - 67 + 6 * sin(time + i)
            val v = 415f + (i * 29 % 64)
            pen.alpha = (69 + 66 * sin(time * 1.67f + i)).toInt()
            canvas.drawLine(u, v, u + 4f + (i * 73 % 11), v, pen)
        }
        canvas.restore()
    }
}

/** The original 1920x1080 artwork is baked offline. One weather clock drives the small
 * highlights only while the desktop is exposed. Low-memory devices keep the artwork. */
private interface SceneLight {
    fun draw(c: Canvas, elapsed: Long, w: Float, h: Float, lastKey: Long)
}

private class CampLights(centered: Boolean) : SceneLight {
    private val x = if (centered) 1470f else 1372f
    private val moon = if (centered) 437f else 1220f
    private val glow = Paint().apply {
        shader = android.graphics.RadialGradient(0f, 0f, 1f, 0xffffab39.toInt(),
            0x00ff6319, android.graphics.Shader.TileMode.CLAMP)
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val path = android.graphics.Path()
    override fun draw(c: Canvas, elapsed: Long, w: Float, h: Float, lastKey: Long) {
        val t = (elapsed % 3600000L)*.001f
        c.withScale(w / 1920f, h / 1080f) {
            val flicker = sin(t*6f)*.54f + sin(t*11.7f+2)*.3f + sin(t*17.3f)*.16f
            c.withTranslation(x, 619f) {
                scale(318f,284f)
                glow.alpha = (53 + 28*flicker).toInt()
                drawCircle(0f,0f,1f,glow)
            }
            // Inner tongues vary independently. Leave the logs, peaks and tent sharp.
            p.color = 0xffffef96.toInt()
            for (i in 0..6) {
                val u = x + (i - 3)*25f
                val v = 618f + 9f*sin(i*3.7f)
                val height = 63f + 22f*sin(t*4.5f+i*2.3f) + 16f*flicker
                val tip = u + 17f*sin(t*3.9f+i)
                p.alpha = (65 + 25*sin(5f*t+i)).toInt()
                path.rewind()
                path.moveTo(u-15,v)
                path.cubicTo(u-21,v-18,u+13,v-height*.62f,tip,v-height)
                path.cubicTo(tip+9,v-height*.4f,u+21,v-22,u+15,v)
                path.quadTo(u,v+16,u-15,v)
                c.drawPath(path,p)
            }
            p.color = 0xffffb151.toInt()
            for (i in 0 until 32) {
                val period = 1570 + i*71
                val a = ((elapsed + i*1297L) % period).toFloat()/period
                val u = x + i*73%224-112 + a*(28+44*sin(t*1.72f+i))
                val v = 659f - a*(168f+i*83%228)
                p.alpha = (218*sin(a*3.14159f)).toInt()
                p.strokeWidth = 1.4f + i%3
                c.drawLine(u,v,u-1.5f,v+2+i%4,p)
            }
            p.color = 0xffffedda.toInt()
            p.strokeWidth = 1.4f
            for (i in 0 until 17) {
                val u = moon - 51 + i*83%101 + 8*sin(t*.7f+i)
                val v = 535f + i*37%116
                p.alpha = (49 + 47*sin(t*1.5f+i)).toInt()
                c.drawLine(u,v,u+7+i%16,v,p)
            }
        }
    }
}

private class YarnSnow(private val centered: Boolean) : SceneLight {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1 }
    override fun draw(c: Canvas, elapsed: Long, w: Float, h: Float, lastKey: Long) {
        val t = (elapsed % 3600000L)*.001f
        c.withScale(w / 1920f, h / 1080f) {
            for (i in 0 until 35) {
                val period = 11500 + i*431
                val progress = ((elapsed + i*4861L) % period).toFloat() / period
                val x = i*643%1920 + 18*sin(i+t*.8f)
                val y = progress*820-12
                val nearClock = y < 443 && if (centered) x in 530f..1390f else x < 762
                pen.alpha = ((if (nearClock) 38 else 163)*sin(progress*3.14159f)).toInt()
                c.drawCircle(x,y,1.45f + (i%5)*.74f,pen)
            }
            // Let the last key lift a little snow off the wool. No extra frame timer.
            val since = SystemClock.uptimeMillis() - lastKey
            if (lastKey > 0 && since in 320L..1130L) {
                val f = (since - 320L)/810f
                pen.alpha = (186*sin(f*3.14159f)).toInt()
                for (i in 0..8) {
                    val x = 306f + 147f*f + (i-4)*f*53
                    c.drawCircle(x,634f - (85 + i*37%102)*f*(2-f),2f+i%3,pen)
                }
            }
        }
    }
}
