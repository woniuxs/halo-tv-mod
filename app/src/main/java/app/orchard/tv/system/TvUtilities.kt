package app.orchard.tv.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.Settings
import app.orchard.tv.R
import app.orchard.tv.ui.theme.Glyph

internal object TvUtilities {
    // 5.0 semantics: request the firmware menu once, only after explicit confirmation.
    // It is the TV that offers and performs the actions. Never send a power key or launch
    // a guessed shutdown/reboot activity if the menu is unavailable.
    fun showPowerMenu(service: AccessibilityService?): Boolean {
        if (Build.VERSION.SDK_INT < 21 || service == null) return false
        return runCatching {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
        }.getOrDefault(false)
    }

    enum class PowerEntry(val title: Int, val symbol: Glyph, val accent: Int) {
        Menu(R.string.halo_power_continue, Glyph.HaloPower, 0xFFED4B57.toInt()),
        Setup(R.string.cc_setup_title, Glyph.Shield, 0xFF6252D8.toInt())
    }

    private fun trusted(context: Context, info: ActivityInfo): Boolean {
        val app = info.applicationInfo ?: return false
        return info.exported && info.enabled && app.enabled && info.packageName != context.packageName &&
            app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0 &&
            (info.permission.isNullOrEmpty() || context.checkCallingOrSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED)
    }

    private fun resolve(context: Context, intent: Intent): Intent? = runCatching {
        val match=context.packageManager.queryIntentActivities(intent,PackageManager.MATCH_DEFAULT_ONLY)
            .firstOrNull{it.activityInfo?.let{a->trusted(context,a)}==true}?.activityInfo ?:return@runCatching null
        Intent(intent).setClassName(match.packageName,match.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }.getOrNull()

    // Short-lived per-activity state. Only a protected mount broadcast can start
    // a check. Never open a chooser, walk storage or claim the device.
    class MountNotices {
        private val seen = mutableMapOf<String, Long>()
        private var next = 0L
        private var last = -5000L
        fun begin(intent: Intent, sticky: Boolean): Long? {
            val path = intent.data?.takeIf { it.scheme == "file" }?.path?.trimEnd('/') ?: return null
            if (path.isEmpty()) return null
            if (intent.action != Intent.ACTION_MEDIA_MOUNTED) {
                seen.remove(path)
                return null
            }
            if (sticky || path in seen) return null
            return (++next).also { seen[path] = it }
        }
        fun visible(ticket: Long, now: Long): Boolean {
            if (ticket !in seen.values || now - last < 1800L) return false
            last = now
            return true
        }
        fun reset() = seen.clear()
    }

    /** Worker thread only. SD cards and vendor-specific disks may share this broadcast. */
    fun mountText(context: Context, intent: Intent): Int? = runCatching {
        val path = intent.data?.path ?: return@runCatching null
        val file = java.io.File(path)
        val usbPath = path.contains("usb", true) || path.contains("udisk", true)
        val volume = if (Build.VERSION.SDK_INT >= 24) {
            val manager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
            manager.getStorageVolume(file)
        } else null
        val ready = when {
            Build.VERSION.SDK_INT >= 24 && volume != null ->
                readable(volume.isRemovable, volume.isEmulated, volume.state)
            Build.VERSION.SDK_INT >= 21 -> readable(Environment.isExternalStorageRemovable(file),
                Environment.isExternalStorageEmulated(file), Environment.getExternalStorageState(file))
            else -> usbPath && file.isDirectory
        }
        if (!ready) return@runCatching null
        val usb = usbPath || runCatching {
            val devices = (context.getSystemService(Context.USB_SERVICE) as android.hardware.usb.UsbManager).deviceList.values
            devices.any { device -> device.deviceClass == android.hardware.usb.UsbConstants.USB_CLASS_MASS_STORAGE ||
                (0 until device.interfaceCount).any { device.getInterface(it).interfaceClass == android.hardware.usb.UsbConstants.USB_CLASS_MASS_STORAGE } }
        }.getOrDefault(false)
        if (usb) R.string.home_usb_ready else R.string.home_disk_ready
    }.getOrNull()

    fun mediaFilter() = IntentFilter().apply {
        addAction(Intent.ACTION_MEDIA_MOUNTED)
        addAction(Intent.ACTION_MEDIA_UNMOUNTED)
        addAction(Intent.ACTION_MEDIA_EJECT)
        addAction(Intent.ACTION_MEDIA_REMOVED)
        addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
        addDataScheme("file")
    }

    internal fun readable(removable: Boolean, emulated: Boolean, state: String): Boolean =
        removable && !emulated && (state == Environment.MEDIA_MOUNTED || state == Environment.MEDIA_MOUNTED_READ_ONLY)

    /** Android also reports SD cards as removable. Never infer a physical USB port from an input device. */
    fun mounted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 24) return false
        return runCatching {
            val storage = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
            storage.storageVolumes.any { readable(it.isRemovable, it.isEmulated, it.state) }
        }.getOrDefault(false)
    }

    private val nativePlayers = listOf(
        ComponentName("com.xiaomi.mitv.mediaexplorer", "com.xiaomi.mitv.mediaexplorer.NewScraperMainEntryActivity"),
        ComponentName("com.tcl.ui_mediaCenter", "com.tcl.ui_mediaCenter.main.MainActivity"),
    )
    private val explorers = listOf("com.xiaomi.mitv.mediaexplorer", "com.tcl.ui_mediaCenter",
        "com.android.documentsui", "com.google.android.documentsui",
        "com.android.filemanager", "com.android.tv.filemanager", "com.droidlogic.filebrowser")

    data class StorageEntry(val intent: Intent, val settingsOnly: Boolean = false)
    fun storage(context: Context): StorageEntry? {
        val pm = context.packageManager
        for (native in nativePlayers) {
            if (runCatching { trusted(context, pm.getActivityInfo(native, 0)) }.getOrDefault(false)) {
                return StorageEntry(Intent(Intent.ACTION_MAIN).setComponent(native)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
            }
        }
        // Prefer a leanback launcher, then the standard system DocumentsUI roots.
        for (pkg in explorers) {
            val entry = runCatching {
                val tv = if (Build.VERSION.SDK_INT >= 21) pm.getLeanbackLaunchIntentForPackage(pkg) else null
                val launch = tv ?: pm.getLaunchIntentForPackage(pkg) ?: return@runCatching null
                val component = launch.component ?: return@runCatching null
                if (component.packageName == pkg && trusted(context, pm.getActivityInfo(component, 0))) launch else null
            }.getOrNull()
            if (entry != null) return StorageEntry(entry.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        resolve(context, Intent("android.provider.action.BROWSE").addCategory(Intent.CATEGORY_DEFAULT)
            .setType("vnd.android.document/directory"))?.let { return StorageEntry(it) }
        return resolve(context, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))?.let { StorageEntry(it, true) }
    }
}
