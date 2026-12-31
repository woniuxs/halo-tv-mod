package app.orchard.tv.system

import app.orchard.tv.ui.components.TvSheet
import app.orchard.tv.settings.ControlSymbols

import android.app.AlertDialog
import app.orchard.tv.ui.components.HaloSettingsMaterial
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Process
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.orchard.tv.BuildConfig
import app.orchard.tv.R
import app.orchard.tv.ui.theme.emphasizeHan
import app.orchard.tv.ui.theme.interTypeface
import app.orchard.tv.wallpaper.PhoneServer
import kotlin.math.roundToInt

/** Native startup pages verified for the vendor policies that local ADB already supports. */
internal enum class VendorStartupPage(val action: String, val component: ComponentName) {
    Tcl("com.tcl.guard.intent.action.appmanager",
        ComponentName("com.tcl.guard", "com.tcl.guard.appmanager.activity.AppManagerActivity")),
    Coocaa("coocaa.intent.action.APP_STARTUP_LIST",
        ComponentName("com.coocaa.os.softsettings", "com.tianci.setting.startup.ui.AppStartupListActivity"));

    fun intent(): Intent = Intent(action).setPackage(component.packageName)

    fun resolve(context: Context): Intent? =
        GuardSetupHelp.verifiedSettingsActivity(context, intent(), expected = component)
}

/** The same display rules for the three editions; this does not take over HOME. */
internal object GuardSetupHelp {
    const val PATH = "/guard-guide"
    const val ONLINE = "https://halo-tv.pages.dev/help/update-and-setup"

    fun page(context: Context, ip: String?, homeRequested: Boolean = false): String {
        val edition = BuildConfig.HALO_EDITION
        val liteOld = liteGuardUnavailable()
        val home = homeRequested && edition != "guard"
        val host = ip ?: context.getString(R.string.guard_guide_unknown_ip)
        val version = BuildConfig.VERSION_NAME
        val prompt = if (home) {
            context.getString(R.string.guard_guide_home_prompt, version, edition, host)
        } else if (liteOld) {
            context.getString(R.string.guard_guide_lite_unsupported)
        } else {
            listOf(
                context.getString(R.string.guard_guide_device_prompt, version, edition, host, context.packageName),
                context.getString(R.string.guard_guide_connect_prompt, host),
                context.getString(if (edition == "lite") R.string.guard_guide_lite_permissions else R.string.guard_guide_full_permissions),
                context.getString(R.string.guard_guide_confirm_prompt),
            ).joinToString("\n\n")
        }
        val labels = mapOf(
            "title" to when {
                home -> R.string.halo_setup_default_title
                liteOld -> R.string.guard_guide_fallback_title
                else -> R.string.guard_guide_online
            },
            "summary" to when {
                home && edition == "lite" -> R.string.halo_setup_lite_route
                home -> R.string.halo_setup_standard_route
                liteOld -> R.string.guard_guide_lite_unsupported
                else -> R.string.guard_guide_summary
            },
            "remote" to R.string.guard_guide_remote,
            "manual" to (if (liteOld) R.string.guard_guide_lite_unsupported else R.string.guard_guide_unavailable),
            "promptTitle" to R.string.guard_guide_prompt, "copy" to R.string.guard_guide_copy_prompt,
            "copied" to R.string.guard_guide_copied, "select" to R.string.guard_guide_select,
        )
        @Suppress("DEPRECATION")
        val data = labels.mapValues { context.getString(it.value) } + mapOf(
            "lang" to context.resources.configuration.locale.language, "ip" to host, "edition" to edition,
            "version" to version, "android" to Build.VERSION.RELEASE, "prompt" to prompt,
            "guardVisibility" to if (liteOld && !home) "hidden" else "",
        )
        val step = if (home || liteOld) "" else "<p>" + TextUtils.htmlEncode(context.getString(R.string.halo_setup_required_hint)) + "</p>"
        val template = context.assets.open("web/guard-guide.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return Regex("@@([a-zA-Z]+)@@").replace(template) { match ->
            val key = match.groupValues[1]
            if (key == "guardStep") step else TextUtils.htmlEncode(data.getValue(key))
        }
    }

