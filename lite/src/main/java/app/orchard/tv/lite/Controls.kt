package app.orchard.tv.lite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout

/**
 * One focusable control in a sheet, drawn by hand in the full app's look (ui/home/Overlays.kt,
 * ui/control/ControlCenter.kt, ui/wallpaper/WallpaperSheet.kt): its plate turns near-white with
 * dark content when focused, and it grows a little. OK goes to [click]; left and right to [side]
 * first, which a slider takes.
 */
abstract class Control(context: Context) : View(context) {
    init { isSoundEffectsEnabled = false; isFocusable = false }
    var controlCenterGlass = false
    var settingsMaterial = false
    var dayRail = false
    private var activePaint: android.graphics.drawable.GradientDrawable? = null

    protected fun paintFocus(canvas: Canvas, radius: Float) {
        if (ResourceBudget.current.staticGlass(canvas.isHardwareAccelerated)) {
            bg.color = HaloSettingsMaterial.focus
            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawRoundRect(rect, radius, radius, bg)
            return
        }
        val active = activePaint ?: HaloSettingsMaterial.selection(radius).also { activePaint = it }
        active.setBounds(0, 0, width, height)
        active.draw(canvas)
    }
    var focusedLook = false
        set(v) {
            if (field == v) return
            field = v
            if (!v) onFocusLost()
            (parent as? HaloSettingsMaterial.OptionColumn)?.invalidate()
            invalidate()
            val s = if (v && !settingsMaterial && !controlCenterGlass) focusScale else 1f
            val static = ResourceBudget.current.staticGlass(isHardwareAccelerated)
            if (!static && (settingsMaterial || controlCenterGlass)) {
                animate().cancel()
                if (controlCenterGlass) {
                    animate().translationY(if (v) -Ui.px(1.2f) else 0f)
                        .setDuration(TvMotion.Natural.release.toLong()).start()
                } else if (this !is SettingsPageTab) {
                    translationX = if (v) Ui.px(2f) else 0f
                    if (v) animate().translationX(0f).setDuration(TvMotion.Natural.option.toLong()).start()
                }
            } else if (!static) animate().scaleX(s).scaleY(s).setDuration(TvMotion.Light.focus.toLong()).start()
            else { scaleX = 1f; scaleY = 1f }
        }
    open val focusScale = 1.03f
    var action: () -> Unit = {}
    open fun click() = action()
    open fun side(dir: Int): Boolean = false
    protected open fun onFocusLost() {}

    protected val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    protected val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    protected val rect = RectF()
    /** Plates and borders with continuous corners (Shapes.Tint). */
    protected val tint = Shapes.Tint()

    protected fun settingsPill(canvas: Canvas, radius: Float, chosen: Boolean, standalone: Boolean = false) {
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        if (focusedLook) return paintFocus(canvas, radius)
        bg.color = when {
            standalone -> if (chosen) HaloSettingsMaterial.activeRow else HaloSettingsMaterial.row
            chosen -> HaloSettingsMaterial.navSelected
            else -> HaloSettingsMaterial.chip
        }
        canvas.drawRoundRect(rect, radius, radius, bg)
    }

    private var frostSource: android.graphics.Bitmap? = null
    private var frostPlate: android.graphics.Bitmap? = null
    private val frostBounds = RectF()
    private val glassLocation = IntArray(2)
    private var glassScreenW = 0
    private var glassScreenH = 0

    protected val capsuleRadius: Float
        get() = ControlCenterFrost.capsuleRadius(width.toFloat(), height.toFloat())

    private var lens: ControlCenterFrost.Lens? = null
    protected fun drawIdleLens(canvas: Canvas, h: Int, radius: Float, rimOnly: Boolean = false) {
        val cached = lens
        val flat = ResourceBudget.current.staticGlass(canvas.isHardwareAccelerated)
        val plate = if (cached != null && cached.width == width && cached.height == h && cached.flat == flat) cached
            else ControlCenterFrost.Lens(width, h, Ui.u, flat).also { lens = it }
        if (rimOnly) plate.drawBannerRim(canvas, radius) { r, corner -> Shapes.smoothRect(r, corner) }
        else plate.draw(canvas, radius, focusedLook && !flat)
    }

    protected fun controlGlass(canvas: Canvas, adjusting: Boolean = false, glassHeight: Int = height) {
        if (width <= 0 || glassHeight <= 0) return
        val radius = if (controlCenterGlass && this is MenuRow && width > glassHeight) glassHeight / 2f else ControlCenterFrost.capsuleRadius(width.toFloat(), glassHeight.toFloat())
        if (controlCenterGlass && !adjusting && (!focusedLook || !ResourceBudget.current.staticGlass(canvas.isHardwareAccelerated))) return drawIdleLens(canvas, glassHeight, radius)
        val mask = Shapes.mask(width, glassHeight, radius)
        if (focusedLook) {
            tint.draw(canvas, mask, 0f, 0f, Ui.WHITE)
            if (adjusting) {
                tint.draw(canvas, Shapes.band(width, glassHeight, radius, Ui.px(2f)), 0f, 0f, 0xFF517AE2.toInt())
            }
            return
        }
        val source = Glass.frost
        if (source == null) {
            frostPlate = null
            frostSource = null
            tint.draw(canvas, mask, 0f, 0f, 0xBB364452.toInt())
            canvas.drawBitmap(Shapes.glassEdge(width, glassHeight, radius, Ui.px(1f)), 0f, 0f, bitmapPaint)
        } else {
            getLocationInWindow(glassLocation)
            val x = glassLocation[0].toFloat()
            val y = glassLocation[1].toFloat()
            rect.set(x, y, x + width, y + glassHeight)
            if (source !== frostSource || rect != frostBounds || glassScreenW != Ui.screenW || glassScreenH != Ui.screenH) {
                frostSource = source
                frostBounds.set(rect)
                glassScreenW = Ui.screenW
                glassScreenH = Ui.screenH
                frostPlate = Shapes.glass(source, glassScreenW, glassScreenH, rect, radius, Ui.px(1f), Glass.PANEL_TINT)
            }
            frostPlate?.let { canvas.drawBitmap(it, 0f, 0f, bitmapPaint) }
            tint.draw(canvas, mask, 0f, 0f, 0x28FFFFFF)
        }
    }

