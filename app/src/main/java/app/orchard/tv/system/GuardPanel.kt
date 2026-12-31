package app.orchard.tv.system

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.orchard.tv.BuildConfig
import app.orchard.tv.R
import app.orchard.tv.settings.ControlSymbols
import app.orchard.tv.ui.components.HaloSettingsMaterial
import app.orchard.tv.ui.theme.emphasizeHan
import app.orchard.tv.ui.theme.interTypeface
import kotlin.math.roundToInt

/** Shared with Lite. No connections, package downloads, or permission changes on focus. */
// Programmatic only. The same source is built for Lite from API 14.
@android.annotation.SuppressLint("ViewConstructor", "ObsoleteSdkInt")
@Suppress("DEPRECATION")
internal class GuardPanel(
    context: Context,
    initial: Int,
    private val manual: () -> Unit,
    private val protectedAction: (Int) -> Unit,
    close: () -> Unit,
) : LinearLayout(context) {
    private val unit = resources.displayMetrics.let { minOf(it.widthPixels / 960f, it.heightPixels / 540f) }
    private val ink = HaloSettingsMaterial.ink
    private val muted = HaloSettingsMaterial.muted
    private val blue = HaloSettingsMaterial.railFocus
    private val modern = Build.VERSION.SDK_INT >= 23
    private val wifi = Build.VERSION.SDK_INT >= 30
    private fun px(n: Int) = (unit * n).roundToInt()
    private fun label(size: Int, color: Int, id: Int = 0, bold: Boolean = false) = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
        typeface = interTypeface(context, if (bold) 600 else 450)
        includeFontPadding = false
        setTextColor(color)
        if (id != 0) text = emphasizeHan(context.getString(id))
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun glyph(id: Int, color: Int, size: Int) = ImageView(context).apply {
        setImageDrawable(ControlSymbols.drawable(resources, id, px(size)))
        scaleType = ImageView.ScaleType.CENTER
        setColorFilter(color)
    }
    private fun stack(vertical: Boolean = false) = LinearLayout(context).apply {
        orientation = if (vertical) VERTICAL else HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun plate(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = px(radius).toFloat()
    }
    private fun LinearLayout.put(view: View, height: Int, top: Int = 0) =
        addView(view, LayoutParams(-1, if (height < 0) height else px(height)).apply { topMargin = px(top) })

    private val hint = label(14, muted)
    private val state = label(15, ink, bold = true)
    private val shield = glyph(R.drawable.ph_shield_check, muted, 32)
    private val portScreen = GuardDisplay(context, false)
    private var componentReady = false
    private val rail = ArrayList<View>()
    private val tiles = ArrayList<View>()
    private val links = ArrayList<View>()
    private var column = 0
    private val back = glyph(R.drawable.ph_caret_left, ink, 23)
    private val preferred: View

    private fun View.target(id: Int, prompt: Int, click: () -> Unit, paint: (Boolean) -> Unit) {
        isFocusable = true
        filterTouchesWhenObscured = true
        tag = id
        contentDescription = context.getString(id)
        if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        setOnClickListener { click() }
        setOnFocusChangeListener { _, focus ->
            paint(focus)
            if (focus) {
                hint.setText(if (id == R.string.wifi_title && !componentReady) R.string.guard_component_hint else prompt)
                val index = tiles.indexOf(this)
                if (index >= 0) column = index
            }
        }
        paint(false)
    }

    private fun nav(id: Int, icon: Int, tint: Int, prompt: Int, click: () -> Unit): View {
        val line = stack()
        val emblem = glyph(icon, Color.WHITE, 20).apply { setBackgroundDrawable(plate(tint, 10)) }
        val title = label(16, ink, id, true)
        val chevron = glyph(R.drawable.ph_caret_right, blue, 15)
        val current = id == R.string.local_permissions_title
        line.addView(emblem, LayoutParams(px(31), px(31)).apply { leftMargin = px(12) })
        line.addView(title, LayoutParams(0, -1, 1f).apply { leftMargin = px(11); rightMargin = px(5) })
        if (current) line.addView(chevron, LayoutParams(px(17), -1).apply { rightMargin = px(12) })
        line.target(id, prompt, click) { focused ->
            line.setBackgroundDrawable(when {
                focused -> HaloSettingsMaterial.selection(px(27).toFloat())
                current -> plate(0xffc7defb.toInt(), 27)
                else -> null
            })
            title.setTextColor(if (focused) Color.WHITE else if (current) blue else ink)
            chevron.setColorFilter(if (focused) Color.WHITE else blue)
        }
        rail.add(line)
        return line
    }

    private fun tile(pair: Boolean, id: Int, description: Int, prompt: Int): View {
        val card = stack(true)
        val picture = if (pair) GuardDisplay(context, true) else portScreen
        card.addView(picture, LayoutParams(-1, 0, 1f).apply { topMargin = px(12); bottomMargin = px(5) })
        val text = label(20, ink, id, true)
        val caption = label(14, muted, description)
        val arrow = glyph(R.drawable.ph_caret_right, muted, 21)
        val row = stack()
        row.addView(text, LayoutParams(0, -2, 1f))
        row.addView(arrow, LayoutParams(px(23), px(23)))
        card.put(row, -2)
        card.put(caption, -2, 3)
        card.target(id, prompt, { protectedAction(id) }) { active ->
            card.setBackgroundDrawable(if (active) HaloSettingsMaterial.selection(px(28).toFloat())
                else HaloSettingsMaterial.group(px(28).toFloat(), unit))
            card.setPadding(px(21), 0, px(19), px(17))
            text.setTextColor(if (active) Color.WHITE else ink)
            caption.setTextColor(if (active) 0xffe4f1ff.toInt() else muted)
            arrow.setColorFilter(if (active) Color.WHITE else muted)
        }
        tiles.add(card)
        return card
    }

    private fun link(id: Int, icon: Int, prompt: Int, group: MutableList<View> = links, click: () -> Unit): View {
        val line = stack()
        val start = glyph(icon, blue, 22)
        val title = label(16, ink, id, true)
        val end = glyph(R.drawable.ph_caret_right, muted, 17)
        line.addView(start, LayoutParams(px(24), -1).apply { leftMargin = px(13) })
        line.addView(title, LayoutParams(0, -1, 1f).apply { leftMargin = px(12) })
        line.addView(end, LayoutParams(px(19), -1).apply { rightMargin = px(15) })
        line.target(id, prompt, click) { focused ->
            line.setBackgroundDrawable(if (focused) HaloSettingsMaterial.selection(px(16).toFloat()) else null)
            start.setColorFilter(if (focused) Color.WHITE else blue)
            title.setTextColor(if (focused) Color.WHITE else ink)
            end.setColorFilter(if (focused) Color.WHITE else muted)
        }
        group.add(line)
        return line
    }

    init {
        setBackgroundDrawable(HaloSettingsMaterial.background())
        setPadding(px(27), px(27), px(27), px(27))
        isClickable = true
        val side = stack(true).apply {
            gravity = Gravity.TOP
            setBackgroundDrawable(HaloSettingsMaterial.group(px(38).toFloat(), unit))
            setPadding(px(10), px(17), px(10), px(15))
        }
        addView(side, LayoutParams(0, -1, .296f))
        val pane = stack(true).apply { gravity = Gravity.TOP; setPadding(0, px(6), 0, 0) }
        addView(pane, LayoutParams(0, -1, .68f).apply { leftMargin = px(22) })
        val brand = stack()
        brand.addView(ImageView(context).apply { setImageResource(R.mipmap.ic_launcher) },
            LayoutParams(px(44), px(44)).apply { leftMargin = px(10) })
        brand.addView(label(21, ink, R.string.cc_setup_title, true), LayoutParams(0, -1, 1f).apply { leftMargin = px(11) })
        side.put(brand, 46)
        fun section(id: Int) = side.put(label(14, muted, id).apply { setPadding(px(14), 0, 0, 0) }, 22, 21)
        section(R.string.guard_methods)
        side.put(nav(R.string.local_manual_title, R.drawable.ph_sliders_horizontal, blue,
            when {
                BuildConfig.HALO_EDITION != "lite" -> R.string.local_manual_guard_hint
                Build.VERSION.SDK_INT < 21 -> R.string.local_home_hint_lite_old
                else -> R.string.local_manual_guard_hint_lite
            }, manual), 51, 6)
        val intro = when {
            wifi -> R.string.guard_choose
            modern -> R.string.guard_port_hint
            else -> R.string.local_adb_minimum
        }
        side.put(nav(R.string.local_permissions_title, R.drawable.ph_key, 0xff7654df.toInt(), intro) {
            tiles[column].requestFocusFromTouch()
        }, 51, 3)
        section(R.string.guard_support)
        side.put(nav(R.string.local_access_status, R.drawable.ph_shield_check, 0xff099971.toInt(),
            R.string.guard_check_info) {
            GuardSetupHelp.showStatus(context) { protectedAction(R.string.local_revoke_all) }
        }, 51, 6)
        side.put(nav(R.string.guard_guide_fallback_title, R.drawable.ph_info, 0xffe9892f.toInt(),
            R.string.local_setup_guide) { GuardSetupHelp.showGuide(context) }, 51, 3)
        side.addView(View(context), LayoutParams(-1, 0, 1f))
        side.addView(View(context).apply { setBackgroundColor(HaloSettingsMaterial.divider) },
            LayoutParams(-1, maxOf(1, px(1))).apply { leftMargin = px(13); rightMargin = px(13) })
        val edition = when (BuildConfig.HALO_EDITION) {
            "standard" -> R.string.local_edition_standard
            "guard" -> R.string.local_edition_guard
            else -> R.string.local_edition_lite
        }
        val footer = stack()
        footer.addView(shield, LayoutParams(px(36), -1).apply { leftMargin = px(10) })
        val status = stack(true)
        status.put(state, -2)
        status.put(label(13, muted).apply { text = "HaloTV " + BuildConfig.VERSION_NAME + " · " + context.getString(edition) }, -2, 3)
        footer.addView(status, LayoutParams(0, -1, 1f).apply { leftMargin = px(10) })
        side.put(footer, 58, 8)

        val header = stack()
        back.target(R.string.guide_return, R.string.guide_return, close) { focus ->
            back.setColorFilter(if (focus) Color.WHITE else ink)
            back.setBackgroundDrawable(plate(if (focus) blue else 0xbaffffff.toInt(), 20))
        }
        header.addView(back, LayoutParams(px(37), px(37)))
        header.addView(label(28, ink, R.string.local_permissions_title, true),
            LayoutParams(-2, -1).apply { leftMargin = px(11) })
        header.addView(label(14, 0xff245780.toInt(), edition).apply {
            setBackgroundDrawable(plate(0xb5f8fbff.toInt(), 18))
            setPadding(px(12), px(3), px(12), px(3))
        }, LayoutParams(-2, -2).apply { leftMargin = px(11) })
        pane.put(header, 42)
        pane.put(label(16, muted, intro), -2, 7)
        val cards = stack()
        if (modern) {
            cards.addView(tile(false, R.string.guard_change_port, R.string.guard_network_caption,
                R.string.guard_port_hint), LayoutParams(0, -1, 1f))
            if (wifi) cards.addView(tile(true, R.string.wifi_title, R.string.guard_wifi_caption,
                R.string.guard_wifi_hint), LayoutParams(0, -1, 1f).apply { leftMargin = px(14) })
        } else {
            // Legacy Lite can still choose HOME; never imply that it can run local ADB.
            cards.addView(link(R.string.local_manual_title, R.drawable.ph_sliders_horizontal,
                R.string.local_manual_footer_legacy, tiles, manual), LayoutParams(-1, px(58)))
            cards.setBackgroundDrawable(HaloSettingsMaterial.group(px(24).toFloat(), unit))
        }
        pane.addView(cards, LayoutParams(-1, 0, 1f).apply { topMargin = px(16); bottomMargin = px(14) })
        val options = HaloSettingsMaterial.OptionColumn(context, unit)
        if (modern) options.put(link(R.string.local_permissions_developer, R.drawable.ph_gear_six,
            R.string.guard_debug_hint) { protectedAction(R.string.local_permissions_developer) }, 47)
        else options.put(link(R.string.guard_guide_fallback_title, R.drawable.ph_info,
            R.string.local_setup_guide) { GuardSetupHelp.showGuide(context) }, 47)
        options.put(link(R.string.local_notice_title, R.drawable.ph_info, R.string.local_notice_title) {
            GuardSetupHelp.showNotice(context)
        }, 47)
        pane.put(options, -2)
        val tip = stack().apply { setBackgroundDrawable(plate(HaloSettingsMaterial.noticePlate, 22)) }
        tip.addView(glyph(R.drawable.ph_info, blue, 19), LayoutParams(px(21), -1).apply { leftMargin = px(15) })
        tip.addView(hint, LayoutParams(0, -1, 1f).apply { leftMargin = px(9); rightMargin = px(13) })
        pane.put(tip, 49, 14)
        preferred = (tiles + links + rail).firstOrNull { it.tag == initial }
            ?: if (initial == 0) tiles.first() else rail.first()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // A sheet inserted into an already focused window may not get a focus event.
        readStatus()
        post { if (windowToken != null) preferred.requestFocusFromTouch() }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) readStatus() else resetPress()
    }

    private fun readStatus() {
        val supported = BuildConfig.HALO_EDITION != "lite" || Build.VERSION.SDK_INT >= 21
        val connected = supported && LocalSetupServices.guardConnected()
        shield.setColorFilter(if (connected) 0xff00866a.toInt() else muted)
        val label = if (supported) GuardSetupHelp.guardLabel(connected,
            if (connected) true else LocalSetupServices.guardEnabled(context)) else R.string.halo_setup_unsupported
        state.text = context.getString(R.string.halo_setup_named_status,
            context.getString(R.string.guard_title_status), context.getString(label))
        if (Build.VERSION.SDK_INT >= 30) {
            componentReady = PairingPackage.trusted(context)
            if (tiles.last().isFocused) hint.setText(if (componentReady) R.string.guard_wifi_hint else R.string.guard_component_hint)
        }
        if (modern) {
            val value = context.getSharedPreferences("local_adb_port", Context.MODE_PRIVATE).getInt("port", 5555)
            portScreen.port = if (value in 1..65535) ":" + value else context.getString(R.string.local_port_auto)
            tiles.first().contentDescription = context.getString(R.string.guard_change_port) + " " + portScreen.port
        }
    }

    private var pressedTarget: View? = null
    private var pressedKey = KeyEvent.KEYCODE_UNKNOWN
    private fun resetPress() {
        pressedTarget?.isPressed = false
        pressedTarget = null
        pressedKey = KeyEvent.KEYCODE_UNKNOWN
    }

    override fun onDetachedFromWindow() {
        resetPress()
        super.onDetachedFromWindow()
    }

    // Prevent TV focus search from jumping diagonally between the second card and the rail.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
            code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                resetPress()
                pressedTarget = findFocus()
                pressedKey = code
                pressedTarget?.isPressed = true
            } else if (event.action == KeyEvent.ACTION_UP) {
                val target = pressedTarget
                val fire = !event.isCanceled && pressedKey == code && target?.isFocused == true
                resetPress()
                if (fire) target?.performClick()
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) resetPress()
        if (code !in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) return super.dispatchKeyEvent(event)
        if (event.action != KeyEvent.ACTION_DOWN) return true
        val v = findFocus()
        val group = when (v) {
            in rail -> rail
            in tiles -> tiles
            in links -> links
            else -> listOf(back)
        }
        val i = group.indexOf(v)
        val next = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> when {
                group === rail -> v
                group === tiles && i > 0 -> tiles[i - 1]
                else -> rail[1]
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> when {
                group === rail && i == 1 -> tiles[column]
                group === rail -> {
                    if (event.repeatCount == 0) v?.performClick()
                    null
                }
                group === tiles -> tiles.getOrNull(i + 1)
                else -> null
            }
            KeyEvent.KEYCODE_DPAD_UP -> when (group) {
                tiles -> back
                links -> links.getOrNull(i - 1) ?: tiles[column]
                else -> group.getOrNull(i - 1)
            }
            else -> when (group) {
                tiles -> links.first()
                links, rail -> group.getOrNull(i + 1)
                else -> tiles[column]
            }
        }
        next?.requestFocusFromTouch()
        return true
    }

    companion object {
        /** Host calls only after its normal parental gate. */
        fun launch(context: Context, id: Int) {
            if (id != R.string.local_permissions_developer) {
                context.startActivity(LocalPermissionActivity.intent(context, id))
                return
            }
            for (action in listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, Settings.ACTION_SETTINGS)) {
                val target = GuardSetupHelp.verifiedSettingsActivity(context, Intent(action)) ?: continue
                if (runCatching { context.startActivity(target) }.isSuccess) return
            }
            Toast.makeText(context, R.string.local_permissions_no_page, Toast.LENGTH_LONG).show()
        }
    }
}

