package app.orchard.tv.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.orchard.tv.R

/** User-visible special access screens, in the order visited by one-touch setup. */
internal enum class LocalSetupPage(val label: Int, val purpose: Int, val access: LocalAccess? = null) {
    Guard(R.string.local_guard_access, R.string.local_purpose_guard, LocalAccess.HomeGuard),
    Notifications(R.string.cc_setup_revival_where, R.string.local_purpose_notifications, LocalAccess.Notifications),
    Overlay(R.string.halo_setup_overlay, R.string.local_manual_overlay_hint, LocalAccess.Overlay),
    Battery(R.string.local_setup_battery, R.string.local_manual_background_hint, LocalAccess.Battery),
    BrightnessSettings(R.string.local_permissions_brightness, R.string.local_manual_system_hint, LocalAccess.Brightness),
    Usage(R.string.halo_setup_usage, R.string.local_manual_usage_hint, LocalAccess.Usage),
    Autostart(R.string.local_vendor_autostart, R.string.local_purpose_autostart),
    AssociatedStartup(R.string.local_vendor_associated, R.string.local_purpose_associated);

    val vendorStartup: Boolean get() = this == Autostart || this == AssociatedStartup

    private fun startupAccess(context: Context): LocalAccess? = when (this) {
        Autostart -> if (LocalAccess.AutoStart.applies(context)) LocalAccess.AutoStart
            else LocalAccess.CoocaaAutoStart.takeIf { it.applies(context) }
        AssociatedStartup -> LocalAccess.AssociatedStart.takeIf { it.applies(context) }
        else -> null
    }

    fun canEnableStartupByAdb(context: Context): Boolean =
        startupAccess(context)?.let { LocalAccess.mayRequest(context, it) } == true

    fun applies(context: Context): Boolean = when (this) {
        Notifications -> LocalSetupServices.listener(context) != null
        else -> access?.applies(context) ?: true
    }

    fun granted(context: Context, coocaaStartup: Boolean? = null): Boolean? = when (this) {
        Guard -> LocalSetupServices.guardEnabled(context)
        Notifications -> LocalSetupServices.listenerEnabled(context)
        Autostart, AssociatedStartup -> when (val startup = startupAccess(context)) {
            LocalAccess.CoocaaAutoStart -> coocaaStartup
            else -> startup?.allowed(context)
        }
        else -> access?.allowed(context)
    }

    fun atTarget(context: Context, enable: Boolean, coocaaStartup: Boolean? = null): Boolean {
        if (this == Guard && !enable) return LocalSetupServices.guardListed(context) == false && !LocalSetupServices.guardConnected()
        return granted(context, coocaaStartup) == enable
    }

    fun stateText(context: Context, coocaaStartup: Boolean? = null): Int =
        stateTextFor(context, granted(context, coocaaStartup))

    // The label and the text color describe one reading, even if the service
    // binds while the permission page is being drawn.
    fun stateTextFor(context: Context, enabled: Boolean?): Int {
        return when {
            enabled == true && this == Guard -> if (LocalSetupServices.guardConnected()) R.string.halo_setup_guard_bound else R.string.local_setup_guard_waiting
            enabled == true -> R.string.local_permissions_granted
            vendorStartup -> when {
                !canEnableStartupByAdb(context) -> R.string.local_setup_vendor_state
                enabled == null -> R.string.local_coocaa_check
                else -> R.string.local_setup_batch_available
            }
            this == Guard && enabled == false && LocalAccess.mayRequest(context, LocalAccess.HomeGuard) -> R.string.local_setup_batch_available
            this == Guard && enabled == false && LocalSetupServices.canRestoreGuard(context) -> R.string.local_setup_can_restore
            this == Notifications && enabled == false && LocalAccess.mayRequest(context, LocalAccess.Notifications) -> R.string.local_setup_batch_available
            needsExternalGuide(context) -> if (enabled == false) R.string.local_setup_off_no_page else R.string.local_setup_no_system_page
            enabled == false && access != null && LocalAccess.mayRequest(context, access) -> R.string.local_setup_batch_available
            else -> R.string.halo_setup_manual
        }
    }

    fun needsExternalGuide(context: Context): Boolean = (this == Guard || this == Notifications) &&
        intents(context).none { GuardSetupHelp.verifiedSettingsActivity(context, it) != null }

    fun intents(context: Context): List<Intent> {
        val own = Uri.fromParts("package", context.packageName, null)
        return when (this) {
            Guard -> buildList {
                if (Build.VERSION.SDK_INT >= 26) add(Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
                    .putExtra(Intent.EXTRA_COMPONENT_NAME, LocalSetupServices.guardComponent(context).flattenToString()))
                add(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            Notifications -> buildList {
                val component = LocalSetupServices.listener(context) ?: return emptyList()
                if (Build.VERSION.SDK_INT >= 30) {
                    add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString()))
                }
                add(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
            Overlay -> listOf(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, own), Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            Battery -> listOf(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            BrightnessSettings -> listOf(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, own), Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS))
            Usage -> listOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, own), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            Autostart -> listOfNotNull(GuardSetupHelp.autostartIntent(context))
            AssociatedStartup -> listOfNotNull(VendorStartupPage.Tcl.resolve(context))
        }
    }

}