    /** The guide QR encodes a read-only page, using the phone server's actual port. */
    fun guideUrl(ip: String?, httpPort: Int): String? =
        ip?.takeIf { it.isNotBlank() && httpPort in 1..65535 }?.let { "http://$it:$httpPort$PATH" }

    private fun liteGuardUnavailable() = BuildConfig.HALO_EDITION == "lite" && Build.VERSION.SDK_INT < 21

    fun guideLabel(url: String?) =
        if (url == null || liteGuardUnavailable()) R.string.guard_guide_fallback_title else R.string.guard_guide_online

    fun guideHint(url: String?, compact: Boolean = false) = when {
        liteGuardUnavailable() -> R.string.guard_guide_lite_unsupported
        url == null -> R.string.guard_guide_online_hint
        compact -> R.string.local_guide_qr_hint
        else -> R.string.guard_guide_lan_hint
    }

    fun qrBitmap(context: Context, url: String?): Bitmap =
        url?.let { PhoneServer.qr(it, scale = 4, margin = 4) }
            ?: BitmapFactory.decodeResource(context.resources, R.drawable.halo_guard_guide_qr)

    /** Only a concrete, eligible HOME activity confirms a default, including on chooser-based TVs. */
    fun defaultHome(context: Context): Boolean? = runCatching {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DEFAULT_ONLY
        val resolved = pm.resolveActivity(intent, flags)?.activityInfo ?: return@runCatching null
        // FallbackHome is a temporary system screen while the user or real launcher is unavailable.
        if (resolved.name.endsWith(".FallbackHome") || resolved.name.endsWith(".ResolverActivity") ||
            resolved.name.endsWith(".ChooserActivity")) return@runCatching null
        if (pm.queryIntentActivities(intent, flags).none {
                it.activityInfo?.let { candidate -> candidate.packageName == resolved.packageName && candidate.name == resolved.name } == true
            }) return@runCatching null
        resolved.packageName == context.packageName
    }.getOrNull()

    fun homeLabel(home: Boolean?): Int = when (home) {
        true -> R.string.halo_setup_home_selected
        false -> R.string.halo_setup_home_other
        null -> R.string.halo_setup_cannot_confirm
    }

    fun guardLabel(connected: Boolean, enabled: Boolean?): Int = when {
        connected -> R.string.halo_setup_guard_bound
        enabled == true -> R.string.halo_setup_guard_unbound
        enabled == false -> R.string.halo_setup_guard_off
        else -> R.string.halo_setup_cannot_confirm
    }

    fun connectionHint(connected: Boolean, enabled: Boolean?): Int? = when {
        connected -> null
        enabled == true -> R.string.guide_unbound_help
        enabled == null -> R.string.guide_unknown_help
        else -> null
    }

    /** A known denial on Android 13+ warrants a settings link. Some firmwares hide this app-op. */
    fun restrictedSettingsBlocked(context: Context): Boolean? {
        if (Build.VERSION.SDK_INT < 33) return false
        return runCatching {
            val manager = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return@runCatching null
            @Suppress("DEPRECATION")
            when (manager.checkOpNoThrow("android:access_restricted_settings", Process.myUid(), context.packageName)) {
                AppOpsManager.MODE_ALLOWED -> false
                AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED -> true
                else -> null
            }
        }.getOrNull()
    }

