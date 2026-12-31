package app.orchard.tv.lite

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/** User-authorized Home recovery and app filtering while Kids mode is active. */
class LiteHomeGuard : AccessibilityService() {
    private val homeKey = GuardHomeKey()
    private var bootPending = false
    private var currentKidsWindow: ComponentName? = null

    private var stopWatchingPads: (() -> Unit)? = null

    // Lite guard is available from API 21. Keep newer input classes out of pre-21 loading.
    @android.annotation.TargetApi(21)
    private fun watchPads(): () -> Unit {
        val manager = runCatching { getSystemService(Context.INPUT_SERVICE) as? android.hardware.input.InputManager }.getOrNull()
        val flag = android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val firmwareOff = DeviceProfile.builtIn(this)?.neverFilterKeys == true
        fun refresh() {
            if (instance !== this) return
            runCatching {
                val info = serviceInfo ?: return
                val flags = if (firmwareOff || GamepadDevices.attachedName() != null)
                    info.flags and flag.inv() else info.flags or flag
                if (flags != info.flags) {
                    info.flags = flags
                    serviceInfo = info
                }
            }
        }
        val listener = object : android.hardware.input.InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) = refresh()
            override fun onInputDeviceChanged(deviceId: Int) = refresh()
            override fun onInputDeviceRemoved(deviceId: Int) = refresh()
        }
        runCatching { manager?.registerInputDeviceListener(listener, null) }
        refresh()
        return { runCatching { manager?.unregisterInputDeviceListener(listener) } }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        bootPending = inBootWindow() && runCatching { !bootHandled(this) }.getOrDefault(false)
        currentKidsWindow = null
        instance = this
        stopWatchingPads?.invoke()
        if (Build.VERSION.SDK_INT >= 21) stopWatchingPads = watchPads()
        Kids.poke()
        listeners.toList().forEach { it() }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean = !TvInputSafety.controller(event) && homeKey.dispatch(event) {
        if (isDefaultHome(this)) false else openHome()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            val cls = event.className?.toString()
            val window = if (Kids.active && Kids.kind == KidsKind.Kids && pkg != null && cls != null)
                ComponentName(pkg, if (cls.startsWith('.')) pkg + cls else cls) else null
            currentKidsWindow = window
            if (window != null && Build.VERSION.SDK_INT >= 21 && Kids.isBlockedShortcut(window) &&
                !isSystemHomeWindow(window.packageName, window.className)) {
                Kids.returnFromShortcut()
                return
            }
        }
        if (!bootPending) return
        if (!inBootWindow() || bootHandled(this)) {
            bootPending = false
            return
        }
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString() ?: return
        if (isDefaultHome(this) || pkg == packageName || CastReceiver.window(pkg, cls) || !isSystemHomeWindow(pkg, cls)) return

        // Only an actual preinstalled HOME activity may trigger an unattended launch.
        val now = SystemClock.elapsedRealtime()
        if (bootAttempts >= 3 || now < nextBootAttempt) return
        bootAttempts++
        nextBootAttempt = now + 2_000L
        openHome()
    }

    private fun isSystemHomeWindow(pkg: String, cls: String): Boolean = runCatching {
        val windowClass = if (cls.startsWith('.')) pkg + cls else cls
        packageManager.queryIntentActivities(homeIntent().setPackage(pkg), PackageManager.MATCH_DEFAULT_ONLY)
            .any {
                val activity = it.activityInfo
                activity.packageName == pkg && activity.name == windowClass &&
                    activity.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
            }
    }.getOrDefault(false)

    private fun openHome(): Boolean = runCatching {
        startActivity(homeIntent().setClass(this, HomeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    override fun onInterrupt() {
        currentKidsWindow = null
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnected()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnected()
        super.onDestroy()
    }

    private fun disconnected() {
        stopWatchingPads?.invoke()
        stopWatchingPads = null
        if (instance !== this) return
        instance = null
        onInterrupt()
        listeners.toList().forEach { it() }
    }

    companion object {
        private const val BOOT_WINDOW_MS = 90_000L
        // Shared across rebindings in this process. Only HomeActivity.onResume confirms success.
        private var bootAttempts = 0
        private var nextBootAttempt = 0L
        private const val BOOT_KEY = "handled_boot_epoch"
        @Volatile private var instance: LiteHomeGuard? = null
        private val listeners = LinkedHashSet<() -> Unit>()

        fun supported() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP

        fun authorized(context: Context): Boolean = supported() && runCatching { configured(context) }.getOrDefault(false)

        internal fun enabledForSetup(context: Context): Boolean? = runCatching {
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1 && configured(context)
        }.getOrNull()

        internal fun listedForSetup(context: Context): Boolean? = runCatching { configured(context) }.getOrNull()

        private fun configured(context: Context): Boolean {
            val own = ComponentName(context, LiteHomeGuard::class.java)
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            return enabled.orEmpty().split(':').any { ComponentName.unflattenFromString(it) == own }
        }

        internal fun showSystemTasks(): Boolean = android.os.Build.VERSION.SDK_INT >= 21 && runCatching {
            instance?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS) == true
        }.getOrDefault(false)

        fun connected() = instance != null
        internal fun releaseFromSettings(): Boolean {
            val service = instance ?: return false
            if (Build.VERSION.SDK_INT < 24) return false
            return runCatching { service.disableSelf() }.isSuccess
        }

        internal fun quizWindow() = instance?.currentKidsWindow

        internal fun requestKidsHome(): Boolean = instance?.openHome() == true
        fun observe(listener: () -> Unit) { listeners.add(listener) }
        fun removeObserver(listener: () -> Unit) { listeners.remove(listener) }

        fun isDefaultHome(context: Context): Boolean = runCatching {
            val resolved = context.packageManager.resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY)
            resolved?.activityInfo?.packageName == context.packageName
        }.getOrDefault(false)

        fun noteHomeVisible(context: Context) {
            if (!supported() || !inBootWindow() || bootHandled(context)) return
            bootPrefs(context).edit().putLong(BOOT_KEY, bootEpoch()).apply()
        }

        private fun homeIntent() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        private fun inBootWindow() = SystemClock.elapsedRealtime() < BOOT_WINDOW_MS
        private fun bootEpoch() = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        private fun bootPrefs(context: Context) = context.getSharedPreferences("lite_guard", Context.MODE_PRIVATE)
        private fun bootHandled(context: Context): Boolean {
            val handled = bootPrefs(context).getLong(BOOT_KEY, 0L)
            return handled > 0 && kotlin.math.abs(handled - bootEpoch()) < 15_000
        }
    }
}

/** Preserve the matching key-up even after the Home activity has taken foreground focus. */
internal class GuardHomeKey {
    private var handled = false

    fun dispatch(event: KeyEvent, openHome: () -> Boolean): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME) return false
        return when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) handled = openHome()
                handled
            }
            KeyEvent.ACTION_UP -> handled.also { handled = false }
            else -> false
        }
    }
}
