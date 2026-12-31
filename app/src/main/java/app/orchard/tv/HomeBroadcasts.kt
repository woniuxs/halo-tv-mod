package app.orchard.tv

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import app.orchard.tv.system.DiagLog

/** A few pre-33 firmwares lose the app's AndroidX receiver permission on reboot.
 * Fall back only for the protected OS events below. Never downgrade a private receiver. */
internal object HomeBroadcasts {
    private val protectedActions = setOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF,
        Intent.ACTION_TIME_TICK, Intent.ACTION_TIME_CHANGED, Intent.ACTION_DATE_CHANGED,
        Intent.ACTION_TIMEZONE_CHANGED)

    internal fun canUseLegacy(filter: IntentFilter, flags: Int, sdk: Int): Boolean =
        sdk < 33 && flags == ContextCompat.RECEIVER_NOT_EXPORTED && filter.countActions() > 0 &&
            (0 until filter.countActions()).all { filter.getAction(it) in protectedActions }

    fun register(context: Context, receiver: BroadcastReceiver, filter: IntentFilter, flags: Int) {
        try {
            ContextCompat.registerReceiver(context, receiver, filter, flags)
        } catch (e: RuntimeException) {
            if (!canUseLegacy(filter, flags, Build.VERSION.SDK_INT) ||
                e.message?.contains("DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION") != true) throw e
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(receiver, filter)
            DiagLog.i("protected system broadcast: legacy receiver on old firmware")
        }
    }
}