    protected fun baseline(p: Paint, centerY: Float) = centerY - (p.descent() + p.ascent()) / 2
    protected fun fit(text: String, p: TextPaint, room: Float) = TextUtils.ellipsize(text, p, room, TextUtils.TruncateAt.END).toString()
}

/** Overlays.MenuRow: a glyph, a label, maybe a value on the right; 44 high, corners 12. */
class MenuRow(
    context: Context,
    private val glyph: Glyph?,
    var text: String,
    var trailing: String? = null,
    private val destructive: Boolean = false,
    private val plate: Boolean = false,
    labelSize: Float = 14f,
    private val rowHeight: Float = 44f,
    private val chevron: Boolean = false,
    private val subtitle: String? = null,
    private val wrapSubtitle: Boolean = false,
    private val centeredTitle: Boolean = false,
) : Control(context) {
    var category = false
    var verticalLink = false
    var prominent = false
    var updateBadge = false
    private val label = TextPaint(Ui.text(labelSize, 500))
    private val value = TextPaint(Ui.text(13f, 500))
    private val subtitlePaint = if (wrapSubtitle) TextPaint(Ui.text(14f, 400)) else null
    private var subtitleLayout: StaticLayout? = null
    private val avatarCircle = if (subtitle != null || glyph == null) AvatarCircle() else null
    var avatar: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            if (value == null) avatarCircle?.clear()
            invalidate()
        }
    var iconSize = 18f
    var selectedLook = false
        set(value) { field = value; invalidate() }

    private fun glyphSize() = Ui.pxi(when {
        avatar != null -> if (subtitle == null) 35f else 38f
        glyph != null && glyph.controlSize -> ControlCenterFrost.ROW_ICON_SIZE
        glyph != null -> iconSize
        else -> 0f
    })

    @Suppress("DEPRECATION")
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val baseHeight = Ui.pxi(if (verticalLink) ControlCenterFrost.METER_HEIGHT else if (prominent) ControlCenterFrost.TOP_PAIR_HEIGHT else if (controlCenterGlass && !centeredTitle) 40f else rowHeight)
        val paint = subtitlePaint
        if (subtitle == null || paint == null) {
            setMeasuredDimension(width, baseHeight)
            return
        }
        val glyphPixels = glyphSize()
        val indent = if (glyphPixels == 0) 0 else glyphPixels + Ui.pxi(12f)
        val bodyWidth = (width - Ui.pxi(28f) - indent).coerceAtLeast(1)
        if (subtitleLayout?.width != bodyWidth) {
            subtitleLayout = StaticLayout(emphasizeHan(subtitle), paint, bodyWidth,
                Layout.Alignment.ALIGN_NORMAL, 1.08f, 0f, false)
        }
        val bodyHeight = (subtitleLayout?.height ?: 0) + Ui.pxi(49f)
        setMeasuredDimension(width, resolveSize(maxOf(baseHeight, bodyHeight), heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (controlCenterGlass) controlGlass(canvas) else {
            if (focusedLook || selectedLook || plate) {
                if (dayRail) {
                    rect.set(0f, 0f, w, h)
                    bg.color = when {
                        category && focusedLook -> HaloSettingsMaterial.railFocus
                        category && selectedLook -> HaloSettingsMaterial.railCurrent
                        focusedLook -> HaloSettingsMaterial.focus
                        selectedLook -> 0x300A7FFF
                        else -> 0
                    }
                    if (focusedLook) paintFocus(canvas, h/2) else canvas.drawRoundRect(rect, h/2, h/2, bg)
                } else settingsPill(canvas, h/2, selectedLook, standalone = plate)
            }
        }
        val fg = when {
            category && !focusedLook && selectedLook -> HaloSettingsMaterial.ink
            !controlCenterGlass && focusedLook -> Ui.WHITE
            !controlCenterGlass -> if (destructive) 0xFFB52D4D.toInt() else HaloSettingsMaterial.ink
            focusedLook -> if (destructive) 0xFFD70015.toInt() else Ui.ON_FOCUS
            destructive -> Ui.RED
            else -> Ui.WHITE
        }
        if (verticalLink && glyph != null) {
            val size = Ui.pxi(ControlCenterFrost.METER_SIZE)
            val symbolColor = ControlCenterFrost.accent(glyph.name, focusedLook)
            canvas.drawBitmap(Glyphs.image(glyph, size, symbolColor, fit = true, resources = resources, control = true),
                (width-size)/2f, Ui.px(ControlCenterFrost.METER_TOP), bitmapPaint)
            label.textSize = Ui.px(11f)
            label.color = fg
            label.textAlign = Paint.Align.CENTER
            val span = w - Ui.px(10f)
            if (glyph == Glyph.HaloBrightness) {
                val lines = context.getString(R.string.meter_unsupported).split('\n')
                lines.forEachIndexed { i, line ->
                    drawWithHanWeight(canvas, fit(line, label, span), w / 2,
                        baseline(label, h / 2 + (i - (lines.size - 1) / 2f) * Ui.px(15f)), label)
                }
                return
            }
            var line = text
            for (n in 0 until 4) {
                if (line.isBlank()) break
                val count = label.breakText(line, true, span, null).coerceAtLeast(1)
                drawWithHanWeight(canvas, if (n == 3) fit(line, label, span) else line.take(count),
                    w/2, Ui.px(61f + n * 14f), label)
                line = line.drop(count).trimStart()
            }
            val arrow = Ui.pxi(12f)
            canvas.drawBitmap(Glyphs.image(Glyph.ChevronRight, arrow, fg, resources = resources),
                (width-arrow)/2f, h-Ui.px(24f), bitmapPaint)
            return
        }
        if (prominent && glyph != null) {
            val side = Ui.pxi(22f)
            canvas.drawBitmap(Glyphs.image(glyph, side, ControlCenterFrost.accent(glyph.name, focusedLook), resources = resources, control = true),
                (width-side)/2f, Ui.px(12f), bitmapPaint)
            label.color = fg
            label.textAlign = Paint.Align.CENTER
            drawWithHanWeight(canvas, fit(text, label, w-Ui.px(10f)), w/2, Ui.px(51f), label)
            return
        }
        val pad = Ui.px(if (controlCenterGlass) ControlCenterFrost.ROW_HORIZONTAL_PADDING else if (category) 17f else 14f)
        val gap = Ui.px(if (controlCenterGlass) ControlCenterFrost.ROW_ICON_GAP else if (category) 17f else 12f)
        if (centeredTitle) {
            label.color = fg
            label.textAlign = Paint.Align.CENTER
            val size = if (glyph != null) Ui.pxi(14f) else 0
            val leading = if (glyph != null) size + gap else 0f
            val title = fit(text, label, w - 2 * pad - leading)
            if (glyph != null) {
                val color = ControlCenterFrost.accent(glyph.name, focusedLook)
                canvas.drawBitmap(Glyphs.image(glyph, size, color, resources = resources),
                    (w - leading - label.measureText(title)) / 2, (h - size) / 2, bitmapPaint)
            }
            drawWithHanWeight(canvas, title, (w + leading) / 2, baseline(label, h / 2), label)
            return
        }
        val portrait = avatar
        val g = glyphSize()
        val titleCenter = if (wrapSubtitle) Ui.px(22f) else h / 2
        if (portrait != null) {
            avatarCircle?.draw(canvas, portrait, pad, titleCenter - g / 2f, g.toFloat())
        } else if (glyph != null) {
            val color = if (controlCenterGlass) ControlCenterFrost.accent(glyph.name, focusedLook) else if (dayRail) Ui.WHITE else fg
            if (dayRail) {
                bg.color = if (category) HaloSettingsMaterial.categoryBadge(glyph) else when (glyph) {
                    Glyph.HaloWallpaperScreensaver, Glyph.HaloFamily -> 0xff35b984.toInt()
                    Glyph.HaloRemotePerformance -> 0xff9362ec.toInt()
                    Glyph.HaloClockWeather, Glyph.Moon -> 0xfff59732.toInt()
                    Glyph.HaloAbout, Glyph.HaloActionProfile -> 0xff8391ab.toInt()
                    Glyph.HaloDesktopAppearance -> 0xff1eb3c9.toInt()
                    else -> 0xff2083f2.toInt()
                }
                rect.set(pad-Ui.px(5f),titleCenter-Ui.px(14f),pad+Ui.px(23f),titleCenter+Ui.px(14f))
                canvas.drawRoundRect(rect,Ui.px(8f),Ui.px(8f),bg)
            }
            canvas.drawBitmap(Glyphs.image(glyph, g, color, fit = iconSize == ControlCenterFrost.ROW_ICON_SIZE, resources = resources, control = controlCenterGlass), pad, titleCenter - g / 2f, bitmapPaint)
        }
        if (updateBadge) {
            label.color = 0xFFFFC531.toInt()
            canvas.drawCircle(w - Ui.px(ControlCenterFrost.UPDATE_DOT_X), Ui.px(ControlCenterFrost.UPDATE_DOT_Y),
                Ui.px(ControlCenterFrost.UPDATE_DOT_RADIUS), label)
        }
        val x = if (g == 0) pad else pad + g + gap
        var right = w - pad
        label.color = fg
        value.color = if (controlCenterGlass) {
            if (focusedLook) 0xCC1D1D1F.toInt() else Ui.SECONDARY
        } else if (focusedLook) Ui.WHITE else HaloSettingsMaterial.muted
        if (category) value.color = fg
        if (chevron && (!category || focusedLook)) {
            val arrow = Ui.pxi(13f)
            right -= arrow
            canvas.drawBitmap(Glyphs.image(Glyph.ChevronRight, arrow, value.color, resources = resources), right, titleCenter - arrow / 2f, bitmapPaint)
            right -= Ui.px(9f)
        }
        trailing?.let {
            if (it == "✓" || it == "›") {
                val side = Ui.pxi(14f)
                val icon = if (it == "✓") Glyph.Check else Glyph.ChevronRight
                right -= side
                canvas.drawBitmap(Glyphs.image(icon, side, value.color, resources = resources), right, titleCenter - side / 2f, bitmapPaint)
                right -= gap
                return@let
            }
            val available = if (chevron) minOf(Ui.px(200f), (right - x) * 0.45f) else Ui.px(200f)
            val t = fit(it, value, available)
            right -= value.measureText(t)
            drawWithHanWeight(canvas, t, right, baseline(value, titleCenter), value)
            right -= gap
        }
        val titleY = titleCenter - if (subtitle == null || wrapSubtitle) 0f else Ui.px(8f)
        drawWithHanWeight(canvas, fit(text, label, right - x), x, baseline(label, titleY), label)
        if (subtitlePaint != null) {
            subtitlePaint.color = value.color
            canvas.save()
            canvas.translate(x, Ui.px(37f))
            subtitleLayout?.draw(canvas)
            canvas.restore()
        } else if (subtitle != null) {
            drawWithHanWeight(canvas, fit(subtitle, value, right - x), x, baseline(value, h / 2 + Ui.px(11f)), value)
        }
    }
}

