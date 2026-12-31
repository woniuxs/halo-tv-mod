package app.orchard.tv.lite

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.orchard.tv.lite.Ui.textPx
import java.net.NetworkInterface
import java.util.Calendar

/** Keep sheet text legible regardless of the wallpaper behind it. */
class GlassBox(context: Context, radius: Float) : FrameLayout(context) {
    init { setBackgroundDrawable(HaloSettingsMaterial.panel(Ui.px(maxOf(radius, 32f)))) }
}

object Glass {
    /** The frosted wallpaper panels are made from; null in no wallpaper's light. */
    @Volatile var frost: Bitmap? = null

    val PANEL_TINT = ColorMatrixColorFilter(floatArrayOf(
        0.48f, 0f, 0f, 0f, 14f,
        0f, 0.48f, 0f, 0f, 14f,
        0f, 0f, 0.48f, 0f, 14f,
        0f, 0f, 0f, 1f, 0f,
    ))
}

/** A line of text in one of the full app's Type styles. */
fun Context.label(text: String, size: Float, weight: Int, color: Int = HaloSettingsMaterial.ink, display: Boolean = false, spacingEm: Float = 0f): TextView =
    LiteLabel(this).apply {
        this.text = text
        setTextColor(color)
        textPx(size)
        typeface = Ui.font(weight, if (display) 32f else 14f)
        includeFontPadding = false
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
        if (spacingEm != 0f && Build.VERSION.SDK_INT >= 21) letterSpacing = spacingEm
    }

private fun space(context: Context, h: Float) = View(context).apply { layoutParams = LinearLayout.LayoutParams(1, Ui.pxi(h)) }

private fun LinearLayout.add(v: View, w: Int = LinearLayout.LayoutParams.MATCH_PARENT, h: Int = LinearLayout.LayoutParams.WRAP_CONTENT, top: Float = 0f): View {
    addView(v, LinearLayout.LayoutParams(w, h).apply { topMargin = Ui.pxi(top) })
    return v
}

/** Control Center pages, including Lite-only verified online and phone updates. */
enum class CcPage {
    Main, Boot, Inputs, Color, Update, Power, Setup, ManualSetup;

    /** Match each page’s on-screen back button. A desktop shortcut has no parent panel. */
    internal fun backPage(fromDesktop: Boolean): CcPage? = when {
        this == Main -> null
        this == ManualSetup -> Setup
        fromDesktop -> null
        else -> Main
    }
}

/**
 * Control Center, as the full app's ControlCenter main page: the time and date with the network,
 * three round buttons (inputs, network, settings), volume and brightness, Personalize, what the TV
 * starts on, and whether Aerial is the TV's Home. Home stays sharp behind it under a dark veil.
 * System settings and changes to power permissions go through the parental PIN ([locked]).
 */
