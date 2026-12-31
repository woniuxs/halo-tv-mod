package app.orchard.tv.system

import android.app.Activity
import android.app.Dialog
import app.orchard.tv.ui.components.TvSheet
import android.content.Intent
import android.content.res.ColorStateList
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.graphics.text.LineBreaker
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.orchard.tv.BuildConfig
import app.orchard.tv.R
import app.orchard.tv.settings.ControlSymbols
import app.orchard.tv.ui.components.HaloSettingsMaterial
import app.orchard.tv.ui.theme.emphasizeHan
import app.orchard.tv.ui.theme.interTypeface
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Foreground-only, parent-gated permission management for the installed edition on this TV. */
class LocalPermissionActivity : Activity() {
    private enum class Phase { Idle, Connecting, Authorized, Applying, Reviewing }
    private var phase = Phase.Idle
    private var enabling = true
    private var resumed = false
    private var closed = false
    private var confirmAgain = false
    private var approvalLostFocus = false
    private var pendingConsent: Boolean? = null
    private var pendingBatchResult = false
    private var pendingReview = false
    private var leavingGuard = false
    private var generation = 0
    private var makingKey = false
    private var keyFailed = false
    private var identity: LocalAdbIdentity? = null
    private var link: LocalGrantSession? = null
    private var wirelessButton: Button? = null
    private var entry = 0
    private var showEntry = false
    private var reviewRevoke = false
    private var wireless: WirelessRequest? = null
    private var fetching = false
    private var visiting: LocalSetupPage? = null
    private var busy: View? = null
    private lateinit var setupPage: LinearLayout
    private var connectingCard: LinearLayout? = null
    private var notice: Dialog? = null
    private var observing = false
    private var resultMode: Boolean? = null
    private var selected = emptyList<LocalAccess>()
    private var coocaaStartup: Boolean? = null
    private val review = mutableListOf<LocalSetupPage>()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val rows = linkedMapOf<LocalSetupPage, TextView>()
    private lateinit var start: Button
    private val revoking get() = entry == R.string.local_revoke_all
    private val primaryLabel get() = if (revoking) R.string.local_revoke_all else R.string.local_setup_all
    private lateinit var stop: Button
    private lateinit var remaining: Button
    private lateinit var guide: Button
    private lateinit var developer: Button
    private lateinit var refresh: Button
    private lateinit var status: TextView
    private lateinit var fingerprint: TextView
    private lateinit var vendorHint: TextView
    private val reread = Runnable { if (resumed && !closed) refreshState() }
    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            main.removeCallbacks(reread)
            reread.run()
            main.postDelayed(reread, 1400)
        }
    }
    private val timeout = Runnable { endAttempt(R.string.local_permissions_timeout) }
    private val checkDenial = Runnable {
        if (phase == Phase.Connecting && resumed && hasWindowFocus()) endAttempt(R.string.local_permissions_cancelled)
    }
    private val scale by lazy { resources.displayMetrics.let { minOf(it.widthPixels / 960f, it.heightPixels / 540f) } }
    private fun px(value: Int) = (value * scale).roundToInt()
    private val ink = Color.rgb(16, 26, 49)
    private val muted = HaloSettingsMaterial.muted
    private val accent = Color.rgb(10, 99, 192)
    private val dark = Color.WHITE
    private val cardColor = 0xB9EEF3FD.toInt()
    private val showsHomeChoice = BuildConfig.HALO_EDITION != "guard"
    private var homeAction: LinearLayout? = null
    private var homeTitle: TextView? = null
    private var homeValue: TextView? = null
    private var homeHelp: TextView? = null

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        entry = intent.getIntExtra(EXTRA_ENTRY, R.string.guard_change_port)
        showEntry = savedInstanceState == null && Build.VERSION.SDK_INT >= 23
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.rgb(197, 208, 231)))
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        val page = stack().apply {
            setBackgroundDrawable(HaloSettingsMaterial.background())
            setPadding(px(27), px(22), px(27), px(20))
        }
        setupPage = page
        setContentView(FrameLayout(this).also { it.addView(page, FrameLayout.LayoutParams(-1, -1)) })
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        add(page, header)
        val back = action(R.string.guide_return, size = 13, weight = 600, height = 36) { finish() }
        if (Build.VERSION.SDK_INT >= 21) {
            back.text = ""
            back.contentDescription = getString(R.string.guide_return)
            back.minWidth = 0
            back.minimumWidth = 0
            back.setPadding(0, 0, 0, 0)
            val icon = ControlSymbols.drawable(resources, R.drawable.ph_caret_left, px(29))
            icon.setBounds(0, 0, px(29), px(29))
            back.gravity = Gravity.CENTER_VERTICAL
            back.setPadding(px(4), 0, 0, 0)
            back.setCompoundDrawables(icon, null, null, null)
            icon.setColorFilter(ink, android.graphics.PorterDuff.Mode.SRC_IN)
            back.onFocusChangeListener = View.OnFocusChangeListener { _, focused ->
                icon.setColorFilter(if (focused) dark else ink, android.graphics.PorterDuff.Mode.SRC_IN)
            }
        }
        header.addView(back, LinearLayout.LayoutParams(if (Build.VERSION.SDK_INT >= 21) px(39) else -2, -2))
        val title = if (revoking) R.string.local_revoke_all else R.string.local_permissions_title
        header.addView(label(getString(title), 26, ink, 700),
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(11) })
        val edition = when (BuildConfig.HALO_EDITION) {
            "standard" -> R.string.local_edition_standard
            "lite" -> R.string.local_edition_lite
            else -> R.string.local_edition_guard
        }
        val editionLabel = label(getString(edition), 14, accent, 600).apply {
            setBackgroundDrawable(rounded(cardColor))
            setPadding(px(11), px(4), px(11), px(4))
        }
        header.addView(editionLabel, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(14) })
        val intro = if (Build.VERSION.SDK_INT < 23) R.string.local_split_intro else R.string.guard_debug_hint
        add(page, label(getString(intro), 14, muted), 6)

        val columns = LinearLayout(this)
        page.addView(columns, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = px(14) })
        val controls = column(columns, .82f).apply {
            gravity = Gravity.CENTER_VERTICAL
            if (Build.VERSION.SDK_INT >= 23) {
                setBackgroundDrawable(HaloSettingsMaterial.group(px(30).toFloat(), scale))
                setPadding(px(19), px(14), px(19), px(14))
            }
        }
        val details = column(columns, 1.18f, 22)
        if (showsHomeChoice) {
            val modern = Build.VERSION.SDK_INT >= 23
            val desktop = if (modern) stack() else card()
            add(controls, desktop)
            add(desktop, label(getString(R.string.local_home_section), 17, accent, 600).apply {
                gravity = Gravity.CENTER
            })
            add(desktop, buildHomeChoice(), 5)
            refreshHomeStatus()
        }

        if (Build.VERSION.SDK_INT < 23) {
            val explanation = card()
            add(details, explanation)
            add(explanation, label(getString(R.string.local_permission_section), 19, ink, 600))
            add(explanation, label(getString(R.string.local_adb_minimum), 15, muted), 8)
            add(explanation, action(R.string.local_setup_guide) { GuardSetupHelp.showGuide(this) }, 12)
            if (!showsHomeChoice) (controls.parent as? View)?.visibility = View.GONE
            homeAction?.requestFocus() ?: back.requestFocus()
            return
        }

        val actions = stack().apply { gravity = Gravity.CENTER_HORIZONTAL }
        add(controls, actions, if (showsHomeChoice) 8 else 0)
        if (!showsHomeChoice) {
            val badge = ImageView(this).apply {
                setImageDrawable(ControlSymbols.drawable(resources, R.drawable.ph_shield_check, px(37)))
                scaleType = ImageView.ScaleType.CENTER
                setColorFilter(HaloSettingsMaterial.railFocus)
                setBackgroundDrawable(rounded(0xffd5e5fd.toInt()))
            }
            actions.addView(badge, LinearLayout.LayoutParams(px(68), px(68)).apply { bottomMargin = px(15) })
        }
        val routes = LinearLayout(this)
        portButton = action(R.string.local_port, size = 15, height = 42) { choosePort() }
        routes.addView(portButton, LinearLayout.LayoutParams(0, -2, 1f))
        updatePortLabel()
        if (Build.VERSION.SDK_INT >= 30) {
            wirelessButton = action(R.string.wifi_title, size = 15, height = 42) { wirelessSetup(enable = !revoking) }
            routes.addView(wirelessButton, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = px(7) })
        }
        add(actions, routes)
        val heading = if (showsHomeChoice) R.string.local_permission_section else R.string.local_notice_title
        add(actions, label(getString(heading), 17, ink, 600).apply {
            gravity = Gravity.CENTER
        }, 10)
        val brief = if (BuildConfig.HALO_EDITION == "lite") R.string.local_notice_lite else R.string.local_notice_full
        add(actions, label(getString(brief), 14, muted).apply { gravity = Gravity.CENTER }, 5)
        start = action(primaryLabel, foreground = if (revoking) 0xffa51e34.toInt() else ink, height = 39) {
            if (phase == Phase.Authorized && confirmAgain) {
                confirmAgain = false
                applyBatch()
            } else if (revoking) chooseRevokeRoute() else confirm(true)
        }
        add(actions, start, 9)
        stop = action(R.string.local_setup_stop) { endAttempt(R.string.local_permissions_cancelled) }
        add(actions, stop, 6)
        status = label(getString(if (revoking) R.string.local_confirm_revoke else R.string.local_permissions_ready), 14, muted).apply { gravity = Gravity.CENTER }
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        add(actions, status, 9)
        val progress = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            visibility = View.GONE
        }
        actions.addView(progress, LinearLayout.LayoutParams(-1, px(9)))
        busy = progress
        fingerprint = label("", 12, ink).apply { visibility = View.GONE }
        add(actions, fingerprint, 5)
        remaining = action(R.string.local_review_remaining) { startReview() }
        add(actions, remaining, 7)

        val permissions = stack()
        add(details, permissions)
        val toolbar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        toolbar.addView(label(getString(R.string.local_access_status), 19, ink, 600), LinearLayout.LayoutParams(0, -2, 1f))
        refresh = action(R.string.local_setup_check_again, size = 14, height = 32) {
            coocaaStartup = null
            refreshState()
        }
        toolbar.addView(refresh, LinearLayout.LayoutParams(-2, -2))
        add(permissions, toolbar)
        vendorHint = label(getString(R.string.local_vendor_manual_hint), 12, accent)
        add(permissions, vendorHint, 3)
        val applicable = LocalSetupPage.values().filter { it.applies(this) }
        // Keep all permission names and states in sight on the 960 x 540 layout.
        // The corresponding explanation follows focus on longer lists.
        val compact = applicable.size > 4
        applicable.forEach { step ->
            val entry = stack().apply {
                setPadding(px(18), px(4), px(18), px(4))
                minimumHeight = px(31)
                gravity = Gravity.CENTER_VERTICAL
                isFocusable = true
                if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
                setBackgroundDrawable(rowPlate())
            }
            add(permissions, entry, 4)
            val titleRow = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
            add(entry, titleRow)
            val name = label(getString(step.label), 15, ink, 600)
            titleRow.addView(name,
                LinearLayout.LayoutParams(0, -2, 1.08f).apply { rightMargin = px(9) })
            val value = label("", 14, muted).apply { gravity = Gravity.END }
            titleRow.addView(value, LinearLayout.LayoutParams(0, -2, .92f))
            val note = label(getString(step.purpose), 12, muted)
            if (compact) note.visibility = View.GONE
            add(entry, note, 1)
            entry.setOnFocusChangeListener { _, focused ->
                if (compact) note.visibility = if (focused) View.VISIBLE else View.GONE
                name.setTextColor(if (focused) Color.WHITE else ink)
                note.setTextColor(if (focused) Color.WHITE else muted)
                value.setTextColor(if (focused) Color.WHITE else (value.tag as? Int ?: muted))
            }
            entry.setOnClickListener {
                if (phase == Phase.Idle) TvSheet(this).article(
                    getString(step.label), value.text.toString(), getString(step.purpose))
            }
            rows[step] = value
        }
        val help = LinearLayout(this)
        header.addView(help, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = px(16) })
        help.gravity = Gravity.END or Gravity.CENTER_VERTICAL
        guide = action(R.string.local_setup_guide, size = 13, height = 35) {
            GuardSetupHelp.show(this, getString(R.string.local_setup_guide), getString(R.string.local_setup_companion_steps))
        }
        guide.maxWidth = px(210)
        help.addView(guide, LinearLayout.LayoutParams(-2, -2))
        developer = action(R.string.local_permissions_developer, size = 13, height = 35) {
            if (!openSystem(listOf(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS), Intent(Settings.ACTION_SETTINGS))))
                status.setText(R.string.local_permissions_no_page)
        }
        developer.maxWidth = px(210)
        help.addView(developer, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(8) })
        add(page, label(getString(R.string.local_adb_footer), 13, HaloSettingsMaterial.permissionNotice).apply {
            gravity = Gravity.CENTER
            setBackgroundDrawable(rounded(HaloSettingsMaterial.noticePlate))
            setPadding(px(22), px(7), px(22), px(7))
            breakStrategy = LineBreaker.BREAK_STRATEGY_BALANCED
        }, 10)
        // The first onResume reads the state before first draw. Running these same
        // probes here as well doubles binder and vendor-provider work on the UI thread.
        stop.visibility = View.GONE
        remaining.visibility = View.GONE
        val initial = when (entry) {
            R.string.wifi_title -> wirelessButton
            R.string.local_revoke_all -> start
            else -> portButton
        } ?: start
        initial.requestFocusFromTouch()
    }

    private fun stack() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    @Suppress("DEPRECATION")
    private fun card() = stack().apply {
        setPadding(px(14), px(10), px(14), px(10))
        setBackgroundDrawable(rounded(cardColor))
    }

    private fun column(parent: LinearLayout, weight: Float, gap: Int = 0): LinearLayout {
        val scroller = ScrollView(this).apply { isVerticalScrollBarEnabled = false;
            isFillViewport = true
            isFocusable = false
        }
        parent.addView(scroller, LinearLayout.LayoutParams(0, -1, weight).apply { leftMargin = px(gap) })
        return stack().also { scroller.addView(it, FrameLayout.LayoutParams(-1, -2)) }
    }

    private fun rounded(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = px(23).toFloat() }

    private fun rowPlate() = StateListDrawable().apply {
        addState(intArrayOf(-android.R.attr.state_enabled), rounded(cardColor))
        addState(intArrayOf(android.R.attr.state_focused), HaloSettingsMaterial.selection(px(20).toFloat()))
        addState(intArrayOf(), HaloSettingsMaterial.group(px(20).toFloat(), scale))
    }

    private fun controlInk(normal: Int, focused: Int = dark) = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_focused), intArrayOf()),
        intArrayOf(Color.rgb(126, 130, 137), focused, normal),
    )

    private fun label(copy: String, size: Int, color: Int, weight: Int = 400) = TextView(this).apply {
        text = emphasizeHan(copy)
        typeface = interTypeface(this@LocalPermissionActivity, weight)
        includeFontPadding = false
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
    }

    private fun add(parent: LinearLayout, view: View, gap: Int = 0) =
        parent.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(gap) })

    @Suppress("DEPRECATION")
    private fun action(
        title: Int, foreground: Int = ink, size: Int = 16, weight: Int = 600, height: Int = 38, click: () -> Unit,
    ) = Button(this).apply {
        text = emphasizeHan(getString(title))
        isAllCaps = false
        typeface = interTypeface(this@LocalPermissionActivity, weight)
        filterTouchesWhenObscured = true
        if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        if (Build.VERSION.SDK_INT >= 21) stateListAnimator = null
        setPadding(px(10), px(5), px(10), px(5))
        val minPixels = px(height)
        minHeight = minPixels
        minimumHeight = minPixels
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
        setBackgroundDrawable(rowPlate())
        setTextColor(controlInk(foreground))
        setOnClickListener { click() }
    }

    @Suppress("DEPRECATION")
    private fun buildHomeChoice(): LinearLayout {
        val row = stack().apply {
            isFocusable = true
            filterTouchesWhenObscured = true
            minimumHeight = px(64)
            setPadding(px(14), px(7), px(14), px(7))
            setBackgroundDrawable(rowPlate())
            setOnClickListener { chooseHome() }
        }
        val heading = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setDuplicateParentStateEnabled(true)
        }
        if (Build.VERSION.SDK_INT >= 21) {
            val icon = ImageView(this).apply {
                setImageDrawable(ControlSymbols.drawable(resources, R.drawable.ph_house, px(26)))
                setDuplicateParentStateEnabled(true)
                imageTintList = controlInk(ink)
            }
            heading.addView(icon, LinearLayout.LayoutParams(px(26), px(26)).apply { rightMargin = px(8) })
        }
        fun inkLabel(copy: String, size: Int, color: Int, weight: Int = 400) =
            label(copy, size, color, weight).apply {
                setDuplicateParentStateEnabled(true)
                setTextColor(controlInk(color))
            }
        val title = inkLabel("", 19, ink, 600)
        heading.addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        val value = inkLabel("", 13, accent, 500).apply {
            gravity = Gravity.END
            maxWidth = px(135)
        }
        heading.addView(value, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = px(8) })
        add(row, heading)
        add(row, inkLabel(getString(homeHint()), 13, muted).also { homeHelp = it }, 5)
        homeAction = row
        homeTitle = title
        homeValue = value
        return row
    }

    private fun homeHint() = when {
        BuildConfig.HALO_EDITION != "lite" -> R.string.local_home_hint
        Build.VERSION.SDK_INT >= 21 -> R.string.local_home_hint_lite
        else -> R.string.local_home_hint_lite_old
    }

    private fun refreshHomeStatus() {
        val row = homeAction ?: return
        val state = HomeSelection.read(this)
        val home = state.home
        val help = getString(state.hint(homeHint()))
        homeHelp?.text = help
        val title = getString(if (home == true) R.string.cc_setup_home else R.string.local_home_action)
        val value = getString(if (home == false && !state.redirected) R.string.local_home_other else state.label())
        homeTitle?.text = emphasizeHan(title)
        homeValue?.text = emphasizeHan(value)
        row.contentDescription = getString(R.string.halo_setup_named_status, title, value) + "\n" + help
        row.isEnabled = phase == Phase.Idle
    }

    private fun chooseHome() {
        if (!showsHomeChoice || phase != Phase.Idle || !resumed || !hasWindowFocus() || isFinishing) return
        HomeSelection.choose(this) {
            if (Build.VERSION.SDK_INT < 19 || !openSystem(listOf(Intent(Settings.ACTION_HOME_SETTINGS)))) {
                GuardSetupHelp.show(this, getString(R.string.local_home_action), getString(R.string.guide_old_home))
            }
        }
    }

    private fun disclosure() = buildString {
        append(getString(if (BuildConfig.HALO_EDITION == "lite") R.string.local_setup_plan_lite else R.string.local_setup_plan))
        val vendor = rows.keys.filter { it.vendorStartup }
        val canEnable = vendor.filter { it.canEnableStartupByAdb(this@LocalPermissionActivity) }
        if (canEnable.isNotEmpty()) append("\n\n").append(getString(R.string.local_vendor_batch_plan, itemNames(canEnable)))
        if (canEnable.size < vendor.size) append("\n\n").append(getString(R.string.local_vendor_manual_hint))
    }
    @Suppress("DEPRECATION")
    private fun confirm(enable: Boolean, request: WirelessRequest? = null) {
        if (phase != Phase.Idle || notice != null || !resumed || (request == null && !hasWindowFocus())) return
        val title = if (enable) R.string.sheet_grant else R.string.sheet_revoke
        val copy = if (enable) disclosure() + "\n\n" + getString(R.string.local_confirm_enable)
            else getString(R.string.local_confirm_revoke) + "\n\n" + itemNames(rows.keys)
        notice = TvSheet(this).ask(getString(title), copy,
            getString(if (enable) R.string.local_accept_enable else R.string.local_accept_revoke),
            danger = !enable) { wireless = request; pendingConsent = enable }.apply {
            setOnDismissListener {
                notice = null
                main.post { drive() }
            }
        }
    }

    // Keep the system confirmation in the same window. Do not take focus from its dialog.
    @Suppress("DEPRECATION")
    private fun updateConnectionView() {
        val host = setupPage.parent as FrameLayout
        if (phase != Phase.Connecting) {
            val old = connectingCard ?: return
            host.removeView(old)
            connectingCard = null
            setupPage.visibility = View.VISIBLE
            if (start.isEnabled) start.requestFocus() else if (stop.visibility == View.VISIBLE) stop.requestFocus()
            return
        }
        if (connectingCard != null) return
        val screen = stack().apply {
            setBackgroundDrawable(HaloSettingsMaterial.background())
            setPadding(px(46), px(38), px(46), px(48))
        }
        add(screen, label(getString(R.string.local_permissions_connecting), 26, ink, 700))
        val panel = stack().apply {
            gravity = Gravity.CENTER
            setPadding(px(48), px(12), px(48), px(12))
            setBackgroundDrawable(HaloSettingsMaterial.group(px(34).toFloat(), scale))
        }
        screen.addView(panel, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = px(30) })
        if (Build.VERSION.SDK_INT >= 23) {
            val icon = ImageView(this).apply {
                setBackgroundDrawable(GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    intArrayOf(0xFF3459CF.toInt(), 0xFF73AAF8.toInt(), 0xFF6043D6.toInt()))
                    .apply { cornerRadius = px(32).toFloat() })
                setImageDrawable(ControlSymbols.drawable(resources, R.drawable.ph_monitor_play, px(46)))
                setColorFilter(Color.WHITE)
                setPadding(px(25), px(25), px(25), px(25))
            }
            panel.addView(icon, LinearLayout.LayoutParams(px(96), px(96)))
        }
        if (fingerprint.text.isNotBlank()) {
            add(panel, label(fingerprint.text.toString(), 16, ink, 600).apply { gravity = Gravity.CENTER }, 22)
        }
        // The system has no completion percentage for this step. Move one short segment
        // instead of showing a fabricated value or the firmware-specific striped drawable.
        val track = FrameLayout(this).apply { setBackgroundDrawable(rounded(0xFFD8E0F0.toInt())) }
        val segment = View(this).apply { setBackgroundDrawable(rounded(HaloSettingsMaterial.focus)) }
        track.addView(segment, FrameLayout.LayoutParams(px(170), -1))
        panel.addView(track, LinearLayout.LayoutParams(px(546), px(10)).apply { topMargin = px(24) })
        val sweep = android.animation.ObjectAnimator.ofFloat(segment, View.TRANSLATION_X, 0f, px(376).toFloat()).apply {
            duration = 1100L
            repeatMode = android.animation.ValueAnimator.REVERSE
            repeatCount = android.animation.ValueAnimator.INFINITE
        }
        track.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) { sweep.start() }
            override fun onViewDetachedFromWindow(view: View) { sweep.cancel() }
        })
        val cancel = action(R.string.local_setup_stop, height = 48) {
            if (phase == Phase.Connecting) endAttempt(R.string.local_permissions_cancelled)
        }
        cancel.minimumWidth = px(204)
        cancel.isFocusableInTouchMode = true
        panel.addView(cancel, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(26) })
        connectingCard = screen
        setupPage.visibility = View.INVISIBLE
        host.addView(screen, FrameLayout.LayoutParams(-1, -1))
        cancel.requestFocus()
    }

    private fun refreshState() {
        refreshHomeStatus()
        if (!::status.isInitialized) return
        rows.forEach { (step, row) ->
            val state = step.granted(this, coocaaStartup)
            val off = resultMode == false && step.atTarget(this, false, coocaaStartup)
            val attemptedGuard = step == LocalSetupPage.Guard && resultMode == true && state == false
            row.setText(if (off || attemptedGuard) R.string.local_access_off else step.stateTextFor(this, state))
            val tint = if (state == true && !off) Color.rgb(8, 120, 77) else muted
            row.tag = tint
            row.setTextColor(if ((row.parent.parent as? View)?.isFocused == true) Color.WHITE else tint)
        }
        vendorHint.visibility = if (rows.keys.any { it.vendorStartup && !it.canEnableStartupByAdb(this) }) View.VISIBLE else View.GONE
        val missingNow = if (phase == Phase.Idle && resultMode != null) missing() else null
        if (missingNow != null) summarize(missingNow)
        val waiting = phase == Phase.Authorized && confirmAgain
        start.setText(if (waiting) R.string.local_permissions_continue else primaryLabel)
        start.isEnabled = phase == Phase.Idle || waiting
        portButton?.isEnabled = phase == Phase.Idle
        wirelessButton?.isEnabled = !fetching && phase == Phase.Idle
        busy?.visibility = if (phase == Phase.Applying) View.VISIBLE else View.GONE
        stop.visibility = if (phase == Phase.Idle) View.GONE else View.VISIBLE
        val reviewable = phase == Phase.Reviewing && visiting == null && !leavingGuard
        remaining.visibility = if (reviewable || (missingNow != null && reviewableMissing(missingNow).isNotEmpty())) View.VISIBLE else View.GONE
        guide.isEnabled = phase == Phase.Idle || reviewable
        developer.isEnabled = phase == Phase.Idle
        refresh.isEnabled = phase == Phase.Idle || reviewable
        updateConnectionView()
    }

    private fun missing() = rows.keys.filterNot { it.atTarget(this, enabling, coocaaStartup) }
    private fun reviewableMissing(items: List<LocalSetupPage> = missing()) = items.filter { step ->
        !step.vendorStartup || step.intents(this).any { GuardSetupHelp.verifiedSettingsActivity(this, it) != null }
    }
    private fun itemNames(items: Collection<LocalSetupPage>) =
        items.joinToString(getString(R.string.local_item_separator)) { getString(it.label) }

    private fun summarize(missing: List<LocalSetupPage>) {
        status.text = when {
            missing.isEmpty() && enabling && !LocalSetupServices.guardConnected() -> getString(R.string.local_setup_guard_waiting)
            missing.isEmpty() -> getString(if (enabling) R.string.local_all_on else R.string.local_all_off)
            else -> getString(R.string.local_result, rows.size - missing.size, rows.size,
                itemNames(missing))
        }
    }
    /** Generate a one-session identity; the status screen can show its fingerprint before the system prompt. */
    private fun prepareKey() {
        if (!resumed || closed || makingKey || keyFailed || identity != null || link != null || phase != Phase.Idle) return
        val token = generation
        makingKey = true
        worker.execute {
            val key = runCatching { LocalAdbIdentity.create() }.getOrNull()
            runOnUiThread {
                if (token != generation || closed) return@runOnUiThread
                makingKey = false
                keyFailed = key == null
                identity = key
                drive()
            }
        }
    }

    private fun drive() {
        if (closed || !resumed || !hasWindowFocus() || isFinishing || notice != null) return
        pendingConsent?.let { enable ->
            enabling = enable
            selected = LocalAccess.values().filter {
                it.needsChange(this, enable) && LocalAccess.mayRequest(this, it, enable)
            }
            if (wireless != null) {
                val request = checkNotNull(wireless)
                wireless = null
                pendingConsent = null
                resultMode = null
                coocaaStartup = null
                if (selected.isEmpty()) {
                    request.code = ""
                    finishBatch()
                } else connect(null, request)
                return
            }
            if (selected.isNotEmpty() && identity == null && !keyFailed) { prepareKey(); return }
            pendingConsent = null
            resultMode = null
            coocaaStartup = null
            if (selected.isNotEmpty()) {
                val key = identity
                if (key == null) { endAttempt(R.string.local_permissions_refused); return }
                connect(key)
            } else finishBatch()
            return
        }
        if (pendingBatchResult) {
            pendingBatchResult = false
            finishBatch()
            return
        }
        if (phase == Phase.Authorized && !confirmAgain) applyBatch()
        if (pendingReview) nextSystemPage()
    }

    private val portPrefs by lazy { getSharedPreferences("local_adb_port", MODE_PRIVATE) }
    private var portButton: Button? = null
    private var portDialog: Dialog? = null
    private fun selectedPort(): Int? = portPrefs.getInt("port", 5555).takeIf { it in 1..65535 }

    private fun updatePortLabel() {
        portButton?.text = getString(R.string.local_port) + " · " +
            (selectedPort()?.toString() ?: getString(R.string.local_port_auto))
    }

    private fun numberPad(sheet: TvSheet, keypad: LinearLayout,
        current: () -> android.widget.EditText, limit: () -> Int): View? {
        var first: View? = null
        for (row in 0..3) {
            val line = sheet.stack(true)
            for (col in 0..2) {
                val n = row*3 + col + 1
                val digit = when (n) { 10 -> getString(R.string.sheet_port_clear); 11 -> "0"; 12 -> "⌫"; else -> n.toString() }
                val key = sheet.button(digit) {
                    val field = current()
                    when (n) {
                        10 -> field.text.clear()
                        12 -> if (field.length() > 0) field.text.delete(field.length()-1, field.length())
                        else -> if (field.length() < limit()) field.append(digit)
                    }
                    field.setSelection(field.length())
                }
                if (n == 1) first = key
                line.addView(key, LinearLayout.LayoutParams(0,px(60),1f).apply { if (col != 0) leftMargin=px(8) })
            }
            keypad.addView(line, LinearLayout.LayoutParams(-1,-2).apply { if (row != 0) topMargin=px(9) })
        }
        return first
    }

    private fun chooseRevokeRoute() {
        if (Build.VERSION.SDK_INT < 30) return confirm(false)
        TvSheet(this).choices(getString(R.string.guard_revoke_route), listOf(
            (portButton?.text?.toString() ?: getString(R.string.guard_change_port)) to {
                // The picker releases window focus asynchronously. Never bypass the focus check.
                reviewRevoke = true
                showRevokeConfirmation()
            },
            getString(R.string.wifi_title) to { wirelessSetup(enable = false) },
        ), getString(R.string.local_confirm_revoke))
    }

    private fun showRevokeConfirmation() {
        if (!reviewRevoke || !resumed || !hasWindowFocus() || isFinishing) return
        reviewRevoke = false
        confirm(false)
    }

    // Shared with Lite where the minimum API level is 14.
    @android.annotation.SuppressLint("ObsoleteSdkInt")
    private fun wirelessSetup(enable: Boolean = true) {
        if (phase != Phase.Idle || portDialog != null || fetching || !resumed) return
        if (!PairingPackage.trusted(this)) {
            TvSheet(this).ask(getString(R.string.wifi_download),
                getString(R.string.wifi_install_help) + "\n\n" + PairingPackage.URL_TEXT,
                getString(R.string.wifi_download)) {
                fetching = true
                wirelessButton?.isEnabled = false
                status.setText(R.string.wifi_loading)
                worker.execute {
                    val install = runCatching { PairingPackage.download(applicationContext) }.getOrNull()
                    runOnUiThread {
                        if (closed || isFinishing) return@runOnUiThread
                        fetching = false
                        wirelessButton?.isEnabled = phase == Phase.Idle
                        if (phase != Phase.Idle) return@runOnUiThread
                        if (!resumed || install == null || runCatching { startActivity(install) }.isFailure) {
                            status.setText(R.string.wifi_download_failed)
                        } else status.setText(R.string.wifi_install_help)
                    }
                }
            }
            return
        }
        showPairingForm(enable)
    }

    private fun showPairingForm(enable: Boolean) {
        val sheet = TvSheet(this)
        val dialog = sheet.dialog
        dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        portDialog = dialog
        val body = sheet.stack(true)
        val info = sheet.stack()
        val pad = sheet.stack()
        body.addView(info, LinearLayout.LayoutParams(0, -2, 1.2f))
        body.addView(pad, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = px(24) })
        info.addView(sheet.text(getString(R.string.wifi_title), 21, ink, true))
        val intro = sheet.text(getString(R.string.guard_wifi_prompt), 13, muted)
        info.addView(intro, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(5) })
        var active: android.widget.EditText? = null
        fun field(title: Int, description: Int, secret: Boolean = false): android.widget.EditText {
            val row = sheet.stack(true).apply { gravity = Gravity.CENTER_VERTICAL }
            val labels = sheet.stack()
            labels.addView(sheet.text(getString(title), 15, ink, true).apply { gravity = Gravity.START })
            if (!secret) labels.addView(sheet.text(getString(description), 12, muted).apply { gravity = Gravity.START })
            row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            info.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8) })
            return android.widget.EditText(this).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                    (if (secret) android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD else 0)
                isSingleLine = true
                isSaveEnabled = false
                if (Build.VERSION.SDK_INT >= 26) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                if (Build.VERSION.SDK_INT >= 21) showSoftInputOnFocus = false
                filters = arrayOf(android.text.InputFilter.LengthFilter(if (secret) 6 else 5))
                contentDescription = getString(title)
                hint = if (secret) "••• •••" else getString(R.string.local_port_auto)
                gravity = Gravity.CENTER
                filterTouchesWhenObscured = true
                setHintTextColor(muted)
                setTextColor(ink)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, px(15).toFloat())
                setPadding(px(14), 0, px(14), 0)
                setBackgroundDrawable(rounded(Color.WHITE))
                fun select() {
                    active?.setBackgroundDrawable(rounded(Color.WHITE))
                    active = this
                    setBackgroundDrawable(rounded(0xffcfdefe.toInt()).apply { setStroke(px(2), accent) })
                }
                setOnFocusChangeListener { _, focused -> if (focused) select() }
                setOnClickListener { select() }
                row.addView(this, LinearLayout.LayoutParams(px(161), px(42)).apply { leftMargin = px(8) })
            }
        }
        val pair = field(R.string.guard_pair_short, R.string.guard_pair_location)
        val pin = field(R.string.guard_code_short, R.string.wifi_code, true)
        val connect = field(R.string.guard_link_short, R.string.guard_link_location)
        var paired = false
        lateinit var toggle: TextView
        toggle = sheet.button(getString(R.string.guard_already_paired)) {
            paired = !paired
            toggle.setText(if (paired) R.string.guard_repair_code else R.string.guard_already_paired)
            for (input in listOf(pair, pin)) {
                input.text.clear()
                input.error = null
                (input.parent as View).visibility = if (paired) View.GONE else View.VISIBLE
            }
            intro.setText(if (paired) R.string.guard_wifi_hint else R.string.guard_wifi_prompt)
            (if (paired) connect else pair).requestFocusFromTouch()
        }
        info.addView(toggle, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8) })
        fun submit() {
            val secret = pin.text.toString()
            val p = LocalAdbEndpoints.port(pair.text.toString())
            val c = LocalAdbEndpoints.port(connect.text.toString())
            val bad = when {
                pair.length() > 0 && p == null -> pair
                !paired && !WirelessProtocol.validCode(secret) -> pin
                connect.length() > 0 && (c == null || c == p) -> connect
                else -> null
            }
            if (bad != null) {
                bad.requestFocus()
                bad.error = getString(if (bad == pin) R.string.wifi_code else R.string.wifi_ports)
                return
            }
            val next = WirelessRequest(p, secret, c)
            dialog.dismiss()
            main.post {
                if (resumed && !isFinishing && phase == Phase.Idle) confirm(enable, next)
            }
        }
        dialog.setOnDismissListener { pin.text.clear(); portDialog = null }
        val submitLabel = if (enable) R.string.sheet_grant else R.string.sheet_revoke
        info.addView(sheet.button(getString(submitLabel), danger = !enable) { submit() },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(10) })
        numberPad(sheet, pad, { active ?: pair }, { if (active === pin) 6 else 5 })
        pad.addView(sheet.text(getString(R.string.guard_pair_expired), 12, muted),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(8) })
        sheet.append(body)
        sheet.present(832, pair)
    }

    private fun choosePort() {
        if (phase != Phase.Idle || portDialog != null) return
        val sheet = TvSheet(this)
        val dialog = sheet.dialog
        portDialog = dialog
        dialog.setOnDismissListener { portDialog = null }
        fun save(port: Int) {
            if (phase == Phase.Idle) {
                portPrefs.edit().putInt("port", port).apply()
                updatePortLabel()
            }
            dialog.dismiss()
        }
        val body = sheet.stack(true)
        val info = sheet.stack()
        val keypad = sheet.stack()
        body.addView(info, LinearLayout.LayoutParams(0,-2,1f))
        body.addView(keypad, LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin = px(32) })
        val field = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            hint = selectedPort()?.toString() ?: getString(R.string.local_port_auto)
            contentDescription = getString(R.string.guard_manual_port)
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(18).toFloat())
            isSaveEnabled = false
            filterTouchesWhenObscured = true
            if (android.os.Build.VERSION.SDK_INT >= 21) showSoftInputOnFocus = false
            else setRawInputType(android.text.InputType.TYPE_NULL)
            setTextColor(ink)
            setHintTextColor(muted)
            setPadding(px(15), 0, px(15), 0)
            setBackgroundDrawable(android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), rounded(0xffeaf2ff.toInt()).apply { setStroke(px(2), accent) })
                addState(intArrayOf(), rounded(Color.WHITE))
            })
        }
        info.addView(sheet.text(getString(R.string.local_port), 23, ink, true))
        info.addView(field, LinearLayout.LayoutParams(-1,px(50)).apply { topMargin=px(15) })
        val help = sheet.text(getString(R.string.local_port_help), 14, muted)
        info.addView(help, LinearLayout.LayoutParams(-1,-2).apply { topMargin=px(12) })
        val buttons = sheet.stack(true)
        val saveButton = sheet.button(getString(R.string.profile_save)) {
            val raw = field.text.toString().trim()
            val value = LocalAdbEndpoints.port(raw)
            when {
                raw.isEmpty() -> dialog.dismiss()
                value == null -> { field.error = getString(R.string.local_port_error); field.requestFocus() }
                else -> save(value)
            }
        }
        buttons.addView(saveButton, LinearLayout.LayoutParams(0,-2,1f))
        buttons.addView(sheet.button(getString(android.R.string.cancel)) { dialog.dismiss() },
            LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin=px(9) })
        info.addView(buttons, LinearLayout.LayoutParams(-1,-2).apply { topMargin=px(14) })
        val presets = sheet.stack(true)
        presets.addView(sheet.button(getString(R.string.local_port_auto)) { save(0) }, LinearLayout.LayoutParams(0,-2,1f))
        presets.addView(sheet.button(getString(R.string.guard_default_port)) { save(5555) },
            LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin=px(9) })
        info.addView(presets, LinearLayout.LayoutParams(-1,-2).apply { topMargin=px(7) })
        val first = numberPad(sheet, keypad, { field }, { 5 })
        sheet.append(body)
        sheet.present(832, first ?: field)
    }

    private fun connect(key: LocalAdbIdentity?, request: WirelessRequest? = null) {
        identity = null
        val port = selectedPort()
        val connection: LocalGrantSession = if (request == null) LocalPermissionLink() else WirelessLink(applicationContext)
        link = connection
        phase = Phase.Connecting
        showFingerprint(key)
        confirmAgain = false
        approvalLostFocus = false
        status.setText(R.string.local_permissions_connecting)
        refreshState()
        main.postDelayed(timeout, 60_000)
        worker.execute {
            try {
                if (connection is WirelessLink) connection.connect(checkNotNull(request))
                else (connection as LocalPermissionLink).connect(checkNotNull(key), LocalAdbEndpoints.forService(applicationContext, port))
                runOnUiThread {
                    if (link === connection) {
                        main.removeCallbacks(checkDenial)
                        phase = Phase.Authorized
                        status.setText(R.string.local_permissions_authorized)
                        refreshState()
                        if (confirmAgain) start.requestFocus()
                        drive()
                    }
                }
            } catch (e: Exception) {
                val message = when (e) {
                    is LocalAdbFailure -> e.messageId
                    is SocketTimeoutException -> R.string.local_permissions_timeout
                    is ConnectException -> R.string.local_permissions_closed
                    else -> if (request != null) R.string.wifi_pair_failed else R.string.local_permissions_refused
                }
                runOnUiThread { if (link === connection) endAttempt(message) }
            }
        }
    }
    private fun applyBatch() {
        val connection = link ?: return
        if (phase != Phase.Authorized || !resumed || !hasWindowFocus() || confirmAgain || isFinishing) return
        phase = Phase.Applying
        val enable = enabling
        val work = selected.toList()
        if (!enable && !LocalAccess.systemOnly(this)) LocalSetupServices.stopGuardRecovery(this)
        refreshState()
        worker.execute {
            var startupReadback: Boolean? = null
            for (access in work) {
                if (!access.needsChange(this, enable) || !LocalAccess.mayRequest(this, access, enable)) continue
                try {
                    val verified = connection.apply(this, access, enable)
                    if (access == LocalAccess.CoocaaAutoStart) startupReadback = verified
                } catch (failure: Exception) {
                    // Some vendor services complete the operation before closing the ADB stream.
                    // Keep completed changes, close this transport and let OS readback decide what remains.
                    android.util.Log.i("HaloTVPermissions", "Local session ended at " + access.name +
                        " (" + failure.javaClass.simpleName + "); target reached=" + (access.allowed(this) == enable))
                    break
                }
            }
            runOnUiThread {
                if (link !== connection) return@runOnUiThread
                coocaaStartup = startupReadback
                closeSession()
                phase = Phase.Reviewing
                pendingBatchResult = true
                drive()
            }
        }
    }

    /** Only the app's own active AccessibilityService can disable itself. Never switch off global Accessibility. */
    private fun finishBatch() {
        if (!resumed || !hasWindowFocus() || isFinishing) { endAttempt(R.string.local_permissions_cancelled); return }
        if (LocalAccess.systemOnly(this)) { startReview(); return }
        if (enabling && !LocalSetupPage.Guard.atTarget(this, true) && LocalSetupServices.canRestoreGuard(this)) {
            phase = Phase.Applying
            refreshState()
            val token = generation
            worker.execute {
                runCatching { LocalSetupServices.restoreGuard(applicationContext) }
                runOnUiThread { if (!closed && token == generation && resumed) reviewAfterGrant() }
            }
        } else if (!enabling) {
            LocalSetupServices.stopGuardRecovery(this)
            phase = Phase.Reviewing
            leavingGuard = true
            refreshState()
            waitForGuardRelease(generation, SystemClock.uptimeMillis() + 2500, requested = false)
        } else reviewAfterGrant()
    }

    private fun reviewAfterGrant() {
        // Keep a successful first-time Guard activation visible. The viewer can open
        // remaining vendor settings from the result instead of being taken away immediately.
        if (enabling && LocalSetupPage.Guard.atTarget(this, true)) showResult() else startReview()
    }

    private fun waitForGuardRelease(token: Int, deadline: Long, requested: Boolean) {
        if (closed || token != generation) return
        if (!resumed || !hasWindowFocus() || Build.VERSION.SDK_INT < 24 ||
            LocalSetupPage.Guard.atTarget(this, false) || SystemClock.uptimeMillis() >= deadline) {
            leavingGuard = false
            review.clear()
            review.addAll(reviewableMissing())
            pendingReview = true
            drive()
            return
        }
        val sent = requested || LocalSetupServices.disableBoundGuard()
        main.postDelayed({ waitForGuardRelease(token, deadline, sent) }, 200)
    }

    private fun startReview() {
        if (closed || !resumed || !hasWindowFocus() || visiting != null || leavingGuard) return
        // A user can explicitly skip a system step with Back, then continue with the next one.
        if (phase != Phase.Reviewing || review.isEmpty()) {
            review.clear()
            review.addAll(reviewableMissing())
        }
        phase = Phase.Reviewing
        pendingReview = true
        refreshState()
        nextSystemPage()
    }
    private fun nextSystemPage() {
        if (!pendingReview || visiting != null || !resumed || !hasWindowFocus() || closed) return
        pendingReview = false
        while (review.isNotEmpty()) {
            val step = review.removeAt(0)
            if (step.atTarget(this, enabling, coocaaStartup)) continue
            if (openSystem(step.intents(this), true)) {
                visiting = step
                status.text = getString(if (enabling) R.string.local_setup_step else R.string.local_release_step, getString(step.label))
                refreshState()
                return
            }
        }
        showResult()
    }

    private fun showResult() {
        review.clear()
        pendingReview = false
        if (enabling && !LocalAccess.systemOnly(this)) LocalSetupServices.noteGuardApproved(this)
        phase = Phase.Idle
        resultMode = enabling
        refreshState()
        if (enabling && LocalSetupPage.Guard.atTarget(this, true) && !LocalSetupServices.guardConnected()) {
            main.removeCallbacks(reread)
            main.postDelayed(reread, 2000)
        }
        if (currentFocus == null) start.requestFocus()
        prepareKey()
    }

    private fun openSystem(candidates: List<Intent>, reviewing: Boolean = false): Boolean {
        for (candidate in candidates) {
            val actual = GuardSetupHelp.verifiedSettingsActivity(this, candidate) ?: continue
            if (runCatching { if (reviewing) startActivityForResult(actual, REVIEW_REQUEST) else startActivity(actual) }.isSuccess)
                return true
        }
        return false
    }
    @Deprecated("TV settings return through this callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == HomeSelection.REQUEST) {
            refreshHomeStatus()
            return
        }
        if (requestCode != REVIEW_REQUEST) return
        val step = visiting ?: return
        visiting = null
        pendingReview = step.atTarget(this, enabling, coocaaStartup) || review.isEmpty()
        if (!pendingReview) status.text = getString(R.string.local_setup_skipped, getString(step.label))
        refreshState()
        if (!pendingReview) remaining.requestFocus()
    }

    private fun showFingerprint(key: LocalAdbIdentity?) {
        if (!::fingerprint.isInitialized) return
        fingerprint.text = key?.let { getString(R.string.local_permissions_fingerprint, it.fingerprint) }.orEmpty()
        fingerprint.visibility = if (key == null) View.GONE else View.VISIBLE
    }

    private fun closeSession() {
        main.removeCallbacks(timeout)
        main.removeCallbacks(checkDenial)
        val old = link
        link = null
        runCatching { old?.close() }
        confirmAgain = false
        approvalLostFocus = false
        showFingerprint(null)
    }
    private fun endAttempt(message: Int) {
        generation++
        makingKey = false
        keyFailed = false
        pendingConsent = null
        identity = null
        closeSession()
        resultMode = null
        pendingBatchResult = false
        pendingReview = false
        leavingGuard = false
        visiting = null
        review.clear()
        phase = Phase.Idle
        if (!closed && !isFinishing && ::status.isInitialized) {
            status.setText(message)
            refreshState()
            prepareKey()
        }
    }
    override fun onResume() {
        super.onResume()
        resumed = true
        if (!::status.isInitialized) {
            refreshHomeStatus()
            return
        }
        observing = runCatching {
            for (key in listOf(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, Settings.Secure.ACCESSIBILITY_ENABLED, "enabled_notification_listeners"))
                contentResolver.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
        }.onFailure { runCatching { contentResolver.unregisterContentObserver(observer) } }.isSuccess
        refreshState()
        prepareKey()
        drive()
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) {
            if (phase == Phase.Connecting) approvalLostFocus = true
            main.removeCallbacks(checkDenial)
        } else {
            showRevokeConfirmation()
            if (showEntry && resumed && !isFinishing) {
                showEntry = false
                // Only show the selected form. The existing confirmation is still mandatory.
                when (entry) {
                    R.string.wifi_title -> wirelessButton?.performClick()
                    R.string.local_revoke_all -> start.performClick()
                }
            }
            if (phase == Phase.Connecting && approvalLostFocus) {
                approvalLostFocus = false
                main.postDelayed(checkDenial, 6000)
            }
            drive()
        }
    }
    override fun onPause() {
        reviewRevoke = false
        resumed = false
        if (phase == Phase.Idle || phase == Phase.Reviewing) coocaaStartup = null
        if (observing) {
            runCatching { contentResolver.unregisterContentObserver(observer) }
            observing = false
        }
        main.removeCallbacks(reread)
        if (phase == Phase.Applying) endAttempt(R.string.local_permissions_cancelled)
        super.onPause()
    }
    override fun onStop() {
        if (phase == Phase.Connecting) confirmAgain = true
        else if (phase == Phase.Authorized || phase == Phase.Applying) endAttempt(R.string.local_permissions_cancelled)
        if (phase == Phase.Idle) {
            pendingConsent = null
            generation++
            makingKey = false
            keyFailed = false
            identity = null
            showFingerprint(null)
        }
        super.onStop()
    }
    override fun onDestroy() {
        portDialog?.dismiss()
        closed = true
        wireless?.code = ""
        wireless = null
        generation++
        pendingConsent = null
        main.removeCallbacksAndMessages(null)
        notice?.dismiss()
        closeSession()
        worker.shutdownNow()
        super.onDestroy()
    }
    internal companion object {
        private const val EXTRA_ENTRY = "guard.entry"
        fun intent(context: android.content.Context, entry: Int) =
            Intent(context, LocalPermissionActivity::class.java).putExtra(EXTRA_ENTRY, entry)

        private const val REVIEW_REQUEST = 810
    }
}