/** A round Control Center shortcut with its caption below the glass. */
class QuickControl(context: Context, glyph: Glyph, caption: String) : Control(context) {
    var caption: String = caption
        set(value) {
            if (field == value) return
            field = value
            contentDescription = value
            invalidate()
        }
    var glyph = glyph
        set(value) { if (field != value) { field = value; invalidate() } }
    init { contentDescription = caption }
    override val focusScale = 1f
    private val text = TextPaint(Ui.text(11f, 500))
    private val disc = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = Ui.pxi(ControlCenterFrost.QUICK_CONTROL_SIZE)
        setMeasuredDimension(size, size + Ui.pxi(ControlCenterFrost.QUICK_CAPTION_HEIGHT))
    }

    override fun onDraw(canvas: Canvas) {
        val diameter = width
        if (focusedLook) {
            disc.color = Ui.WHITE
            canvas.drawCircle(diameter / 2f, diameter / 2f, diameter / 2f, disc)
        } else drawIdleLens(canvas, diameter, diameter / 2f)
        val iconColor = ControlCenterFrost.accent(glyph.name, focusedLook)
        val iconSize = Ui.pxi(ControlCenterFrost.QUICK_ICON_SIZE)
        val iconOffset = (diameter - iconSize) / 2f
        canvas.drawBitmap(Glyphs.image(glyph, iconSize, iconColor, fit = true, resources = resources, control = true), iconOffset, iconOffset, bitmapPaint)
        text.color = Ui.WHITE
        text.textAlign = Paint.Align.CENTER
        val captionCenter = (diameter + height) / 2f
        drawWithHanWeight(canvas, fit(caption, text, width.toFloat()), width / 2f, baseline(text, captionCenter), text)
    }
}