/** Drawn once per invalidation, without bitmap assets or a running animation. */
@android.annotation.SuppressLint("ViewConstructor")
private class GuardDisplay(context: Context, private val wifi: Boolean) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val curve = Path().apply {
        moveTo(5f, 62f)
        cubicTo(54f, 79f, 99f, 16f, 175f, 31f)
        lineTo(175f, 93f)
        lineTo(5f, 93f)
        close()
    }
    private val screen = LinearGradient(0f, 10f, 168f, 82f,
        if (wifi) 0xff372876.toInt() else 0xff0b2c5b.toInt(),
        if (wifi) 0xff885ce0.toInt() else 0xff348ce5.toInt(), Shader.TileMode.CLAMP)
    private val font = interTypeface(context, 600)
    var port = ":5555"
        set(value) { if (field != value) { field = value; invalidate() } }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width / 180f, height / 110f)
        canvas.save()
        canvas.translate((width - scale * 180f) / 2, (height - scale * 110f) / 2)
        canvas.scale(scale, scale)
        fun box(x: Float, y: Float, w: Float, h: Float, rad: Float, color: Int) {
            r.set(x,y,x+w,y+h)
            paint.color = color
            canvas.drawRoundRect(r, rad, rad, paint)
        }
        box(30f, 87f, 8f, 18f, 4f, 0xff3c4d69.toInt())
        box(142f, 87f, 8f, 18f, 4f, 0xff3c4d69.toInt())
        box(1f, 1f, 178f, 96f, 11f, 0xff354765.toInt())
        paint.shader = screen
        box(5f, 5f, 170f, 88f, 8f, Color.WHITE)
        paint.shader = null
        paint.color = 0x24ffffff
        canvas.drawPath(curve, paint)
        if (wifi) {
            for (i in 0..5) {
                val x = 21f + 22f * i + if (i >= 3) 10f else 0f
                box(x, 33f, 18f, 32f, 5f, Color.WHITE)
                paint.color = 0xff6749bf.toInt()
                canvas.drawCircle(x+9f, 49f, 3.2f, paint)
            }
        } else {
            paint.typeface = font
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 34f
            if (paint.measureText(port) > 148f) paint.textSize *= 148f / paint.measureText(port)
            paint.color = Color.WHITE
            canvas.drawText(port, 90f, 49f - (paint.ascent() + paint.descent()) / 2, paint)
        }
        canvas.restore()
    }
}