class ControlCenter(
    context: Context,
    close: () -> Unit,
    page: CcPage,
    private val open: (Intent) -> Unit,
    private val locked: (() -> Unit) -> Unit,
    private val personalize: () -> Unit,
    private val wallpaper: () -> Unit,
    private val screensaver: () -> Unit,
    private val showSupport: () -> Unit,
    private val colorChanged: () -> Unit,
    private val goTo: (CcPage) -> Unit,
    private val bootLabel: String?,
    private val clearBoot: () -> Unit,
    private val noInputs: () -> Unit,
    /** Kids and Elders mode: leaving it (behind the PIN), and back into it. */
    private val kidsLeave: () -> Unit = {},
    private val kidsToggle: (KidsKind) -> Unit = {},
    private val shortcut: (DesktopShortcut) -> Unit,
    private val returnFrom: CcPage? = null,
    resumeFrom: ControlCenter? = null,
    private val jumpToSetting: (Int, Int) -> Unit = { _, _ -> personalize() },
    private val launchSetup: (Intent) -> Boolean = { intent ->
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    },
) : Sheet(context, close) {
    val floatingMain = page == CcPage.Main && !Kids.active
    private val layoutPrefs = ControlLayout.load(context)
    private val powerPage = page == CcPage.Power
    private var controlEditor: ControlEditor? = null
    private var networkButton: QuickControl? = null
    private var networkGlyph = Glyph.HaloNetwork
    private var networkLabel = R.string.cc_network
    fun updateNetwork(status: NetStatus) {
        networkGlyph = status.shortcutGlyph
        networkButton?.glyph = networkGlyph
        networkLabel = if (status.vpn) R.string.net_vpn else R.string.cc_network
        networkButton?.caption = context.getString(networkLabel)
    }
    @Volatile internal var frostGeneration = 0
    private var glassFade: android.animation.ValueAnimator? = null
    // Copy the tiny immutable sample only, never retain the old view or its callbacks.
    private var frostedHome: Bitmap? = if (floatingMain) resumeFrom?.frostedHome else null
    internal val hasFrost get() = frostedHome != null
    private var glassAmount = if (hasFrost) 1f else 0f
    private lateinit var contentPlate: View
    private val veil = object : View(context) {
        private val backdrop = ControlCenterFrost.Backdrop()
        override fun onDraw(canvas: Canvas) {
            if (floatingMain) {
                backdrop.draw(canvas, width.toFloat(), height.toFloat(), contentPlate.alpha,
                    frostedHome, glassAmount, !animatedBackdrop)
            } else canvas.drawColor(0x73000000)
        }
    }
    internal var animatedBackdrop = hasFrost

    internal fun exitAnimation(done: () -> Unit): android.animation.ValueAnimator {
        contentPlate.animate().cancel()
        val startOpacity = contentPlate.alpha
        val startX = contentPlate.translationX
        return android.animation.ValueAnimator.ofFloat(1f, 0f).apply {
            duration = TvMotion.Natural.closeControls.toLong()
            addUpdateListener {
                val exitOpacity = it.animatedValue as Float
                contentPlate.alpha = startOpacity * exitOpacity
                contentPlate.translationX = startX + contentPlate.width * .018f * (1f - exitOpacity)
                veil.invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) = done()
            })
        }
    }

    internal fun setFrostedHome(image: Bitmap) {
        glassFade?.cancel()
        glassFade = null
        val replacing = frostedHome != null
        frostedHome = image
        if (replacing || !isHardwareAccelerated) {
            glassAmount = 1f
            veil.invalidate()
            return
        }
        glassFade = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = TvMotion.Light.page.toLong()
            addUpdateListener { glassAmount = it.animatedValue as Float; veil.invalidate() }
            start()
        }
    }

    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.pxi(16f), Ui.pxi(16f), Ui.pxi(16f), Ui.pxi(16f)) }

    private var kidsTimeLabel: TextView? = null
    private var kidsDateLabel: TextView? = null

    fun refreshTime() {
        kidsTimeLabel?.text = timeText(context)
        kidsDateLabel?.text = dateText()
    }

    private var homeAction: MenuRow? = null
    private var guardAction: MenuRow? = null
    private var guardRow = 0
    private var guardNote: TextView? = null
    private var restrictedAction: MenuRow? = null
    private val guardListener: () -> Unit = ::refreshSetupStatus
    private var updateEntry: MenuRow? = null
    private var onlineButton: MenuRow? = null
    private var pendingButton: MenuRow? = null
    private var updateStatus: TextView? = null
    private var releaseNotes: TextView? = null
    private val updateListener: () -> Unit = { refreshUpdateUi() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (homeAction != null) {
            LiteHomeGuard.observe(guardListener)
            refreshSetupStatus()
        }
        // The main badge depends on the online release only. APK revalidation
        // belongs on the Update page, not in every control-center transition.
        if (updateEntry != null || onlineButton != null) {
            LiteOnlineUpdates.observe(updateListener)
            if (onlineButton != null) LiteOnlineUpdates.refreshUploaded(context)
            refreshUpdateUi()
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) refreshSetupStatus()
    }

    private fun refreshSetupStatus() {
        val home = homeAction ?: return
        fun MenuRow.state(label: Int) {
            val status = context.getString(label)
            trailing = status
            contentDescription = context.getString(R.string.halo_setup_named_status, text, status)
            invalidate()
        }
        home.state(HomeSelection.read(context).label())
        guardAction?.apply {
            val connected = LiteHomeGuard.connected()
            val enabled = LiteHomeGuard.enabledForSetup(context)
            state(GuardSetupHelp.guardLabel(connected, enabled))
            val hint = GuardSetupHelp.connectionHint(connected, enabled)
            guardNote?.apply {
                text = hint?.let(context::getString)
                visibility = if (hint != null) View.VISIBLE else View.GONE
            }
            restrictedAction?.let {
                val visible = !connected && GuardSetupHelp.restrictedSettingsBlocked(context) == true
                if (!visible && focused === it) focusFirst(guardRow)
                showRow(it, visible)
            }
        }
    }

    override fun onDetachedFromWindow() {
        glassFade?.cancel()
        glassFade = null
        controlEditor?.dismiss()
        controlEditor = null
        LiteHomeGuard.removeObserver(guardListener)
        LiteOnlineUpdates.removeObserver(updateListener)
        super.onDetachedFromWindow()
    }

    init {
        if (page == CcPage.Setup) {
            val target = if (returnFrom == CcPage.ManualSetup) R.string.local_manual_title else 0
            contentPlate = GuardPanel(context, target,
                manual = { locked { goTo(CcPage.ManualSetup) } },
                protectedAction = { id -> locked { GuardPanel.launch(context, id) } },
                close = { goTo(CcPage.Main) })
            addView(contentPlate, LayoutParams(-1, -1))
            contentPlate.enterPanel(side = false, page = true, fromAlpha = resumeFrom?.contentPlate?.alpha ?: 0f)
        } else buildPanel(context, page, resumeFrom)
    }

    override fun onKey(e: android.view.KeyEvent): Boolean {
        if (contentPlate is GuardPanel && e.keyCode != android.view.KeyEvent.KEYCODE_BACK) return false
        return super.onKey(e)
    }

    private fun buildPanel(context: Context, page: CcPage, resumeFrom: ControlCenter?) {
        val floating = floatingMain
        val guardPage = page == CcPage.ManualSetup
        if (!guardPage) addView(veil, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val panel = when {
            guardPage -> FrameLayout(context).apply { setBackgroundDrawable(HaloSettingsMaterial.background()) }
            floating -> FrameLayout(context)
            else -> GlassBox(context, 24f)
        }
        if (floating) {
            col.setPadding(Ui.pxi(2f), 0, Ui.pxi(2f), 0)
        }
        val panelHeight = if (guardPage) Ui.screenH else (Ui.screenH - Ui.pxi(48f)).coerceAtLeast(Ui.pxi(200f))
        if (powerPage) {
            // Also fits the remote-only guidance on pre-Lollipop devices.
            addView(panel, LayoutParams(minOf(Ui.pxi(510f), Ui.screenW - Ui.pxi(48f)), LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
                topMargin = Ui.pxi(24f)
                bottomMargin = topMargin
            })
            col.setPadding(Ui.pxi(25f), Ui.pxi(20f), Ui.pxi(25f), Ui.pxi(20f))
        } else if (guardPage) {
            addView(panel, LayoutParams(-1, -1))
            col.setPadding(0, 0, 0, 0)
            col.gravity = Gravity.CENTER_VERTICAL
        } else {
            val panelWidth = ControlCenterFrost.PANEL_WIDTH
            addView(panel, LayoutParams(Ui.pxi(panelWidth), panelHeight, Gravity.TOP or Gravity.END).apply {
                topMargin = Ui.pxi(24f)
                rightMargin = Ui.pxi(ControlCenterFrost.END_INSET)
            })
        }
        val contentViewport = Viewport(context)
        if (guardPage) {
            val layout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Ui.pxi(27f), Ui.pxi(24f), Ui.pxi(27f), Ui.pxi(24f))
            }
            panel.addView(layout, LayoutParams(-1, -1))
            val title = R.string.local_manual_title
            val back = MenuRow(context, Glyph.ChevronLeft, context.getString(title), labelSize = 25f, rowHeight = 44f).apply {
                settingsMaterial = true
                contentDescription = text
                action = { goTo(CcPage.Setup) }
            }
            // Reserve both chevron and padding even for the longest translated heading.
            val heading = Ui.text(25f, 500).measureText(back.text).toInt() + Ui.pxi(66f)
            layout.add(back, w = maxOf(Ui.pxi(340f), heading).coerceAtMost((Ui.screenW - Ui.pxi(54f)).coerceAtLeast(1)))
            row(back)
            val split = LinearLayout(context)
            layout.addView(split, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = Ui.pxi(16f) })
            val hero = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(Ui.pxi(22f), Ui.pxi(20f), Ui.pxi(22f), Ui.pxi(20f))
                setBackgroundDrawable(HaloSettingsMaterial.group(Ui.px(34f), Ui.px(1f)))
            }
            split.addView(hero, LinearLayout.LayoutParams(0, -1, .296f))
            val symbol = FrameLayout(context).apply {
                setBackgroundDrawable(fixedSettingsPlate(24f, 0xffd5e5fd.toInt()))
                addView(GlyphView(context, Glyph.Switches, 38f, HaloSettingsMaterial.railFocus),
                    LayoutParams(Ui.pxi(38f), Ui.pxi(38f), Gravity.CENTER))
            }
            hero.addView(symbol, LinearLayout.LayoutParams(Ui.pxi(74f), Ui.pxi(74f)))
            hero.add(context.label(context.getString(title), 22f, 600, HaloSettingsMaterial.ink).apply {
                gravity = Gravity.CENTER
                setSingleLine(false)
                ellipsize = null
            }, top = 19f)
            val about = if (LiteHomeGuard.supported()) R.string.local_home_hint_lite else R.string.local_home_hint_lite_old
            hero.add(context.label(context.getString(about), 15f, 400, HaloSettingsMaterial.muted).apply {
                gravity = Gravity.CENTER
                setSingleLine(false)
            }, top = 17f)
            split.addView(contentViewport, LinearLayout.LayoutParams(0, -1, .68f).apply { leftMargin = Ui.pxi(24f) })
            val footer = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, Ui.pxi(3f), 0, 0)
            }
            val text = if (Build.VERSION.SDK_INT >= 23) R.string.local_manual_footer else R.string.local_manual_footer_legacy
            footer.add(context.label(context.getString(text), 13f, 400, HaloSettingsMaterial.permissionNotice).apply {
                setBackgroundDrawable(fixedSettingsPlate(34f, HaloSettingsMaterial.noticePlate))
                setPadding(Ui.pxi(18f), Ui.pxi(7f), Ui.pxi(18f), Ui.pxi(7f))
                setSingleLine(false)
                ellipsize = null
                gravity = Gravity.CENTER_HORIZONTAL
            }, top = 8f)
            layout.add(footer)
            contentViewport.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                viewport = bottom - top
                keepInView()
            }
        } else {
            panel.addView(contentViewport, LayoutParams(LayoutParams.MATCH_PARENT,
                if (powerPage) LayoutParams.WRAP_CONTENT else LayoutParams.MATCH_PARENT))
            if (powerPage) contentViewport.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
                viewport = bottom - top
                keepInView()
            }
        }
        contentPlate = panel
        // The backdrop must not jump to full opacity while the controls are still invisible.
        if (floatingMain && Build.VERSION.SDK_INT >= 19) {
            panel.animate().setUpdateListener { veil.invalidate() }
        }
        panel.enterPanel(side = floatingMain, page = guardPage, fromAlpha = resumeFrom?.contentPlate?.alpha ?: 0f)
        contentViewport.addView(col, LayoutParams(-1, -2, Gravity.TOP))
        scroller = col
        viewport = panelHeight
        if (floatingMain) {
            val (row, column) = main()
            focusFirst(row, column)
        } else {
            when (page) {
                CcPage.Main -> kidsMain()
                CcPage.Boot -> boot()
                CcPage.Inputs -> inputs()
                CcPage.Color -> color()
                CcPage.Update -> update()
                CcPage.Power -> power()
                CcPage.Setup -> Unit
                CcPage.ManualSetup -> setupManual()
            }
            // In Kids mode on leaving it, as the full app.
            focusFirst(when {
                page == CcPage.ManualSetup || page == CcPage.Inputs -> 1
                powerPage -> rowCount - 1 // Start on Cancel, not the power action.
                page == CcPage.Main && rowCount > 1 -> 1
                else -> 0
            })
        }
    }

    private fun volumeRow(): SliderRow = SliderRow(
        context,
        glyph = { Glyph.HaloVolume },
        read = { audio.getStreamVolume(AudioManager.STREAM_MUSIC) to audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC) },
        write = { audio.setStreamVolume(AudioManager.STREAM_MUSIC, it, 0) },
        shown = { v, _ -> if (v == 0) context.getString(R.string.cc_muted) else v.toString() },
        requireConfirm = true,
    )

    /** Kids and Elders mode's page, as the full app's KidsPage: the time, volume, the day's time left, leaving. */
    private fun kidsMain() {
        col.add(context.label(timeText(context), 27.3f, 600, spacingEm = 0.05f).also { kidsTimeLabel = it })
        col.add(context.label(dateText(), 13f, 500, HaloSettingsMaterial.muted).also { kidsDateLabel = it }, top = 4f)
        kidsTimeLine(context)?.let { col.add(context.label(it, 13f, 500, HaloSettingsMaterial.muted), top = 6f) }
        // A box or stick with its volume fixed has no sound level of its own (OutputDevice, #1307).
        val volume = if (OutputDevice.showsVolume(context)) volumeRow() else null
        if (volume != null) col.add(volume, top = 12f)
        val leave = MenuRow(context, Glyph.Shield, context.getString(if (Kids.kind == KidsKind.Kids) R.string.cc_kids_leave else R.string.cc_elders_leave))
            .apply { action = kidsLeave }
        col.add(leave, top = if (volume != null) 6f else 12f)
        if (volume != null) row(volume)
        row(leave)
    }

    private fun main(): Pair<Int, Int> {
        fun actionsRow(vararg controls: Control) {
            val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            controls.forEachIndexed { index, control ->
                control.controlCenterGlass = true
                if (control is MenuRow) {
                    control.iconSize = ControlCenterFrost.ROW_ICON_SIZE
                    control.contentDescription = control.text
                }
                line.addView(control, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (index > 0) leftMargin = Ui.pxi(8f)
                })
            }
            col.add(line, top = 6f)
            row(*controls)
        }
        fun replacement(slot: ControlItem): Control? {
            val target = layoutPrefs.replacements[slot]?.takeIf { it.liteCategory >= 0 } ?: return null
            val glyph = Glyph.entries.first { it.icon == target.icon && it.controlSize }
            val control = if (slot.group == 2) QuickControl(context, glyph, context.getString(target.shortLabel))
                else MenuRow(context, glyph, context.getString(target.label), plate = true)
            control.action = {
                if (!LiteSettings.notifyLockedDesktop(context)) {
                    val id = when (target) {
                        ControlTarget.ClockSize -> R.string.st_clock_size
                        ControlTarget.Color -> R.string.halo_desktop_text_color
                        ControlTarget.Hours -> R.string.st_clock_hours
                        ControlTarget.ClockPosition -> R.string.st_clock
                        ControlTarget.Time -> R.string.lite_time
                        ControlTarget.Date -> R.string.lite_date
                        ControlTarget.Capacity -> R.string.halo_device_capacity
                        ControlTarget.Shortcuts -> R.string.lite_shortcuts
                        ControlTarget.Flip -> R.string.st_clock_hours
                        else -> target.setting
                    }
                    jumpToSetting(target.liteCategory, id)
                }
            }
            return control
        }
        val edit = MenuRow(context, Glyph.Pencil, context.getString(R.string.v5_edit),
            plate = true, labelSize = 13f, rowHeight = 31f, centeredTitle = true).apply {
            action = {
                if (LiteSettings.homeAppearanceLocked) {
                    Toast.makeText(context, R.string.desktop_locked_settings, Toast.LENGTH_SHORT).show()
                } else locked {
                    controlEditor = ControlEditor(context, OutputDevice.showsVolume(context),
                        true,
                        onInteraction = { (context as? HomeActivity)?.resetIdle() }, lite = true) { goTo(CcPage.Main) }.apply { show() }
                }
            }
        }
        // Reserve the same column on playback boxes, but never touch a display they do not own.
        val panel = OutputDevice.showsBrightness() && !Brightness.hidden(context)
        val sliders = layoutPrefs.sliders(
            volume = ControlItem.Volume !in layoutPrefs.hidden && OutputDevice.showsVolume(context),
            brightness = true,
        )
        val volume = if (ControlItem.Volume in sliders && ControlItem.Volume !in layoutPrefs.replacements) volumeRow() else null
        val brightness: Control? = if (ControlItem.Brightness !in sliders || ControlItem.Brightness in layoutPrefs.replacements) null else if (panel && Brightness.level(context) != null) {
            SliderRow(context, glyph = { Glyph.HaloBrightness },
                read = { Math.round((Brightness.level(context) ?: 0f) * 100) to 100 },
                write = { to -> Brightness.adjust(context, if (to > Math.round((Brightness.level(context) ?: 0f) * 100)) 1 else -1) },
                shown = { v, _ -> v.toString() }, step = 5, requireConfirm = sliders.size > 1)
        } else {
            val label = if (panel && OutputDevice.hasTclPicturePanel(context)) R.string.local_tcl_brightness_open else R.string.cc_brightness_in_settings
            MenuRow(context, Glyph.HaloBrightness, context.getString(label), plate = true)
                .apply {
                    contentDescription = context.getString(label)
                    action = {
                        locked {
                            if (panel && Brightness.openPictureSettings(context)) close()
                            else Toast.makeText(context, R.string.halo_picture_unavailable_remote, Toast.LENGTH_LONG).show()
                        }
                    }
                }
        }
        val enabled = sliders.mapNotNull { replacement(it) ?: (if (it == ControlItem.Volume) volume else brightness) }
        val dual = enabled.isNotEmpty()
        val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val cluster = LinearLayout(context)
        if (dual) {
            cluster.addView(left, LinearLayout.LayoutParams(0,-2,1f))
            col.add(cluster,top=4f)
        }
        if (ControlItem.Hero !in layoutPrefs.hidden) {
            val hero = WallpaperHero(context).apply {
                contentDescription = context.getString(R.string.lite_wallpaper_saver)
                action = wallpaper
            }
            if (dual) left.add(hero) else col.add(hero, top = 6f)
            row(hero)
        }
        // Resolve the origin against the actual rows. The editor can move or hide any shortcut.
        var start = when {
            returnFrom == CcPage.Main -> 0 to 0 // Just saved the editor.
            returnFrom == CcPage.Setup && ControlItem.Guard !in layoutPrefs.hidden -> rowCount to 1
            else -> rowCount to 0 // Settings is always present.
        }
        val pers = MenuRow(context, Glyph.HaloSettings, context.getString(R.string.halo_lite_settings_title), plate = true)
            .apply { action = personalize }
        val homeRow = MenuRow(context, Glyph.HaloDesktopGuard, context.getString(R.string.cc_setup_title), plate = true).apply {
            action = { goTo(CcPage.Setup) }
        }
        val primary = listOfNotNull(pers, if (ControlItem.Guard in layoutPrefs.hidden) null else replacement(ControlItem.Guard) ?: homeRow)
        if (dual) {
            val pair = LinearLayout(context)
            left.add(pair, top=8f)
            primary.forEachIndexed { i, control ->
                control.controlCenterGlass = true
                if (control is MenuRow) { control.prominent = true; control.contentDescription = control.text }
                pair.addView(control, LinearLayout.LayoutParams(0,-2,1f).apply { if (i>0) leftMargin=Ui.pxi(8f) })
            }
            enabled.forEach { meter ->
                if (meter is SliderRow) meter.verticalMeter = true
                if (meter is MenuRow) {
                    meter.verticalLink = true
                    meter.contentDescription = meter.text
                }
                meter.controlCenterGlass = true
                cluster.addView(meter, LinearLayout.LayoutParams(Ui.pxi(ControlCenterFrost.QUICK_CONTROL_SIZE),-2).apply { leftMargin=Ui.pxi(ControlCenterFrost.COLUMN_GAP) })
            }
            row(*(primary + enabled).toTypedArray())
        } else actionsRow(*primary.toTypedArray())

        // Each shortcut has its own surface, with equal space between them.
        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val inputs = QuickControl(context, Glyph.HaloSignalSource, context.getString(R.string.cc_inputs)).apply {
            action = { shortcut(DesktopShortcut.Input) }
        }
        val netButton = QuickControl(context, networkGlyph, context.getString(networkLabel)).apply {
            networkButton = this
            action = {
                TvSheet(context).network(networkGlyph == Glyph.HaloNetwork,
                    networkGlyph == Glyph.Ethernet, networkLabel == R.string.net_vpn) { shortcut(DesktopShortcut.Network) }
            }
        }
        val settings = QuickControl(context, Glyph.HaloSystemSettings, context.getString(R.string.cc_system_settings)).apply {
            action = {
                locked {
                    if (SystemIntents.openSettings(context)) close()
                    else Toast.makeText(context, R.string.lite_system_settings_unavailable, Toast.LENGTH_LONG).show()
                }
            }
        }
        val cleaner = QuickControl(context, Glyph.HaloClearBackground, context.getString(R.string.home_clean_background)).apply {
            action = { shortcut(DesktopShortcut.Clean) }
        }
        val power = QuickControl(context, Glyph.HaloPower, context.getString(R.string.halo_power)).apply {
            action = { shortcut(DesktopShortcut.Power) }
        }
        val quick = mapOf(ControlItem.Input to inputs, ControlItem.Network to netButton,
            ControlItem.SystemSettings to settings, ControlItem.Clean to cleaner, ControlItem.Power to power)
        val topButtons = layoutPrefs.visible(2).mapNotNull { replacement(it) ?: quick[it] }
        buttons.gravity = Gravity.CENTER_HORIZONTAL
        for ((i, button) in topButtons.withIndex()) {
            button.controlCenterGlass = true
            if (i > 0) buttons.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            buttons.addView(button)
        }
        if (topButtons.isNotEmpty()) {
            val origin = when (returnFrom) {
                CcPage.Inputs -> inputs
                CcPage.Power -> power
                else -> null
            }
            if (origin != null && origin in topButtons) start = rowCount to topButtons.indexOf(origin)
            col.add(buttons, top = 9f)
            row(*topButtons.toTypedArray())
        }

        val lower = mapOf(
            ControlItem.Change to MenuRow(context, Glyph.HaloChangeWallpaper, context.getString(R.string.lite_shuffle_wallpaper), plate = true).apply { action = { shortcut(DesktopShortcut.Wallpaper) } },
            ControlItem.Scan to MenuRow(context, Glyph.HaloScanSettings, context.getString(R.string.cc_phone_scan), plate = true).apply { action = { shortcut(DesktopShortcut.PhoneSettings) } },
            ControlItem.Child to MenuRow(context, Glyph.HaloChildMode, context.getString(R.string.halo_kids_mode), plate = true).apply { action = { kidsToggle(KidsKind.Kids) } },
            ControlItem.Elder to MenuRow(context, Glyph.HaloElderMode, context.getString(R.string.halo_elders_mode), plate = true).apply { action = { kidsToggle(KidsKind.Elders) } },
        )
        fun bootReminder() {
            bootLabel?.let { name ->
                if (returnFrom == CcPage.Boot) start = rowCount to 0
                val boot = MenuRow(context, Glyph.HaloPower, context.getString(R.string.cc_boot), name).apply { action = { goTo(CcPage.Boot) } }
                actionsRow(boot)
            }
        }
        val updateRow = MenuRow(context, Glyph.HaloSoftwareUpdate, context.getString(R.string.lite_update), plate = true).apply {
            action = { goTo(CcPage.Update) }
        }
        updateRow.updateBadge = LiteOnlineUpdates.available != null
        updateEntry = updateRow
        val support = MenuRow(context, Glyph.HaloSupportAuthor, context.getString(R.string.cc_support_feedback), plate = true)
            .apply { action = showSupport }
        layoutPrefs.visible(4).filterNot { it.fixed }.mapNotNull { replacement(it) ?: lower[it] }
            .chunked(2).forEach { actionsRow(*it.toTypedArray()) }
        bootReminder()
        if (returnFrom == CcPage.Update) start = rowCount to 1
        actionsRow(support, updateRow)
        if (returnFrom == CcPage.Main) start = rowCount to 0

        edit.controlCenterGlass = true
        col.add(edit, top = 6f)
        val guarded = LiteHomeGuard.connected()
        val footer = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.pxi(6f), 0, Ui.pxi(6f), 0)
        }
        val dotSize = Ui.pxi(ControlCenterFrost.STATUS_DOT_SIZE)
        footer.addView(Dot(context, if (guarded) Ui.GREEN else 0xFFFF9F0A.toInt()), LinearLayout.LayoutParams(dotSize, dotSize))
        val status = if (guarded) context.getString(R.string.cc_home_guarded) else context.getString(
            R.string.halo_setup_named_status, context.getString(R.string.cc_setup_title), context.getString(R.string.halo_setup_guard_off))
        footer.addView(context.label(status, 11f, 500, Ui.SECONDARY).apply { setSingleLine() },
            LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin=Ui.pxi(5f) })
        footer.addView(context.label("HaloTV " + version(context).substringBefore('-') + " · Lite", 11f, 500, Ui.WHITE))
        col.add(footer, h = Ui.pxi(20f), top = 6f)
        row(edit)
        return start
    }

    private fun setupManual() {
        fun option(title: Int, glyph: Glyph, hint: Int? = null, tall: Boolean = false, block: () -> Unit) =
            MenuRow(context, glyph, context.getString(title), plate = true, chevron = true,
                labelSize = if (tall) 19f else 17f,
                rowHeight = if (tall) 69f else 46f,
                subtitle = hint?.let(context::getString), wrapSubtitle = tall).apply {
                contentDescription = listOfNotNull(text, hint?.let(context::getString)).joinToString(" · ")
                action = block
                iconSize = if (tall) 24f else 20f
                settingsMaterial = true
            }
        fun permission(title: Int, systemName: Int, intent: Intent?) = locked {
            val target = intent?.let { GuardSetupHelp.settingsPage(context, it) }
            if (target == null || !launchSetup(target))
                GuardSetupHelp.showUnavailable(context, title, systemName)
        }
        fun label(id: Int, size: Float, weight: Int, color: Int) =
            context.label(context.getString(id), size, weight, color).apply { setSingleLine(false); ellipsize = null }
        fun full(control: MenuRow, gap: Float = 7f) {
            col.add(control, top = gap)
            row(control)
        }
        val canGuard = LiteHomeGuard.supported()
        val homeHint = if (canGuard) R.string.local_home_hint_lite else R.string.local_home_hint_lite_old
        val home = option(R.string.cc_setup_home, Glyph.Home, homeHint, tall = true) {
            if (Build.VERSION.SDK_INT >= 19) locked {
                HomeSelection.choose(context) {
                    val target = GuardSetupHelp.settingsPage(context, Intent(Settings.ACTION_HOME_SETTINGS))
                    if (target == null || !launchSetup(target)) GuardSetupHelp.showUnavailable(
                        context, R.string.cc_setup_home, R.string.halo_setup_default_title)
                }
            } else locked {
                GuardSetupHelp.show(context, context.getString(R.string.cc_setup_home), context.getString(R.string.guide_old_home))
            }
        }
        homeAction = home
        if (!canGuard) {
            col.add(label(R.string.guard_guide_lite_old, 16f, 400, HaloSettingsMaterial.muted), top = 3f)
            full(home, 14f)
            refreshSetupStatus()
            return
        }

        val guard = option(R.string.guide_access, Glyph.Shield, R.string.local_manual_guard_hint_lite, tall = true) {
            permission(R.string.guide_access, R.string.cc_setup_guard_where, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        guardAction = guard
        full(home, 0f)
        guardRow = rowCount
        full(guard)
        guardNote = label(R.string.guide_unbound_help, 13f, 400, HaloSettingsMaterial.muted).also { col.add(it, top = 4f) }
        if (Build.VERSION.SDK_INT >= 33) {
            val restricted = option(R.string.halo_guard_restricted, Glyph.GuardKey, R.string.local_purpose_restricted) {
                permission(R.string.halo_guard_restricted, R.string.halo_guard_restricted,
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }
            restrictedAction = restricted
            full(restricted)
        }

        col.add(label(R.string.local_manual_optional, 19f, 600, HaloSettingsMaterial.accent), top = 16f)
        val startup = option(R.string.halo_setup_autostart, Glyph.Play, R.string.local_manual_start_hint) {
            permission(R.string.halo_setup_autostart, R.string.halo_setup_autostart, GuardSetupHelp.autostartIntent(context))
        }
        if (Build.VERSION.SDK_INT >= 23) {
            val battery = option(R.string.guide_background, Glyph.GuardPulse, R.string.local_manual_background_hint) {
                permission(R.string.guide_background, R.string.halo_setup_battery, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
            val brightness = option(R.string.local_permissions_brightness, Glyph.Gear, R.string.local_manual_system_hint) {
                permission(R.string.local_permissions_brightness, R.string.local_permissions_brightness,
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }
            full(battery)
            full(startup)
            full(brightness)
        } else full(startup, 8f)
        refreshSetupStatus()
    }

    private fun power() {
        col.add(context.label(context.getString(R.string.halo_power), 22f, 600, HaloSettingsMaterial.ink)
            .apply { gravity = Gravity.CENTER })
        val supported = Build.VERSION.SDK_INT >= 21
        val connected = LitePowerService.connected()
        val message = when {
            !supported -> R.string.lite_power_old
            !connected -> R.string.lite_power_help
            else -> R.string.halo_power_warning
        }
        col.add(note(context, context.getString(message)).apply {
            gravity = Gravity.CENTER
            maxLines = 8
            textPx(14f)
        }, top = 6f)
        if (supported) {
            val options = LinearLayout(context).apply { gravity = Gravity.CENTER }
            val entries = if (connected) listOf(TvUtilities.PowerEntry.Menu) else TvUtilities.PowerEntry.values().toList()
            val buttons = entries.mapIndexed { i, op ->
                PowerTile(context, op).apply {
                    settingsMaterial = true
                    action = {
                        if (!Kids.active) when (op) {
                            TvUtilities.PowerEntry.Menu -> {
                                if (LitePowerService.showMenu()) close()
                                else Toast.makeText(context, if (LitePowerService.connected())
                                    R.string.halo_power_unavailable else R.string.lite_power_enable_hint,
                                    Toast.LENGTH_LONG).show()
                            }
                            TvUtilities.PowerEntry.Setup -> locked {
                                if (!Kids.active) runCatching { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                    .onFailure { Toast.makeText(context, R.string.halo_power_unavailable, Toast.LENGTH_LONG).show() }
                            }
                        }
                    }
                    options.addView(this, LinearLayout.LayoutParams(Ui.pxi(206f), Ui.pxi(111f)).apply {
                        if (i > 0) leftMargin = Ui.pxi(11f)
                    })
                }
            }
            col.add(options, top = 19f)
            row(*buttons.toTypedArray())
        }
        val back=MenuRow(context,null,context.getString(android.R.string.cancel),plate=true,
            rowHeight=42f,labelSize=15f,centeredTitle=true).apply {
            settingsMaterial=true
            action={goTo(CcPage.Main)}
        }
        col.add(back,top=17f)
        row(back)
    }

    private class PowerTile(context:Context, val op:TvUtilities.PowerEntry):Control(context) {
        private val label=android.text.TextPaint(Ui.text(16f,500)).apply { textAlign=Paint.Align.CENTER }
        private val title = context.getString(if (op == TvUtilities.PowerEntry.Setup)
            R.string.lite_power_enable else op.title)
        init { contentDescription=title }
        override fun onDraw(canvas:Canvas) {
            val x=width*.5f
            val y=Ui.px(42f)
            val corner=Ui.px(24f)
            if(focusedLook) paintFocus(canvas,corner) else {
                bg.color=0xDEFFFFFF.toInt()
                rect.set(0f,0f,width.toFloat(),height.toFloat())
                canvas.drawRoundRect(rect,corner,corner,bg)
            }
            bg.color=if(focusedLook) 0x2BFFFFFF else (op.accent and 0xFFFFFF) or 0x1C000000
            canvas.drawCircle(x,y,Ui.px(23f),bg)
            val side=Ui.pxi(26f)
            val tint=if(focusedLook) Ui.WHITE else op.accent
            canvas.drawBitmap(Glyphs.image(op.symbol,side,tint,fit=true,resources=resources),x-side/2f,y-side/2f,bitmapPaint)
            label.color=if(focusedLook) Ui.WHITE else HaloSettingsMaterial.ink
            label.textSize=Ui.px(16f)
            val room=width-Ui.px(10f)
            if(label.measureText(title)>room) label.textSize=Ui.px(13f)
            canvas.drawText(fit(title,label,room),x,baseline(label,Ui.px(83f)),label)
        }
    }

    private fun update() {
        val back = MenuRow(context, Glyph.ChevronLeft, context.getString(R.string.lite_update)).apply {
            action = { goTo(CcPage.Main) }
        }
        col.add(back); row(back)
        col.add(context.label("Halo TV " + version(context).substringBefore('-') + " · Lite", 20f, 600), top = 8f)
        val check = MenuRow(context, Glyph.Globe, context.getString(R.string.lite_online_check), plate = true).apply {
            action = { LiteOnlineUpdates.refreshUploaded(context); LiteOnlineUpdates.check(context, force = true) }
        }
        val online = MenuRow(context, Glyph.Download, context.getString(R.string.lite_online_download), plate = true).apply {
            action = {
                if (LiteOnlineUpdates.available == null) LiteOnlineUpdates.check(context, force = true)
                else LiteOnlineUpdates.download(context)
            }
        }
        onlineButton = online
        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(check, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = Ui.pxi(4f) })
        actions.addView(online, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.pxi(4f) })
        col.add(actions, top = 10f); row(check, online)
        val auto = MenuRow(context, Glyph.Download, context.getString(R.string.halo_auto_update), plate = true).apply {
            trailing = context.getString(if (LiteOnlineUpdates.autoDownload) R.string.st_on else R.string.st_off)
            action = {
                LiteOnlineUpdates.chooseAutoDownload(context, !LiteOnlineUpdates.autoDownload)
                trailing = context.getString(if (LiteOnlineUpdates.autoDownload) R.string.st_on else R.string.st_off)
                invalidate()
            }
        }
        col.add(auto, top = 8f); row(auto)
        col.add(note(context, context.getString(R.string.halo_auto_update_hint)).apply { maxLines = 3 }, top = 4f)
        updateStatus = note(context, "").apply { maxLines = 4; setTextColor(HaloSettingsMaterial.muted) }
        col.add(updateStatus!!, top = 8f)
        releaseNotes = note(context, "").apply { maxLines = 6; setTextColor(HaloSettingsMaterial.muted) }
        col.add(releaseNotes!!, top = 8f)
        val manual = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        manual.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            add(context.label(context.getString(R.string.lite_online_manual), 15f, 600))
            add(note(context, context.getString(R.string.lite_online_steps)).apply { maxLines = 10; setTextColor(HaloSettingsMaterial.muted) }, top = 8f)
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = Ui.pxi(10f) })
        manual.addView(LitePhoneCard(context, compact = true), LinearLayout.LayoutParams(Ui.pxi(142f), -2))
        col.add(manual, top = 14f)
        val install = MenuRow(context, Glyph.Download, context.getString(R.string.lite_update_install), plate = true).apply {
            action = {
                if (LiteOnlineUpdates.ready) {
                    LiteOnlineUpdates.installReady(context)
                } else {
                    LiteOnlineUpdates.refreshUploaded(context)
                    Toast.makeText(context, R.string.lite_update_empty, Toast.LENGTH_LONG).show()
                }
            }
        }
        pendingButton = install
        col.add(install, top = 10f); row(install)
        refreshUpdateUi()
        post { LiteOnlineUpdates.check(context) }
    }

    private fun refreshUpdateUi() {
        val updates = LiteOnlineUpdates
        updateEntry?.apply {
            val available = updates.available != null
            val title = context.getString(if (available) R.string.lite_online_new else R.string.lite_update)
            if (updateBadge != available || text != title) {
                updateBadge = available
                text = title
                invalidate()
            }
        }
        onlineButton?.apply {
            text = when (updates.state) {
                LiteOnlineUpdates.State.Downloading -> context.getString(R.string.lite_online_progress, updates.percent)
                LiteOnlineUpdates.State.Ready -> context.getString(R.string.lite_update_install)
                else -> context.getString(R.string.lite_online_download)
            }
            action = {
                when {
                    updates.state == LiteOnlineUpdates.State.Downloading -> Unit
                    updates.ready -> LiteOnlineUpdates.installReady(context)
                    updates.available != null -> updates.download(context)
                    else -> updates.check(context, force = true)
                }
            }
            invalidate()
        }
        pendingButton?.apply {
            trailing = if (updates.ready) "✓" else "›"
            invalidate()
        }
        updateStatus?.text = when (updates.state) {
            LiteOnlineUpdates.State.Idle -> context.getString(R.string.lite_online_hint)
            LiteOnlineUpdates.State.Checking -> context.getString(R.string.lite_online_checking)
            LiteOnlineUpdates.State.Current -> context.getString(R.string.lite_online_current)
            LiteOnlineUpdates.State.Available -> context.getString(R.string.lite_online_offer, updates.available?.version.orEmpty())
            LiteOnlineUpdates.State.Failed -> context.getString(R.string.lite_online_failed)
            LiteOnlineUpdates.State.Downloading -> context.getString(R.string.lite_online_progress, updates.percent)
            LiteOnlineUpdates.State.Ready -> context.getString(R.string.lite_online_ready)
            LiteOnlineUpdates.State.DownloadFailed -> context.getString(when (updates.failure) {
                "no_space" -> R.string.lite_online_space
                "wrong_app", "wrong_variant", "wrong_signature", "checksum", "unsupported", "not_newer" -> R.string.lite_online_invalid
                else -> R.string.lite_online_failed
            })
        }
        releaseNotes?.apply {
            val notes = updates.available?.notes.orEmpty().replace(Regex("(?m)^#+\\s*"), "").replace("**", "").trim()
            visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
            text = notes.take(1200)
        }
    }

    private fun color() {
        val back = MenuRow(context, Glyph.ChevronLeft, context.getString(R.string.cc_text_color))
            .apply { action = { goTo(CcPage.Main) } }
        col.addView(back); row(back)
        listOf(DesktopText.AUTO to R.string.clock_color_auto, 0 to R.string.halo_color_white, 1 to R.string.halo_color_gray, 2 to R.string.halo_color_black).forEach { (value, label) ->
            val choice = MenuRow(context, Glyph.HaloTextColor, context.getString(label),
                trailing = "✓".takeIf { LiteSettings.desktopTextColor == value })
                .apply { action = { LiteSettings.chooseDesktopTextColor(value); colorChanged(); goTo(CcPage.Main) } }
            col.add(choice, top = 6f); row(choice)
        }
    }

    /** What the TV starts on: an app is chosen from its tile's menu; here it shows, and "nothing" clears it. */
    private fun boot() {
        val back = MenuRow(context, Glyph.ChevronLeft, context.getString(R.string.cc_boot)).apply { action = { goTo(CcPage.Main) } }
        col.addView(back)
        row(back)
        col.add(context.label(context.getString(R.string.cc_inputs_boot), 13f, 600).apply { setPadding(Ui.pxi(14f), 0, 0, 0) }, top = 10f)
        val none = MenuRow(context, if (bootLabel == null) Glyph.Check else Glyph.Power, context.getString(R.string.cc_inputs_boot_none)).apply { action = clearBoot }
        col.add(none, top = 6f)
        row(none)
        bootLabel?.let { name ->
            val app = MenuRow(context, Glyph.Check, name)
            col.addView(app)
            row(app)
        }
    }

    /** Direct ports where known, plus native picker/settings routes for firmware-only inputs. */
    private fun inputs() {
        val back = MenuRow(context, Glyph.ChevronLeft, context.getString(R.string.cc_inputs)).apply { action = { goTo(CcPage.Main) } }
        col.addView(back)
        row(back)
        LitePorts.usb(context)?.let { port ->
            val usb = MenuRow(context, Glyph.Input, port.name).apply {
                action = { if (!Kids.active) LitePorts.usb(context)?.let { open(it.intent) } }
            }
            col.add(usb, top = 6f); row(usb)
        }
        for ((label, intent) in SystemIntents.xiaomiInputs(context)) {
            val input = MenuRow(context, Glyph.Input, label).apply { action = { open(intent) } }
            col.add(input, top = 10f)
            row(input)
        }
        val pins = MenuRow(context, Glyph.Input, context.getString(R.string.v5_pin)).apply {
            action = { (context as? HomeActivity)?.editSourcePins() }
        }
        col.add(pins, top = 10f)
        row(pins)
        col.add(note(context, context.getString(R.string.lite_inputs_help)), top = 12f)
        val native = MenuRow(context, Glyph.Input, context.getString(R.string.lite_inputs_native)).apply {
            action = { if (SystemIntents.openInputPicker(context)) close() else noInputs() }
        }
        col.add(native, top = 8f)
        row(native)
        val settings = MenuRow(context, Glyph.Gear, context.getString(R.string.lite_inputs_settings)).apply {
            action = {
                locked {
                    if (SystemIntents.openSettings(context)) close()
                    else Toast.makeText(context, R.string.lite_system_settings_unavailable, Toast.LENGTH_LONG).show()
                }
            }
        }
        col.add(settings, top = 6f)
        row(settings)
    }

    companion object {
        /** The network's glyph, name and Wi-Fi level, and whether a VPN is up, as the full app's status pill shows them. */
        fun network(context: Context): NetStatus {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            @Suppress("DEPRECATION")
            val info = runCatching { cm.activeNetworkInfo }.getOrNull()
            @Suppress("DEPRECATION")
            return when {
                info == null || !info.isConnected -> NetStatus(Glyph.Offline, context.getString(R.string.net_offline), 0f)
                info.type == ConnectivityManager.TYPE_ETHERNET -> NetStatus(Glyph.Ethernet, context.getString(R.string.net_ethernet), 1f, vpnUp(cm))
                else -> {
                    val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                    val conn = runCatching { wifi?.connectionInfo }.getOrNull()
                    val level = conn?.let { WifiManager.calculateSignalLevel(it.rssi, 3) / 2f } ?: 1f
                    val ssid = conn?.ssid?.trim('"')?.takeIf { it.isNotEmpty() && !it.contains("unknown ssid") }
                    NetStatus(Glyph.Wifi, ssid ?: context.getString(R.string.net_wifi), level, vpnUp(cm))
                }
            }
        }

        /**
         * Before Android 5.0 a VPN is no network of its own to ConnectivityManager, only an interface:
         * tun for VpnService apps, ppp for the built-in PPTP/L2TP. From 5.0 also by its transport.
         */
        private fun vpnUp(cm: ConnectivityManager): Boolean {
            if (Build.VERSION.SDK_INT >= 21 && runCatching {
                    cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
                }.getOrDefault(false)) return true
            return runCatching {
                NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().any { it.isUp && (it.name.startsWith("tun") || it.name.startsWith("ppp")) }
            }.getOrDefault(false)
        }


        fun version(context: Context): String = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    }
}

data class NetStatus(val glyph: Glyph, val name: String, val level: Float, val vpn: Boolean = false) {
    val shortcutGlyph get() = if (glyph == Glyph.Offline || glyph == Glyph.Ethernet) glyph else Glyph.HaloNetwork
}

/** A caption under a group or a list: tertiary, up to three lines. */
fun note(context: Context, text: String): TextView = LiteLabel(context).apply {
    this.text = text
    setTextColor(HaloSettingsMaterial.muted); textPx(11f); typeface = Ui.font(500)
    maxLines = 3; ellipsize = TextUtils.TruncateAt.END
    includeFontPadding = false
    setLineSpacing(Ui.px(2f), 1f)
}

/** A glyph as a plain view. */
class GlyphView(context: Context, private val glyph: Glyph, private val size: Float, private val color: Int, private val level: Float = 1f) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(Ui.pxi(size), Ui.pxi(size))
    override fun onDraw(canvas: Canvas) = canvas.drawBitmap(
        Glyphs.image(glyph, Ui.pxi(size), color, level, resources = resources), 0f, 0f, paint
    )
}

private class Dot(context: Context, private val color: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        paint.color = color
        canvas.drawCircle(width / 2f, height / 2f, width / 2f, paint)
    }
}