/** ControlCenter's slider row: 40 high, corners 14, a glyph, a bar, the value; left and right step it. */
class SliderRow(
    context: Context,
    private val glyph: (Float) -> Glyph,
    private val read: () -> Pair<Int, Int>,
    private val write: (Int) -> Unit,
    private val shown: (Int, Int) -> String,
    /** How far one press moves it. */
    private val step: Int = 1,
    private val requireConfirm: Boolean = false,
) : Control(context) {
    private val text = TextPaint(Ui.text(15f, 600))

    private var adjusting = false
    override fun onFocusLost() {
        adjusting = false
    }

    override fun click() {
        if (requireConfirm) { adjusting = !adjusting; invalidate() }
        else super.click()
    }

    override fun side(dir: Int): Boolean {
        if (requireConfirm && !adjusting) return false
        val (v, max) = read()
        val to = (v + dir * step).coerceIn(0, max)
        if (to != v) write(to)
        invalidate()
        return true
    }

    var verticalMeter = false
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Ui.pxi(if (verticalMeter) ControlCenterFrost.METER_HEIGHT else 50f))

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val (v, max) = read()
        val fraction = (if (max > 0) v / max.toFloat() else 0f).coerceIn(0f, 1f)
        if (verticalMeter) {
            val radius = w / 2f
            val mask = Shapes.mask(width, height, radius)
            if (focusedLook) tint.draw(canvas, mask, 0f, 0f, 0x774E76D4)
            else drawIdleLens(canvas, height, radius)
            val saved = canvas.save()
            canvas.clipRect(0f, h*(1-fraction), w, h)
            tint.draw(canvas, mask, 0f, 0f, 0xF2FAFBFF.toInt())
            canvas.restoreToCount(saved)
            if (focusedLook) tint.draw(canvas, Shapes.band(width, height, radius, Ui.px(3f)),
                0f, 0f, if (adjusting) 0xFF248BFF.toInt() else Ui.WHITE)
            val side = Ui.pxi(ControlCenterFrost.METER_SIZE)
            val ink = ControlCenterFrost.accent(glyph(fraction).name, fraction >= .78f)
            canvas.drawBitmap(Glyphs.image(glyph(fraction),side,ink,fraction,fit=true,resources=resources,control=true),
                (w-side)/2, Ui.px(ControlCenterFrost.METER_TOP), bitmapPaint)
            text.color = if (fraction > .60f) Ui.ON_FOCUS else Ui.WHITE
            text.textAlign = Paint.Align.CENTER
            val value = fit(shown(v,max), text, w-Ui.px(9f))
            if (fraction in 0.40f..0.60f) {
                val halfWidth = text.measureText(value) / 2 + Ui.px(4f)
                val halfHeight = Ui.px(11f)
                rect.set(w/2-halfWidth, h/2-halfHeight, w/2+halfWidth, h/2+halfHeight)
                bg.color = 0xBD12213B.toInt()
                canvas.drawRoundRect(rect, halfHeight, halfHeight, bg)
            }
            drawWithHanWeight(canvas, value, w/2, baseline(text, h/2), text)
            return
        }
        if (controlCenterGlass) controlGlass(canvas, adjusting)
        else settingsPill(canvas, h / 2, adjusting, standalone = true)
        val fg = if (controlCenterGlass) {
            if (focusedLook) Ui.ON_FOCUS else Ui.WHITE
        } else if (focusedLook) Ui.WHITE else HaloSettingsMaterial.ink
        val pad = Ui.px(ControlCenterFrost.ROW_HORIZONTAL_PADDING)
        val gap = Ui.px(8f)
        val g = Ui.pxi(ControlCenterFrost.ROW_ICON_SIZE)
        canvas.drawBitmap(Glyphs.image(glyph(fraction), g, fg, fraction, fit = true, resources = resources, control = true), pad, (h - g) / 2, bitmapPaint)
        text.color = fg
        val left = pad + g + gap
        val value = fit(shown(v, max), text, minOf(Ui.px(80f), w - left - pad - gap))
        val valueW = maxOf(text.measureText(value), Ui.px(28f))
        drawWithHanWeight(canvas, value, w - pad - text.measureText(value), baseline(text, h / 2), text)
        val right = w - pad - valueW - gap
        val bh = Ui.px(6f)
        bg.color = (0x33 shl 24) or (fg and 0xFFFFFF)
        rect.set(left, (h - bh) / 2, right, (h + bh) / 2)
        canvas.drawRoundRect(rect, bh / 2, bh / 2, bg)
        bg.color = fg
        rect.set(left, (h - bh) / 2, left + (right - left) * fraction, (h + bh) / 2)
        canvas.drawRoundRect(rect, bh / 2, bh / 2, bg)
    }
}

