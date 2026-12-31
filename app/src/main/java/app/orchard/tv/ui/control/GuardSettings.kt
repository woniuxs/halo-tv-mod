package app.orchard.tv.ui.control

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import app.orchard.tv.ui.wallpaper.Day
import app.orchard.tv.ui.wallpaper.optionSurface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import app.orchard.tv.BuildConfig
import app.orchard.tv.CcPage
import app.orchard.tv.HomeViewModel
import app.orchard.tv.Overlay
import app.orchard.tv.R
import app.orchard.tv.guard.GuardActivation
import app.orchard.tv.guard.GuardHealth
import app.orchard.tv.guard.GuardRecoveryPolicy
import app.orchard.tv.guard.GuardSetup
import app.orchard.tv.system.GuardSetupHelp
import app.orchard.tv.system.HomeSelection
import app.orchard.tv.system.GuardPanel
import app.orchard.tv.system.LocalSetupPage
import app.orchard.tv.ui.components.HaloSettingsMaterial
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Type
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.orchard.tv.ui.theme.HaloText as BasicText

@Composable
internal fun GuardSettingsMenu(vm: HomeViewModel, takeFocus: Boolean) {
    if (!takeFocus) return
    androidx.compose.ui.viewinterop.AndroidView(modifier = Modifier.fillMaxSize(), factory = { context ->
        GuardPanel(context, vm.guardSetupFocus, manual = {
            vm.guardSetupFocus = R.string.local_manual_title
            vm.verifyParentIfConfigured {
                vm.guardSetupFocus = if (BuildConfig.HALO_EDITION == "standard") R.string.cc_setup_home else R.string.guide_access
                vm.overlay = Overlay.ControlCenter(CcPage.ManualSetup)
            }
        }, protectedAction = { id ->
            vm.guardSetupFocus = if (id == R.string.local_revoke_all) R.string.local_access_status else id
            vm.verifyParentIfConfigured { GuardPanel.launch(context, id) }
        }, close = {
            (vm.overlay as? Overlay.ControlCenter)?.let { vm.overlay = it.back() }
        })
    })
}