/**
 * A tile's menu, as the full app's AppMenu: a glass card 250 wide, under the tile when the whole
 * menu fits below it, else above, the app's name over glyph rows.
 */
class TileMenu(
    context: Context, close: () -> Unit, title: String, anchor: RectF, rows: List<MenuRow>, val target: AppEntry,
) : Sheet(context, close) {
    private var prompt: android.app.Dialog? = null

    fun showPrompt(dialog: android.app.Dialog) {
        prompt = dialog
        getChildAt(0).alpha = 0f
        dialog.setOnDismissListener {
            if (prompt === dialog) {
                prompt = null
                getChildAt(0)?.alpha = 1f
            }
        }
    }

    override fun onDetachedFromWindow() {
        prompt?.dismiss()
        super.onDetachedFromWindow()
    }

    init {
        val w = minOf(Ui.pxi(490f), Ui.screenW - Ui.pxi(42f))
        setBackgroundColor(0x51061331)
        val panel = GlassBox(context, 38f)
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.pxi(18f), Ui.pxi(12f), Ui.pxi(18f), Ui.pxi(19f))
        }
        val heading = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.pxi(13f), 0, Ui.pxi(9f), 0)
        }
        heading.addView(ImageView(context).apply {
            setImageBitmap(target.tile)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(Ui.pxi(76f), Ui.pxi(43f)))
        heading.addView(context.label(title, 20f, 600).apply {
            setSingleLine(true); ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.pxi(15f) })
        heading.addView(context.label("×", 19f, 600).apply {
            gravity = Gravity.CENTER
            setOnClickListener { close() }
            isFocusable = false
            setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = Ui.px(15f); setColor(0x24ffffff)
            })
        }, LinearLayout.LayoutParams(Ui.pxi(34f), Ui.pxi(34f)))
        col.add(heading, h = Ui.pxi(66f))
        for (r in rows) { col.add(r, top = 6f); row(r) }
        panel.addView(col, LayoutParams(-1, -2))
        val h = minOf(Ui.screenH - Ui.pxi(42f), Ui.pxi(98f) + rows.size * (Ui.pxi(44f) + Ui.pxi(6f)))
        addView(panel, LayoutParams(w, h, Gravity.CENTER))
        if (rows.size * Ui.pxi(50f) + Ui.pxi(97f) > h) {
            scroller = col
            viewport = h
        }
        panel.pivotX = (anchor.centerX() - (Ui.screenW - w) / 2).coerceIn(0f, w.toFloat())
        panel.pivotY = (anchor.centerY() - (Ui.screenH - h) / 2).coerceIn(0f, h.toFloat())
        panel.enterPanel()
        focusFirst()
    }
}

