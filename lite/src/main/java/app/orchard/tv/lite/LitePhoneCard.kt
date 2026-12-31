package app.orchard.tv.lite

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Fixed, lightweight surfaces shared by all three settings columns. */
internal fun fixedSettingsPlate(radius: Float = 20f, color: Int = HaloSettingsMaterial.row) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = Ui.px(radius)
    setStroke(Ui.pxi(0.6f).coerceAtLeast(1), 0x18FFFFFF)
}

internal object LiteSettingsGeometry {
    const val OUTER = 28f
    const val NAV = 238f
    const val GAP = 16f
    const val CONTENT_PAD = 12f
    fun contentWidth() = Ui.screenW - Ui.pxi(OUTER * 2 + NAV + GAP * 2 + CONTENT_PAD * 2)
}

/** One persistent local-network QR card. It has no animation and refreshes the address while visible. */
internal class LitePhoneCard(
    context: Context,
    private val compact: Boolean = false,
    private val destination: PhoneDestination = PhoneDestination.Settings,
    profileDetails: View? = null,
) : LinearLayout(context) {
    private val titleInk = HaloSettingsMaterial.ink
    private val guideInk = HaloSettingsMaterial.muted
    private val detailTint = if (compact) HaloSettingsMaterial.accent else HaloSettingsMaterial.focus
    private val qr = object : ImageView(context) {
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            placeQr(this)
        }
    }
    private val address = context.label("", if (compact) 10f else 12f, 500, titleInk).apply {
        setSingleLine(false)
        maxLines = 3
    }
    private val addressBlock = column().apply { visibility = View.GONE }
    private val hint = guideText(R.string.phone_guide_connecting, if (compact) 10f else 12f, color = guideInk)
    private var picture: Bitmap? = null
    private var shownUrl: String? = null
    private var attached = false
    private var visible = false
    private var generation = 0
    private val main = Handler(Looper.getMainLooper())
    private val retry = Runnable { load() }

    init {
        orientation = VERTICAL
        if (Build.VERSION.SDK_INT >= 29) isForceDarkAllowed = false
        when {
            compact -> {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(Ui.pxi(14f), Ui.pxi(16f), Ui.pxi(14f), Ui.pxi(16f))
                @Suppress("DEPRECATION")
                setBackgroundDrawable(fixedSettingsPlate(20f))
                addView(qrPlate(), LayoutParams(Ui.pxi(106f), Ui.pxi(106f)))
                hint.gravity = Gravity.CENTER
                address.gravity = Gravity.CENTER
                address.maxLines = 2
                address.setPadding(Ui.pxi(6f), Ui.pxi(8f), Ui.pxi(6f), Ui.pxi(8f))
                @Suppress("DEPRECATION")
                address.setBackgroundDrawable(fixedSettingsPlate(10f, HaloSettingsMaterial.chip))
                addView(hint, spaced(8f))
                addressBlock.addView(address, LayoutParams(-1, -2))
                addView(addressBlock, spaced(10f))
            }
            profileDetails != null -> addView(connectionGuide(profileDetails), LayoutParams(-1, -2))
            else -> {
                addView(connectionGuide(), LayoutParams(-1, -2))
                addressBlock.addView(guideText(R.string.phone_guide_browser_address, 11f, color = guideInk), LayoutParams(-1, -2))
                addressBlock.addView(address, spaced(4f))
                addView(addressBlock, spaced(12f))
            }
        }
    }

    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }

    private fun spaced(top: Float) = LayoutParams(-1, -2).apply { topMargin = Ui.pxi(top) }

    private fun guideText(id: Int, size: Float, weight: Int = 500, color: Int = titleInk): TextView =
        context.label(context.getString(id), size, weight, color).apply {
            setSingleLine(false)
            ellipsize = null
        }

    private fun qrPlate(): View = FrameLayout(context).apply {
        @Suppress("DEPRECATION")
        setBackgroundDrawable(GradientDrawable().apply { setColor(-1); cornerRadius = Ui.px(if (compact) 14f else 10f) })
        qr.scaleType = ImageView.ScaleType.MATRIX
        qr.contentDescription = context.getString(R.string.wp_phone_title)
        addView(qr, FrameLayout.LayoutParams(-1, -1))
    }

    private fun connectionGuide(profileDetails: View? = null) = LinearLayout(context).apply {
        val upload = destination == PhoneDestination.Media
        if (upload || profileDetails != null) {
            setPadding(Ui.pxi(17f), Ui.pxi(16f), Ui.pxi(17f), Ui.pxi(16f))
            @Suppress("DEPRECATION")
            setBackgroundDrawable(fixedSettingsPlate(13f, HaloSettingsMaterial.chip))
        }
        val scan = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(guideText(R.string.phone_guide_scan, 15f, 600).apply { gravity = Gravity.CENTER }, LayoutParams(-1, -2))
            addView(qrPlate(), LayoutParams(Ui.pxi(148f), Ui.pxi(148f)).apply { topMargin = Ui.pxi(11f) })
            hint.gravity = Gravity.CENTER
            addView(hint, spaced(11f))
        }
        addView(scan, LayoutParams(Ui.pxi(164f), -2))
        addView(divider(), LayoutParams(1, -1).apply { leftMargin = Ui.pxi(16f); rightMargin = Ui.pxi(16f) })
        val info = profileDetails ?: column().apply {
            addView(guideText(if (upload) R.string.phone_guide_upload_heading else R.string.phone_guide_settings_heading,
                19f, 600), LayoutParams(-1, -2))
            if (upload) {
                addView(guideText(R.string.phone_guide_media_lite, 14f, color = guideInk), spaced(5f))
                addView(guideText(R.string.phone_guide_upload_return, 14f, color = guideInk), spaced(5f))
            }
            PhoneGuideFeature.entries.filterNot { it == PhoneGuideFeature.Sources || upload && it == PhoneGuideFeature.Media }.chunked(2).forEachIndexed { index, features ->
                if (index > 0 && !upload) addView(divider(), LayoutParams(-1, 1).apply { topMargin = Ui.pxi(4f) })
                addView(LinearLayout(context).apply {
                    features.forEachIndexed { i, feature ->
                        addView(featureView(feature, upload), LayoutParams(0, -2, 1f).apply {
                            if (i == 1) leftMargin = Ui.pxi(10f)
                        })
                    }
                    if (features.size == 1) addView(View(context), LayoutParams(0, 1, 1f))
                }, spaced(6f))
            }
            if (!upload) addView(guideText(R.string.phone_guide_available,
                12f, color = guideInk), spaced(9f))
        }
        addView(info, LayoutParams(0, -2, 1f))
    }

    private fun divider() = View(context).apply { setBackgroundColor(HaloSettingsMaterial.divider) }

    private fun featureView(feature: PhoneGuideFeature, upload: Boolean) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        if (upload) {
            setPadding(Ui.pxi(8f), Ui.pxi(9f), Ui.pxi(8f), Ui.pxi(9f))
            @Suppress("DEPRECATION")
            setBackgroundDrawable(fixedSettingsPlate(13f, if (compact) HaloSettingsMaterial.chip else 0x9DEDF3FF.toInt()))
        }
        addView(GlyphView(context, feature.glyph, 15f, detailTint), LayoutParams(Ui.pxi(15f), Ui.pxi(15f)).apply {
            topMargin = Ui.pxi(2f)
        })
        val copy = column().apply {
            val tint = if (upload && feature == PhoneGuideFeature.Media) detailTint else titleInk
            addView(guideText(feature.title, 15f, 600, tint), LayoutParams(-1, -2))
            if (!upload) addView(guideText(if (feature == PhoneGuideFeature.Media) R.string.phone_guide_media_lite else feature.detail,
                12f, color = guideInk), spaced(3f))
        }
        addView(copy, LayoutParams(0, -2, 1f).apply { leftMargin = Ui.pxi(7f) })
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attached = true
        updateVisibility()
    }

    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateVisibility()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateVisibility()
    }

    private fun updateVisibility() {
        if (!attached) return
        val shown = isShown && windowVisibility == VISIBLE
        if (shown == visible) return
        visible = shown
        if (shown) {
            renderLink(null, R.string.phone_guide_connecting)
            load()
        } else {
            generation++
            main.removeCallbacks(retry)
            replacePicture(null, null)
        }
    }

    // Keep the existing row measured while the worker refreshes the link.
    fun reloadLink() = load()

    private fun load() {
        if (!visible) return
        main.removeCallbacks(retry)
        val request = ++generation
        val previousUrl = shownUrl
        val hasPicture = picture != null
        Thread({
            val url = runCatching { PhoneServer.address(context.applicationContext) }.getOrNull()
            val bitmap = if (url != previousUrl || !hasPicture)
                url?.let { runCatching { PhoneServer.qr(it) }.getOrNull() } else null
            main.post {
                if (!visible || request != generation) { bitmap?.recycle(); return@post }
                if (url != shownUrl || picture == null) replacePicture(url, bitmap)
                renderLink(url, if (picture == null) R.string.wp_phone_offline else R.string.halo_phone_same_network)
                main.postDelayed(retry, 5_000L)
            }
        }, "HaloLite-QR").start()
    }

    private fun replacePicture(url: String?, bitmap: Bitmap?) {
        val old = picture
        picture = bitmap
        shownUrl = url
        qr.setImageDrawable(bitmap?.let { BitmapDrawable(resources, it).apply { setFilterBitmap(false) } })
        placeQr(qr)
        old?.recycle()
    }

    private fun placeQr(view: ImageView) {
        val bitmap = picture ?: return
        val qrDrawable = view.drawable ?: return
        val side = PhoneAccess.qrSide(bitmap.width, minOf(view.width, view.height))
        if (side <= 0) return
        val left = ((view.width - side) / 2).toFloat()
        val top = ((view.height - side) / 2).toFloat()
        view.imageMatrix = Matrix().apply {
            setScale(side.toFloat() / qrDrawable.intrinsicWidth, side.toFloat() / qrDrawable.intrinsicHeight)
            postTranslate(left, top)
        }
    }

    private fun renderLink(url: String?, message: Int) {
        val description = context.getString(message)
        if (hint.text.toString() != description) hint.text = description
        hint.visibility = if (message != R.string.halo_phone_same_network || !compact) VISIBLE else GONE
        val shown = if (compact) url?.removePrefix("http://").orEmpty() else url.orEmpty()
        if (address.text.toString() != shown) address.text = shown
        addressBlock.visibility = if (url == null) (if (compact) GONE else INVISIBLE) else VISIBLE
    }

    override fun onDetachedFromWindow() {
        attached = false
        visible = false
        generation++
        main.removeCallbacks(retry)
        replacePicture(null, null)
        super.onDetachedFromWindow()
    }

}


