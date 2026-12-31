package app.orchard.tv.system

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import app.orchard.tv.R

internal enum class DeviceCapacityDisplay(val position: Int, val label: Int) {
    Detailed(1, R.string.weather_detailed_display),
    Compact(2, R.string.weather_simple_display),
    Off(0, R.string.device_capacity_off);

    fun withVisibility(visible: Boolean): DeviceCapacityDisplay = when {
        !visible -> Off
        this == Off -> Compact
        else -> this
    }

    companion object {
        fun fromPosition(position: Int): DeviceCapacityDisplay? = entries.firstOrNull { it.position == position }

        fun fromPreferences(position: Int, previouslyVisible: Boolean): DeviceCapacityDisplay =
            fromPosition(position) ?: Compact.withVisibility(previouslyVisible)
    }
}

internal data class DeviceCapacitySnapshot(val memory: Long, val storage: Long?) {
    companion object {
        @Suppress("DEPRECATION")
        fun read(context: Context, includeStorage: Boolean): DeviceCapacitySnapshot? {
            val memory = runCatching {
                val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                ActivityManager.MemoryInfo().also(manager::getMemoryInfo).availMem
            }.getOrNull() ?: return null
            val storage = if (includeStorage) runCatching {
                val filesystem = StatFs(Environment.getDataDirectory().path)
                if (Build.VERSION.SDK_INT >= 18) filesystem.availableBytes
                else filesystem.availableBlocks.toLong() * filesystem.blockSize
            }.getOrNull() else null
            return DeviceCapacitySnapshot(memory, storage)
        }
    }
}

internal fun DeviceCapacitySnapshot?.detailedLabel(context: Context): String = context.getString(
    R.string.home_device_capacity,
    this?.memory?.let { Formatter.formatShortFileSize(context, it) } ?: "—",
    this?.storage?.let { Formatter.formatShortFileSize(context, it) } ?: "—",
)