/**
 * Personalize, as the full app's WallpaperSheet, row for row: a glass sheet from the bottom, the
 * wallpaper cards, then tvOS-style groups of setting rows (how Home is laid out, the clock, how the
 * remote feels, the screensaver, the weather, the parental PIN) with a note under each that
 * follows the focused row; on the right, the QR code of the phone page. Rows that only some
 * choices have come and go, so the rows are made again after every choice, focus kept in place.
 */
private const val PHONE_UPLOAD_TAB = 10
internal const val PHONE_SETTINGS_ENTRY = 11
internal const val LOCAL_WALLPAPER_TAB = 12
private const val BUILTIN_WALLPAPER_TAB = 15
private const val GIFT_TAB = 16
private const val PROFILE_SETTINGS_ENTRY = 13
private const val SETTINGS_NAV_HEIGHT = 42f
private const val SETTINGS_HEADER_GAP = 11f
private const val MEDIA_NAV_WIDTH = 260f
private const val MEDIA_PANE_GAP = 28f
private const val MEDIA_CARD_GAP = 12f

private class SettingsInfo(context: Context, centered: Boolean = false, maxLines: Int = 3) : LinearLayout(context) {
    private val copy = context.label("", 13f, 500).apply {
        setSingleLine(false)
        setMaxLines(maxLines)
        ellipsize = TextUtils.TruncateAt.END
        if (centered) gravity = Gravity.CENTER_HORIZONTAL
    }

    init {
        gravity = if (centered) Gravity.CENTER else Gravity.CENTER_VERTICAL
        setPadding(Ui.pxi(16f), Ui.pxi(7f), Ui.pxi(16f), Ui.pxi(7f))
        @Suppress("DEPRECATION")
        setBackgroundDrawable(fixedSettingsPlate(32f, HaloSettingsMaterial.noticePlate))
        addView(GlyphView(context, Glyph.Info, 14f, HaloSettingsMaterial.muted), LayoutParams(Ui.pxi(14f), Ui.pxi(14f)))
        addView(copy, LayoutParams(if (centered) -2 else 0, -2, if (centered) 0f else 1f).apply {
            leftMargin = Ui.pxi(11f)
            // Match the icon and its gap to center the text in the plate.
            if (centered) rightMargin = Ui.pxi(14f) + leftMargin
        })
    }

