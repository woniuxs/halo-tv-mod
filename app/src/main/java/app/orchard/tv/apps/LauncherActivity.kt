package app.orchard.tv.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings

internal data class LauncherActivity(val info: ActivityInfo, val category: String?) {
    val leanback: Boolean get() = category == LEANBACK

    companion object {
        const val LEANBACK = "android.intent.category.LEANBACK_LAUNCHER"

        /** Keep launcher priority and package order, but do not let an inaccessible Leanback
         * activity hide a working entry from the same package. If none is accessible, retain
         * the first for existing device-specific fallback handling. No extra package scans. */
        fun record(context: Context, found: MutableMap<String, LauncherActivity>, info: ActivityInfo?, category: String) {
            val pkg = info?.packageName?.takeIf { it.isNotBlank() } ?: return
            if (info.name.isNullOrBlank()) return
            val first = found[pkg]
            if (first == null || (!accessible(context, first.info) && accessible(context, info))) {
                found[pkg] = LauncherActivity(info, category)
            }
        }

        private fun accessible(context: Context, entry: ActivityInfo): Boolean =
            entry.enabled && entry.exported && entry.applicationInfo?.enabled == true &&
                (entry.permission.isNullOrEmpty() || runCatching {
                    context.checkCallingOrSelfPermission(entry.permission) == PackageManager.PERMISSION_GRANTED
                }.getOrDefault(false))

        /** The selected firmware tile can be a second settings app (#172). Never redirect that
         * tile to generic Android Settings, or replace a dedicated OEM panel with it. */
        fun distinctSettingsTile(context: Context, selected: Intent?): Intent? {
            val component = selected?.component ?: return null
            if (selected.action != Intent.ACTION_MAIN ||
                (!selected.hasCategory(LEANBACK) && !selected.hasCategory(Intent.CATEGORY_LAUNCHER))) return null
            return runCatching {
                val pm = context.packageManager
                val default = pm.resolveActivity(Intent(Settings.ACTION_SETTINGS), 0)?.activityInfo ?: return null
                if (default.packageName == component.packageName) return null
                val entry = pm.getActivityInfo(component, 0)
                val system = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
                if (!accessible(context, entry) || entry.applicationInfo.flags and system == 0) return null
                selected
            }.getOrNull()
        }
    }
}
