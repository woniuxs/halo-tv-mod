package app.orchard.tv.settings

import app.orchard.tv.ui.components.HaloSettingsMaterial
import app.orchard.tv.ui.components.TvSheet

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.KeyEvent
import android.widget.LinearLayout
import android.widget.TextView
import app.orchard.tv.R
import kotlin.math.roundToInt

/** Short-lived editor shared by the Compose and Android 4.x launchers. It only changes placement. */
internal class ControlEditor(
    context: Context, private val volume: Boolean, private val brightness: Boolean,
    private val onInteraction: () -> Unit,
    private val lite: Boolean = false,
    private val applyLayout: (ControlLayout) -> Unit,
) : Dialog(context, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen) {
    private var draft = ControlLayout.load(context)
    private val scale = context.resources.displayMetrics.let { minOf(it.widthPixels / 960f, it.heightPixels / 540f) }
    private fun px(dp: Int) = (dp * scale).roundToInt()
    private fun shape(color: Int, radius: Int, edge: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = px(radius).toFloat()
        if (edge != 0) setStroke(px(1).coerceAtLeast(1), edge)
    }
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tools = column()
    private val menu = column()
    private val items = mutableMapOf<ControlItem, TextView>()
    private var selected = ControlItem.Change
    private var tab = 1
    private var rebuilding = false
    private val pale = HaloSettingsMaterial.muted
    private fun title(id: Int) = context.getString(id)
    private fun current(slot: ControlItem) = title(draft.replacements[slot]?.label ?: slot.title)
    private fun symbol(slot: ControlItem) = draft.replacements[slot]?.icon ?: slot.icon
    private fun textView(label: String, size: Int = 14) = TextView(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
        setTextColor(0xff101a31.toInt())
        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        gravity = Gravity.CENTER_VERTICAL
        setSingleLine(true)
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
    }
    private fun LinearLayout.line(h: Int = 38, gap: Int = 6) = LinearLayout(context).also {
        it.gravity = Gravity.CENTER_VERTICAL
        addView(it, LinearLayout.LayoutParams(-1, px(h)).apply { topMargin = px(gap) })
    }
    private fun LinearLayout.cell(view: View, weight: Float = 1f) {
        addView(view, LinearLayout.LayoutParams(0, -1, weight).apply { if (childCount > 0) leftMargin = px(6) })
    }
    private fun LinearLayout.label(text: String, size: Int, weight: Float = 1f, color: Int = 0xff101a31.toInt()) =
        textView(text, size).also { it.setTextColor(color); cell(it, weight) }

    @Suppress("DEPRECATION")
    private fun LinearLayout.button(
        text: String, icon: Int = 0, slot: ControlItem? = null, marked: Boolean = false,
        round: Boolean = false, small: Boolean = false, identity: Any? = null, action: () -> Unit,
    ): TextView {
        val fixed = slot?.fixed == true
        val hidden = slot != null && slot in draft.hidden
        val button = textView(text, when { round -> 11; small -> 12; else -> 14 })
        button.tag = identity
        if (hidden) button.text = ControlSymbols.inline(context.resources, R.drawable.ph_plus, "＋ $text")
        fun image(id: Int, d: Int) = ControlSymbols.drawable(context.resources, id, px(d)).apply { setBounds(0, 0, px(d), px(d)) }
        val glyph = if (icon == 0) null else image(icon, if (round) 20 else 16)
        val lock = if (fixed) image(R.drawable.ph_lock_simple, 11) else null
        fun paint(focus: Boolean) {
            val active = marked || selected == slot
            val ink = when { focus -> Color.WHITE; fixed || hidden -> pale; else -> 0xff101a31.toInt() }
            val fill = when {
                focus -> HaloSettingsMaterial.focus
                active -> 0xffd4e7ff.toInt()
                fixed -> 0xc9ffffff.toInt()
                hidden -> 0x08152332
                else -> Color.WHITE
            }
            val edge = if (focus || active) 0 else 0x29ffffff
            if (round) {
                button.setTextColor(if (focus) HaloSettingsMaterial.focus else ink)
                // TextView scrolls its canvas to keep the bottom caption visible.
                // Draw the circle in view coordinates so the caption never clips it.
                button.setBackgroundDrawable(object : android.graphics.drawable.Drawable() {
                    val circle = shape(fill, 26, edge)
                    override fun draw(canvas: android.graphics.Canvas) {
                        val diameter = minOf(bounds.width(), bounds.height() - px(18), px(48))
                        if (diameter <= 0) return
                        val x = bounds.centerX() - diameter / 2
                        circle.setBounds(x, bounds.top, x + diameter, bounds.top + diameter)
                        circle.draw(canvas)
                        val d = minOf(px(21), diameter)
                        val l = bounds.centerX() - d / 2
                        val t = bounds.top + (diameter - d) / 2
                        glyph?.setBounds(l, t, l + d, t + d)
                        glyph?.draw(canvas)
                    }
                    override fun setAlpha(alpha: Int) { circle.alpha = alpha; glyph?.alpha = alpha }
                    override fun setColorFilter(filter: android.graphics.ColorFilter?) { circle.colorFilter = filter }
                    @Deprecated("Deprecated in Android")
                    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
                })
            } else {
                button.setTextColor(ink)
                val radius = HaloSettingsMaterial.rowRadius * scale
                button.setBackgroundDrawable(if (focus) HaloSettingsMaterial.selection(radius)
                    else shape(fill, HaloSettingsMaterial.rowRadius.toInt(), edge))
            }
            glyph?.setColorFilter(ink, android.graphics.PorterDuff.Mode.SRC_IN)
            lock?.setColorFilter(if (focus) ink else pale, android.graphics.PorterDuff.Mode.SRC_IN)
        }
        button.apply {
            gravity = if (round || glyph == null) Gravity.CENTER else Gravity.CENTER_VERTICAL
            if (round) {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                setPadding(0, 0, 0, px(1))
            } else {
                val pad = px(if (glyph == null) 3 else if (small && slot == null) 6 else 10)
                setPadding(pad, 0, pad, 0)
                setCompoundDrawables(glyph, null, lock, null)
                compoundDrawablePadding = px(if (small && slot == null) 4 else 6)
                if (small && slot == null && glyph != null) {
                    addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
                        val content = paint.measureText(text.toString()).toInt() + glyph.bounds.width() + compoundDrawablePadding
                        val inset = maxOf(pad, (r - l - content) / 2)
                        if (paddingLeft != inset) setPadding(inset, 0, pad, 0)
                    }
                }
            }
            if (!fixed) {
                isFocusable = true
                setOnClickListener { action() }
                if (slot != null) {
                    items[slot] = this
                }
            }
            onFocusChangeListener = View.OnFocusChangeListener { _, gained ->
                paint(gained)
                if (!rebuilding && slot != null && gained && selected != slot) {
                    val previous = selected
                    selected = slot
                    items[previous]?.onFocusChangeListener?.onFocusChange(items[previous], false)
                    drawTools()
                }
            }
        }
        paint(false)
        cell(button)
        return button
    }

    private fun drawMenu() {
        items.clear()
        menu.removeAllViews()
        menu.line(50, 0).label(title(R.string.v5_edit), 24)
        fun row(slots: List<ControlItem>, round: Boolean = false) {
            if (slots.isEmpty()) return
            val line = menu.line(if (round) 67 else 43, 8)
            for (slot in slots) {
                val text = if (round) draft.replacements[slot]?.let { title(it.shortLabel) } ?: current(slot) else current(slot)
                line.button(text, symbol(slot), slot, round = round, small = true) {
                    selected = slot
                    drawTools(true)
                }
            }
        }
        fun slots(group: Int) = draft.order.filter { it.group == group && draft.available(it, volume, brightness) }
        row(slots(0))
        row(slots(1))
        row(slots(2), true)
        row(slots(3))
        slots(4).chunked(2).forEach { row(it) }
        menu.line(28, 9).label(title(R.string.cx_lock_notice), 12, color = pale)
    }

    // Android may move focus to the first remaining button while removing a focused row.
    // Defer selection callbacks until both columns are attached to the same draft.
    private fun refresh() {
        // Keep the action identity across insertions. A removed tool falls back to
        // the nearest available control in this pane, never a hidden or static view.
        val previous = tools.findFocus()
        val line = previous?.parent as? LinearLayout
        val row = if (line != null) tools.indexOfChild(line) else -1
        val column = line?.indexOfChild(previous) ?: -1
        rebuilding = true
        try {
            drawMenu()
            if (items[selected] == null) selected = ControlItem.Change
            populateTools(false, false)
            val exact = previous?.tag?.let { tools.findViewWithTag<View>(it) }
            if (exact?.isFocusable == true && exact.requestFocus()) return
            if (row >= 0) {
                val rows = (0 until tools.childCount).sortedBy { kotlin.math.abs(it - row) }
                for (i in rows) {
                    val group = tools.getChildAt(i) as? LinearLayout ?: continue
                    val columns = (0 until group.childCount).sortedBy { kotlin.math.abs(it - column) }
                    if (columns.any { j ->
                            val view = group.getChildAt(j)
                            view.isFocusable && view.isEnabled && view.visibility == View.VISIBLE && view.requestFocus()
                        }) return
                }
            }
            items[selected]?.requestFocus()
        } finally { rebuilding = false }
    }

    private fun drawTools(request: Boolean = false, focusTab: Boolean = false) {
        if (rebuilding) return
        rebuilding = true
        try { populateTools(request, focusTab) } finally { rebuilding = false }
    }

    private fun populateTools(request: Boolean, focusTab: Boolean) {
        tools.removeAllViews()
        val slot = selected
        val head = tools.line(36, 1)
        head.cell(View(context), 1.9f)
        head.button(title(R.string.v5_reset), R.drawable.ph_arrow_counter_clockwise, small = true, identity = R.string.v5_reset) {
            TvSheet(context).ask(title(R.string.v5_reset), title(R.string.sheet_restore),
                title(R.string.v5_reset), R.drawable.ph_arrow_counter_clockwise) {
                draft = ControlLayout.default
                tab = 1
                refresh()
            }
        }
        head.button(title(R.string.v5_cancel), small = true) { cancel() }
        head.button(title(R.string.v5_done), R.drawable.ph_check, small = true) { draft.save(context); dismiss(); applyLayout(draft) }
        tools.line(20, 17).label(title(R.string.ce_current), 12, color = pale)
        val current = tools.line(36, 0).label(current(slot), 22)
        @Suppress("DEPRECATION")
        val drawable = ControlSymbols.drawable(context.resources, symbol(slot), px(22))
        drawable.setBounds(0, 0, px(22), px(22))
        @Suppress("DEPRECATION")
        drawable.setColorFilter(HaloSettingsMaterial.focus, android.graphics.PorterDuff.Mode.SRC_IN)
        current.setCompoundDrawables(drawable, null, null, null)
        current.compoundDrawablePadding = px(10)
        val actions = tools.line(34, 7)
        val toggle = actions.button(title(if (slot in draft.hidden) R.string.v5_show else R.string.v5_hide), if (slot in draft.hidden) 0 else R.drawable.ph_eye_slash, small = true, identity = R.string.v5_hide) {
            draft = draft.toggle(slot)
            refresh()
        }
        for ((step, label) in listOf(-1 to R.string.v5_before, 1 to R.string.v5_after)) {
            val changed = draft.move(slot, step)
            if (changed != draft && changed.order.filter { it != slot && draft.available(it, volume, brightness) }
                    .count { it.group == slot.group && !it.fixed && it !in draft.hidden } > 0) {
                actions.button(title(label), if (step < 0) R.drawable.ph_caret_left else R.drawable.ph_caret_right, small = true, identity = label) { draft = changed; refresh() }
            }
        }
        if (slot in draft.replacements) actions.button(title(R.string.ce_restore), small = true, identity = R.string.ce_restore) {
            draft = draft.replace(slot, null)
            refresh()
        }
        tools.addView(View(context).apply { setBackgroundColor(HaloSettingsMaterial.divider) },
            LinearLayout.LayoutParams(-1, 1).apply { topMargin = px(14) })
        val catalog = ControlTarget.entries.filter { !lite || it.liteCategory >= 0 }
        val section = tools.line(25, 8)
        section.label(title(R.string.ce_change), 16)
        section.label(context.getString(R.string.cx_count, catalog.size), 12, color = pale).gravity = Gravity.END or Gravity.CENTER_VERTICAL
        val tabs = tools.line(32, 5)
        val choices = listOf(R.string.cx_group_0, R.string.cx_group_1, R.string.cx_group_2, R.string.cx_group_3,
            R.string.cx_group_4, R.string.cx_group_5, R.string.cx_group_6)
        val tabButtons = choices.mapIndexed { i, label ->
            tabs.button(title(label), marked = tab == i, small = true) { tab = i; drawTools(true, true) }
        }
        val candidates = catalog.filter { it.group == tab && draft.replacements.none { entry ->
            entry.key != slot && entry.value == it
        } }
        val note = textView(title(R.string.ce_hint), 12).apply {
            setSingleLine(false)
            maxLines = 2
            setTextColor(pale)
        }
        repeat(4) { line ->
            val row = tools.line(39, 6)
            repeat(2) { col ->
                val target = candidates.getOrNull(line * 2 + col)
                if (target == null) row.cell(View(context)) else {
                    val option = row.button(title(target.label), target.icon, marked = draft.replacements[slot] == target, identity = target) {
                        draft = draft.replace(slot, target)
                        refresh()
                    }
                    val paint = option.onFocusChangeListener
                    option.onFocusChangeListener = View.OnFocusChangeListener { v, focused ->
                        paint?.onFocusChange(v, focused)
                        note.text = title(if (focused) target.hint else R.string.ce_hint)
                    }
                }
            }
        }
        tools.line(38, 6).cell(note)
        if (request) (if (focusTab) tabButtons[tab] else toggle).requestFocus()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        onInteraction()
        // A long caption or a missing slider must not send vertical navigation across the divider.
        val key = event.keyCode
        if (event.action == KeyEvent.ACTION_DOWN && key in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) {
            val control = currentFocus
            val row = control?.parent as? LinearLayout
            val side = row?.parent as? LinearLayout
            if (control != null && row != null && side != null && (side === tools || side === menu)) {
                val left = key == KeyEvent.KEYCODE_DPAD_LEFT
                if (left || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    val next = row.getChildAt(row.indexOfChild(control) + if (left) -1 else 1)
                    if (next?.isFocusable == true) next.requestFocus()
                    else if (side === tools && left) items[selected]?.requestFocus()
                    else if (side === menu && !left) drawTools(true)
                } else {
                    val step = if (key == KeyEvent.KEYCODE_DPAD_UP) -1 else 1
                    val x = control.left + control.width / 2
                    var at = side.indexOfChild(row) + step
                    while (at in 0 until side.childCount) {
                        val line = side.getChildAt(at) as? LinearLayout
                        if (line != null) {
                            val target = (0 until line.childCount).map { line.getChildAt(it) }
                                .filter { it.isFocusable }.minByOrNull { kotlin.math.abs(it.left + it.width / 2 - x) }
                            if (target != null) {
                                target.requestFocus()
                                break
                            }
                        }
                        at += step
                    }
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.action == android.view.MotionEvent.ACTION_DOWN) onInteraction()
        return super.dispatchTouchEvent(event)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (tools.hasFocus()) items[selected]?.requestFocus() else super.onBackPressed()
    }

    @Suppress("DEPRECATION")
    override fun onCreate(state: android.os.Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(context).apply {
            setBackgroundDrawable(HaloSettingsMaterial.background())
            gravity = Gravity.CENTER
        }
        menu.setBackgroundDrawable(HaloSettingsMaterial.group(HaloSettingsMaterial.panelRadius * scale, scale))
        menu.setPadding(px(18), px(6), px(18), px(8))
        root.addView(menu, LinearLayout.LayoutParams(px(358), px(494)))
        root.addView(android.widget.Space(context), LinearLayout.LayoutParams(px(29), 1))
        root.addView(tools, LinearLayout.LayoutParams(px(469), px(490)))
        setContentView(root)
        window?.setLayout(-1, -1)
        refresh()
    }
}
