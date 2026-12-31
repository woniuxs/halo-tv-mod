package app.orchard.tv.system

import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** One static, non-focusable label in the existing activity window. Never opens a TV panel. */
internal object TileNameHint {
    const val DELAY = 1150L
    const val HOLD = 3200L

    fun show(host: View, label: String, center: Float, top: Float, bottom: Float, size: Float): View? {
        if (!host.isShown || !host.hasWindowFocus() || label.isBlank()) return null
        val root = host.rootView.findViewById<View>(android.R.id.content) as? FrameLayout ?: return null
        if (root.width <= 0 || root.height <= 0) return null
        val offset = IntArray(2)
        root.getLocationInWindow(offset)
        val pad = size.roundToInt().coerceAtLeast(1)
        val text = TextView(host.context).apply {
            isFocusable = false
            isClickable = false
            gravity = Gravity.CENTER
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
            setTextColor(android.graphics.Color.WHITE)
            setPadding(pad, pad / 2, pad, pad / 2)
            @Suppress("DEPRECATION")
            setBackgroundDrawable(GradientDrawable().apply {
                cornerRadius = size
                setColor(0xed192436.toInt())
            })
            text = label.take(240)
        }
        text.measure(View.MeasureSpec.makeMeasureSpec(root.width * 3 / 5, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(root.height / 3, View.MeasureSpec.AT_MOST))
        val w = text.measuredWidth
        val h = text.measuredHeight
        if (w + 2 * pad > root.width || h + 2 * pad > root.height) return null
        val above = top.roundToInt() - offset[1] - h - pad
        val y = if (above >= pad) above else bottom.roundToInt() - offset[1] + pad
        if (y + h > root.height - pad) return null
        @Suppress("RtlHardcoded")
        root.addView(text, FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = (center.roundToInt() - offset[0] - w / 2).coerceIn(pad, root.width - w - pad)
            topMargin = y
        })
        return text
    }

    fun hide(hint: View?) {
        if (hint != null) (hint.parent as? FrameLayout)?.removeView(hint)
    }
}