/** WallpaperSheet's Chip: a pill for one of a few values, a check on the chosen one. */
class Chip(context: Context, private val label: String, private val on: () -> Boolean, private val glyphAfter: Glyph? = null, private val settingOption: Boolean = false, private val compact: Boolean = false, private val fillRow: Boolean = false) : Control(context) {
    val caption: String get() = label
    fun checked(): Boolean = on()
    override val focusScale = if (fillRow) 1f else 1.06f
    private val text = TextPaint(Ui.text(if (settingOption) 13f else 14f, 500))

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        var w = Ui.px(if (compact) 14f else if (settingOption) 26f else 40f) + text.measureText(label)
        if (settingOption && !compact || on() || glyphAfter != null) w += Ui.px(14f + 8f)
        setMeasuredDimension(if (fillRow) resolveSize(w.toInt() + 1, widthMeasureSpec) else w.toInt() + 1, Ui.pxi(40f))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val chosen = on()
        settingsPill(canvas, h / 2, chosen)
        val fg = if (focusedLook) Ui.WHITE else HaloSettingsMaterial.ink
        val markWidth = if (chosen || glyphAfter != null) Ui.px(22f) else 0f
        var x = (w - text.measureText(label) - markWidth) / 2
        val g = Ui.pxi(14f)
        if (chosen && glyphAfter == null) {
            canvas.drawBitmap(Glyphs.image(Glyph.Check, g, fg, resources = resources), x, (h - g) / 2, bitmapPaint)
            x += g + Ui.px(8f)
        }
        text.color = fg
        val before = label.startsWith("‹")
        val after = label.endsWith("›")
        if (before || after) {
            val body = label.removePrefix("‹").removeSuffix("›").trim()
            val mid = (w - markWidth - text.measureText(body) - g - (if (body.isEmpty()) 0 else Ui.pxi(5f))) / 2f
            val arrow = if (before) Glyph.ChevronLeft else Glyph.ChevronRight
            val left = if (before || body.isEmpty()) mid else mid + text.measureText(body) + Ui.px(5f)
            canvas.drawBitmap(Glyphs.image(arrow, g, fg, resources = resources), left, (h - g) / 2, bitmapPaint)
            drawWithHanWeight(canvas, body, if (before) mid + g + Ui.px(5f) else mid, baseline(text, h / 2), text)
        } else drawWithHanWeight(canvas, label, x, baseline(text, h / 2), text)
        glyphAfter?.let {
            val gg = Ui.pxi(18f)
            canvas.drawBitmap(Glyphs.image(it, gg, fg, resources = resources), x + text.measureText(label) + Ui.px(6f), (h - gg) / 2, bitmapPaint)
        }
    }

    /** The chosen chip changed elsewhere in its row. */
    fun refresh() { requestLayout(); invalidate() }
}

/** PinPad's key: [w] by 48, corners 12, a digit, a word or a glyph in the middle. */
class KeyButton(context: Context, private val text: String?, private val glyph: Glyph? = null, private val w: Float = 64f) : Control(context) {
    override val focusScale = 1.08f
    private val paint = TextPaint(Ui.text(if (text != null && text.length == 1) 19f else 15f, 600))

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(Ui.pxi(w), Ui.pxi(48f))

    override fun onDraw(canvas: Canvas) {
        val ww = width.toFloat(); val h = height.toFloat()
        settingsPill(canvas, h / 2, false, standalone = true)
        val fg = if (focusedLook) Ui.WHITE else HaloSettingsMaterial.ink
        if (glyph != null) {
            val g = Ui.pxi(18f)
            canvas.drawBitmap(Glyphs.image(glyph, g, fg, resources = resources), (ww - g) / 2, (h - g) / 2, bitmapPaint)
        } else if (text != null) {
            paint.color = fg
            paint.textAlign = Paint.Align.CENTER
            drawWithHanWeight(canvas, text, ww / 2, baseline(paint, h / 2), paint)
        }
    }
}

/** WallpaperSheet's wallpaper card: a 168×94 picture with corners 12, its name under it, a check when chosen. */
class Thumb(context: Context, private val name: String, private val cardWidth: Float = 168f,
    private val cardHeight: Float = 94f, private val chosen: () -> Boolean) : Control(context) {
    override val focusScale = 1.06f
    var picture: Bitmap? = null
        set(v) { field = v; invalidate() }
    private val text = TextPaint(Ui.text(11f, 500, Ui.SECONDARY))

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(Ui.pxi(cardWidth), Ui.pxi(cardHeight + 6f + 16f))

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        pivotX = width / 2f; pivotY = Ui.px(cardHeight / 2f)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val ph = Ui.px(cardHeight)
        val r = Ui.px(12f)
        rect.set(0f, 0f, w, ph)
        val pic = picture
        if (pic != null) {
            // Made with its corners already cut (Personalize's thumbnails).
            canvas.drawBitmap(pic, null, rect, bitmapPaint)
        } else {
            tint.draw(canvas, Shapes.mask(width, Ui.pxi(cardHeight), r), 0f, 0f, Ui.FILL)
        }
        val on = chosen()
        val border = when {
            focusedLook -> Ui.FOCUS
            on -> 0x8CF5F5F7.toInt()
            else -> Ui.HAIRLINE
        }
        tint.draw(canvas, Shapes.band(width, Ui.pxi(cardHeight), r, Ui.px(if (focusedLook || on) 3f else 1f)), 0f, 0f, border)
        if (on) {
            val d = Ui.px(22f)
            val cx = w - Ui.px(7f) - d / 2
            val cy = Ui.px(7f) + d / 2
            bg.color = Ui.FOCUS
            canvas.drawCircle(cx, cy, d / 2, bg)
            val g = Ui.pxi(13f)
            canvas.drawBitmap(Glyphs.image(Glyph.Check, g, Ui.ON_FOCUS, resources = resources), cx - g / 2f, cy - g / 2f, bitmapPaint)
        }
        text.color = if (focusedLook) HaloSettingsMaterial.focus else HaloSettingsMaterial.muted
        drawWithHanWeight(canvas, fit(name, text, w), 0f, ph + Ui.px(6f) - text.ascent(), text)
    }
}

/**
 * The window a [Sheet]'s content scrolls in: its child is as tall as its content (a FrameLayout
 * would hold a wrap-content child to its own height and squeeze the rows below together), and it
 * is moved by translation.
 */
