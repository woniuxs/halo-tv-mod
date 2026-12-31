package app.orchard.tv.lite

import android.app.AlertDialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

private fun quizOptionPicker(
    context: Context, title: Int, options: List<Pair<Int, Int>>, current: Int, save: (Int) -> Unit,
): AlertDialog = quizChoiceDialog(context, title, options.map { it.first to context.getString(it.second) }, current, save)

private fun quizNumberPicker(context: Context, title: Int, maximum: Int, current: Int, save: (Int) -> Unit): AlertDialog =
    quizChoiceDialog(context, title, (1..maximum).map { it to it.toString() }, current, save)

private fun quizChoiceDialog(context: Context, title: Int, options: List<Pair<Int, String>>, current: Int,
                             save: (Int) -> Unit): AlertDialog {
    val checked = options.indexOfFirst { it.first == current }
    val dialog = AlertDialog.Builder(context, HaloSettingsMaterial.dialogTheme)
        .setTitle(emphasizeHan(context.getText(title)))
        .setSingleChoiceItems(options.map { emphasizeHan(it.second) }.toTypedArray(), checked) { view, index ->
            save(options[index].first)
            view.dismiss()
        }
        .setNegativeButton(android.R.string.cancel, null)
        .show().also { HaloSettingsMaterial.styleDialog(it) }
    dialog.listView.requestFocus()
    dialog.listView.setSelection(checked.coerceAtLeast(0))
    return dialog
}

/** "1 h 30 min" in the interface's language, as the full app's durationText. */
fun durationText(context: Context, ms: Long): String {
    val minutes = ((ms + 30_000L) / 60_000L).toInt().coerceAtLeast(0)
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> context.getString(R.string.kids_m, m)
        m == 0 -> context.getString(R.string.kids_h, h)
        else -> context.getString(R.string.kids_hm, h, m)
    }
}

private fun clockText(ms: Long): String {
    val c = java.util.Calendar.getInstance().apply { timeInMillis = ms }
    return "%d:%02d".format(c.get(java.util.Calendar.HOUR_OF_DAY), c.get(java.util.Calendar.MINUTE))
}

/** Control Center's line about the day, as the full app's kidsTimeLine. */
fun kidsTimeLine(context: Context): String? {
    if (Kids.kind == KidsKind.Elders) return null
    val now = System.currentTimeMillis()
    val usage = Kids.usage
    if (usage.allowUntil > now) return context.getString(R.string.cc_kids_allowed_until, clockText(usage.allowUntil))
    val limit = Kids.limitToday(now)
    if (limit == 0) return context.getString(R.string.cc_kids_no_limit, durationText(context, usage.usedMs))
    return context.getString(R.string.cc_kids_left, durationText(context, (limit * 60_000L - usage.usedMs).coerceAtLeast(0)))
}

private val DAY_MINUTES = listOf(0, 30, 60, 90)
private val END_MINUTES = listOf(0, 20 * 60, 21 * 60)
private val BREAKS = listOf(0, 10, 30, 45)

/**
 * Setting up Kids and Elders mode, as the full app's KidsSetupSheet but in one column, Lite's way:
 * who it is for and the limits as rows of chips, then Start, then every app as a row to pick (a
 * number says its place on the mode's Home).
 */
