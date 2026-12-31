package app.orchard.tv.system

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import androidx.core.view.isNotEmpty
import app.orchard.tv.R
import app.orchard.tv.dream.AerialDream
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.ControlSymbols
import app.orchard.tv.settings.Restricted
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.roundToInt

/** Some TV fonts have no arrows. Keep the original text for screen readers. */
internal class RateSymbols(resources: android.content.res.Resources) {
    private val up = ControlSymbols.inline(resources, R.drawable.ph_arrow_up, "↑")
    private val down = ControlSymbols.inline(resources, R.drawable.ph_arrow_down, "↓")

    fun format(label: String): CharSequence {
        val u = label.indexOf('↑')
        val d = label.indexOf('↓')
        if (u < 0 || d <= u) return label
        return android.text.SpannableStringBuilder().append(label, 0, u).append(up)
            .append(label, u + 1, d).append(down).append(label, d + 1, label.length)
    }
}

internal data class StatusScope(val ram: Boolean, val speed: Boolean) {
    val visible get() = ram || speed
    companion object {
        fun resolve(memory: Boolean, globalMemory: Boolean, network: Boolean, globalNetwork: Boolean,
                    home: Boolean, restricted: Boolean): StatusScope {
            val allowed = !home && !restricted
            return StatusScope(allowed && memory && globalMemory, allowed && network && globalNetwork)
        }
    }
}

/** One application-owned, non-interactive window. Never retain an Activity or keep a service alive. */
internal object StatusCapsules : Application.ActivityLifecycleCallbacks {
    fun permitted(context: Context) = Build.VERSION.SDK_INT < 23 ||
        runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

    private var attached = false
    private var started = 0
    private var job: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) stop()
            else if (started == 0) monitor(context.applicationContext)
        }
    }

    fun attach(app: Application) {
        if (attached) return
        attached = true
        app.registerActivityLifecycleCallbacks(this)
        ContextCompat.registerReceiver(app,screen,IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        },ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onActivityStarted(activity: Activity) {
        started++
        stop()
    }
    override fun onActivityStopped(activity: Activity) {
        started = (started-1).coerceAtLeast(0)
        if (started == 0 && !activity.isChangingConfigurations) monitor(activity.applicationContext)
    }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    private fun stop() { job?.cancel(); job = null }
    private fun monitor(app: Context) {
        stop()
        if (!AerialSettings.globalRam && !AerialSettings.globalSpeed) return
        job = scope.launch {
            snapshotFlow {
                StatusScope.resolve(AerialSettings.showDeviceCapacity, AerialSettings.globalRam,
                    AerialSettings.showNetworkSpeed, AerialSettings.globalSpeed, started != 0, Restricted.active)
            }.collectLatest { metrics ->
                if (!metrics.visible) return@collectLatest
                delay(450) // Ignore brief task transitions, including an OEM Home bounce.
                try { show(app, metrics) }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: RuntimeException) { /* A TV may reject overlays even after granting the app-op. */ }
            }
        }
    }

    @Suppress("DEPRECATION")
    @android.annotation.SuppressLint("RtlHardcoded") // Physical top-right on every TV.
    private suspend fun show(app: Context, metrics: StatusScope) {
        val power = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        val lock = app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val scale = app.resources.displayMetrics.widthPixels / 960f
        fun px(v: Float) = (v * scale).roundToInt().coerceAtLeast(1)
        val row = LinearLayout(app).apply {
            orientation = LinearLayout.HORIZONTAL
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        fun pill(example: CharSequence): TextView = TextView(app).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f * scale)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setSingleLine()
            setPadding(px(9f),0,px(9f),0)
            background = GradientDrawable().apply {
                cornerRadius = px(12f).toFloat()
                setColor(0xff0b0d13.toInt())
                setStroke(px(.6f),0x48ffffff)
            }
            // Size once for the widest reading. No WindowManager resize on each sample.
            val slot = kotlin.math.ceil(android.text.Layout.getDesiredWidth(example, paint)).toInt() + paddingLeft + paddingRight + px(2f)
            row.addView(this, LinearLayout.LayoutParams(slot, px(22f)).apply {
                if (row.isNotEmpty()) leftMargin = px(6f)
            })
        }
        val symbols = if (metrics.speed) RateSymbols(app.resources) else null
        val speed = symbols?.let { pill(it.format("↑888M/s  ↓888M/s")) }
        val memory = if (metrics.ram) pill(app.getString(R.string.home_status_ram, "8888M")) else null
        val params = WindowManager.LayoutParams(-2,-2,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.RIGHT
            x = px(36f)
            y = px(24f)
            alpha = .78f
            title = "HaloTV Status"
        }
        val sampler = if (metrics.speed) NetworkSpeedSampler() else null
        var added = false
        var tick = 0
        try {
            while (currentCoroutineContext().isActive && started == 0 && power.isInteractive && permitted(app)) {
                if (lock.isKeyguardLocked || AerialDream.showing) {
                    if (added) { wm.removeViewImmediate(row); added = false }
                    delay(2000)
                    continue
                }
                val updateRam = memory != null && (!added || sampler == null || tick % 5 == 0)
                val (rate,ram) = withContext(Dispatchers.IO) {
                    sampler?.sample()?.compactLabel() to
                        (if (updateRam) DeviceCapacitySnapshot.read(app,false)?.memory?.let(StatusMetricFormat::memory) else null)
                }
                if (started != 0 || !power.isInteractive || lock.isKeyguardLocked || AerialDream.showing) break
                tick++
                if (speed != null) {
                    val label = rate ?: app.getString(R.string.halo_network_speed_waiting)
                    if (!android.text.TextUtils.equals(speed.text, label)) speed.text = symbols.format(label)
                }
                if (updateRam) {
                    val label = if (ram == null) app.getString(R.string.home_status_ram_pending)
                        else app.getString(R.string.home_status_ram, ram)
                    if (memory.text != label) memory.text = label
                }
                if (!added) { wm.addView(row,params); added = true }
                delay(if (sampler != null) 1000L else 4000L)
            }
        } finally {
            if (added) runCatching { wm.removeViewImmediate(row) }
        }
    }
}
