package app.orchard.tv.wallpaper

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import kotlin.math.roundToInt

/** Backdrop textures can be scaled at draw time independently of text and the app grid. */
internal fun wallpaperBitmapSize(context: Context, w: Int, h: Int, static: Boolean = false): Pair<Int, Int> {
    val edge = maxOf(w, h)
    if (edge <= 1920) return w to h
    val memory = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val lowRam = Build.VERSION.SDK_INT >= 19 && memory.isLowRamDevice
    return wallpaperBitmapSize(w, h, memory.memoryClass, lowRam, static)
}

internal fun wallpaperBitmapSize(w: Int, h: Int, memoryClass: Int, lowRam: Boolean, static: Boolean): Pair<Int, Int> {
    val hdMemoryClass = if (static) 256 else 192
    // Large displays do not require 8K buffers. Avoid a sudden jump from 2 to 8 megapixels.
    val cap = when {
        lowRam || memoryClass <= hdMemoryClass -> 1920
        memoryClass < 384 -> 2560
        else -> 3840
    }
    return fitWallpaperBitmap(w, h, cap)
}

private fun fitWallpaperBitmap(w: Int, h: Int, maxEdge: Int): Pair<Int, Int> {
    val edge = maxOf(w, h)
    if (edge <= maxEdge) return w to h
    val ratio = maxEdge.toDouble() / edge
    return (w * ratio).roundToInt().coerceAtLeast(1) to (h * ratio).roundToInt().coerceAtLeast(1)
}

/** One lower-resolution retry covers every allocation in a wallpaper bake, not just decoding. */
internal inline fun <T> retryWallpaperAllocation(
    w: Int, h: Int, onRetry: (Int, Int) -> Unit, render: (Int, Int) -> T,
): T = try {
    render(w, h)
} catch (error: OutOfMemoryError) {
    val (smallerW, smallerH) = fitWallpaperBitmap(w, h, (maxOf(w, h) / 2).coerceIn(1, 1920))
    if (smallerW == w && smallerH == h) throw error
    onRetry(smallerW, smallerH)
    render(smallerW, smallerH)
}

/** Keep the previous slide when a photo is broken or even the smaller decode cannot fit. */
internal inline fun <T> wallpaperPictureOrNull(
    w: Int, h: Int, onFailure: (Throwable) -> Unit, render: (Int, Int) -> T?,
): T? = try {
    retryWallpaperAllocation(w, h, { _, _ -> }, render)
} catch (cancelled: java.util.concurrent.CancellationException) {
    throw cancelled
} catch (error: OutOfMemoryError) {
    onFailure(error)
    null
} catch (error: Exception) {
    onFailure(error)
    null
}