class KidsSetup(
    context: Context,
    close: () -> Unit,
    private val candidates: List<AppEntry>,
    private val kind: KidsKind,
    private val onStart: () -> Unit,
) : Sheet(context, close) {
    private val col = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(Ui.pxi(12f), Ui.pxi(12f), Ui.pxi(12f), Ui.pxi(24f))
    }
    private val note = note(context, "")
    // Before init, which builds the rows.
    private val hints = HashMap<Control, String?>()

    init {
        @Suppress("DEPRECATION")
        setBackgroundDrawable(HaloSettingsMaterial.background())
        val panelH = Ui.screenH - Ui.pxi(52f)
        val panel = FrameLayout(context)
        addView(panel, LayoutParams(Ui.pxi(830f).coerceAtMost(Ui.screenW - Ui.pxi(42f)), panelH, Gravity.CENTER))
        val viewportView = Viewport(context)
        panel.addView(viewportView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
            leftMargin = Ui.pxi(28f - 12f); rightMargin = Ui.pxi(28f - 12f); topMargin = Ui.pxi(24f - 12f)
        })
        viewportView.addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        scroller = col
        viewport = panelH - Ui.pxi(12f)
        onFocusMoved = { c -> note.text = hints[c] ?: "" }
        build()
        focusFirst()
    }

    private fun rebuild() {
        val (r, c) = position
        build()
        focusFirst(r, c)
    }

    private fun string(id: Int) = context.getString(id)

    private fun build() {
        col.removeAllViews()
        clearRows()
        hints.clear()
        val kids = kind == KidsKind.Kids
        val allowed = Kids.allowedFor(kind)
        val rules = Kids.rules
        col.addView(context.label(string(if (kids) R.string.settings_children else R.string.settings_elders),
            26f, 700, display = true, spacingEm = -0.015f))
        col.addView(context.label(string(if (kids) R.string.kids_kind_kids_hint else R.string.kids_kind_elders_hint), 13f, 500, HaloSettingsMaterial.muted).apply { setSingleLine(false); maxLines = 3 },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.pxi(4f); bottomMargin = Ui.pxi(12f) })

        val desktop = Kids.desktop
        if (!kids) choices(R.string.elder_lock_desktop, string(R.string.elder_lock_hint),
            listOf(false to string(R.string.st_off), true to string(R.string.st_on)), desktop.locked) {
            Kids.chooseDesktop(desktop.copy(locked = it))
        }
        if (kids || !desktop.locked) {
            choices(if (kids) R.string.kids_dock_count else R.string.family_dock_columns, null, FamilyDesktop.COLUMNS.map { it to it.toString() },
                desktop.columns(!kids)) { Kids.chooseDesktop(desktop.withColumns(!kids, it)) }
            if (!kids) choices(R.string.elder_wallpaper, null,
                listOf(true to string((if (desktop.pets) R.string.land_duo else R.string.elder_follow_app)), false to string(R.string.elder_main_wallpaper)), desktop.followApp) {
                Kids.chooseDesktop(desktop.copy(followApp = it))
            }
        }
        if (kids) {
        val blockHint = if (android.os.Build.VERSION.SDK_INT < 21 || LiteHomeGuard.connected()) R.string.kids_block_hint else R.string.kids_block_no_guard
        choices(R.string.kids_block, string(blockHint),
            listOf(true to string(R.string.kids_block_on), false to string(R.string.kids_block_off)), Kids.blockOthersFor(kind)) { Kids.chooseBlockOthers(it, kind) }
        val minutesHint = string(R.string.kids_minutes_hint)
        choices(R.string.kids_weekday, minutesHint, (DAY_MINUTES + -1).map { it to if (it == -1) string(R.string.halo_kids_custom) else if (it == 0) string(R.string.kids_no_limit) else it.toString() }, if (rules.weekdayMinutes in DAY_MINUTES) rules.weekdayMinutes else -1) {
            if (it == -1) { customKidsTime(context, string(R.string.kids_weekday), rules.weekdayMinutes, false) { value -> Kids.chooseRules(Kids.rules.copy(weekdayMinutes = value)); rebuild() }; return@choices }
            Kids.chooseRules(Kids.rules.copy(weekdayMinutes = it))
        }
        choices(R.string.kids_weekend, minutesHint, (DAY_MINUTES + -1).map { it to if (it == -1) string(R.string.halo_kids_custom) else if (it == 0) string(R.string.kids_no_limit) else it.toString() }, if (rules.weekendMinutes in DAY_MINUTES) rules.weekendMinutes else -1) {
            if (it == -1) { customKidsTime(context, string(R.string.kids_weekend), rules.weekendMinutes, false) { value -> Kids.chooseRules(Kids.rules.copy(weekendMinutes = value)); rebuild() }; return@choices }
            Kids.chooseRules(Kids.rules.copy(weekendMinutes = it))
        }
        choices(R.string.kids_latest, context.getString(R.string.kids_latest_hint, KidsTime.clock(rules.startMinute)),
            (END_MINUTES + -1).map { it to if (it == -1) string(R.string.halo_kids_custom) else if (it == 0) string(R.string.kids_no_limit) else KidsTime.clock(it) }, if (rules.endMinute in END_MINUTES) rules.endMinute else -1) {
            if (it == -1) { customKidsTime(context, string(R.string.kids_latest), rules.endMinute, true) { value -> val next = Kids.rules.copy(endMinute = value); Kids.chooseRules(if (next.valid) next else next.copy(startMinute = KidsTime.DEFAULT_START.coerceAtMost(value - 1))); rebuild() }; return@choices }
            val next = Kids.rules.copy(endMinute = it)
            Kids.chooseRules(if (next.valid) next else next.copy(startMinute = KidsTime.DEFAULT_START))
        }
        choices(R.string.family_session_action, null,
            listOf(1 to string(R.string.family_session_quiz), 0 to string(R.string.family_session_rest)),
            if (rules.breakRequiresQuiz) 1 else 0, opensPicker = { it == 1 }) {
            if (it == 1) quizRenewalPicker(context, Kids.rules.quizDailyLimit) { limit ->
                Kids.chooseRules(Kids.rules.copy(breakRequiresQuiz = true, quizDailyLimit = limit))
                rebuild()
            } else Kids.chooseRules(Kids.rules.copy(breakRequiresQuiz = false))
        }
        val intervalLabel = if (rules.breakRequiresQuiz) R.string.quiz_interval else R.string.family_session_minutes
        choices(intervalLabel, null,
            (BREAKS + -1).map { it to if (it == -1) string(R.string.halo_kids_custom) else if (it == 0) string(R.string.st_off) else it.toString() }, if (rules.breakEvery in BREAKS) rules.breakEvery else -1) {
            if (it == -1) {
                customKidsTime(context, string(intervalLabel), rules.breakEvery, false) { value ->
                    Kids.chooseRules(Kids.rules.copy(breakEvery = value))
                    rebuild()
                }
            } else Kids.chooseRules(Kids.rules.copy(breakEvery = it))
        }
        if (!rules.breakRequiresQuiz) {
            val restChoices = listOf(0, 5, 10, 15, 30)
            choices(R.string.family_rest_minutes, null, (restChoices + -1).map {
                it to when (it) { -1 -> string(R.string.halo_kids_custom); 0 -> string(R.string.st_off); else -> it.toString() }
            }, rules.breakMinutes.takeIf { it in restChoices } ?: -1) {
                if (it == -1) {
                    customKidsTime(context, string(R.string.family_rest_minutes), rules.breakMinutes, false, maxMinutes = 120) { value ->
                        Kids.chooseRules(Kids.rules.copy(breakMinutes = value))
                        rebuild()
                    }
                } else Kids.chooseRules(Kids.rules.copy(breakMinutes = it))
            }
        } else {
            choices(R.string.quiz_daily_limit, null,
                listOf(Unit to (quizRenewalLabel(context, rules.quizDailyLimit) + "  ›")), Unit, opensPicker = { true }) {
                quizRenewalPicker(context, Kids.rules.quizDailyLimit) { limit ->
                    Kids.chooseRules(Kids.rules.copy(quizDailyLimit = limit))
                    rebuild()
                }
            }
            val rewardChoices = listOf(10, 30, 60)
            choices(R.string.quiz_reward_max, null, (rewardChoices + -1).map {
                it to when {
                    it != -1 -> it.toString()
                    Kids.quizRewardMax !in rewardChoices -> "${Kids.quizRewardMax}  ›"
                    else -> string(R.string.halo_kids_custom)
                }
            }, Kids.quizRewardMax.takeIf { it in rewardChoices } ?: -1) {
                if (it == -1) customKidsTime(context, string(R.string.quiz_reward_max), Kids.quizRewardMax, false, maxMinutes = 120) { value ->
                    Kids.chooseQuizRewardMax(value); rebuild()
                } else Kids.chooseQuizRewardMax(it)
            }
            choices(R.string.quiz_question_count, null,
                listOf(Unit to "${Kids.quizQuestionCount}  ›"), Unit, opensPicker = { true }) {
                quizNumberPicker(context, R.string.quiz_question_count, QuizRenewals.MAX_QUESTIONS, Kids.quizQuestionCount) {
                    Kids.chooseQuizFormat(it, Kids.quizPassCount)
                    rebuild()
                }
            }
            choices(R.string.quiz_pass_count, null,
                listOf(Unit to "${Kids.quizPassCount}  ›"), Unit, opensPicker = { true }) {
                quizNumberPicker(context, R.string.quiz_pass_count, Kids.quizQuestionCount, Kids.quizPassCount) {
                    Kids.chooseQuizFormat(Kids.quizQuestionCount, it)
                    rebuild()
                }
            }
            choices(R.string.quiz_stage, null,
                listOf(Unit to (string(QuizOptions.stageLabel(Kids.quizStage)) + "  ›")), Unit, opensPicker = { true }) {
                quizOptionPicker(context, R.string.quiz_stage, QuizOptions.stages, Kids.quizStage) {
                    Kids.chooseQuizStage(it)
                    rebuild()
                }
            }
            choices(R.string.quiz_subject, null,
                listOf(Unit to (string(QuizOptions.subjectLabel(Kids.quizSubject)) + "  ›")), Unit, opensPicker = { true }) {
                quizOptionPicker(context, R.string.quiz_subject, QuizOptions.subjectsFor(Kids.quizStage), Kids.quizSubject) {
                    Kids.chooseQuizSubject(it)
                    rebuild()
                }
            }
            col.addView(context.label(string(R.string.parent_quiz_hint), 14f, 400))
        }
        val explanation = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.pxi(16f), Ui.pxi(12f), Ui.pxi(16f), Ui.pxi(12f))
            @Suppress("DEPRECATION")
            setBackgroundDrawable(fixedSettingsPlate(HaloSettingsMaterial.rowRadius, HaloSettingsMaterial.surface))
            addView(context.label(string(R.string.quiz_rules_help_title), 16f, 600))
            addView(note(context, string(R.string.quiz_rules_help)).apply { maxLines = Int.MAX_VALUE })
        }
        col.addView(explanation, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.pxi(10f) })
        } else {
            choices(R.string.kids_break, null, listOf(0, 30, 45, 60, -1).map {
                it to when (it) { -1 -> string(R.string.halo_kids_custom); 0 -> string(R.string.st_off); else -> it.toString() }
            }, Kids.elderReminderMinutes.takeIf { it in listOf(0, 30, 45, 60) } ?: -1) {
                if (it == -1) customKidsTime(context, string(R.string.kids_break), Kids.elderReminderMinutes, false) { value ->
                    Kids.chooseElderReminder(value); rebuild()
                } else Kids.chooseElderReminder(it)
            }
        }
        if (kids) choices(R.string.voice_title, null,
            listOf(Unit to (string(R.string.voice_brief) + "  ›")), Unit, opensPicker = { true }) {
            VoicePacks.manage(context, Kids.quizStage)
        }
        note.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.pxi(34f))
        note.setPadding(Ui.pxi(16f), Ui.pxi(6f), Ui.pxi(16f), 0)
        col.addView(note)

        val actions = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val start = Chip(context, string(if (kids) R.string.kids_start_kids else R.string.kids_start_elders), { false }, if (kids) Glyph.Kids else Glyph.Elders).apply {
            action = { if (allowed.isNotEmpty()) onStart() }
        }
        actions.addView(start)
        val controls = arrayListOf<Control>(start)
        hints[start] = if (allowed.isEmpty()) string(if (candidates.isEmpty()) R.string.kids_loading else R.string.kids_pick_first) else null
        if (Kids.enabled && Kids.kind == kind && allowed.isNotEmpty()) {
            val off = Chip(context, string(R.string.kids_turn_off), { false }).apply { action = { Kids.chooseEnabled(false); rebuild() } }
            actions.addView(off, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = Ui.pxi(10f) })
            controls += off
        }
        col.addView(actions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = Ui.pxi(4f) })
        row(*controls.toTypedArray())

        col.addView(context.label(context.getString(R.string.kids_apps, allowed.size), 15f, 600),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.pxi(22f); leftMargin = Ui.pxi(4f) })
        col.addView(note(context, string(if (!kids && desktop.locked) R.string.elder_lock_hint else R.string.kids_apps_hint)),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.pxi(4f); bottomMargin = Ui.pxi(8f); leftMargin = Ui.pxi(4f) })
        for (app in candidates) {
            val place = allowed.indexOf(app.key)
            val r = MenuRow(context, if (place >= 0) Glyph.Check else Glyph.EyeSlash, app.label, if (place >= 0) "${place + 1}" else null).apply {
                settingsMaterial = true
                contentDescription = app.label
                action = select@{
                    if (!kids && Kids.desktop.locked) return@select
                    Kids.chooseAllowed(if (place >= 0) allowed - app.key else allowed + app.key, kind)
                    rebuild()
                }
            }
            col.addView(r)
            row(r)
        }
    }

    /** A setting's row: its name, then one chip per value. */
    private fun <T> choices(label: Int, hint: String?, values: List<Pair<T, String>>, current: T,
                            opensPicker: (T) -> Boolean = { it == -1 }, choose: (T) -> Unit) {
        val shortChips = label == R.string.quiz_interval || label == R.string.quiz_reward_max
        val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.pxi(HaloSettingsMaterial.rowInset), 0, Ui.pxi(6f), 0) }
        line.addView(context.label(string(label), 14f, 500), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val chips = values.map { (v, text) ->
            Chip(context, text, { current == v }, settingOption = true, compact = shortChips).apply {
                contentDescription = text
                action = {
                    val picker = opensPicker(v)
                    if (current != v || picker) {
                        choose(v)
                        if (!picker) rebuild()
                    }
                }
            }.also {
                line.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = Ui.pxi(6f) })
                hints[it] = hint
            }
        }
        @Suppress("DEPRECATION")
        line.setBackgroundDrawable(fixedSettingsPlate(HaloSettingsMaterial.rowRadius, HaloSettingsMaterial.surface))
        col.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.pxi(50f)).apply { topMargin = Ui.pxi(2f) })
        row(*chips.toTypedArray())
    }
}