    fun describe(id: Int) {
        val text = context.getString(id)
        copy.text = SpannableString(text).apply {
            val nextLine = text.indexOf('\n')
            if (nextLine >= 0) setSpan(ForegroundColorSpan(HaloSettingsMaterial.muted), nextLine + 1, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}

internal class Personalize(
    context: Context,
    close: () -> Unit,
    private val hiddenCount: Int,
    private val previewApps: () -> List<AppEntry> = { emptyList() },
    private val previewWallpaper: () -> Bitmap? = { null },
    private val onWallpaper: (String) -> Unit,
    private val onLayout: () -> Unit,
    private val onHidden: () -> Unit,
    private val onHomeLock: (Boolean) -> Unit,
    private val onBing: () -> Unit,
    private val onLocalPhotos: () -> Unit,
    private val onWeatherCity: (String) -> Unit,
    private val onWeatherRefresh: () -> Unit = {},
    private val onSaverNow: () -> Unit,
    private val onPin: (Boolean) -> Unit,
    initialTab: Int = 7,
    private val initialRow: Int = 0,
    private val onKids: (KidsKind) -> Unit,
) : Sheet(context, close) {
    private val col = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        // Only the wallpaper picker has a scrolling note. Grouped pages have
        // a fixed footer and must not scroll to make space for a second note.
        if (initialTab == 0 || initialTab == 3 || initialTab == LOCAL_WALLPAPER_TAB)
            setPadding(0, 0, 0, Ui.pxi(24f))
    }
    private val hints = HashMap<Control, Pair<String?, TextView>>()
    private val cardNotes = HashMap<Thumb, String?>()
    private var cardNote: TextView? = null
    private val saverNote = note(context, "").apply {
        setSingleLine(false)
        maxLines = Int.MAX_VALUE
        ellipsize = null
        setPadding(Ui.pxi(16f), Ui.pxi(7f), Ui.pxi(16f), Ui.pxi(4f))
    }
    private val nav = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val media = initialTab == 0 || initialTab == 3
    private val mediaHeading = if (media) context.label("", 23f, 700, display = true) else null
    private val localGallery = initialTab == LOCAL_WALLPAPER_TAB
    private val settingsHeading = if (media || localGallery) null else context.label("", 28f, 700, display = true)
    private val previewSlot = FrameLayout(context)
    private var bannerTask: java.util.concurrent.Future<*>? = null

    // Keep only one visible preview, outside the scrolling list. Reuse the
    // displayed photo or the bundled mountain image when the scene has no bitmap.
    private fun showBanner(kind: SettingsBanner) {
        val view = HaloSettingsPreview(context, kind, previewApps)
        val height = if (kind == SettingsBanner.DOCK)
            HaloSettingsMaterial.dockPreviewHeight(subPage).toFloat() else kind.heightDp
        previewSlot.addView(view, FrameLayout.LayoutParams(-1, Ui.pxi(height)).apply {
            // Compose reserves one more dp below the Dock tabs before the row surface.
            bottomMargin = Ui.pxi(if (kind == SettingsBanner.DOCK || kind == SettingsBanner.ARRANGE) 11f else 10f)
        })
        if (kind == SettingsBanner.FAMILY) return
        val brand = kind == SettingsBanner.ABOUT
        val available = if (brand) SettingsBadge.cached else previewWallpaper()?.takeUnless { it.isRecycled } ?: faces.get(BANNER_KEY)
        if (available != null) {
            view.bind(available)
            return
        }
        val res = context.applicationContext.resources
        val target = java.lang.ref.WeakReference(view)
        bannerTask = thumbnailWorker.submit {
            val image = if (brand) SettingsBadge.load(res) else bannerImage(res)
            if (image != null) uiThread.post {
                target.get()?.takeIf { it.parent != null }?.bind(image)
            }
        }
    }
    private val pages = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val grouped get() = !media && !localGallery
    private val hasPages get() = grouped && SettingsGroups.labels(railId, true).size > 1
    private val railId get() = SettingsGroups.rail(tab, true)
    private val activePage get() = SettingsGroups.tab(tab, subPage, true)
    private var subPage = SettingsGroups.page(initialTab, initialRow, true)
    private var footerHint = 0
    private val wallpaperAdvisory = if (media) SettingsInfo(context, centered = true, maxLines = Int.MAX_VALUE).apply {
        describe(R.string.wallpaper_dynamic_advisory)
    } else null
    private var profilePreview: SettingsValueControl? = null
    private var profileRemoval: Control? = null
    private var profileChoices = emptyList<Control>()
    private var optionsSheet: Sheet? = null
    private var saverPicker: LocalSaverPicker? = null
    private var saverVideoIds: Set<String>? = null
    private fun settingsBadge(): ImageView = ImageView(context).apply {
        val existing = SettingsBadge.cached
        if (existing != null) setImageBitmap(existing)
        else {
            val target = java.lang.ref.WeakReference(this)
            val res = context.applicationContext.resources
            thumbnailWorker.execute {
                val bitmap = SettingsBadge.load(res) ?: return@execute
                uiThread.post { target.get()?.takeIf { it.parent != null }?.setImageBitmap(bitmap) }
            }
        }
    }

    private var saverVideoTask: java.util.concurrent.Future<*>? = null
    private var saverVideoRevision = 0

    private fun loadSaverVideoIds() {
        if (saverVideoIds != null || saverVideoTask != null) return
        val revision = saverVideoRevision
        saverVideoTask = thumbnailWorker.submit {
            val ids = ScreensaverVideos.all(context).mapTo(mutableSetOf()) { it.id }
            uiThread.post {
                if (revision != saverVideoRevision) return@post
                saverVideoTask = null
                saverVideoIds = ids
                if (tab == 3 && Wallpapers.screensaver == ScreensaverMode.Videos &&
                    LocalSaverSelection.subset(context, true) && optionsSheet == null && saverPicker == null) {
                    refreshChips()
                }
            }
        }
    }

    private fun invalidateSaverVideos() {
        saverVideoRevision++
        saverVideoTask?.cancel(false)
        saverVideoTask = null
        saverVideoIds = null
    }

    private fun selectSaverMedia(video: Boolean) {
        if (saverPicker != null) return
        val picker = LocalSaverPicker(context, {
            saverPicker?.let { removeView(it) }; saverPicker = null; refreshChips()
        }, video)
        saverPicker = picker
        focused?.focusedLook = false
        addView(picker, FrameLayout.LayoutParams(-1, -1))
        picker.focusFirst()
    }
    private var shortcutRow: Pair<Int, Control>? = null
    private var tab = initialTab
    private var visibleTabs = emptyList<Int>()
    private var navCount = 0

    /** How much of the screen's bottom the sheet hides whole once in: its height less its round top corners. */
    val covers = Ui.screenH

    @Volatile private var thumbnailGeneration = 0
    private var thumbnailTask: java.util.concurrent.Future<*>? = null

    init {
        @Suppress("DEPRECATION")
        setBackgroundDrawable(HaloSettingsMaterial.background())
        settingsHeading?.setTextColor(0xff0f1b31.toInt())
        mediaHeading?.setTextColor(0xff0f1b31.toInt())
        if (Build.VERSION.SDK_INT >= 29) isForceDarkAllowed = false
        val shell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.pxi(LiteSettingsGeometry.OUTER), Ui.pxi(if (media || localGallery) 22f else 33f),
                Ui.pxi(LiteSettingsGeometry.OUTER), Ui.pxi(24f))
        }
        addView(shell, LayoutParams(-1, -1))
        if (grouped) shell.setPadding(Ui.pxi(24f), Ui.pxi(30f), Ui.pxi(25f), Ui.pxi(25f))
        val navWidth = Ui.pxi(if (media) MEDIA_NAV_WIDTH else 275f)
        val navGap = Ui.pxi(if (media) MEDIA_PANE_GAP else 19f)
        if (media || localGallery) {
            val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            shell.addView(header, LinearLayout.LayoutParams(-1, Ui.pxi(64f)))
            val identity = if (media) LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                header.addView(this, LinearLayout.LayoutParams(navWidth, -2))
            } else header
            identity.addView(settingsBadge(),
                LinearLayout.LayoutParams(Ui.pxi(37f), Ui.pxi(37f)).apply { rightMargin = Ui.pxi(13f) })
            val heading = context.label(string(if (localGallery) R.string.wallpaper_local_photo else R.string.lite_wallpaper_saver),
                25f, 700, 0xff152036.toInt(), display = true)
            if (media) {
                // Fit long translations once when creating the panel, including on
                // devices predating TextView auto-size. Match the two-line TV header.
                val room = (navWidth - Ui.pxi(37f) - Ui.pxi(13f)).coerceAtLeast(1)
                if (heading.paint.measureText(heading.text.toString()) > room) {
                    heading.setSingleLine(false)
                    heading.maxLines = 2
                    val paint = android.text.TextPaint(heading.paint)
                    for (size in 25 downTo 13) {
                        paint.textSize = Ui.px(size.toFloat())
                        @Suppress("DEPRECATION")
                        val layout = android.text.StaticLayout(heading.text, paint, room,
                            android.text.Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false)
                        if (size == 13 || (layout.lineCount <= 2 && layout.height <= Ui.pxi(62f))) {
                            heading.textPx(size.toFloat())
                            break
                        }
                    }
                }
            }
            identity.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
            mediaHeading?.let {
                header.addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    leftMargin = navGap + Ui.pxi(3f)
                })
            }
        }
        val inner = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        shell.addView(inner, LinearLayout.LayoutParams(-1, 0, 1f))
        if (!localGallery) {
            val rail = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundDrawable(HaloSettingsMaterial.group(Ui.px(38f), Ui.u, rail = true))
                setPadding(Ui.pxi(10f), Ui.pxi(10f), Ui.pxi(10f), Ui.pxi(10f))
            }
            if (grouped) {
                val identity = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
                identity.addView(settingsBadge(),
                    LinearLayout.LayoutParams(Ui.pxi(38f), Ui.pxi(38f)).apply { leftMargin = Ui.pxi(10f); rightMargin = Ui.pxi(11f) })
                identity.addView(context.label(string(R.string.cx_header), 20f, 700, 0xff152036.toInt()))
                rail.addView(identity, LinearLayout.LayoutParams(-1, Ui.pxi(46f)))
            }
            rail.addView(nav, LinearLayout.LayoutParams(-1, -1))
            inner.addView(rail, LinearLayout.LayoutParams(navWidth, -1))
            inner.addView(View(context), LinearLayout.LayoutParams(navGap, -1))
        }
        val viewportView = Viewport(context)
        val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        inner.addView(body, LinearLayout.LayoutParams(0, -1, 1f))
        settingsHeading?.let {
            it.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            it.setPadding(0, 0, 0, Ui.pxi(2f))
            body.addView(it, LinearLayout.LayoutParams(-1, Ui.pxi(62f)))
            val inset = Ui.pxi(4f)
            pages.setPadding(inset, 0, inset, 0)
            pages.setBackgroundDrawable(fixedSettingsPlate(21f, HaloSettingsMaterial.tabTrack))
            body.addView(pages, LinearLayout.LayoutParams(-1, Ui.pxi(41f)).apply { bottomMargin = Ui.pxi(14f) })
        }
        body.addView(previewSlot, LinearLayout.LayoutParams(-1, -2))
        body.addView(viewportView, LinearLayout.LayoutParams(-1, 0, 1f))
        if (grouped) {
            val footer = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                @Suppress("DEPRECATION")
                setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
                    setColor(HaloSettingsMaterial.hintColor)
                    cornerRadius = Ui.px(HaloSettingsMaterial.hintRadius)
                })
                setPadding(Ui.pxi(13f), 0, Ui.pxi(13f), 0)
            }
            footer.addView(GlyphView(context, Glyph.HaloAbout, 16f, 0xFF526583.toInt()),
                LinearLayout.LayoutParams(-2, -2))
            saverNote.setTextColor(HaloSettingsMaterial.hintInk)
            saverNote.textPx(12f)
            saverNote.setPadding(Ui.pxi(8f), 0, Ui.pxi(6f), 0)
            footer.addView(saverNote, LinearLayout.LayoutParams(0, -2, 1f))
            body.addView(footer, LinearLayout.LayoutParams(-1, Ui.pxi(35f)).apply {
                topMargin = Ui.pxi(5f)
            })
        } else body.addView(saverNote, LinearLayout.LayoutParams(-1, -2))
        wallpaperAdvisory?.let {
            it.minimumHeight = Ui.pxi(34f)
            shell.addView(it, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = Ui.pxi(8f)
                bottomMargin = Ui.pxi(16f)
            })
        }
        shell.enterPanel(page = true)
        viewportView.addView(col, LayoutParams(-1, -2))
        scroller = col
        viewport = Ui.screenH - Ui.pxi(110f)
        viewportView.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val height = bottom - top
            if (height > 0 && height != viewport) {
                viewport = height
                keepInView()
            }
        }

        onFocusMoved = { c ->
            // Only the row that owns sidebar focus draws its accent. In the content pane,
            // leave the active category marked so Left has a clear destination.
            val highlighted = if (c.parent === nav) nav.indexOfChild(c) else visibleTabs.indexOf(railId)
            for (i in 0 until nav.childCount) {
                val item = nav.getChildAt(i) as MenuRow
                val marked = c.parent !== nav && i == highlighted
                if (item.selectedLook != marked) item.selectedLook = marked
            }
            if (tab == 3) saverNote.text = ""
            if (grouped) saverNote.text = string(footerHint)
            hints[c]?.let { (hint, view) -> view.text = hint ?: view.tag as? String ?: "" }
            if (c is Thumb) {
                cardNote?.text = cardNotes[c] ?: ""
            }
        }
        build()
        // The first card follows the rotation controls, even with an empty photo folder.
        val firstPhotoRow = if (localGallery) {
            (if (Wallpapers.items.any { it.kind == WallpaperKind.Photo }) 1 else 0) to 0
        } else visibleTabs.indexOf(railId).coerceAtLeast(0) to 0
        focusFirst(firstPhotoRow.first, firstPhotoRow.second)
        if (initialRow != 0 && shortcutRow == null && tab == 3) {
            Toast.makeText(context, R.string.cx_saver_notice, Toast.LENGTH_SHORT).show()
        }
        shortcutRow?.let { (index, target) ->
            shortcutRow = null
            post {
                if (windowToken != null && target.windowToken != null && tab == initialTab) {
                    focusFirst(index)
                    if (initialRow != R.string.profile_show_avatar && initialRow != R.string.profile_show_greeting) target.click()
                }
            }
        }
    }

    override fun onKey(e: android.view.KeyEvent): Boolean {
        optionsSheet?.let { return it.onKey(e) }
        saverPicker?.let { return it.onKey(e) }
        val code = e.keyCode
        if (navCount > 0 && position.first >= navCount && code == android.view.KeyEvent.KEYCODE_BACK) {
            if (e.action == android.view.KeyEvent.ACTION_UP && !e.isCanceled)
                focusFirst(visibleTabs.indexOf(railId).coerceAtLeast(0))
            return true
        }
        if (hasPages && position.first == navCount) {
            if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (e.action == android.view.KeyEvent.ACTION_DOWN) {
                    val index = position.second + if (code == android.view.KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                    if (index < 0) focusFirst(visibleTabs.indexOf(railId))
                    else if (index < pages.childCount) changePage(index)
                }
                return true
            }
        }
        if (hasPages && position.first == navCount + 1 && code == android.view.KeyEvent.KEYCODE_DPAD_UP) {
            if (e.action == android.view.KeyEvent.ACTION_DOWN) focusFirst(navCount, activePage)
            return true
        }
        if (position.first < navCount &&
            (code == android.view.KeyEvent.KEYCODE_DPAD_UP || code == android.view.KeyEvent.KEYCODE_DPAD_DOWN)) {
            if (e.action == android.view.KeyEvent.ACTION_DOWN) {
                val delta = if (code == android.view.KeyEvent.KEYCODE_DPAD_UP) -1 else 1
                val next = (position.first + delta).coerceIn(0, navCount - 1)
                val id = visibleTabs[next]
                if (id == railId) focusFirst(next) else switchTab(id)
            }
            return true
        }
        if (position.first < navCount && code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (e.action == android.view.KeyEvent.ACTION_DOWN &&
                rowCount > navCount) {
                focusFirst(navCount, if (grouped) activePage else 0)
            }
            return true
        }
        // The sidebar and content share a row list, so generic Up from the first
        // content row would incorrectly land on the last sidebar category.
        if (position.first == navCount && code == android.view.KeyEvent.KEYCODE_DPAD_UP) {
            if (e.action == android.view.KeyEvent.ACTION_DOWN) {
                focusFirst(visibleTabs.indexOf(railId).coerceAtLeast(0))
            }
            return true
        }
        if (navCount > 0 && e.action == android.view.KeyEvent.ACTION_DOWN && code == android.view.KeyEvent.KEYCODE_DPAD_LEFT &&
            position.first >= navCount && position.second == 0) {
            focusFirst(visibleTabs.indexOf(railId).coerceAtLeast(0))
            return true
        }
        return super.onKey(e)
    }

    private fun changePage(index: Int) {
        val target = SettingsGroups.destination(railId, index, true)
        tab = target.first
        subPage = target.second
        col.animate().cancel()
        col.translationY = 0f
        build()
        focusFirst(navCount, activePage)
        if (!ResourceBudget.current.staticGlass(isHardwareAccelerated)) {
            val target = pages.getChildAt(activePage) ?: return
            target.translationX = Ui.px(4f)
            target.animate().translationX(0f).setDuration(TvMotion.Natural.category.toLong())
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
    }

    private fun switchTab(index: Int) {
        if (railId == index) {
            if (grouped) focusFirst(navCount, activePage)
            return
        }
        subPage = 0
        if (index == 3) invalidateSaverVideos()
        tab = index
        col.animate().cancel()
        col.translationY = 0f
        build()
        focusFirst(visibleTabs.indexOf(index).coerceAtLeast(0))
    }

    /** After a choice here or on the phone page: the rows again, focus where it was. */
    fun weatherStatusChanged() {
        if (tab == 2 && subPage == 1) refreshChips()
    }

    fun refreshChips() {
        val (r, c) = position
        build()
        focusFirst(r, c)
    }

    /** New daily photos or photos from the phone: their cards too. */
    fun wallpapersChanged() {
        faces.evictAll()
        invalidateSaverVideos()
        refreshChips()
    }

    // ---- the rows ----

    override fun onDetachedFromWindow() {
        bannerTask?.cancel(false)
        bannerTask = null
        thumbnailGeneration++
        thumbnailTask?.cancel(false)
        thumbnailTask = null
        invalidateSaverVideos()
        super.onDetachedFromWindow()
    }

    /** Keep the displayed QR alive while a profile edit from the phone comes back to the TV. */
    fun phoneSettingsChanged() {
        if (tab == PROFILE_SETTINGS_ENTRY && profilePreview != null && !LiteSettings.homeAppearanceLocked) {
            refreshProfile()
        } else {
            refreshChips()
        }
    }

    private fun build() {
        thumbnailGeneration++
        thumbnailTask?.cancel(false)
        col.removeAllViews()
        nav.removeAllViews()
        clearRows()
        hints.clear()
        profilePreview = null
        profileRemoval = null
        profileChoices = emptyList()
        cardNotes.clear()
        saverNote.text = ""
        saverNote.visibility = if (tab == 3 || grouped) View.VISIBLE else View.GONE
        if (grouped) { saverNote.maxLines = 2; saverNote.ellipsize = android.text.TextUtils.TruncateAt.END }
        wallpaperAdvisory?.visibility = if (tab == 0) View.VISIBLE else View.GONE
        val sections = (if (localGallery) emptyList() else if (media) listOf(
            Triple(Glyph.HaloWallpaperScreensaver, string(R.string.halo_lite_wallpaper), 0),
            Triple(Glyph.HaloDesktopAppearance, string(R.string.land_builtin), BUILTIN_WALLPAPER_TAB),
            Triple(Glyph.Moon, string(R.string.wp_screensaver), 3),
            Triple(Glyph.HaloScanSettings, string(R.string.phone_upload_media), PHONE_UPLOAD_TAB),
            Triple(Glyph.HaloGift, string(R.string.holiday_gifts), GIFT_TAB),
        ) else listOf(
            Triple(Glyph.HaloActionProfile, string(R.string.look_profile), PROFILE_SETTINGS_ENTRY),
            Triple(Glyph.Phone, string(R.string.cx_phone), PHONE_SETTINGS_ENTRY),
            Triple(Glyph.HaloDesktopAppearance, string(R.string.cx_display), 7),
            Triple(Glyph.HaloClockWeather, string(R.string.settings_category_clock), 2),
            Triple(Glyph.HaloAppsDock, string(R.string.lite_category_apps), 1),
            Triple(Glyph.HaloRemotePerformance, string(R.string.look_remote), 4),
            Triple(Glyph.HaloFamily, string(R.string.cx_family), 5),
            Triple(Glyph.HaloAbout, string(R.string.look_system), 6),
        ))
        footerHint = when (tab) {
            PROFILE_SETTINGS_ENTRY -> R.string.settings_summary_profile
            PHONE_SETTINGS_ENTRY -> R.string.settings_summary_phone_lite
            7 -> R.string.settings_summary_appearance
            1 -> R.string.settings_summary_apps
            2 -> R.string.settings_summary_clock
            4 -> R.string.settings_summary_remote_lite
            5 -> R.string.settings_summary_children
            9 -> R.string.settings_summary_elders
            else -> R.string.settings_summary_about_lite
        }
        visibleTabs = sections.map { it.third }
        val cardWidth = (Ui.screenW - Ui.pxi(LiteSettingsGeometry.OUTER) * 2 - Ui.pxi(MEDIA_NAV_WIDTH) -
            Ui.pxi(MEDIA_PANE_GAP) - Ui.pxi(MEDIA_CARD_GAP) + 1) / 2
        val free = (MediaCover.heightForWidth(cardWidth) - sections.size * Ui.pxi(SETTINGS_NAV_HEIGHT)).coerceAtLeast(0)
        sections.forEachIndexed { order, (glyph, label, index) ->
            val rowHeight = if (grouped) 38f else SETTINGS_NAV_HEIGHT
            val item = MenuRow(context, glyph, label, plate = true, chevron = true,
                rowHeight = rowHeight, labelSize = if (index == PHONE_UPLOAD_TAB) 12.5f else 14f).apply {
                contentDescription = label
                settingsMaterial = true
                dayRail = true
                category = grouped
                action = { switchTab(index) }
            }
            val rowGap = when {
                order == 0 -> if (grouped) Ui.pxi(3f) else 0
                media -> (order * free / (sections.size - 1)) - ((order - 1) * free / (sections.size - 1))
                else -> Ui.pxi(5f)
            }
            nav.addView(item, LinearLayout.LayoutParams(-1, Ui.pxi(rowHeight)).apply { topMargin = rowGap })
            row(item)
        }
        navCount = sections.size
        bannerTask?.cancel(false)
        bannerTask = null
        previewSlot.removeAllViews()
        pages.removeAllViews()
        pages.visibility = if (hasPages) VISIBLE else GONE
        if (hasPages) {
            val labels = SettingsGroups.labels(railId, true)
            val controls = labels.mapIndexed { index, label ->
                SettingsPageTab(context, string(label), index == activePage).apply {
                    action = {
                        if (index != activePage) changePage(index)
                        else if (rowCount > navCount + 1) focusFirst(navCount + 1)
                    }
                    pages.addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply { if (index > 0) leftMargin = Ui.pxi(6f) })
                }
            }
            row(*controls.toTypedArray())
        }
        sections.firstOrNull { it.third == railId }?.let { (_, label, _) ->
            (mediaHeading ?: settingsHeading)?.text = label
            if (grouped) SettingsBanner.forPage(tab, subPage)?.let(::showBanner)
        }
        if (!media && LiteSettings.homeAppearanceLocked && tab in listOf(7, 1, 2, 4, PROFILE_SETTINGS_ENTRY)) {
            val unlock = Chip(context, string(R.string.desktop_unlock_action), { false }, Glyph.Shield, settingOption = true)
                .apply {
                    action = {
                        if (LiteSettings.homeLocked) onHomeLock(false)
                        else onKids(KidsKind.Elders)
                    }
                }
            col.add(note(context, string(R.string.desktop_locked_settings)), top = 12f)
            col.add(unlock, top = 12f)
            row(unlock)
        } else when (tab) {
            PROFILE_SETTINGS_ENTRY -> buildProfile()
            0 -> {
                val online = MediaCover(context, string(R.string.lite_online_wallpaper)).apply { action = onBing }
                val local = MediaCover(context, string(R.string.lite_local_wallpaper)).apply { action = onLocalPhotos }
                val covers = LinearLayout(context)
                covers.addView(online, LinearLayout.LayoutParams(0, -2, 1f))
                covers.addView(local, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.pxi(MEDIA_CARD_GAP) })
                col.add(covers)
                row(online, local)
                renderSourceCovers(online, local)
                val blur = Chip(context, string(R.string.still_blur), { Wallpapers.blurStill }, settingOption = true, fillRow = true).apply {
                    action = {
                        if (!LiteSettings.homeAppearanceLocked && !Kids.active) {
                            Wallpapers.chooseStillBlur(!Wallpapers.blurStill)
                            onWallpaper(Wallpapers.selectedId)
                            invalidate()
                        }
                    }
                }
                col.addView(blur, LinearLayout.LayoutParams(-1, -2).apply {
                    topMargin = Ui.pxi(12f)
                })
                row(blur)
            }
            BUILTIN_WALLPAPER_TAB -> wallpaperRow(builtin = true)
            GIFT_TAB -> {
                val receive = SettingsValueControl(context, string(R.string.holiday_toggle), "",
                    chevron = false, toggle = { HolidayGreetings.enabled() }).apply {
                    action = {
                        HolidayGreetings.setEnabled(!HolidayGreetings.enabled())
                        invalidate()
                    }
                }
                col.add(receive)
                row(receive)
                val copy = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    val pad = Ui.pxi(18f)
                    setPadding(pad, pad, pad, pad)
                    @Suppress("DEPRECATION")
                    setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = Ui.px(24f)
                        setColor(HaloSettingsMaterial.row)
                    })
                }
                copy.add(context.label(string(R.string.holiday_heading), 16f, 600).apply {
                    setTextColor(HaloSettingsMaterial.ink)
                })
                for (id in listOf(R.string.holiday_intro, R.string.holiday_how, R.string.holiday_privacy)) {
                    copy.add(note(context, string(id)).apply { maxLines = 8; textPx(14f) }, top = 10f)
                }
                col.add(copy, top = 12f)
            }
            LOCAL_WALLPAPER_TAB -> {
                if (Wallpapers.items.none { it.kind == WallpaperKind.Photo }) {
                    col.add(note(context, string(R.string.magic_ready)).apply {
                        setSingleLine(false); maxLines = Int.MAX_VALUE; ellipsize = null
                    }, top = 8f)
                } else {
                    addPhotoRotationControls()
                }
                wallpaperRow(builtin = false)
            }
            1 -> {
        if (subPage == 0) group {
            choices(R.string.st_layout, string(R.string.st_home_layout_hint), listOf(0 to R.string.st_home_one_row, 1 to R.string.st_home_standard, 2 to R.string.st_home_double),
                LiteSettings.homeLayout) { LiteSettings.chooseHomeLayout(it); onLayout() }
            choices(R.string.st_columns, string(R.string.st_columns_hint), LiteSettings.HOME_COLUMNS.map { it to it.toString() },
                LiteSettings.homeColumns) { LiteSettings.chooseHomeColumns(it); onLayout() }
        }
        if (subPage == 1) group {
            choices(R.string.st_plate, string(R.string.st_plate_hint), listOf(0 to R.string.st_plate_glass, 1 to R.string.plate_liquid, 2 to R.string.st_plate_none),
                LiteSettings.plateStyle) { LiteSettings.choosePlateStyle(it); onLayout() }
            if (LiteSettings.homePlate || initialRow == R.string.halo_dock_animation) choices(R.string.halo_dock_animation, null,
                listOf(false to R.string.halo_dock_animation_none, true to R.string.halo_dock_animation_wave),
                LiteSettings.dockWaveEnabled) { LiteSettings.chooseDockWave(it); onLayout() }
            choices(R.string.halo_dock_size, context.getString(R.string.halo_dock_size_hint),
                listOf(0 to R.string.halo_dock_size_small, 1 to R.string.halo_dock_size_default, 2 to R.string.halo_dock_size_large),
                LiteSettings.dockSize) { LiteSettings.chooseDockSize(it); onLayout() }
            choices(R.string.icon_shape, string(R.string.icon_shape_hint),
                listOf(0 to R.string.icon_rectangle, 1 to R.string.icon_square, 2 to R.string.icon_circle),
                LiteSettings.iconShape) { LiteSettings.chooseIconShape(it); onLayout() }
            choices(R.string.st_names, string(R.string.st_names_hint), listOf(0 to R.string.st_names_focused, 1 to R.string.st_names_all, 2 to R.string.st_names_title),
                LiteSettings.appNameStyle) { LiteSettings.chooseAppNameStyle(it); onLayout() }
        }
        if (subPage == 2) group {
            val ports = Chip(context, string(R.string.cc_inputs), { false }, Glyph.ChevronRight)
                .apply { action = { (context as? HomeActivity)?.editSourcePins() } }
            settingRow(R.string.v5_pin, null, listOf(ports))
            choices(R.string.st_home_lock, string(R.string.st_home_lock_hint), listOf(false to R.string.st_off, true to R.string.st_on),
                LiteSettings.homeLocked) { if (it != LiteSettings.homeLocked) onHomeLock(it) }
            val hidden = Chip(context, if (hiddenCount == 0) string(R.string.st_hidden_none) else context.getString(R.string.st_hidden_count, hiddenCount), { false }, Glyph.ChevronRight)
                .apply { action = onHidden }
            settingRow(R.string.st_hidden_apps, string(R.string.st_hidden_apps_hint), listOf(hidden))
            val recover=Chip(context,string(R.string.recover_apps),{false},Glyph.ChevronRight).apply{
                action={ (context as? HomeActivity)?.recoverApps() }
            }
            settingRow(R.string.recover_apps,string(R.string.recover_hint),listOf(recover))
        }
            }
            2 -> {
        if (subPage == 0) group {
            choices(R.string.st_clock, string(R.string.st_clock_hint), listOf(0 to R.string.st_clock_left, 2 to R.string.halo_clock_center, 3 to R.string.halo_clock_status),
                LiteSettings.clockPosition) { LiteSettings.chooseClockPosition(it); onLayout() }
            if ((LiteSettings.showHomeTime && LiteSettings.clockPosition != 3) || initialRow == R.string.st_clock_size) choices(R.string.st_clock_size, null, listOf(0 to R.string.halo_clock_default, 1 to R.string.halo_clock_large, 2 to R.string.desktop_extra_large),
                LiteSettings.clockSizeMode) { LiteSettings.chooseClockSizeMode(it); onLayout() }
            if (LiteSettings.clockLight || initialRow == R.string.desktop_weight) choices(R.string.desktop_weight, null, listOf(false to R.string.desktop_bold, true to R.string.desktop_light),
                LiteSettings.clockLight) { LiteSettings.chooseClockLight(it); onLayout() }
            if (LiteSettings.showHomeTime || initialRow == R.string.st_clock_hours) choices(R.string.st_clock_hours, string(R.string.st_clock_hours_hint),
                listOf(ClockHours.System to R.string.st_clock_hours_system, ClockHours.H24 to R.string.st_clock_hours_24, ClockHours.H12 to R.string.st_clock_hours_12),
                LiteSettings.clockHours) { LiteSettings.chooseClockHours(it); onLayout() }
            choices(R.string.lite_time, null, listOf(true to R.string.st_on, false to R.string.st_off),
                LiteSettings.showHomeTime) { LiteSettings.chooseShowHomeTime(it); onLayout() }
            val date = if (LiteSettings.showHomeDate) (if (LiteSettings.showLunarDate) 2 else 1)
                else if (LiteSettings.showLunarDate) 3 else 0
            choices(R.string.lite_date, null,
                listOf(0 to R.string.st_off, 1 to R.string.look_date, 2 to R.string.look_both) +
                    if (date == 3) listOf(3 to R.string.show_lunar_date) else emptyList(), date) {
                LiteSettings.chooseShowHomeDate(it == 1 || it == 2)
                LiteSettings.chooseShowLunarDate(it >= 2)
                onLayout()
            }

        }
        if (subPage == 1) group {
            choices(R.string.wp_weather, null, WeatherDisplay.entries.map { it to it.label },
                LiteSettings.weatherDisplay) { LiteSettings.chooseWeatherDisplay(it); onLayout() }
            val city = Chip(context, Weather.place ?: string(R.string.wp_weather_none), { false }).apply {
                action = ::editWeatherCity
            }
            if (LiteSettings.showWeather || initialRow == R.string.wp_weather_city) {
                val retry = Chip(context, string(R.string.forecast_retry), { false }).apply { action = onWeatherRefresh }
                settingRow(R.string.wp_weather_city, Weather.status(context), listOf(city, retry))
            }
        }
            }
            3 -> {
        val mode = Wallpapers.screensaver
        group(footer = saverNote) {
            val kinds = listOf(
                ScreensaverMode.FlipClock to R.string.ss_flip_clock,
                ScreensaverMode.DesktopResume to R.string.ss_desktop_resume,
                ScreensaverMode.Photos to R.string.look_photos,
                ScreensaverMode.Videos to R.string.look_movies,
            )
            fun hintFor(value: ScreensaverMode): String? = when {
                value == ScreensaverMode.Videos -> string(R.string.ss_videos_hint)
                value == ScreensaverMode.OnlinePictures -> string(R.string.lite_online_saver_hint)
                value == ScreensaverMode.DesktopResume -> string(R.string.ss_desktop_resume_lite_hint)
                LiteSettings.backStartsScreensaver -> string(R.string.ss_back_hint)
                else -> null
            }
            val kind = if (mode == ScreensaverMode.OnlinePictures) ScreensaverMode.Photos else mode
            val chips = kinds.map { (value, label) ->
                Chip(context, string(label), { kind == value }).apply {
                    action = { if (value != kind) Wallpapers.chooseScreensaver(value); refreshChips() }
                }
            }
            settingRow(R.string.ss_kind, hintFor(mode), chips)
            val note = checkNotNull(cardNoteView)
            chips.forEachIndexed { index, chip -> hints[chip] = hintFor(kinds[index].first) to note }
            if (kind == ScreensaverMode.Photos) choices(R.string.look_source, hintFor(mode),
                listOf(ScreensaverMode.Photos to R.string.ss_photos, ScreensaverMode.OnlinePictures to R.string.lite_online_saver),
                mode) { Wallpapers.chooseScreensaver(it) }
            if (mode == ScreensaverMode.Videos) choices(R.string.saver_sound, string(R.string.saver_sound_hint),
                listOf(true to R.string.st_on, false to R.string.st_off), LiteSettings.saverSound) { LiteSettings.chooseSaverSound(it) }
            if (mode == ScreensaverMode.Photos || mode == ScreensaverMode.Videos) {
                val video = mode == ScreensaverMode.Videos
                if (video) loadSaverVideoIds()
                val ids = if (video) saverVideoIds
                    else Wallpapers.items.filter { it.kind == WallpaperKind.Photo }.mapTo(mutableSetOf()) { it.id }
                val subset = LocalSaverSelection.subset(context, video)
                val checked = if (subset) LocalSaverSelection.selectedIds(context, video) else emptySet()
                val count = ids?.count { it in checked } ?: 0
                choices(R.string.halo_saver_playback, string(R.string.halo_saver_missing_hint),
                    listOf(false to R.string.halo_saver_all, true to R.string.halo_saver_subset), subset) { enabled ->
                    LocalSaverSelection.chooseMode(context, video, enabled)
                    refreshChips()
                    if (enabled && ids?.isNotEmpty() == true) post { selectSaverMedia(video) }
                }
                if (subset && ids != null) {
                    if (ids.isEmpty()) {
                        val empty = note(context, string(R.string.halo_saver_empty)).apply {
                            setSingleLine(false)
                            maxLines = Int.MAX_VALUE
                            ellipsize = null
                            setPadding(Ui.pxi(18f), Ui.pxi(8f), Ui.pxi(18f), Ui.pxi(12f))
                        }
                        checkNotNull(card).addView(empty, LinearLayout.LayoutParams(-1, -2))
                    } else {
                        val choose = Chip(context, context.getString(R.string.halo_saver_selected_count, count), { false }).apply {
                            action = { selectSaverMedia(video) }
                        }
                        settingRow(R.string.halo_saver_pick, null, listOf(choose))
                    }
                }
                if (!subset || count > 1) {
                    val seconds = LocalSaverSelection.seconds(context, video)
                    val duration = Chip(context, if (seconds > 0) context.getString(R.string.halo_saver_seconds, seconds)
                        else string(R.string.rotation_custom), { seconds > 0 }).apply {
                        action = {
                            customKidsTime(context, string(R.string.halo_saver_interval), seconds, false,
                                maxMinutes = LocalSaverSelection.MAX_SECONDS, rangeError = R.string.halo_saver_seconds_range) {
                                LocalSaverSelection.chooseSeconds(context, video, it)
                                refreshChips()
                            }
                        }
                    }
                    val controls = if (video) listOf(
                        Chip(context, string(R.string.halo_saver_play_to_end), { seconds == 0 }).apply {
                            action = { LocalSaverSelection.chooseSeconds(context, true, 0); refreshChips() }
                        }, duration,
                    ) else listOf(duration)
                    settingRow(R.string.halo_saver_interval, null, controls)
                }
            }
            if (mode == ScreensaverMode.OnlinePictures) {
                val seconds = OnlineSaverIntervals.seconds(context, video = false, defaultPhotoSeconds = 18)
                val change = Chip(context, context.getString(R.string.halo_saver_seconds, seconds), { false }).apply {
                    action = {
                        customKidsTime(context, string(R.string.halo_saver_switch_time), seconds, false,
                            maxMinutes = OnlineSaverIntervals.MAX_SECONDS, rangeError = R.string.halo_saver_seconds_range) {
                            OnlineSaverIntervals.choose(context, video = false, seconds = it)
                            refreshChips()
                        }
                    }
                }
                settingRow(R.string.halo_saver_switch_time, null, listOf(change))
            }
            if (mode == ScreensaverMode.FlipClock) {
                choices(R.string.st_clock_hours, null, listOf(0 to R.string.look_desktop, 1 to R.string.st_clock_hours_24, 2 to R.string.st_clock_hours_12),
                    if (LiteSettings.flipFollows) 0 else if (LiteSettings.flipClock24Hour) 1 else 2) {
                    if (it == 0) LiteSettings.followDesktopClock() else LiteSettings.chooseFlipClock24Hour(it == 1)
                }
                choices(R.string.flip_clock_dim_text, null, listOf(true to R.string.st_on, false to R.string.st_off),
                    LiteSettings.flipClockDimText) { LiteSettings.chooseFlipClockDimText(it) }
                choices(R.string.lite_seconds, null, listOf(true to R.string.st_on, false to R.string.st_off),
                    LiteSettings.flipClockSeconds) { LiteSettings.chooseFlipClockSeconds(it) }
                choices(R.string.flip_background, null, listOf(false to R.string.flip_classic, true to R.string.flip_magic),
                    LiteSettings.flipClockMagic) { LiteSettings.chooseFlipClockMagic(it) }
            }
        }
        group(footer = saverNote) {
            // Clock and idle settings form the second group.
            if (mode in listOf(ScreensaverMode.Photos, ScreensaverMode.OnlinePictures, ScreensaverMode.Videos, ScreensaverMode.DesktopResume)) choices(R.string.ss_show_time, string(R.string.ss_show_time_hint),
                listOf(true to R.string.st_on, false to R.string.st_off), LiteSettings.screensaverClock) { LiteSettings.chooseScreensaverClock(it) }
            if (mode in listOf(ScreensaverMode.Photos, ScreensaverMode.OnlinePictures, ScreensaverMode.Videos, ScreensaverMode.DesktopResume)) choices(R.string.ss_show_caption, string(R.string.ss_show_caption_hint),
                listOf(true to R.string.st_on, false to R.string.st_off), LiteSettings.screensaverCaption) { LiteSettings.chooseScreensaverCaption(it) }
            choices(R.string.ss_delay, null, LiteSettings.screensaverChoices.map { it to if (it == LiteSettings.NEVER) string(R.string.ss_never) else context.getString(R.string.ss_minutes, it) },
                LiteSettings.screensaverMinutes) { LiteSettings.chooseScreensaverMinutes(it) }
            choices(R.string.ss_back, string(R.string.ss_back_choice_hint), listOf(true to R.string.ss_back_on, false to R.string.ss_back_off),
                LiteSettings.backStartsScreensaver) { LiteSettings.chooseBackStartsScreensaver(it) }
        }

            }
            PHONE_UPLOAD_TAB, PHONE_SETTINGS_ENTRY -> {
                val destination = if (tab == PHONE_UPLOAD_TAB) PhoneDestination.Media else PhoneDestination.Settings
                val phoneCard = LitePhoneCard(context, destination = destination)
                col.add(phoneCard, top = 8f)
                if (tab == PHONE_SETTINGS_ENTRY && !Kids.active && !LiteSettings.homeAppearanceLocked) {
                    val reset = Chip(context, string(R.string.phone_reset_link), { false }, Glyph.Phone, settingOption = true)
                    var resetting = false
                    reset.action = resetAction@ {
                        if (resetting) return@resetAction
                        val dialog = android.app.AlertDialog.Builder(context, HaloSettingsMaterial.dialogTheme).setMessage(R.string.phone_reset_confirm)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(android.R.string.ok) { _, _ ->
                                if (!Kids.active && !LiteSettings.homeAppearanceLocked && !resetting) {
                                    resetting = true
                                    kotlin.concurrent.thread(name = "HaloLite-link") {
                                        val ok = PhoneServer.resetPhoneLink(context)
                                        reset.post {
                                            resetting = false
                                            if (ok) phoneCard.reloadLink()
                                            android.widget.Toast.makeText(context, if (ok) R.string.phone_reset_done else R.string.phone_reset_failed,
                                                android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }.show()
                        HaloSettingsMaterial.styleDialog(dialog)
                        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).requestFocus()
                    }
                    col.add(reset, w = -2, top = 8f)
                    row(reset)
                }
            }
            4 -> {
        if (subPage == 0) group {
            choices(R.string.st_focus_style, null,
                listOf(FocusStyle.Standard to R.string.st_focus_standard, FocusStyle.HighContrast to R.string.st_focus_high, FocusStyle.LiquidSlide to R.string.focus_liquid_slide, FocusStyle.Magic to R.string.focus_magic),
                LiteSettings.focusStyle, hintOf = { value -> string(when (value) {
                    FocusStyle.HighContrast -> R.string.st_focus_high_hint
                    FocusStyle.LiquidSlide -> R.string.focus_liquid_slide_hint
                    FocusStyle.Magic -> R.string.focus_magic_hint
                    else -> R.string.st_focus_standard_hint
                }) },
            ) { LiteSettings.chooseFocusStyle(it); onLayout() }
            choices(R.string.st_sounds, null,
                LiteSettings.uiSounds.visible().map { it to it.label },
                LiteSettings.uiSounds, hintOf = { value -> when (value) {
                    UiSounds.Off -> null
                    UiSounds.Tv -> string(R.string.st_sounds_tv_hint)
                    else -> string(R.string.st_sounds_hint)
                } },
            ) { LiteSettings.chooseUiSounds(it); Sounds.prepare() }
            shortcutAction(R.string.map_title)
            if (initialRow == R.string.v5_edit) shortcutAction(R.string.v5_edit)
        }

            }
            7 -> {
                group {
                    choices(R.string.halo_desktop_text_color, null,
                        listOf(DesktopText.AUTO to R.string.clock_color_auto, 0 to R.string.look_white, 2 to R.string.look_dark) +
                            if (LiteSettings.desktopTextColor == 1) listOf(1 to R.string.halo_color_gray) else emptyList(),
                        LiteSettings.desktopTextColor) { LiteSettings.chooseDesktopTextColor(it); onLayout() }
                    choices(R.string.settings_icon_visibility, string(R.string.settings_icon_fade_hint),
                        listOf(0 to R.string.settings_icon_always, 1 to R.string.settings_icon_fade) +
                            if (LiteSettings.settingsIconVisibility == 2) listOf(2 to R.string.settings_icon_hidden) else emptyList(),
                        LiteSettings.settingsIconVisibility) { LiteSettings.chooseSettingsIconVisibility(it); onLayout() }
                    val shortcutChips = DesktopShortcut.configurable.map { shortcut ->
                        Chip(context, string(shortcut.label), { shortcut in LiteSettings.desktopShortcuts }, settingOption = true).apply {
                            action = {
                                if (LiteSettings.toggleShortcut(shortcut)) {
                                    onLayout()
                                    refreshChips()
                                } else Toast.makeText(context, R.string.lite_shortcuts_hint, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    settingRow(R.string.lite_shortcuts, string(R.string.lite_shortcuts_hint), shortcutChips)
                    choices(R.string.halo_device_capacity, string(R.string.st_device_capacity_hint),
                        DeviceCapacityDisplay.entries.map { it to it.label },
                        LiteSettings.deviceCapacityDisplay) { LiteSettings.chooseDeviceCapacityDisplay(it); onLayout() }
                    choices(R.string.halo_show_network_speed, string(R.string.halo_network_speed_hint),
                        listOf(true to R.string.st_on, false to R.string.st_off),
                        LiteSettings.showHomeNetworkSpeed) { LiteSettings.chooseShowHomeNetworkSpeed(it); onLayout() }
                }
            }
            6 -> if (subPage == 0) {
                group {
                    shortcutAction(R.string.halo_update_manage)
                    if (Announcements.available() != null) shortcutAction(R.string.halo_ann_entry)
                    shortcutAction(R.string.cc_support_feedback)
                }
            } else {
                val page = AboutCards(context)
                col.add(page)
                page.rows.forEach { row(*it.toTypedArray()) }
            }
            5, 9 -> {
                val kind = if (tab == 5) KidsKind.Kids else KidsKind.Elders
                group {
                    if (kind == KidsKind.Kids) {
                        choices(R.string.st_pin, null,
                            listOf(false to R.string.st_pin_off, true to R.string.st_pin_on), LiteSettings.pinSet) { on ->
                            if (LiteSettings.pinSet != on) onPin(on)
                        }
                        card?.addView(note(context, string(R.string.st_pin_hint)).apply {
                            setSingleLine(false)
                            setPadding(Ui.pxi(16f), Ui.pxi(6f), Ui.pxi(16f), Ui.pxi(13f))
                        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                    }
                    val kids = Chip(context, string(if (tab == 5) R.string.settings_child_configure else R.string.settings_elder_configure),
                        { false }, Glyph.ChevronRight, settingOption = true).apply {
                        contentDescription = string(if (tab == 5) R.string.settings_child_configure else R.string.settings_elder_configure)
                        action = { onKids(kind) }
                    }
                    settingRow(if (tab == 5) R.string.settings_children else R.string.settings_elders, null, listOf(kids))
                }
            }
        }

    }

    private fun string(id: Int) = context.getString(id)

    private fun shortcutAction(id: Int) {
        val button = Chip(context, "", { false }, Glyph.ChevronRight).apply {
            action = { (context as? HomeActivity)?.settingsAction(id) }
        }
        settingRow(id, null, listOf(button))
    }

    private fun section(title: Int) = context.label(context.getString(title), 15f, 600).apply { setPadding(Ui.pxi(4f), 0, 0, Ui.pxi(10f)) }

    /** The rows of one group and the note associated with the focused row. */
    private var card: LinearLayout? = null
    private var cardNoteView: TextView? = null

    private fun optionColumn() = HaloSettingsMaterial.OptionColumn(context, Ui.u).apply {
        active = { it !is SettingsValueControl || it.focusedLook }
    }

    private fun LinearLayout.groupSurface() {
        for (i in 0 until childCount) {
            (getChildAt(i) as? SettingsValueControl)?.inGroup = true
        }
    }

    private fun group(note: String? = null, footer: TextView? = null, rows: () -> Unit) {
        val box = if (grouped) optionColumn() else LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val noteView = footer ?: if (grouped) saverNote else note(context, note ?: "").apply {
            maxLines = 2
            tag = note
            setPadding(Ui.pxi(16f), Ui.pxi(7f), Ui.pxi(16f), 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.pxi(38f))
        }
        noteView.tag = note ?: if (grouped) string(footerHint) else null
        card = box; cardNoteView = noteView
        rows()
        if (grouped && box.childCount > 0) box.groupSurface()
        col.addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        if (footer == null && !grouped) col.addView(noteView)
        card = null
    }

    private fun buildProfile() {
        val details = optionColumn()
        val preview = SettingsValueControl(context, string(R.string.profile_greeting), "").apply {
            contentDescription = string(R.string.profile_greeting)
            action = {
                editHomeGreeting(context, LiteSettings.customGreeting) {
                    if (!LiteSettings.homeAppearanceLocked) {
                        LiteSettings.chooseCustomGreeting(it)
                        onLayout()
                        refreshProfile()
                    }
                }
            }
        }
        profilePreview = preview
        details.add(preview)
        row(preview)
        val remove = SettingsValueControl(context, string(R.string.profile_avatar_remove), "").apply {
            action = ::confirmAvatarRemoval
        }
        details.add(remove)
        row(remove)
        profileRemoval = remove
        details.add(profileVisibility(R.string.profile_show_avatar, { LiteSettings.showHomeAvatar }, LiteSettings::chooseShowHomeAvatar))
        details.add(profileVisibility(R.string.profile_show_greeting, { LiteSettings.showHomeGreeting }, LiteSettings::chooseShowHomeGreeting))
        details.groupSurface()
        col.add(details)
        refreshProfile()
    }

    private fun profileVisibility(label: Int, read: () -> Boolean, choose: (Boolean) -> Unit): Control {
        val item = SettingsValueControl(context, string(label), "", toggle = read).apply {
            action = {
                if (!LiteSettings.homeAppearanceLocked) {
                    choose(!read())
                    onLayout()
                    refreshProfile()
                }
            }
        }
        if (initialRow == label) shortcutRow = rowCount to item
        profileChoices = profileChoices + item
        row(item)
        return item
    }

    private fun refreshProfile() {
        profilePreview?.value = if (LiteSettings.useCustomGreeting) LiteSettings.customGreeting
            else string(homeGreetingLabel(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)))
        previewSlot.getChildAt(0)?.invalidate()
        profileChoices.forEach { it.invalidate() }
        profileRemoval?.let { showRow(it, DesktopAvatar.bitmap != null) }
    }

    private fun confirmAvatarRemoval() {
        val dialog = android.app.AlertDialog.Builder(context, HaloSettingsMaterial.dialogTheme).setTitle(R.string.profile_avatar_confirm)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.profile_avatar_remove) { _, _ ->
                if (!LiteSettings.homeAppearanceLocked) thumbnailWorker.execute {
                    if (DesktopAvatar.remove(context)) post {
                        onLayout()
                        refreshProfile()
                    }
                }
            }.create()
        dialog.setOnShowListener { dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).requestFocus() }
        dialog.show()
        HaloSettingsMaterial.styleDialog(dialog)
    }

    /** Each setting occupies one remote focus stop with the current value on its right. */
    private fun settingRow(label: Int, hint: String?, controls: List<Control>, value: View? = null) {
        val box = card ?: return
        val chips = controls.filterIsInstance<Chip>()
        if ((tab == 5 || tab == 9) && chips.isNotEmpty()) {
            // Match the family page's inline actions without a nested picker.
            // Use the same Chip callbacks, including PIN verification on disable.
            val line = LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                val side = Ui.pxi(HaloSettingsMaterial.rowInset)
                setPadding(side, 0, side, 0)
            }
            val heading = context.label(string(label), 15f, 500).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            line.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
            chips.forEach { chip ->
                chip.settingsMaterial = true
                line.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.pxi(10f) })
            }
            box.add(line, h = Ui.pxi(61f), top = if (box.childCount == 0) 0f else 5f)
            row(*chips.toTypedArray())
            return
        }
        val choice = chips.firstOrNull { it.checked() } ?: chips.firstOrNull()
        val valueText = when (label) {
            R.string.lite_shortcuts -> "${LiteSettings.desktopShortcuts.size} / ${DesktopShortcut.MAX}"
            R.string.halo_update_manage -> BuildConfig.VERSION_NAME
            R.string.v5_pin, R.string.recover_apps -> ""
            else -> (value as? TextView)?.text?.toString() ?: choice?.caption.orEmpty()
        }
        val toggle: (() -> Boolean)? = when (label) {
            R.string.lite_time -> { { LiteSettings.showHomeTime } }
            R.string.st_home_lock -> { { LiteSettings.homeLocked } }
            else -> null
        }
        val entry = SettingsValueControl(context, string(label), valueText, toggle = toggle).apply {
            action = {
                if (toggle != null) chips.firstOrNull { !it.checked() }?.click()
                else if (controls.size == 1) controls.first().click()
                else if (chips.isNotEmpty()) showOptions(string(label), chips, hint)
            }
        }
        box.add(entry, top = if (grouped || box.childCount == 0) 0f else 5f)
        hints[entry] = (hint ?: ControlTarget.entries.firstOrNull { it.setting == label && it.setting != 0 }?.let { string(it.hint) }) to checkNotNull(cardNoteView)
        if (initialRow != 0 && (initialRow == label || (initialRow == R.string.show_lunar_date && label == R.string.lite_date) || (initialRow == R.string.halo_saver_interval && label == R.string.halo_saver_switch_time))) shortcutRow = rowCount to entry
        row(entry)
    }

    internal fun showKeyPage(page: RemoteAppKeys.Menu.Page) {
        showSettingsList(page.title, page.rows, page.checked, page.initial, page.hint, back = page.back, select = page.select)
    }

    private fun showOptions(title: String, chips: List<Chip>, hint: String?) {
        val options = chips.filter { it.isEnabled }
        val checked = options.indexOfFirst { it.checked() }
        showSettingsList(title, options.map { it.caption }, checked, checked, hint,
            options.map { hints[it]?.first }) { options[it].click() }
    }

    private fun showSettingsList(
        title: String, labels: List<String>, checked: Int, initial: Int, hint: String?,
        notes: List<String?> = emptyList(), back: () -> Unit = {}, select: (Int) -> Unit,
    ) {
        if (labels.isEmpty()) return
        val origin = position
        fun dismiss() {
            optionsSheet?.let(::removeView)
            optionsSheet = null
            focusFirst(origin.first, origin.second)
        }
        val cancel = { dismiss(); back() }
        val sheet = Sheet(context, cancel).apply {
            setBackgroundColor(0x52000000)
            isClickable = true
        }
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val inset = Ui.pxi(22f)
            setPadding(inset, inset, inset, inset)
        }
        val maxHeight = (Ui.screenH - Ui.pxi(60f)).coerceIn(Ui.pxi(120f), Ui.pxi(450f))
        val panelWidth = Ui.pxi(420f).coerceAtMost(Ui.screenW)
        val hasHints = hint != null || notes.any { it != null }
        val footer = if (hasHints) context.label("", 12f, 500, HaloSettingsMaterial.hintInk).apply {
            setSingleLine(false)
            val pad = Ui.pxi(10f)
            val side = Ui.pxi(HaloSettingsMaterial.rowInset)
            setPadding(side, pad, side, pad)
            maxLines = 2
        } else null
        val hintLines = when {
            footer == null -> 0
            (notes.asSequence() + hint).filterNotNull().any {
                it.contains('\n') || footer.paint.measureText(it) > panelWidth - Ui.pxi(44f + 2 * HaloSettingsMaterial.rowInset)
            } -> 2
            else -> 1
        }
        // Match SettingsPickerPanel. Keep the height stable as option hints change.
        val caption = if (hintLines == 0) 0f else 20f + 16f * hintLines
        val height = minOf(maxHeight, Ui.pxi(94f + HaloSettingsMaterial.inset * 2 +
            HaloSettingsMaterial.rowHeight * labels.size + caption))
        val panel = Viewport(context).apply {
            @Suppress("DEPRECATION")
            setBackgroundDrawable(HaloSettingsMaterial.panel(Ui.px(HaloSettingsMaterial.panelRadius)))
        }
        panel.addView(col, FrameLayout.LayoutParams(-1, -2))
        sheet.addView(panel, FrameLayout.LayoutParams(panelWidth, height, Gravity.CENTER))
        val heading = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.pxi(8f), 0, 0, 0)
        }
        heading.addView(context.label(title, 19f, 600, display = true).apply {
            setSingleLine(false)
            maxLines = 2
        }, LinearLayout.LayoutParams(0, -2, 1f))
        // As in VistaClose, Back cancels from every row. A pointer can use the same action.
        val closeButton = context.label("×", 20f, 600).apply {
            gravity = Gravity.CENTER
            contentDescription = context.getString(android.R.string.cancel)
            setOnClickListener { cancel() }
            isFocusable = false
            @Suppress("DEPRECATION")
            setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = Ui.px(12f)
                setColor(0xD9FFFFFF.toInt())
            })
        }
        heading.add(closeButton, Ui.pxi(34f), Ui.pxi(34f))
        col.add(heading)
        val list = optionColumn()
        labels.forEachIndexed { index, label ->
            val entry = SettingsValueControl(context, label, if (checked == index) "✓" else "", chevron = false)
            entry.action = { dismiss(); select(index) }
            list.add(entry)
            sheet.row(entry)
        }
        list.groupSurface()
        col.add(list, top = 16f)
        if (footer != null) {
            col.add(footer)
            sheet.onFocusMoved = {
                footer.text = notes.getOrNull(sheet.position.first) ?: hint.orEmpty()
            }
        }
        sheet.scroller = col
        sheet.viewport = height
        focused?.focusedLook = false
        optionsSheet = sheet
        addView(sheet, FrameLayout.LayoutParams(-1, -1))
        sheet.focusFirst(initial.coerceAtLeast(0))
    }

    /** A row of chips for one of a few values; [labels] are string ids or the text itself. */
    private fun <T> choices(
        label: Int, hint: String?, labels: List<Pair<T, Any>>, current: T,
        hintOf: ((T) -> String?)? = null,
        choose: (T) -> Unit,
    ) {
        val chips = labels.map { (v, text) ->
            val caption = if (text is Int) string(text) else text.toString()
            Chip(context, caption, { current == v }, settingOption = true, compact = label == R.string.st_sounds).apply {
                contentDescription = caption
                action = { if (current != v) { choose(v); refreshChips() } }
            }
        }
        settingRow(label, hint, chips)
        if (hintOf != null) {
            val note = checkNotNull(cardNoteView)
            chips.forEachIndexed { index, chip -> hints[chip] = hintOf(labels[index].first) to note }
        }
    }

    private fun editWeatherCity() {
        editSingleLine(context, R.string.weather_city_edit, R.string.weather_city_hint,
            Weather.place.orEmpty(), selectAll = true) { name ->
            name.trim().takeIf { it.isNotEmpty() }?.let(onWeatherCity)
        }
    }

    // ---- wallpaper cards ----

    private fun addPhotoRotationControls() {
        val minutes = if (Wallpapers.selectedId == Wallpapers.ROTATE_PHOTOS) LiteSettings.photoMinutes else 0
        val custom = minutes > 0 && minutes != LiteSettings.DAY_MINUTES
        fun save(value: Int) {
            Wallpapers.chooseLocalPhotoRotation(value)
            onWallpaper(Wallpapers.selectedId)
            refreshChips()
        }
        val controls = listOf(
            Chip(context, string(R.string.rotation_off), { minutes == 0 }).apply { action = { save(0) } },
            Chip(context, string(R.string.rotation_daily), { minutes == LiteSettings.DAY_MINUTES }).apply { action = { save(LiteSettings.DAY_MINUTES) } },
            Chip(context, string(R.string.rotation_home_return), { minutes == -1 }).apply { action = { save(-1) } },
            Chip(context, if (custom) context.getString(R.string.rotation_custom_value, minutes) else string(R.string.rotation_custom), { custom }).apply {
                action = { customKidsTime(context, string(R.string.rotation_custom_minutes), minutes.takeIf { it > 0 } ?: 60, false, maxMinutes = 10080, save = ::save) }
            },
        )
        val line = LinearLayout(context)
        controls.forEach {
            it.contentDescription = it.caption
            line.addView(it, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = Ui.pxi(8f) })
        }
        col.add(line, top = 10f)
        row(*controls.toTypedArray())
    }

    private fun weatherOptions() {
        group(string(R.string.magic_shape_hint)) {
            choices(R.string.magic_follow_shape, null, listOf(true to R.string.st_on, false to R.string.st_off),
                LiteSettings.magicFollowShape) {
                if (!LiteSettings.notifyLockedDesktop(context)) {
                    LiteSettings.chooseMagicFollowShape(it)
                    faces.evictAll()
                    if (Wallpapers.selectedId == MagicAppView.STILL) onWallpaper(Wallpapers.selectedId)
                }
            }
        }
        group(string(R.string.land_weather_help)) {
            choices(R.string.land_weather_all, null, listOf(true to R.string.st_on, false to R.string.st_off),
                LiteSettings.builtinWeather) {
                if (!LiteSettings.notifyLockedDesktop(context)) {
                    LiteSettings.chooseBuiltinWeather(it)
                    if (Landscapes.weatherEligible(Wallpapers.selectedId)) onWallpaper(Wallpapers.selectedId)
                }
            }
        }
    }

    private fun wallpaperRow(builtin: Boolean) {
        val wallpapers = if (builtin) (Landscapes.entries(lite = true) + Wallpapers.AUTO).mapNotNull { Wallpapers.resolve(it) } + Wallpaper(FamilyAlbum.ID, WallpaperKind.Photo, string(R.string.family_wall))
            else Wallpapers.items.filter { it.kind == WallpaperKind.Photo }
        val thumbs = ArrayList<Thumb>()
        wallpapers.chunked(3).forEach { group ->
            val line = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(Ui.pxi(5f), Ui.pxi(5f), Ui.pxi(5f), Ui.pxi(5f))
            }
            val focusRow = ArrayList<Thumb>()
            group.forEach { wp ->
                val t = Thumb(context, wp.title, cardWidth = if (builtin) 176f else 145f, cardHeight = if (builtin) 98f else 82f) { Wallpapers.selectedId == wp.id }
                t.action = action@{
                    if (wp.id == FamilyAlbum.ID) {
                        FamilyEditor(context, { !LiteSettings.homeAppearanceLocked }) {
                            Wallpapers.select(it)
                            onWallpaper(it)
                            thumbs.forEach { button -> button.invalidate() }
                        }.show()
                        return@action
                    }
                    Wallpapers.select(wp.id)
                    for (other in thumbs) other.invalidate()
                    onWallpaper(wp.id)
                    if (localGallery && Wallpapers.selectedId == wp.id) close()
                }
                faces.get("${Wallpapers.previewKey(wp.id)}:${Ui.pxi(168f)}:${Ui.pxi(94f)}")?.let { t.picture = it }
                if (builtin && focusRow.isEmpty()) {
                    line.setPadding(Ui.pxi(20f), line.paddingTop, line.paddingRight, line.paddingBottom)
                }
                line.addView(t, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    if (focusRow.isNotEmpty()) leftMargin = Ui.pxi(if (builtin) 13f else 8f)
                })
                thumbs += t; focusRow += t
                cardNotes[t] = when {
                    wp.id == FamilyAlbum.ID -> string(R.string.family_hint)
                    wp.id == Landscapes.SEA -> string(R.string.land_sea_hint)
                    wp.id == Landscapes.BLOCKS -> string(R.string.land_blocks_lite_hint)
                    wp.id == Landscapes.LETTER -> string(R.string.land_letter_hint)
                    wp.id == Landscapes.FIRE -> string(R.string.land_fire_hint)
                    wp.id == Landscapes.DUO -> string(R.string.land_duo_hint)
                    wp.id == Landscapes.VINYL -> string(R.string.land_vinyl_hint)
                    wp.id == Wallpapers.AUTO -> string(R.string.wp_auto_note)
                    wp.id == MagicAppView.STILL -> string(R.string.magic_still_hint)
                    wp.id == Wallpapers.LATEST_DAILY -> string(R.string.wp_daily_note)
                    wp.id == Wallpapers.ROTATE_PHOTOS -> string(R.string.wp_photos_rotate_note)
                    wp.kind == WallpaperKind.Photo -> string(R.string.wp_photo_note)
                    wp.kind == WallpaperKind.Daily -> wp.caption
                    else -> null
                }
            }
            col.addView(line)
            row(*focusRow.toTypedArray())
        }
        if (builtin) weatherOptions()
        cardNote = note(context, "").apply {
            maxLines = 2
            setPadding(Ui.pxi(4f), Ui.pxi(8f), 0, 0)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.pxi(42f))
        }
        col.addView(cardNote)
        renderThumbs(thumbs.zip(wallpapers).filter { it.first.picture == null })
    }

    private fun renderSourceCovers(online: MediaCover, local: MediaCover) {
        val generation = thumbnailGeneration
        val covers = listOf(false to online, true to local)
        thumbnailTask = thumbnailWorker.submit {
            val pictures = covers.map { (id, card) ->
                if (generation != thumbnailGeneration) return@submit
                val source = Wallpapers.items.firstOrNull { it.kind == (if (id) WallpaperKind.Photo else WallpaperKind.Daily) }
                val image = source?.let { Wallpapers.thumbnail(it.id) }
                card to (image ?: Wallpapers.thumbnail(if (id) Landscapes.SEA else Landscapes.VINYL))
            }
            uiThread.post {
                if (generation == thumbnailGeneration) {
                    for ((card, picture) in pictures) card.picture = picture
                }
            }
        }
    }

    /** The cards' pictures, made small in the background with their corners cut, and kept. */
    private fun renderThumbs(todo: List<Pair<Thumb, Wallpaper>>) {
        if (todo.isEmpty()) return
        val w = Ui.pxi(168f); val h = Ui.pxi(94f)
        val generation = thumbnailGeneration
        thumbnailTask = thumbnailWorker.submit {
            for ((t, wp) in todo) {
                if (generation != thumbnailGeneration) break
                val pictureId = if (SceneCards.supports(wp.id)) wp.id else Wallpapers.resolve(wp.id)?.id ?: continue
                val key = Wallpapers.previewKey(pictureId)
                val pic = runCatching { Wallpapers.thumbnail(pictureId) }.getOrNull() ?: continue
                if (generation != thumbnailGeneration) break
                val face = Shapes.face(pic, w, h, Ui.px(12f), 0f)
                faces.put("$key:$w:$h", face)
                // Use the main queue even while the view is being attached.
                uiThread.post { if (generation == thumbnailGeneration) t.picture = face }
            }
        }
    }

    companion object {
        /** Byte-bounded cache; eviction never recycles a bitmap still displayed by a card. */
        private val faces = WallpaperFaceCache(4 * 1024 * 1024)
        fun trimMemory() = faces.evictAll()
        // View.post before attachment can strand the callback on a worker's
        // thread-local queue on old Android releases. Always use the main looper.
        internal val uiThread = android.os.Handler(android.os.Looper.getMainLooper())
        private const val BANNER_KEY = "control-wallpaper"
        internal val cachedBanner get() = faces.get(BANNER_KEY)
        internal fun bannerImage(res: android.content.res.Resources) = cachedBanner ?:
            android.graphics.BitmapFactory.decodeResource(res, R.drawable.halo_control_wallpaper,
                android.graphics.BitmapFactory.Options().apply {
                    inScaled = false
                    if (ResourceBudget.current == ResourceBudget.SMALL) inPreferredConfig = Bitmap.Config.RGB_565
                })?.also { faces.put(BANNER_KEY, it) }
        internal val thumbnailWorker = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
            Thread(task, "halo-lite-thumbnails").apply { isDaemon = true }
        }
    }
}

