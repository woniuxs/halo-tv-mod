package app.orchard.tv.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import app.orchard.tv.wallpaper.DesktopText
import app.orchard.tv.wallpaper.DesktopText.Area
import app.orchard.tv.wallpaper.Wallpapers

/** Use the actual transformed text bounds. Never follow a scroll or the clock's flight into the saver. */
internal class HeaderBounds(private val settled: () -> Boolean) {
    var time by mutableStateOf<Area?>(null)
    var date by mutableStateOf<Area?>(null)
    var greeting by mutableStateOf<Area?>(null)
    var weather by mutableStateOf<Area?>(null)
    var metrics by mutableStateOf<Area?>(null)
    var toolbar by mutableStateOf<Area?>(null)
    val clock get() = time?.including(date) ?: date ?: greeting ?: weather

    private fun Modifier.observe(update: (Area) -> Unit) = onGloballyPositioned { child ->
        if (!settled()) return@onGloballyPositioned
        val root = child.findRootCoordinates()
        val bounds = root.localBoundingBoxOf(child, clipBounds = false)
        val w = root.size.width
        val h = root.size.height
        if (!bounds.isEmpty && w > 0 && h > 0) {
            update(Area(bounds.left / w, bounds.top / h, bounds.right / w, bounds.bottom / h))
        }
    }

    val metricsModifier = Modifier.observe { metrics = it }
    val toolbarModifier = Modifier.observe { toolbar = it }
    val timeModifier = Modifier.observe { time = it }
    val dateModifier = Modifier.observe { date = it }
    val greetingModifier = Modifier.observe { greeting = it }
    val weatherModifier = Modifier.observe { weather = it }
}

/** Home and its low-resolution glass are already cropped to the displayed canvas. No readback here. */
@Composable
internal fun headerInk(
    mode: Int, bounds: HeaderBounds?, fallbackAnchor: Int, poster: ImageBitmap?,
    wallpaper: String, moving: Boolean, live: LiveFilm,
): DesktopText.Zones {
    if (mode != DesktopText.AUTO) return remember(mode) { DesktopText.fixed(mode) }
    val area = bounds?.clock
    val weather = bounds?.weather
    val metrics = bounds?.metrics
    val toolbar = bounds?.toolbar
    val initial = remember(poster, area, weather, metrics, toolbar, fallbackAnchor) {
        DesktopText.samples(poster?.asAndroidBitmap(), area, weather, metrics, toolbar, fallbackAnchor)
    }
    if (!moving) return remember(initial) { DesktopText.colors(initial) }
    // Changing metric widths must not reset the clock's video hysteresis, or panels
    // cause a visible flash. Read the latest geometry inside the existing collector.
    // Allow initially missing zones to take the poster's contrast once measured.
    val placed = (if (area != null) 1 else 0) or (if (weather != null) 2 else 0) or
        (if (metrics != null) 4 else 0) or (if (toolbar != null) 8 else 0)
    var result by remember(wallpaper, poster, bounds, placed) { mutableStateOf(DesktopText.colors(initial)) }
    LaunchedEffect(wallpaper, poster, bounds, placed, live) {
        val filter = DesktopText.StableZones(initial)
        // Observe distinct, already-produced samples only. A frozen poster counts once.
        snapshotFlow {
            if (wallpaper == Wallpapers.LIVE) {
                val id = live.film?.id
                live.headerSample?.takeIf { it.first == id }?.second ?:
                    Wallpapers.clipGlass?.takeIf { it.first == id }?.second?.asAndroidBitmap()
            } else Wallpapers.filmFrost?.asAndroidBitmap()
        }.collect { glass ->
            if (glass != null && !glass.isRecycled) {
                val samples = DesktopText.samples(glass, bounds?.clock, bounds?.weather, bounds?.metrics,
                    bounds?.toolbar, fallbackAnchor)
                result = filter.update(samples, android.os.SystemClock.elapsedRealtime())
            }
        }
    }
    return result
}