    /** Without a LAN address the general online guide remains available. */
    @Suppress("DEPRECATION")
    fun qrImage(context: Context, url: String? = null) = ImageView(context).apply {
        contentDescription = context.getString(guideLabel(url))
        scaleType = ImageView.ScaleType.FIT_CENTER
        val density = resources.displayMetrics.density
        setBackgroundDrawable(GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = 12f * density
        })
        val inset = (4f * density).roundToInt()
        setPadding(inset, inset, inset, inset)
        setImageDrawable(BitmapDrawable(resources, qrBitmap(context, url)).apply { isFilterBitmap = false })
    }

    /** Resolve an exported system page for this TV's startup policy. */
    fun autostartIntent(context: Context): Intent? {
        VendorStartupPage.entries.firstNotNullOfOrNull { verifiedSettingsActivity(context, it.intent()) }?.let { return it }
        val vendor = "com.miui.securitycenter"
        val info = runCatching { context.packageManager.getApplicationInfo(vendor, 0) }.getOrNull() ?: return null
        if (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0) return null
        // The caller tries the activity itself. Visibility queries can hide launchable settings.
        return Intent("miui.intent.action.OP_AUTO_START").setPackage(vendor)
    }

    fun verifiedSettingsActivity(context: Context, original: Intent, expected: ComponentName? = null): Intent? {
        val candidate = settingsPage(context, original) ?: return null
        val pm = context.packageManager
        val info = runCatching { pm.queryIntentActivities(candidate, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull().orEmpty()
            .mapNotNull { it.activityInfo }.firstOrNull {
                it.enabled && it.exported &&
                    it.applicationInfo.flags and (android.content.pm.ApplicationInfo.FLAG_SYSTEM or
                        android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0 &&
                    (expected == null || it.applicationInfo.enabled && it.packageName == expected.packageName &&
                        it.name == expected.className && (it.targetActivity ?: it.name) == expected.className) &&
                    (it.targetActivity ?: it.name) != "com.android.tv.settings.EmptyStubActivity" &&
                    (it.permission == null || pm.checkPermission(it.permission, context.packageName) == PackageManager.PERMISSION_GRANTED)
            } ?: return null
        return Intent(candidate).setClassName(info.packageName, info.name)
    }

    /** AOSP TvSettings declares some unsupported actions on an activity which immediately finishes.
     * An invisible or unqueryable resolver is different: still give the original intent a chance. */
    fun settingsPage(context: Context, intent: Intent): Intent? {
        val pm = context.packageManager
        val flags = PackageManager.MATCH_DEFAULT_ONLY
        fun empty(info: android.content.pm.ActivityInfo) = info.packageName == "com.android.tv.settings" &&
            (info.targetActivity ?: info.name) == "com.android.tv.settings.EmptyStubActivity"
        val resolved = runCatching { pm.resolveActivity(intent, flags)?.activityInfo }.getOrNull()
        if (resolved == null || !empty(resolved)) return intent
        val other = runCatching { pm.queryIntentActivities(intent, flags) }.getOrDefault(emptyList())
            .mapNotNull { it.activityInfo }.firstOrNull {
                !empty(it) && it.exported && it.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
            } ?: return null
        return Intent(intent).setClassName(other.packageName, other.name)
    }

    fun confirmSettings(context: Context, title: Int, hint: Int, icon: Int, open: () -> Unit) {
        TvSheet(context).ask(context.getString(title), context.getString(hint),
            context.getString(R.string.sheet_open), icon, onAccept = open)
    }

    fun showUnavailable(context: Context, setting: Int, systemName: Int = setting, frost: android.graphics.Bitmap? = null) {
        val url = PhoneServer.guardGuideUrl(context)
        show(context, context.getString(R.string.guide_error, context.getString(setting)),
            context.getString(R.string.guide_manual, context.getString(systemName)) + "\n\n" +
                context.getString(guideHint(url)), guideUrl = url, frost = frost)
    }

    /** Full-screen, read-only companions to the setup and ADB pages on every edition. */
    private class Detail(val context: Context, title: Int) {
        val ui = TvSheet(context)
        val body = ui.stack(true)
        val heading = ui.stack(true).apply { gravity = Gravity.CENTER_VERTICAL }
        val back = ui.button("‹  " + context.getString(title)) { ui.dialog.dismiss() }
        private val root = ui.stack().apply {
            setBackgroundDrawable(HaloSettingsMaterial.background())
            setPadding(ui.px(27), ui.px(24), ui.px(27), ui.px(24))
        }
        init {
            back.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ui.px(25).toFloat())
            back.setPadding(ui.px(13), 0, ui.px(15), 0)
            back.setBackgroundDrawable(android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), GradientDrawable().apply {
                    setColor(HaloSettingsMaterial.focus); cornerRadius = ui.px(26).toFloat()
                })
            })
            heading.addView(back, LinearLayout.LayoutParams(-2, -2))
            heading.addView(android.view.View(context), LinearLayout.LayoutParams(0, 1, 1f))
            root.addView(heading, LinearLayout.LayoutParams(-1, -2))
            root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = ui.px(16) })
        }
        fun present(initial: android.view.View) {
            ui.dialog.setContentView(root)
            if (Build.VERSION.SDK_INT >= 19) ui.dialog.window?.decorView?.systemUiVisibility =
                android.view.View.SYSTEM_UI_FLAG_FULLSCREEN or android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            ui.dialog.show()
            ui.dialog.window?.setLayout(-1, -1)
            initial.isFocusableInTouchMode = true
            initial.requestFocus()
        }
    }

    fun showStatus(context: Context, manage: (() -> Unit)? = null) {
        val page = Detail(context, R.string.local_access_status)
        with(page.ui) {
            val intro = stack().apply {
                setBackgroundDrawable(HaloSettingsMaterial.group(px(34).toFloat(), px(1).toFloat()))
                setPadding(px(19), px(12), px(19), px(12))
                gravity = Gravity.CENTER
            }
            val shield = ImageView(context).apply {
                setImageDrawable(ControlSymbols.drawable(resources, R.drawable.ph_shield_check, px(38)))
                setColorFilter(HaloSettingsMaterial.railFocus)
                setBackgroundDrawable(GradientDrawable().apply {
                    setColor(0xffd5e5fd.toInt()); cornerRadius = px(24).toFloat()
                })
                scaleType = ImageView.ScaleType.CENTER
            }
            intro.addView(shield, LinearLayout.LayoutParams(px(74), px(74)))
            intro.addView(text(context.getString(R.string.local_access_status), 22, ink, true),
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(22) })
            val explanation = text(context.getString(R.string.guard_check_info), 16, muted)
            intro.addView(explanation, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(14) })
            page.body.addView(intro, LinearLayout.LayoutParams(0, -1, .296f))
            val content = stack().apply { gravity = Gravity.TOP }
            val scroll = android.widget.ScrollView(context).apply { isVerticalScrollBarEnabled = false;
                isFillViewport = true
                isFocusable = false
                addView(content)
            }
            page.body.addView(scroll, LinearLayout.LayoutParams(0, -1, .68f).apply { leftMargin = px(24) })
            val steps = LocalSetupPage.values().filter { it.applies(context) }
            // Keep the destructive action fully visible below the longest common eight-row list.
            // Translated rows are still wrap-content, with a scroll fallback.
            val dense = steps.size > 6
            val values = steps.map { step ->
                val title = text(context.getString(step.label), 16, ink, true).apply { gravity = Gravity.START }
                val value = text("", 14, muted).apply { gravity = Gravity.END }
                val row = stack(true).apply {
                    minimumHeight = px(if (dense) 38 else 44)
                    setPadding(px(21), px(5), px(21), px(5))
                    setBackgroundDrawable(android.graphics.drawable.StateListDrawable().apply {
                        addState(intArrayOf(android.R.attr.state_focused), HaloSettingsMaterial.selection(px(18).toFloat()))
                        addState(intArrayOf(), HaloSettingsMaterial.group(px(18).toFloat(), px(1).toFloat()))
                    })
                    if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
                    addView(title, LinearLayout.LayoutParams(0, -2, 1.1f))
                    addView(value, LinearLayout.LayoutParams(0, -2, .9f))
                    isFocusable = true
                    setOnClickListener { explanation.setText(step.purpose) }
                    onFocusChangeListener = android.view.View.OnFocusChangeListener { _, focused ->
                        title.setTextColor(if (focused) Color.WHITE else ink)
                        value.setTextColor(if (focused) Color.WHITE else muted)
                        if (focused) explanation.setText(step.purpose)
                    }
                }
                content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = if (step == steps.last()) 0 else px(if (dense) 5 else 7) })
                value
            }
            if (manage != null && Build.VERSION.SDK_INT >= 23) {
                val revoke = button(context.getString(R.string.local_revoke_all)) {
                    dialog.dismiss()
                    manage()
                }
                revoke.setTextColor(android.content.res.ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf(android.R.attr.state_pressed), intArrayOf()),
                    intArrayOf(Color.WHITE, Color.WHITE, 0xffa51e34.toInt())))
                content.addView(revoke, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(if (dense) 10 else 16) })
            }
            fun update() {
                steps.forEachIndexed { index, step ->
                    val state = runCatching { step.granted(context) }.getOrNull()
                    values[index].setText(step.stateTextFor(context, state))
                }
            }
            val refresh = button(context.getString(R.string.local_setup_check_again)) { update() }
            refresh.setPadding(px(20), 0, px(20), 0)
            page.heading.addView(refresh, LinearLayout.LayoutParams(-2, -2))
            update()
            page.present(content.getChildAt(0) ?: refresh)
        }
    }

    fun showNotice(context: Context) {
        val modern = Build.VERSION.SDK_INT >= 23
        val plan = if (BuildConfig.HALO_EDITION == "lite") R.string.local_setup_plan_lite else R.string.local_setup_plan
        TvSheet(context).article(context.getString(R.string.local_notice_title),
            context.getString(if (modern) R.string.guard_debug_hint else R.string.local_adb_minimum),
            if (modern) context.getString(plan) + "\n\n" + context.getString(R.string.local_adb_footer)
            else context.getString(if (liteGuardUnavailable()) R.string.guard_guide_lite_unsupported else R.string.local_manual_footer_legacy))
    }

    fun showGuide(context: Context) {
        val url = PhoneServer.guardGuideUrl(context)
        val page = Detail(context, R.string.guard_guide_fallback_title)
        with(page.ui) {
            page.body.setBackgroundDrawable(HaloSettingsMaterial.panel(px(42).toFloat()))
            page.body.setPadding(px(42), px(28), px(42), px(28))
            val qr = qrImage(context, url)
            page.body.addView(qr, LinearLayout.LayoutParams(px(260), px(260)))
            val info = stack()
            page.body.addView(info, LinearLayout.LayoutParams(0, -1, 1f).apply { leftMargin = px(42) })
            info.addView(text(context.getString(guideLabel(url)), 25, ink, true))
            val help = stack()
            val scroll = android.widget.ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                isFocusable = false
                addView(help)
            }
            info.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = px(10) })
            help.addView(text(context.getString(guideHint(url)), 15, muted))
            val unit = context.resources.displayMetrics.let { minOf(it.widthPixels / 960f, it.heightPixels / 540f) }
            val topics = HaloSettingsMaterial.OptionColumn(context, unit)
            fun topic(id: Int, open: () -> Unit) {
                val row = button(context.getString(id), action = open)
                HaloSettingsMaterial.styleOption(row, unit)
                topics.addView(row, LinearLayout.LayoutParams(-1, -2))
            }
            val modern = Build.VERSION.SDK_INT >= 23
            if (modern) {
                topic(R.string.local_setup_guide) {
                    TvSheet(context).article(context.getString(R.string.local_setup_guide),
                        context.getString(R.string.guide_consent), context.getString(R.string.local_setup_companion_steps))
                }
                topic(R.string.guard_no_debug) {
                    TvSheet(context).article(context.getString(R.string.guard_no_debug),
                        context.getString(R.string.guard_debug_hint), context.getString(R.string.guard_debug_help))
                }
                if (Build.VERSION.SDK_INT >= 30) topic(R.string.guard_expired_title) {
                    TvSheet(context).article(context.getString(R.string.guard_expired_title),
                        context.getString(R.string.guard_pair_expired), context.getString(R.string.guard_wifi_prompt))
                }
            }
            topic(R.string.local_notice_title) { showNotice(context) }
            help.addView(topics, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
            val close = button(context.getString(R.string.guide_return)) { dialog.dismiss() }
            info.addView(close, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8) })
            page.present(topics.getChildAt(0) ?: close)
        }
    }

    /** Explanations live here. Any change must be a separate, explicitly chosen action. */
    @Suppress("DEPRECATION") // setBackgroundDrawable also supports Lite on Android 4.0.
    fun show(
        context: Context,
        title: String,
        message: String,
        actions: List<Pair<Int, () -> Unit>> = emptyList(),
        guideUrl: String? = PhoneServer.guardGuideUrl(context),
        frost: android.graphics.Bitmap? = null,
    ) {
        val builder = AlertDialog.Builder(context, HaloSettingsMaterial.dialogTheme)
        val ui = builder.context
        val metrics = ui.resources.displayMetrics
        val unit = minOf(metrics.widthPixels / 960f, metrics.heightPixels / 540f)
        fun dp(value: Int) = (value * unit).roundToInt()
        val width = minOf(dp(780), metrics.widthPixels - dp(28))
        val side = minOf(dp(212), width / 3, metrics.heightPixels / 3)
        val light = HaloSettingsMaterial.ink
        val secondary = HaloSettingsMaterial.muted
        fun label(value: String, size: Float, color: Int = light, weight: Int = 400) = TextView(ui).apply {
            text = emphasizeHan(value)
            setTextColor(color)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * unit)
            typeface = interTypeface(ui, weight)
        }
        val panel = LinearLayout(ui).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(24), dp(28), dp(24))
            setBackgroundDrawable(HaloSettingsMaterial.panel(dp(32).toFloat()))
        }
        panel.addView(label(title, 21f, weight = 700))
        val body = LinearLayout(ui).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        panel.addView(body, LinearLayout.LayoutParams(-1, WRAP_CONTENT).apply { topMargin = dp(10) })
        val copy = LinearLayout(ui).apply { orientation = LinearLayout.VERTICAL }
        copy.addView(label(message, 15f))
        copy.addView(label(ui.getString(R.string.guide_consent), 12f, secondary),
            LinearLayout.LayoutParams(-1, WRAP_CONTENT).apply { topMargin = dp(8) })
        val scroll = android.widget.ScrollView(ui).apply { isVerticalScrollBarEnabled = false;
            isFocusable = false
            addView(copy)
        }
        // Allow longer translations to scroll while keeping the square code and actions visible.
        val textWidth = (width - side - dp(80)).coerceAtLeast(1)
        copy.measure(android.view.View.MeasureSpec.makeMeasureSpec(textWidth, android.view.View.MeasureSpec.EXACTLY), 0)
        val maxCopyHeight = (metrics.heightPixels - dp(210)).coerceAtLeast(side)
        val copyHeight = minOf(copy.measuredHeight, maxCopyHeight)
        scroll.isFocusable = copy.measuredHeight > copyHeight
        body.addView(scroll, LinearLayout.LayoutParams(0, copyHeight, 1f))
        val qrColumn = LinearLayout(ui).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        qrColumn.addView(qrImage(ui, guideUrl), LinearLayout.LayoutParams(side, side))
        qrColumn.addView(label(ui.getString(guideLabel(guideUrl)), 13f).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, WRAP_CONTENT).apply { topMargin = dp(3) })
        body.addView(qrColumn, 0, LinearLayout.LayoutParams(side, WRAP_CONTENT).apply { rightMargin = dp(24) })
        val buttons = LinearLayout(ui).apply { orientation = LinearLayout.HORIZONTAL }
        panel.addView(buttons, LinearLayout.LayoutParams(-1, WRAP_CONTENT).apply { topMargin = dp(10) })
        val dialog = builder.setView(panel).create()
        fun action(textId: Int, click: () -> Unit): TextView {
            val view = label(ui.getString(textId), 14f).apply {
                if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
                isFocusable = true
                isClickable = true
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener { dialog.dismiss(); click() }
                fun focus(focused: Boolean) {
                    setTextColor(if (focused) Color.WHITE else light)
                    setBackgroundDrawable(if (focused) HaloSettingsMaterial.selection(dp(22).toFloat())
                        else HaloSettingsMaterial.group(dp(22).toFloat(), unit))
                }
                onFocusChangeListener = android.view.View.OnFocusChangeListener { _, focused -> focus(focused) }
                focus(false)
            }
            buttons.addView(view, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
            return view
        }
        val back = action(R.string.guide_return) {}
        actions.forEach { (id, run) -> action(id, run) }
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(width, WRAP_CONTENT)
        back.requestFocus()
    }
}
