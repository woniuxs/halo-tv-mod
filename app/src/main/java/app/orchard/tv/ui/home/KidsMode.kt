package app.orchard.tv.ui.home

import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import app.orchard.tv.ui.components.RemoteDialog
import app.orchard.tv.ui.components.LocalRemotePickerHost
import app.orchard.tv.ui.components.RemoteDialogInitialFocus
import app.orchard.tv.ui.wallpaper.Choices
import app.orchard.tv.ui.wallpaper.ValueRow
import app.orchard.tv.ui.wallpaper.VistaClose
import app.orchard.tv.wallpaper.Wallpapers
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.key
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.orchard.tv.R
import app.orchard.tv.ui.wallpaper.Day
import app.orchard.tv.ui.wallpaper.optionSurface
import app.orchard.tv.apps.AppEntry
import app.orchard.tv.guard.HomeGuardService
import app.orchard.tv.guard.KidsWatch
import app.orchard.tv.settings.KidsLock
import app.orchard.tv.settings.KidsTime
import app.orchard.tv.settings.QuizRenewals
import app.orchard.tv.settings.Restricted
import app.orchard.tv.settings.RestrictedKind
import app.orchard.tv.settings.FamilyDesktop
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.components.smoothBackground
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Type
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import app.orchard.tv.ui.theme.HaloText as BasicText

/** Minutes a day the TV offers; 0 is no limit. The phone page sets any. */
private val DAY_MINUTES = listOf(30, 45, 60, 90, 120, 0)
/** Where the window ends, in minutes of the day; 0 is all day. */
private val END_MINUTES = listOf(19 * 60, 20 * 60, 21 * 60, 22 * 60, 0)
private val BREAKS = listOf(0, 10, 15, 20, 30, 45, 60)

/** "1 h 30 min", "45 min", in the interface's language. */
@Composable
fun durationText(ms: Long): String {
    val minutes = ((ms + 30_000L) / 60_000L).toInt().coerceAtLeast(0)
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> stringResource(R.string.kids_m, m)
        m == 0 -> stringResource(R.string.kids_h, h)
        else -> stringResource(R.string.kids_hm, h, m)
    }
}