/**
 * Over Home while Kids mode is locked, as the full app's KidsLockScreen: why, and for a parent
 * (after the PIN) more time or leaving the mode. Back does nothing here.
 */
class KidsLockSheet(
    context: Context,
    val lock: KidsLock,
    private val onParent: (onRight: () -> Unit) -> Unit,
    private val onLeave: () -> Unit,
) : Sheet(context, {}) {
    private val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
    private val sub: TextView = context.label("", 14f, 500, HaloSettingsMaterial.muted)
    private var granting = false
    private val handler = Handler(Looper.getMainLooper())
    private val restAudio = RestAudio(context)
    private val restVoice = QuizVoice(context)
    private var reminded = false
    private fun speakIfVisible(visible: Boolean) {
        if (!visible || granting) restVoice.stop()
        else if (!reminded && timer != null && Kids.lock is KidsLock.Break) {
            reminded = true
            restVoice.rest()
        }
    }
    private var restScene: FrameLayout? = null
    private var timer: KidsScene? = null
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        speakIfVisible(hasWindowFocus && windowVisibility == VISIBLE)
        restAudio.visible(hasWindowFocus && windowVisibility == VISIBLE && Kids.lock != null)
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        speakIfVisible(hasWindowFocus())
        restAudio.visible(hasWindowFocus() && Kids.lock != null)
    }
    private val countdown = object : Runnable {
        override fun run() {
            showSub()
            if (lock is KidsLock.Break) handler.postDelayed(this, 1_000)
        }
    }

    init {
        addView(View(context).apply { setBackgroundColor(0xED24335A.toInt()) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        col.backgroundForLock()
        sub.setTextColor(0xFF415471.toInt())
        addView(col, LayoutParams(Ui.pxi(640f), LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        build()
        countdown.run()
    }

    override fun onDetachedFromWindow() {
        restVoice.close()
        restAudio.visible(false)
        handler.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }

    @Suppress("DEPRECATION")
    private fun LinearLayout.backgroundForLock() {
        setPadding(Ui.pxi(20f), Ui.pxi(34f), Ui.pxi(20f), Ui.pxi(34f))
        setBackgroundDrawable(HaloSettingsMaterial.panel(Ui.px(HaloSettingsMaterial.panelRadius)))
    }

    private fun showSub() {
        sub.text = when (lock) {
            KidsLock.Quiz -> context.getString(R.string.quiz_goal, Kids.quizPassCount)
            KidsLock.DayUsed -> {
                val used = context.getString(R.string.kids_lock_day_sub, durationText(context, Kids.usage.usedMs))
                if (Kids.rules.quizLimitSpent(Kids.usage.quizRenewalsUsed)) "$used\n${context.getString(R.string.quiz_daily_limit_used)}" else used
            }
            KidsLock.QuizLimit -> context.getString(R.string.quiz_daily_limit_parent)
            KidsLock.Late -> context.getString(R.string.kids_lock_late_sub, KidsTime.clock(Kids.rules.startMinute), KidsTime.clock(Kids.rules.endMinute))
            is KidsLock.Break -> {
                // A clock correction updates Kids.lock without replacing this sheet.
                val current = Kids.lock as? KidsLock.Break ?: lock
                val left = RestClock.secondsRemaining(current.untilMs, System.currentTimeMillis())
                timer?.rest(left,Kids.rules.breakMinutes.takeIf { it > 0 } ?: KidsTime.BREAK_MINUTES)
                context.getString(R.string.kids_lock_break_sub, "%d:%02d".format(left / 60, left % 60))
            }
        }
    }

    private fun build() {
        col.removeAllViews()
        clearRows()
        restScene?.let { removeView(it) }
        restScene = null
        timer = null
        col.visibility = View.VISIBLE
        if (lock is KidsLock.Break && Kids.kind == KidsKind.Kids && !granting) {
            col.visibility = View.GONE
            val scene = FrameLayout(context)
            restScene = scene
            addView(scene,LayoutParams(-1,-1))
            val clock = KidsScene(context,night = true)
            timer = clock
            scene.addView(clock,LayoutParams(-1,-1))
            val parentAction = Chip(context,context.getString(R.string.scene_parent),{ false },Glyph.Shield,compact = true)
            parentAction.settingsMaterial = true
            parentAction.action = { restVoice.stop(); onParent { granting = true; build(); focusFirst() } }
            scene.addView(parentAction,LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.BOTTOM).apply { setMargins(0,0,Ui.pxi(54f),Ui.pxi(35f)) })
            row(parentAction)
            focusFirst()
            showSub()
            return
        }
        col.addView(GlyphView(context, if (granting) Glyph.Shield else if (lock is KidsLock.Break) Glyph.Sun else Glyph.Moon, 60f, HaloSettingsMaterial.focus))
        val title = when (lock) {
            KidsLock.Quiz -> R.string.quiz_title
            KidsLock.DayUsed -> R.string.kids_lock_day
            KidsLock.QuizLimit -> R.string.quiz_daily_limit_used
            KidsLock.Late -> R.string.kids_lock_late
            is KidsLock.Break -> R.string.kids_lock_break
        }
        col.addView(context.label(context.getString(title), 26f, 600, 0xFF101A31.toInt(), display = true),
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.pxi(18f) })
        (sub.parent as? LinearLayout)?.removeView(sub)
        col.addView(sub, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.pxi(8f) })
        val buttons = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val chips = ArrayList<Control>()
        fun chip(text: String, glyph: Glyph? = null, action: () -> Unit) {
            val c = Chip(context, text, { false }, glyph, compact = granting).apply { settingsMaterial = true; this.action = action }
            buttons.addView(c, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (chips.isNotEmpty()) leftMargin = Ui.pxi(10f) })
            chips += c
        }
        if (!granting) {
            chip(context.getString(R.string.kids_parent), Glyph.Shield) { onParent { granting = true; build(); focusFirst() } }
            col.addView(buttons, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.pxi(30f) })
            row(*chips.toTypedArray())
        } else {
            col.addView(context.label(context.getString(R.string.kids_grant_title), 15f, 600, 0xFF101A31.toInt()),
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.pxi(26f) })
            chip(context.getString(R.string.kids_grant, 15)) { Kids.allow(15) }
            chip(context.getString(R.string.kids_grant, 30)) { Kids.allow(30) }
            chip(context.getString(R.string.kids_grant, 60)) { Kids.allow(60) }
            chip(context.getString(R.string.kids_grant_day)) { Kids.allow(null) }
            col.addView(buttons, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.pxi(12f) })
            row(*chips.toTypedArray())
            val leave = Chip(context, context.getString(if (Kids.kind == KidsKind.Kids) R.string.cc_kids_leave else R.string.cc_elders_leave), { false }).apply { settingsMaterial = true; action = onLeave }
            col.addView(leave, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.pxi(10f) })
            row(leave)
        }
        focusFirst()
    }

    /** Nothing but the buttons: Back stays here. */
    override fun onKey(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BACK) return true
        return super.onKey(e)
    }
}
