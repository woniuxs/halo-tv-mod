package app.orchard.tv.ui.components

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import app.orchard.tv.R
import app.orchard.tv.settings.TvMotion
import app.orchard.tv.system.BackgroundCleaner
import app.orchard.tv.system.ResourceBudget
import java.util.concurrent.atomic.AtomicBoolean

/** A card requires a live PID in this user profile and an app the launcher can actually open. */
internal object TaskInventory {
    data class Row(val key: String, val pkg: String, val state: Int, val canReclaim: Boolean)

    fun rows(keys: Map<String, String>, snapshot: BackgroundCleaner.Snapshot, api: Int): List<Row> {
        val seen = HashSet<String>()
        return keys.mapNotNull { (key, pkg) ->
            val rank = snapshot.importance[pkg] ?: return@mapNotNull null
            // Visible and foreground activities are not background apps. A foreground
            // service (125), however, can play music in the background and stays protected.
            if ((rank != 125 && rank !in 201..499) || !seen.add(pkg)) return@mapNotNull null
            val reclaim = rank >= 400 && api < 34 && pkg in snapshot.safe
            val state = when {
                reclaim -> R.string.task_reclaim
                rank >= 400 -> R.string.task_cached
                else -> R.string.task_live
            }
            Row(key, pkg, state, reclaim)
        }
    }
}

/** Borrow only the current page of launcher artwork. No screenshots or launch history. */
internal class TaskCard(val key: String, val label: String, val back: Bitmap,
                        val front: Bitmap? = null, val area: RectF? = null)

internal fun showTaskPanel(
    context: Context, keys: Map<String, String>, eligible: Set<String>,
    includeUnreported: Boolean, card: (String) -> TaskCard?,
    allowed: () -> Boolean, system: (() -> Unit)?, details: (String) -> Unit, open: (String, RectF) -> Unit,
): Dialog {
    val app = context.applicationContext
    return TaskPanel(context, card, allowed, system, details, open,
        read = { TaskInventory.rows(keys, BackgroundCleaner.snapshot(app, keys.values.toSet(), eligible), Build.VERSION.SDK_INT) },
        clear = { packages, active -> BackgroundCleaner.request(app, packages, active) },
        attempt = { active -> BackgroundCleaner.tryClean(app, includeUnreported, active) }).show()
}

