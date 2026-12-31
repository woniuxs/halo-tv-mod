package app.orchard.tv.ui.components

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.os.Build
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import app.orchard.tv.R
import app.orchard.tv.apps.FOLDER_NAME_MAX
import app.orchard.tv.system.Sounds
import app.orchard.tv.ui.theme.emphasizeHan
import app.orchard.tv.ui.theme.interTypeface
import app.orchard.tv.wallpaper.HOME_GREETING_LIMIT
import kotlin.math.roundToInt

internal fun editHomeGreeting(context: Context, greeting: String, save: (String) -> Unit) =
    editSingleLine(context, R.string.profile_greeting, R.string.profile_greeting_hint, greeting, HOME_GREETING_LIMIT, save = save)

internal fun editFolderName(context: Context, name: String, save: (String) -> Unit) =
    editSingleLine(context, R.string.menu_rename_folder, R.string.menu_custom_folder_name, name, FOLDER_NAME_MAX, selectAll = true) {
        it.trim().takeIf(String::isNotEmpty)?.let(save)
    }

/** One D-pad keyboard. The native field remains editable with the TV's own IME and hardware keys. */
@Suppress("DEPRECATION") // Shared with Lite on Android 4.0.
internal fun editSingleLine(
    context: Context, title: Int, hintLabel: Int, value: String,
    maxLength: Int? = null, selectAll: Boolean = false, save: (String) -> Unit,
) {
    val dialog = Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen)
    val metrics = context.resources.displayMetrics
    val unit = minOf(metrics.widthPixels / 960f, metrics.heightPixels / 540f)
    fun px(dp: Int) = (dp * unit).roundToInt()
    val font = interTypeface(context, 600)
    val ink = 0xFF101A31.toInt()
    fun surface(radius: Int, vararg colors: Int) =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply { cornerRadius = px(radius).toFloat() }
    fun row(vertical: Boolean = false) = LinearLayout(context).apply {
        orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }
    fun label(textValue: CharSequence, size: Int) = TextView(context).apply {
        typeface = font
        text = emphasizeHan(textValue)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * size)
        setTextColor(ink)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
    }
    fun button(name: CharSequence, size: Int = 15, radius: Int = 17, click: () -> Unit) = label(name, size).apply {
        isFocusable = true
        isSoundEffectsEnabled = false
        if (Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false)
        gravity = Gravity.CENTER
        setOnClickListener { click() }
        val rest = surface(radius, 0xFFFBFDFF.toInt(), 0xFFE4ECFA.toInt())
        val active = HaloSettingsMaterial.selection(px(radius).toFloat())
        setBackgroundDrawable(rest)
        setOnFocusChangeListener { _, on ->
            setBackgroundDrawable(if (on) active else rest)
            setTextColor(if (on) Color.WHITE else ink)
        }
    }
    val field = EditText(context).apply {
        setSingleLine(true)
        typeface = interTypeface(context, 500)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, 17 * unit)
        setTextColor(ink)
        setHintTextColor(0xFF516480.toInt())
        hint = emphasizeHan(context.getText(hintLabel))
        imeOptions = EditorInfo.IME_ACTION_DONE
        if (Build.VERSION.SDK_INT >= 21) showSoftInputOnFocus = false
        if (maxLength != null) filters = arrayOf(InputFilter.LengthFilter(maxLength))
        setText(value)
        setSelection(length())
        setBackgroundDrawable(surface(22, Color.WHITE, 0xFFF5F9FF.toInt()))
        setPadding(px(18), 0, px(18), 0)
        setOnFocusChangeListener { _, on ->
            setBackgroundDrawable(if (on) surface(22, Color.WHITE, Color.WHITE).apply {
                setStroke(px(2), HaloSettingsMaterial.focus)
            } else surface(22, Color.WHITE, 0xFFF5F9FF.toInt()))
        }
    }
    fun keyboard() {
        field.requestFocus()
        if (Build.VERSION.SDK_INT >= 21) field.showSoftInputOnFocus = true
        field.post {
            if (dialog.isShowing && field.isFocused)
                (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                    ?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        }
    }
    field.setOnClickListener { keyboard() }
    fun commit() {
        if (!dialog.isShowing) return
        val result = field.text.toString()
        dialog.dismiss()
        save(result)
    }
    field.setOnEditorActionListener { _, action, _ ->
        if (action == EditorInfo.IME_ACTION_DONE) { commit(); true } else false
    }
    fun insert(s: String) {
        var start = minOf(field.selectionStart, field.selectionEnd).coerceIn(0, field.length())
        val end = maxOf(field.selectionStart, field.selectionEnd).coerceIn(start, field.length())
        if (s.isEmpty() && start == end && start > 0) start = Character.offsetByCodePoints(field.text, start, -1)
        // A soft key owns focus, so EditText does not move the selection for us.
        // The length filter may have accepted only part of the inserted text.
        val suffix = field.length() - end
        field.text.replace(start, end, s)
        field.setSelection((field.length() - suffix).coerceIn(0, field.length()))
    }
    val content = row(true).apply {
        setBackgroundDrawable(HaloSettingsMaterial.background())
    }
    val heading = label("‹  " + context.getString(title), 26)
    heading.setOnClickListener { dialog.dismiss() }
    heading.isFocusable = false
    content.addView(heading, LayoutParams(px(862), px(76)))
    val body = row().apply { setBackgroundDrawable(surface(44, 0xE9F6F8FF.toInt(), 0xCDE4ECFA.toInt())) }
    val left = row(true)
    left.addView(label(context.getText(title), 16), LayoutParams(-1, px(40)))
    left.addView(field, LayoutParams(-1, px(54)))
    left.addView(label(context.getText(hintLabel), 13).apply { setTextColor(0xFF415371.toInt()) }, LayoutParams(-1, px(65)))
    val actions = row()
    actions.addView(button(context.getText(R.string.profile_save), radius = 23) { commit() },
        LayoutParams(0, -1, 1f).apply { rightMargin = px(10) })
    actions.addView(button(context.getText(android.R.string.cancel), radius = 23) { dialog.dismiss() }, LayoutParams(0, -1, 1f))
    left.addView(actions, LayoutParams(-1, px(46)))
    body.addView(left, LayoutParams(px(328), -2).apply { rightMargin = px(42) })
    val keys = row(true)
    val special = intArrayOf(R.string.edit_key_ime, R.string.edit_key_space, R.string.edit_key_erase, R.string.v5_done)
    for (r in 0..4) {
        val line = row()
        for (c in 0..5) {
            val i = r * 6 + c
            val key = if (i < 26) ('A' + i).toString() else context.getString(special[i - 26])
            val b = button(key, if (i < 26) 16 else 12) {
                when (i) {
                    26 -> keyboard()
                    27 -> insert(" ")
                    28 -> insert("")
                    29 -> commit()
                    else -> insert(key)
                }
            }
            line.addView(b, LayoutParams(px(56), px(51)).apply { setMargins(px(4), px(4), px(4), px(4)) })
        }
        keys.addView(line, LayoutParams(-2, -2))
    }
    body.addView(keys, LayoutParams(-2, -2))
    content.addView(body, LayoutParams(px(862), px(372)).apply { bottomMargin = px(32) })
    dialog.setContentView(content)
    dialog.window?.apply {
        setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        setLayout(-1, -1)
    }
    dialog.setOnKeyListener { _, _, event -> Sounds.editorKey(event); false }
    dialog.show()
    (keys.getChildAt(0) as LinearLayout).getChildAt(0).requestFocus()
    if (selectAll) field.selectAll()
}
