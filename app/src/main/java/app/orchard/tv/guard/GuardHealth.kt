package app.orchard.tv.guard

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import app.orchard.tv.system.GuardSetupHelp

/** An on-demand snapshot, not a new background poller or a permission grant. */
internal data class GuardHealth(
    val running: Boolean,
    val enabled: Boolean?,
    val canRestore: Boolean,
    val revivalAllowed: Boolean,
    val configured: Boolean?,
    val secureSettingsGranted: Boolean,
    /** null means the platform does not let this app inspect the restricted-settings app-op. */
    val restrictedSettingsBlocked: Boolean?,
    val otherGuardPackages: List<String>,
    val previouslyConnected: Boolean,
) {
    companion object {
        private const val HISTORY = "halo_guard_health"
        private const val CONNECTED = "ever_connected"

        fun rememberConnection(context: Context) {
            if (!GuardSetup.isUserUnlocked(context)) return
            runCatching {
                val history = context.getSharedPreferences(HISTORY, Context.MODE_PRIVATE)
                if (!history.getBoolean(CONNECTED, false)) history.edit().putBoolean(CONNECTED, true).apply()
            }
        }

        fun read(context: Context): GuardHealth {
            val me = ComponentName(context, HomeGuardService::class.java)
            val services = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                    .split(':').mapNotNull(ComponentName::unflattenFromString)
            }.getOrNull()
            val configured = services?.contains(me)
            // The legacy package may be Aerial or an older Halo. Warn, never disable it for users.
            val otherGuards = services.orEmpty().filter {
                it.packageName != context.packageName && it.className == HomeGuardService::class.java.name
            }.map { it.packageName }.distinct()
            val enabled = runCatching {
                val global = Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
                configured?.let { global == 1 && it }
            }.getOrNull()
            val secure = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
            val restricted = GuardSetupHelp.restrictedSettingsBlocked(context)
            val running = HomeGuardService.isRunning
            if (running) rememberConnection(context)
            val previouslyConnected = GuardSetup.isUserUnlocked(context) && runCatching {
                context.getSharedPreferences(HISTORY, Context.MODE_PRIVATE).getBoolean(CONNECTED, false)
            }.getOrDefault(false)
            return GuardHealth(running, enabled,
                secure && restricted != true,
                listenerAllowed(context),
                configured, secure, restricted, otherGuards, previouslyConnected)
        }

        internal fun listenerAllowed(context: Context): Boolean = listenerState(context) == true

        internal fun listenerState(context: Context): Boolean? = runCatching {
            val component = ComponentName(context, RevivalListener::class.java)
            if (Build.VERSION.SDK_INT >= 27) {
                // Since O MR1, the notification service owns approval; a stale secure-settings
                // string is not sufficient. Query this exact installed component, not its package.
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                    .isNotificationListenerAccessGranted(component)
            } else Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
                .split(':').any { ComponentName.unflattenFromString(it) == component }
        }.getOrNull()

    }
}