internal class LitePhoneSettings(context: Context, close: () -> Unit) : Sheet(context, close) {
    init {
        addView(View(context).apply { setBackgroundColor(0x73000000) }, LayoutParams(-1, -1))
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.pxi(23f), Ui.pxi(21f), Ui.pxi(23f), Ui.pxi(21f))
            @Suppress("DEPRECATION")
            setBackgroundDrawable(HaloSettingsMaterial.panel(Ui.px(HaloSettingsMaterial.panelRadius)))
        }
        addView(panel, LayoutParams(Ui.pxi(690f).coerceAtMost(Ui.screenW - Ui.pxi(40f)), -2, Gravity.CENTER))
        val header = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(GlyphView(context, Glyph.Phone, 24f, HaloSettingsMaterial.focus), LinearLayout.LayoutParams(Ui.pxi(24f), Ui.pxi(24f)))
            addView(context.label(context.getString(R.string.settings_phone), 25f, 600, 0xFF142542.toInt(), display = true), LinearLayout.LayoutParams(-2, -2).apply {
                leftMargin = Ui.pxi(12f)
            })
        }
        panel.addView(header, LinearLayout.LayoutParams(-1, -2))
        panel.addView(View(context).apply { setBackgroundColor(HaloSettingsMaterial.divider) },
            LinearLayout.LayoutParams(-1, 1).apply { topMargin = Ui.pxi(14f); bottomMargin = Ui.pxi(15f) })
        panel.addView(LitePhoneCard(context), LinearLayout.LayoutParams(-1, -2))
    }
}