private fun clockText(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().let { "%d:%02d".format(it.hour, it.minute) }

/**
 * Setting up Kids and Elders mode, reached from Personalize behind the PIN: who it is for, the
 * tiles it shows (in the order picked) and, for children, the time limits. Each
 * choice is kept at once; "Start" goes into the mode.
 */
@Composable
internal fun KidsSetupSheet(
    mode: RestrictedKind?,
    candidates: List<AppEntry>,
    onStart: (RestrictedKind) -> Unit,
    onStartup: (RestrictedKind, Boolean) -> Unit,
    onDismiss: (RestrictedKind) -> Unit,
) {
    val shown = mode ?: return
    val dismiss = { onDismiss(shown) }
    BackHandler(onBack = dismiss)
    key(shown) {
        var selectedApps by remember { mutableStateOf(Restricted.allowedFor(shown)) }
        val allowed = if (Restricted.kind == shown) Restricted.allowed else selectedApps
        var selecting by remember { mutableStateOf(false) }
        val desktopLocked = shown == RestrictedKind.Elders && Restricted.desktop.locked
        val listFocus = remember { FocusRequester() }
        val rulesFocus = remember { FocusRequester() }
        val showKids = shown == RestrictedKind.Kids
        val title = stringResource(if (showKids) R.string.settings_children else R.string.settings_elders)
        if (selecting) BackHandler { selecting = false }
        Box(Modifier.fillMaxSize().consumeTaps().background(Day.backdrop)) {
            Column(Modifier.fillMaxSize().padding(horizontal = 45.dp, vertical = 30.dp),
                verticalArrangement = Arrangement.spacedBy(if (selecting) 9.dp else 22.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        Pressable({ if (selecting) selecting = false else dismiss() }, focusedScale = 1f,
                            focusRequester = listFocus) { state ->
                            val ink = if (state.focused) Color.White else Day.ink
                            Row(Modifier.optionSurface(state.focused, Color.Transparent, 22.dp)
                                .padding(9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                                GlyphIcon(Glyph.ChevronLeft, ink, 22.dp)
                                BasicText(if (selecting) title + " · " + stringResource(R.string.map_app) else title,
                                    style = Type.Title.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (selecting) {
                        Pressable({ selecting = false }, focusedScale = 1f) { state ->
                            val ink = if (state.focused) Color.White else Day.ink
                            Row(Modifier.optionSurface(state.focused, Color.White, 22.dp)
                                .padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlyphIcon(Glyph.Check, ink, 16.dp)
                                BasicText(stringResource(R.string.v5_done), style = Type.Body.copy(color = ink))
                            }
                        }
                    }
                }
                if (selecting) {
                    if (candidates.isEmpty()) LaunchedEffect(Unit) { listFocus.requestFocus() }
                    AllowedApps(candidates, allowed, desktopLocked, { key ->
                        val next = if (key in allowed) allowed - key else allowed + key
                        Restricted.chooseAllowedFor(shown, next)
                        selectedApps = next
                    }, Modifier.fillMaxSize())
                } else Row(Modifier.fillMaxSize().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    val colors = if (showKids) listOf(Color(0xFF516BAE), Color(0xFFD5A8AC), Color(0xFF243364))
                        else listOf(Color(0xFF3667A6), Color(0xFF9387AD), Color(0xFF273D63))
                    Box(Modifier.weight(.40f).fillMaxHeight().clip(RoundedCornerShape(44.dp))
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(colors))) {
                        Wallpapers.backdrop?.let {
                            androidx.compose.foundation.Image(it, null, Modifier.matchParentSize(),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop, alpha = .86f)
                        }
                        Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0x99091638)))).padding(30.dp),
                            verticalArrangement = Arrangement.spacedBy(23.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(108.dp).background(Color(0x40FFFFFF), RoundedCornerShape(34.dp)),
                                contentAlignment = Alignment.Center) { GlyphIcon(if (showKids) Glyph.Kids else Glyph.Elders, Color.White, 46.dp) }
                            BasicText(title, style = Type.Title.copy(color = Color.White))
                            BasicText(stringResource(if (showKids) R.string.kids_kind_kids_hint else R.string.kids_kind_elders_hint),
                                style = Type.Body.copy(color = Color.White, textAlign = TextAlign.Center))
                        }
                    }
                    Column(Modifier.weight(.60f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Pressable({ selecting = true }, focusRequester = rulesFocus, focusedScale = 1f) { state ->
                            val ink = if (state.focused) Color.White else Day.ink
                            Row(Modifier.fillMaxWidth().height(48.dp).optionSurface(state.focused, Day.row, 16.dp)
                                .padding(horizontal = 19.dp), verticalAlignment = Alignment.CenterVertically) {
                                BasicText(stringResource(R.string.kids_apps, allowed.size), Modifier.weight(1f), style = Type.Body.copy(color = ink))
                                GlyphIcon(Glyph.ChevronRight, ink, 15.dp)
                            }
                        }
                        LaunchedEffect(Unit) { withFrameNanos { }; runCatching { rulesFocus.requestFocus() } }
                        SetupSettings(shown, allowed.isNotEmpty(), candidates.isNotEmpty(), { onStart(shown) },
                            { onStartup(shown, it) }, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
            if (!selecting) LocalRemotePickerHost.current.Overlay(Modifier.matchParentSize())
        }
    }
}

/** All family options use the same remote picker as the other settings pages. */
private const val CUSTOM_TIME = -1

@Composable
private fun TimeRow(label: Int, current: Int, presets: List<Int>, hint: String? = null,
                    unlimited: Boolean = false, clock: Boolean = false, maximum: Int = 1440,
                    save: (Int) -> Unit) {
    val edit = rememberDurationEditor(label, current, clock, maximum, save = save)
    val options = presets.map { minutes ->
        minutes to when {
            minutes == 0 -> stringResource(if (unlimited) R.string.kids_no_limit else R.string.st_off)
            clock -> KidsTime.clock(minutes)
            else -> stringResource(R.string.kids_m, minutes)
        }
    }
    val custom = if (current in presets) stringResource(R.string.halo_kids_custom)
        else if (clock) KidsTime.clock(current) else stringResource(R.string.kids_m, current)
    Choices(label, hint, null, options + (CUSTOM_TIME to custom), current.takeIf { it in presets } ?: CUSTOM_TIME, {
        if (it == CUSTOM_TIME) edit()
        else save(it)
    })
}

@Composable
private fun DesktopColumns(elders: Boolean, first: FocusRequester? = null) {
    val desktop = Restricted.desktop
    Choices(if (elders) R.string.family_dock_columns else R.string.kids_dock_count, null, null,
        FamilyDesktop.COLUMNS.map { it to it.toString() }, desktop.columns(elders),
        { Restricted.chooseDesktop(Restricted.desktop.withColumns(elders, it)) }, firstFocusRequester = first)
}

@Composable
private fun ViewingRules(first: FocusRequester) {
    val rules = Restricted.rules
    val limits = rememberQuizLimitEditor()
    val guard = HomeGuardService.isRunning
    var block by remember { mutableStateOf(Restricted.blockOthersFor(RestrictedKind.Kids)) }
    Choices(R.string.kids_block, stringResource(if (guard) R.string.kids_block_hint else R.string.kids_block_no_guard),
        null, listOf(true to R.string.kids_block_on, false to R.string.kids_block_off), block, {
            Restricted.chooseBlockOthers(it, RestrictedKind.Kids)
            block = it
        }, firstFocusRequester = first)
    val hint = stringResource(R.string.kids_minutes_hint)
    TimeRow(R.string.kids_weekday, rules.weekdayMinutes, DAY_MINUTES, hint, unlimited = true) {
        Restricted.chooseRules(Restricted.rules.copy(weekdayMinutes = it))
        KidsWatch.poke()
    }
    TimeRow(R.string.kids_weekend, rules.weekendMinutes, DAY_MINUTES, hint, unlimited = true) {
        Restricted.chooseRules(Restricted.rules.copy(weekendMinutes = it))
        KidsWatch.poke()
    }
    TimeRow(R.string.kids_latest, rules.endMinute, END_MINUTES,
        stringResource(R.string.kids_latest_hint, KidsTime.clock(rules.startMinute)), unlimited = true, clock = true) {
        val next = Restricted.rules.copy(endMinute = it)
        val start = if (it > 0) KidsTime.DEFAULT_START.coerceAtMost(it - 1) else KidsTime.DEFAULT_START
        Restricted.chooseRules(if (next.valid) next else next.copy(startMinute = start))
        KidsWatch.poke()
    }
    val actionOptions = listOf(false to R.string.family_session_rest, true to R.string.family_session_quiz)
    Choices(R.string.family_session_action, null, null, actionOptions, rules.breakRequiresQuiz, { quiz ->
        if (quiz) {
            // The daily limit dialog commits both values together. Back must cancel both.
            limits()
        } else {
            Restricted.chooseRules(Restricted.rules.copy(breakRequiresQuiz = false))
            KidsWatch.poke()
        }
    })
    TimeRow(if (rules.breakRequiresQuiz) R.string.quiz_interval else R.string.family_session_minutes,
        rules.breakEvery, BREAKS) {
        Restricted.chooseRules(Restricted.rules.copy(breakEvery = it))
        KidsWatch.poke()
    }
    if (!rules.breakRequiresQuiz) {
        TimeRow(R.string.family_rest_minutes, rules.breakMinutes, listOf(0, 5, 10, 15, 30), maximum = 120) {
            Restricted.chooseRules(Restricted.rules.copy(breakMinutes = it))
            KidsWatch.poke()
        }
    }
}

/** Save the daily limit and the session action as one choice. Dismissing never changes either. */
@Composable
private fun rememberQuizLimitEditor(): () -> Unit {
    var open by remember { mutableStateOf(false) }
    if (open) RemoteDialog({ open = false }, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        val context = LocalContext.current
        val initial = remember { FocusRequester() }
        RemoteDialogInitialFocus(initial)
        var selected by remember {
            mutableIntStateOf(Restricted.rules.quizDailyLimit.takeIf { it != QuizRenewals.UNSET } ?: QuizRenewals.SUGGESTED)
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(Modifier.width(420.dp).background(Day.panel, Day.panelShape).consumeTaps().padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.quiz_daily_limit), Modifier.padding(horizontal = 10.dp),
                    style = Type.Title.copy(color = Day.ink))
                val limits = (1..QuizRenewals.MAX).toList() + QuizRenewals.UNLIMITED
                Choices(R.string.quiz_daily_limit, null, null, limits.map { it to quizRenewalLabel(context, it) },
                    selected, { selected = it }, firstFocusRequester = initial)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ValueRow(stringResource(android.R.string.cancel), "", null, Modifier.weight(1f), chevron = false) {
                        open = false
                    }
                    ValueRow(stringResource(R.string.profile_save), "", null, Modifier.weight(1f), chevron = false) {
                        open = false
                        Restricted.chooseRules(Restricted.rules.copy(breakRequiresQuiz = true, quizDailyLimit = selected))
                        KidsWatch.poke()
                    }
                }
            }
        }
    }
    return { open = true }
}

@Composable
private fun QuizRules(first: FocusRequester) {
    val context = LocalContext.current
    val limits = rememberQuizLimitEditor()
    val stages = if (Restricted.quizStage == 0) listOf(0 to R.string.quiz_stage_choose) + QuizOptions.stages else QuizOptions.stages
    Choices(R.string.quiz_stage, null, null, stages, Restricted.quizStage, Restricted::chooseQuizStage,
        firstFocusRequester = first)
    Choices(R.string.quiz_subject, null, null, QuizOptions.subjectsFor(Restricted.quizStage),
        Restricted.quizSubject, Restricted::chooseQuizSubject)
    Choices(R.string.quiz_question_count, null, null, (1..QuizRenewals.MAX_QUESTIONS).map { it to it.toString() },
        Restricted.quizQuestionCount, { Restricted.chooseQuizFormat(it, Restricted.quizPassCount) })
    Choices(R.string.quiz_pass_count, null, null, (1..Restricted.quizQuestionCount).map { it to it.toString() },
        Restricted.quizPassCount, { Restricted.chooseQuizFormat(Restricted.quizQuestionCount, it) })
    TimeRow(R.string.quiz_reward_max, Restricted.quizRewardMax, listOf(10, 30, 60), maximum = 120,
        save = Restricted::chooseQuizRewardMax)
    ValueRow(stringResource(R.string.quiz_daily_limit), quizRenewalLabel(context, Restricted.rules.quizDailyLimit),
        null, action = limits)
    BasicText(stringResource(R.string.parent_quiz_hint), Modifier.padding(8.dp), style = Type.Caption.copy(color = Day.muted))
    BasicText(stringResource(R.string.quiz_rules_help_title), style = Type.Body.copy(color = Day.ink))
    BasicText(stringResource(R.string.quiz_rules_help), style = Type.Callout.copy(color = Day.muted))
}

@Composable
private fun FamilyGroup(title: Int, value: String, content: @Composable (FocusRequester) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val row = remember { FocusRequester() }
    ValueRow(stringResource(title), value, row, highlight = if (open) false else null) { open = true }
    if (!open) return
    val close = { open = false }
    RemoteDialog(close, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        val first = remember { FocusRequester() }
        RemoteDialogInitialFocus(first)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(Modifier.width(436.dp).heightIn(max = 456.dp).background(Day.panel, Day.panelShape)
                .consumeTaps().padding(22.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 13.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    BasicText(stringResource(title), Modifier.weight(1f), style = Type.Title.copy(color = Day.ink),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    VistaClose(close)
                }
                Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState())) {
                    app.orchard.tv.ui.wallpaper.SettingsGroup { content(first) }
                }
            }
        }
    }
}

