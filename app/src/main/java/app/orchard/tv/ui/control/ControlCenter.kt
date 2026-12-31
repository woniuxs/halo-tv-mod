package app.orchard.tv.ui.control

import androidx.compose.ui.semantics.contentDescription

import androidx.compose.ui.semantics.semantics

import app.orchard.tv.ui.components.TvSheet
import app.orchard.tv.system.NetKind

import app.orchard.tv.system.TvUtilities
import androidx.compose.ui.focus.onFocusChanged
import app.orchard.tv.ui.components.smoothBackground

import android.widget.Toast
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import android.view.KeyEvent as NativeKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import app.orchard.tv.ui.components.LocalPressableEnabled
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.animation.core.snap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidPath
import app.orchard.tv.ui.components.smoothRectPath
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.orchard.tv.guard.HomeGuardService
import app.orchard.tv.ui.components.RemoteDialog
import app.orchard.tv.ui.components.RemoteDialogInitialFocus
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.CcPage
import app.orchard.tv.HomeViewModel
import app.orchard.tv.Overlay
import app.orchard.tv.usesSettingsBackground
import app.orchard.tv.R
import app.orchard.tv.ui.components.settingsFallbackArtwork
import app.orchard.tv.ui.wallpaper.Day
import app.orchard.tv.ui.wallpaper.optionSurface
import app.orchard.tv.apps.SourceLooks
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.ControlLayout
import app.orchard.tv.settings.ControlTarget
import app.orchard.tv.settings.ControlEditor
import app.orchard.tv.settings.ControlItem
import app.orchard.tv.settings.Effects
import app.orchard.tv.settings.Restricted
import app.orchard.tv.settings.RestrictedKind
import app.orchard.tv.ui.home.kidsTimeLine
import app.orchard.tv.system.HisenseLaserPanel
import app.orchard.tv.system.HomeStatus
import app.orchard.tv.system.SourceKind
import app.orchard.tv.system.Sounds
import app.orchard.tv.system.OutputDevice
import app.orchard.tv.system.SystemProbe
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.components.dismissOnTap
import app.orchard.tv.ui.components.baked
import app.orchard.tv.ui.components.smoothCut
import app.orchard.tv.ui.components.smoothMask
import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.ui.home.MenuRow
import app.orchard.tv.ui.wallpaper.PhoneScanSettingsDialog
import app.orchard.tv.ui.wallpaper.rememberPhoneLink
import app.orchard.tv.ui.wallpaper.PhoneQr
import app.orchard.tv.ui.home.dateText
import app.orchard.tv.ui.home.timeText
import app.orchard.tv.ui.home.networkShortcutGlyph
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Palette
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.update.ReleaseNotes
import app.orchard.tv.update.Updates
import app.orchard.tv.update.PhoneUpdate
import app.orchard.tv.wallpaper.Wallpapers
import app.orchard.tv.wallpaper.ControlCenterFrost
import java.time.LocalDateTime
import kotlin.math.roundToInt
import app.orchard.tv.ui.theme.HaloText as BasicText


private val LocalRaisedMeter = staticCompositionLocalOf<androidx.compose.runtime.MutableState<Boolean>?> { null }
private val LocalVerticalControl = staticCompositionLocalOf { false }
private val LocalTopPair = staticCompositionLocalOf { false }
private val LocalMainControlGlass = staticCompositionLocalOf { false }

/**
 * tvOS Control Center: a glass panel that drops in from the top-right corner over a blurred Home.
 * Inputs open as a second page inside the same panel, the way tvOS shows audio routes.
 */
@Composable
private fun ControlBackdrop(
    floating: Boolean, reducedMotion: Boolean,
    frostedHome: androidx.compose.runtime.State<androidx.compose.ui.graphics.ImageBitmap?>?,
    placed: Boolean, visible: Boolean, raised: androidx.compose.runtime.State<Boolean>,
    panelAlpha: androidx.compose.runtime.State<Float>, onClose: () -> Unit,
) {
    val texture = if (floating && !reducedMotion) frostedHome?.value else null
    val showFrost = texture != null
    val haze = animateFloatAsState(if (showFrost) 1f else 0f,
        if (reducedMotion) snap() else tween(Motion.profile.focus, easing = Motion.Follow), label = "cc-haze")
    // Keep the gradient and paint across openings, never retain the private frame.
    val backdrop = remember { ControlCenterFrost.Backdrop() }
    if (placed) {
        Canvas(Modifier.fillMaxSize().then(if (visible) Modifier.dismissOnTap(onClose) else Modifier)) {
            val alpha = if (raised.value) 0f else panelAlpha.value
            if (!floating) drawRect(Color.Black, alpha = .52f * alpha)
            else backdrop.draw(drawContext.canvas.nativeCanvas, size.width, size.height, alpha,
                texture?.asAndroidBitmap(), haze.value, reducedMotion)
        }
    }
}

