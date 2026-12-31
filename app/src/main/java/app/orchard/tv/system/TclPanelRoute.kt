package app.orchard.tv.system

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager

/** Physical Input and Control Center must agree on who owns the picker. */
internal object TclPanelRoute {
    fun find(context: Context): Intent? {
        val pm = context.packageManager
        val systemUi = pm.hasSystemFeature("com.tcl.software.systemui_custom_tv_source")
        val primary = if (systemUi) {
            Intent("com.tcl.tvstatusbar.action.SHOW_WINDOW").setPackage("com.android.systemui")
                .putExtra("TvStatusBar_Type", "Source").putExtra("TvStatusBar_StartFrom", "input")
        } else Intent("com.tcl.insrc.SHOW_WINDOW").setPackage("com.tcl.settings")
        if (runCatching { pm.resolveService(primary, 0) }.getOrNull() != null) return primary
        // TCL 65C715 and related firmware host this service in the system TV APK.
        // Leave SystemUI-based models and their existing fallback chain alone.
        if (systemUi) return null
        val fallback = Intent("com.tcl.insrc.SHOW_WINDOW").setPackage("com.tcl.tv")
        val service = runCatching { pm.resolveService(fallback, 0)?.serviceInfo }.getOrNull() ?: return null
        val owner = service.applicationInfo ?: return null
        if (!owner.enabled || !service.enabled || !service.exported || service.packageName != fallback.`package` ||
            (owner.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) == 0) return null
        val permission = service.permission
        if (!permission.isNullOrEmpty() && context.checkCallingOrSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return null
        return fallback
    }
}
