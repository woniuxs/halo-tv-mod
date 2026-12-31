package app.orchard.tv.settings

import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.orchard.tv.ui.components.TvSheet
import android.content.Context
import app.orchard.tv.R

/** Only IDs from the most recent local hardware probe can be selected. No saved launch intents. */
internal object PortDialogs {
    fun choose(
        context: Context, names: Map<String, String>, pinned: Set<String>, from: String?,
        fallback: () -> Unit, apply: (Set<String>, String?) -> Unit
    ) {
        val missing = if (from == null) pinned - names.keys else emptySet()
        val keys = names.keys.filter { from == null || it == from || it !in pinned } + missing
        val sheet = TvSheet(context)
        if (keys.isEmpty()) {
            // No pinnable source. Let the user decide whether to open the native selector.
            sheet.choices(context.getString(R.string.v5_pin), listOf(
                context.getString(R.string.cc_inputs) to fallback,
                context.getString(android.R.string.cancel) to { Unit }
            ), context.getString(R.string.halo_no_pinnable_sources))
            return
        }
        fun label(key: String) = names[key] ?: context.getString(R.string.v5_missing, key.takeLast(18))
        val selected = pinned.toMutableSet()
        val title = if (from == null) R.string.v5_pin else R.string.v5_port
        sheet.append(sheet.text(context.getText(title), 22, sheet.ink, true))
        val list = sheet.stack()
        fun TextView.mark(key: String) {
            isSelected = key in selected
            // Reserve the same leading em when toggling. No checkmark glyph is required.
            text = if (isSelected) ControlSymbols.inline(resources, R.drawable.ph_check, "✓  " + label(key))
                else "\u2003  " + label(key)
            contentDescription = label(key)
        }
        val entries = keys.map { key ->
            sheet.button(label(key)) {
                if (from != null) {
                    sheet.dialog.dismiss()
                    if (key != from) apply((pinned - from) + key, from)
                } else {
                    if (!selected.add(key)) selected.remove(key)
                    list.findViewWithTag<TextView>(key)?.mark(key)
                }
            }.apply {
                tag = key
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(sheet.px(18), sheet.px(4), sheet.px(18), sheet.px(4))
                mark(key)
                list.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = sheet.px(6) })
            }
        }
        val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(list); isFocusable = false }
        sheet.panel.addView(scroll, LinearLayout.LayoutParams(-1, sheet.px(minOf(260, 52 * keys.size))).apply {
            topMargin = sheet.px(10)
        })
        if (missing.isNotEmpty() && (names.keys - pinned).isNotEmpty()) {
            sheet.append(sheet.button(context.getText(R.string.v5_port)) {
                sheet.dialog.dismiss()
                TvSheet(context).choices(context.getString(R.string.v5_port), missing.map { id ->
                    label(id) to { choose(context, names, pinned, id, fallback, apply) }
                })
            }, 10)
        } else if (names.isEmpty()) {
            sheet.append(sheet.button(context.getText(R.string.cc_inputs)) { sheet.dialog.dismiss(); fallback() }, 10)
        }
        val buttons = sheet.stack(true)
        buttons.addView(sheet.button(context.getText(android.R.string.cancel)) { sheet.dialog.cancel() },
            LinearLayout.LayoutParams(0, -2, 1f))
        if (from == null) buttons.addView(sheet.button(context.getText(R.string.v5_done)) {
            sheet.dialog.dismiss()
            if (selected != pinned) apply(selected.toSet(), null)
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = sheet.px(10) })
        sheet.append(buttons, 14)
        sheet.present(520, entries[keys.indexOf(from).coerceAtLeast(0)])
    }

    fun confirm(context: Context, label: String, replacing: Boolean, commit: () -> Unit) {
        if (!replacing) return commit()
        TilePrompt.Replace.show(context, label, commit)
    }
}