@Composable
fun ControlCenter(
    visible: Boolean,
    page: CcPage,
    vm: HomeViewModel,
    clockNow: State<LocalDateTime>,
    onOpen: (android.content.Intent) -> Unit,
    onClose: () -> Unit,
    /** An asynchronous sample must not invalidate the underlying desktop and tile list. */
    frostedHome: State<ImageBitmap?>? = null,
    focusInputSettings: Boolean = false,
    onTasks: () -> Unit,
) {
    val reducedMotion = LocalReducedMotion.current || ResourceBudget.current.staticGlass(
        androidx.compose.ui.platform.LocalView.current.isHardwareAccelerated)
    BackHandler(enabled = visible) {
        if (page == CcPage.Main) onClose()
        else (vm.overlay as? Overlay.ControlCenter)?.let { vm.overlay = it.back() }
    }

    val panelAlpha = animateFloatAsState(
        if (visible) 1f else 0f,
        if (reducedMotion) snap() else tween(if (visible) Motion.profile.openControls else Motion.profile.closeControls, easing = Motion.Follow),
        label = "cc-opacity",
    )
    val active = vm.resumed && !vm.screensaverVisible
    // Background checks can publish state to the entire Home while the first
    // focus frame is measured. Wait for the actual transition, including snap.
    LaunchedEffect(visible, active) {
        if (!visible || !active) return@LaunchedEffect
        snapshotFlow { panelAlpha.value >= 1f }.first { it }
        Updates.checkIfStale(maxAgeMs = Updates.CONTROL_CENTER_MAX_AGE_MS)
    }
    // Wait until Control Center has opened. Prepare masks off the input thread
    // and cancel pending work as soon as another page replaces it.
    if (active && visible && page == CcPage.Main && !AerialSettings.lowEnd && !reducedMotion) {
        val res = LocalContext.current.resources
        val density = LocalDensity.current
        LaunchedEffect(res, density) {
            // A timer can start uploading every settings icon while the opening
            // frame is still in flight. Wait for the actual fade to finish instead.
            snapshotFlow { panelAlpha.value >= 1f }.first { it }
            withFrameNanos { }
            withContext(Dispatchers.Default) {
                with(density) {
                    try {
                        app.orchard.tv.ui.wallpaper.prepareSettingsIcons(res, density)
                        app.orchard.tv.settings.SettingsBadge.load(res)?.prepareToDraw()
                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                        throw cancel
                    } catch (_: RuntimeException) {
                        // Some OEM loaders require the UI thread. Resolve on demand there.
                    }
                }
            }
        }
    }

    // Keep one composed main panel while Home is active. Closing removes its placement and
    // interaction, not its text layout and remembered resources. No hidden polling or decoder.
    var prepared by remember { mutableStateOf(false) }
    var warming by remember { mutableStateOf(false) }
    // Only subscribe to input while waiting for an idle interval. Do not restart
    // this effect on every D-pad press once the panel has been prepared.
    val idleKey = if (!visible && vm.resumed && !vm.screensaverVisible && (!prepared || warming)) {
        vm.lastInputAt
    } else 0L
    LaunchedEffect(visible, vm.resumed, vm.screensaverVisible, idleKey) {
        warming = false
        if (visible) prepared = true
        else if (!vm.resumed || vm.screensaverVisible) {
            prepared = false
            warming = false
        }
        else if (!prepared) {
            delay(1800)
            prepared = true
            warming = true
            repeat(3) { withFrameNanos { } }
            warming = false
        }
    }
    val covered = vm.overlay.usesSettingsBackground
    val panelPlaced by remember(visible, warming, active, covered) {
        derivedStateOf { active && !covered && (visible || warming || panelAlpha.value > 0f) }
    }
    val currentPage = if (visible) page else CcPage.Main
    if (currentPage == CcPage.Setup && active && visible) {
        GuardSettingsMenu(vm, true)
        return
    }
    if (currentPage == CcPage.ManualSetup && active) {
        ManualGuardSettings(vm)
        return
    }
    if (currentPage == CcPage.Update && visible && active) {
        CompositionLocalProvider(app.orchard.tv.ui.home.LocalLightMenu provides true) {
            UpdatePage(vm, true)
        }
        return
    }
    if (currentPage == CcPage.InputSettings && visible && active) {
        CompositionLocalProvider(app.orchard.tv.ui.home.LocalLightMenu provides true) {
            InputSettingsPage(vm, true)
        }
        return
    }
    val raised = remember(currentPage) { mutableStateOf(false) }
    val floating = currentPage == CcPage.Main && !Restricted.active
    // One texture behind all controls. Ease it in even when the worker finishes late.
    ControlBackdrop(floating, reducedMotion, frostedHome, panelPlaced && (!warming || visible),
        visible, raised, panelAlpha, onClose)
    Box(Modifier.fillMaxSize().padding(top = 24.dp, end = ControlCenterFrost.END_INSET.dp), contentAlignment = Alignment.TopEnd) {
        // Reuse within a Home visit only. Keeping the whole panel while another app is in front
        // retains its textures and subscriptions and competes with that app's startup memory.
        if ((prepared || visible) && active) {
            CompositionLocalProvider(LocalPressableEnabled provides (visible && active)) {
                Column(
                    Modifier.width((if (currentPage == CcPage.Setup) 364f else ControlCenterFrost.PANEL_WIDTH).dp)
                        .layout { measurable, constraints ->
                            if (panelPlaced) {
                                val placeable = measurable.measure(constraints)
                                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                            } else layout(0, 0) { }
                        }
                        .graphicsLayer {
                            alpha = if (raised.value) 0f else if (warming && !visible) 0.01f else panelAlpha.value
                            translationX = if (reducedMotion) 0f else (1f - alpha) * size.width * .018f
                            // The glass already owns its small cached layer. Do not retain a second
                            // framebuffer around the entire panel after the opening fade finishes.
                            compositingStrategy = CompositingStrategy.Auto
                        }
                        .then(if (visible) Modifier.consumeTaps() else Modifier)
                        .then(if (floating) Modifier else Modifier.background(Day.panel, Day.panelShape)),
                ) {
                    // The panel still fades as it opens. Within it, only the destination page
                    // needs to draw or participate in focus search.
                    key(currentPage) {
                        val takeFocus = visible && active
                        CompositionLocalProvider(LocalMainControlGlass provides floating, LocalRaisedMeter provides raised,
                            LocalReducedMotion provides reducedMotion) {
                            Box(Modifier.padding(if (floating) 2.dp else 16.dp)) {
                                when (currentPage) {
                                    CcPage.Main -> if (Restricted.active) KidsPage(vm, clockNow.value, takeFocus)
                                        else MainPage(vm, onTasks, takeFocus = takeFocus, poll = takeFocus, onOpen = onOpen)
                                    CcPage.Inputs -> InputsPage(vm, takeFocus, focusInputSettings, onOpen)
                                    CcPage.InputSettings -> InputSettingsPage(vm, takeFocus)
                                    CcPage.Update -> UpdatePage(vm, takeFocus)
                                    CcPage.Setup -> GuardSettingsMenu(vm, takeFocus)
                                    CcPage.ManualSetup -> Unit
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Control Center in Kids and Elders mode (Restricted): the time, volume and brightness, the day's
 * time left, and leaving the mode with the PIN. No inputs, network, settings or Personalize.
 */
@Composable
private fun KidsPage(vm: HomeViewModel, now: LocalDateTime, takeFocus: Boolean) {
    val first = remember { FocusRequester() }
    val otherBrightness = remember { FocusRequester() }
    val context = LocalContext.current
    val laser = remember { HisenseLaserPanel.usable(context) }
    val showsVolume = remember { OutputDevice.showsVolume(context) }
    val showsBrightness = remember { OutputDevice.showsBrightness() && !SystemProbe.hidesBrightness(context) }
    val xgimi = pollBrightness(vm, laser, enabled = takeFocus && showsBrightness)
    LaunchedEffect(takeFocus) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    Column {
        BasicText(timeText(now), style = Type.SmallClock.copy(fontSize = Type.LargeTitle.fontSize * 1.05f, color = Day.ink))
        BasicText(dateText(now), style = Type.Callout.copy(color = Day.muted))
        kidsTimeLine()?.let {
            Spacer(Modifier.height(6.dp))
            BasicText(it, style = Type.Callout.copy(color = Day.muted))
        }
        Spacer(Modifier.height(12.dp))
        // A box or stick has neither a panel nor, with its volume fixed, a sound level of its own (#1307).
        val initial = restrictedFocusTarget(showsVolume, showsBrightness)
        if (showsVolume) {
            VolumeRow(vm, first)
            Spacer(Modifier.height(6.dp))
        }
        if (showsBrightness) BrightnessRow(vm, if (initial == RestrictedFocusTarget.Brightness) first else otherBrightness, laser, xgimi)
        Spacer(Modifier.height(6.dp))
        MenuRow(
            Glyph.Shield,
            stringResource(if (Restricted.kind == RestrictedKind.Kids) R.string.cc_kids_leave else R.string.cc_elders_leave),
            onClick = vm::leaveKidsMode,
            focusRequester = first.takeIf { initial == RestrictedFocusTarget.Leave },
        )
    }
}

@Composable
private fun MainPage(vm: HomeViewModel, onTasks: () -> Unit, takeFocus: Boolean, poll: Boolean, onOpen: (android.content.Intent) -> Unit) {
    val supportFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    val setupFocus = remember { FocusRequester() }
    val updateFocus = remember { FocusRequester() }
    val inputsFocus = remember { FocusRequester() }
    val bootFocus = remember { FocusRequester() }
    var phoneOpen by remember { mutableStateOf(false) }
    var powerConfirmOpen by remember { mutableStateOf(false) }
    val powerFocus = remember { FocusRequester() }
    val phoneFocus = remember { FocusRequester() }
    var restore by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(restore, takeFocus) {
        if (takeFocus && restore != null) {
            withFrameNanos { }
            runCatching { restore?.requestFocus() }
            restore = null
        }
    }
    if (takeFocus && phoneOpen) PhoneScanSettingsDialog { phoneOpen = false; restore = phoneFocus }
    val context = LocalContext.current
    if (takeFocus && powerConfirmOpen) PowerConfirmation(
        onDismiss = { powerConfirmOpen = false; restore = powerFocus },
        onOpenGuard = {
            powerConfirmOpen = false
            vm.guardSetupFocus = R.string.guide_access
            vm.overlay = Overlay.ControlCenter(CcPage.ManualSetup)
        },
    )
    val laser = remember { HisenseLaserPanel.usable(context) }
    val showsVolume = remember { OutputDevice.showsVolume(context) }
    val showsBrightness = remember { OutputDevice.showsBrightness() && !SystemProbe.hidesBrightness(context) }
    var layout by remember { mutableStateOf(ControlLayout.load(context)) }
    var editing by remember { mutableStateOf(false) }
    val editFocus = remember { FocusRequester() }
    if (editing && takeFocus) {
        DisposableEffect(context) {
            val dialog = ControlEditor(context, showsVolume, true,
                onInteraction = { (context as? app.orchard.tv.MainActivity)?.restartIdleTimer() }) { layout = it }
            dialog.setOnDismissListener {
                editing = false
                val route = vm.overlay as? Overlay.ControlCenter
                if (route?.page == CcPage.Main && route.fromSettings) vm.overlay = route.back()
                else restore = editFocus
            }
            dialog.show()
            onDispose { dialog.setOnDismissListener(null); dialog.dismiss() }
        }
    }
    LaunchedEffect(takeFocus, vm.controlEditPending) {
        if (!takeFocus) {
            // The main page stays composed after closing. Do not reopen an interrupted popup.
            editing = false
            phoneOpen = false
            powerConfirmOpen = false
            restore = null
        } else if (vm.controlEditPending) {
            vm.controlEditPending = false
            editing = true
        }
    }
    // Keep an unsupported hint in the brightness slot on boxes, without probing their nonexistent panel.
    val sliders = remember(layout, showsVolume) { layout.sliders(showsVolume, brightness = true) }
    val xgimi = pollBrightness(vm, laser, enabled = poll && showsBrightness && ControlItem.Brightness in sliders && ControlItem.Brightness !in layout.replacements)
    val first = remember { FocusRequester() }
    val volumeFocus = remember { FocusRequester() }
    val brightnessFocus = remember { FocusRequester() }
    LaunchedEffect(poll) {
        if (poll) {
            delay(300)
            vm.refreshSources(maxAgeMs = 30_000)
        }
    }
    val route = vm.overlay as? Overlay.ControlCenter
    val entryFocus = when {
        route?.focusSupport == true && ControlItem.Support !in layout.hidden -> supportFocus
        route?.focusWallpaper == true && ControlItem.Hero !in layout.hidden -> first
        route?.focusSettings == true -> settingsFocus
        route?.returnFrom == CcPage.Inputs && ControlItem.Input !in layout.hidden && ControlItem.Input !in layout.replacements -> inputsFocus
        route?.returnFrom == CcPage.Setup && ControlItem.Guard !in layout.hidden && ControlItem.Guard !in layout.replacements -> setupFocus
        route?.returnFrom == CcPage.Update && ControlItem.Update !in layout.hidden -> updateFocus
        route?.returnFrom == CcPage.InputSettings && vm.bootTargetLabel() != null -> bootFocus
        else -> settingsFocus
    }
    LaunchedEffect(takeFocus, entryFocus) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        runCatching { entryFocus.requestFocus() }
    }

    Column(Modifier.fillMaxWidth().heightIn(max = 492.dp),
        verticalArrangement = Arrangement.spacedBy(if (vm.bootTargetLabel() != null) 4.dp else 8.dp)) {
        @Composable
        fun replacement(target: ControlTarget, round: Boolean = false) {
            val glyph = Glyph.entries.first { it.icon == target.icon && it.controlSize }
            val open: () -> Unit = {
                if (!vm.noteHomeLocked()) {
                    val row = when (target) {
                        ControlTarget.Color -> R.string.clock_text_color
                        ControlTarget.ClockSize -> R.string.clock_bar_size
                        ControlTarget.Effects -> R.string.st_effects
                        ControlTarget.Hours -> R.string.halo_desktop_clock_format
                        ControlTarget.Shortcuts -> R.string.desktop_shortcut_title
                        ControlTarget.ClockPosition -> R.string.clock_bar
                        ControlTarget.Time -> R.string.halo_show_home_time
                        ControlTarget.Date -> R.string.halo_show_home_date
                        ControlTarget.Capacity -> R.string.st_device_capacity
                        ControlTarget.Source -> R.string.island_source
                        ControlTarget.Playing -> R.string.island_music
                        ControlTarget.Flip -> R.string.halo_clock_format
                        ControlTarget.Diagnostic -> R.string.local_diag_label
                        else -> target.setting
                    }
                    vm.overlay = when {
                        target.group == 4 -> Overlay.WallpaperPicker(saverPage = true, initialRow = row)
                        target == ControlTarget.Local -> Overlay.WallpaperPicker(localVideos = false)
                        target == ControlTarget.Online -> Overlay.WallpaperPicker()
                        else -> Overlay.Wallpaper(category = target.category, initialRow = row)
                    }
                }
            }
            if (round) QuickControl(glyph, stringResource(target.shortLabel), onClick = open)
            else ControlMenuRow(glyph, stringResource(target.label), onClick = open)
        }
        // A vendor settings link takes the same slot as a meter, never a new fourth row.
        val towers = sliders.isNotEmpty()
        @Composable fun topActions() {
        if (ControlItem.Hero !in layout.hidden) {
            WallpaperFeatureCard(focusRequester = first) { if (!vm.noteHomeLocked()) vm.overlay = Overlay.WallpaperPicker() }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                ControlMenuRow(Glyph.HaloSettings, stringResource(R.string.cc_halo_settings),
                    focusRequester = settingsFocus, onClick = { vm.overlay = Overlay.Wallpaper() })
            }
            if (ControlItem.Guard !in layout.hidden) Box(Modifier.weight(1f)) {
                val target = layout.replacements[ControlItem.Guard]
                if (target != null) replacement(target)
                else ControlMenuRow(Glyph.HaloDesktopGuard, stringResource(R.string.cc_setup_title), focusRequester = setupFocus,
                    onClick = { vm.guardSetupFocus = 0; vm.overlay = Overlay.ControlCenter(CcPage.Setup) })
            }
        }
        }
        if (towers) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ControlCenterFrost.COLUMN_GAP.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompositionLocalProvider(LocalTopPair provides true) { topActions() }
                }
                CompositionLocalProvider(LocalVerticalControl provides true) {
                    sliders.forEach { item -> key(item) {
                        val substitute = layout.replacements[item]
                        if (substitute != null) Box(Modifier.width(ControlCenterFrost.QUICK_CONTROL_SIZE.dp)) { replacement(substitute) }
                        else if (item == ControlItem.Volume) VolumeRow(vm, volumeFocus, Modifier.width(ControlCenterFrost.QUICK_CONTROL_SIZE.dp))
                        else BrightnessRow(vm, brightnessFocus, laser, xgimi, panel = showsBrightness, requireConfirm = true, modifier = Modifier.width(ControlCenterFrost.QUICK_CONTROL_SIZE.dp))
                    } }
                }
            }
        } else topActions()
        val quick = layout.visible(2)
        if (quick.isNotEmpty()) Row(Modifier.fillMaxWidth(),
            horizontalArrangement = if (quick.size == 5) Arrangement.SpaceBetween else Arrangement.SpaceEvenly) {
            quick.forEach { item -> key(item) {
                val target = layout.replacements[item]
                if (target != null) replacement(target, round = true)
                else when (item) {
                    ControlItem.Input -> QuickControl(Glyph.HaloSignalSource, stringResource(item.title), inputsFocus) {
                        vm.overlay = Overlay.ControlCenter(CcPage.Inputs)
                    }
                    ControlItem.Network -> QuickControl(networkShortcutGlyph(vm.network.kind), stringResource(if (vm.network.vpn) R.string.net_vpn else item.title)) {
                        val link = vm.network
                        TvSheet(context).network(link.kind == NetKind.Wifi,
                            link.kind == NetKind.Ethernet, link.vpn) { vm.openNetworkSettings(onOpen) }
                    }
                    ControlItem.SystemSettings -> QuickControl(Glyph.HaloSystemSettings, stringResource(item.title)) {
                        vm.verifyParentIfConfigured { onOpen(SystemProbe.settingsIntent(context)) }
                    }
                    ControlItem.Clean -> QuickControl(Glyph.HaloClearBackground, stringResource(item.title), onClick = onTasks)
                    ControlItem.Power -> QuickControl(Glyph.HaloPower, stringResource(item.title), powerFocus) { powerConfirmOpen = true }
                    else -> Unit
                }
            } }
        }
        val rows = layout.visible(4).filterNot { it.fixed }.chunked(2) + listOf(listOf(ControlItem.Support, ControlItem.Update))
        rows.forEachIndexed { index, items ->
            if (index == rows.lastIndex) BootTargetRow(vm, bootFocus)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { item -> key(item) { Box(Modifier.weight(1f)) {
                    val target = layout.replacements[item]
                    if (target != null) replacement(target)
                    else when (item) {
                        ControlItem.Change -> ControlMenuRow(Glyph.HaloChangeWallpaper, stringResource(R.string.cc_shuffle_wallpaper), onClick = vm::shuffleWallpaper)
                        ControlItem.Scan -> ControlMenuRow(Glyph.HaloScanSettings, stringResource(item.title), focusRequester = phoneFocus, onClick = { phoneOpen = true })
                        ControlItem.Child -> ControlMenuRow(Glyph.HaloChildMode, stringResource(item.title), onClick = { vm.toggleRestricted(RestrictedKind.Kids) })
                        ControlItem.Elder -> ControlMenuRow(Glyph.HaloElderMode, stringResource(item.title), onClick = { vm.toggleRestricted(RestrictedKind.Elders) })
                        ControlItem.Support -> ControlMenuRow(Glyph.HaloSupportAuthor, stringResource(item.title),
                            focusRequester = supportFocus, onClick = { vm.overlay = Overlay.Support() })
                        ControlItem.Update -> UpdateShortcut(Updates.available != null, updateFocus) { vm.overlay = Overlay.ControlCenter(CcPage.Update) }
                        else -> Unit
                    }
                } } }
                if (items.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Pressable(onClick = {
            if (!vm.noteHomeLocked()) vm.verifyParentIfConfigured { vm.controlEditPending = true }
        }, modifier = Modifier.fillMaxWidth(), focusRequester = editFocus, focusedScale = 1f) { state ->
            val ink = if (state.focused) Palette.OnFocus else Color.White
            Row(Modifier.fillMaxWidth().height(31.dp)
                .controlLens(state.focused)
                .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                GlyphIcon(Glyph.Pencil, Color(ControlCenterFrost.accent(Glyph.Pencil.name, state.focused)), 14.dp)
                BasicText(stringResource(R.string.v5_edit), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = Type.Body.copy(fontSize = 13.sp, color = ink))
            }
        }
        val guarded = vm.homeStatus == HomeStatus.Guarded || HomeGuardService.isRunning
        Row(Modifier.fillMaxWidth().height(20.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(ControlCenterFrost.STATUS_DOT_SIZE.dp).background(if (guarded) Palette.Green else Palette.Orange, CircleShape))
            Spacer(Modifier.width(5.dp))
            val footer = Type.Caption.copy(fontSize = 11.sp, color = Color.White.copy(alpha = .89f))
            BasicText(if (guarded) stringResource(R.string.cc_home_guarded)
                else stringResource(R.string.halo_setup_named_status, stringResource(R.string.cc_setup_title),
                    stringResource(R.string.halo_setup_guard_off)), style = footer, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(Updates.buildLabel, style = footer, maxLines = 1)
        }

    }
}

@Composable
private fun BootTargetRow(vm: HomeViewModel, focus: FocusRequester) {
    vm.bootTargetLabel()?.let { name ->
        ControlMenuRow(Glyph.HaloPower, stringResource(R.string.cc_boot), focusRequester = focus,
            onClick = { vm.overlay = Overlay.ControlCenter(CcPage.InputSettings, returnFrom = CcPage.Main) }, trailing = name)
    }
}

@Composable
internal fun PowerConfirmation(onDismiss: () -> Unit, onOpenGuard: () -> Unit) {
    val context = LocalContext.current
    val cancelFocus = remember { FocusRequester() }
    val connected = HomeGuardService.isRunning
    val entries = remember(connected) {
        if (connected) listOf(TvUtilities.PowerEntry.Menu) else TvUtilities.PowerEntry.values().toList()
    }
    ControlPopup(onDismiss = onDismiss) {
        Column(Modifier.width(510.dp).background(Day.panel, Day.panelShape)
            .padding(horizontal = 25.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(stringResource(R.string.halo_power), style=Type.Title.copy(color=Day.ink,fontSize=22.sp))
            Spacer(Modifier.height(6.dp))
            BasicText(stringResource(R.string.halo_power_warning),
                style = Type.Body.copy(color = Day.muted, fontSize = 14.sp, textAlign = TextAlign.Center))
            Spacer(Modifier.height(19.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                for (op in entries) {
                    Pressable(onClick = {
                        if (!Restricted.active) when (op) {
                            TvUtilities.PowerEntry.Setup -> onOpenGuard()
                            TvUtilities.PowerEntry.Menu -> {
                                onDismiss()
                                if (!HomeGuardService.showPowerMenu()) {
                                    val message = if (HomeGuardService.isRunning) R.string.halo_power_unavailable
                                        else R.string.halo_power_guard_off
                                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    }, modifier = Modifier.width(206.dp), focusedScale = 1.025f) { state ->
                        val ink=if(state.focused) Color.White else Day.ink
                        val accent=Color(op.accent)
                        val shape=RoundedCornerShape(24.dp)
                        val plate=if(state.focused) Modifier.background(Day.focus,shape)
                            else Modifier.background(Color.White.copy(alpha=.87f),shape)
                        Column(Modifier.fillMaxWidth().height(111.dp).then(plate).padding(horizontal=5.dp),
                            horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.Center) {
                            Box(Modifier.size(46.dp).background(
                                if(state.focused) Color.White.copy(alpha=.17f) else accent.copy(alpha=.11f), CircleShape),
                                contentAlignment=Alignment.Center) {
                                GlyphIcon(op.symbol,if(state.focused) Color.White else accent,26.dp)
                            }
                            Spacer(Modifier.height(8.dp))
                            BasicText(stringResource(op.title),style=Type.Body.copy(color=ink,fontSize=16.sp,
                                textAlign=TextAlign.Center),maxLines=2,overflow=TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(17.dp))
            Pressable(onClick=onDismiss,focusRequester=cancelFocus,focusedScale=1.015f) { state ->
                val plate=if(state.focused) Modifier.background(Day.focus,CircleShape)
                    else Modifier.background(Color.White.copy(alpha=.72f),CircleShape)
                Box(Modifier.fillMaxWidth().height(42.dp).then(plate),contentAlignment=Alignment.Center) {
                    BasicText(stringResource(android.R.string.cancel),
                        style=Type.Body.copy(color=if(state.focused) Color.White else Day.ink,fontSize=15.sp))
                }
            }
            RemoteDialogInitialFocus(cancelFocus)
        }
    }
}

@Composable
private fun WallpaperFeatureCard(focusRequester: FocusRequester, onClick: () -> Unit) {
    val art = app.orchard.tv.wallpaper.Wallpapers.backdrop ?: settingsFallbackArtwork()
    // The global crop cache must not keep old full-size wallpapers alive.
    val artToken = remember(art) { Any() }
    val plain = LocalReducedMotion.current
    Pressable(onClick = onClick, focusRequester = focusRequester, focusedScale = 1f, modifier = Modifier.fillMaxWidth()) { state ->
        val ink = if (state.focused) Palette.OnFocus else Color.White
        Row(Modifier.fillMaxWidth().height(66.dp).drawWithCache {
            val w = size.width.roundToInt().coerceAtLeast(1)
            val h = size.height.roundToInt().coerceAtLeast(1)
            val radius = ControlCenterFrost.capsuleRadius(w.toFloat(), h.toFloat())
            val mask = smoothMask(w, h, radius).asImageBitmap()
            val banner = if (state.focused) null else baked(listOf("cc-banner", w, h, artToken)) {
                smoothCut(art.asAndroidBitmap(), w, h, radius, cropToFill = true).asImageBitmap()
            }
            val fill = ColorFilter.tint(if (state.focused) Color.White else Color.Black.copy(alpha = 0.23f))
            val reflection = if (plain) null else ControlCenterFrost.Lens(w, h, density, false)
            onDrawBehind {
                if (banner != null) drawImage(banner)
                drawImage(mask, colorFilter = fill)
                reflection?.drawBannerRim(drawContext.canvas.nativeCanvas, radius) { r, corner ->
                    smoothRectPath(androidx.compose.ui.geometry.Rect(r.left, r.top, r.right, r.bottom), corner).asAndroidPath()
                }
            }
        }.padding(horizontal = ControlCenterFrost.ROW_HORIZONTAL_PADDING.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ControlCenterFrost.ROW_ICON_GAP.dp)) {
            GlyphIcon(Glyph.HaloWallpaperScreensaver, Color(ControlCenterFrost.accent(Glyph.HaloWallpaperScreensaver.name, state.focused)), ControlCenterFrost.ROW_ICON_SIZE.dp, control = true)
            BasicText(stringResource(R.string.home_wallpaper_screensaver), style = Type.Body.copy(color = ink, fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
internal fun UpdateShortcut(available: Boolean, focusRequester: FocusRequester? = null, open: () -> Unit) {
    Box {
        ControlMenuRow(Glyph.HaloSoftwareUpdate, stringResource(if (available) R.string.halo_update_new else R.string.halo_update_manage),
            onClick = open, focusRequester = focusRequester)
        if (available) Box(Modifier.align(Alignment.TopEnd)
            .padding(top = (ControlCenterFrost.UPDATE_DOT_Y - ControlCenterFrost.UPDATE_DOT_RADIUS).dp,
                end = (ControlCenterFrost.UPDATE_DOT_X - ControlCenterFrost.UPDATE_DOT_RADIUS).dp)
            .size((2 * ControlCenterFrost.UPDATE_DOT_RADIUS).dp).background(Color(0xFFFFC531), CircleShape))
    }
}

/** Individual frosted rows echo the wallpaper-tinted glass without another live blur. */
@Composable
internal fun ControlMenuRow(
    glyph: Glyph,
    text: String,
    onClick: () -> Unit,
    trailing: String? = null,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    CompactControlRow(modifier, glyph, text, focusRequester, trailing, onClick)
}

@Composable
private fun Modifier.controlGlass(focused: Boolean, adjusting: Boolean = false): Modifier {
    val floating = LocalMainControlGlass.current
    if (!floating) return optionSurface(focused, Day.row, 16.dp)
    if (focused && adjusting) return background(Color.White, CircleShape).border(2.dp, Color(0xFF517AE2), CircleShape)
    return controlLens(focused)
}

@Composable
private fun Modifier.controlLens(focused: Boolean, pair: Boolean = false): Modifier {
    val flat = app.orchard.tv.ui.wallpaper.staticSettings()
    if (focused && flat) return background(Color.White, if (pair) RoundedCornerShape(29.dp) else CircleShape)
    val lift = if (focused) {
        val offset = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(offset) {
            offset.animateTo(1f, tween(Motion.profile.release, easing = Motion.Follow))
        }
        drawWithContent {
            val shift = 1.2.dp.toPx() * offset.value
            drawContext.canvas.save()
            drawContext.canvas.translate(0f, -shift)
            drawContent()
            drawContext.canvas.restore()
        }
    } else this
    return lift.drawWithCache {
        val radius = if (pair) 29.dp.toPx() else size.minDimension / 2f
        val lens = ControlCenterFrost.Lens(size.width.roundToInt(), size.height.roundToInt(), density, flat)
        onDrawBehind { lens.draw(drawContext.canvas.nativeCanvas, radius, focused) }
    }
}

@Composable
private fun CompactControlRow(modifier: Modifier, glyph: Glyph, title: String, focus: FocusRequester? = null,
    trailing: String? = null, onClick: () -> Unit) {
    val compact = LocalMainControlGlass.current
    Pressable(onClick, modifier = modifier.fillMaxWidth(), focusRequester = focus, focusedScale = 1f) { state ->
        val ink = if (!compact) { if (state.focused) Color.White else Day.ink } else if (state.focused) Palette.OnFocus else Color.White
        if (compact && LocalVerticalControl.current && glyph == Glyph.HaloBrightness) {
            Box(Modifier.fillMaxWidth().height(ControlCenterFrost.METER_HEIGHT.dp)
                .semantics { contentDescription = title }
                .controlLens(state.focused)
            ) {
                Box(Modifier.align(Alignment.TopCenter).padding(top = ControlCenterFrost.METER_TOP.dp)) {
                    GlyphIcon(glyph, Color(ControlCenterFrost.accent(glyph.name, state.focused)),
                        ControlCenterFrost.METER_SIZE.dp, fit = true, control = true)
                }
                BasicText(stringResource(R.string.meter_unsupported), Modifier.align(Alignment.Center).padding(horizontal = 4.dp),
                    style = Type.Caption.copy(color = ink, textAlign = TextAlign.Center, lineHeight = 15.sp), maxLines = 3)
            }
        } else if (compact && LocalVerticalControl.current) {
            Column(Modifier.fillMaxWidth().height(ControlCenterFrost.METER_HEIGHT.dp)
                .controlLens(state.focused)
                .padding(horizontal = 5.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween) {
                GlyphIcon(glyph, Color(ControlCenterFrost.accent(glyph.name, state.focused)), 21.dp, fit = true, control = true)
                BasicText(title, style = Type.Caption.copy(color = ink, fontSize = 11.sp, textAlign = TextAlign.Center),
                    maxLines = 4, overflow = TextOverflow.Ellipsis)
                GlyphIcon(Glyph.ChevronRight, ink, 12.dp)
            }
        } else if (compact && LocalTopPair.current) {
            Column(Modifier.fillMaxWidth().height(ControlCenterFrost.TOP_PAIR_HEIGHT.dp)
                .controlLens(state.focused, pair = true)
                .padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically)) {
                GlyphIcon(glyph, Color(ControlCenterFrost.accent(glyph.name, state.focused)), 23.dp, fit = true, control = true)
                BasicText(title, style = Type.Body.copy(color = ink, fontSize = 12.sp, textAlign = TextAlign.Center),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } else Row(Modifier.fillMaxWidth().height(if (compact) 40.dp else 50.dp).controlGlass(state.focused)
            .padding(horizontal = if (compact) ControlCenterFrost.ROW_HORIZONTAL_PADDING.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) ControlCenterFrost.ROW_ICON_GAP.dp else 8.dp)) {
            GlyphIcon(glyph, if (compact) Color(ControlCenterFrost.accent(glyph.name, state.focused)) else ink, ControlCenterFrost.ROW_ICON_SIZE.dp, fit = true, control = true)
            BasicText(title, modifier = Modifier.weight(1f), style = Type.Body.copy(color = ink, fontSize = if (compact) 14.sp else Type.Body.fontSize),
                maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
            if (trailing == "›") GlyphIcon(Glyph.ChevronRight, ink, 12.dp)
            else if (trailing != null) BasicText(trailing, Modifier.widthIn(max = 146.dp),
                style = Type.Caption.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ControlPopup(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    RemoteDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalMainControlGlass provides false, app.orchard.tv.ui.home.LocalLightMenu provides true) {
            Box(Modifier.fillMaxSize().dismissOnTap(onDismiss), contentAlignment = Alignment.Center) { content() }
        }
    }
}

/**
 * Download an advertised release, or receive a signed update over the local network.
 */
@Composable
private fun UpdatePage(vm: HomeViewModel, takeFocus: Boolean) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    var manualOpen by remember { mutableStateOf(false) }
    val manualFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val pending = PhoneUpdate.ready
    LaunchedEffect(takeFocus) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    DisposableEffect(Unit) { onDispose { Updates.resetInstall() } }
    val canInstall = remember { Updates.canInstall(context) }
    val latest = Updates.available
    val state = Updates.install
    val notes = Updates.notes
    val notesButton = remember { FocusRequester() }
    var readingNotes by remember { mutableStateOf(false) }
    var showDownload by remember(state is Updates.Install.Downloading) { mutableStateOf(true) }
    Column(Modifier.fillMaxSize().background(Day.backdrop).consumeTaps().padding(44.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Pressable({ (vm.overlay as? Overlay.ControlCenter)?.let { vm.overlay = it.back() } }, focusedScale = 1f) { key ->
            Row(Modifier.background(if (key.focused) Day.blue else Color.Transparent, RoundedCornerShape(26.dp))
                .padding(9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlyphIcon(Glyph.ChevronLeft, if (key.focused) Color.White else Day.ink, 21.dp)
                BasicText(stringResource(R.string.halo_update_manage), style = Type.Title.copy(color = if (key.focused) Color.White else Day.ink))
            }
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.weight(.41f).fillMaxHeight().background(androidx.compose.ui.graphics.Brush.linearGradient(
                listOf(Color(0xFF3459CF), Color(0xFF7FACEB), Color(0xFF6745DA))), RoundedCornerShape(45.dp)),
                verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(100.dp).background(Color(0x3FFFFFFF), RoundedCornerShape(32.dp)),
                    contentAlignment = Alignment.Center) { GlyphIcon(Glyph.Download, Color.White, 46.dp) }
                BasicText(stringResource(R.string.halo_update_manage), style = Type.Title.copy(color = Color.White))
                BasicText(Updates.buildLabel, style = Type.Body.copy(color = Color.White))
                if (state is Updates.Install.Downloading) {
                    val fraction = state.fraction.coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth(.76f).height(9.dp).background(Color(0x40FFFFFF), CircleShape)) {
                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Color.White, CircleShape))
                    }
                    BasicText(stringResource(R.string.cc_update_downloading, (fraction * 100).roundToInt()),
                        style = Type.Body.copy(color = Color.White))
                }
            }
            Column(Modifier.weight(.59f).verticalScroll(rememberScrollState()).padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MenuRow(Glyph.Globe, stringResource(
            if (Updates.checkState == Updates.Check.Checking) R.string.halo_update_checking else R.string.halo_update_check
        ), focusRequester = first, onClick = { Updates.checkIfStale(force = true) })
        if (canInstall) {
            MenuRow(Glyph.Download, stringResource(R.string.halo_auto_update),
                trailing = stringResource(if (Updates.autoDownload) R.string.st_on else R.string.st_off),
                onClick = { Updates.chooseAutoDownload(!Updates.autoDownload) })
            BasicText(stringResource(R.string.halo_auto_update_hint), style = Type.Caption.copy(color = Day.muted),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        if (canInstall && latest != null) {
            MenuRow(
                Glyph.Download,
                when (state) {
                    is Updates.Install.Downloading -> stringResource(R.string.cc_update_downloading, (state.fraction * 100).toInt())
                    Updates.Install.Ready -> stringResource(R.string.halo_update_downloaded_install)
                    Updates.Install.Waiting -> stringResource(R.string.cc_update_waiting)
                    else -> stringResource(R.string.halo_update_online)
                },
                onClick = {
                    if (state is Updates.Install.Downloading) showDownload = true
                    else if (Updates.needsInstallPermission(context)) vm.verifyParentIfConfigured { Updates.install(context) }
                    else Updates.install(context)
                },
            )
        }
        if (canInstall && Updates.downloaded && state !is Updates.Install.Downloading && state != Updates.Install.Waiting) {
            var more by remember { mutableStateOf(false) }
            MenuRow(Glyph.HaloSettings, stringResource(R.string.halo_install_more),
                onClick = { more = !more }, trailing = if (more) "⌃" else "›")
            if (more) {
                MenuRow(Glyph.Download, stringResource(R.string.halo_update_compatible),
                    onClick = {
                        if (Updates.needsInstallPermission(context)) vm.verifyParentIfConfigured { Updates.installCompatible(context) }
                        else Updates.installCompatible(context)
                    })
                BasicText(stringResource(R.string.halo_update_compatible_hint), style = Type.Caption.copy(color = Day.muted),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            }
        }
        if (canInstall) {
            MenuRow(
                if (pending == null) Glyph.Cast else Glyph.Download,
                stringResource(if (pending == null) R.string.halo_update_manual else R.string.halo_update_phone_received),
                focusRequester = manualFocus, onClick = { manualOpen = true }, trailing = "›",
            )
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            BasicText(stringResource(R.string.halo_installed_build, Updates.buildLabel), style = Type.Caption.copy(color = Day.muted))
            if (latest != null) BasicText(stringResource(R.string.cc_update_available, latest), style = Type.Caption.copy(color = Day.muted))
            val result = when (Updates.checkState) {
                Updates.Check.Success -> if (latest == null) R.string.halo_update_current else null
                Updates.Check.Failed -> R.string.halo_update_check_failed
                else -> null
            }
            result?.let { BasicText(stringResource(it), style = Type.Caption.copy(color = Day.muted)) }
            updateStatus(state)?.let { BasicText(stringResource(it), style = Type.Caption.copy(color = Day.muted)) }
        }
        if (notes.isNotEmpty()) {
            MenuRow(Glyph.Info, stringResource(R.string.cc_update_notes, notes.first().version),
                onClick = { readingNotes = true }, focusRequester = notesButton, trailing = "›")
        }
    }
        }
    }
    if (takeFocus && state is Updates.Install.Downloading && showDownload && !manualOpen && !readingNotes) {
        val percent = (state.fraction.coerceIn(0f, 1f) * 100).roundToInt()
        app.orchard.tv.island.TransferDetails(stringResource(R.string.island_downloading), Glyph.Download,
            stringResource(R.string.island_percent, percent), percent, stringResource(R.string.halo_download_in_background)) {
            showDownload = false
        }
    }
    if (takeFocus && readingNotes && notes.isNotEmpty()) {
        val done = remember { FocusRequester() }
        fun leaveNotes() { readingNotes = false; runCatching { notesButton.requestFocus() } }
        RemoteDialog(onDismissRequest = ::leaveNotes, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            RemoteDialogInitialFocus(done)
            Column(Modifier.fillMaxSize().background(Day.backdrop).padding(44.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlyphIcon(Glyph.ChevronLeft, Day.ink, 21.dp)
                    BasicText(stringResource(R.string.cc_update_notes, notes.first().version), style = Type.Title.copy(color = Day.ink))
                }
                Column(Modifier.fillMaxSize().background(Day.panel, Day.panelShape).padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        app.orchard.tv.ui.wallpaper.SettingsHeaderLogo(42.dp, 12.dp)
                        BasicText("HaloTV " + notes.first().version, style = Type.Title.copy(color = Day.ink))
                    }
                    Box(Modifier.weight(1f)) { UpdateNotes(notes) }
                    Pressable(::leaveNotes, focusRequester = done, focusedScale = 1f,
                        modifier = Modifier.align(Alignment.End)) { key ->
                        Box(Modifier.width(196.dp).height(48.dp).background(if (key.focused) Day.blue else Color.White, CircleShape),
                            contentAlignment = Alignment.Center) {
                            BasicText(stringResource(R.string.halo_ann_ack),
                                style = Type.Headline.copy(color = if (key.focused) Color.White else Day.ink))
                        }
                    }
                }
            }
        }
    }
    if (takeFocus && manualOpen) {
        PhoneUpdateDialog(verifySystemAccess = { action -> vm.verifyParentIfConfigured(action = action) }, onDismiss = {
            manualOpen = false
            scope.launch {
                withFrameNanos { }
                runCatching { manualFocus.requestFocus() }
            }
        })
    }
}

private fun updateStatus(state: Updates.Install): Int? = when (state) {
    Updates.Install.Ready -> R.string.halo_auto_update_ready
    Updates.Install.Waiting -> R.string.cc_update_waiting
    Updates.Install.Opened -> R.string.cc_update_opened
    Updates.Install.NeedsPermission -> R.string.halo_update_install_permission
    Updates.Install.NeedsStoragePermission -> R.string.cc_update_storage_permission
    is Updates.Install.Failed -> when (state.reason) {
        Updates.Failure.Download -> R.string.cc_update_failed_download
        Updates.Failure.Blocked -> R.string.cc_update_failed_blocked
        Updates.Failure.NotOfficial -> R.string.cc_update_failed_signature
        Updates.Failure.NotNewer -> R.string.cc_update_failed_older
    }
    else -> null
}

@Composable
private fun PhoneUpdateDialog(verifySystemAccess: (() -> Unit) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    val ready = PhoneUpdate.ready
    val connection = rememberPhoneLink(ready == null)
    RemoteDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().dismissOnTap(onDismiss).padding(18.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.width(792.dp).heightIn(max = 460.dp).consumeTaps().background(Day.panel, Day.panelShape)
                    .verticalScroll(rememberScrollState()).padding(32.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlyphIcon(Glyph.Cast, Day.ink, 22.dp)
                    BasicText(stringResource(R.string.halo_update_manual), style = Type.LargeTitle.copy(color = Day.ink))
                }
                Spacer(Modifier.height(16.dp))
                if (ready == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier.width(244.dp).background(Color.White, RoundedCornerShape(31.dp)).padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            connection.link?.let { link ->
                                PhoneQr(link, 181.dp)
                            } ?: BasicText(
                                stringResource(if (connection.message == R.string.phone_guide_connecting)
                                    R.string.halo_update_qr_loading else connection.message),
                                style = Type.Caption.copy(color = Day.muted, textAlign = TextAlign.Center),
                            )
                            connection.link?.url?.let {
                                Spacer(Modifier.height(8.dp))
                                BasicText(it, style = Type.Caption.copy(color = Day.muted, textAlign = TextAlign.Center))
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            UpdateStep("1", stringResource(R.string.halo_update_step_connect))
                            UpdateStep("2", stringResource(R.string.halo_update_shared_qr))
                            UpdateStep("3", stringResource(R.string.halo_update_step_install))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    BasicText(stringResource(R.string.halo_update_phone_tv_only), style = Type.Callout.copy(color = Day.muted))
                } else {
                    BasicText(stringResource(R.string.halo_update_phone_confirm, Updates.current, ready.version),
                        style = Type.Headline.copy(color = Day.ink))
                    Spacer(Modifier.height(8.dp))
                    BasicText(stringResource(R.string.halo_update_phone_tv_only), style = Type.Callout.copy(color = Day.muted))
                    Spacer(Modifier.height(10.dp))
                    MenuRow(Glyph.Check, stringResource(R.string.halo_update_phone_install), focusRequester = focus, onClick = {
                        val install = {
                            PhoneUpdate.confirm(context, ready)
                            if (PhoneUpdate.ready == null) onDismiss()
                        }
                        if (Updates.needsInstallPermission(context)) verifySystemAccess(install) else install()
                    })
                    updateStatus(Updates.install)?.let { BasicText(stringResource(it), style = Type.Caption.copy(color = Day.muted)) }
                    MenuRow(Glyph.Trash, stringResource(R.string.halo_update_discard), onClick = {
                        PhoneUpdate.discard(ready)
                        onDismiss()
                    })
                }
                Spacer(Modifier.height(6.dp))
                MenuRow(Glyph.ChevronLeft, stringResource(R.string.halo_update_phone_back),
                    focusRequester = if (ready == null) focus else null, onClick = onDismiss)
            }
        }
        LaunchedEffect(ready) {
            withFrameNanos { }
            runCatching { focus.requestFocus() }
        }
    }
}

@Composable
private fun UpdateStep(number: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            BasicText(number, style = Type.Caption.copy(color = Day.ink))
        }
        BasicText(text, style = Type.Body.copy(color = Day.ink, lineHeight = 20.sp), modifier = Modifier.weight(1f))
    }
}

/**
 * What the update brings, release by release. The lines are not controls: focused (Down from the
 * install button), Up and Down scroll it a few lines at a time, and past either end focus moves on
 * as from any row. The panel has room for about ten lines under the install button and above the
 * QR code; a bar on the right shows how much more there is.
 */
@Composable
private fun UpdateNotes(notes: List<ReleaseNotes>) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    val step = with(LocalDensity.current) { 64.dp.toPx() }
    val glow by animateFloatAsState(if (focused) 1f else 0f, tween(140, easing = Motion.EaseOut), label = "notes-focus")
    val scrollable = scroll.maxValue > 0
    Box(Modifier.fillMaxWidth().background(Day.row, RoundedCornerShape(28.dp))) {
        Box(Modifier.matchParentSize().graphicsLayer { alpha = glow }.background(Day.blue, RoundedCornerShape(28.dp)))
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 280.dp)
                .onFocusChanged { focused = it.isFocused }
                .onKeyEvent { e ->
                    val down = when (e.nativeKeyEvent.keyCode) {
                        NativeKeyEvent.KEYCODE_DPAD_DOWN -> true
                        NativeKeyEvent.KEYCODE_DPAD_UP -> false
                        else -> return@onKeyEvent false
                    }
                    if (if (down) scroll.value >= scroll.maxValue else scroll.value <= 0) return@onKeyEvent false
                    if (e.type == KeyEventType.KeyDown) {
                        Sounds.step()
                        scope.launch { scroll.animateScrollBy(if (down) step else -step, spring(dampingRatio = 1f, stiffness = 500f)) }
                    }
                    true
                }
                .focusProperties { canFocus = scrollable }
                .focusable()
                .drawWithContent {
                    drawContent()
                    if (scroll.maxValue <= 0) return@drawWithContent
                    // The scroll bar, inside the right padding.
                    val track = size.height - 16.dp.toPx()
                    val thumb = (track * size.height / (size.height + scroll.maxValue)).coerceAtLeast(12.dp.toPx())
                    val top = 8.dp.toPx() + (track - thumb) * scroll.value / scroll.maxValue
                    drawRoundRect(
                        if (focused) Color.White else Day.muted,
                        topLeft = Offset(size.width - 6.dp.toPx(), top),
                        size = Size(2.5.dp.toPx(), thumb),
                        cornerRadius = CornerRadius(1.25.dp.toPx()),
                    )
                }
                .verticalScroll(scroll)
                .padding(start = 14.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        ) {
            notes.forEachIndexed { i, release ->
                if (i > 0) Spacer(Modifier.height(10.dp))
                if (notes.size > 1) BasicText(stringResource(R.string.cc_update_notes, release.version), style = Type.Headline.copy(color = if (focused) Color.White else Day.ink))
                release.changes.forEach { line ->
                    Row(Modifier.padding(top = 8.dp)) {
                        BasicText("•", style = Type.Body.copy(color = if (focused) Color.White else Day.ink), modifier = Modifier.width(10.dp))
                        BasicText(line, style = Type.Body.copy(color = if (focused) Color.White else Day.ink), modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** A round Control Center button: frosted at rest, white when focused. */
@Composable
private fun QuickControl(glyph: Glyph, label: String, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    val diameter = ControlCenterFrost.QUICK_CONTROL_SIZE.dp
    Pressable(onClick = onClick, focusRequester = focusRequester, focusedScale = 1f) { state ->
        Column(Modifier.width(diameter), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(diameter).controlLens(state.focused), contentAlignment = Alignment.Center) {
                GlyphIcon(glyph, Color(ControlCenterFrost.accent(glyph.name, state.focused)), ControlCenterFrost.QUICK_ICON_SIZE.dp, fit = true, control = true)
            }
            Box(Modifier.height(ControlCenterFrost.QUICK_CAPTION_HEIGHT.dp), contentAlignment = Alignment.Center) {
                BasicText(label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = Type.Caption.copy(color = Palette.Label, textAlign = TextAlign.Center))
            }
        }
    }
}

/**
 * A Control Center slider. When [requireConfirm] is set, OK toggles adjustment and Left/Right
 * navigate normally until adjustment begins. A touch drag steps the level across the row.
 */
@Composable
internal fun SliderRow(
    glyph: Glyph,
    level: Float,
    value: String,
    steps: Int,
    external: Boolean = false,
    onStep: (Int) -> Unit,
    requireConfirm: Boolean = false,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
    finish: (() -> Unit)? = null,
) {
    val tower = LocalVerticalControl.current
    var adjusting by remember { mutableStateOf(false) }
    if (tower && requireConfirm && adjusting) {
        val behind = LocalRaisedMeter.current
        val focus = remember { FocusRequester() }
        DisposableEffect(behind) {
            behind?.value = true
            onDispose { behind?.value = false }
        }
        RemoteDialog(onDismissRequest = { adjusting = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)) {
            RemoteDialogInitialFocus(focus)
            Box(Modifier.fillMaxSize().dismissOnTap { adjusting = false }.padding(end = 42.dp),
                contentAlignment = Alignment.CenterEnd) {
                SliderRow(glyph, level, value, steps, external, onStep,
                    focusRequester = focus, modifier = Modifier.width(ControlCenterFrost.QUICK_CONTROL_SIZE.dp), finish = { adjusting = false })
            }
        }
    }
    // Each step ticks, as focus does; a step past either end bumps instead. Read through state:
    // the drag handler below is made once and outlives this composition's values.
    val step by rememberUpdatedState { by: Int ->
        if (!external && ((by > 0 && level >= 0.999f) || (by < 0 && level <= 0.001f))) Sounds.limit() else Sounds.step()
        onStep(by)
    }
    val stepCount by rememberUpdatedState(steps.coerceAtLeast(1))
    val interactive = LocalPressableEnabled.current
    Pressable(
        onClick = { if (finish != null) finish() else if (requireConfirm) adjusting = !adjusting },
        focusedScale = if (tower) 1f else 1.03f,
        focusRequester = focusRequester,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused && !tower) adjusting = false },
        onKey = { e ->
            if (requireConfirm && !adjusting) return@Pressable false
            val code = e.nativeKeyEvent.keyCode
            if (tower && (code == NativeKeyEvent.KEYCODE_DPAD_UP || code == NativeKeyEvent.KEYCODE_DPAD_DOWN)) {
                if (e.type == KeyEventType.KeyDown) step(if (code == NativeKeyEvent.KEYCODE_DPAD_UP) 1 else -1)
                return@Pressable true
            }
            if (code != NativeKeyEvent.KEYCODE_DPAD_LEFT && code != NativeKeyEvent.KEYCODE_DPAD_RIGHT) return@Pressable false
            if (e.type == KeyEventType.KeyDown) step(if (code == NativeKeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
            true
        },
    ) { state ->
        val fg = if (!LocalMainControlGlass.current) { if (state.focused) Color.White else Day.ink } else if (state.focused) Palette.OnFocus else Palette.Label
        val fraction by animateFloatAsState(level, spring(dampingRatio = 1f, stiffness = 700f), label = "slider-level")
        val touch = Modifier
                .fillMaxWidth()
                .then(if (!interactive) Modifier else Modifier.pointerInput(tower) {
                    // The level only moves in the steps the system takes, so the drag is counted
                    // out in steps rather than set to an exact point.
                    kotlinx.coroutines.coroutineScope {
                        var travelled = 0f
                        var flush: kotlinx.coroutines.Job? = null
                        var movedAt = 0L
                        detectDragGestures(
                            onDragStart = { flush?.cancel(); travelled = 0f },
                            onDragCancel = { flush?.cancel(); travelled = 0f },
                        ) { change, delta ->
                            val dx = if (tower) -delta.y else delta.x
                            val span = if (tower) size.height else size.width
                            if (span == 0 || !dx.isFinite()) return@detectDragGestures
                            change.consume()
                            movedAt = android.os.SystemClock.uptimeMillis()
                            travelled = (travelled + dx).coerceIn(-span.toFloat(), span.toFloat())
                            if (flush?.isActive != true) flush = launch {
                                while (android.os.SystemClock.uptimeMillis() - movedAt < 250L) {
                                    val pitch = span.toFloat() / stepCount
                                    if (pitch <= 0f || kotlin.math.abs(travelled) < pitch) break
                                    val by = if (travelled > 0) 1 else -1
                                    travelled -= by * pitch
                                    step(by)
                                    androidx.compose.runtime.withFrameNanos { }
                                }
                            }
                        }
                    }
                })
        if (tower) {
            Box(touch.height(if (finish == null) ControlCenterFrost.METER_HEIGHT.dp else 258.dp).clip(CircleShape)
                .then(when {
                    finish != null -> Modifier.background(Color(0xDC22334E))
                    state.focused -> Modifier.background(Color(0xFF426DBC))
                    else -> Modifier.controlLens(false)
                })
                .drawWithCache {
                    val highlight = state.focused
                    onDrawBehind {
                        val height = fraction.coerceIn(0f, 1f) * size.height
                        drawRect(if (highlight && adjusting) Color(0xFF92C9FF) else Color.White.copy(alpha = .90f),
                            topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - height),
                            size = Size(size.width, height))
                    }
                }) {
                Box(Modifier.align(Alignment.TopCenter).padding(top = ControlCenterFrost.METER_TOP.dp)) {
                    GlyphIcon(glyph, Color(ControlCenterFrost.accent(glyph.name, fraction >= .78f)),
                        ControlCenterFrost.METER_SIZE.dp, level = level, fit = true, control = true)
                }
                // The fill boundary can cross a numeral. Use a small contrast backing only near the midpoint.
                val overlap = fraction in 0.40f..0.60f
                val readout = Modifier.align(Alignment.Center)
                    .then(if (overlap) Modifier.background(Color(0xBD12213B), CircleShape) else Modifier)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                BasicText(value, readout, style = Type.Caption.copy(
                    color = if (fraction > .60f) Palette.OnFocus else Color.White,
                    textAlign = TextAlign.Center), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        } else Row(touch.controlGlass(state.focused, adjusting)
                .height(50.dp).padding(horizontal = ControlCenterFrost.ROW_HORIZONTAL_PADDING.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlyphIcon(glyph, fg, ControlCenterFrost.ROW_ICON_SIZE.dp, level = level, fit = true, control = true)
            if (!external) Canvas(Modifier.weight(1f).height(6.dp)) {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(fg.copy(alpha = 0.2f), cornerRadius = r)
                drawRoundRect(fg, size = Size(size.width * fraction, size.height), cornerRadius = r)
            }
            BasicText(
                value,
                style = (if (external) Type.Callout else Type.Headline).copy(color = fg, textAlign = TextAlign.End),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (external) Modifier.weight(1f) else Modifier.widthIn(min = 28.dp, max = 80.dp),
            )
        }
    }
}

@Composable
private fun VolumeRow(vm: HomeViewModel, focusRequester: FocusRequester, modifier: Modifier = Modifier) {
    val volume = vm.volume
    // A sound system over HDMI-CEC holds the volume; the TV's own level stands still, so neither
    // it nor its mute is shown, and the steps still go to the sound system (issue #1562).
    SliderRow(
        glyph = Glyph.HaloVolume,
        level = if (volume.muted || volume.external) 0f else volume.fraction,
        value = when {
            volume.external -> stringResource(R.string.cc_volume_external)
            volume.muted -> stringResource(R.string.cc_muted)
            else -> volume.level.toString()
        },
        steps = volume.max,
        external = volume.external,
        onStep = vm::adjustVolume,
        requireConfirm = true,
        focusRequester = focusRequester,
        modifier = modifier,
    )
}

/** Reads the level every 700 ms while the brightness row is on screen. Neither the DLP light
 * engine nor the picture service announces a change, and the TV's own slider can be moved with the
 * panel still up, so nothing else would refresh either.
 *
 * Only the on-screen copy polls: the closed panel draws this page once at 1 %, so that its first
 * opening is not its first draw (ControlCenter's warm path), and a LaunchedEffect runs from there
 * too — that copy would read the picture service for a panel nobody can see.
 */
@Composable
private fun pollBrightness(vm: HomeViewModel, laser: Boolean, enabled: Boolean): Boolean {
    val context = LocalContext.current
    var xgimi by remember(context, enabled) { mutableStateOf(false) }
    LaunchedEffect(context, laser, enabled) {
        if (!enabled) return@LaunchedEffect
        xgimi = withContext(Dispatchers.Default) { SystemProbe.xgimiBrightnessLevel() != null }
        if (!xgimi && !laser) return@LaunchedEffect
        // XGIMI's Boost is discovered once, before the first poll; it has no saying on a laser set.
        if (xgimi) vm.discoverBrightnessBoost()
        while (isActive) {
            delay(700)
            vm.refreshBrightness()
        }
    }
    return xgimi
}

/**
 * Brightness where Aerial may change it; otherwise a row that opens the TV's picture settings, and
 * says so: a bare "Brightness" with no slider read as broken (Vidda 85V1F-S, FFalcon, issue #130).
 */
@Composable
private fun BrightnessRow(vm: HomeViewModel, focusRequester: FocusRequester, laser: Boolean, xgimi: Boolean, panel: Boolean = true,
    requireConfirm: Boolean = false, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // XGIMI (GMUI): the real brightness is the DLP light-engine level. It reads through the HAL
    // class (SystemProbe.xgimiBrightnessLevel) and, on this firmware, writes through it too, so the
    // row is a slider of the light engine's own levels (1..10) rather than a percentage of the
    // system setting that moves nothing. Poll the HAL while the row is on screen: the level can be
    // changed from the TV's own overlay, which does not pause Aerial, so no onResume or
    // screen_brightness observer ever fires for it.
    val level = if (panel) vm.brightness else null
    if (level == null) {
        val tclPanel = remember(context, panel) { panel && OutputDevice.hasTclPicturePanel(context) }
        ControlMenuRow(
            Glyph.HaloBrightness, stringResource(if (tclPanel) R.string.local_tcl_brightness_open else R.string.cc_brightness_in_settings),
            onClick = {
                vm.verifyParentIfConfigured {
                    if (panel && SystemProbe.openPictureSettings(context)) vm.overlay = Overlay.None
                    else Toast.makeText(context, R.string.halo_picture_unavailable_remote, Toast.LENGTH_LONG).show()
                }
            },
            trailing = if (LocalMainControlGlass.current) null else "›",
            modifier = modifier,
            focusRequester = focusRequester,
        )
    } else {
        SliderRow(
            glyph = Glyph.HaloBrightness,
            level = level,
            // A laser set's level is 11 notches of its own, not a percentage of anything: show the
            // notch, the number the TV's own slider shows (4, not 40).
            value = when {
                vm.brightnessBoost == true -> "10+"
                laser -> Math.round(level * HisenseLaserPanel.LEVEL_MAX).toString()
                else -> Math.round(level * 100).toString()
            },
            // Brightness.adjust moves 5% a step, and stops at 1%; XGIMI steps its own levels and a
            // Hisense laser set its own 11 notches. Only the drag pitch follows this; a key is one
            // step either way.
            steps = when {
                laser -> HisenseLaserPanel.LEVEL_MAX
                xgimi -> SystemProbe.xgimiBrightnessMax
                else -> 20
            },
            onStep = vm::adjustBrightness,
            requireConfirm = requireConfirm,
            focusRequester = focusRequester,
            modifier = modifier,
        )
    }
}

@Composable
private fun InputsPage(
    vm: HomeViewModel,
    takeFocus: Boolean,
    focusInputSettings: Boolean,
    onOpen: (android.content.Intent) -> Unit,
) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    val settings = remember { FocusRequester() }
    LaunchedEffect(takeFocus, focusInputSettings) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        val target = if ((focusInputSettings || vm.shownSources.isEmpty()) && vm.sources.isNotEmpty()) settings else first
        if (!runCatching { target.requestFocus() }.getOrDefault(false)) back.requestFocus()
        while (isActive) {
            vm.refreshSources()
            delay(if (vm.sources.any { it.kind != SourceKind.Usb }) 12_000L else 3_000L)
        }
    }
    Column(Modifier.heightIn(max = 470.dp).verticalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        MenuRow(Glyph.ChevronLeft, stringResource(R.string.cc_inputs), focusRequester = back,
            onClick = { (vm.overlay as? Overlay.ControlCenter)?.let { vm.overlay = it.back() } })
        val shown = vm.shownSources
        if (shown.isEmpty() && vm.sources.isNotEmpty()) {
            BasicText(stringResource(R.string.cc_all_inputs_hidden), style = Type.Callout.copy(color = Day.ink), modifier = Modifier.padding(14.dp))
        }
        if (vm.sources.none { it.kind != SourceKind.Usb }) {
            MenuRow(Glyph.Input, stringResource(R.string.cc_native_inputs), focusRequester = first.takeIf { shown.isEmpty() }, onClick = {
                if (SystemProbe.openInputPicker(context)) vm.overlay = Overlay.None
                else Toast.makeText(context, R.string.halo_inputs_unavailable_remote, Toast.LENGTH_LONG).show()
            })
            BasicText(stringResource(R.string.halo_inputs_remote_hint), style = Type.Caption.copy(color = Day.muted),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
        }
        val connected = stringResource(R.string.input_connected)
        shown.forEachIndexed { index, source ->
            key(source.id) {
                MenuRow(
                    glyph = when (source.kind) {
                        SourceKind.Hdmi, SourceKind.DisplayPort -> Glyph.Hdmi
                        SourceKind.Tuner -> Glyph.Antenna
                        SourceKind.Av -> Glyph.Av
                        SourceKind.Usb -> Glyph.Usb
                        SourceKind.Other -> Glyph.Input
                    },
                    rowHeight = if (shown.size >= 7) 42.dp else 44.dp,
                    text = source.label,
                    // What the owner named the input on its tile, else what HDMI-CEC reports.
                    trailing = SourceLooks.of(source.id)?.let { it.name ?: it.device?.let { d -> stringResource(d.label) } }
                        ?: source.deviceName ?: if (source.connected) connected else null,
                    focusRequester = first.takeIf { index == 0 },
                    onClick = { onOpen(source.intent) },
                )
            }
        }
        // Switching is this page's one job; what Aerial does with the inputs is a page further in.
        if (vm.sources.isNotEmpty()) {
            MenuRow(
                Glyph.Gear, stringResource(R.string.cc_inputs_settings),
                onClick = { (vm.overlay as? Overlay.ControlCenter)?.let { vm.overlay = it.copy(page = CcPage.InputSettings, focusInputSettings = false) } },
                focusRequester = settings,
            )
        }
    }
}

/**
 * What Aerial does with the inputs: which ones are tiles on Home (any number) and which one the
 * TV starts on (one, or none). Kept apart from the list that switches inputs.
 */
@Composable
private fun InputSettingsPage(vm: HomeViewModel, takeFocus: Boolean) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    val chosen = remember { FocusRequester() }
    val rows = remember { listOf(R.string.cc_inputs_list, R.string.cc_inputs_pin, R.string.cc_inputs_boot, R.string.cc_inputs_cec) }
    val details = remember { listOf(R.string.cc_inputs_list_hint, R.string.cc_inputs_pin_hint, R.string.cc_inputs_boot_hint, R.string.cc_inputs_cec_hint) }
    val callers = remember { List(rows.size) { FocusRequester() } }
    var page by remember { mutableIntStateOf(-1) }
    val shown = vm.shownSources
    fun name(source: app.orchard.tv.system.TvSource) = source.deviceName?.let { "${source.label} · $it" } ?: source.label
    LaunchedEffect(vm) { vm.refreshSources() }
    LaunchedEffect(takeFocus) {
        if (takeFocus) {
            withFrameNanos { }
            runCatching { callers[0].requestFocus() }
        }
    }
    val boot = AerialSettings.bootApp?.let { vm.entry(it)?.label ?: it }
        ?: shown.firstOrNull { it.id == AerialSettings.bootSource }?.let(::name)
        ?: stringResource(R.string.cc_inputs_boot_none)
    val labels = listOf("${shown.size} / ${vm.sources.size}", shown.count { it.id in AerialSettings.pinnedSources }.toString(),
        boot, stringResource(if (AerialSettings.cecSwitch) R.string.st_on else R.string.st_off))
    Column(Modifier.fillMaxSize().background(Day.backdrop).consumeTaps().padding(42.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Pressable({ (vm.overlay as? Overlay.ControlCenter)?.let { vm.overlay = it.back() } }, focusedScale = 1f) { key ->
            Row(Modifier.background(if (key.focused) Day.blue else Color.Transparent, CircleShape).padding(9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                val ink = if (key.focused) Color.White else Day.ink
                GlyphIcon(Glyph.ChevronLeft, ink, 21.dp)
                BasicText(stringResource(R.string.cc_inputs_settings), style = Type.Title.copy(color = ink))
            }
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(26.dp)) {
            Column(Modifier.weight(.4f).fillMaxHeight().background(androidx.compose.ui.graphics.Brush.linearGradient(
                listOf(Color(0xFF3459CF), Color(0xFF799CF4), Color(0xFF6745DA))), RoundedCornerShape(45.dp)).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(100.dp).background(Color(0x36FFFFFF), RoundedCornerShape(32.dp)),
                    contentAlignment = Alignment.Center) { GlyphIcon(Glyph.Input, Color.White, 48.dp) }
                BasicText(stringResource(R.string.cc_inputs_settings), style = Type.Title.copy(color = Color.White))
                BasicText(stringResource(R.string.cc_inputs_overview), style = Type.Body.copy(color = Color.White, textAlign = TextAlign.Center))
            }
            Column(Modifier.weight(.6f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEachIndexed { index, id ->
                    app.orchard.tv.ui.wallpaper.ValueRow(stringResource(id), labels[index], callers[index]) { page = index }
                }
            }
        }
    }
    if (page < 0) return
    val current = page
    fun close() { page = -1 }
    RemoteDialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val entries = if (current == 0) vm.sources else shown
        val initial = when (current) {
            0 -> entries.indexOfFirst { it.id !in AerialSettings.hiddenSources }
            1 -> entries.indexOfFirst { it.id in AerialSettings.pinnedSources }
            2 -> entries.indexOfFirst { it.id == AerialSettings.bootSource } + 1
            else -> if (AerialSettings.cecSwitch) 0 else 1
        }.coerceAtLeast(0)
        LaunchedEffect(Unit) {
            withFrameNanos { }
            if (runCatching { chosen.requestFocus() }.getOrNull() != true) runCatching { first.requestFocus() }
        }
        Column(Modifier.width(458.dp).heightIn(max = 442.dp).background(Day.panel, Day.panelShape)
            .padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(stringResource(rows[current]), Modifier.weight(1f), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = Type.Title.copy(color = Day.ink))
                Pressable(::close, focusRequester = first, focusedScale = 1f) { key ->
                    Box(Modifier.size(34.dp).background(if (key.focused) Day.blue else Day.row, CircleShape),
                        contentAlignment = Alignment.Center) {
                        BasicText("×", style = Type.Title.copy(color = if (key.focused) Color.White else Day.ink))
                    }
                }
            }
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (current == 3) {
                    listOf(true, false).forEachIndexed { i, yes ->
                        ChoiceRow(stringResource(if (yes) R.string.st_on else R.string.st_off), AerialSettings.cecSwitch == yes,
                            chosen.takeIf { i == initial }) { AerialSettings.chooseCecSwitch(yes); close() }
                    }
                } else {
                    if (current == 2) {
                        ChoiceRow(stringResource(R.string.cc_inputs_boot_none), !AerialSettings.hasBootTarget, chosen.takeIf { initial == 0 }) {
                            vm.chooseBootTarget()
                            close()
                        }
                        if (AerialSettings.bootApp != null) BasicText(boot, style = Type.Body.copy(color = Day.ink))
                    }
                    if (entries.isEmpty() && current != 2) BasicText(stringResource(
                        if (vm.sources.isNotEmpty()) R.string.cc_all_inputs_hidden else R.string.halo_inputs_remote_hint),
                        style = Type.Body.copy(color = Day.ink))
                    entries.forEachIndexed { i, source ->
                        val selected = when (current) {
                            0 -> source.id !in AerialSettings.hiddenSources
                            1 -> source.id in AerialSettings.pinnedSources
                            else -> source.id == AerialSettings.bootSource
                        }
                        key(source.id) {
                            ChoiceRow(name(source), selected, chosen.takeIf { if (current == 2) i + 1 == initial else i == initial }) {
                                when (current) {
                                    0 -> vm.setSourceHidden(source, selected)
                                    1 -> vm.setSourcePinned(source, !selected)
                                    else -> app.orchard.tv.settings.PortDialogs.confirm(context, name(source),
                                        AerialSettings.hasBootTarget && !selected) {
                                        if (!Restricted.active && vm.shownSources.any { it.id == source.id }) {
                                            vm.chooseBootTarget(sourceId = source.id)
                                            close()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            BasicText(stringResource(details[current]), style = Type.Caption.copy(color = Day.muted))
        }
    }
}

@Composable
private fun ChoiceRow(text: String, selected: Boolean, focusRequester: FocusRequester?, onClick: () -> Unit) {
    Pressable(onClick = onClick, focusRequester = focusRequester, focusedScale = 1f, modifier = Modifier.fillMaxWidth()) { state ->
        val fg = if (state.focused) Color.White else Day.ink
        Row(Modifier.fillMaxWidth().background(if (state.focused) Day.blue else Color.White, CircleShape)
            .heightIn(min = 44.dp).padding(horizontal = 15.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(text, style = Type.Body.copy(color = fg), modifier = Modifier.weight(1f))
            if (selected) GlyphIcon(Glyph.Check, fg, 16.dp)
        }
    }
}
