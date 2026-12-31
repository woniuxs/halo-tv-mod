package app.orchard.tv.lite

import android.content.Context
import android.graphics.Canvas
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint

/** Readable paragraphs participate in D-pad scrolling without adding a second menu. */
internal class ReadingCard(context: Context, private val body: String, padding: Float = 14f) : Control(context) {
    override val focusScale = 1f
    private val text = TextPaint(Ui.text(13f, 400)).apply { color = 0xFF101A31.toInt() }
    private var layout: StaticLayout? = null
    private var lineWidth = 0
    private val pad = Ui.pxi(padding)

    fun fitFont(size: Float) {
        val pixels = Ui.px(size)
        if (text.textSize == pixels) return
        text.textSize = pixels
        layout = null
        lineWidth = 0
        forceLayout()
        invalidate()
    }

    @Suppress("DEPRECATION")
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val contentWidth = (width - pad * 2).coerceAtLeast(1)
        if (contentWidth != lineWidth) {
            lineWidth = contentWidth
            layout = StaticLayout(emphasizeHan(body), text, contentWidth, Layout.Alignment.ALIGN_NORMAL, 1.15f, Ui.px(2f), false)
        }
        setMeasuredDimension(width, (layout?.height ?: 0) + pad * 2)
    }

    override fun onDraw(canvas: Canvas) {
        text.color = if (focusedLook) Ui.WHITE else 0xFF101A31.toInt()
        tint.draw(canvas, Shapes.mask(width, height, Ui.px(18f)), 0f, 0f,
            if (focusedLook) HaloSettingsMaterial.focus else 0xB9EEF3FD.toInt())
        canvas.save(); canvas.translate(pad.toFloat(), pad.toFloat()); layout?.draw(canvas); canvas.restore()
    }
}
