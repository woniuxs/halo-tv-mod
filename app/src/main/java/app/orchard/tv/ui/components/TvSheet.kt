package app.orchard.tv.ui.components

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.orchard.tv.R
import app.orchard.tv.settings.ControlSymbols
import app.orchard.tv.settings.TvMotion
import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.ui.theme.interTypeface
import kotlin.math.roundToInt

/** A remote-first sheet reused by the TV window and native activities (including Lite). */
@Suppress("DEPRECATION")
internal class TvSheet(val host: Context) {
    private val screen = host.resources.displayMetrics
    private val unit = minOf(screen.widthPixels / 960f, screen.heightPixels / 540f)
    fun px(n: Int) = (n * unit).roundToInt()
    val ink = HaloSettingsMaterial.ink
    val muted = HaloSettingsMaterial.muted
    val dialog = Dialog(host).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setCanceledOnTouchOutside(false)
        window?.setBackgroundDrawableResource(android.R.color.transparent)
    }
    fun stack(horizontal: Boolean = false) = LinearLayout(host).apply {
        orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity = Gravity.CENTER
    }
    val panel = stack().apply {
        setBackgroundDrawable(HaloSettingsMaterial.panel(unit * HaloSettingsMaterial.panelRadius))
        setPadding(px(28), px(24), px(28), px(24))
    }
    fun text(copy: CharSequence, size: Int = 16, color: Int = ink, bold: Boolean = false) =
        TextView(host).apply {
            text = copy
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
            typeface = interTypeface(host, if (bold) 600 else 400)
            setTextColor(color)
            gravity = Gravity.CENTER
            setLineSpacing(px(2).toFloat(), 1f)
        }
    private fun pill(tint: Int, radius: Int = 26) = GradientDrawable().apply {
        cornerRadius = px(radius).toFloat()
        setColor(tint)
    }
    fun button(copy: CharSequence, danger: Boolean = false, action: () -> Unit): TextView {
        val on = intArrayOf(android.R.attr.state_focused)
        val down = intArrayOf(android.R.attr.state_pressed)
        val active = Color.WHITE
        return text(copy, 15, ink, true).apply {
            minimumHeight = px(46)
            setPadding(px(8), px(4), px(8), px(4))
            filterTouchesWhenObscured = true
            setTextColor(ColorStateList(arrayOf(down, on, intArrayOf()),
                intArrayOf(active, active, if (danger) Color.WHITE else ink)))
            setBackgroundDrawable(StateListDrawable().apply {
                addState(down, HaloSettingsMaterial.selection(px(21).toFloat()))
                addState(on, HaloSettingsMaterial.selection(px(21).toFloat()))
                addState(intArrayOf(), pill(if (danger) 0xffc63044.toInt() else Color.WHITE))
            })
            isFocusable = true
            if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false)
            setOnClickListener { if (dialog.isShowing) action() }
        }
    }
    fun append(view: View, gap: Int = 0) {
        panel.addView(view, LinearLayout.LayoutParams(-1,-2).apply { topMargin = px(gap) })
    }
    fun copy(body: String, width: Int, height: Int, left: Boolean = false): TextView {
        val label = text(body, 15, muted).apply { if (left) gravity = Gravity.START }
        label.measure(View.MeasureSpec.makeMeasureSpec(px(width-56), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        val scroll = ScrollView(host).apply { isVerticalScrollBarEnabled = false;
            addView(label)
            isFocusable = label.measuredHeight > px(height)

        }
        panel.addView(scroll, LinearLayout.LayoutParams(-1, minOf(label.measuredHeight, px(height))).apply {
            topMargin = px(15)
        })
        return label
    }
    fun present(width: Int, initial: View) {
        dialog.setContentView(panel)
        dialog.show()
        dialog.window?.setLayout(px(width), -2)
        if (android.os.Build.VERSION.SDK_INT >= 26 && !ResourceBudget.current.staticGlass(panel.isHardwareAccelerated)) {
            panel.scaleX = .964f
            panel.scaleY = .964f
            panel.animate().scaleX(1f).scaleY(1f).setDuration(TvMotion.Light.focus.toLong())
                .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start()
        }
        // Only the default needs focus in touch mode. A tap on another button must act immediately.
        initial.isFocusableInTouchMode = true
        initial.requestFocus()
    }
    fun ask(title: String, body: String, accept: String, icon: Int = R.drawable.ph_shield_check,
            danger: Boolean = false, cancelText: String = host.getString(android.R.string.cancel), onAccept: () -> Unit): Dialog {
        val long = body.length > 105
        val width = if (long) 640 else 510
        val size = if (long) 50 else 68
        val mark = ImageView(host).apply {
            setBackgroundDrawable(pill(0xffdce8fb.toInt(), 18))
            setImageDrawable(ControlSymbols.drawable(resources, icon, px(size / 2)))
            setColorFilter(0xff155bb3.toInt())
            setPadding(px(size / 4), px(size / 4), px(size / 4), px(size / 4))
        }
        panel.addView(mark, LinearLayout.LayoutParams(px(size),px(size)))
        append(text(title, 22, ink, true), 14)
        copy(body, width, if (long) 202 else 140, long)
        val cancel = button(cancelText) { dialog.cancel() }
        val ok = button(accept, danger) { onAccept(); dialog.dismiss() }
        val actions = stack(true)
        actions.addView(cancel, LinearLayout.LayoutParams(0,-2,1f))
        actions.addView(ok, LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin = px(12) })
        append(actions, 24)
        present(width, cancel)
        return dialog
    }
    fun network(wifi: Boolean, cable: Boolean, vpn: Boolean, open: () -> Unit) {
        append(text(host.getString(R.string.cc_network), 22, ink, true).apply { gravity = Gravity.START })
        fun line(name: Int, connected: Boolean) {
            val row = stack(true).apply {
                setBackgroundDrawable(pill(0x23ffffff))
                setPadding(px(18), px(10), px(18), px(10))
            }
            row.addView(text(host.getString(name), 16).apply { gravity = Gravity.START }, LinearLayout.LayoutParams(0,-2,1f))
            row.addView(text(host.getString(if (connected) R.string.input_connected else R.string.net_offline), 14, muted))
            append(row, 10)
        }
        line(R.string.net_wifi, wifi)
        line(R.string.net_ethernet, cable)
        if (vpn) line(R.string.net_vpn, true)
        val openButton = button(host.getString(R.string.sheet_network)) { dialog.dismiss(); open() }
        append(openButton, 12)
        present(492, openButton)
    }

    fun choices(title: String, rows: List<Pair<String, () -> Unit>>, hint: String? = null, initialRow: Int = 0) {
        if (rows.isEmpty()) return
        append(text(title, 19, ink, true).apply { gravity = Gravity.START }, 2)
        val list = HaloSettingsMaterial.OptionColumn(host, unit)
        val entries = rows.map { (caption, action) ->
            button(caption) { dialog.dismiss(); action() }.apply {
                HaloSettingsMaterial.styleOption(this, unit)
                list.addView(this, LinearLayout.LayoutParams(-1, -2))
            }
        }
        val maxList = if (hint.isNullOrBlank()) 353 else 251
        list.measure(View.MeasureSpec.makeMeasureSpec(px(428), View.MeasureSpec.EXACTLY), 0)
        if (list.measuredHeight <= px(maxList)) append(list, 12)
        else panel.addView(ScrollView(host).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(list) },
            LinearLayout.LayoutParams(-1, px(maxList)).apply { topMargin = px(12) })
        if (!hint.isNullOrBlank()) copy(hint, 484, 115, true)
        present(484, entries[initialRow.coerceIn(0, entries.lastIndex)])
    }

    fun legal(credits: Boolean) {
        val name = if (credits) R.string.sheet_credits else R.string.sheet_licence
        val parts = if (credits) listOf(R.string.aerial_source_about, R.string.bing_source_notice, R.string.halo_project_links_body)
            else listOf(R.string.halo_notice_body, R.string.halo_free_notice)
        val summary = parts.joinToString("\n\n") { host.getString(it) }
        val body = article(host.getString(name), if (credits) "Aerial   ·   Inter   ·   Phosphor   ·   NanoHTTPD" else "HaloTV", summary)
        // Read the packaged terms only on demand, never on the navigation thread.
        val files = if (credits) listOf("Aerial-MIT.txt", "Phosphor-MIT.txt", "Inter-OFL.txt", "NanoHTTPD.txt", "Apache-2.0.txt")
            else listOf("LICENSE-HaloTV.md", "LICENSE-SCOPE.md")
        val assets = host.applicationContext.assets
        val weak = java.lang.ref.WeakReference(body)
        Thread({
            val terms = files.mapNotNull { file ->
                try { assets.open("licenses/$file").bufferedReader().use { it.readText() } }
                catch (_: java.io.IOException) { null }
            }.joinToString("\n\n")
            if (terms.isNotBlank()) weak.get()?.post {
                val label = weak.get() ?: return@post
                if (label.windowToken == null) return@post
                val area = label.parent as? ScrollView ?: return@post
                area.layoutParams = area.layoutParams.apply { height = px(250) }
                area.isFocusable = true

                label.text = "$summary\n\n$terms"
            }
        }, "HaloTV-licenses").start()
    }

    fun article(title: String, subtitle: String, content: String): TextView {
        val heading = stack(true)
        heading.addView(ImageView(host).apply { setImageResource(R.mipmap.ic_launcher) },
            LinearLayout.LayoutParams(px(41), px(41)))
        heading.addView(text(title, 24, ink, true).apply { gravity = Gravity.START },
            LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin = px(13) })
        append(heading)
        panel.addView(View(host).apply { setBackgroundColor(0x24436a91) },
            LinearLayout.LayoutParams(-1, px(1).coerceAtLeast(1)).apply { topMargin = px(16) })
        append(text(subtitle, 17, muted, true).apply { gravity = Gravity.START }, 16)
        val body = copy(content, 816, 250, true)
        val back = button(host.getString(android.R.string.ok)) { dialog.dismiss() }
        panel.addView(back, LinearLayout.LayoutParams(px(196),-2).apply {
            gravity = Gravity.END
            topMargin = px(21)
        })
        present(816, back)
        return body
    }
}