class Viewport(context: Context, private val horizontal: Boolean = false) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (horizontal) child.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.AT_MOST))
            else child.measure(
                MeasureSpec.makeMeasureSpec(measuredWidth - paddingLeft - paddingRight, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            )
        }
    }
}

/**
 * A panel of [Control]s on the remote: rows of controls, up and down between rows to the nearest
 * one, left and right along a row (or into a slider), OK as the full app's Pressable (only a press
 * that began here), Back closes. A [viewport] scrolls its content by translation to keep the
 * focused control in view.
 */
open class Sheet(context: Context, protected val close: () -> Unit) : FrameLayout(context) {
    private val rows = ArrayList<MutableList<Control>>()
    private var r = 0
    private var c = 0
    /** The column focus last left each row from; see move. */
    private val leftAt = HashMap<Int, Int>()
    private val press = Press()
    /** The content that scrolls, and the height it scrolls within; null for a sheet that fits. */
    var scroller: View? = null
    var viewport = 0
    /** Called when the focused control changes, for notes that follow focus. */
    var onFocusMoved: (Control) -> Unit = {}

    fun row(vararg controls: Control): List<Control> {
        rows += controls.toMutableList()
        for (control in controls) control.setOnClickListener { tapped(control) }
        return controls.toList()
    }

    private fun tapped(control: Control) {
        if (control.visibility != View.VISIBLE || !control.isEnabled) return
        val at = rows.indexOfFirst { control in it }
        if (at < 0) return
        // A remote press started before a pointer click must not fire on the newly focused item.
        press.reset()
        if (focused !== control) focused?.focusedLook = false
        r = at
        c = rows[at].indexOf(control)
        control.focusedLook = true
        onFocusMoved(control)
        control.click()
    }

    /** Conditional single-control rows keep their place without becoming an invisible focus stop. */
    protected fun showRow(control: Control, visible: Boolean) {
        control.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible && focused === control) {
            val next = rows.indices.firstOrNull { it > r && rows[it].any { v -> v.visibility == View.VISIBLE } }
                ?: rows.indices.lastOrNull { it < r && rows[it].any { v -> v.visibility == View.VISIBLE } }
            if (next != null) focusFirst(next)
        }
    }

    protected val rowCount: Int get() = rows.size
    val focused: Control? get() = rows.getOrNull(r)?.getOrNull(c)

    /** Where the focus is, as (row, column), to put it back after the rows are made again. */
    val position: Pair<Int, Int> get() = r to c

    /** Forgets every row, for a sheet that makes its rows again (Personalize when a row comes or goes). */
    protected fun clearRows() {
        press.reset()
        focused?.focusedLook = false
        rows.clear()
        leftAt.clear()
        r = 0; c = 0
    }

    /**
     * A focused control grows a little (as the full app's Pressable); its parents must not clip it,
     * or the grown corners are cut square (Control Center's slider on Xiaomi MiTV-MFTR0). A
     * scrolling [scroller]'s viewport still clips, with room around its content for the growth.
     */
    protected fun unclip(v: View = this) {
        if (v is android.view.ViewGroup) {
            // With hardware drawing a parent's clipChildren clips each child to the child's own
            // bounds: the viewport is cut to its bounds by its parent's flag, not its own.
            val viewport = scroller?.parent as? View
            if (v !== viewport && v !== viewport?.parent) { v.clipChildren = false; v.clipToPadding = false }
            for (i in 0 until v.childCount) unclip(v.getChildAt(i))
        }
    }

    fun focusFirst(row: Int = 0, col: Int = 0) {
        press.reset()
        unclip()
        focused?.focusedLook = false
        r = row.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        if (rows.getOrNull(r)?.none { it.visibility == View.VISIBLE } == true) {
            r = rows.indices.firstOrNull { rows[it].any { v -> v.visibility == View.VISIBLE } } ?: r
        }
        c = col.coerceIn(0, ((rows.getOrNull(r)?.size ?: 1) - 1).coerceAtLeast(0))
        focused?.focusedLook = true
        focused?.let { onFocusMoved(it) }
        // Rows made just now have no place yet: once they are laid out.
        if (focused?.isLaidOutCompat() == true) keepInView() else post { keepInView() }
    }

    private fun View.isLaidOutCompat() = width > 0 && height > 0

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        // A system dialog can consume a press and hand its release back to the same row.
        if (!hasWindowFocus) press.reset()
    }

    override fun onDetachedFromWindow() {
        press.reset()
        super.onDetachedFromWindow()
    }

    open fun onKey(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN && !Press.isOk(e.keyCode)) press.reset()
        if (press.onKey(e, click = { focused?.takeIf { it.visibility == View.VISIBLE && it.isEnabled }?.click() })) return true
        if (e.keyCode == KeyEvent.KEYCODE_BACK) {
            if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) close()
            return true
        }
        val nav = when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> true
            else -> false
        }
        if (!nav) return false
        if (e.action != KeyEvent.ACTION_DOWN) return true
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (focused?.side(-1) != true) move(0, -1)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (focused?.side(1) != true) move(0, 1)
            KeyEvent.KEYCODE_DPAD_UP -> move(-1, 0)
            KeyEvent.KEYCODE_DPAD_DOWN -> move(1, 0)
        }
        return true
    }

    private fun move(dr: Int, dc: Int) {
        val from = focused ?: return
        if (dc != 0) {
            val nc = c + dc
            if (nc !in rows[r].indices) return
            from.focusedLook = false
            c = nc
        } else {
            var nr = r + dr
            while (nr in rows.indices && rows[nr].none { it.visibility == View.VISIBLE }) nr += dr
            if (nr !in rows.indices) return
            // The control in the next row nearest the focused one's middle. From a row-wide one,
            // the one focus left that row from: Control Center's volume slider sits under three
            // buttons, and Up always found the middle one, whichever Down came from (#860).
            val x = centerX(from)
            from.focusedLook = false
            leftAt[r] = c
            val fromRow = r
            r = nr
            val back = leftAt[r]?.takeIf { rows[fromRow].size == 1 && it in rows[r].indices && rows[r][it].visibility == View.VISIBLE }
            c = back ?: rows[r].indices.minByOrNull { kotlin.math.abs(centerX(rows[r][it]) - x) } ?: 0
        }
        focused?.focusedLook = true
        focused?.let { onFocusMoved(it) }
        keepInView()
    }

    private val loc = IntArray(2)
    private fun centerX(v: View): Float { v.getLocationInWindow(loc); return loc[0] + v.width / 2f }

    protected fun keepInView() {
        val content = scroller ?: return
        val f = focused ?: return
        // The focused control's top and bottom within the content.
        var top = 0f
        var v: View? = f
        while (v != null && v !== content) { top += v.top; v = v.parent as? View }
        // Navigation items live outside the scrolling content and must not move it.
        if (v !== content) return
        // Room below for the note under a group of rows, which follows the focus.
        val bottom = top + f.height + Ui.px(38f)
        val margin = Ui.px(16f)
        val shift = content.translationY
        val to = when {
            // Focus padding must not scroll a fully visible panel and crop its first row.
            content.height in 1..viewport -> 0f
            top + shift < margin -> -(top - margin)
            bottom + shift > viewport - margin -> -(bottom - viewport + margin)
            else -> shift
        }.coerceAtMost(0f)
        if (to != shift) {
            if (isHardwareAccelerated) content.animate().translationY(to).setDuration(200).start() else content.translationY = to
        }
    }
}

