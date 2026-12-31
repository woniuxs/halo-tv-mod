package app.orchard.tv.system

import android.content.Context
import android.view.KeyEvent
import android.widget.Toast
import app.orchard.tv.R
import app.orchard.tv.ui.components.TvSheet

/** Only Home handles these. Never register a global key listener with the accessibility service. */
internal object RemoteAppKeys {
    private val digits = KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9
    private val colors = KeyEvent.KEYCODE_PROG_RED..KeyEvent.KEYCODE_PROG_BLUE
    private val buttons = digits.toList() + colors.toList()
    private val slots = 0..4

    // Preserve every existing binding, including users who assigned 4/5 in 5.x.
    internal fun resolve(saved: IntArray): IntArray {
        val keys = IntArray(slots.count()) { -1 }
        for (i in slots) {
            val code = saved.getOrNull(i) ?: continue
            if (code in buttons && code !in keys) keys[i] = code
        }
        for (i in slots) if (keys[i] == -1) {
            val preferred = KeyEvent.KEYCODE_1 + i
            keys[i] = if (preferred !in keys) preferred else buttons.first { it !in keys && it != KeyEvent.KEYCODE_0 }
        }
        return keys
    }
    @Volatile private var initialized = false
    @Synchronized private fun initialize(c: Context) {
        if (initialized) return
        val store = prefs(c)
        val old = IntArray(slots.count()) { store.getInt("code$it", -1) }
        val keys = resolve(old)
        if (!keys.contentEquals(old)) store.edit().apply {
            for (i in slots) putInt("code$i", keys[i])
        }.apply()
        initialized = true
    }
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("remote_app_keys", Context.MODE_PRIVATE)

    fun normalized(code: Int): Int? = when (code) {
        in digits, in colors -> code
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 ->
            code - KeyEvent.KEYCODE_NUMPAD_0 + KeyEvent.KEYCODE_0
        else -> null
    }

    private fun key(c: Context, slot: Int): Int {
        if (!initialized) initialize(c)
        return prefs(c).getInt("code$slot", KeyEvent.KEYCODE_1 + slot)
    }
    private fun app(c: Context, slot: Int) = prefs(c).getString("app$slot", null)
    fun assign(c: Context, slot: Int, code: Int, target: String?) {
        require(slot in slots && code in buttons)
        val editor = prefs(c).edit()
        // Swapping two assigned buttons also works when the five defaults are still in use.
        slots.firstOrNull { it != slot && key(c, it) == code }?.let {
            editor.putInt("code$it", key(c, slot))
        }
        editor.putInt("code$slot", code).putString("app$slot", target).apply()
    }

    fun handle(c: Context, event: KeyEvent, launch: (String) -> Boolean): Boolean {
        val code = normalized(event.keyCode) ?: return false
        if (TvInputSafety.controller(event)) return false
        if (!event.hasNoModifiers() || event.action == KeyEvent.ACTION_MULTIPLE) return false
        val target = app(c, slots.firstOrNull { key(c, it) == code } ?: return false) ?: return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !event.isCanceled && !launch(target)) {
            Toast.makeText(c, R.string.map_unavailable, Toast.LENGTH_SHORT).show()
        }
        return true
    }

    /** Leave the ordinary list available when a handset has no programmable keys. */
    fun capture(context: Context, page: Menu.Page, list: () -> Unit) {
        if (!page.captureKey) return list()
        val modal = TvSheet(context).ask(context.getString(R.string.sheet_key), context.getString(R.string.sheet_key_hint),
            page.title, R.drawable.ph_game_controller) { list() }

        var down: KeyEvent? = null
        modal.setOnKeyListener { _, _, event ->
            val code = normalized(event.keyCode)
            if (code == null || TvInputSafety.controller(event) || !event.hasNoModifiers()) false
            else {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && !event.isCanceled) {
                    down = KeyEvent(event)
                } else if (event.action == KeyEvent.ACTION_UP) {
                    val start = down
                    down = null
                    if (start != null && start.keyCode == event.keyCode && start.deviceId == event.deviceId &&
                        start.downTime == event.downTime && !event.isCanceled && modal.isShowing) {
                        modal.dismiss()
                        page.select(buttons.indexOf(code))
                    }
                }
                true
            }
        }
        // Cancel returns to this slot, as does the remote's Back key.
        modal.setOnCancelListener { page.back() }
    }

    /** Both renderers own the scrolling app list. */

    class Menu(
        private val c: Context,
        candidates: List<Pair<String, String>>,
        private val present: (Page) -> Unit,
    ) {
        class Page(
            val title: String,
            val rows: List<String>,
            val initial: Int,
            val checked: Int = -1,
            val hint: String? = null,
            val back: () -> Unit = {},
            val captureKey: Boolean = false,
            val select: (Int) -> Unit,
        )

        private val labels = candidates.distinctBy { it.first }.sortedBy { it.second }.toMap()
        private val names = c.resources.getStringArray(R.array.map_colors)
        private val ids = labels.keys.toList()
        private fun label(code: Int) = when (code) {
            in digits -> (code - KeyEvent.KEYCODE_0).toString()
            in colors -> names[code - KeyEvent.KEYCODE_PROG_RED]
            else -> "?"
        }

        fun overview(slot: Int = 0) {
            val rows = slots.map {
                val id = app(c, it)
                val name = if (id == null) c.getString(R.string.map_none) else labels[id] ?: c.getString(R.string.map_unavailable)
                label(key(c, it)) + "   ·   " + name
            }
            present(Page(c.getString(R.string.map_title), rows, slot, hint = c.getString(R.string.map_home)) { edit(it) })
        }

        private fun edit(slot: Int, option: Int = 0) {
            val rows = listOf(R.string.map_key, R.string.map_app, R.string.map_clear).map { c.getString(it) }
            present(Page(c.getString(R.string.map_title) + " · " + label(key(c, slot)), rows, option,
                back = { overview(slot) }) { action ->
                val back = { edit(slot, action) }
                when (action) {
                    0 -> {
                        val keys = buttons.map { code ->
                            val other = slots.firstOrNull { it != slot && key(c, it) == code && app(c, it) != null }
                            label(code) + if (other == null) "" else "   /   " + (labels[app(c, other)] ?: c.getString(R.string.map_unavailable))
                        }
                        val selected = buttons.indexOf(key(c, slot))
                        present(Page(rows[action], keys, selected, selected, back = back, captureKey = true) { index ->
                            assign(c, slot, buttons[index], app(c, slot))
                            edit(slot, 1)
                        })
                    }
                    1 -> if (ids.isEmpty()) {
                        Toast.makeText(c, R.string.map_unavailable, Toast.LENGTH_SHORT).show()
                        back()
                    } else {
                        val selected = ids.indexOf(app(c, slot))
                        present(Page(rows[action], labels.values.toList(), selected.coerceAtLeast(0), selected, back = back) { index ->
                            assign(c, slot, key(c, slot), ids[index])
                            overview(slot)
                        })
                    }
                    2 -> {
                        assign(c, slot, key(c, slot), null)
                        overview(slot)
                    }
                }
            })
        }
    }
}
