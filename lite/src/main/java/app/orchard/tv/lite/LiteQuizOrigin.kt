package app.orchard.tv.lite

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.os.Build

/** A confirmed external activity for watching-time reminders. */
internal object LiteQuizOrigin {
    @Suppress("DEPRECATION")
    private fun runningTasks(context: Context, count: Int): List<ActivityManager.RunningTaskInfo> =
        runCatching { (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getRunningTasks(count) }.getOrNull().orEmpty()

    fun current(context: Context, allowed: Set<String>): ComponentName? {
        val origin = if (Build.VERSION.SDK_INT < 21) {
            val front = runningTasks(context, 1).firstOrNull() ?: return null
            front.topActivity ?: return null
        } else {
            val window = LiteHomeGuard.quizWindow() ?: return null
            // Ignore toasts, dialogs, keyboards and vendor windows without a known activity.
            if (window.packageName !in allowed || runCatching { context.packageManager.getActivityInfo(window, 0) }.getOrNull() == null) return null
            window
        }
        return origin.takeIf { it.packageName != context.packageName && it.packageName in allowed }
    }
}
