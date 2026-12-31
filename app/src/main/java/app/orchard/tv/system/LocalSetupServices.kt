package app.orchard.tv.system

import android.content.ComponentName
import android.content.Context
import app.orchard.tv.guard.GuardRecoveryPolicy
import app.orchard.tv.guard.GuardHealth
import app.orchard.tv.guard.GuardSetup
import app.orchard.tv.guard.HomeGuardService
import app.orchard.tv.guard.RevivalListener

internal object LocalSetupServices {
    fun canRestoreGuard(context: Context): Boolean = !LocalAccess.systemOnly(context) &&
        GuardSetupHelp.restrictedSettingsBlocked(context) == false && GuardSetup.recoveryAllowed(context)
    fun restoreGuard(context: Context): Boolean = canRestoreGuard(context) && GuardSetup.restorePreviouslyApprovedGuard(context)
    fun guardComponent(context: Context) = ComponentName(context, HomeGuardService::class.java)
    fun guardEnabled(context: Context): Boolean? = GuardHealth.read(context).enabled
    fun guardListed(context: Context): Boolean? = GuardSetup.registered(context)
    fun stopGuardRecovery(context: Context) = GuardRecoveryPolicy.setEnabled(context, false)
    fun disableBoundGuard() = HomeGuardService.releaseFromSettings()
    fun noteGuardApproved(context: Context) {
        if (guardEnabled(context) == true) GuardRecoveryPolicy.setEnabled(context, true)
    }
    fun guardConnected() = HomeGuardService.isRunning
    fun listener(context: Context): ComponentName? = ComponentName(context, RevivalListener::class.java)
    fun listenerEnabled(context: Context): Boolean? = GuardHealth.listenerState(context)
}