/** The fixed Control Center banner, decoded only when the panel opens. */
class WallpaperHero(context: Context) : Control(context) {
    private val label = TextPaint(Ui.text(14f, 600))
    private val original = context.getString(R.string.lite_wallpaper_saver)
    private var caption = original
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var mask: android.graphics.Path? = null
    private var work: java.util.concurrent.Future<*>? = null
    private var generation = 0
    override val focusScale = 1f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Ui.pxi(66f))

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        mask = Shapes.smoothRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), capsuleRadius)
        val space = w - Ui.px(2 * ControlCenterFrost.ROW_HORIZONTAL_PADDING +
            ControlCenterFrost.ROW_ICON_SIZE + ControlCenterFrost.ROW_ICON_GAP)
        label.textSize = Ui.px(14f)
        val natural = label.measureText(original).coerceAtLeast(1f)
        if (natural > space) label.textSize *= (space / natural).coerceAtLeast(.80f)
        caption = fit(original, label, space.coerceAtLeast(0f))
        prepareArt()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (width > 0 && height > 0 && fill.shader == null && work == null) prepareArt()
    }

    override fun onDetachedFromWindow() {
        generation++
        work?.cancel(false)
        work = null
        super.onDetachedFromWindow()
    }

    // Reuse the settings banner and a shader. No decoding or intermediate
    // destination bitmap in the first control-center layout pass.
    private fun prepareArt() {
        val request = ++generation
        work?.cancel(false)
        work = null
        Personalize.cachedBanner?.let { applyArt(it); return }
        val res = context.applicationContext.resources
        val target = java.lang.ref.WeakReference(this)
        work = Personalize.thumbnailWorker.submit {
            val art = Personalize.bannerImage(res) ?: return@submit
            Personalize.uiThread.post {
                target.get()?.takeIf { it.generation == request }?.applyArt(art)
            }
        }
    }

    private fun applyArt(art: Bitmap) {
        if (art.isRecycled) return
        val scale = maxOf(width.toFloat() / art.width, height.toFloat() / art.height)
        fill.shader = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(scale, scale)
                postTranslate((width - art.width * scale) / 2f, (height - art.height * scale) / 2f)
            })
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val radius = capsuleRadius
        val plate = Shapes.mask(width, height, radius)
        if (!focusedLook && fill.shader != null) mask?.let { canvas.drawPath(it, fill) }
        tint.draw(canvas, plate, 0f, 0f, when {
            focusedLook -> Ui.WHITE
            fill.shader == null -> Ui.FILL
            else -> 0x3B000000
        })
        drawIdleLens(canvas, height, radius, rimOnly = true)
        val ink = if (focusedLook) Ui.ON_FOCUS else Ui.WHITE
        label.color = ink
        val pad = Ui.px(ControlCenterFrost.ROW_HORIZONTAL_PADDING)
        val g = Ui.pxi(ControlCenterFrost.ROW_ICON_SIZE)
        canvas.drawBitmap(Glyphs.image(Glyph.HaloWallpaperScreensaver, g,
            ControlCenterFrost.accent(Glyph.HaloWallpaperScreensaver.name, focusedLook), resources = resources, control = true), pad, (height - g) / 2f, bitmapPaint)
        drawWithHanWeight(canvas, caption,
            pad + g + Ui.px(ControlCenterFrost.ROW_ICON_GAP), baseline(label, height / 2f), label)
    }
}

/** A full-width setting is one remote target, including its label and current value. */
internal class SettingsPageTab(context: Context, val label: String, private val chosen: Boolean) : Control(context) {
    private val textPaint = TextPaint(Ui.text(14f, 600))
    init { settingsMaterial = true; contentDescription = label }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wanted = (textPaint.measureText(label) + Ui.px(28f)).toInt()
        setMeasuredDimension(resolveSize(wanted, widthMeasureSpec), Ui.pxi(34f))
    }
    override fun onDraw(canvas: Canvas) {
        val r = height / 2f
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        bg.color = when { focusedLook -> HaloSettingsMaterial.focus; chosen -> HaloSettingsMaterial.tabCurrent; else -> 0x00000000 }
        if (focusedLook) paintFocus(canvas, r) else canvas.drawRoundRect(rect, r, r, bg)
        if (chosen && !focusedLook) {
            bg.color = 0xA5FFFFFF.toInt()
            bg.style = Paint.Style.STROKE
            bg.strokeWidth = Ui.px(1f)
            rect.inset(bg.strokeWidth / 2, bg.strokeWidth / 2)
            canvas.drawRoundRect(rect, r, r, bg)
            bg.style = Paint.Style.FILL
        }
        textPaint.color = when { focusedLook -> Ui.WHITE; chosen -> HaloSettingsMaterial.ink; else -> HaloSettingsMaterial.muted }
        val display = fit(label, textPaint, width - Ui.px(16f))
        drawWithHanWeight(canvas, display, (width - textPaint.measureText(display)) / 2f, baseline(textPaint, r), textPaint)
    }
}

