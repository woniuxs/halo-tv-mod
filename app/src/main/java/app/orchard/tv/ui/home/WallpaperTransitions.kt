package app.orchard.tv.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import app.orchard.tv.wallpaper.ScreensaverMode
import app.orchard.tv.wallpaper.Wallpapers

/** Submit the saver's still before clearing the old video surface on a single-decoder TV. */
internal suspend fun handOffWallpaperDecoder(canStart: () -> Boolean, onHandoff: () -> Unit): Boolean {
    withFrameNanos { }
    withFrameNanos { }
    if (!canStart()) return false
    LiveFilm.onHome?.letDecoderGo()
    HomeVideo.onHome?.letDecoderGo()
    onHandoff()
    return true
}

/** A submitted frame can arrive after the playback effect has stopped waiting for it. */
@Composable
internal fun RevealWallpaperFrame(cover: Animatable<Float, *>, ready: Boolean, active: Boolean) {
    LaunchedEffect(cover, ready, active) {
        if (active && ready && cover.value < 1f) cover.snapTo(1f)
    }
}

internal fun saverTakesHorizontalKeys(mode: ScreensaverMode, wallpaper: String): Boolean = when (mode) {
    ScreensaverMode.Clock, ScreensaverMode.FlipClock -> false
    ScreensaverMode.DesktopResume -> wallpaper == Wallpapers.LIVE || Wallpapers.isVideo(wallpaper)
    else -> true
}

/** A non-video saver can cover a paused wallpaper without taking its decoder. */
internal fun saverRetainsWallpaper(mode: ScreensaverMode): Boolean = when (mode) {
    ScreensaverMode.Photos, ScreensaverMode.Bing, ScreensaverMode.Clock, ScreensaverMode.FlipClock -> true
    else -> false
}

/** Share only identical local playlists; a single selected saver must never play other uploads. */
internal fun localSaverCarriesWallpaper(wallpaper: String, videos: List<String>, single: Boolean, selected: String?): Boolean {
    return localSaverCarriesWallpaper(wallpaper, videos, single, setOfNotNull(selected))
}

internal fun localSaverCarriesWallpaper(wallpaper: String, videos: List<String>, subset: Boolean, selected: Set<String>): Boolean {
    if (videos.isEmpty()) return false
    val all = wallpaper == Wallpapers.VIDEOS
    val id = wallpaper.removePrefix(Wallpapers.VIDEO_PREFIX)
    if (!all && id !in videos) return false
    if (!subset) return all || videos.size == 1
    // A missing selection falls back in the saver's order, which may differ from the wallpaper.
    val chosen = videos.filter { it in selected }.ifEmpty { listOfNotNull(videos.singleOrNull()) }
    return if (all) chosen == videos else chosen == listOf(id)
}

/** Home can resume a compatible clip even when the saver needed its own playlist or timer. */
internal fun localWallpaperAcceptsSaverFilm(wallpaper: String, film: String): Boolean =
    wallpaper == Wallpapers.VIDEOS || wallpaper == Wallpapers.VIDEO_PREFIX + film

/** Idle-only mode waits on first entry/real input, but not when returning to an existing film. */
internal class WallpaperResumePolicy {
    private var rendered = false
    private var away = false
    fun frameRendered() { rendered = true }
    fun movingChanged(moving: Boolean): Boolean {
        if (!moving) { away = true; return false }
        return (away && rendered).also { away = false }
    }
}