@Composable
private fun SetupSettings(
    kind: RestrictedKind,
    appsSelected: Boolean,
    hasApps: Boolean,
    onStart: () -> Unit,
    onStartup: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val kids = kind == RestrictedKind.Kids
    val desktop = Restricted.desktop
    val rules = Restricted.rules
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (kids) {
            FamilyGroup(R.string.family_watch_group, stringResource(if (rules.breakRequiresQuiz)
                R.string.family_session_quiz else R.string.family_session_rest)) { ViewingRules(it) }
            if (rules.breakRequiresQuiz) {
                FamilyGroup(R.string.family_quiz_group, stringResource(QuizOptions.stageLabel(Restricted.quizStage))) {
                    QuizRules(it)
                }
            }
            FamilyGroup(R.string.family_home_group, desktop.columns(false).toString()) { DesktopColumns(false, it) }
        } else {
            TimeRow(R.string.elder_reminder, Restricted.elderReminderMinutes, BREAKS) {
                Restricted.chooseElderReminder(it)
                KidsWatch.poke()
            }
            if (!desktop.locked) {
                Choices(R.string.elder_wallpaper, null, null, listOf(true to (if (desktop.pets) R.string.land_duo else R.string.elder_follow_app),
                    false to R.string.elder_main_wallpaper), desktop.followApp,
                    { Restricted.chooseDesktop(Restricted.desktop.copy(followApp = it)) })
                DesktopColumns(true)
            }
            ValueRow(stringResource(R.string.elder_lock_desktop), "", null, toggle = desktop.locked) {
                Restricted.chooseDesktop(Restricted.desktop.copy(locked = !desktop.locked))
            }
            if (desktop.locked) BasicText(stringResource(R.string.elder_lock_hint), Modifier.padding(horizontal = 10.dp),
                style = Type.Caption.copy(color = Day.muted))
        }
        val auto = Restricted.startupKind == kind
        val active = Restricted.enabled && Restricted.kind == kind
        val needApps = stringResource(if (hasApps) R.string.kids_pick_first else R.string.kids_loading)
        val context = LocalContext.current
        if (kids) ValueRow(stringResource(R.string.voice_title), stringResource(R.string.voice_brief), null) {
            VoicePacks.manage(context, Restricted.quizStage)
        }
        fun requireApps(block: () -> Unit) {
            if (appsSelected) block() else android.widget.Toast.makeText(context, needApps, android.widget.Toast.LENGTH_SHORT).show()
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (active) ValueRow(stringResource(R.string.kids_turn_off), "", null, Modifier.weight(1f), chevron = false) {
                Restricted.chooseEnabled(false)
                KidsWatch.poke()
            }
            ValueRow(stringResource(R.string.family_startup), "", null, Modifier.weight(1.2f), toggle = auto) {
                if (auto) onStartup(false) else requireApps { onStartup(true) }
            }
        }
        ValueRow(stringResource(if (kids) R.string.kids_start_kids else R.string.kids_start_elders), "", null) {
            requireApps(onStart)
        }
        if (!appsSelected) BasicText(needApps, Modifier.padding(horizontal = 10.dp), style = Type.Caption.copy(color = Day.muted))
    }
}