internal class SettingsValueControl(context: Context, val title: String, value: String,
    private val chevron: Boolean = true, private val toggle: (() -> Boolean)? = null) : Control(context) {
    var inGroup = false
    var value = value
        set(v) { field = v; invalidate() }
    private val labelPaint = TextPaint(Ui.text(15f, 500))
    private val detailPaint = TextPaint(Ui.text(HaloSettingsMaterial.valueSize, 500))
    init { settingsMaterial = true; contentDescription = "$title · $value" }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), Ui.pxi(HaloSettingsMaterial.rowHeight))

    override fun onDraw(canvas: Canvas) {
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        val radius = Ui.px(HaloSettingsMaterial.rowRadius)
        if (focusedLook) paintFocus(canvas, radius)
        else if (!inGroup) {
            bg.color = HaloSettingsMaterial.row
            canvas.drawRoundRect(rect, radius, radius, bg)
        }
        val ink = if (focusedLook) Ui.WHITE else HaloSettingsMaterial.ink
        labelPaint.color = ink
        val pad = Ui.px(HaloSettingsMaterial.rowInset)
        val icon = Ui.pxi(HaloSettingsMaterial.valueArrow)
        if (toggle != null) {
            val on = toggle.invoke()
            val end = width - pad
            val mid = height / 2f
            val r = Ui.px(12f)
            val start = end - Ui.px(44f)
            rect.set(start, mid - r, end, mid + r)
            bg.color = if (on) HaloSettingsMaterial.toggleOn else HaloSettingsMaterial.toggleOff
            canvas.drawRoundRect(rect, r, r, bg)
            bg.color = Ui.WHITE
            canvas.drawCircle(if (on) end - r else start + r, mid, r - Ui.px(2f), bg)
            drawWithHanWeight(canvas, fit(title, labelPaint, start - pad * 2), pad, baseline(labelPaint, mid), labelPaint)
            return
        }
        val right = if (chevron) width - pad - icon - Ui.px(HaloSettingsMaterial.rowGap) else width - pad
        val current = fit(value, detailPaint, minOf(Ui.px(208f), width * .45f))
        val x = right - detailPaint.measureText(current)
        val y = baseline(labelPaint, height / 2f)
        drawWithHanWeight(canvas, fit(title, labelPaint, (x - 2 * pad).coerceAtLeast(0f)), pad, y, labelPaint)
        detailPaint.color = if (focusedLook) Ui.WHITE else HaloSettingsMaterial.rowValue
        if (!chevron && current == "✓") {
            val mark = Ui.pxi(HaloSettingsMaterial.selectionMark)
            canvas.drawBitmap(Glyphs.image(Glyph.Check, mark, if (focusedLook) Ui.WHITE else HaloSettingsMaterial.accent,
                resources = resources), right - mark, (height - mark) / 2f, bitmapPaint)
        } else drawWithHanWeight(canvas, current, x, baseline(detailPaint, height / 2f), detailPaint)
        if (chevron) canvas.drawBitmap(Glyphs.image(Glyph.ChevronRight, icon, if (focusedLook) Ui.WHITE else HaloSettingsMaterial.arrow, resources = resources), width - pad - icon, (height - icon) / 2f, bitmapPaint)
    }
}

internal class MediaCover(context: Context, private val title: String) : Control(context) {
    private val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bounds = RectF()
    private val border = RectF()
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Ui.text(16f, 600)).apply { color = Ui.WHITE }
    private val radius = Ui.px(33f)
    var picture: Bitmap? = null
        set(value) {
            field = value
            artPaint.shader = value?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            scalePicture(width, height)
            invalidate()
        }

    init { contentDescription = title; settingsMaterial = true }

    companion object {
        fun heightForWidth(width: Int) = (width / 1.64f).toInt()
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, heightForWidth(w))
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        bounds.set(0f, 0f, w.toFloat(), h.toFloat())
        border.set(bounds)
        border.inset(Ui.px(2f), Ui.px(2f))
        if (h > 0) shade.shader = android.graphics.LinearGradient(0f, h * .42f, 0f, h.toFloat(),
            0x00112340, 0xCE071530.toInt(), Shader.TileMode.CLAMP)
        scalePicture(w, h)
    }
    private fun scalePicture(w: Int, h: Int) {
        val face = picture ?: return
        if (w <= 0 || h <= 0) return
        val scale = maxOf(w.toFloat() / face.width, h.toFloat() / face.height)
        artPaint.shader?.setLocalMatrix(Matrix().apply {
            setScale(scale, scale)
            postTranslate((w - face.width * scale) / 2, (h - face.height * scale) / 2)
        })
    }
    override fun onDraw(canvas: Canvas) {
        bg.color = 0xFF314779.toInt()
        canvas.drawRoundRect(bounds, radius, radius, if (picture == null) bg else artPaint)
        canvas.drawRoundRect(bounds, radius, radius, shade)
        val center = height - Ui.px(27f)
        val icon = Ui.pxi(18f)
        canvas.drawBitmap(Glyphs.image(Glyph.Photo, icon, Ui.WHITE, resources = resources),
            Ui.px(18f), center - icon / 2f, bitmapPaint)
        drawWithHanWeight(canvas, fit(title, text, width - Ui.px(62f)), Ui.px(44f), baseline(text, center), text)
        if (focusedLook) {
            bg.color = HaloSettingsMaterial.focus
            bg.style = Paint.Style.STROKE
            bg.strokeWidth = Ui.px(4f)
            canvas.drawRoundRect(border, radius - Ui.px(2f), radius - Ui.px(2f), bg)
            bg.style = Paint.Style.FILL
        }
    }
}