@Suppress("DEPRECATION")
internal class TaskPanel(
    private val context: Context,
    private val card: (String) -> TaskCard?,
    private val allowed: () -> Boolean,
    private val system: (() -> Unit)?,
    private val details: (String) -> Unit,
    private val open: (String, RectF) -> Unit,
    private val read: () -> List<TaskInventory.Row>,
    private val clear: (Set<String>, () -> Boolean) -> Int,
    private val attempt: (() -> Boolean) -> BackgroundCleaner.Attempt,
) {
    private val sheet = TvSheet(context)
    private val dialog = sheet.dialog
    private val main = Handler(Looper.getMainLooper())
    private val attached = AtomicBoolean(false)
    private val root = sheet.stack()
    private val heading = sheet.text(str(R.string.task_title), 31, bold = true)
    private val hint = sheet.text(str(R.string.task_hint), 16, sheet.muted)
    private val strip = sheet.stack(true)
    private val footer = sheet.stack(true)
    private val status = sheet.text("", 15, sheet.muted)
    private val pageSize = 4
    private var rows = emptyList<TaskInventory.Row>()
    private var selected = 0
    private var busy = false
    private var pressed: View? = null
    private val poll = Runnable { if (active() && !busy && pressed == null) refresh(silent = true) else schedule() }

    private fun str(id: Int) = context.getString(id)
    private fun px(n: Int) = sheet.px(n)
    private fun active() = attached.get() && dialog.isShowing && allowed()
    private fun schedule(delay: Long = 5000L) {
        main.removeCallbacks(poll)
        if (attached.get()) main.postDelayed(poll, delay)
    }

    // Compiled unchanged in Lite, which still supports API 14.
    @android.annotation.SuppressLint("ObsoleteSdkInt")
    fun show(): Dialog {
        root.setBackgroundDrawable(HaloSettingsMaterial.background())
        fun line(view: View, height: Int) = root.addView(view, LinearLayout.LayoutParams(px(880), px(height)))
        line(heading, 59)
        line(hint, 41)
        line(strip, 254)
        line(footer, 66)
        line(status, 48)
        strip.addView(ProgressBar(context), LinearLayout.LayoutParams(px(36), px(36)))
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                attached.set(false)
                main.removeCallbacksAndMessages(null)
            }
        })
        dialog.setContentView(root)
        dialog.window?.apply {
            setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
            if (Build.VERSION.SDK_INT >= 19) decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_FULLSCREEN
        }
        dialog.setOnKeyListener { _, code, e -> handleKey(code, e) }
        attached.set(true)
        dialog.show()
        dialog.window?.setLayout(-1, -1)
        refresh()
        return dialog
    }

    // A paired remote can follow a touch/air-mouse interaction without a touch-mode transition.
    private fun move(target: View?) {
        if (target == null || !target.isFocusable) return
        if (target.isInTouchMode) target.requestFocusFromTouch() else target.requestFocus()
    }

    private fun handleKey(code: Int, event: KeyEvent): Boolean {
        if (code == KeyEvent.KEYCODE_BACK) return false
        if (!active()) { dialog.dismiss(); return true }
        val focus = dialog.currentFocus
        val down = event.action == KeyEvent.ACTION_DOWN
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
            code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A) {
            // Neither the opening key-up nor a held OK may immediately open/clear an app.
            if (down && event.repeatCount == 0 && !busy) pressed = focus
            if (event.action == KeyEvent.ACTION_UP) {
                val target = pressed
                pressed = null
                if (target != null && target === focus && !busy && !event.isCanceled) target.performClick()
            }
            return true
        }
        if (code !in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) return false
        if (!down || busy) return true
        pressed = null
        val fromCard = focus?.parent === strip
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (event.repeatCount != 0) return true
                if (!fromCard) move(strip.getChildAt(selected % pageSize))
                else {
                    val task = rows.getOrNull(selected) ?: return true
                    if (task.canReclaim) refresh(listOf(task)) else status.setText(R.string.task_fallback)
                }
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (fromCard) move(footer.getChildAt(0))
            else -> {
                val delta = if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                if (fromCard) {
                    val next = selected + delta
                    if (next in rows.indices) {
                        val changePage = next / pageSize != selected / pageSize
                        selected = next
                        if (changePage) render() else move(strip.getChildAt(next % pageSize))
                    }
                } else move(footer.getChildAt(footer.indexOfChild(focus) + delta))
            }
        }
        return true
    }

    /** A manual action takes priority over pending refresh results. */
    private var polling = false
    private var revision = 0
    private fun refresh(
        targets: List<TaskInventory.Row> = emptyList(), silent: Boolean = false, manual: Boolean = false,
    ) {
        if (!active() || busy || (silent && polling)) return
        main.removeCallbacks(poll)
        val selectedPkgs = targets.filter { it.canReclaim && card(it.key) != null }.mapTo(linkedSetOf()) { it.pkg }
        if (targets.isNotEmpty() && selectedPkgs.isEmpty()) { status.setText(R.string.task_fallback); schedule(); return }
        if (silent) polling = true else {
            busy = true
            status.setText(if (!manual && selectedPkgs.isEmpty()) R.string.bing_loading else R.string.home_clean_busy)
        }
        val token = ++revision
        kotlin.concurrent.thread(name = "Halo-tasks") {
            if (!attached.get()) return@thread
            val legacy = if (manual) runCatching { attempt(attached::get) }
                .getOrDefault(BackgroundCleaner.Attempt(BackgroundCleaner.Outcome.Failed)) else null
            val count = legacy?.requested ?: if (selectedPkgs.isEmpty()) 0 else runCatching {
                clear(selectedPkgs, attached::get)
            }.getOrDefault(0)
            if (count > 0) android.os.SystemClock.sleep(260)
            if (!attached.get()) return@thread
            val result = runCatching { read() }
            main.post {
                if (silent) polling = false
                if (!active()) { dialog.dismiss(); return@post }
                if (token != revision) return@post
                busy = false
                val next = result.getOrDefault(emptyList())
                // Older TVs route the opening click through STREAM_MUSIC. Recheck once after
                // it decays, without ignoring genuine music or delaying the first frame.
                val retry = !manual && !silent && targets.isEmpty() && rows.isEmpty() && Build.VERSION.SDK_INT < 34 &&
                    next.none { it.canReclaim } && next.any { it.state == R.string.task_cached }
                schedule(if (retry) 680L else 5000L)
                if (silent && pressed != null) return@post
                if (silent && next == rows && result.isSuccess) return@post
                val keep = rows.getOrNull(selected)?.key
                val footerTag = dialog.currentFocus?.tag as? Int
                rows = next
                selected = rows.indexOfFirst { it.key == keep }.takeIf { it >= 0 } ?: selected.coerceAtMost(rows.lastIndex.coerceAtLeast(0))
                render(footerTag)
                status.text = when {
                    legacy != null -> attemptMessage(legacy)
                    result.isFailure -> str(R.string.task_unavailable)
                    count > 0 -> context.getString(R.string.home_clean_result, count)
                    targets.isNotEmpty() -> str(R.string.task_fallback)
                    Build.VERSION.SDK_INT >= 34 -> str(R.string.home_clean_unsupported)
                    else -> str(R.string.task_scope)
                }
            }
        }
    }

    private fun attemptMessage(result: BackgroundCleaner.Attempt) = when (result.outcome) {
        BackgroundCleaner.Outcome.Sent -> context.getString(R.string.home_clean_result, result.requested)
        BackgroundCleaner.Outcome.Empty -> str(R.string.task_try_empty)
        BackgroundCleaner.Outcome.Unsupported -> str(R.string.task_try_restricted)
        BackgroundCleaner.Outcome.Protected -> str(R.string.task_try_protected)
        BackgroundCleaner.Outcome.Failed -> str(R.string.task_try_failed)
        BackgroundCleaner.Outcome.Busy -> str(R.string.home_clean_busy)
    }

    private fun render(footerTag: Int? = null) {
        val anchor = selected
        strip.removeAllViews()
        footer.removeAllViews()
        val page = selected / pageSize
        val pages = (rows.size + pageSize - 1) / pageSize
        heading.text = if (pages <= 1) str(R.string.task_title) else
            context.getString(R.string.task_page, str(R.string.task_title), page + 1, pages)
        val normalHint = if (rows.isEmpty()) R.string.task_empty_nav else R.string.task_hint
        hint.setText(normalHint)
        rows.drop(page * pageSize).take(pageSize).forEachIndexed { index, task ->
            val item = card(task.key)
            if (item == null) {
                strip.addView(View(context), LinearLayout.LayoutParams(0,0))
            } else strip.addView(tile(item, task, page * pageSize + index),
                LinearLayout.LayoutParams(px(198), px(202)).apply { leftMargin = px(8); rightMargin = px(8) })
        }
        if (rows.isEmpty()) {
            val empty = sheet.text(str(R.string.task_empty), 18, sheet.muted, true)
            empty.setPadding(px(26), 0, px(26), 0)
            empty.setBackgroundDrawable(HaloSettingsMaterial.panel(px(32).toFloat()))
            strip.addView(empty, LinearLayout.LayoutParams(px(720), px(128)))
        }
        fun action(id: Int, width: Int, label: String = str(id), click: () -> Unit) {
            val v = sheet.button(label) { if (active() && !busy) click() }
            v.tag = id
            if (id == R.string.task_try) {
                v.setOnFocusChangeListener { _, focused ->
                    hint.setText(if (focused) R.string.task_try_hint else normalHint)
                }
            }
            v.maxLines = 2
            v.ellipsize = TextUtils.TruncateAt.END
            footer.addView(v, LinearLayout.LayoutParams(px(width), px(52)).apply {
                leftMargin = px(5); rightMargin = px(5)
            })
        }
        val safe = rows.filter { it.canReclaim }
        // Fit all six actions on the 880 dp row. Keep Refresh as the neutral
        // first focus on an empty list, even when the opening key is held.
        val compact = safe.isNotEmpty() && system != null
        if (safe.isNotEmpty()) action(R.string.task_all, if (compact) 184 else 196,
            context.getString(R.string.task_all,safe.size)) { refresh(safe) }
        action(R.string.task_refresh, if (compact) 112 else 138) { refresh() }
        action(R.string.task_try, if (compact) 132 else 148) { refresh(manual = true) }
        if (rows.isNotEmpty()) action(R.string.task_detail, if (compact) 140 else 178) {
            val current = rows.getOrNull(selected)
            if (current != null && card(current.key) != null) { dialog.dismiss(); details(current.pkg) }
        }
        if (system != null) action(R.string.task_system, if (compact) 146 else 180) { dialog.dismiss(); system.invoke() }
        action(R.string.halo_update_phone_back, if (compact) 90 else 108) { dialog.dismiss() }
        selected = anchor
        val target = (footerTag?.let { footer.findViewWithTag<View>(it) }
            ?: strip.getChildAt(selected % pageSize)?.takeIf { it.isFocusable } ?: footer.getChildAt(0))
        target.isFocusableInTouchMode = true
        target.requestFocus()
    }

    // Compiled unchanged in Lite, which still supports API 14.
    @android.annotation.SuppressLint("ObsoleteSdkInt")
    private fun tile(item: TaskCard, task: TaskInventory.Row, index: Int): View {
        val width = px(160)
        val height = px(90)
        val col = sheet.stack()
        val tile = FrameLayout(context)
        if (Build.VERSION.SDK_INT >= 21) {
            tile.setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                cornerRadius = px(23).toFloat()
            })
            tile.clipToOutline = true
        }
        fun image(bitmap: Bitmap, bounds: RectF) {
            if (bitmap.isRecycled) return
            val params = FrameLayout.LayoutParams((bounds.width() * width).toInt(), (bounds.height() * height).toInt())
            params.leftMargin = (bounds.left * width).toInt()
            params.topMargin = (bounds.top * height).toInt()
            tile.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_XY
                setImageBitmap(bitmap)
            }, params)
        }
        image(item.back, RectF(0f,0f,1f,1f))
        if (item.front != null && item.area != null) image(item.front, item.area)
        col.addView(tile, LinearLayout.LayoutParams(width,height))
        val title = sheet.text(item.label,18,bold = true)
        val badge = sheet.text(str(task.state),14,sheet.muted)
        title.maxLines = 1
        title.ellipsize = TextUtils.TruncateAt.END
        badge.maxLines = 2
        badge.ellipsize = TextUtils.TruncateAt.END
        col.addView(title, LinearLayout.LayoutParams(px(177),px(33)).apply { topMargin = px(12) })
        col.addView(badge, LinearLayout.LayoutParams(px(176),px(37)))
        val radius = px(32).toFloat()
        val idle = HaloSettingsMaterial.panel(radius)
        val activeColor = HaloSettingsMaterial.selection(radius)
        col.setBackgroundDrawable(idle)
        col.isFocusable = true
        col.filterTouchesWhenObscured = true
        col.contentDescription = str(R.string.task_open) + " " + item.label + "  " + str(task.state)
        if (Build.VERSION.SDK_INT >= 26) col.setDefaultFocusHighlightEnabled(false)
        col.setOnFocusChangeListener { _, on ->
            if (on) selected = index
            col.setBackgroundDrawable(if (on) activeColor else idle)
            title.setTextColor(if (on) Color.WHITE else sheet.ink)
            badge.setTextColor(if (on) Color.WHITE else sheet.muted)
            if (!ResourceBudget.current.staticGlass(col.isHardwareAccelerated)) {
                val scale = if (on) 1.04f else 1f
                col.animate().scaleX(scale).scaleY(scale).setDuration(TvMotion.Light.focus.toLong()).start()
            }
        }
        col.setOnClickListener {
            if (active() && !busy && card(item.key) != null) {
                val xy = IntArray(2)
                tile.getLocationOnScreen(xy)
                dialog.dismiss()
                open(item.key, RectF(xy[0].toFloat(), xy[1].toFloat(), (xy[0]+width).toFloat(), (xy[1]+height).toFloat()))
            }
        }
        return col
    }
}
