package app.orchard.tv.system

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** Rendering capability never overwrites the user’s effects preferences. */
internal enum class ResourceBudget(
    val artworkMb: Long, val thumbsMb: Int, val trimAfterMs: Long,
    val focusAfterMs: Long, val parkedPlayerMs: Long,
) {
    SMALL(3, 2, 5_000, 15_000, 20_000),
    NORMAL(6, 4, 10_000, 30_000, 45_000),
    ROOMY(8, 4, 12_000, 45_000, 60_000);

    // The stream quality and decoder surface are independent from prefetching.
    fun wallpaperReadAheadMb(normalMb: Int): Int = when (this) {
        SMALL -> normalMb.coerceAtMost(16)
        NORMAL -> normalMb.coerceAtMost(32)
        ROOMY -> normalMb
    }

    // The muted HD picker is short lived. Keep full playback and screensaver budgets separate.
    val galleryReadAheadMb: Int get() = if (this == SMALL) 8 else 12

    // PixelCopy on a Window requires API 26. Constrained or software-rendered
    // windows also skip the extra readback and moving specular surfaces.
    fun staticGlass(hardware: Boolean, sdk: Int = Build.VERSION.SDK_INT, cores: Int = processorCount): Boolean =
        !hardware || sdk < 26 || this == SMALL || cores <= 2

    companion object {
        private val processorCount = Runtime.getRuntime().availableProcessors()
        @Volatile var current = NORMAL
            private set
        fun select(lowRam: Boolean, heapMb: Int, totalMb: Long): ResourceBudget = when {
            lowRam || heapMb <= 128 || totalMb in 1L..1799L -> SMALL
            heapMb > 256 && totalMb >= 3072 -> ROOMY
            else -> NORMAL
        }

        fun init(context: Context) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val info = ActivityManager.MemoryInfo()
            if (Build.VERSION.SDK_INT >= 16) am.getMemoryInfo(info)
            current = select(Build.VERSION.SDK_INT >= 19 && am.isLowRamDevice, am.memoryClass,
                if (Build.VERSION.SDK_INT >= 16) info.totalMem / 1048576L else 0L)
        }
    }
}
