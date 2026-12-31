package app.orchard.tv.lite

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo

/** Width is reserved by Home, so updates to the reading only redraw this pill. */
internal open class StatusMetricView(context: Context, initialReading: String) : View(context) {
    private val paint = TextPaint(Ui.text(9f, 500, color = 0)).apply { textAlign = Paint.Align.CENTER }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.px(1f) }
    private val bounds = RectF()
    private var reading = initialReading

    var ink: Int
        get() = paint.color
        set(value) {
            if (paint.color == value) return
            paint.color = value
            val light = DesktopText.light(value)
            fill.color = if (light) 0x29000000 else 0x2EFFFFFF
            outline.color = if (light) 0x2BFFFFFF else 0x1F000000
            if (light) paint.setShadowLayer(Ui.px(3f), 0f, Ui.px(1f), 0x69000000)
            else paint.clearShadowLayer()
            invalidate()
        }

    init {
        ink = Ui.WHITE
        visibility = INVISIBLE
        if (Build.VERSION.SDK_INT >= 16) importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun updateReading(value: String) {
        if (reading == value) return
        reading = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val edge = outline.strokeWidth / 2f
        bounds.set(edge, edge, width - edge, height - edge)
        val radius = bounds.height() / 2f
        canvas.drawRoundRect(bounds, radius, radius, fill)
        canvas.drawRoundRect(bounds, radius, radius, outline)
        val baseline = (height - paint.ascent() - paint.descent()) / 2f
        val space = (width - Ui.px(10f)).coerceAtLeast(0f)
        val readable = TextUtils.ellipsize(reading, paint, space, TextUtils.TruncateAt.END).toString()
        if (!readable.startsWith('↑')) {
            drawWithHanWeight(canvas, readable, width / 2f, baseline, paint)
            return
        }
        // Keep the measured advance of the original inline markers and the spoken text.
        var x = (width - paint.measureText(readable)) / 2f
        var from = 0
        fun runTo(end: Int) {
            if (end <= from) return
            val part = readable.substring(from, end)
            val advance = paint.measureText(part)
            drawWithHanWeight(canvas, part, x + advance / 2, baseline, paint)
            x += advance
        }
        for ((i, c) in readable.withIndex()) {
            if (c != '↑' && c != '↓') continue
            runTo(i)
            val side = Ui.pxi(9f)
            val advance = paint.measureText(readable, i, i + 1)
            val glyph = if (c == '↑') Glyph.UploadRate else Glyph.DownloadRate
            val image = Glyphs.image(glyph, side, paint.color, resources = resources)
            canvas.drawBitmap(image, x + (advance - side) / 2f, (height - side) / 2f, null)
            x += advance
            from = i + 1
        }
        runTo(readable.length)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.text = reading
    }
}

internal class NetworkSpeedView(context: Context, private val worker: java.util.concurrent.Executor) :
    StatusMetricView(context, context.getString(R.string.halo_network_speed_waiting)) {
    private val waiting = context.getString(R.string.halo_network_speed_waiting)
    @Volatile private var sampler: NetworkSpeedSampler? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick: Runnable = object : Runnable {
        override fun run() {
            val source = sampler ?: return
            // Read on the existing Home worker. Schedule only after completion to avoid a backlog.
            try {
                worker.execute {
                    if (sampler !== source) return@execute
                    val text = source.sample()?.compactLabel() ?: waiting
                    handler.post {
                        if (sampler === source) {
                            updateReading(text)
                            handler.postDelayed(this, 1_000)
                        }
                    }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                // Home was destroyed while a tick was pending.
                setMonitoring(false)
            }
        }
    }

    fun setMonitoring(enabled: Boolean) {
        if (enabled == (sampler != null)) return
        if (enabled) {
            sampler = NetworkSpeedSampler()
            updateReading(waiting)
            visibility = VISIBLE
            tick.run()
        } else {
            sampler = null
            handler.removeCallbacks(tick)
            visibility = INVISIBLE
        }
    }

    override fun onDetachedFromWindow() {
        setMonitoring(false)
        super.onDetachedFromWindow()
    }
}
