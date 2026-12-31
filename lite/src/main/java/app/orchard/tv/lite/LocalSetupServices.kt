package app.orchard.tv.lite

import android.content.ComponentName
import android.content.Context

internal object LocalSetupServices {
    // Lite has no owner opt-in for automatic guard recovery.
    fun canRestoreGuard(@Suppress("UNUSED_PARAMETER") context: Context) = false
    fun restoreGuard(@Suppress("UNUSED_PARAMETER") context: Context) = false
    fun guardComponent(context: Context) = ComponentName(context, LiteHomeGuard::class.java)
    fun guardEnabled(context: Context): Boolean? = LiteHomeGuard.enabledForSetup(context)
    fun guardListed(context: Context): Boolean? = LiteHomeGuard.listedForSetup(context)
    fun stopGuardRecovery(@Suppress("UNUSED_PARAMETER") context: Context) = Unit
    fun disableBoundGuard() = LiteHomeGuard.releaseFromSettings()
    fun noteGuardApproved(@Suppress("UNUSED_PARAMETER") context: Context) = Unit
    fun guardConnected() = LiteHomeGuard.connected()
    // Lite ships no notification-listener service.
    fun listener(@Suppress("UNUSED_PARAMETER") context: Context): ComponentName? = null
    fun listenerEnabled(@Suppress("UNUSED_PARAMETER") context: Context): Boolean? = null
}