@Composable
internal fun ManualGuardSettings(vm: HomeViewModel) {
    val context = LocalContext.current
    val hasFocus = LocalWindowInfo.current.isWindowFocused
    val targets = remember { mutableMapOf<Int, FocusRequester>() }
    var status by remember(vm) { mutableStateOf(vm.guardSetupStatus) }
    var refresh by remember { mutableIntStateOf(0) }
    val health = status?.health
    fun actual(value: Boolean?): Int = when (value) {
        true -> R.string.guard_status_allowed
        false -> R.string.halo_setup_guard_off
        null -> R.string.halo_setup_cannot_confirm
    }
    val restrictedVisible = health?.restrictedSettingsBlocked == true && !health.running
    val standard = BuildConfig.HALO_EDITION == "standard"
    val first = if (standard) R.string.cc_setup_home else R.string.guide_access

    LaunchedEffect(hasFocus, restrictedVisible) {
        if (hasFocus) {
            withFrameNanos { }
            val fallback = if (vm.guardSetupFocus == R.string.halo_guard_restricted) R.string.guide_access else first
            (targets[vm.guardSetupFocus] ?: targets[fallback])?.requestFocus()
        }
    }
    LaunchedEffect(hasFocus, refresh) {
        if (hasFocus) repeat(10) {
            val latest = withContext(Dispatchers.IO) { GuardActivation.read(context) }
            vm.guardSetupStatus = latest
            status = latest
            delay(1200)
        }
    }
    fun open(step: GuardActivation.Step, title: Int, systemName: Int = step.title) {
        vm.verifyParentIfConfigured {
            val (hint, icon) = when (step) {
                GuardActivation.Step.Home -> R.string.local_home_hint to R.drawable.ph_house
                GuardActivation.Step.Accessibility -> R.string.local_manual_guard_hint to R.drawable.ph_shield_check
                GuardActivation.Step.Overlay -> R.string.local_manual_overlay_hint to R.drawable.ph_stack
                GuardActivation.Step.Battery -> R.string.local_manual_background_hint to R.drawable.ph_power_bold
                GuardActivation.Step.Notification -> R.string.local_manual_wake_hint to R.drawable.ph_monitor
                GuardActivation.Step.Usage -> R.string.local_manual_usage_hint to R.drawable.ph_key
                GuardActivation.Step.Restricted -> R.string.local_purpose_restricted to R.drawable.ph_key
                GuardActivation.Step.Autostart -> R.string.local_manual_start_hint to R.drawable.ph_play_circle
            }
            val launch = {
                if (!GuardActivation.open(context, step)) GuardSetupHelp.showUnavailable(context, title, systemName)
            }
            if (step == GuardActivation.Step.Home) HomeSelection.choose(context, launch)
            else GuardSetupHelp.confirmSettings(context, title, hint, icon, launch)
        }
    }
    fun recovery() = vm.verifyParentIfConfigured {
        val actual = GuardHealth.read(context)
        val enabled = GuardRecoveryPolicy.enabled(context)
        val actions = mutableListOf<Pair<Int, () -> Unit>>()
        actions += (if (enabled) R.string.guide_recover_disable else R.string.guide_recover_enable) to {
            GuardRecoveryPolicy.setEnabled(context, !enabled)
            if (!enabled) vm.viewModelScope.launch(Dispatchers.IO) {
                runCatching { GuardSetup.ensureEnabled(context) }
                delay(5500)
                runCatching { GuardSetup.rebindIfStalled(context) }
            }
            refresh++
        }
        if (actual.restrictedSettingsBlocked == true) {
            actions += R.string.halo_guard_restricted to {
                if (!GuardActivation.open(context, GuardActivation.Step.Restricted))
                    GuardSetupHelp.showUnavailable(context, R.string.halo_guard_restricted)
            }
        } else if (actual.canRestore && enabled && actual.enabled == true && !actual.running) {
            actions += R.string.halo_guard_repair to {
                vm.viewModelScope.launch {
                    try { GuardActivation.repair(context) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { Toast.makeText(context, R.string.halo_setup_review, Toast.LENGTH_LONG).show() }
                    refresh++
                }
                Unit
            }
        }
        val detail = if (actual.secureSettingsGranted) R.string.halo_guard_auto_recovery_hint else R.string.guide_recover_nogrant
        val heading = context.getString(R.string.guide_recover)
        val state = context.getString(if (enabled) R.string.st_on else R.string.st_off)
        val options = actions.map { (id, run) -> context.getString(id) to run } +
            listOf(context.getString(R.string.guide_instructions) to
                { GuardSetupHelp.showGuide(context) }, context.getString(android.R.string.cancel) to { Unit })
        val note = context.getString(R.string.halo_setup_named_status, heading, state) + "\n" +
            context.getString(detail) + "\n" + context.getString(R.string.guide_consent)
        app.orchard.tv.ui.components.TvSheet(context).choices(heading, options, note, options.lastIndex)
    }
    var help by remember { mutableIntStateOf(if (standard) R.string.local_home_hint else R.string.local_manual_guard_hint) }
    @Composable
    fun entry(
        id: Int, glyph: Glyph, hint: Int? = null, value: Int? = null, action: () -> Unit,
    ) {
        val requester = remember(id) { FocusRequester() }
        DisposableEffect(id, requester) {
            targets[id] = requester
            onDispose { targets.remove(id) }
        }
        GuardOption(id, glyph, requester, value = value, modifier = Modifier.onFocusChanged {
            if (it.isFocused && hint != null) help = hint
        }) {
            vm.guardSetupFocus = id
            action()
        }
    }
    val guardHint = when {
        health != null && !health.running && health.configured == false && health.previouslyConnected ->
            R.string.halo_guard_permission_removed
        health?.enabled == false && !health.running && status?.listenerConnected == true && !health.canRestore ->
            R.string.halo_guard_permission_missing_after_wake
        health?.enabled == true && !health.running -> R.string.guide_unbound_help
        else -> null
    }
    Column(Modifier.fillMaxSize().background(Day.backdrop).consumeTaps()
        .padding(horizontal = 27.dp, vertical = 24.dp)) {
        GuardSettingsHeading(R.string.local_manual_title) {
            (vm.overlay as? Overlay.ControlCenter)?.let { vm.overlay = it.back() }
        }
        Row(Modifier.fillMaxWidth().weight(1f).padding(top = 16.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(.296f).fillMaxHeight().background(
                Day.row,
                RoundedCornerShape(34.dp)).padding(20.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
                Box(Modifier.size(74.dp).background(Color(0xFFD5E5FD), RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center) { GlyphIcon(Glyph.Switches, Day.blue, 38.dp) }
                BasicText(stringResource(R.string.local_manual_title), style = Type.LargeTitle.copy(color = Day.ink, fontSize = 22.sp, textAlign = TextAlign.Center))
                val detail = if (help == R.string.local_home_hint) status?.home?.hint(help) ?: help else help
                BasicText(stringResource(detail), style = Type.Body.copy(color = Day.muted, fontSize = 16.sp, textAlign = TextAlign.Center, lineHeight = 22.sp))
            }
            Column(Modifier.weight(.68f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (standard) {
                    entry(R.string.cc_setup_home, Glyph.Home, R.string.local_home_hint, status?.home?.label() ?: R.string.halo_setup_cannot_confirm) {
                        open(GuardActivation.Step.Home, R.string.cc_setup_home)
                    }
                }
                entry(R.string.guide_access, Glyph.Shield, R.string.local_manual_guard_hint,
                    health?.let { GuardSetupHelp.guardLabel(it.running, it.enabled) } ?: R.string.halo_setup_cannot_confirm) {
                    open(GuardActivation.Step.Accessibility, R.string.guide_access)
                }
                if (guardHint != null) {
                    BasicText(stringResource(guardHint), Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        style = Type.Caption.copy(color = Day.muted, fontSize = 13.sp))
                }
                if (restrictedVisible) {
                    Box(Modifier.padding(top = 9.dp)) {
                        entry(R.string.halo_guard_restricted, Glyph.GuardKey, R.string.local_purpose_restricted) {
                            open(GuardActivation.Step.Restricted, R.string.halo_guard_restricted)
                        }
                    }
                }
                entry(R.string.cc_setup_revival, Glyph.GuardWake, R.string.local_manual_wake_hint,
                    when {
                        status?.listenerConnected == true -> R.string.halo_setup_guard_bound
                        status?.listenerUnsupported == true -> R.string.halo_setup_unsupported
                        status?.notificationAllowed == true -> R.string.guard_waiting_connection
                        else -> actual(status?.notificationAllowed)
                    }) {
                    open(GuardActivation.Step.Notification, R.string.cc_setup_revival, R.string.cc_setup_revival_where)
                }
                entry(R.string.guide_recover, Glyph.GuardRecover, R.string.local_manual_recovery_hint, status?.recoveryEnabled?.let { if (it) R.string.st_on else R.string.st_off }) { recovery() }
                entry(R.string.guide_overlay, Glyph.GuardLayers, R.string.local_manual_overlay_hint, actual(status?.overlay)) {
                    open(GuardActivation.Step.Overlay, R.string.guide_overlay, R.string.halo_setup_overlay)
                }
                entry(R.string.halo_setup_usage, Glyph.GuardKey, R.string.local_manual_usage_hint, actual(status?.usage)) {
                    open(GuardActivation.Step.Usage, R.string.halo_setup_usage)
                }
                entry(R.string.guide_background, Glyph.GuardPulse, R.string.local_manual_background_hint, actual(status?.battery)) {
                    open(GuardActivation.Step.Battery, R.string.guide_background, R.string.halo_setup_battery)
                }
                entry(R.string.guide_advanced, Glyph.Switches, R.string.local_manual_start_hint) {
                    val actions = mutableListOf<Pair<String, () -> Unit>>()
                    actions += context.getString(R.string.halo_setup_autostart) to {
                        open(GuardActivation.Step.Autostart, R.string.halo_setup_autostart)
                    }
                    if (restrictedVisible) actions += context.getString(R.string.halo_guard_restricted) to {
                        open(GuardActivation.Step.Restricted, R.string.halo_guard_restricted)
                    }
                    actions += context.getString(R.string.guide_recover) to { recovery(); Unit }
                    actions += context.getString(R.string.guide_instructions) to { GuardSetupHelp.showGuide(context) }
                    actions += context.getString(android.R.string.cancel) to { Unit }
                    app.orchard.tv.ui.components.TvSheet(context).choices(context.getString(R.string.guide_advanced),
                        actions, context.getString(R.string.local_manual_start_hint))
                }
                if (Build.VERSION.SDK_INT >= 23) {
                    entry(R.string.local_permissions_brightness, Glyph.Gear, R.string.local_manual_system_hint, actual(status?.writesSettings)) {
                        vm.verifyParentIfConfigured {
                            val target = LocalSetupPage.BrightnessSettings.intents(context).firstNotNullOfOrNull {
                                GuardSetupHelp.verifiedSettingsActivity(context, it)
                            }
                            if (target == null || runCatching { context.startActivity(target) }.isFailure)
                                GuardSetupHelp.showUnavailable(context, R.string.local_permissions_brightness)
                        }
                    }
                }
            }
        }
        val footer = if (Build.VERSION.SDK_INT >= 23) R.string.local_manual_footer else R.string.local_manual_footer_legacy
        BasicText(stringResource(footer), Modifier.fillMaxWidth().background(Day.row, RoundedCornerShape(50))
            .padding(horizontal = 22.dp, vertical = 7.dp),
            style = Type.Caption.copy(color = Color(HaloSettingsMaterial.permissionNotice),
                fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center))
    }
}

@Composable
private fun GuardSettingsHeading(title: Int, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Pressable(back, focusedScale = 1f, label = stringResource(R.string.guide_return)) { state ->
            Box(Modifier.size(37.dp).background(
                if (state.focused) Day.blue else Day.row, RoundedCornerShape(50)),
                contentAlignment = Alignment.Center) {
                GlyphIcon(Glyph.ChevronLeft, if (state.focused) Color.White else Day.ink, 22.dp)
            }
        }
        BasicText(stringResource(title), style = Type.LargeTitle.copy(color = Day.ink, fontSize = 25.sp))
    }
}

@Composable
private fun GuardOption(
    title: Int, glyph: Glyph, requester: FocusRequester, value: Int? = null,
    modifier: Modifier = Modifier, action: () -> Unit,
) {
    Pressable(action, modifier = modifier.fillMaxWidth(), focusRequester = requester, focusedScale = 1f) { state ->
        val fg = if (state.focused) Color.White else Day.ink
        val note = if (state.focused) Color.White else Color(HaloSettingsMaterial.rowValue)
        val grouped = app.orchard.tv.ui.wallpaper.LocalGroupedOptions.current
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = HaloSettingsMaterial.rowHeight.dp)
            .optionSurface(state.focused, if (grouped) Color.Transparent else Day.row,
                HaloSettingsMaterial.rowRadius.dp, divider = grouped)
            .padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            GlyphIcon(glyph, fg, 21.dp, fit = true)
            BasicText(stringResource(title), Modifier.weight(1f), style = Type.Body.copy(color = fg, fontSize = 16.sp))
            if (value != null) BasicText(stringResource(value), Modifier.widthIn(max = 142.dp),
                style = Type.Callout.copy(color = note, textAlign = TextAlign.End, fontSize = 14.sp))
            GlyphIcon(Glyph.ChevronRight, if (state.focused) fg else Color(HaloSettingsMaterial.arrow), HaloSettingsMaterial.valueArrow.dp)
        }
    }
}
