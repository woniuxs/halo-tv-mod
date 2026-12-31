package app.orchard.tv.lite
import kotlin.math.roundToInt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.orchard.tv.lite.Ui.textPx

/**
 * Home, laid out as the full app's HomeScreen and its GridMetrics, with every layout choice in
 * Personalize: one row (the next peeking, or hidden until Home scrolls to it) or two rows on a
 * shelf, the glass plate or none, the focused app's name or every name, the clock small or large,
 * at the left, centered, or in the status bar. The tiles sit over the window's background (the baked wallpaper, the only
 * full-screen draw).
 *
 * Every tile is its own View, laid out once and placed by translation; focus scales it. These are
 * View properties, so with hardware acceleration they change without recording any drawing again,
 * which keeps Dalvik's main thread nearly idle while the focus moves. Nothing animates when no key
 * is pressed.
 */
class HomeView(
    context: Context,
    private val host: Host,
    metricWorker: java.util.concurrent.Executor = java.util.concurrent.Executor { it.run() },
) : FrameLayout(context) {
    private var timing = liteMotion(context)
    private val tempo = TvMotion.Tempo()
    interface Host {
        fun launch(app: AppEntry)
        fun openFolder(folder: AppEntry)
        fun openMenu(app: AppEntry, tile: View)
        fun openControlCenter()
        fun openWallpaperSettings()
        fun openNetworkSettings()
        fun activateShortcut(shortcut: DesktopShortcut)
        fun startSaver()
        /** [key] was moved onto the slot [target] held before the move. */
        fun moved(key: String, target: String)
        /** Home went down into the grid (the frosted background) or back to the top row. */
        fun inGrid(grid: Boolean)
        fun ambientTileChanged(tile: Bitmap?) {}
        fun storyLayoutChanged() {}
        /** A minute has turned while Home is up. */
        fun minute() {}
    }

    private val layer = FrameLayout(context)
    private val plate = PlateView(context)
    private val tiles = ArrayList<TileView>()
    private val names = ArrayList<TextView>()
    private val hint = LiteLabel(context)
    private val shelfName = object : View(context) {
        private var bubble: DockNameBubble? = null
        override fun onDraw(canvas: Canvas) {
            val app = apps.getOrNull(focus) ?: return
            val renderer = bubble ?: DockNameBubble(context, Ui.u, PLATE_TINT).also { bubble = it }
            val style = if (Kids.active) 0 else LiteSettings.plateStyle
            val sample = if (hasPlate) plate.glass else null
            renderer.draw(canvas, app.label, Ui.px(focusedCenter()), translationY,
                width.toFloat(), Ui.screenH.toFloat(), sample,
                sampleOpacity = if (style == 1) .13f else .84f,
                ink = clock.ink, progress = bubbleProgress, margin = Ui.px(TILE_MARGIN),
                edgeSlot = DockSize.edge(focus, COLS), rim = DockSize.glassRim(style),
                fill = DockSize.glassWash(style, android.graphics.Color.green(clock.ink) < 128, sample != null))
        }

        fun resetGlass() {
            bubble = null
            invalidate()
        }
    }
    private val slidingFocus = GlassFocusView(context)
    val clock = HaloClockView(context)
    internal val networkSpeed = NetworkSpeedView(context, metricWorker)
    internal val memoryPill = StatusMetricView(context, context.getString(R.string.home_status_ram_pending))
    private var sampledCapacityMode: DeviceCapacityDisplay? = null
    internal val hasCapacitySample get() = sampledCapacityMode == LiteSettings.deviceCapacityDisplay
    private var lastAmbientTile: Bitmap? = null
    private var lastAmbientIndex = -1
    private var storyShelf: List<StoryArt>? = null
    private var sampledWallpaper: Bitmap? = null
    private var clockArea: DesktopText.Area? = null
    private var weatherArea: DesktopText.Area? = null
    private var metricsArea: DesktopText.Area? = null
    private var toolbarArea: DesktopText.Area? = null
    private var storyEdge = 0f
    private var clockStartPx = 0
    private var clockTopPx = 0
    private var clockWidthPx = 0

    // A forecast can arrive after the header has been positioned. Its outer
    // view size need not change, so a requestLayout alone misses long names.
    fun updateWeather(line: WeatherLine?) {
        clock.weather = line
        val story = Landscapes.story(Wallpapers.selectedId)
        if (clockWidthPx <= 0 || (!story && LiteSettings.desktopTextColor != DesktopText.AUTO)) return
        val areas = clock.textAreas(clockStartPx, clockTopPx, clockWidthPx)
        if (story) storyEdge = sceneTextEdge(areas)
        val weather = areas.second.takeIf { LiteSettings.showWeather }
        if (weatherArea != weather || clockArea != areas.first) {
            weatherArea = weather
            clockArea = areas.first
            updateWallpaperInk()
        }
    }

    private fun sceneTextEdge(areas: Pair<DesktopText.Area, DesktopText.Area>) =
        maxOf(areas.first.right, if (LiteSettings.showWeather) areas.second.right else 0f)

    private var sceneHeader = false
    fun setWallpaperSamples(picture: Bitmap?) {
        val scenic = Landscapes.quiet(Kids.effectiveWallpaper)
        if (sceneHeader != scenic) {
            sceneHeader = scenic
            if (clockPosition == 2) relayout()
        }
        if (sampledWallpaper === picture && picture != null) return
        sampledWallpaper = picture
        updateWallpaperInk()
    }

    private fun updateWallpaperInk() {
        val mode = LiteSettings.desktopTextColor
        val colors = when {
            mode != DesktopText.AUTO -> DesktopText.fixed(mode)
            Kids.effectiveWallpaper == Landscapes.DUO -> DesktopText.fixed(1)
            else -> DesktopText.colors(DesktopText.samples(sampledWallpaper, clockArea, weatherArea,
                metricsArea, toolbarArea, clockPosition))
        }
        if (clock.ink != colors.main) shelfName.invalidate()
        clock.ink = colors.main
        networkSpeed.ink = colors.metrics
        memoryPill.ink = colors.metrics
        for (index in 0 until topRight.childCount) (topRight.getChildAt(index) as? StatusPill)?.restingInk = colors.toolbar
    }

    private val clockPosition get() = if (Kids.active) 2 else LiteSettings.clockPosition
    private val settingsPosition get() = if (Kids.active) 1 else LiteSettings.settingsIconPosition
    private val settingsVisibility get() = if (Kids.active) 0 else LiteSettings.settingsIconVisibility

    private val pill = StatusPill(context)
    private var shortcuts: List<DesktopShortcut> = emptyList()
    var barNetwork: NetStatus? = null; private set
    val ethernet: Boolean get() = barNetwork?.glyph == Glyph.Ethernet

    fun setBarNetwork(status: NetStatus) {
        barNetwork = status
        val index = shortcuts.indexOf(DesktopShortcut.Network)
        if (index >= 0) (topRight.getChildAt(index) as StatusPill).updateNetwork(status)
    }

    private var selectedShortcut: DesktopShortcut? = null
    /** Desktop shortcuts in selection order; the settings gear is always the last button. */
    val topRight = LinearLayout(context)
    private val press = Press()
    /** Physical shortcut key held on Home. Focus changes cancel its pending action. */
    private var shortcutKeyDown: Int? = null
    private val handler = Handler(Looper.getMainLooper())

    private var iconActive = false
    private var iconCovered = false
    private var iconMode = -1
    private var iconUntil = 0L
    private var iconTarget = -1f
    private val iconHide = Runnable { updateSettingsIcon() }

    /** Keep only a single expiry callback; app navigation never restarts the fade. */
    fun setIconActive(active: Boolean) {
        iconActive = active
        if (!active) cancelInput()
        configureSettingsIcon(reset = active)
        updateStatusMetrics()
        updateDockWave()
    }

    fun setIconCovered(covered: Boolean) {
        iconCovered = covered
        if (covered) cancelInput()
        updateSettingsIcon()
        updateStatusMetrics()
        updateDockWave()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) cancelInput()
        else {
            val next = liteMotion(context)
            if (timing != next) {
                timing = next
                showFocus(animate = false)
            }
        }
        updateStatusMetrics()
        updateDockWave()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateStatusMetrics()
        updateDockWave()
    }

    private fun updateStatusMetrics() {
        val showing = !Kids.active && iconActive && !iconCovered && !grid &&
            windowVisibility == VISIBLE && hasWindowFocus()
        networkSpeed.setMonitoring(showing && LiteSettings.showHomeNetworkSpeed)
        memoryPill.visibility = if (showing && LiteSettings.deviceCapacityDisplay == DeviceCapacityDisplay.Compact) VISIBLE else INVISIBLE
    }

    internal fun updateCapacity(sample: DeviceCapacitySnapshot?) {
        sampledCapacityMode = LiteSettings.deviceCapacityDisplay.takeIf { sample != null }
        val ram = sample?.memory?.let { context.getString(R.string.home_status_ram, StatusMetricFormat.memory(it)) }
            ?: context.getString(R.string.home_status_ram_pending)
        memoryPill.updateReading(ram)
        clock.updateCapacity(sample)
    }

    private fun configureSettingsIcon(reset: Boolean = false) {
        val mode = settingsVisibility
        if (reset || iconMode != mode) {
            iconMode = mode
            iconUntil = if (mode == 1) android.os.SystemClock.uptimeMillis() + 5000 else 0
        }
        updateSettingsIcon()
    }

    private fun wakeSettingsIcon() {
        iconUntil = android.os.SystemClock.uptimeMillis() + if (settingsVisibility == 2) 1000 else 5000
        updateSettingsIcon()
    }

    private fun updateSettingsIcon() {
        handler.removeCallbacks(iconHide)
        val mode = settingsVisibility
        val remaining = iconUntil - android.os.SystemClock.uptimeMillis()
        val shown = iconActive && !iconCovered && !grid && (mode == 0 || remaining > 0 || focus == PILL)
        val keepGift = giftAvailable && !Kids.active && iconActive && !iconCovered && !grid
        val target = if (shown || keepGift) 1f else 0f
        if (keepGift) {
            for (i in 0 until topRight.childCount) {
                val visible = shown || shortcuts.getOrNull(i) == DesktopShortcut.Gift
                topRight.getChildAt(i).alpha = if (visible) 1f else 0f
                topRight.getChildAt(i).isClickable = visible
            }
        }
        if (iconTarget != target) {
            iconTarget = target
            if (!keepGift) for (i in 0 until topRight.childCount) topRight.getChildAt(i).isClickable = shown
            topRight.animate().cancel()
            if (iconActive && !iconCovered && !grid && mode == 1 && smooth) {
                topRight.animate().alpha(target).setDuration(if (shown) 180 else 1200).start()
            } else topRight.alpha = target
        }
        if (iconActive && !iconCovered && !grid && mode != 0 && remaining > 0) handler.postDelayed(iconHide, remaining)
    }

    /**
     * How much of the bottom an opaque panel hides whole (Personalize's settled sheet): Home is not
     * drawn there, under it, with every frame of the panel (the full app's SheetCovers).
     */
    var coveredBelow = 0
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private var onGridSource = false
    private val gridSource = MenuRow(context, Glyph.HaloSignalSource, context.getString(R.string.cc_inputs),
        plate = true, rowHeight = 38f).apply {
        isFocusable = false
        visibility = INVISIBLE
        setOnClickListener {
            if (grid && visibility == VISIBLE && !Kids.active && !moving && !LiteSettings.homeAppearanceLocked)
                host.activateShortcut(DesktopShortcut.Input)
        }
    }

    private val gridHeading = Ui.text(23f, 600).apply { setShadowLayer(Ui.px(5f), 0f, 1f, 0x71031025) }
    private val gridCaption = Ui.text(14f, 500).apply { setShadowLayer(Ui.px(5f), 0f, 1f, 0x91031025.toInt()) }

    private val gridBounds = RectF()
    internal var stillWeather: MagicWeatherLayer? = null
        set(value) {
            if (field === value) return
            field = value
            invalidate()
        }
    var sceneGlass: Bitmap? = null
        set(value) {
            field=value
            if (gridBlend>0f) invalidate()
        }
    private var gridBlend = 0f
    private var layerTarget = Float.NaN
    private var gridTransition: android.animation.ValueAnimator? = null

    // A returning sheet still contains real, visible rows. Hiding these on key-down
    // leaves the moving focus ring over an empty slot. Fade only the nearest two
    // rows, and touch distant tiles just once at the shelf boundary.
    private fun revealGridRows(t: Float) {
        if (oneRow && peek) return
        val alpha = gridRowAlpha(t)
        val edge = t <= 0f || gridBlend <= 0f
        if (!edge && alpha == gridRowAlpha(gridBlend)) return
        val first = COLS * shelfRows
        val visibleEnd = minOf(first + 2 * COLS, tiles.size)
        for (i in first until visibleEnd) {
            tiles[i].alpha = alpha
            if (names[i].visibility == VISIBLE) names[i].alpha = alpha * (if (i == focus) 1f else .7f)
        }
        if (edge) {
            val opacity = if (t > 0f) 1f else 0f
            for (i in visibleEnd until tiles.size) tiles[i].alpha = opacity
        }
    }

    private fun gridRowAlpha(t: Float): Float = (t / .4f).coerceIn(0f, 1f)

    /** The wallpaper remains visible until the blur covers it. A reversal continues in place. */
    private fun blendGrid(animate: Boolean, travel: Long) {
        gridTransition?.cancel()
        gridTransition = null
        if (!grid) host.inGrid(false)
        val end = if (grid) 1f else 0f
        fun drawAt(t: Float) {
            revealGridRows(t)
            gridBlend = t
            gridSource.alpha = DockSize.footer(t)
            if (!grid && gridSource.alpha == 0f) gridSource.visibility = INVISIBLE
            invalidate()
            if (grid && t >= 1f) host.inGrid(true)
        }
        if (!animate || gridBlend == end) { drawAt(end); return }
        gridTransition = android.animation.ValueAnimator.ofFloat(gridBlend, end).apply {
            duration = travel
            interpolator = CROSS
            addUpdateListener { drawAt(it.animatedValue as Float) }
            start()
        }
    }
    private val gridPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = PLATE_TINT }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child !== layer || gridBlend <= 0f) return super.drawChild(canvas, child, drawingTime)
        val saved = canvas.save()
        val limit = Ui.px(track.limit(-layer.translationY / Ui.px(1f)) - 3f)
        canvas.clipRect(0f, 0f, width.toFloat(), height + (limit - height) * DockSize.footer(gridBlend))
        return try { super.drawChild(canvas, child, drawingTime) } finally { canvas.restoreToCount(saved) }
    }

    override fun dispatchDraw(canvas: Canvas) {
        val saved = if (coveredBelow > 0) canvas.save() else 0
        if (coveredBelow > 0) canvas.clipRect(0, 0, width, height - coveredBelow)
        if (gridBlend < 1f) stillWeather?.let {
            val mark = canvas.save()
            canvas.scale(width / 1920f, height / 1080f)
            it.draw(canvas, 0L)
            canvas.restoreToCount(mark)
        }
        // Reuse the tiny wallpaper blur. No new screenshot or full-size layer per scroll.
        if (gridBlend > 0f) {
            gridPaint.alpha = (255 * DockSize.mist(gridBlend)).roundToInt()
            val frost = sceneGlass ?: Glass.frost.takeUnless { Kids.usesMagic }
            if (frost != null && !frost.isRecycled) {
                gridBounds.set(0f, 0f, width.toFloat(), height.toFloat())
                canvas.drawBitmap(frost, null, gridBounds, gridPaint)
            } else canvas.drawARGB(gridPaint.alpha, 25, 43, 83)
        }
        super.dispatchDraw(canvas)
        if (gridBlend > 0f) {
            gridCaption.alpha = (255f * DockSize.footer(gridBlend)).roundToInt()
            if (gridCaption.alpha > 0 && !Kids.active && !moving && !LiteSettings.homeAppearanceLocked)
                drawWithHanWeight(canvas, resources.getString(R.string.vista_help), Ui.px(TILE_MARGIN), height - Ui.px(24f), gridCaption)
        } else if (Kids.active) {
            val icon = if (Kids.elderHome) Glyph.HaloElderMode else Glyph.HaloChildMode
            val textId = if (Kids.elderHome) R.string.vista_senior else R.string.vista_child
            canvas.drawBitmap(Glyphs.image(icon, Ui.pxi(23f), Ui.WHITE, resources = resources), Ui.px(49f), Ui.px(30f), gridHeading)
            drawWithHanWeight(canvas, resources.getString(textId), Ui.px(82f), Ui.px(50f), gridHeading)
        }
        if (coveredBelow > 0) canvas.restoreToCount(saved)
    }

    /** The top-row tile Up left for the pill, to go back to; -1 for none. */
    private var pillFrom = -1

    /** The focused tile; [PILL] for the status pill. */
    private var focus = 0
    private var returnColumn = 0
    private var track = DockSize.Track(540f, 120f, 380f, 20f, 1, 120f, 0f)
    private var row = 0
    private var strip:FamilyStrip?=null
    fun bindAlbum(enabled:Boolean,refresh:()->Unit){
        if(!enabled || Kids.active || LiteSettings.homeAppearanceLocked || !FamilyAlbum.panorama(context)){
            strip?.let { it.bind("");removeView(it);strip=null;relayout() }
            return
        }
        val v=strip ?: FamilyStrip(context).also { strip=it;addView(it) }
        v.changed=refresh
        v.bind(FamilyAlbum.revision(context))
        val floor=Wallpapers.familyLayout().bottom
        val compact=!oneRow
        val (w,h)=FamilyStrip.size(floor,compact)
        v.layoutParams=LayoutParams(Ui.pxi(w.toFloat()),Ui.pxi(h.toFloat())).apply{
            leftMargin=Ui.pxi(TILE_MARGIN-5f)
            topMargin=Ui.pxi((minOf(floor,332)-h-4).toFloat())
        }
        v.visibility=if(grid) INVISIBLE else VISIBLE
        if(plateTop>0f)relayout()
    }
    private var grid = false
    private var moving = false
    internal val arrangingApps get() = moving
    /** Home's order when the move began, to find the slot the app ended on. */
    private var pendingApps: List<AppEntry>? = null
    private var paintedFocus = -1
    private var beforeMove: List<String> = emptyList()

    // The full app's GridMetrics, in canvas units; worked out again whenever Home or a choice changes.
    private val canvasH = Ui.canvasH
    private var oneRow = true
    private var peek = true
    private var hasPlate = true
    private var plateNames = false
    private var firstGap = 0f
    private var plateTop = 0f
    private var topRowY = canvasH - PITCH - 12f
    private var shelfLift = 0f
    /** The rows on the shelf, over the plate: the top row, and in two-row mode the second too. */
    private var shelfRows = 1
    /** How far the second row sits under the top row on the shelf in two-row mode. */
    private var shelfSecond = PITCH
    /** The large clock's top: up beside the pill when two rows would not fit under it. */
    private var clockY = CLOCK_Y
    /** As the full app's: the row above clears the status pill, which four a row would reach at 37%. */

    var apps: List<AppEntry> = emptyList()
        private set

    private fun replaceEntries(value: List<AppEntry>) {
        // Keep the 19 borrowed faces across key repeats. Entry labels and deeper rows do
        // not affect the mosaic. Drop references when the visible order or artwork changes.
        storyShelf?.let { shelf ->
            if (shelf.size != minOf(STORY_LIMIT, value.size) || shelf.indices.any {
                    shelf[it].name != value[it].key || shelf[it].back !== value[it].tile
                }) storyShelf = null
        }
        apps = value
    }

    // relayout calls showFocus during view construction. Initialize the callbacks first.
    private var nameHint: View? = null
    private var pendingLabel: TextView? = null
    private val hideNameHint = Runnable { TileNameHint.hide(nameHint); nameHint = null }
    private val showNameHint = Runnable {
        val caption = pendingLabel ?: return@Runnable
        val tile = tiles.getOrNull(focus) ?: return@Runnable
        if (!tile.isShown || !tile.lifted || names.getOrNull(focus) !== caption ||
            !caption.isShown || (caption.layout?.let { it.lineCount > 0 && it.getEllipsisCount(0) > 0 } != true) || moving) return@Runnable
        val location = IntArray(2)
        tile.getLocationInWindow(location)
        nameHint = TileNameHint.show(this, caption.text.toString(), location[0] + tile.width / 2f,
            location[1].toFloat(), location[1] + tile.height.toFloat(), Ui.px(15f))
        if (nameHint != null) handler.postDelayed(hideNameHint, TileNameHint.HOLD)
    }

    private fun cancelNameHint() {
        handler.removeCallbacks(showNameHint)
        handler.removeCallbacks(hideNameHint)
        pendingLabel = null
        hideNameHint.run()
    }

    init {
        clipChildren = false
        layer.clipChildren = false
        addView(layer, LayoutParams(Ui.screenW, Ui.screenH))
        layer.addView(plate, LayoutParams(Ui.screenW, 1))
        plate.visibility = INVISIBLE
        layer.addView(slidingFocus, LayoutParams(1, 1))
        slidingFocus.visibility = INVISIBLE
        shelfName.visibility = INVISIBLE
        layer.addView(shelfName, LayoutParams(Ui.screenW, Ui.pxi(DockNameBubble.HEIGHT)))

        topRight.orientation = LinearLayout.HORIZONTAL
        topRight.gravity = Gravity.CENTER_VERTICAL
        topRight.clipChildren = false
        topRight.addView(pill)
        wireButton(pill, null)
        addView(networkSpeed, LayoutParams(Ui.pxi(110f), Ui.pxi(19f), Gravity.TOP or Gravity.LEFT))
        addView(memoryPill, LayoutParams(Ui.pxi(72f), Ui.pxi(19f), Gravity.TOP or Gravity.LEFT))
        addView(topRight, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply {
            topMargin = Ui.pxi(28f)
            rightMargin = Ui.pxi(MARGIN)
        })
        hint.apply {
            setTextColor(Ui.WHITE)
            textPx(15f)
            typeface = Ui.font(500)
            text = context.getString(R.string.move_hint)
            setShadowLayer(Ui.px(4f), 0f, 0f, 0x99000000.toInt())
            visibility = INVISIBLE
        }
        addView(gridSource, LayoutParams(Ui.pxi(134f), Ui.pxi(38f), Gravity.RIGHT or Gravity.BOTTOM).apply {
            rightMargin = Ui.pxi(TILE_MARGIN)
            bottomMargin = Ui.pxi(12f)
        })
        addView(hint, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = Ui.pxi(28f)
        })
        updateCapacity(null)
        applySettings()
    }

    private fun wireButton(button: StatusPill, shortcut: DesktopShortcut?) {
        button.isFocusable = false
        button.contentDescription = context.getString(shortcut?.label ?: R.string.cc_title)
        button.setOnClickListener {
            if (!moving && iconActive && !iconCovered && !grid && iconTarget > 0f) {
                cancelInput()
                focus = PILL
                selectedShortcut = shortcut
                showFocus(animate = true)
                activateBar()
            }
        }
        button.isClickable = iconTarget > 0f
    }

    // Some TV remotes deliver Menu down without the corresponding up.
    private val menuFallback = Runnable {
        if (shortcutKeyDown == KeyEvent.KEYCODE_MENU) {
            shortcutKeyDown = null
            if (hasWindowFocus() && !moving && !onGridSource && strip?.browsing != true &&
                focus in apps.indices && focus in tiles.indices) {
                Sounds.key(KeyEvent.KEYCODE_MENU)
                host.openMenu(apps[focus], tiles[focus])
            }
        }
    }

    private var pressedTile = -1
    private fun pressTile(next: Int) {
        if (pressedTile == next) return
        val old = pressedTile
        pressedTile = next
        fun update(index: Int, ratio: Float) {
            val view = tiles.getOrNull(index) ?: return
            val zoom = if (index == focus) focusZoom(index) * ratio else 1f
            if (smooth) view.animate().scaleX(zoom).scaleY(zoom)
                .setDuration((if (ratio < 1f) timing.press else timing.release).toLong()).setInterpolator(EASE).start()
            else { view.scaleX = zoom; view.scaleY = zoom }
        }
        update(old, 1f)
        update(next, .965f)
    }

    private fun cancelInput() {
        pressTile(-1)
        removeCallbacks(menuFallback)
        press.reset()
        shortcutKeyDown = null
    }

    private var giftAvailable = false
    fun showGift(available: Boolean) {
        if (giftAvailable == available) return
        giftAvailable = available
        updateBar()
        updateSettingsIcon()
        requestLayout()
        invalidate()
    }

    private fun updateBar() {
        val next = when {
            Kids.active -> emptyList()
            giftAvailable -> LiteSettings.desktopShortcuts + DesktopShortcut.Gift
            else -> LiteSettings.desktopShortcuts
        }
        if (shortcuts == next) return
        shortcuts = next
        if (selectedShortcut !in shortcuts) selectedShortcut = null
        topRight.removeAllViews()
        for (shortcut in shortcuts) {
            val button = StatusPill(context, shortcut.glyph)
            if (shortcut == DesktopShortcut.Network) barNetwork?.let(button::updateNetwork)
            wireButton(button, shortcut)
            topRight.addView(button)
        }
        pill.alpha = 1f
        topRight.addView(pill)
        iconTarget = -1f
    }

    private fun activateBar() {
        val action = selectedShortcut
        if (action == null || Kids.active) host.openControlCenter() else host.activateShortcut(action)
    }

    /**
     * Takes up the choices in Personalize: the layout, the plate, the names, the clock and the
     * focus style. Cheap enough to call after any of them changes.
     */
    fun applySettings() {
        cancelInput()
        updateBar()
        configureSettingsIcon()
        slidingFocus.invalidate()
        val position = clockPosition
        clock.essentialsOnly = Kids.active
        clock.large = (Kids.elderHome || LiteSettings.largeClock) && position != 3
        clock.sizeMode = if (Kids.elderHome) 2 else LiteSettings.clockSizeMode
        clock.alignCenter = position == 2
        clock.alignRight = position == 1
        clock.compactStatus = position == 3
        clock.inlineAvatar = !Kids.active
        if (!LiteSettings.showDeviceCapacity) updateCapacity(null)
        clock.refresh()
        (clock.parent as? android.view.ViewGroup)?.removeView(clock)
        addView(clock, 1, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
            Gravity.TOP or when (position) { 2 -> Gravity.CENTER_HORIZONTAL; 1 -> Gravity.END; else -> Gravity.START }).apply {
            topMargin = Ui.pxi(clockTop(position))
            val inset = if (position == 2) MARGIN else TILE_MARGIN
            leftMargin = Ui.pxi(inset)
            rightMargin = Ui.pxi(inset)
        })
        relayout()
    }

    private fun relayout() {
        val sourceParams = gridSource.layoutParams as LayoutParams
        if (sourceParams.rightMargin != Ui.pxi(TILE_MARGIN)) {
            sourceParams.rightMargin = Ui.pxi(TILE_MARGIN)
            gridSource.layoutParams = sourceParams
        }
        // Another number of apps a row: the tiles take its size (their faces follow with the reload).
        val tileW = Ui.pxi(TILE_W + 2 * TILE_EXT)
        if (tiles.firstOrNull()?.layoutParams?.let { it.width != tileW || it.height != Ui.pxi(TILE_H + 2 * TILE_EXT) } == true) {
            for (t in tiles) t.layoutParams = t.layoutParams.apply { width = tileW; height = Ui.pxi(TILE_H + 2 * TILE_EXT) }
        }
        // placeName sizes each visible label below. Resetting every label here would
        // request a second layout for every measured Dock capsule.
        val rows = (apps.size + COLS - 1) / COLS
        // Keep translated rows inside their parent's touchable bounds (#1094, Mi TV 2).
        val layerHeight = Ui.screenH * 2 + Ui.pxi(PITCH) * rows
        if (layer.layoutParams.height < layerHeight) layer.layoutParams = layer.layoutParams.apply { height = layerHeight }
        oneRow = if (Kids.active) Kids.elderHome || rows <= 1 else LiteSettings.oneRowHome
        peek = !Kids.active && LiteSettings.peekNextRow
        hasPlate = (Kids.active || LiteSettings.homePlate) && apps.isNotEmpty()
        plate.refreshFinish()
        // Match the full app: selected-only keeps the original compact plate, without a caption band.
        plateNames = LiteSettings.showAllNames
        shelfRows = if (oneRow) 1 else 2
        val clockCeiling = if (clockPosition == 0 && settingsPosition == 0) LEFT_CLOCK_MIN_Y else CLOCK_Y
        val shelf = DockSize.Shelf(canvasH, TILE_H, LiteSettings.homeDockSize, oneRow,
            plateNames, peek, hasPlate, LiteSettings.largeClock, clockTop = clockCeiling)
        firstGap = shelf.gridOffset
        shelfSecond = shelf.second
        clockY = shelf.clockY
        val widest = DockSize.tileWidth(960f, 4, LiteSettings.homeDockSize)
        val bubbleRoom = if (LiteSettings.largeAppTitle)
            DockSize.bubbleRoom(widest, hasPlate, true, maxOf(TILE_H, widest * 9f / 16f)) else 0f
        val clearance = DockSize.headerClearance(0f, hasPlate, LiteSettings.dockWaveEnabled, TILE_W, TILE_H, bubbleRoom)
        val metricsBottom = positionDesktopHeader(shelf.top - maxOf(clearance, shelf.lift + 8f))
        plateTop = if (metricsBottom > 0 && apps.isNotEmpty())
            maxOf(shelf.top, metricsBottom / Ui.u + clearance) else shelf.top
        topRowY = plateTop + shelf.tileInset
        track = DockSize.Track(canvasH, PITCH, topRowY, shelf.tileInset, shelfRows, shelfSecond, firstGap)
        shelfLift = if (oneRow) 0f else shelf.lift + (plateTop - shelf.top)
        // The clock keeps a stable scale while the bubble travels through the row.
        val clockTop = (clock.layoutParams as LayoutParams).topMargin
        val limit = DockSize.headerClearance(shelfLift, hasPlate, LiteSettings.dockWaveEnabled, TILE_W, TILE_H, bubbleRoom)
        val albumLimit=if(clockPosition==0)strip?.let { (it.layoutParams as LayoutParams).topMargin-Ui.pxi(5f) } else null
        val scenic = clockPosition == 2 && Landscapes.quiet(Kids.effectiveWallpaper)
        val floor = if (scenic) minOf(plateTop - limit, Landscapes.SCENE_FLOOR) else plateTop - limit
        val room = minOf(Ui.px(floor),albumLimit?.toFloat() ?: Float.MAX_VALUE)-clockTop
        val fit = if ((scenic || albumLimit!=null || !oneRow || LiteSettings.largeAppTitle) && apps.isNotEmpty())
            (room / clock.preferredHeight.coerceAtLeast(1)).coerceIn(.1f, 1f) else 1f
        clock.pivotX = when (clockPosition) { 2 -> clock.preferredWidth / 2f; 1 -> clock.preferredWidth.toFloat(); else -> 0f }
        clock.pivotY = 0f
        clock.scaleX = fit
        clock.scaleY = fit
        val plateH = shelf.height
        val layoutHeight = Ui.pxi(plateH) + plate.waveHeadroom
        plate.layoutParams.height.let { h ->
            if (h != layoutHeight) plate.layoutParams = plate.layoutParams.apply { height = layoutHeight }
        }
        plate.translationY = Ui.px(plateTop) - plate.waveHeadroom
        plate.place(plateTop, plateH, hasPlate)
        place(animate = false)
        showFocus(animate = false, force = true)
    }

    private fun clockTop(position: Int): Float = when (position) {
        2 -> 89f
        3 -> if (settingsPosition == 0) LEFT_CLOCK_MIN_Y else 28f
        else -> if (settingsPosition == 0) maxOf(clockY, LEFT_CLOCK_MIN_Y) else clockY
    }

    private fun positionDesktopHeader(clockFloor: Float): Int {
        val clockPosition = this.clockPosition
        val compact = clockPosition == 3
        val scale = when (if (Kids.elderHome) 2 else LiteSettings.clockSizeMode) { 1 -> 1.2f; 2 -> 1.4f; else -> 1f }
        val alignment = Gravity.TOP or Gravity.END
        val inset = Ui.pxi(TILE_MARGIN)
        val gap = Ui.pxi(6f)
        val buttonWidth = Ui.pxi(40f)
        val barWidth = buttonWidth * (shortcuts.size + 1)
        val dockRight = Ui.screenW - inset
        val toolbarRightInset = inset - pill.restingGearRightInset
        val toolbarLeft = Ui.screenW - toolbarRightInset - barWidth
        val toolbarRight = toolbarLeft + barWidth
        val clockTop = Ui.pxi(when {
            compact -> 24f
            clockPosition == 2 && Landscapes.quiet(Kids.effectiveWallpaper) ->
                minOf(Landscapes.SCENE_TOP, if (oneRow) 89f else DockSize.centeredClockTop(clockFloor))
            clockPosition == 2 && !oneRow -> DockSize.centeredClockTop(clockFloor)
            else -> clockTop(clockPosition)
        })

        val memory = LiteSettings.deviceCapacityDisplay == DeviceCapacityDisplay.Compact && !Kids.elderHome
        val speed = LiteSettings.showHomeNetworkSpeed && !Kids.elderHome
        val memoryWidth = memoryPill.layoutParams.width
        val speedWidth = networkSpeed.layoutParams.width
        val metricHeight = memoryPill.layoutParams.height
        val oneLineWidth = (if (speed) speedWidth else 0) + (if (memory) memoryWidth else 0) +
            (if (speed && memory) gap else 0)
        val stack = speed && memory && dockRight - oneLineWidth < Ui.pxi(12f)
        val groupWidth = if (stack) maxOf(memoryWidth, speedWidth) else oneLineWidth
        val groupLeft = dockRight - groupWidth
        val groupHeight = if (stack) metricHeight * 2 + gap else metricHeight
        val greeting = if (clockPosition == 0 && groupWidth > 0 && !stack)
            clock.greetingGeometry(clock.preferredWidth)?.takeIf { inset + it.width + gap <= groupLeft }
        else null
        val top = Ui.pxi(89f)
        val occupied = mutableListOf(Rect(toolbarLeft, top, toolbarRight, top + buttonWidth))

        val clockParams = clock.layoutParams as LayoutParams
        // Keep the measured bounds clear of the toolbar even at the largest font size.
        val rightRoom = maxOf(inset, Ui.screenW - toolbarLeft + gap)
        val clockLeft = if (clockPosition == 2) rightRoom else inset
        val clockEnd = if (compact && groupWidth > 0) maxOf(rightRoom, Ui.screenW - groupLeft + gap)
            else rightRoom
        val clockWidth = minOf(clock.preferredWidth, (Ui.screenW - clockLeft - clockEnd).coerceAtLeast(1))
        val clockStart = when (clockPosition) { 2 -> (Ui.screenW - clockWidth) / 2; 1 -> Ui.screenW - clockEnd - clockWidth; else -> clockLeft }
        clockStartPx = clockStart
        clockTopPx = clockTop
        clockWidthPx = clockWidth
        val clockBottom = clockTop + clock.preferredHeight
        if (greeting == null) occupied += Rect(clockStart, clockTop, clockStart + clockWidth, clockBottom)
        else {
            val nextLineTop = clockTop + greeting.blockHeight
            occupied += Rect(clockStart, clockTop, clockStart + greeting.width, nextLineTop)
            occupied += Rect(clockStart, nextLineTop, clockStart + clockWidth, clockBottom)
        }

        fun normalized(l: Int, t: Int, r: Int, b: Int) = DesktopText.Area(
            l.toFloat() / Ui.screenW, t.toFloat() / Ui.screenH, r.toFloat() / Ui.screenW, b.toFloat() / Ui.screenH)
        toolbarArea = normalized(toolbarLeft, top, toolbarRight, top + buttonWidth)
        metricsArea = null
        var metricsBottom = 0
        if (groupWidth > 0) {
            val centeredTop = if (greeting != null) (clockTop + greeting.centerY).toInt() - groupHeight / 2 else Ui.pxi(44f) - groupHeight / 2
            val groupTop = belowOverlaps(Rect(groupLeft, centeredTop, dockRight, centeredTop + groupHeight), occupied, gap)
            if (memory) placeStatusMetric(memoryPill, dockRight - memoryWidth, groupTop)
            if (speed) {
                val right = dockRight - if (memory && !stack) memoryWidth + gap else 0
                val offset = if (stack) metricHeight + gap else 0
                placeStatusMetric(networkSpeed, right - speedWidth, groupTop + offset)
            }
            metricsBottom = groupTop + groupHeight
            metricsArea = normalized(groupLeft, groupTop, dockRight, metricsBottom)
        }

        if (clockParams.topMargin != clockTop || clockParams.leftMargin != clockLeft || clockParams.rightMargin != clockEnd) {
            clock.layoutParams = clockParams.apply {
                topMargin = clockTop
                leftMargin = clockLeft
                rightMargin = clockEnd
            }
        }

        val params = topRight.layoutParams as LayoutParams
        if (params.topMargin != top || params.gravity != alignment || params.leftMargin != inset || params.rightMargin != toolbarRightInset) {
            topRight.layoutParams = params.apply {
                gravity = alignment
                topMargin = top
                leftMargin = inset
                rightMargin = toolbarRightInset
            }
        }
        if (LiteSettings.desktopTextColor == DesktopText.AUTO || Landscapes.story(Wallpapers.selectedId)) {
            val areas = clock.textAreas(clockStart, clockTop, clockWidth)
            clockArea = areas.first
            weatherArea = areas.second.takeIf { LiteSettings.showWeather }
            val edge = sceneTextEdge(areas)
            if (storyEdge != edge) {
                storyEdge = edge
                if (Landscapes.story(Wallpapers.selectedId)) post { host.storyLayoutChanged() }
            }
        }
        updateWallpaperInk()
        return metricsBottom
    }

    private fun belowOverlaps(metric: Rect, occupied: List<Rect>, gap: Int): Int {
        var top = metric.top
        for (other in occupied.sortedBy { it.top }) {
            if (metric.left < other.right && other.left < metric.right &&
                top < other.bottom && other.top < top + metric.height()) {
                top = other.bottom + gap
            }
        }
        return top
    }

    private fun placeStatusMetric(pill: StatusMetricView, left: Int, top: Int) {
        val params = pill.layoutParams as LayoutParams
        if (params.topMargin != top || params.leftMargin != left) {
            pill.layoutParams = params.apply {
                topMargin = top
                leftMargin = left
            }
        }
    }

    /** The glass for the plate: the frosted wallpaper, tinted as the full app's PlateTint. */
    fun setGlass(frost: Bitmap?) {
        if (plate.updateGlass(frost)) shelfName.resetGlass()
        if (grid) invalidate()
    }

    /** Inspect laid-out children in layout and navigation tests without capturing artwork. */
    internal fun forEachVisibleTile(block: (View) -> Unit) {
        tiles.forEach { if (it.visibility == VISIBLE && it.width > 0) block(it) }
    }

    /** Shows [list], keeping the focus on the same app when it is still there. */
    fun setApps(list: List<AppEntry>) {
        if (moving) {
            pendingApps = list
            return
        }
        val focused = apps.getOrNull(focus)
        val focusedKey = focused?.key
        if (list.size == apps.size && list.indices.all { list[it].key == apps[it].key }) {
            if (focused?.component != list.getOrNull(focus)?.component) cancelInput()
            var labelChanged = false
            for (i in list.indices) {
                if (apps[i] === list[i]) continue
                tiles[i].entry = list[i]
                if (apps[i].tile !== list[i].tile) tiles[i].invalidate()
                if (apps[i].label != list[i].label) {
                    names[i].text = list[i].label
                    if (i < COLS * shelfRows && plateNames) placeName(i, i == focus, false)
                    if (i == focus) labelChanged = true
                }
            }
            val hadShelf = storyShelf != null
            val previous = apps
            replaceEntries(list)
            plate.refreshFinish(previous)
            // A batch of replacement icons does not move the lens or change the wave.
            if (labelChanged) shelfName.invalidate()
            if (!grid) updateAmbient(hadShelf && storyShelf == null)
            return
        }
        val newIndex = list.indexOfFirst { it.key == focusedKey }
        if (focus != PILL && (newIndex < 0 || list[newIndex].component != focused?.component)) cancelInput()
        val old = HashMap<String, Pair<TileView, TextView>>()
        for (i in tiles.indices) old[tiles[i].entry.key] = tiles[i] to names[i]
        tiles.clear()
        names.clear()
        for (app in list) {
            val (t, n) = old.remove(app.key) ?: (TileView(context) to nameView(context)).also { (t, n) ->
                layer.addView(t, 1, LayoutParams(Ui.pxi(TILE_W + 2 * TILE_EXT), Ui.pxi(TILE_H + 2 * TILE_EXT)))
                layer.addView(n, LayoutParams(Ui.pxi(TILE_W + 36f), Ui.pxi(24f)))
                t.setOnClickListener { tapped(tiles.indexOf(t), long = false) }
                t.setOnLongClickListener { tapped(tiles.indexOf(t), long = true); true }
            }
            t.entry = app
            t.invalidate()
            n.text = app.label
            tiles += t
            names += n
        }
        for ((t, n) in old.values) { layer.removeView(t); layer.removeView(n) }
        replaceEntries(list)
        if (focus != PILL) {
            focus = newIndex.takeIf { it >= 0 } ?: focus.coerceAtMost(list.size - 1).coerceAtLeast(0)
        }
        relayout()
    }

    /** Back to the first tile and the top, as after the Home key. */
    fun reset() {
        if (moving) finishMove()
        cancelInput()
        focus = 0
        place(animate = false)
        showFocus(animate = false)
    }

    private fun x(i: Int) = TILE_MARGIN + (i % COLS) * (TILE_W + GAP) +
        if (i >= COLS * shelfRows) 0f else DockSize.dockShift(i, apps.size, COLS, LiteSettings.iconShape, TILE_W, GAP, 960f)

    /** A row's top; below the top row, past the room for names on the plate while on the shelf. */
    private fun y(i: Int) = track.slot(i / COLS)


    private fun scrollFor(row: Int): Float {
        return track.target(row, (apps.size + COLS - 1) / COLS)
    }

    /**
     * Without hardware acceleration (4.x boxes with no GPU driver for it, Android-x86) every frame
     * of an animation is drawn by the CPU and the 150 ms ones come out as two or three frames.
     * There the focus and the scroll jump, so each key press costs one frame. Effects: Lite does
     * the same anywhere.
     */
    private val followMs get() = timing.follow(tempo.rapid(android.os.SystemClock.uptimeMillis())).toLong()
    private val smooth get() = timing != TvMotion.Off && LiteSettings.full(isHardwareAccelerated)
    private val glassMotion get() = smooth && !ResourceBudget.current.staticGlass(isHardwareAccelerated)


    private fun place(animate: Boolean, visibleThrough: Float = Float.POSITIVE_INFINITY) {
        val animateMove = animate && smooth
        val cols = COLS
        val width = TILE_W
        val gap = GAP
        val pitch = PITCH
        var ty = 0f
        tiles.forEachIndexed { i, t ->
            val column = i % cols
            if (column == 0) {
                val row = i / cols
                // Only a shelf transition supplies a finite bound. Beyond the first
                // viewport both layouts have identical slots, even during a fast repeat.
                if (visibleThrough.isFinite() && row >= shelfRows && row * pitch > canvasH + pitch) return
                ty = Ui.px(track.slot(row) - TILE_EXT)
            }
            val offset = if (i >= cols * shelfRows) 0f else
                DockSize.dockShift(i, apps.size, cols, LiteSettings.iconShape, width, gap, 960f)
            val tx = Ui.px(DockSize.TILE_INSET + column * (width + gap) + offset - TILE_EXT)
            t.moveToSlot(tx, ty, animateMove && ty <= visibleThrough)
        }
    }

    /** The rows below the shelf out of sight until Home scrolls to them: one row unless it peeks, two rows always. */
    private fun hiddenBelow(i: Int) = !grid && when {
        !oneRow -> i >= COLS * 2
        else -> !peek && i >= COLS
    }

    private fun focusZoom(index: Int): Float {
        val zoom = timing.zoom(index, COLS)
        if (!plateNames || index !in 0 until COLS * shelfRows) return zoom
        val style = LiteSettings.focusStyle
        return DockSize.captionZoom(zoom, TILE_H, style == FocusStyle.HighContrast)
    }

    private fun focusedCenter() = x(focus) + TILE_W / 2f +
        timing.shift(focus, COLS, TILE_W, focusZoom(focus))
    private var bubbleProgress = 1f
    private var bubbleMove: android.animation.ValueAnimator? = null
    private var bubbleSlot = -1
    private val hideBubble = Runnable { shelfName.visibility = INVISIBLE }
    private val revealBubble = Runnable {
        if (bubbleSlot >= 0 && windowToken != null) {
            shelfName.visibility = VISIBLE
            shelfName.invalidate()
        }
    }

    private fun refreshBubble(slot: Int) {
        handler.removeCallbacks(revealBubble)
        val burst = slot >= 0 && glassMotion && tempo.rapid(android.os.SystemClock.uptimeMillis())
        handler.removeCallbacks(hideBubble)
        if (slot != bubbleSlot) {
            bubbleMove?.cancel()
            bubbleProgress = 1f
            if (!burst && slot >= 0 && bubbleSlot >= 0 && shelfName.visibility == VISIBLE && glassMotion) {
                bubbleProgress = 0f
                bubbleMove = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = followMs
                    interpolator = android.view.animation.DecelerateInterpolator()
                    addUpdateListener { bubbleProgress = it.animatedValue as Float; shelfName.invalidate() }
                    start()
                }
            }
        }
        bubbleSlot = slot
        shelfName.visibility = if (slot >= 0 && !burst) VISIBLE else INVISIBLE
        if (burst) handler.postDelayed(revealBubble, 120L)
        if (slot >= 0) handler.postDelayed(hideBubble, DockSize.BUBBLE_HOLD_MS)
    }
    private var waveMove: android.animation.ValueAnimator? = null
    private var waveSlot = -1
    private var retract: android.animation.ValueAnimator? = null
    private val flatten = Runnable {
        if (plate.focusX != null) {
            if (!glassMotion) { plate.focusX = null; return@Runnable }
            retract = android.animation.ValueAnimator.ofFloat(1f, 0f).apply {
                duration = DockSize.WAVE_FADE_MS.toLong()
                addUpdateListener {
                    plate.strength = it.animatedValue as Float
                    if (plate.strength <= 0f) plate.focusX = null
                    plate.invalidate()
                }
                start()
            }
        }
    }
    private fun updateDockWave() {
        // Reuse the existing plate. Software-rendered TVs set the final position immediately.
        val visible = strip?.browsing!=true && !grid && !moving && iconActive && !iconCovered && windowVisibility == VISIBLE &&
            hasWindowFocus() && focus in apps.indices && focus < COLS
        val wave = LiteSettings.dockWaveEnabled && hasPlate
        val next = if (visible && wave) focus else -1
        if (waveSlot != next) {
            handler.removeCallbacks(flatten)
            retract?.cancel()
            retract = null
            waveSlot = next
            plate.strength = 1f
            waveMove?.cancel()
            waveMove = null
            val from = plate.focusX
            val to = if (next >= 0) Ui.px(focusedCenter()) else null
            if (glassMotion && from != null && to != null && from != to) {
                waveMove = android.animation.ValueAnimator.ofFloat(from, to).apply {
                    duration = followMs
                    interpolator = android.view.animation.DecelerateInterpolator()
                    addUpdateListener { plate.focusX = it.animatedValue as Float }
                    start()
                }
            } else plate.focusX = to
            if (next >= 0) handler.postDelayed(flatten, DockSize.WAVE_HOLD_MS)
        } else if (next >= 0 && plate.focusX != null && waveMove?.isRunning != true) {
            plate.focusX = Ui.px(focusedCenter())
        }
        val slot = if (visible && LiteSettings.largeAppTitle) focus else -1
        if (slot != bubbleSlot) refreshBubble(slot)
        if (slot >= 0) {
            shelfName.translationY = Ui.px(plateTop - DockSize.bubbleRoom(TILE_W, hasPlate, wave, TILE_H))
            shelfName.invalidate()
        }
    }

    private fun updateAmbient(layoutChanged: Boolean) {
        val index = focus.coerceIn(0, apps.lastIndex.coerceAtLeast(0))
        val ambient = apps.getOrNull(index)?.tile
        val moved = index != lastAmbientIndex
        lastAmbientIndex = index
        if (ambient !== lastAmbientTile) {
            lastAmbientTile = ambient
            host.ambientTileChanged(ambient)
        } else if (moved || layoutChanged) {
            // Shared placeholders still occupy different positions for the eyes and mosaic.
            host.storyLayoutChanged()
        }
    }

    internal fun bindStory(view: StoryView, pair: Boolean, position: Int,
                           weather: MagicAppView.Atmosphere?, playing: Boolean) {
        val index = focus.coerceIn(0,apps.lastIndex.coerceAtLeast(0))
        val offset = DockSize.dockShift(index, apps.size, COLS, LiteSettings.iconShape, TILE_W, GAP, 960f)
        val cursor = TILE_MARGIN + offset + (index%COLS)*(TILE_W+GAP) + TILE_W*.5f
        val tiles = if (pair) emptyList() else storyShelf ?: List(minOf(STORY_LIMIT, apps.size)) {
            val item = apps[it]
            StoryArt(item.key, item.tile)
        }.also { storyShelf = it }
        val extra = if (pair || index<tiles.size) null else apps.getOrNull(index)?.let { StoryArt(it.key,it.tile) }
        val dock = if (plateTop > 0f) (plateTop-shelfLift)/540f else .74f
        view.bind(pair,cursor*1.5f,if (extra==null) tiles else tiles+extra,minOf(index,tiles.size),
            false,position,dock,weather,smooth,playing,storyEdge)
    }

    private fun showFocus(animate: Boolean, force: Boolean = false) {
        for (i in 0 until topRight.childCount) {
            (topRight.getChildAt(i) as StatusPill).focusedLook = focus == PILL && shortcuts.getOrNull(i) == selectedShortcut
        }
        val ring = LiteSettings.focusStyle == FocusStyle.HighContrast
        val effects = glassMotion
        val newRow = if (focus == PILL) 0 else focus / COLS
        val newGrid = newRow >= if (oneRow) 1 else 2
        val gridChanged = newGrid != grid
        grid = newGrid
        strip?.let {
            if(grid || moving || Kids.active)it.browsing=false
            it.visibility=if(grid || moving || Kids.active) INVISIBLE else VISIBLE
        }
        if (!grid) updateAmbient(force)
        val canUseInputs = grid && !Kids.active && !moving && !LiteSettings.homeAppearanceLocked
        if (!canUseInputs) onGridSource = false
        val leavingGrid = !grid && gridBlend > .5f && !Kids.active && !moving && !LiteSettings.homeAppearanceLocked
        gridSource.visibility = if (canUseInputs || leavingGrid) VISIBLE else INVISIBLE
        gridSource.focusedLook = onGridSource
        if (gridChanged) {
            invalidate()
        }
        updateSettingsIcon()
        updateStatusMetrics()
        updateDockWave()
        if (focus in 0 until COLS) returnColumn = focus
        fun paintTile(i: Int) {
            val t = tiles.getOrNull(i) ?: return
            val on = !onGridSource && strip?.browsing!=true && i == focus
            val focusChanged = t.lifted != on
            t.lifted = on
            t.ring = ring
            if (on && force) t.invalidate()
            t.shadow = effects
            t.moving = on && moving
            // An explicit X pivot also disables Android's implicit Y centering before layout.
            val targetZoom = focusZoom(i)
            t.pivotY = t.layoutParams.height / 2f
            t.pivotX = Ui.px(TILE_EXT + TILE_W * (1 - DockSize.edge(i, COLS)) / 2f)
            val s = if (on) targetZoom else 1f
            if (animate && effects) {
                if (focusChanged) t.animate().scaleX(s).scaleY(s)
                    .setDuration(followMs).setInterpolator(EASE).start()
            } else {
                t.scaleX = s
                t.scaleY = s
            }
            t.alpha = when {
                i < COLS * shelfRows || (oneRow && peek) -> 1f
                i < COLS * (shelfRows + 2) -> gridRowAlpha(gridBlend)
                gridBlend > 0f -> 1f
                else -> 0f
            }
            placeName(i, on, ring)
        }
        if (!animate || force || moving || (gridChanged && Kids.active)) {
            tiles.indices.forEach(::paintTile)
        } else {
            // blendGrid owns row opacity. A page change only toggles the ordinary labels
            // below the shelf, not every tile's pivot, scale and measured capsule.
            if (gridChanged && plateNames && !(oneRow && peek)) {
                for (i in COLS * shelfRows until names.size) {
                    if (i != paintedFocus && i != focus) placeName(i, false, ring)
                }
            }
            paintTile(paintedFocus)
            if (focus != paintedFocus) paintTile(focus)
        }
        val focusedName = names.getOrNull(focus)?.takeIf {
            it.visibility == VISIBLE && it.text.length >= 4 && !moving && !onGridSource && strip?.browsing != true
        }
        if (pendingLabel !== focusedName || force) {
            cancelNameHint()
            pendingLabel = focusedName
            if (focusedName != null) handler.postDelayed(showNameHint, TileNameHint.DELAY)
        }
        paintedFocus = focus
        updateShelfFocus(animate)
        hint.visibility = if (moving) VISIBLE else INVISIBLE
        if (newRow != row || gridChanged || !animate || force) {
            row = newRow
            val lift = if (row > 0 && !grid) shelfLift else 0f
            // Two rows go into the grid a row further down; they scroll a row less, so the grid
            // opens as from one row, the first row whole at the top.
            val to = -Ui.px(scrollFor(if (grid) row - (shelfRows - 1) else 0) + lift)
            val top = if (grid) 0f else 1f
            val travel = if (animate && effects && gridChanged)
                timing.dockTravel(kotlin.math.abs((if (grid) 1f else 0f) - gridBlend),
                    tempo.rapid(android.os.SystemClock.uptimeMillis())).toLong() else 0L
            // Several rows share the first page. A second Down must not restart an
            // in-flight opening animation, but a reversal before frame one must cancel it.
            val retarget = gridChanged || force || to != layerTarget
            layerTarget = to
            if (animate && effects) {
                if (retarget) {
                    if (gridChanged || kotlin.math.abs(to - layer.translationY) >= .5f) {
                        layer.animate().translationY(to).setDuration(if (gridChanged) travel else timing.rowTravel(tempo.rapid(android.os.SystemClock.uptimeMillis())).toLong())
                            .setInterpolator(if (gridChanged) CROSS else EASE).start()
                    } else {
                        layer.animate().cancel()
                        layer.translationY = to
                    }
                }
                if (gridChanged) {
                    clock.animate().alpha(top).setDuration(timing.header.toLong()).setInterpolator(CROSS).start()
                    plate.alpha = 1f
                }
            } else {
                layer.animate().cancel()
                clock.animate().cancel()
                plate.animate().cancel()
                layer.translationY = to
                clock.alpha = top
                plate.alpha = 1f
            }
            if (gridChanged || !animate || force) blendGrid(animate && effects && gridChanged, travel)
        }
    }

    /**
     * The name under tile [i]: on the plate only with every name shown; the focused app's alone
     * otherwise, the others a little dimmer when all are shown. It sits just under the grown tile
     * and its frame.
     */
    private fun placeName(i: Int, on: Boolean, ring: Boolean) {
        val n = names[i]
        val onPlate = hasPlate && i < COLS * shelfRows
        val below = if (LiteSettings.largeAppTitle) grid || i >= COLS else !onPlate || plateNames
        val show = below && !hiddenBelow(i) && (Kids.active || on || LiteSettings.showAllNames) && !(on && moving)
        tiles[i].captionBelow = show
        n.visibility = if (show) VISIBLE else INVISIBLE
        if (!show) return
        val capsule = plateNames && i < COLS * shelfRows
        n.alpha = if (on || capsule) 1f else 0.7f
        val finish = if (!capsule) -1 else if (Kids.active || LiteSettings.plateStyle == 0) 0 else 1
        if (n.tag != finish) {
            n.tag = finish
            n.includeFontPadding = false
            n.textPx(if (capsule) 12f else 15f)
            n.gravity = if (capsule) Gravity.CENTER else Gravity.CENTER_HORIZONTAL
            @Suppress("DEPRECATION")
            n.setBackgroundDrawable(if (capsule) android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = Ui.px(12f)
                setColor(DockSize.captionFill(finish))
                setStroke(Ui.pxi(1f).coerceAtLeast(1), DockSize.captionRim(finish))
            } else null)
        }
        val pad = if (capsule) Ui.pxi(DockSize.LABEL_PADDING) else 0
        if (n.paddingLeft != pad) n.setPadding(pad, 0, pad, 0)
        val desired = if (capsule) minOf(Ui.pxi(TILE_W + 12f), kotlin.math.ceil(n.paint.measureText(n.text.toString())).toInt() + pad * 2 + 1)
            else Ui.pxi(TILE_W + if (LiteSettings.showAllNames) 12f else 36f)
        val height = Ui.pxi(if (capsule) DockSize.LABEL_HEIGHT else 24f)
        if (n.layoutParams.width != desired || n.layoutParams.height != height)
            n.layoutParams = n.layoutParams.apply { width = desired; this.height = height }
        var dy = TILE_H + if (capsule) DockSize.LABEL_GAP else if (on) 10f else 4f
        val zoom = focusZoom(i)
        if (on && capsule) dy += DockSize.captionTravel(TILE_H, zoom)
        if (on && !capsule) dy += TILE_H * (zoom - 1) / 2 + if (onPlate || !ring) 0f else (RING_GAP + RING_WIDTH) * zoom
        n.translationX = Ui.px(if (on) focusedCenter() else x(i) + TILE_W / 2) - n.layoutParams.width / 2f
        n.translationY = Ui.px(y(i) + dy)
    }

    private fun updateShelfFocus(animate: Boolean) {
        val app = apps.getOrNull(focus)
        val shown = strip?.browsing!=true && app != null && !onGridSource && !moving &&
            LiteSettings.focusStyle == FocusStyle.LiquidSlide
        val wasVisible = slidingFocus.visibility == VISIBLE
        slidingFocus.visibility = if (shown) VISIBLE else INVISIBLE
        slidingFocus.animate().cancel()
        if (!shown) return
        val zoom = focusZoom(focus)
        val pad = FocusOptics.padding(Ui.px(1f))
        val w = Ui.pxi(TILE_W * zoom) + 2 * pad
        val h = Ui.pxi(TILE_H * zoom) + 2 * pad
        if (slidingFocus.layoutParams.width != w || slidingFocus.layoutParams.height != h) {
            slidingFocus.layoutParams = slidingFocus.layoutParams.apply { width = w; height = h }
        }
        val tx = Ui.px(focusedCenter()) - w / 2f
        val ty = Ui.px(y(focus) + TILE_H / 2f) - h / 2f
        // Reordering an already-frontmost child forces another full layout on many firmwares.
        if (layer.getChildAt(layer.childCount - 1) !== slidingFocus) slidingFocus.bringToFront()
        if (animate && glassMotion && wasVisible) slidingFocus.animate().translationX(tx).translationY(ty)
            .setDuration(followMs).setInterpolator(EASE).start()
        else { slidingFocus.translationX = tx; slidingFocus.translationY = ty }
    }

    /** Only translate the cached glass frame while navigating. */
    private class GlassFocusView(context: Context) : View(context) {
        override fun onDraw(canvas: Canvas) {
            val dp = Ui.px(1f)
            val pad = FocusOptics.padding(dp)
            val w = width - 2 * pad
            val h = height - 2 * pad
            if (w <= 0 || h <= 0) return
            val frame = Shapes.focus(w, h, w * CORNER / TILE_W, dp, FocusOptics.Clear)
            canvas.drawBitmap(frame.image, 0f, 0f, null)
        }
    }

    val canUseAppKeys get() = !moving && !Kids.active && hasWindowFocus()

    fun onKey(e: KeyEvent): Boolean {
        val album=strip
        if(album!=null && album.visibility==VISIBLE && !Kids.active && !moving && !LiteSettings.homeAppearanceLocked){
            if(album.browsing){
                if(e.keyCode == KeyEvent.KEYCODE_MENU || album.handle(e))return true
                if(e.keyCode==KeyEvent.KEYCODE_DPAD_UP || e.keyCode==KeyEvent.KEYCODE_DPAD_DOWN || e.keyCode==KeyEvent.KEYCODE_BACK){
                    if(e.action==KeyEvent.ACTION_DOWN){
                        album.browsing=false
                        if(e.keyCode==KeyEvent.KEYCODE_DPAD_UP) step(-COLS) else showFocus(true,true)
                    }
                    return true
                }
            }else if(e.action==KeyEvent.ACTION_DOWN &&
                (e.keyCode==KeyEvent.KEYCODE_DPAD_UP && focus in 0 until COLS ||
                 e.keyCode==KeyEvent.KEYCODE_DPAD_DOWN && focus==PILL && apps.isNotEmpty())){
                cancelInput()
                if(focus==PILL) step(COLS)
                album.browsing=true
                showFocus(true,true)
                return true
            }
        }
        if (e.action == KeyEvent.ACTION_DOWN && e.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT)
            tempo.direction(e.eventTime, e.repeatCount > 0)
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 || e.keyCode == KeyEvent.KEYCODE_MENU && e.action == KeyEvent.ACTION_UP)
            removeCallbacks(menuFallback)
        if (e.action == KeyEvent.ACTION_DOWN && bubbleSlot >= 0) refreshBubble(bubbleSlot)
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 &&
            (e.keyCode == KeyEvent.KEYCODE_DPAD_UP || e.keyCode == KeyEvent.KEYCODE_MENU || e.keyCode == KeyEvent.KEYCODE_SETTINGS)) wakeSettingsIcon()
        if (e.action == KeyEvent.ACTION_DOWN) {
            if (!Press.isOk(e.keyCode)) press.reset()
            if (e.keyCode != shortcutKeyDown) shortcutKeyDown = null
        }
        val app = apps.getOrNull(focus)
        if (onGridSource) {
            if (press.onKey(e, click = { gridSource.performClick() }, longPress = {})) return true
            when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BACK -> {
                    if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && !e.isCanceled) {
                        onGridSource = false
                        showFocus(animate = true)
                    }
                    return true
                }
                // The tile index only records where to return from the input shortcut.
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MENU -> return true
            }
        }
        if (smooth && !moving && Press.isOk(e.keyCode) && e.action == KeyEvent.ACTION_DOWN &&
            e.repeatCount == 0 && app != null) pressTile(focus)
        else if (pressedTile >= 0) pressTile(-1)
        if (press.onKey(e, click = {
                when {
                    moving -> finishMove()
                    focus == PILL -> activateBar()
                    app?.folder != null -> host.openFolder(app)
                    app != null -> host.launch(app)
                }
            }, longPress = { if (focus != PILL && app != null && !moving) host.openMenu(app, tiles[focus]) })) return true
        when (e.keyCode) {
            KeyEvent.KEYCODE_BACK -> {
                // A panel or another window can consume the press and leave Home the release.
                if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) shortcutKeyDown = e.keyCode
                if (e.action == KeyEvent.ACTION_UP && shortcutKeyDown == e.keyCode) {
                    shortcutKeyDown = null
                    if (!e.isCanceled) back()
                }
                return true
            }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SETTINGS -> {
                if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0 && !e.isCanceled && !moving) {
                    shortcutKeyDown = e.keyCode
                    if (e.keyCode == KeyEvent.KEYCODE_MENU && app != null) postDelayed(menuFallback, 320L)
                }
                if (e.action == KeyEvent.ACTION_UP && shortcutKeyDown == e.keyCode) {
                    shortcutKeyDown = null
                    if (!e.isCanceled && !moving) {
                        if (e.keyCode == KeyEvent.KEYCODE_MENU && (focus == PILL || app != null)) Sounds.key(KeyEvent.KEYCODE_MENU)
                        if (e.keyCode == KeyEvent.KEYCODE_SETTINGS || focus == PILL) host.openControlCenter()
                        else if (app != null) host.openMenu(app, tiles[focus])
                    }
                }
                return true
            }
        }
        val dir = when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -1
            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            KeyEvent.KEYCODE_DPAD_UP -> -COLS
            KeyEvent.KEYCODE_DPAD_DOWN -> COLS
            else -> return false
        }
        if (e.action == KeyEvent.ACTION_DOWN) step(dir)
        return true
    }

    /**
     * A tap on a tile (a mouse or a touch screen) does what the full app's Pressable does: it takes
     * the focus there and opens the app, or its menu when held. Lite had no touch at all, and a
     * mouse only moved its pointer over Home (Mi TV 2, Android 4.4, issue #1094).
     */
    private fun tapped(i: Int, long: Boolean) {
        val app = apps.getOrNull(i) ?: return
        cancelInput()
        onGridSource = false
        if (moving) { if (i == focus) finishMove(); return }
        focus = i
        showFocus(animate = true)
        when {
            long -> host.openMenu(app, tiles[i])
            app.folder != null -> host.openFolder(app)
            else -> host.launch(app)
        }
    }

    /** Back: in the grid, to the top row; on the top row, the screensaver (tvOS) if chosen. */
    private fun back() {
        when {
            moving -> finishMove()
            focus == PILL -> { focus = 0; showFocus(animate = true) }
            row > 0 -> { focus = returnColumn.coerceIn(0, minOf(COLS, apps.size).coerceAtLeast(1) - 1); showFocus(animate = true) }
            LiteSettings.backStartsScreensaver -> host.startSaver()
        }
    }

    private fun step(dir: Int) {
        if (focus == PILL) {
            if (shortcuts.isNotEmpty() && (dir == -1 || dir == 1)) {
                val position = selectedShortcut?.let(shortcuts::indexOf) ?: shortcuts.size
                selectedShortcut = shortcuts.getOrNull((position + dir).coerceIn(0, shortcuts.size))
                showFocus(animate = true)
                return
            }
            if (apps.isEmpty()) return
            // Down, left and right go back to the top-row tile Up came from (issues #703, #1215);
            // without one, down and left go to the row's last tile and right to its first.
            val rowEnd = minOf(COLS, apps.size) - 1
            val to = when {
                dir == -COLS -> return
                pillFrom in 0..rowEnd -> pillFrom
                settingsPosition == 0 || dir == 1 -> 0
                else -> rowEnd
            }
            focus = to
            showFocus(animate = true)
            return
        }
        if (apps.isEmpty()) {
            if (dir == -COLS) {
                focus = PILL
                selectedShortcut = null
                showFocus(animate = true)
            }
            return
        }
        var to = focus + dir
        if (dir == -1 || dir == 1) {
            val wrapped = DockSize.horizontal(focus, apps.size, COLS, dir)
            if (wrapped == focus || (moving && wrapped != to)) return
            to = wrapped
        }
        if (dir == -COLS && to < 0) {
            if (moving) return
            pillFrom = focus
            selectedShortcut = null
            focus = PILL
            showFocus(animate = true)
            return
        }
        // Down onto a shorter last row lands on its last tile.
        if (dir == COLS && to >= apps.size) {
            if (focus / COLS == (apps.size - 1) / COLS) {
                if (grid && gridSource.visibility == VISIBLE && !moving) {
                    onGridSource = true
                    showFocus(animate = true)
                }
                return
            }
            to = apps.size - 1
        }
        if (moving) {
            val list = apps.toMutableList()
            tiles.add(to, tiles.removeAt(focus))
            names.add(to, names.removeAt(focus))
            list.add(to, list.removeAt(focus))
            replaceEntries(list)
            focus = to
            place(animate = true)
        } else {
            focus = to
        }
        showFocus(animate = true)
    }

    fun startMove(app: AppEntry) {
        focus = apps.indexOfFirst { it.key == app.key }.takeIf { it >= 0 } ?: return
        moving = true
        beforeMove = apps.map { it.key }
        press.reset()
        showFocus(animate = true)
    }

    private fun finishMove() {
        moving = false
        val key = apps.getOrNull(focus)?.key
        val target = beforeMove.getOrNull(focus)
        val latest = pendingApps
        pendingApps = null
        if (latest != null) setApps(latest)
        showFocus(animate = true, force = true)
        if (key != null && target != null && key != target &&
            apps.any { it.key == key } && apps.any { it.key == target }) host.moved(key, target)
    }

    /** The clock, redrawn once a minute on the minute and at no other time. */
    private val tick = object : Runnable {
        override fun run() {
            clock.refresh()
            host.minute()
            val now = System.currentTimeMillis()
            handler.postDelayed(this, 60_000 - now % 60_000 + 50)
        }
    }

    /** Starts the clock, or brings it up to date after the TV slept. */
    fun refreshClock() {
        handler.removeCallbacks(tick)
        tick.run()
    }

    fun pauseClock() { handler.removeCallbacks(tick) }

    override fun onDetachedFromWindow() {
        cancelNameHint()
        layerTarget = Float.NaN
        gridTransition?.cancel()
        gridTransition = null
        cancelInput()
        handler.removeCallbacks(tick)
        handler.removeCallbacks(iconHide)
        handler.removeCallbacks(flatten)
        retract?.cancel()
        waveMove?.cancel()
        waveMove = null
        waveSlot = -1
        refreshBubble(-1)
        topRight.animate().cancel()
        slidingFocus.animate().cancel()
        super.onDetachedFromWindow()
    }

    /**
     * The Liquid Glass plate under the top row (tvOS 26), the row's full width: the frosted
     * wallpaper behind it, tinted milky and cut to its outline with a lit edge, baked once.
     */
    private inner class PlateView(context: Context) : View(context) {
        private var clear = false
        private var finish: DockFinish? = null
        private var lastApps: java.lang.ref.WeakReference<List<AppEntry>>? = null
        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            refreshFinish()
        }
        private var lastColumns = 0
        private var lastTileWidth = 0f
        fun refreshFinish(previous: List<AppEntry>? = null) {
            val wanted = LiteSettings.plateStyle == 1 && !Kids.active
            val lit = wanted && glassMotion
            if (clear == wanted && lit == (finish != null)) {
                if (!lit) return
                if (lastColumns == COLS && lastTileWidth == TILE_W) {
                    val sampled = lastApps?.get()
                    if (apps === sampled) return
                    // Only a same-order update can pass previous. Reflections use row one only.
                    if (previous != null && previous === sampled &&
                        (0 until minOf(COLS, apps.size)).all { previous[it].tile === apps[it].tile }) {
                        lastApps = java.lang.ref.WeakReference(apps)
                        return
                    }
                }
            }
            clear = wanted
            shelfName.invalidate()
            lastApps = if (lit) java.lang.ref.WeakReference(apps) else null
            lastColumns = COLS
            lastTileWidth = TILE_W
            finish = if (lit) DockFinish(Ui.px(TILE_W), List(minOf(COLS, apps.size)) { i ->
                // Lite artwork is already a software tile. Read a single edge sample
                // when the shelf changes; never retain a second copy of its pixels.
                val tile = apps[i].tile
                val tint = if (tile.isRecycled || (android.os.Build.VERSION.SDK_INT >= 26 &&
                    tile.config == Bitmap.Config.HARDWARE)) 0xB0C6D9
                    else tile.getPixel(tile.width / 6, tile.height / 2)
                DockReflection(Ui.px(this@HomeView.x(i) + TILE_W / 2) - left, tint)
            }) else null
            rebake()
        }

        var glass: Bitmap? = null
            private set
        private var glassGeneration = 0
        private var lastRadius = -1f
        var strength = 1f
        var focusX: Float? = null
            set(value) {
                if (field == value) return
                field = value
                invalidate()
            }

        val waveHeadroom get() = Ui.pxi(20f * DockSize.scale(LiteSettings.homeDockSize))
        private var baked: Bitmap? = null
        private var neutral: Bitmap? = null
        private val wave = DockFocusWave()
        private val surface = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x14FFFFFF }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x42FFFFFF
            style = Paint.Style.STROKE
        }
        private val plateRect = RectF()
        private val left get() = Ui.px(TILE_MARGIN - PLATE_PAD_H)
        private val right get() = Ui.screenW - left
        private val radius get() = Ui.px(DockSize.plateRadius(LiteSettings.iconShape, LiteSettings.homeDockSize))
        private var top = 0f
        private var h = 0f

        /** Where the plate rests on screen, in canvas units: its glass comes from there. */
        fun place(top: Float, height: Float, shown: Boolean) {
            val next = if (shown) VISIBLE else INVISIBLE
            val corner = radius
            if (top == this.top && height == h && visibility == next && lastRadius == corner) return
            visibility = next
            this.top = top
            h = height
            lastRadius = corner
            rebake()
        }

        fun updateGlass(source: Bitmap?): Boolean {
            val generation = source?.generationId ?: 0
            if (glass === source && glassGeneration == generation) return false
            glass = source
            glassGeneration = generation
            rebake()
            return true
        }

        private fun rebake() {
            neutral = null
            baked = null
            invalidate()
            // Keep the borrowed source, never a full-width plate for a disabled or empty Dock.
            val g = glass?.takeUnless { clear } ?: return
            if (visibility != VISIBLE || h <= 0f) return
            val at = RectF(left, Ui.px(top), right, Ui.px(top + h))
            baked = Shapes.glass(g, Ui.screenW, Ui.screenH, at, radius, Ui.px(1.2f), PLATE_TINT, gutter = DOCK_GUTTER)
        }

        override fun onDraw(canvas: Canvas) {
            val frost = baked
            val center = focusX
            val drawTop = waveHeadroom.toFloat()
            if (center == null && frost == null && neutral == null && finish == null) {
                drawNeutral(canvas, left, drawTop, right, height.toFloat())
                return
            }
            val bitmap = frost ?: neutralPlate()
            wave.draw(canvas, bitmap, left, drawTop, right - left, height - drawTop,
                center ?: left, Ui.px(TILE_W), if (center == null) 0f else strength,
                alpha = if (frost != null) 214 else 255)
        }

        /** Follow App has no wallpaper. Leave the same clear sampling border around its plate. */
        private fun neutralPlate(): Bitmap = neutral ?: Bitmap.createBitmap(
            kotlin.math.ceil(right - left).toInt().coerceAtLeast(1) + 2 * DOCK_GUTTER,
            (height - waveHeadroom).coerceAtLeast(1) + 2 * DOCK_GUTTER, Bitmap.Config.ARGB_8888,
        ).also {
            val d = DOCK_GUTTER.toFloat()
            drawNeutral(Canvas(it), d, d, it.width - d, it.height - d)
            neutral = it
        }

        private fun drawNeutral(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float) {
            stroke.strokeWidth = Ui.px(1.2f)
            val inset = stroke.strokeWidth / 2f
            plateRect.set(left + inset, top + inset, right - inset, bottom - inset)
            val optics = finish
            if (optics != null) {
                val save = canvas.save()
                canvas.translate(left, top)
                plateRect.offset(-left, -top)
                optics.paint(canvas, Shapes.smoothRect(plateRect, radius), right - left, bottom - top, stroke.strokeWidth)
                canvas.restoreToCount(save)
                return
            }
            // Keep the old-device path one stroke wide with a clear centre.
            if (!clear) canvas.drawRoundRect(plateRect, radius, radius, surface)
            canvas.drawRoundRect(plateRect, radius, radius, stroke)
        }
    }

    /**
     * One tile: its face (the picture cut to the continuous outline, made at focused size), and
     * when focused the full app's baked shadow under it and, in the High Contrast focus style, its
     * ring around it, all inside the View's margin so the focus scale carries them.
     */
    class TileView(context: Context) : View(context) {
        // D-pad focus belongs to HomeView. Android 8+ otherwise promotes clickable tiles
        // to independent focus targets and paints a second rectangle on an unrelated slot.
        init { isFocusable = false }
        lateinit var entry: AppEntry
        private var slotX = Float.NaN
        private var slotY = Float.NaN

        internal fun moveToSlot(x: Float, y: Float, animated: Boolean) {
            // Compare destinations, not the current interpolated position. Rapid reversals can
            // arrive before frame one and must still supersede the pending move.
            if (animated) {
                if (x == slotX && y == slotY) return
                val animator = animate()
                if (x != slotX) animator.translationX(x)
                if (y != slotY) animator.translationY(y)
                animator.setDuration(TvMotion.Light.grid.toLong()).setInterpolator(EASE).start()
            } else {
                if (isHardwareAccelerated) animate().cancel()
                translationX = x
                translationY = y
            }
            slotX = x
            slotY = y
        }

        var captionBelow = false
            set(v) { if (field != v) { field = v; if (lifted) invalidate() } }
        var lifted = false
            set(v) { if (field != v) { field = v; invalidate() } }
        var moving = false
            set(v) { if (field != v) { field = v; invalidate() } }
        var ring = true
            set(v) { if (field != v) { field = v; invalidate() } }
        var shadow = true
            set(v) { if (field != v) { field = v; invalidate() } }
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val dst = Rect()
        private val tmp = RectF()

        override fun onDraw(canvas: Canvas) {
            val ext = Ui.pxi(TILE_EXT)
            val w = width - 2 * ext
            val h = height - 2 * ext
            dst.set(ext, ext, ext + w, ext + h)
            val light = LiteSettings.focusStyle == FocusStyle.Magic
            if (lifted && light) {
                val depth = Ui.px(MagicGlow.DEPTH.toFloat())
                val bottom = (ext + h).toFloat()
                tmp.set(ext.toFloat(), bottom - depth, (ext + w).toFloat(), bottom + depth)
                val glow = MagicGlow.image(entry.light, TILE_W, TILE_H, CORNER, captionBelow)
                canvas.drawBitmap(glow, null, tmp, paint)
            } else if (lifted && shadow) {
                val s = Shapes.shadow(w, h, Ui.px(CORNER), Ui.px(14f))
                val drop = Ui.px(12f)
                tmp.set(ext - s.ext, ext - s.ext + drop, ext + w + s.ext, ext + h + s.ext + drop)
                canvas.drawBitmap(s.image, null, tmp, paint)
            }
            canvas.drawBitmap(entry.tile, null, dst, paint)
            // The yellow frame of a tile being moved shows in either focus style.
            if (lifted && (moving || !light && (ring || LiteSettings.focusStyle == FocusStyle.Standard))) {
                val r = if (moving) Shapes.moveRing(w, h, Ui.px(CORNER), Ui.px(RING_GAP), Ui.px(RING_WIDTH), Ui.px(1f))
                else Shapes.focus(w, h, Ui.px(CORNER), Ui.px(1f),
                    when (LiteSettings.focusStyle) {
                        FocusStyle.Standard -> FocusOptics.Soft
                        FocusStyle.LiquidSlide -> FocusOptics.Clear
                        FocusStyle.Magic -> return
                        FocusStyle.HighContrast -> FocusOptics.Contrast
                    })
                tmp.set(ext - r.ext, ext - r.ext, ext + w + r.ext, ext + h + r.ext)
                canvas.drawBitmap(r.image, null, tmp, paint)
            }
        }
    }

    companion object {
        private const val STORY_LIMIT = 19
        const val PILL = -1
        /** Apps a row, from Personalize; the sizes below follow it, as the full app's GridMetrics. */
        val COLS get() = LiteSettings.homeColumns
        const val MARGIN = 86f
        private const val LEFT_CLOCK_MIN_Y = 76f
        val TILE_MARGIN get() = DockSize.tileInset(LiteSettings.iconShape)
        val GAP get() = DockSize.tileGap(960f, COLS, LiteSettings.homeDockSize, LiteSettings.iconShape)
        val TILE_W get() = DockSize.tileWidth(960f, COLS, LiteSettings.homeDockSize, LiteSettings.iconShape)
        val TILE_H get() = DockSize.tileHeight(TILE_W, LiteSettings.iconShape)
        val PITCH get() = TILE_H + 50f
        val FOCUS_SCALE get() = TvMotion.Light.dockZoom
        val CORNER get() = DockSize.corner(TILE_W, LiteSettings.iconShape)
        const val RING_GAP = 5f
        const val RING_WIDTH = 3f
        /** Room around a tile for its shadow and ring. */
        const val TILE_EXT = 36f
        val PLATE_PAD_H get() = TILE_MARGIN - DockSize.plateInset(LiteSettings.iconShape)
        /** Top of the large clock: the date's capitals, just under the status pill. */
        const val CLOCK_Y = 56f
        private val CROSS = android.view.animation.Interpolator { DockSize.cross(it) }
        private val EASE = DecelerateInterpolator(1.6f)

        /** An app's name under its tile: Type.Headline, centred, with the full app's soft shadow. */
        fun nameView(context: Context): TextView = object : LiteLabel(context) {
            private val bounds = Rect()
            private var lastText: CharSequence? = null
            private var lastSize = 0f
            private var lastWidth = 0
            override fun onDraw(canvas: Canvas) {
                if (background == null) { super.onDraw(canvas); return }
                if (text !== lastText || textSize != lastSize || lastWidth != width) {
                    lastText = text
                    lastSize = textSize
                    lastWidth = width
                    val lineLayout = layout
                    val label = text.toString()
                    // TextView retains the full string. Ignore hidden glyphs when centring.
                    val end = if (lineLayout != null && lineLayout.lineCount > 0 && lineLayout.getEllipsisCount(0) > 0)
                        lineLayout.getEllipsisStart(0).coerceIn(0, label.length) else label.length
                    bounds.setEmpty()
                    if (end > 0) paint.getTextBounds(label, 0, end, bounds)
                }
                val line = baseline
                val y = DockSize.captionBaseline(height, bounds.top, bounds.bottom, line) - line
                val save = canvas.save()
                canvas.translate(0f, y.toFloat())
                super.onDraw(canvas)
                canvas.restoreToCount(save)
            }
        }.apply {
            setTextColor(Ui.WHITE)
            textPx(15f)
            typeface = Ui.font(600)
            gravity = Gravity.CENTER_HORIZONTAL
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            setShadowLayer(Ui.px(4f), 0f, 0f, 0x99000000.toInt())
            visibility = INVISIBLE
        }
    }
}

/** The plate's tint: the frosted picture a little darker, lifted with white, so it reads as milky glass. The grid's background too. */
internal val PLATE_TINT = android.graphics.ColorMatrixColorFilter(floatArrayOf(
    0.62f, 0f, 0f, 0f, 8f,
    0f, 0.62f, 0f, 0f, 8f,
    0f, 0f, 0.62f, 0f, 8f,
    0f, 0f, 0f, 1f, 0f,
))