/** One banner, drawn directly to the settings canvas. No playback or independent timer. */
internal enum class SettingsBanner(val heightDp: Float) {
    DESKTOP(84f), WEATHER(168f), ARRANGE(HaloSettingsMaterial.dockPreviewHeight(0).toFloat()),
    DOCK(HaloSettingsMaterial.dockPreviewHeight(2).toFloat()), REMOTE(92f),
    PROFILE(HaloSettingsMaterial.profileHeight), FAMILY(146f), ABOUT(116f);

    val landscape get() = this != FAMILY && this != ABOUT

    companion object {
        fun forPage(tab: Int, page: Int): SettingsBanner? = when (tab) {
            PROFILE_SETTINGS_ENTRY -> PROFILE
            7 -> DESKTOP
            2 -> if (page == 1) WEATHER else null
            1 -> if (page == 0) ARRANGE else DOCK
            4 -> REMOTE
            5, 9 -> FAMILY
            6 -> if (page == 0) ABOUT else null
            else -> null
        }
    }
}

internal class HaloSettingsPreview(
    context: Context, val kind: SettingsBanner, private val apps: () -> List<AppEntry>,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()
    private val hour = timeText(context)
    private val day = dateText()
    private var picture: Bitmap? = null
    private var surface: android.graphics.Shader? = null
    private var shade: android.graphics.Shader? = null
    private val label = android.text.TextPaint(Ui.text(when (kind) {
        SettingsBanner.PROFILE, SettingsBanner.ABOUT -> 26f
        SettingsBanner.WEATHER -> 38f
        else -> 32f
    }, 600))
    private fun fit(text: String, font: android.text.TextPaint, room: Float) =
        android.text.TextUtils.ellipsize(text, font, maxOf(0f, room), android.text.TextUtils.TruncateAt.END).toString()
    private fun baseline(p: Paint, center: Float) = center - (p.descent() + p.ascent()) / 2
    private val subtitle = Ui.text(15f, 500)
    private val avatar by lazy { AvatarCircle() }

    fun bind(image: Bitmap?) {
        picture = image?.takeUnless { it.isRecycled }
        if (width > 0 && height > 0) prepare(width.toFloat(), height.toFloat())
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w > 0 && h > 0) prepare(w.toFloat(), h.toFloat())
    }

    private fun prepare(w: Float, h: Float) {
        val edge = android.graphics.Shader.TileMode.CLAMP
        val image = picture
        if (kind.landscape && image != null && !image.isRecycled) {
            surface = android.graphics.BitmapShader(image, edge, edge).apply {
                val scale = maxOf(w / image.width, h / image.height)
                setLocalMatrix(android.graphics.Matrix().apply {
                    setScale(scale, scale)
                    postTranslate((w - image.width * scale) / 2f, (h - image.height * scale) / 2f)
                })
            }
        } else {
            val colors = when (kind) {
                SettingsBanner.FAMILY -> intArrayOf(0xff279d9d.toInt(), 0xff70c4cf.toInt(), 0xff4768b8.toInt())
                SettingsBanner.ABOUT -> intArrayOf(0xff2d50ca.toInt(), 0xff74a5fb.toInt(), 0xff8186e9.toInt())
                else -> intArrayOf(0xff4168d5.toInt(), 0xff9e86c9.toInt(), 0xff17366f.toInt())
            }
            surface = android.graphics.LinearGradient(0f, 0f, w, h, colors, null, edge)
        }
        shade = if (kind.landscape) android.graphics.LinearGradient(0f, 0f, w, 0f, 0x64101b46, 0x00101b46, edge) else null
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = minOf(h / 2, Ui.px(HaloSettingsMaterial.previewRadius))
        if (picture?.isRecycled == true) bind(null)
        bounds.set(0f, 0f, w, h)
        paint.color = Ui.WHITE
        paint.shader = surface
        canvas.drawRoundRect(bounds, r, r, paint)
        if (shade != null) {
            paint.shader = shade
            canvas.drawRoundRect(bounds, r, r, paint)
        }
        paint.shader = null
        when (kind) {
            SettingsBanner.FAMILY -> {
                for (index in 0..1) {
                    val x = w / 2 + Ui.px(if (index == 0) -62.5f else 62.5f)
                    val half = Ui.px(40f)
                    paint.color = 0x2cffffff
                    bounds.set(x - half, h / 2 - half, x + half, h / 2 + half)
                    canvas.drawRoundRect(bounds, Ui.px(27f), Ui.px(27f), paint)
                    glyph(canvas, if (index == 0) Glyph.Kids else Glyph.Elders, x, h / 2, 37f)
                }
            }
            SettingsBanner.ABOUT -> {
                val title = "HaloTV " + BuildConfig.VERSION_NAME
                val side = Ui.px(60f)
                val left = (w - label.measureText(title) - side - Ui.px(16f)) / 2
                val top = (h - side) / 2
                bounds.set(left, top, left + side, top + side)
                picture?.let { canvas.drawBitmap(it, null, bounds, paint) }
                canvas.drawText(title, left + side + Ui.px(16f), baseline(label, h / 2), label)
            }
            SettingsBanner.PROFILE -> {
                val side = Ui.pxi(85f)
                val face = DesktopAvatar.bitmap?.takeIf { LiteSettings.showHomeAvatar && !it.isRecycled }
                    ?: Glyphs.image(Glyph.Avatar, side, Ui.WHITE, resources = resources)
                avatar.draw(canvas, face, Ui.px(32f), (h - side) / 2, side.toFloat())
                val left = Ui.px(139f)
                val title = when {
                    !LiteSettings.showHomeGreeting -> resources.getString(R.string.profile_preview)
                    LiteSettings.useCustomGreeting -> LiteSettings.customGreeting
                    else -> resources.getString(homeGreetingLabel(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)))
                }
                drawWithHanWeight(canvas, fit(title, label, w - left - Ui.px(22f)), left, baseline(label, h / 2 - Ui.px(10f)), label)
                val detail = if (LiteSettings.showHomeGreeting) R.string.profile_preview else R.string.profile_greeting
                drawWithHanWeight(canvas, resources.getString(detail), left, baseline(subtitle, h / 2 + Ui.px(19f)), subtitle)
            }
            SettingsBanner.DESKTOP, SettingsBanner.WEATHER -> {
                val weather = kind == SettingsBanner.WEATHER
                val current = if (weather) Weather.now else null
                val center = !weather && LiteSettings.clockPosition == 2
                val start = if (center) w / 2 else Ui.px(26f)
                label.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
                subtitle.textAlign = label.textAlign
                val main = if (current == null) hour else Weather.place.orEmpty() + "  " + current.celsius + "°"
                drawWithHanWeight(canvas, fit(main, label, w - Ui.px(146f)), start, baseline(label, h / 2 - Ui.px(11f)), label)
                drawWithHanWeight(canvas, if (current == null) day else hour, start, baseline(subtitle, h / 2 + Ui.px(20f)), subtitle)
                val icon = when {
                    !weather -> Glyph.Sun
                    current?.kind == Weather.Kind.Rain -> Glyph.CloudRain
                    current?.kind == Weather.Kind.Snow -> Glyph.CloudSnow
                    else -> Glyph.CloudSun
                }
                glyph(canvas, icon, w - Ui.px(if (weather) 72f else 61f), h / 2, if (weather) 60f else 48f)
            }
            else -> dock(canvas, w, h)
        }
    }

    private fun glyph(canvas: Canvas, glyph: Glyph, x: Float, y: Float, size: Float) {
        val side = Ui.pxi(size)
        paint.color = Ui.WHITE
        canvas.drawBitmap(Glyphs.image(glyph, side, Ui.WHITE, resources = resources), x - side / 2f, y - side / 2f, paint)
    }

    private fun dock(canvas: Canvas, w: Float, h: Float) {
        val entries = apps()
        val count = LiteSettings.homeColumns.coerceIn(4, 10)
        val n = minOf(count, entries.size)
        if (n == 0) return
        val selected = minOf(count - 2, n - 1)
        val gap = Ui.px(15f)
        val factor = when (LiteSettings.dockSize) { 0 -> .85f; 2 -> 1.10f; else -> 1f }
        val square = LiteSettings.iconShape != 0
        val tw = minOf(Ui.px(if (square) 42f else 392f / count) * factor, (w - Ui.px(80f) - gap * (count - 1)) / (count + .13f), Ui.px(88f))
        val th = if (square) tw else tw * .5625f
        var x = (w - tw * (n + .13f) - gap * (n - 1)) / 2
        if (LiteSettings.homePlate) {
            val half = th * .565f + Ui.px(12f)
            val r = if (LiteSettings.iconShape == 2) half else th * .45f + Ui.px(8f)
            bounds.set(x - Ui.px(13f), h / 2 - half, w - x + Ui.px(13f), h / 2 + half)
            paint.color = if (LiteSettings.plateStyle == 1) CLEAR_DOCK_PREVIEW else FROST_DOCK_PREVIEW
            canvas.drawRoundRect(bounds, r, r, paint)
            paint.color = 0x57ffffff
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = Ui.px(1f)
            canvas.drawRoundRect(bounds, r, r, paint)
            paint.style = Paint.Style.FILL
        }
        paint.color = Ui.WHITE
        for (i in 0 until n) {
            val scale = if (i == selected) 1.13f else 1f
            bounds.set(x, (h - th * scale) / 2, x + tw * scale, (h + th * scale) / 2)
            val image = entries[i].tile
            if (!image.isRecycled) canvas.drawBitmap(image, null, bounds, paint)
            if (i == selected) {
                val r = if (LiteSettings.iconShape == 2) bounds.height() / 2 else bounds.height() * .30f
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = Ui.px(1.5f)
                canvas.drawRoundRect(bounds, r, r, paint)
                paint.style = Paint.Style.FILL
            }
            x += tw * scale + gap
        }
    }
}