@Composable
private fun WideButton(label: String, glyph: Glyph?, focusRequester: FocusRequester? = null, soleAction: Boolean = false,
                       enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val trap = if (soleAction) Modifier.focusProperties {
        up = FocusRequester.Cancel
        down = FocusRequester.Cancel
        left = FocusRequester.Cancel
        right = FocusRequester.Cancel
    } else Modifier
    Pressable(onClick = onClick, modifier = modifier.then(trap), enabled = enabled, focusRequester = focusRequester, focusedScale = 1f) { state ->
        val bg by animateColorAsState(if (state.focused) Day.blue else Color.White, tween(140, easing = Motion.EaseOut), label = "kids-button")
        val fg = if (state.focused) Color.White else Day.ink
        Row(
            Modifier.widthIn(min = 184.dp).background(bg, RoundedCornerShape(24.dp)).heightIn(min = 46.dp).padding(horizontal = 19.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        ) {
            if (glyph != null) GlyphIcon(glyph, fg, 18.dp)
            BasicText(label, style = Type.Headline.copy(color = fg), maxLines = 1)
        }
    }
}


/** Every tile the mode can show; picking one puts it at the end of the mode's Home. */
@Composable
private fun AllowedApps(candidates: List<AppEntry>, allowed: List<String>, locked: Boolean, toggle: (String) -> Unit, modifier: Modifier) {
    Column(modifier) {
        // An input picked lets the others through too: one player plays them all (TCL com.tcl.tv,
        // Xiaomi's tvplayer), and which input it shows is not reliably readable (TCL's
        // global tvInputId went empty on an input with no signal, MT5879).
        val inputPicked = candidates.any { it.source != null && it.key in allowed }
        BasicText(
            stringResource(if (locked) R.string.elder_lock_hint else if (inputPicked) R.string.kids_sources_note else R.string.kids_apps_hint),
            style = Type.Caption.copy(color = if (inputPicked) Color(0xFF834710) else Day.muted),
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, bottom = 13.dp),
        )
        var showTiles by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            // Let the rules and their initial focus reach the screen before laying out app art.
            repeat(2) { withFrameNanos { } }
            showTiles = true
        }
        val firstApp = remember { FocusRequester() }
        LaunchedEffect(showTiles, candidates.firstOrNull()?.key) {
            if (showTiles && candidates.isNotEmpty()) { withFrameNanos { }; runCatching { firstApp.requestFocus() } }
        }
        val rows = remember(candidates) { candidates.chunked(6) }
        if (showTiles) LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(rows, key = { it.first().key }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { app ->
                        val index = allowed.indexOf(app.key)
                        Pressable(onClick = { if (!locked) toggle(app.key) }, focusRequester = firstApp.takeIf { app.key == candidates.firstOrNull()?.key }, modifier = Modifier.weight(1f), focusedScale = 1.02f) { state ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.background(if (state.focused) Day.blue else Color.Transparent,
                                    RoundedCornerShape(percent = 39)).padding(3.dp)) {
                                    MiniTile(app, false, Modifier.fillMaxWidth().aspectRatio(16f / 9f), framed = false)
                                    if (index >= 0) {
                                        // The place it takes on the mode's Home.
                                        Box(
                                            Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(Day.blue),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            BasicText("${index + 1}", style = Type.Caption.copy(color = Color.White, textAlign = TextAlign.Center))
                                        }
                                    }
                                }
                                Spacer(Modifier.height(5.dp))
                                BasicText(
                                    app.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = Type.Caption.copy(color = Day.ink, textAlign = TextAlign.Center),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * Over Home while Kids mode is locked: the day's time used, a break, or the hours the TV may be
 * watched. Nothing behind it can be reached; a parent's PIN gives more time or leaves the mode.
 * Home Guard (or KidsWatch) keeps every app away meanwhile.
 */
@Composable
fun KidsLockScreen(lock: KidsLock?, pinOpen: Boolean, onParent: (onRight: () -> Unit) -> Unit, onLeave: () -> Unit,
    onContinue: (String) -> Unit = {},
) {
    if (lock != null && androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused) {
        val appContext = LocalContext.current.applicationContext
        androidx.compose.runtime.DisposableEffect(appContext) {
            val audio = app.orchard.tv.settings.RestAudio(appContext)
            audio.visible(true)
            onDispose { audio.visible(false) }
        }
    }
    var shown by remember { mutableStateOf(lock) }
    if (lock != null) shown = lock
    var granting by remember(lock != null) { mutableStateOf(false) }
    BackHandler(enabled = lock != null && !pinOpen) {}
    AnimatedVisibility(
        visible = lock != null,
        enter = fadeIn(tween(300, easing = Motion.EaseOut)),
        exit = fadeOut(tween(220, easing = Motion.EaseOut)),
        modifier = Modifier.fillMaxSize(),
    ) {
        val current = shown ?: return@AnimatedVisibility
        if (current is KidsLock.Break && current.untilMs == Long.MAX_VALUE && !granting) {
            val askParent by rememberUpdatedState(onParent)
            val resumeApp by rememberUpdatedState(onContinue)
            AndroidView(
                factory = { context ->
                    QuizPanel(context, onPassed = {
                        val granted = Restricted.completeQuiz()
                        val target = Restricted.quizReturn.consume(granted && Restricted.kidsActive,
                            Restricted.rules, Restricted.allowed, Restricted.allowedPackages)
                        KidsWatch.poke()
                        if (target != null) resumeApp(target)
                        granted
                    }, onParent = {
                        setInteractionEnabled(false)
                        askParent { granting = true }
                    })
                },
                update = { it.setInteractionEnabled(!pinOpen) },
                modifier = Modifier.fillMaxSize().focusProperties { canFocus = !pinOpen }.consumeTaps(),
            )
            return@AnimatedVisibility
        }
        val first = remember { FocusRequester() }
        val timedRest = !granting && current is KidsLock.Break && current.untilMs != Long.MAX_VALUE &&
            Restricted.kind == RestrictedKind.Kids
        val windowActive = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
        var parentFocused by remember { mutableStateOf(false) }
        LaunchedEffect(granting, pinOpen, timedRest, windowActive, lock != null, parentFocused) {
            if (pinOpen || lock == null || (timedRest && parentFocused)) return@LaunchedEffect
            repeat(6) {
                withFrameNanos { }
                if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            }
        }
        val context = LocalContext.current
        val voice = remember(current) { QuizVoice(context) }
        var reminded by remember(current) { mutableStateOf(false) }
        androidx.compose.runtime.DisposableEffect(voice) { onDispose { voice.close() } }
        LaunchedEffect(timedRest, windowActive, pinOpen, lock, voice) {
            if (timedRest && windowActive && !pinOpen && lock != null) {
                if (!reminded) { reminded = true; voice.rest() }
            } else voice.stop()
        }
        // A break counts down by the second.
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        if (current is KidsLock.Break && current.untilMs != Long.MAX_VALUE) LaunchedEffect(current) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1_000)
            }
        }
        if (timedRest) {
            Box(Modifier.fillMaxSize().consumeTaps().background(Color(0xff11204a))) {
                AndroidView(factory = { KidsScene(it, night = true).apply {
                    isFocusable = false
                    isFocusableInTouchMode = false
                } }, update = {
                    it.rest(current.remainingSeconds(now) ?: 0L,Restricted.rules.breakMinutes.takeIf { n -> n > 0 }
                        ?: KidsTime.BREAK_MINUTES)
                }, modifier = Modifier.fillMaxSize().focusProperties { canFocus = false })
                Box(Modifier.align(Alignment.BottomEnd).padding(end = 54.dp,bottom = 35.dp)) {
                    // Observe the actual button. A focusable wrapper can consume the first OK.
                    WideButton(
                        stringResource(R.string.scene_parent), Glyph.Shield,
                        focusRequester = first, soleAction = true, enabled = !pinOpen && lock != null,
                        modifier = Modifier.onFocusChanged { parentFocused = it.isFocused },
                    ) {
                        onParent { granting = true }
                    }
                }
            }
            return@AnimatedVisibility
        }
        Box(Modifier.fillMaxSize().consumeTaps().background(Day.backdrop), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(566.dp)
                .heightIn(max = 492.dp).background(Day.panel, Day.panelShape)
                .verticalScroll(rememberScrollState()).padding(28.dp)) {
                Box(Modifier.size(if (granting) 70.dp else 94.dp).background(Brush.linearGradient(
                    listOf(Color(0xFF2253B9),Color(0xFF759AFF),Color(0xFF6845DD))), RoundedCornerShape(27.dp)),
                    contentAlignment = Alignment.Center) {
                    GlyphIcon(if (granting) Glyph.Shield else if (current is KidsLock.Break) Glyph.Sun else Glyph.Moon, Color.White, 39.dp)
                }
                Spacer(Modifier.height(18.dp))
                val (title, sub) = if (granting) {
                    stringResource(R.string.kids_grant_title) to stringResource(R.string.quiz_parent_allowance_hint)
                } else when (current) {
                    KidsLock.DayUsed -> {
                        val used = stringResource(R.string.kids_lock_day_sub, durationText(Restricted.usage.usedMs))
                        val cap = Restricted.rules.quizLimitSpent(Restricted.usage.quizRenewalsUsed)
                        stringResource(R.string.kids_lock_day) to
                            if (cap) "$used\n${stringResource(R.string.quiz_daily_limit_used)}" else used
                    }
                    KidsLock.QuizLimit -> stringResource(R.string.quiz_daily_limit_used) to
                        stringResource(R.string.quiz_daily_limit_parent)
                    KidsLock.Late -> stringResource(R.string.kids_lock_late) to
                        stringResource(R.string.kids_lock_late_sub, KidsTime.clock(Restricted.rules.startMinute), KidsTime.clock(Restricted.rules.endMinute))
                    is KidsLock.Break -> {
                        val left = current.remainingSeconds(now)
                        val message = if (left == null) stringResource(R.string.quiz_parent_allowance_hint)
                            else stringResource(R.string.kids_lock_break_sub, "%d:%02d".format(left / 60, left % 60))
                        stringResource(R.string.kids_lock_break) to message
                    }
                }
                BasicText(title, style = Type.LargeTitle.copy(color = Day.ink, textAlign = TextAlign.Center))
                Spacer(Modifier.height(8.dp))
                BasicText(sub, style = Type.Body.copy(color = Day.muted, textAlign = TextAlign.Center))
                Spacer(Modifier.height(30.dp))
                if (!granting) {
                    WideButton(stringResource(R.string.kids_parent), Glyph.Shield, focusRequester = first) {
                        onParent { granting = true }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WideButton(stringResource(R.string.kids_grant, 15), null, focusRequester = first) { Restricted.allow(15); KidsWatch.poke() }
                        WideButton(stringResource(R.string.kids_grant, 30), null) { Restricted.allow(30); KidsWatch.poke() }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        WideButton(stringResource(R.string.kids_grant, 60), null) { Restricted.allow(60); KidsWatch.poke() }
                        WideButton(stringResource(R.string.kids_grant_day), null) { Restricted.allow(null); KidsWatch.poke() }
                    }
                    Spacer(Modifier.height(10.dp))
                    WideButton(stringResource(if (Restricted.kind == RestrictedKind.Kids) R.string.cc_kids_leave else R.string.cc_elders_leave), null) { onLeave() }
                }
            }
        }
    }
}

/** Control Center's line about the day: time left, a parent's allowance, or no limit. */
@Composable
fun kidsTimeLine(): String? {
    if (!Restricted.active || Restricted.kind == RestrictedKind.Elders) return null
    val now = System.currentTimeMillis()
    val usage = Restricted.usage
    if (usage.allowUntil > now) return stringResource(R.string.cc_kids_allowed_until, clockText(usage.allowUntil))
    val limit = Restricted.limitToday(now)
    if (limit == 0) return stringResource(R.string.cc_kids_no_limit, durationText(usage.usedMs))
    return stringResource(R.string.cc_kids_left, durationText((limit * 60_000L - usage.usedMs).coerceAtLeast(0)))
}