/** Hidden apps picker for restoring apps to Home. */
class HiddenApps(context: Context, close: () -> Unit, apps: List<AppEntry>, unhide: (AppEntry) -> Unit) : Sheet(context, close) {
    init {
        addView(View(context).apply { setBackgroundColor(0x73000000) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val panel = FrameLayout(context).apply {
            @Suppress("DEPRECATION")
            setBackgroundDrawable(HaloSettingsMaterial.panel(Ui.px(HaloSettingsMaterial.panelRadius)))
        }
        addView(panel, LayoutParams(Ui.pxi(320f), LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            topMargin = Ui.pxi(24f); rightMargin = Ui.pxi(32f)
        })
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.pxi(8f), Ui.pxi(16f), Ui.pxi(8f), Ui.pxi(12f)) }
        panel.addView(col)
        col.addView(context.label(context.getString(R.string.hidden_title), 19f, 600, display = true), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = Ui.pxi(14f)
        })
        col.addView(context.label(context.getString(if (apps.isEmpty()) R.string.hidden_empty else R.string.hidden_hint), 13f, 500, HaloSettingsMaterial.muted),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = Ui.pxi(14f); topMargin = Ui.pxi(6f); bottomMargin = Ui.pxi(8f)
            })
        for (app in apps.take(9)) {
            val r = MenuRow(context, Glyph.EyeSlash, app.label).apply { action = { unhide(app) } }
            col.addView(r)
            row(r)
        }
        focusFirst()
    }
}
