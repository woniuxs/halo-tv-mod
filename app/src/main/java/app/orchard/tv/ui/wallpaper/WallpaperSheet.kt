package app.orchard.tv.ui.wallpaper

import app.orchard.tv.ui.home.CLEAR_DOCK_PREVIEW
import app.orchard.tv.ui.home.FROST_DOCK_PREVIEW
import app.orchard.tv.system.MagicAppView
import app.orchard.tv.wallpaper.DesktopAvatar
import app.orchard.tv.ui.components.editHomeGreeting
import app.orchard.tv.ui.components.HaloSettingsMaterial
import androidx.compose.runtime.mutableIntStateOf

import android.os.Build
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import app.orchard.tv.Overlay
import app.orchard.tv.SettingsEntry
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import app.orchard.tv.announcements.Announcements
import app.orchard.tv.announcements.AnnouncementReader
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import app.orchard.tv.wallpaper.FamilyAlbum
import app.orchard.tv.wallpaper.FamilyEditor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import app.orchard.tv.settings.ControlSymbols
import app.orchard.tv.settings.SettingsBadge
import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.system.copyLimited
import app.orchard.tv.wallpaper.PhoneOnlineLibrary
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import app.orchard.tv.ui.components.LocalRemotePickerHost
import app.orchard.tv.ui.components.HomePreview
import app.orchard.tv.ui.components.RemoteDialog
import app.orchard.tv.ui.components.RemoteDialogInitialFocus
import app.orchard.tv.ui.components.RemotePicker
import app.orchard.tv.ui.components.RemotePickerHost
import app.orchard.tv.system.RemoteAppKeys
import androidx.compose.ui.viewinterop.AndroidView
import app.orchard.tv.wallpaper.LocalSaverSelection
import app.orchard.tv.wallpaper.OnlineSaverIntervals
import app.orchard.tv.wallpaper.ScreensaverVideos
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.orchard.tv.R
import app.orchard.tv.ui.components.settingsFallbackArtwork
import app.orchard.tv.apps.AppEntry
import app.orchard.tv.island.IslandPreferences
import app.orchard.tv.island.IslandSettings
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.ClockHours
import app.orchard.tv.settings.ClockMaterial
import app.orchard.tv.settings.DesktopShortcut
import app.orchard.tv.settings.Restricted
import app.orchard.tv.settings.RestrictedKind
import app.orchard.tv.settings.FocusStyle
import app.orchard.tv.settings.SettingsGroups
import app.orchard.tv.settings.ControlTarget
import app.orchard.tv.settings.UiSounds
import app.orchard.tv.settings.Effects
import app.orchard.tv.system.DeviceCapacityDisplay
import app.orchard.tv.ui.components.applySettingsBackground
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.components.dismissOnTap
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.wallpaper.homeGreetingLabel
import app.orchard.tv.wallpaper.PhoneDestination
import app.orchard.tv.wallpaper.AerialFormats
import app.orchard.tv.wallpaper.AerialQuality
import app.orchard.tv.wallpaper.Aerials
import app.orchard.tv.wallpaper.ScreensaverMode
import app.orchard.tv.system.SystemScreensaver
import app.orchard.tv.wallpaper.Wallpaper
import app.orchard.tv.wallpaper.WallpaperKind
import app.orchard.tv.wallpaper.DesktopText
import app.orchard.tv.wallpaper.Wallpapers
import app.orchard.tv.system.Landscapes
import app.orchard.tv.wallpaper.LocalVideoOrder
import app.orchard.tv.wallpaper.OnlineRotation
import app.orchard.tv.wallpaper.BingRotationStatus
import app.orchard.tv.ui.home.rememberDurationEditor
import app.orchard.tv.weather.Weather
import app.orchard.tv.weather.WeatherDisplay
import kotlinx.coroutines.Dispatchers
import app.orchard.tv.system.DiagLog
import app.orchard.tv.ui.components.TvSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.HttpURLConnection
import java.time.LocalTime
import kotlin.math.roundToInt
import app.orchard.tv.ui.theme.HaloText as BasicText

internal val LocalControlRow = compositionLocalOf { 0 }
// Daylight settings are scoped to this sheet. Media and system permission dialogs
// retain their own contrast and do not inherit the pale settings palette.
internal object Day {
    val ink = Color(HaloSettingsMaterial.ink)
    val muted = Color(HaloSettingsMaterial.muted)
    val blue = Color(HaloSettingsMaterial.focus)
    val row = Color(HaloSettingsMaterial.row)
    val selection = Color(HaloSettingsMaterial.railCurrent)
    val focus = androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(
        Color(HaloSettingsMaterial.blueStart), Color(HaloSettingsMaterial.blueEnd)))
    val backdrop = androidx.compose.ui.graphics.Brush.linearGradient(listOf(
        Color(HaloSettingsMaterial.backdropStart), Color(HaloSettingsMaterial.backdropLilac),
        Color(HaloSettingsMaterial.backdropBlue), Color(HaloSettingsMaterial.backdropEnd)))
    val panelShape = RoundedCornerShape(HaloSettingsMaterial.panelRadius.dp)
    val panel = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(
        Color(HaloSettingsMaterial.panelTop), Color(HaloSettingsMaterial.panelBottom)))
    fun badge(glyph: Glyph) = Color(HaloSettingsMaterial.categoryBadge(glyph))
}

internal val LocalSettingsSidebarFocus = compositionLocalOf<FocusRequester?> { null }

/**
 * Wallpaper selection occupies the screen; the other personalisation settings retain their sheet.
 * The QR code opens the phone page for sending photos and videos.
 */
@Composable
internal fun WallpaperSheet(
    visible: Boolean,
    picker: Overlay.WallpaperPicker?,
    settings: Overlay.Wallpaper?,
    islandPreferences: IslandPreferences,
    dockApps: () -> List<AppEntry>,
    islandApps: () -> List<AppEntry>,
    verifySystemAccess: (() -> Unit) -> Unit,
    onDismiss: () -> Unit,
    hiddenCount: Int,
    onHiddenApps: () -> Unit,
    onRecoverApps: () -> Unit,
    onHomeLock: (on: Boolean) -> Unit,
    onStartScreensaver: () -> Unit,
    onPin: (on: Boolean) -> Unit,
    /** Kids and Elders mode's setup (behind the PIN). */
    onKids: (RestrictedKind) -> Unit,
    /** Draw the closed sheet once, nearly clear, so that its first opening is not its first draw (HomeScreen). */
    onSettingsAction: (Int) -> Unit = {},
    onSourceShortcuts: () -> Unit = {},
) {
    val context = LocalContext.current
    val pickerHost = LocalRemotePickerHost.current
    val presentedPicker = rememberPresentedWallpaperPicker(visible, picker)
    val wallpaperOnly = presentedPicker != null
    val localVideos = presentedPicker?.localVideos
    var wallpaperCategory by remember(presentedPicker) { mutableIntStateOf(presentedPicker?.initialCategory ?: 0) }
    var lastSettings by remember { mutableStateOf<Overlay.Wallpaper?>(null) }
    SideEffect { if (settings != null) lastSettings = settings }
    val presentedSettings = settings ?: lastSettings
    val returnTo = presentedSettings?.returnTo
    // Select the destination before the first frame. Keep it while the outgoing sheet fades.
    var settingsCategory by remember(presentedSettings) {
        mutableIntStateOf(when {
            presentedSettings?.initialRow == R.string.st_effects -> PROFILE_SETTINGS_CATEGORY
            presentedSettings?.initialRow == R.string.st_device_capacity || presentedSettings?.initialRow == R.string.halo_show_network_speed -> 0
            presentedSettings?.category == 3 -> 0
            else -> presentedSettings?.category ?: returnTo?.category ?: 0
        })
    }
    var page by remember(presentedSettings) {
        val row = presentedSettings?.initialRow ?: 0
        mutableIntStateOf(when {
            returnTo == SettingsEntry.HiddenApps || returnTo == SettingsEntry.HomeUnlock -> 2
            else -> SettingsGroups.page(settingsCategory, row, false)
        })
    }
    val pageFocus = remember { FocusRequester() }
    val rail = SettingsGroups.rail(settingsCategory, false)
    val selectedTab = SettingsGroups.tab(settingsCategory, page, false)
    var settingsNavigationReady by remember(presentedSettings) { mutableStateOf(false) }
    val sheet = remember { MutableTransitionState(false) }
    sheet.targetState = visible
    var pendingRow by remember(settings, picker) {
        mutableIntStateOf(if (picker?.saverAudio == true) R.string.saver_sound else picker?.initialRow ?: settings?.initialRow ?: 0)
    }
    LaunchedEffect(pendingRow, visible, settingsNavigationReady, picker) {
        if (pendingRow == 0 || !visible || (picker == null && !settingsNavigationReady)) return@LaunchedEffect
        snapshotFlow { sheet.currentState && sheet.isIdle }.first { it }
        withFrameNanos { }
        withFrameNanos { }
        pendingRow = 0
    }
    val categoryStarts = remember { List(10) { FocusRequester() } }
    val remoteFirstFocus = remember { FocusRequester() }
    val settingsSidebarFocus = remember { FocusRequester() }
    val saverTypeFocus = remember { FocusRequester() }
    val phoneFocus = remember { FocusRequester() }
    val profileFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val islandFirstFocus = remember { FocusRequester() }
    val detailActionFocus = remember { FocusRequester() }
    val eldersActionFocus = remember { FocusRequester() }
    val enteredAt = remember(settings) { if (settings == null) 0L else android.os.SystemClock.elapsedRealtime() }
    LaunchedEffect(settings) {
        if (settings == null) return@LaunchedEffect
        snapshotFlow { sheet.currentState && sheet.isIdle }.first { it }
        withFrameNanos { }
        val target = when (returnTo) {
            null -> settingsSidebarFocus
            SettingsEntry.PinDisable -> categoryStarts[SettingsEntry.PinDisable.category]
            SettingsEntry.Elders -> eldersActionFocus
            else -> detailActionFocus
        }
        if (!runCatching { target.requestFocus() }.getOrDefault(false)) {
            runCatching { settingsSidebarFocus.requestFocus() }
        }
        // Removing the previous page can temporarily focus the first sidebar item.
        // Keep the destination until the returning control owns focus.
        settingsNavigationReady = true
        DiagLog.detail { "settings focus request ms=" + (android.os.SystemClock.elapsedRealtime() - enteredAt) }
    }
    val reducedMotion = staticSettings()
    var detailFocused by remember(presentedSettings, presentedPicker) { mutableStateOf(false) }
    fun returnToRail() {
        if (!runCatching { settingsSidebarFocus.requestFocus() }.getOrDefault(false)) {
            scope.launch {
                withFrameNanos { }
                if (detailFocused && !pickerHost.isOpen) runCatching { settingsSidebarFocus.requestFocus() }
            }
        }
    }
    BackHandler(enabled = visible) {
        when {
            pickerHost.dismiss() -> Unit
            detailFocused -> returnToRail()
            else -> onDismiss()
        }
    }

    // The phone page listens all along (PhoneServer.listen); the address is read again each time,
    // as the TV's may have changed.
    val profile = !wallpaperOnly && settingsCategory == PROFILE_SETTINGS_CATEGORY
    val inlinePhone = when {
        wallpaperOnly && wallpaperCategory == WALLPAPER_PHONE_UPLOAD -> PhoneDestination.Media
        !wallpaperOnly && settingsCategory == PHONE_SETTINGS_CATEGORY && page == 0 -> PhoneDestination.Settings
        else -> null
    }
    var phoneGeneration by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val (phoneLink, phoneMessage) = rememberPhoneLink(
        visible && inlinePhone != null,
        refresh = phoneGeneration,
    )
    // The entry rail and header get the first frame. Defer the detail subtree
    // only for normal entry, never for shortcuts, restored focus or reduced motion.
    val stage = visible && !wallpaperOnly && !reducedMotion && settings != null &&
        settings.category == null && settings.returnTo == null && settings.initialRow == 0
    var detailReady by remember(settings, stage) { mutableStateOf(!stage) }
    LaunchedEffect(settings, stage) {
        if (stage) { withFrameNanos { }; detailReady = true }
    }
    val showWallpaperAdvisory = wallpaperOnly && wallpaperCategory != WALLPAPER_GIFTS
    val wallpaperTip = R.string.wallpaper_dynamic_advisory

    AnimatedVisibility(
        visibleState = sheet,
        enter = if (reducedMotion) androidx.compose.animation.EnterTransition.None else
            androidx.compose.animation.slideInVertically(tween(Motion.profile.page, easing = Motion.Follow)) { it / 34 },
        exit = if (wallpaperOnly) fadeOut(tween(if (reducedMotion) 0 else Motion.profile.header, easing = Motion.EaseOut)) else ExitTransition.None,
    ) {
        val sheetLayout = Modifier.fillMaxSize().background(Day.backdrop).consumeTaps()
            .padding(start = if (wallpaperOnly) 27.dp else 24.dp, end = if (wallpaperOnly) 25.dp else 25.dp, top = if (wallpaperOnly) 22.dp else 30.dp, bottom = 24.dp)
        val panel: @Composable () -> Unit = {
            val scroll = key(presentedPicker, presentedSettings) { rememberScrollState() }
            // Only allocate scroll controllers for pages that have actually been composed.
            val categoryScrolls = key(presentedSettings) {
                rememberSaveable(saver = categoryScrollSaver) { mutableMapOf<Int, ScrollState>() }
            }
            val titleStyle = Type.LargeTitle.copy(color = Day.ink, fontWeight = FontWeight.Bold, fontSize = 28.sp)
            Column(Modifier.fillMaxSize()) {
                if (wallpaperOnly) {
                    Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(WALLPAPER_PANE_GAP)) {
                        Row(Modifier.width(WALLPAPER_SIDEBAR_WIDTH), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                            SettingsHeaderLogo(37.dp, 10.dp)
                            val heading = stringResource(R.string.home_wallpaper_screensaver)
                            // Measure both lines within the actual header. In particular,
                            // the second line of the English title used to be ellipsized.
                            androidx.compose.foundation.text.BasicText(
                                heading, Modifier.weight(1f), style = titleStyle,
                                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                                    minFontSize = 13.sp, maxFontSize = 28.sp, stepSize = 1.sp),
                                maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicText(stringResource(WALLPAPER_TITLES[wallpaperCategory]), Modifier.weight(1f).padding(start = 3.dp),
                            style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    if (wallpaperOnly) {
                        key(presentedPicker) {
                            WallpaperCategorySidebar(wallpaperCategory, visible, settingsSidebarFocus, saverTypeFocus) { index ->
                                if (!pickerHost.isOpen && wallpaperCategory != index) {
                                    wallpaperCategory = index
                                    if (scroll.value != 0 || scroll.isScrollInProgress) scope.launch { scroll.scrollTo(0) }
                                }
                            }
                        }
                    } else {
                        val detailFocus = when (rail) {
                            PROFILE_SETTINGS_CATEGORY -> profileFocus
                            PHONE_SETTINGS_CATEGORY -> if (AerialSettings.homeAppearanceLocked || app.orchard.tv.settings.Restricted.active) FocusRequester.Cancel else phoneFocus
                            0, 4 -> categoryStarts[rail]
                            8 -> islandFirstFocus
                            else -> pageFocus
                        }
                        SettingsSidebar(rail, detailFocus, settingsSidebarFocus) { index ->
                            if (!pickerHost.isOpen && settingsNavigationReady && rail != index) {
                                settingsCategory = index
                                page = 0
                                val target = categoryScrolls[index] ?: scroll
                                if (target.value != 0 || target.isScrollInProgress) scope.launch { target.scrollTo(0) }
                            }
                        }
                    }
                    Spacer(Modifier.width(if (wallpaperOnly) WALLPAPER_PANE_GAP else SETTINGS_PANE_GAP))
                    Column(Modifier.weight(1f).fillMaxHeight()
                        .onFocusChanged { detailFocused = it.hasFocus }.focusGroup()
                        .focusProperties { left = settingsSidebarFocus }) {
                        val groupLabels = remember(rail, wallpaperOnly) {
                            if (wallpaperOnly) emptyList() else SettingsGroups.labels(rail, false)
                        }
                        if (!wallpaperOnly) {
                            BasicText(stringResource(SETTINGS_TITLES[rail]),
                                Modifier.fillMaxWidth().height(62.dp).padding(top = 9.dp),
                                style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (groupLabels.size > 1) SectionTabs(groupLabels, selectedTab, pageFocus, settingsSidebarFocus) { index ->
                                if (settingsNavigationReady && !pickerHost.isOpen && selectedTab != index) {
                                    val destination = SettingsGroups.destination(rail, index, false)
                                    settingsCategory = destination.first
                                    page = destination.second
                                    val target = categoryScrolls[settingsCategory] ?: scroll
                                    scope.launch { target.scrollTo(0) }
                                }
                            }
                        }
                        // A spatial left search can land on a completely different category.
                        // Keep horizontal navigation inside tab strips and media grids.
                        val body = Modifier.fillMaxWidth().weight(1f).focusProperties {
                            if (groupLabels.size > 1) {
                                onExit = {
                                    if (requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Up && !pickerHost.isOpen)
                                        pageFocus.requestFocus()
                                }
                            }
                        }.focusGroup().onPreviewKeyEvent { event ->
                            val key = event.nativeKeyEvent
                            if (key.keyCode != android.view.KeyEvent.KEYCODE_DPAD_LEFT ||
                                pickerHost.isOpen || (wallpaperOnly && wallpaperCategory != 2 && wallpaperCategory != WALLPAPER_GIFTS)) false
                            else {
                                if (key.action == android.view.KeyEvent.ACTION_DOWN && key.repeatCount == 0) returnToRail()
                                true
                            }
                        }
                        CompositionLocalProvider(LocalSettingsSidebarFocus provides settingsSidebarFocus,
                            LocalControlRow provides if (visible && sheet.isIdle && (settingsNavigationReady || wallpaperOnly)) pendingRow else 0) {
                            when {
                                !detailReady && !settingsNavigationReady -> Spacer(Modifier.weight(1f))
                                profile -> Column(body) {
                                    ProfileSettings(profileFocus, onHomeLock) {
                                        onKids(RestrictedKind.Elders)
                                    }
                                }
                                inlinePhone != null -> Column(body.verticalScroll(scroll).latestBringIntoView(scroll)) {
                                    PhoneConnectionGuide(phoneLink, inlinePhone,
                                        Modifier.background(Day.row, RoundedCornerShape(24.dp)).padding(18.dp),
                                        message = phoneMessage)
                                    if (phoneLink != null) {
                                        Spacer(Modifier.height(16.dp))
                                        PhoneBrowserAddress(phoneLink, Modifier.fillMaxWidth())
                                    }
                                    if (inlinePhone == PhoneDestination.Settings && !AerialSettings.homeAppearanceLocked &&
                                        !app.orchard.tv.settings.Restricted.active) {
                                        Spacer(Modifier.height(10.dp))
                                        ResetPhoneLink(phoneFocus) { phoneGeneration++ }
                                    }
                                }
                                wallpaperOnly && wallpaperCategory == WALLPAPER_GIFTS ->
                                    GiftPreferences(body.verticalScroll(scroll).latestBringIntoView(scroll), settingsSidebarFocus)
                                wallpaperOnly && wallpaperCategory == 5 -> Column(body.verticalScroll(scroll).latestBringIntoView(scroll)) {
                                    VideoWallpaperSources(visible)
                                }
                                wallpaperOnly && wallpaperCategory == 2 -> ScreensaverSettings(scroll, body, saverTypeFocus, visible)
                                wallpaperOnly -> Column(body.verticalScroll(scroll).latestBringIntoView(scroll)) {
                                    key(presentedPicker, wallpaperCategory) {
                                        WallpaperRows(
                                            showDialogs = visible,
                                            builtinsOnly = wallpaperCategory == 1,
                                            sourcesOnly = wallpaperCategory == 3,
                                            initialFocus = false,
                                            initiallyShowLocal = localVideos == false && wallpaperCategory == 0,
                                        )
                                    }
                                }
                                else -> key(settingsCategory) {
                                    val category = settingsCategory
                                    SettingsPage(
                                        category, page, onSettingsAction, categoryStarts.getOrNull(category) ?: remoteFirstFocus, islandFirstFocus,
                                        detailActionFocus, eldersActionFocus, returnTo, hiddenCount, islandPreferences, dockApps, islandApps,
                                        verifySystemAccess, onHiddenApps, onRecoverApps, onHomeLock, onPin, onKids, onSourceShortcuts,
                                        modifier = body,
                                        entryRow = presentedSettings?.initialRow ?: 0,
                                        scroll = categoryScrolls.getOrPut(category) { ScrollState(0) },
                                    )
                                }
                            }
                        }
                    }
                }
                if (showWallpaperAdvisory) {
                    Spacer(Modifier.height(8.dp))
                    SettingsInfoCard(wallpaperTip, Modifier.heightIn(min = 34.dp), centered = true, maxLines = Int.MAX_VALUE)
                }
            }
        }
        Box(Modifier.fillMaxSize()) {
            // Keep the actual row, scroll position and focus in place behind the chooser.
            // Skip the opaque sheet rather than capturing another full-screen wallpaper.
            Box(Modifier.drawWithContent {
                if (pickerHost.desktopPreview == null) drawContent()
            }.then(sheetLayout)) { panel() }
            if (visible) pickerHost.Overlay(Modifier.matchParentSize())
        }
    }
}


@Composable
private fun ScreensaverSettings(
    scroll: androidx.compose.foundation.ScrollState,
    modifier: Modifier,
    typeFocus: FocusRequester,
    showDialogs: Boolean,
) {
    val context = LocalContext.current
    val mode = Wallpapers.screensaver
    val jump = LocalControlRow.current
    if (jump != 0) LaunchedEffect(jump) {
        val ready = when (jump) {
            R.string.saver_sound -> mode == ScreensaverMode.Videos || mode == ScreensaverMode.Aerial
            R.string.halo_clock_format -> mode == ScreensaverMode.FlipClock
            R.string.halo_saver_playback -> mode == ScreensaverMode.Photos || mode == ScreensaverMode.Videos
            R.string.ss_show_time -> mode in listOf(ScreensaverMode.Aerial, ScreensaverMode.Bing, ScreensaverMode.Photos, ScreensaverMode.Videos, ScreensaverMode.DesktopResume)
            R.string.ss_show_caption -> mode in listOf(ScreensaverMode.Aerial, ScreensaverMode.Bing, ScreensaverMode.Photos, ScreensaverMode.Videos, ScreensaverMode.DesktopResume)
            R.string.halo_saver_interval -> mode !in listOf(ScreensaverMode.DesktopResume, ScreensaverMode.System, ScreensaverMode.FlipClock)
            R.string.ss_delay -> mode != ScreensaverMode.System
            else -> true
        }
        if (!ready) android.widget.Toast.makeText(context, R.string.cx_saver_notice, android.widget.Toast.LENGTH_SHORT).show()
    }
    var mediaHint by remember(mode) { mutableStateOf<String?>(null) }
    var timingHint by remember(mode) { mutableStateOf<String?>(null) }
    val footer = mediaHint ?: timingHint
    Column(modifier) {
        Column(Modifier.weight(1f).verticalScroll(scroll).latestBringIntoView(scroll)) {
            Group(footer = { mediaHint = it }) { note ->
                val kind = when (mode) {
                    ScreensaverMode.Bing -> ScreensaverMode.Photos
                    ScreensaverMode.Aerial -> ScreensaverMode.Videos
                    else -> mode
                }
                Choices(R.string.ss_kind, null, note,
                    listOf(
                        ScreensaverMode.FlipClock to R.string.ss_flip_clock,
                        ScreensaverMode.DesktopResume to R.string.ss_desktop_resume,
                        ScreensaverMode.Photos to R.string.look_photos,
                        ScreensaverMode.Videos to R.string.look_movies,
                    ) + (if (mode == ScreensaverMode.System) listOf(mode to R.string.ss_system) else emptyList()),
                    kind, { if (it != kind) Wallpapers.chooseScreensaver(it) }, firstFocusRequester = typeFocus, hintOf = {
                        if (it == ScreensaverMode.DesktopResume) stringResource(R.string.saver_resume_sound_hint) else null
                    })
                if (kind == ScreensaverMode.Photos) Choices(R.string.look_source, null, note,
                    listOf(ScreensaverMode.Photos to R.string.saver_local_photos, ScreensaverMode.Bing to R.string.halo_saver_bing),
                    mode, Wallpapers::chooseScreensaver)
                if (kind == ScreensaverMode.Videos) Choices(R.string.look_source, null, note,
                    listOf(ScreensaverMode.Videos to R.string.saver_local_video, ScreensaverMode.Aerial to R.string.saver_online_video),
                    mode, Wallpapers::chooseScreensaver)
                if (mode == ScreensaverMode.Aerial || mode == ScreensaverMode.Videos) {
                    Choices(R.string.saver_sound, stringResource(R.string.saver_sound_hint), note,
                        listOf(true to R.string.st_on, false to R.string.st_off),
                        AerialSettings.saverSound, AerialSettings::chooseSaverSound)
                }
                if (Wallpapers.screensaver == ScreensaverMode.Photos || Wallpapers.screensaver == ScreensaverMode.Videos) {
                    LocalSaverControls(Wallpapers.screensaver == ScreensaverMode.Videos, note)
                }
                if (Wallpapers.screensaver == ScreensaverMode.FlipClock) {
                    Choices(R.string.halo_clock_format, null, note,
                        listOf(0 to R.string.look_desktop, 1 to R.string.halo_clock_24, 2 to R.string.halo_clock_12),
                        if (AerialSettings.flipFollows) 0 else if (AerialSettings.flipClock24Hour) 1 else 2,
                        { if (it == 0) AerialSettings.followDesktopClock() else AerialSettings.chooseFlipClock24Hour(it == 1) })
                    Choices(R.string.flip_clock_dim_text, null, note,
                        listOf(true to R.string.st_on, false to R.string.st_off),
                        AerialSettings.flipClockDimText, AerialSettings::chooseFlipClockDimText)
                    Choices(R.string.halo_flip_seconds, null, note,
                        listOf(true to R.string.st_on, false to R.string.st_off),
                        AerialSettings.flipClockSeconds, AerialSettings::chooseFlipClockSeconds)
                    Choices(R.string.flip_background, null, note,
                        listOf(false to R.string.flip_classic, true to R.string.flip_magic),
                        AerialSettings.flipClockMagic, AerialSettings::chooseFlipClockMagic)
                }
                when (Wallpapers.screensaver) {
                    ScreensaverMode.Aerial -> {
                        OnlineSaverDuration(video = true, note = note)
                        AerialQualityControls(note)
                    }
                    ScreensaverMode.Bing -> OnlineSaverDuration(video = false, note = note)
                    else -> Unit
                }
            }
            Spacer(Modifier.height(16.dp))
            Group(footer = { timingHint = it }) { note ->
                if (Wallpapers.screensaver in listOf(ScreensaverMode.Aerial, ScreensaverMode.Bing, ScreensaverMode.Photos, ScreensaverMode.Videos, ScreensaverMode.DesktopResume)) Choices(
                    R.string.ss_show_time, stringResource(R.string.ss_show_time_hint), note,
                    listOf(true to R.string.st_on, false to R.string.st_off),
                    AerialSettings.screensaverClock, AerialSettings::chooseScreensaverClock,
                )
                if (Wallpapers.screensaver in listOf(ScreensaverMode.Aerial, ScreensaverMode.Bing, ScreensaverMode.Photos, ScreensaverMode.Videos, ScreensaverMode.DesktopResume)) Choices(
                    R.string.ss_show_caption, stringResource(R.string.ss_show_caption_hint), note,
                    listOf(true to R.string.st_on, false to R.string.st_off),
                    AerialSettings.screensaverCaption, AerialSettings::chooseScreensaverCaption,
                )
                // The firmware's screensaver starts on the firmware's timer: Aerial's delay
                // did nothing there, and Xiaomi's 1 minute came before the 5 chosen (issue #675).
                if (Wallpapers.screensaver == ScreensaverMode.System) SettingRow(R.string.ss_delay, null, note) {
                    val delay = remember { SystemScreensaver.firmwareDelayMs(context) }
                    BasicText(
                        when {
                            delay == null -> stringResource(R.string.ss_delay_system)
                            delay == 0L -> stringResource(R.string.ss_delay_system_off)
                            else -> stringResource(R.string.ss_delay_system_minutes, ((delay + 30_000) / 60_000).coerceAtLeast(1).toInt())
                        },
                        style = Type.Body.copy(color = Day.muted),
                        modifier = Modifier.padding(end = 8.dp),
                    )
                } else Choices(
                    R.string.ss_delay, null, note,
                    AerialSettings.screensaverChoices.map {
                        it to if (it == AerialSettings.NEVER) stringResource(R.string.ss_never) else stringResource(R.string.ss_minutes, it)
                    },
                    AerialSettings.screensaverMinutes, AerialSettings::chooseScreensaverMinutes,
                )
                Choices(
                    R.string.ss_back, stringResource(R.string.ss_back_choice_hint), note,
                    listOf(true to R.string.ss_back_on, false to R.string.ss_back_off),
                    AerialSettings.backStartsScreensaver, AerialSettings::chooseBackStartsScreensaver,
                )
            }
        }
        footer?.let {
            BasicText(it, style = Type.Caption.copy(color = Day.muted),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp))
        }
    }
}

private val categoryScrollSaver = listSaver<MutableMap<Int, ScrollState>, Int>(
    save = { pages -> pages.flatMap { (index, state) -> listOf(index, state.value) } },
    restore = { entries -> entries.chunked(2).associateTo(mutableMapOf()) { it[0] to ScrollState(it[1]) } },
)

@Composable
private fun SettingsPage(
    category: Int,
    page: Int,
    onSettingsAction: (Int) -> Unit,
    remoteFirstFocus: FocusRequester,
    islandFirstFocus: FocusRequester,
    detailActionFocus: FocusRequester,
    eldersActionFocus: FocusRequester,
    returnTo: SettingsEntry?,
    hiddenCount: Int,
    islandPreferences: IslandPreferences,
    dockApps: () -> List<AppEntry>,
    islandApps: () -> List<AppEntry>,
    verifySystemAccess: (() -> Unit) -> Unit,
    onHiddenApps: () -> Unit,
    onRecoverApps: () -> Unit,
    onHomeLock: (Boolean) -> Unit,
    onPin: (Boolean) -> Unit,
    onKids: (RestrictedKind) -> Unit,
    onSourceShortcuts: () -> Unit,
    entryRow: Int,
    scroll: androidx.compose.foundation.ScrollState,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val shortcut = LocalControlRow.current
    if (category == 5 && shortcut == R.string.st_pin) LaunchedEffect(Unit) {
        runCatching { remoteFirstFocus.requestFocus() }
    }
    val locked = AerialSettings.homeAppearanceLocked && category in setOf(0, 1, 2, 4, 8)
    var hint by remember(category, page) { mutableStateOf<String?>(null) }
    val note: (String?) -> Unit = remember(category, page) { { hint = it } }
    Column(modifier) {
        if (!locked) {
            when (category) {
                0 -> VistaArtwork(84.dp) {
                    VistaClock(weather = false)
                    if (AerialSettings.clockPosition != 1) GlyphIcon(Glyph.Sun, Color.White, 48.dp,
                        Modifier.align(Alignment.CenterEnd).padding(end = 37.dp))
                }
                1 -> VistaArtwork(HaloSettingsMaterial.dockPreviewHeight(page).dp) { VistaDock(dockApps()) }
                2 -> if (page == 1) VistaArtwork(168.dp) {
                        VistaClock(weather = true)
                        val kind = Weather.now?.kind
                        GlyphIcon(when(kind) {
                            app.orchard.tv.weather.WeatherKind.Rain -> Glyph.CloudRain
                            app.orchard.tv.weather.WeatherKind.Snow -> Glyph.CloudSnow
                            else -> Glyph.CloudSun
                        }, Color.White, 60.dp, Modifier.align(Alignment.CenterEnd).padding(end = 42.dp))
                }
                4 -> VistaArtwork(92.dp) { VistaDock(dockApps()) }
                5, 9 -> VistaFamily()
                7 -> if (page == 0) VistaBrand()
                8 -> app.orchard.tv.island.IslandPreview(islandPreferences)
            }
        }
        Spacer(Modifier.height(5.dp))
        Column(Modifier.weight(1f).verticalScroll(scroll).latestBringIntoView(scroll)) {
        key(category, page) {
        SettingsGroup(grouped = !locked) {
        if (locked) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.desktop_locked_settings), style = Type.Body.copy(color = Day.ink))
                ActionChip(stringResource(R.string.desktop_unlock_action), Glyph.Shield,
                    focusRequester = when {
                        returnTo == SettingsEntry.HomeUnlock && category == 1 -> detailActionFocus
                        category == 8 -> islandFirstFocus
                        else -> remoteFirstFocus
                    }, onClick = {
                        if (AerialSettings.homeLocked) onHomeLock(false)
                        else onKids(RestrictedKind.Elders)
                    })
            }
        } else when (category) {
            0 -> {
                Choices(R.string.clock_text_color, null, note,
                    listOf(DesktopText.AUTO to R.string.clock_color_auto, 0 to R.string.look_white, 2 to R.string.look_dark) +
                        if (AerialSettings.clockTextColor == 1) listOf(1 to R.string.clock_dark_gray) else emptyList(),
                    AerialSettings.clockTextColor, AerialSettings::chooseClockTextColor, firstFocusRequester = remoteFirstFocus)
                Choices(R.string.settings_icon_visibility, stringResource(R.string.settings_icon_fade_hint), note,
                    listOf(0 to R.string.settings_icon_always, 1 to R.string.settings_icon_fade) +
                        if (AerialSettings.settingsIconVisibility == 2) listOf(2 to R.string.settings_icon_hidden) else emptyList(),
                    AerialSettings.settingsIconVisibility, AerialSettings::chooseSettingsIconVisibility)

                VistaShortcutSetting(note)
                MetricChoices(note)
            }
            1 -> {
                if (page == 0) {
                Choices(R.string.st_layout, stringResource(R.string.st_home_layout_hint), note,
                    listOf(0 to R.string.st_home_one_row, 1 to R.string.st_home_standard, 2 to R.string.st_home_double),
                    AerialSettings.homeLayout, AerialSettings::chooseHomeLayout, firstFocusRequester = remoteFirstFocus)

                Choices(R.string.st_columns, stringResource(R.string.st_columns_hint), note, AerialSettings.HOME_COLUMNS.map { it to it.toString() },
                    AerialSettings.homeColumns, AerialSettings::chooseHomeColumns)
                } else if (page == 1) {
                Choices(R.string.st_plate, stringResource(R.string.st_plate_hint), note,
                    listOf(0 to R.string.st_plate_glass, 1 to R.string.plate_liquid, 2 to R.string.st_plate_none),
                    AerialSettings.plateStyle, AerialSettings::choosePlateStyle)

                if (AerialSettings.homePlate || entryRow == R.string.halo_dock_animation) Choices(R.string.halo_dock_animation, null, note,
                    listOf(false to R.string.halo_dock_animation_none, true to R.string.halo_dock_animation_wave),
                    AerialSettings.dockWaveEnabled, AerialSettings::chooseDockWave)

                Choices(R.string.halo_dock_size, stringResource(R.string.halo_dock_size_hint), note,
                    listOf(0 to R.string.halo_dock_size_small, 1 to R.string.halo_dock_size_default, 2 to R.string.halo_dock_size_large),
                    AerialSettings.dockSize, AerialSettings::chooseDockSize)

                Choices(R.string.icon_shape, stringResource(R.string.icon_shape_hint), note,
                    listOf(0 to R.string.icon_rectangle, 1 to R.string.icon_square, 2 to R.string.icon_circle),
                    AerialSettings.iconShape, AerialSettings::chooseIconShape)

                Choices(R.string.st_names, stringResource(R.string.st_names_hint), note,
                    listOf(0 to R.string.st_names_focused, 1 to R.string.st_names_all, 2 to R.string.st_names_title),
                    AerialSettings.appNameStyle, AerialSettings::chooseAppNameStyle)

                Choices(R.string.halo_dock_inputs, stringResource(R.string.halo_dock_inputs_hint), note, ON_OFF,
                    AerialSettings.showDockInputs, AerialSettings::chooseShowDockInputs)

                } else {
                ValueRow(stringResource(R.string.v5_pin), "", remoteFirstFocus, shortcut = R.string.v5_pin,
                    action = onSourceShortcuts)
                Choices(R.string.st_home_lock, null, note, ON_OFF,
                    AerialSettings.homeLocked, onHomeLock,
                    lastFocusRequester = detailActionFocus.takeIf { returnTo == SettingsEntry.HomeUnlock })

                val hiddenRow = remember { BringIntoViewRequester() }
                val sidebar = LocalSettingsSidebarFocus.current
                var hiddenFocused by remember { mutableStateOf(false) }
                val hiddenHint = stringResource(R.string.st_hidden_apps_hint)
                if (hiddenFocused) LaunchedEffect(hiddenHint) {
                    note(hiddenHint)
                    // The note changes the viewport height. Bring the whole row in after relayout.
                    withFrameNanos { }
                    withFrameNanos { }
                    hiddenRow.bringIntoView()
                }
                ValueRow(stringResource(R.string.st_hidden_apps),
                    if (hiddenCount == 0) stringResource(R.string.st_hidden_none) else stringResource(R.string.st_hidden_count, hiddenCount),
                    detailActionFocus.takeIf { returnTo == SettingsEntry.HiddenApps }, shortcut = R.string.st_hidden_apps,
                    modifier = Modifier.focusProperties { sidebar?.let { left = it } }
                        .bringIntoViewRequester(hiddenRow).onFocusChanged { hiddenFocused = it.hasFocus },
                    action = onHiddenApps)
                ValueRow(stringResource(R.string.recover_apps),"",null,shortcut=R.string.recover_apps,
                    modifier=Modifier.focusProperties { sidebar?.let { left=it } }.onFocusChanged {
                        if(it.hasFocus) note(context.getString(R.string.recover_hint))
                    },action=onRecoverApps)
            }
            }
            2 -> {
                if (page == 0) {
                Choices(R.string.clock_bar, null, note,
                    listOf(0 to R.string.st_clock_left, 2 to R.string.clock_center, 3 to R.string.clock_status),
                    AerialSettings.clockPosition, AerialSettings::chooseClockPosition, firstFocusRequester = remoteFirstFocus)

                if ((AerialSettings.showHomeTime && AerialSettings.clockPosition != 3) || entryRow == R.string.clock_bar_size) Choices(R.string.clock_bar_size, null, note,
                    listOf(0 to R.string.clock_default, 1 to R.string.st_clock_large, 2 to R.string.desktop_extra_large),
                    AerialSettings.clockSizeMode, AerialSettings::chooseClockSizeMode)
                Choices(R.string.clock_material, null, note,
                    ClockMaterial.entries.map { it to it.label }, AerialSettings.clockMaterial,
                    AerialSettings::chooseClockMaterial, hintOf = { stringResource(it.homeHint()) },
                    homePreview = { material, preview, apply, back ->
                        ClockMaterialPanel(material, preview, apply, back)
                    })
                if (AerialSettings.clockLight || entryRow == R.string.desktop_weight) Choices(R.string.desktop_weight, null, note,
                    listOf(false to R.string.desktop_bold, true to R.string.desktop_light),
                    AerialSettings.clockLight, AerialSettings::chooseClockLight)

                if (AerialSettings.showHomeTime || entryRow == R.string.halo_desktop_clock_format) Choices(R.string.halo_desktop_clock_format, null, note,
                    listOf(ClockHours.System to R.string.st_clock_hours_system, ClockHours.H24 to R.string.halo_clock_24, ClockHours.H12 to R.string.halo_clock_12),
                    AerialSettings.clockHours, AerialSettings::chooseClockHours)

                Choices(R.string.halo_show_home_time, null, note, ON_OFF, AerialSettings.showHomeTime, AerialSettings::chooseShowHomeTime)

                Choices(R.string.halo_show_home_date, null, note,
                    listOf(0 to R.string.st_off, 1 to R.string.look_date, 2 to R.string.look_both),
                    if (!AerialSettings.showHomeDate) 0 else if (AerialSettings.showLunarDate) 2 else 1,
                    { AerialSettings.chooseShowHomeDate(it != 0); if (it != 0) AerialSettings.chooseShowLunarDate(it == 2) })
                } else if (page == 1) {
                Choices(R.string.wp_weather, null, note, WeatherDisplay.entries.map { it to it.label },
                    AerialSettings.weatherDisplay, AerialSettings::chooseWeatherDisplay)

                if (AerialSettings.showWeather || entryRow == R.string.wp_weather_city) WeatherCityRow()

                }
            }
            4 -> {
                Choices(R.string.st_focus_style, null, note,
                    listOf(FocusStyle.Standard to R.string.st_focus_standard, FocusStyle.HighContrast to R.string.st_focus_high,
                        FocusStyle.LiquidSlide to R.string.focus_liquid_slide, FocusStyle.Magic to R.string.focus_magic),
                    AerialSettings.focusStyle, AerialSettings::chooseFocusStyle, firstFocusRequester = remoteFirstFocus,
                    hintOf = { value -> stringResource(when (value) {
                                FocusStyle.HighContrast -> R.string.st_focus_high_hint
                                FocusStyle.Standard -> R.string.st_focus_standard_hint
                                FocusStyle.LiquidSlide -> R.string.focus_liquid_slide_hint
                                FocusStyle.Magic -> R.string.focus_magic_hint
                            }) })

                Choices(R.string.st_sounds, null, note,
                    AerialSettings.uiSounds.visible().map { it to it.label },
                    AerialSettings.uiSounds, { AerialSettings.chooseUiSounds(it) },
                    hintOf = { value -> when (value) {
                                UiSounds.Off -> null
                                UiSounds.Tv -> stringResource(R.string.st_sounds_tv_hint)
                                else -> stringResource(R.string.st_sounds_hint)
                            } })
                val host = LocalRemotePickerHost.current
                DisposableEffect(host) { onDispose { host.removeOwnedBy(RemoteAppKeys) } }
                ValueRow(stringResource(R.string.map_title), "", null,
                    highlight = if (host.isOpen) false else null) { onSettingsAction(R.string.map_title) }
                if (LocalControlRow.current == R.string.v5_edit) {
                val editor = remember { FocusRequester() }
                if (LocalControlRow.current == R.string.v5_edit) LaunchedEffect(Unit) {
                    runCatching { editor.requestFocus() }
                }
                ValueRow(stringResource(R.string.v5_edit), "", editor) { onSettingsAction(R.string.v5_edit) }
                }
            }
            5, 9 -> {
                val kind = if (category == 5) RestrictedKind.Kids else RestrictedKind.Elders
                if (kind == RestrictedKind.Kids) {
                    SettingRow(R.string.st_pin, null, note) {
                        PinChoice(onPin, remoteFirstFocus, detailActionFocus.takeIf { returnTo == SettingsEntry.PinEnable })
                    }
                    BasicText(
                        stringResource(R.string.st_pin_hint),
                        style = Type.Caption.copy(color = Day.muted),
                        modifier = Modifier.fillMaxWidth().padding(start = 17.dp, end = 17.dp, bottom = 14.dp),
                    )
                }
                val child = kind == RestrictedKind.Kids
                SettingRow(if (child) R.string.settings_children else R.string.settings_elders,
                    stringResource(if (child) R.string.kids_kind_kids_hint else R.string.kids_kind_elders_hint), note) {
                    ActionChip(
                        stringResource(if (child) R.string.settings_child_configure else R.string.settings_elder_configure),
                        Glyph.ChevronRight,
                        focusRequester = when {
                            !child -> eldersActionFocus
                            returnTo == SettingsEntry.Family -> detailActionFocus
                            else -> null
                        },
                        onClick = { onKids(kind) },
                    )
                }
            }
            7 -> if (page == 1) {
                AboutSettingsContent()
            } else {
                val updates = remember { FocusRequester() }
                val feedback = remember { FocusRequester() }
                val returnRow = LocalControlRow.current
                if (returnRow == R.string.halo_update_manage || returnRow == R.string.cc_support_feedback) {
                    LaunchedEffect(returnRow) {
                        val target = if (returnRow == R.string.halo_update_manage) updates else feedback
                        runCatching { target.requestFocus() }
                    }
                }
                ValueRow(stringResource(R.string.halo_update_manage), app.orchard.tv.BuildConfig.VERSION_NAME, updates) { onSettingsAction(R.string.halo_update_manage) }
                AnnouncementSetting()
                ValueRow(stringResource(R.string.cc_support_feedback), "", feedback) { onSettingsAction(R.string.cc_support_feedback) }
                var recording by remember { mutableStateOf(DiagLog.enabled(context)) }
                LaunchedEffect(recording) {
                    if (recording) {
                        delay(DiagLog.remainingMs(context).coerceAtLeast(1L))
                        recording = DiagLog.enabled(context)
                    }
                }
                fun confirmErase() {
                    TvSheet(context).ask(context.getString(R.string.sheet_clear), context.getString(R.string.sheet_clear_detail),
                        context.getString(R.string.local_diag_clear), R.drawable.ph_trash, danger = true) {
                        DiagLog.clear(context)
                        recording = false
                        android.widget.Toast.makeText(context, R.string.local_diag_cleared, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                ValueRow(stringResource(R.string.look_diagnostics), if (recording) stringResource(R.string.sheet_logging) else "",
                    remoteFirstFocus) {
                    fun menu(infoSelected: Boolean = false) {
                        val active = DiagLog.enabled(context)
                        recording = active
                        val options = mutableListOf<Pair<String, () -> Unit>>()
                        if (!active) options.add(context.getString(R.string.local_diag_start) to {
                            verifySystemAccess {
                                DiagLog.setEnabled(context, true)
                                menu()
                            }
                        })
                        val infoIndex = options.size
                        options.add(context.getString(R.string.sheet_diagnostics) to {
                            val info = context.resources.displayMetrics
                            val model = android.os.Build.MODEL
                            val sheet = TvSheet(context)
                            sheet.article(context.getString(R.string.sheet_diagnostics),
                                "HaloTV " + app.orchard.tv.BuildConfig.VERSION_NAME + " · " + app.orchard.tv.BuildConfig.FLAVOR,
                                "$model   ·   Android ${android.os.Build.VERSION.RELEASE}\n\n${info.widthPixels} × ${info.heightPixels}" +
                                    "\n\n" + context.getString(R.string.local_diag_hint))
                            sheet.dialog.setOnDismissListener {
                                if (context is android.app.Activity && !context.isFinishing && !context.isDestroyed) menu(true)
                            }
                        })
                        options.add(context.getString(if (active) R.string.local_diag_stop else R.string.local_diag_clear) to { verifySystemAccess { confirmErase() } })
                        TvSheet(context).choices(context.getString(if (active) R.string.sheet_logging else R.string.local_diag_label),
                            options, context.getString(R.string.local_diag_hint), initialRow = if (infoSelected) infoIndex else 0)
                    }
                    menu()
                }
                BasicText(stringResource(R.string.local_diag_hint),
                    modifier = Modifier.padding(horizontal = HaloSettingsMaterial.rowInset.dp, vertical = 3.dp),
                    style = Type.Caption.copy(color = Day.muted))
                if (LocalControlRow.current == R.string.local_diag_label) LaunchedEffect(Unit) { remoteFirstFocus.requestFocus() }
            }
            8 -> IslandSettings(islandPreferences, islandApps, islandFirstFocus, verifySystemAccess)
        }
        }
        }
        }
        val fallback = stringResource(SETTINGS_SUMMARIES[category] ?: R.string.cx_tip)
        if (category != 8 || page == 1) SettingsHint { hint ?: fallback }
    }
}

@Composable
private fun PerformanceChoice(note: (String?) -> Unit) {
    Choices(R.string.st_effects, stringResource(R.string.st_effects_hint), note,
        listOf(Effects.Lite to R.string.st_effects_lite, Effects.Auto to R.string.look_smart, Effects.Full to R.string.st_effects_full),
        AerialSettings.effects, AerialSettings::chooseEffects,
        hintOf = { effect -> stringResource(if (effect == Effects.Auto && AerialSettings.lowEnd)
            R.string.st_effects_auto_lite_hint else R.string.st_effects_hint) })
}

@Composable
private fun SettingsHint(current: () -> String?) {
    current()?.let {
        Row(Modifier.fillMaxWidth().padding(top = 5.dp)
            .background(Color(HaloSettingsMaterial.hintColor), RoundedCornerShape(HaloSettingsMaterial.hintRadius.dp))
            .heightIn(min = 35.dp).padding(horizontal = 13.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlyphIcon(Glyph.HaloAbout, Color(0xFF526583), 16.dp)
            BasicText(it, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = Type.Caption.copy(color = Color(HaloSettingsMaterial.hintInk), fontSize = 12.sp, lineHeight = 15.sp))
        }
    }
}

private val ON_OFF = listOf(true to R.string.st_on, false to R.string.st_off)

/** Two readable columns use the space previously occupied by the phone card on About. */
@Composable
internal fun AboutSettingsContent(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(modifier.fillMaxWidth()) {
        ValueRow(stringResource(R.string.sheet_licence), "HaloTV", null) { TvSheet(context).legal(false) }
        ValueRow(stringResource(R.string.sheet_credits), "Aerial", null) { TvSheet(context).legal(true) }
        BasicText(stringResource(R.string.halo_free_notice), Modifier.padding(horizontal = HaloSettingsMaterial.rowInset.dp, vertical = 5.dp),
            style = Type.Body.copy(color = Day.ink, lineHeight = 20.sp))
        BasicText(stringResource(R.string.halo_project_links_body), Modifier.padding(horizontal = 14.dp),
            style = Type.Body.copy(color = Day.muted, lineHeight = 20.sp))
    }
}

private val WALLPAPER_SIDEBAR_WIDTH = 275.dp
private val WALLPAPER_PANE_GAP = 28.dp
private val WALLPAPER_CARD_GAP = 12.dp
private const val WALLPAPER_CARD_ASPECT = 1.64f
private val SETTINGS_PANE_GAP = 19.dp
private val SETTINGS_HEADER_GAP = 11.dp
private val NAV_ROW_HEIGHT = 42.dp
private val SETTINGS_SIDEBAR_WIDTH = 275.dp

/** Keep one stable focus rail when media types, sources or the selected pane change. */
@Composable
internal fun WallpaperCategorySidebar(
    selected: Int,
    interactive: Boolean,
    selectedFocus: FocusRequester,
    saverTypeFocus: FocusRequester? = null,
    onSelect: (Int) -> Unit,
) {
    LaunchedEffect(interactive) {
        if (interactive) {
            withFrameNanos { }
            selectedFocus.requestFocus()
        }
    }
    val categories = remember { listOf(0, 1, 5, 2, WALLPAPER_PHONE_UPLOAD, WALLPAPER_GIFTS) }
    val hasSources = Wallpapers.items.any { it.kind == WallpaperKind.Source }
    val rail = rememberCategoryRail(selected, onSelect)
    Column(rail.input
        .width(WALLPAPER_SIDEBAR_WIDTH).fillMaxHeight().settingsSurface(38.dp, rail = true).padding(9.dp).verticalScroll(rememberScrollState())) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            categories.forEach { index ->
                val uploads = index == WALLPAPER_PHONE_UPLOAD
                NavSetting(WALLPAPER_TITLES[index], WALLPAPER_ICONS[index], selected == index && !rail.active,
                    selectedFocus.takeIf { selected == index },
                    Modifier.focusProperties {
                        if (index == WALLPAPER_GIFTS && !hasSources) down = FocusRequester.Cancel
                        if (uploads && selected == index) right = FocusRequester.Cancel
                        if (index == 2 && selected == index && saverTypeFocus != null) right = saverTypeFocus
                    }, enabled = interactive, maxLabelLines = if (uploads) 2 else 1, rowHeight = 46.dp) { rail.focus(index) }
            }
        }
        if (hasSources) {
            Spacer(Modifier.height(6.dp))
            NavSetting(WALLPAPER_TITLES[3], WALLPAPER_ICONS[3], selected == 3 && !rail.active,
                selectedFocus.takeIf { selected == 3 }, Modifier.focusProperties { down = FocusRequester.Cancel },
                enabled = interactive, rowHeight = 46.dp) { rail.focus(3) }
        }
    }
}

@Composable
private fun WallpaperSourceCard(title: String, cover: ImageBitmap?, modifier: Modifier,
    focusRequester: FocusRequester?, badge: String? = null, selected: Boolean = false,
    glyph: Glyph = Glyph.Photo, onClick: () -> Unit) {
    Pressable(onClick, modifier, focusRequester = focusRequester, focusedScale = 1f) { state ->
        val shape = RoundedCornerShape(33.dp)
        Box(Modifier.fillMaxWidth().aspectRatio(WALLPAPER_CARD_ASPECT).clip(shape)
            .background(Color(0xFF314779))
            .then(if (state.focused) Modifier.border(3.dp, Day.blue, shape) else Modifier)) {
            if (cover != null) Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Image(settingsFallbackArtwork(), null,
                Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(Color.Transparent, Color.Transparent, Color(0xB5051231)))))
            if (badge != null) BasicText(badge, Modifier.align(Alignment.TopStart).padding(14.dp)
                .background(Color(0x9807142A), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
                style = Type.Caption.copy(color = Color.White), maxLines = 1)
            if (selected) Box(Modifier.align(Alignment.TopEnd).padding(13.dp).size(31.dp)
                .background(Color.White, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                GlyphIcon(Glyph.Check, Day.blue, 16.dp)
            }
            Row(Modifier.align(Alignment.BottomStart).padding(18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(glyph, Color.White, 18.dp)
                BasicText(title, style = Type.Headline.copy(color = Color.White, fontSize = 16.sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val SETTINGS_TITLES = listOf(
    R.string.cx_display, R.string.halo_cat_apps, R.string.settings_category_clock,
    R.string.home_wallpaper_screensaver, R.string.look_remote, R.string.cx_family,
    R.string.halo_cat_performance, R.string.look_system, R.string.island_title, R.string.settings_elders,
    R.string.cx_phone, R.string.look_profile,
)
private val SETTINGS_ICONS = listOf(
    Glyph.HaloDesktopAppearance, Glyph.HaloAppsDock, Glyph.HaloClockWeather, Glyph.HaloWallpaperScreensaver,
    Glyph.HaloRemotePerformance, Glyph.HaloFamily, Glyph.HaloPerformance, Glyph.HaloAbout,
    Glyph.HaloDynamicIsland, Glyph.HaloElderMode, Glyph.Phone, Glyph.HaloActionProfile,
)
@Composable
private fun ResetPhoneLink(focus: FocusRequester, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    ActionChip(stringResource(R.string.phone_reset_link), Glyph.Phone, focus, compact = true) {
        if (!saving) confirm = true
    }
    if (!confirm) return
    val cancel = remember { FocusRequester() }
    fun close() {
        confirm = false
        scope.launch { withFrameNanos { }; runCatching { focus.requestFocus() } }
    }
    RemoteDialog(onDismissRequest = { close() }) {
        Column(Modifier.width(380.dp).background(Day.panel, Day.panelShape).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            BasicText(stringResource(R.string.phone_reset_confirm), style = Type.Title.copy(color = Day.ink))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActionChip(stringResource(android.R.string.cancel), Glyph.ChevronLeft, cancel) { close() }
                ActionChip(stringResource(android.R.string.ok), Glyph.Phone) {
                    if (!saving && !AerialSettings.homeAppearanceLocked && !app.orchard.tv.settings.Restricted.active) {
                        saving = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                app.orchard.tv.wallpaper.PhoneServer.resetPhoneLink(context)
                            }
                            saving = false
                            if (ok) onChanged()
                            android.widget.Toast.makeText(context, if (ok) R.string.phone_reset_done else R.string.phone_reset_failed,
                                android.widget.Toast.LENGTH_SHORT).show()
                            if (confirm) close()
                        }
                    }
                }
            }
        }
        RemoteDialogInitialFocus(cancel)
    }
}

internal const val PHONE_SETTINGS_CATEGORY = 10
private const val PROFILE_SETTINGS_CATEGORY = 11
private val SETTINGS_SUMMARIES = mapOf(
    PROFILE_SETTINGS_CATEGORY to R.string.settings_summary_profile,
    PHONE_SETTINGS_CATEGORY to R.string.settings_summary_phone,
    0 to R.string.settings_summary_appearance, 1 to R.string.settings_summary_apps,
    2 to R.string.settings_summary_clock, 4 to R.string.settings_summary_remote,
    5 to R.string.settings_summary_children, 9 to R.string.settings_summary_elders,
    8 to R.string.settings_summary_island, 7 to R.string.settings_summary_about,
)
private val SETTINGS_ORDER = listOf(PROFILE_SETTINGS_CATEGORY, PHONE_SETTINGS_CATEGORY, 0, 2, 1, 8, 4, 5, 7)
private val RailGlyph = 18.dp
private val RailArrow = 13.dp

internal suspend fun prepareSettingsIcons(res: android.content.res.Resources, density: androidx.compose.ui.unit.Density) {
    suspend fun prepare(glyph: Glyph, size: Dp) {
        kotlinx.coroutines.yield()
        val edge = with(density) { size.roundToPx().coerceAtLeast(1) }
        ControlSymbols.mask(res, glyph.resource(1f), edge).prepareToDraw()
    }
    for (id in SETTINGS_ORDER) prepare(SETTINGS_ICONS[id], RailGlyph)
    prepare(Glyph.ChevronRight, RailArrow)
    prepare(Glyph.Music, 36.dp)
    for (icon in intArrayOf(R.drawable.ph_skip_back, R.drawable.ph_play, R.drawable.ph_skip_forward, R.drawable.ph_pause)) {
        kotlinx.coroutines.yield()
        ControlSymbols.mask(res, icon, with(density) { 18.dp.roundToPx().coerceAtLeast(1) }).prepareToDraw()
    }
    if (AerialSettings.homeAvatar == null) prepare(Glyph.Avatar, 85.dp)
}
@Composable
internal fun GiftPreferences(modifier: Modifier, sidebar: FocusRequester) {
    val gifts = app.orchard.tv.announcements.HolidayGreetings
    var receive by remember { mutableStateOf(gifts.enabled()) }
    val toggle = remember { FocusRequester() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MotionSwitch(R.string.holiday_toggle, receive, toggle, Modifier.fillMaxWidth().focusProperties {
            left = sidebar
            up = FocusRequester.Cancel
            down = FocusRequester.Cancel
        }) {
            gifts.setEnabled(!receive)
            receive = gifts.enabled()
        }
        Column(Modifier.fillMaxWidth().background(Day.row, RoundedCornerShape(24.dp)).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlyphIcon(Glyph.HaloGift, Color(0xFFBF2242), 19.dp)
                BasicText(stringResource(R.string.holiday_heading), style = Type.Body.copy(color = Day.ink))
            }
            for (copy in listOf(R.string.holiday_intro, R.string.holiday_how, R.string.holiday_privacy)) {
                BasicText(stringResource(copy), style = Type.Callout.copy(color = Day.muted, fontSize = 14.sp, lineHeight = 20.sp))
            }
        }
    }
}

private const val WALLPAPER_PHONE_UPLOAD = 4
private const val WALLPAPER_GIFTS = 6
private val WALLPAPER_TITLES = listOf(R.string.category_static, R.string.land_builtin, R.string.category_saver, R.string.category_sources, R.string.phone_upload_media, R.string.video_desktop, R.string.holiday_gifts)
private val WALLPAPER_ICONS = listOf(Glyph.HaloWallpaperScreensaver, Glyph.HaloDesktopAppearance, Glyph.Screen, Glyph.HaloSignalSource, Glyph.HaloScanSettings, Glyph.Play, Glyph.HaloGift)

@Composable
internal fun SectionTabs(labels: List<Int>, active: Int, current: FocusRequester, sidebar: FocusRequester, select: (Int) -> Unit) {
    val manager = androidx.compose.ui.platform.LocalFocusManager.current
    Row(Modifier.fillMaxWidth().height(41.dp).background(Color(HaloSettingsMaterial.tabTrack), CircleShape).padding(horizontal = 4.dp).focusGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { index, id ->
            val chosen = index == active
            Pressable(onClick = {
                if (chosen) manager.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) else select(index)
            }, focusedScale = 1f, animateScale = false, focusRequester = current.takeIf { chosen },
                modifier = Modifier.weight(1f).focusProperties {
                    if (index == 0) left = sidebar
                    if (index == labels.lastIndex) right = FocusRequester.Cancel
                    up = FocusRequester.Cancel
                }.onFocusChanged { if (it.isFocused) select(index) }) { state ->
                val background = if (chosen) Color(HaloSettingsMaterial.tabCurrent) else Color.Transparent
                val ink = when { state.focused -> Color.White; chosen -> Day.ink; else -> Day.muted }
                Box(Modifier.fillMaxWidth().height(34.dp).optionSurface(state.focused, background, 17.dp,
                    tab = true, rim = chosen && !state.focused)
                    .padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    BasicText(stringResource(id), style = Type.Body.copy(color = ink, fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
internal fun SettingsHeaderLogo(size: Dp, radius: Dp) {
    val resources = LocalContext.current.applicationContext.resources
    val logo by produceState(SettingsBadge.cached, resources) {
        if (value == null) value = withContext(Dispatchers.IO) { SettingsBadge.load(resources) }
    }
    val bitmap = logo
    if (bitmap == null) Spacer(Modifier.size(size))
    else Image(remember(bitmap) { bitmap.asImageBitmap() }, null, Modifier.size(size).clip(RoundedCornerShape(radius)))
}

/** Keep navigation responsive while the expensive pane is settling. The
 * settings and wallpaper rails have different destinations but the same
 * handling of key streams, lost focus and an immediate Right. */
private class CategoryRail(
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val manager: androidx.compose.ui.focus.FocusManager,
    private val current: () -> Int,
    private val onSelect: (Int) -> Unit,
) {
    private val rail = RailNavigation()
    private var deferred: kotlinx.coroutines.Job? = null
    var active by mutableStateOf(false)
        private set

    private fun commit() {
        deferred?.cancel()
        deferred = null
        rail.take()?.let { if (it != current()) onSelect(it) }
    }

    fun focus(id: Int) {
        val sequence = rail.focus(id)
        deferred?.cancel()
        if (!rail.repeating) commit()
        else deferred = scope.launch {
            delay(135)
            if (sequence == rail.sequence && active) {
                deferred = null
                commit()
            }
        }
    }

    val input = Modifier.onFocusChanged {
        active = it.hasFocus
        if (!active) {
            deferred?.cancel()
            deferred = null
            rail.cancel()
        }
    }.onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        when (key.keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                when (key.action) {
                    android.view.KeyEvent.ACTION_DOWN -> rail.down(key.eventTime, key.repeatCount)
                    android.view.KeyEvent.ACTION_UP -> if (rail.flushOnUp()) commit()
                }
                false
            }
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val target = rail.focused
                rail.endBurst()
                if (key.action == android.view.KeyEvent.ACTION_DOWN && target != null && target != current()) {
                    commit()
                    if (key.repeatCount == 0) scope.launch {
                        // The new requester is only attached after composition.
                        repeat(3) {
                            withFrameNanos { }
                            if (!active || rail.focused != target) return@launch
                            if (current() == target) {
                                manager.moveFocus(androidx.compose.ui.focus.FocusDirection.Right)
                                return@launch
                            }
                        }
                    }
                    true
                } else false
            }
            else -> { rail.endBurst(); commit(); false }
        }
    }.focusGroup()
}

@Composable
private fun rememberCategoryRail(selected: Int, onSelect: (Int) -> Unit): CategoryRail {
    val scope = rememberCoroutineScope()
    val manager = androidx.compose.ui.platform.LocalFocusManager.current
    val current by rememberUpdatedState(selected)
    val latest by rememberUpdatedState(onSelect)
    return remember(scope, manager) { CategoryRail(scope, manager, { current }, { latest(it) }) }
}

@Composable
internal fun SettingsSidebar(selected: Int, firstSetting: FocusRequester, selectedFocus: FocusRequester,
    onSelect: (Int) -> Unit) {
    val rail = rememberCategoryRail(selected, onSelect)
    Column(rail.input
        .width(SETTINGS_SIDEBAR_WIDTH).fillMaxHeight().settingsSurface(38.dp, rail = true).padding(10.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            SettingsHeaderLogo(38.dp, 11.dp)
            BasicText(stringResource(R.string.cx_header), style = Type.Headline.copy(color = Day.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SETTINGS_ORDER.forEach { id ->
            val selectedHere = selected == id
            val keys = remember(id, selectedHere, firstSetting.takeIf { selectedHere }) {
                Modifier.focusProperties {
                    if (id == SETTINGS_ORDER.first()) up = FocusRequester.Cancel
                    if (id == SETTINGS_ORDER.last()) down = FocusRequester.Cancel
                    if (selectedHere) right = firstSetting
                }
            }
            NavSetting(SETTINGS_TITLES[id], SETTINGS_ICONS[id], selectedHere && !rail.active,
                selectedFocus.takeIf { selectedHere }, keys, rowHeight = 38.dp) { rail.focus(id) }
        }
    }
}

@Composable
private fun NavSetting(label: Int, glyph: Glyph, showSelection: Boolean, requester: FocusRequester?, keys: Modifier = Modifier,
    enabled: Boolean = true, maxLabelLines: Int = 1, rowHeight: Dp = NAV_ROW_HEIGHT, select: () -> Unit) {
    Pressable(onClick = select, enabled = enabled, focusedScale = 1f, animateScale = false, focusRequester = requester,
        modifier = Modifier.fillMaxWidth().then(keys).onFocusChanged { if (it.isFocused) select() }) { state ->
        val selected = state.focused || showSelection
        val ink = if (state.focused) Color.White else Day.ink
        Row(Modifier.fillMaxWidth().height(rowHeight)
            .optionSurface(state.focused, if (selected) Day.selection else Color.Transparent, 19.dp)
            .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Box(Modifier.size(28.dp).background(Day.badge(glyph), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center) { GlyphIcon(glyph, Color.White, RailGlyph, fit = true) }
            BasicText(stringResource(label), Modifier.weight(1f),
                style = Type.Body.copy(color = ink, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                maxLines = maxLabelLines, overflow = TextOverflow.Ellipsis)
            Box(Modifier.size(RailArrow)) { if (state.focused) GlyphIcon(Glyph.ChevronRight, Color.White, RailArrow) }
        }
    }
}

@Composable
private fun SettingsInfoCard(copy: Int, modifier: Modifier, centered: Boolean = false, maxLines: Int = 3) {
    val shape = CircleShape
    val text = stringResource(copy)
    val secondary = Day.muted
    val description = remember(text, secondary) {
        buildAnnotatedString {
            append(text.substringBefore('\n'))
            val nextLine = text.indexOf('\n')
            if (nextLine >= 0) withStyle(SpanStyle(color = secondary)) { append(text.substring(nextLine)) }
        }
    }
    Row(modifier.fillMaxWidth()
        .background(Day.row, shape)
        .padding(horizontal = 16.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(11.dp, if (centered) Alignment.CenterHorizontally else Alignment.Start),
        verticalAlignment = Alignment.CenterVertically) {
        GlyphIcon(Glyph.Info, secondary, 14.dp)
        BasicText(description, Modifier.weight(1f, fill = !centered), style = Type.Body.copy(color = Day.ink, fontSize = 13.sp, lineHeight = 17.sp,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start),
            maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        // Balance the leading icon so both lines share the center of the plate.
        if (centered) Spacer(Modifier.width(14.dp))
    }
}

@Composable
private fun ProfilePhoto(size: Dp) {
    val avatar = AerialSettings.homeAvatar
    if (avatar != null) {
        Image(remember(avatar) { avatar.asImageBitmap() }, null, Modifier.size(size).clip(CircleShape),
            contentScale = ContentScale.Crop)
    } else {
        GlyphIcon(Glyph.Avatar, Color(0xffbdc8da), size)
    }
}

@Composable
private fun ProfileSettings(first: FocusRequester,
    onHomeLock: (Boolean) -> Unit, onUnlockElders: () -> Unit) {
    val context = LocalContext.current
    val sidebar = LocalSettingsSidebarFocus.current
    if (AerialSettings.homeAppearanceLocked) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BasicText(stringResource(R.string.desktop_locked_settings), style = Type.Body.copy(color = Day.ink))
            ActionChip(stringResource(R.string.desktop_unlock_action), Glyph.Shield, first) {
                if (AerialSettings.homeLocked) onHomeLock(false) else onUnlockElders()
            }
        }
        return
    }
    val scope = rememberCoroutineScope()
    val removeFocus = remember { FocusRequester() }
    var confirmRemoval by remember { mutableStateOf(false) }
    val showAvatar = AerialSettings.showHomeAvatar
    val showGreeting = AerialSettings.showHomeGreeting
    val greeting = if (AerialSettings.useCustomGreeting) AerialSettings.customGreeting
        else stringResource(homeGreetingLabel(LocalTime.now().hour))
    Column(Modifier.fillMaxSize()) {
        VistaArtwork(HaloSettingsMaterial.profilePreviewHeight(AerialSettings.homeAvatar != null).dp) {
            Row(Modifier.align(Alignment.CenterStart).padding(horizontal = 32.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                ProfilePhoto(85.dp)
                Column {
                    BasicText(greeting, style = Type.Title.copy(color = Color.White, fontSize = 26.sp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    BasicText(stringResource(R.string.profile_preview), style = Type.Body.copy(color = Color.White))
                }
            }
        }
        val options = rememberScrollState()
        var modeHint by remember { mutableStateOf<String?>(null) }
        Spacer(Modifier.height(5.dp))
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(options).latestBringIntoView(options)) {
        SettingsGroup {
            ValueRow(stringResource(R.string.profile_greeting), greeting, first,
                Modifier.focusProperties { sidebar?.let { left = it } }) {
                editHomeGreeting(context, AerialSettings.customGreeting) {
                    if (!AerialSettings.homeAppearanceLocked) AerialSettings.chooseCustomGreeting(it)
                }
            }
            if (AerialSettings.homeAvatar != null) {
                ValueRow(stringResource(R.string.profile_avatar_remove), "", removeFocus) { confirmRemoval = true }
            }
            ProfileVisibilityRow(R.string.profile_show_avatar, showAvatar, AerialSettings::chooseShowHomeAvatar)
            ProfileVisibilityRow(R.string.profile_show_greeting, showGreeting, AerialSettings::chooseShowHomeGreeting)
            Box(Modifier.fillMaxWidth().onFocusChanged { if (!it.hasFocus) modeHint = null }.focusGroup()) {
                PerformanceChoice { modeHint = it }
            }
        }
        }
        val profileHint = stringResource(R.string.settings_summary_profile)
        SettingsHint { modeHint ?: profileHint }
    }
    if (confirmRemoval) {
        fun closeConfirmation(deleted: Boolean) {
            confirmRemoval = false
            scope.launch {
                withFrameNanos { }
                (if (deleted || AerialSettings.homeAvatar == null) first else removeFocus).requestFocus()
            }
        }
        RemovalConfirmation(stringResource(R.string.profile_avatar_confirm), null,
            stringResource(R.string.profile_avatar_remove), { closeConfirmation(false) }) {
            scope.launch {
                val deleted = !AerialSettings.homeAppearanceLocked && withContext(Dispatchers.IO) { DesktopAvatar.remove(context) }
                if (deleted) AerialSettings.refreshHomeAvatar()
                closeConfirmation(deleted)
            }
        }
    }
}

@Composable
private fun ProfileVisibilityRow(label: Int, current: Boolean, choose: (Boolean) -> Unit) {
    val sidebar = LocalSettingsSidebarFocus.current
    val preferred = remember { FocusRequester() }
    if (LocalControlRow.current == label) LaunchedEffect(Unit) {
        runCatching { preferred.requestFocus() }
    }
    ValueRow(stringResource(label), "", preferred, Modifier.focusProperties { sidebar?.let { left = it } },
        toggle = current) { if (!AerialSettings.homeAppearanceLocked) choose(!current) }
}

@Composable
internal fun PhoneScanSettingsDialog(onDismiss: () -> Unit) {
    val (link, message) = rememberPhoneLink(true)
    val primary = remember { FocusRequester() }
    val canvas = LocalDensity.current
    RemoteDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalDensity provides canvas) {
            Column(Modifier.width(660.dp).heightIn(max = 468.dp).background(Day.panel, Day.panelShape)
                .verticalScroll(rememberScrollState()).focusRequester(primary).focusable().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(36.dp).background(Day.blue, RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center) { GlyphIcon(Glyph.HaloScanSettings, Color.White, 23.dp) }
                    BasicText(stringResource(PhoneDestination.Settings.title), Modifier.weight(1f),
                        style = Type.Title.copy(color = Day.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    VistaClose(onDismiss)
                }
                PhoneConnectionGuide(link, PhoneDestination.Settings,
                    Modifier.background(Day.row, RoundedCornerShape(26.dp)).padding(18.dp), message = message)
                PhoneBrowserAddress(link, Modifier.fillMaxWidth())
            }
            RemoteDialogInitialFocus(primary)
        }
    }
}

@Composable
private fun WallpaperRows(
    builtinsOnly: Boolean,
    sourcesOnly: Boolean = false,
    initialFocus: Boolean = true,
    initiallyShowLocal: Boolean = false,
    showDialogs: Boolean = true,
) {
    if (sourcesOnly) {
        val sources = Wallpapers.items.filter { it.kind == WallpaperKind.Source }
        val first = remember { FocusRequester() }
        var preview by remember { mutableStateOf<Wallpaper?>(null) }
        LaunchedEffect(initialFocus, sources.firstOrNull()?.id) {
            if (initialFocus && sources.isNotEmpty()) {
                withFrameNanos { }
                runCatching { first.requestFocus() }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxWidth().height((((sources.size + 2) / 3).coerceIn(1, 3) * 128 + 16).dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(8.dp),
        ) {
            itemsIndexed(sources, key = { _, wp -> wp.id }) { index, wp ->
                WallpaperCard(wp, first.takeIf { index == 0 }, onFocused = {},
                    onClick = { Wallpapers.select(wp.id) }, onLongClick = { preview = wp })
            }
        }
        if (showDialogs) preview?.let { WallpaperPreview(it) { preview = null } }
        return
    }
    if (builtinsOnly) {
        BuiltinSources(showDialogs)
        return
    }
    val sidebar = LocalSettingsSidebarFocus.current
    val online = remember { FocusRequester() }
    val local = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var bingLibrary by remember { mutableStateOf(false) }
    var localLibrary by remember { mutableStateOf(initiallyShowLocal) }

    val id = Wallpapers.selectedId
    val daily = Wallpapers.items.firstOrNull { it.kind == WallpaperKind.Daily }?.id
    val photo = Wallpapers.items.firstOrNull { it.kind == WallpaperKind.Photo && it.id == id }?.id
        ?: Wallpapers.items.firstOrNull { it.kind == WallpaperKind.Photo }?.id
    val localActive = photo != null && (id == photo || id == Wallpapers.ROTATE_PHOTOS)
    val onlineActive = id == Wallpapers.BING_ROTATION || id == Wallpapers.LATEST_DAILY ||
        Wallpapers.items.any { it.id == id && it.kind == WallpaperKind.Daily }
    val onlineArt by produceState<ImageBitmap?>(null, daily, onlineActive, id) {
        value = withContext(Dispatchers.IO) { (if (onlineActive) id else daily)?.let { Wallpapers.thumbnail(it)?.asImageBitmap() } }
    }
    val localArt by produceState<ImageBitmap?>(null, photo, id) {
        value = withContext(Dispatchers.IO) { photo?.let { Wallpapers.thumbnail(it)?.asImageBitmap() } }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(WALLPAPER_CARD_GAP)) {
        WallpaperSourceCard(stringResource(R.string.wallpaper_local_photo),
            localArt ?: Wallpapers.backdrop, Modifier.weight(1f).focusProperties { if (sidebar != null) left = sidebar },
            local, selected = localActive) { localLibrary = true }
        WallpaperSourceCard(stringResource(R.string.halo_online_wallpaper_entry),
            onlineArt, Modifier.weight(1f), online, selected = onlineActive) { bingLibrary = true }
    }
    Spacer(Modifier.height(14.dp))
    val blurControl = remember { FocusRequester() }
    MotionSwitch(R.string.still_blur, Wallpapers.blurStill, blurControl,
        Modifier.fillMaxWidth().focusProperties { sidebar?.let { left = it } }) {
        Wallpapers.chooseStillBlur(!Wallpapers.blurStill)
    }
    val frostClearControl = remember { FocusRequester() }
    MotionSwitch(R.string.halo_grid_frost_clear, AerialSettings.gridFrostClear, frostClearControl,
        Modifier.fillMaxWidth().focusProperties { sidebar?.let { left = it } }) {
        AerialSettings.chooseGridFrostClear(!AerialSettings.gridFrostClear)
    }
    if (showDialogs && bingLibrary) BingLibrary {
        bingLibrary = false
        scope.launch { withFrameNanos { }; runCatching { online.requestFocus() } }
    }
    if (showDialogs && localLibrary) LocalWallpaperLibrary(false) {
        localLibrary = false
        scope.launch { withFrameNanos { }; runCatching { local.requestFocus() } }
    }
}


/** A switch only opens the library. Playback starts with a separate, explicit source choice. */
@Composable
private fun VideoWallpaperSources(showDialogs: Boolean) {
    val sidebar = LocalSettingsSidebarFocus.current
    val master = remember { FocusRequester() }
    val internet = remember { FocusRequester() }
    val local = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val enabled = Wallpapers.videoEnabled
    var warning by remember { mutableStateOf(false) }
    var library by remember { mutableStateOf<Boolean?>(null) }
    val selected = Wallpapers.selectedId
    fun restore(target: FocusRequester) {
        scope.launch { withFrameNanos { }; runCatching { target.requestFocus() } }
    }
    // Use the active frame and bundled artwork. Merely browsing must not open a video,
    // request network media, or allocate a second pair of full colour cover bitmaps.
    val frame = Wallpapers.backdrop
    fun open(online: Boolean) {
        if (AerialSettings.homeAppearanceLocked) return
        if (!Wallpapers.videoEnabled) warning = true else library = online
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(WALLPAPER_CARD_GAP)) {
            WallpaperSourceCard(stringResource(R.string.saver_online_video),
                if (selected == Wallpapers.LIVE) frame else null,
                Modifier.weight(1f).focusProperties {
                    if (sidebar != null) left = sidebar
                    down = master
                }, internet, null, enabled && selected == Wallpapers.LIVE, Glyph.Play) { open(true) }
            WallpaperSourceCard(stringResource(R.string.saver_local_video),
                if (selected != Wallpapers.LIVE) frame else null,
                Modifier.weight(1f).focusProperties { down = master }, local, null,
                enabled && Wallpapers.isVideo(selected), Glyph.Play) { open(false) }
        }
        MotionSwitch(R.string.video_desktop, enabled, master, Modifier.fillMaxWidth().focusProperties {
            if (sidebar != null) left = sidebar
            up = internet
        }) {
            if (enabled) Wallpapers.disableVideo() else warning = true
        }
        BasicText(stringResource(if (enabled) R.string.video_hint_on else R.string.video_hint_off),
            style = Type.Callout.copy(color = Day.muted))
        // Do not reuse automatic recommendations persisted by transient failures in older builds.
        if (enabled && app.orchard.tv.system.ResourceBudget.current == app.orchard.tv.system.ResourceBudget.SMALL) {
            BasicText(stringResource(R.string.video_tip_light), style = Type.Callout.copy(color = Day.ink))
        }
    }
    if (showDialogs && warning) VideoWarning {
        warning = false
        restore(master)
    }
    if (showDialogs && enabled) library?.let { online ->
        val closeLibrary = {
            library = null
            restore(if (online) internet else local)
        }
        if (online) AerialLibrary { closeLibrary() }
        else LocalWallpaperLibrary(true) { closeLibrary() }
    }
}

@Composable
private fun VideoWarning(close: () -> Unit) {
    val cancel = remember { FocusRequester() }
    val accept = remember { FocusRequester() }
    val notice = remember { app.orchard.tv.wallpaper.VideoConsent() }
    var remaining by remember { mutableIntStateOf(15) }
    RemoteDialog(onDismissRequest = close, properties = DialogProperties(
        dismissOnClickOutside = false, usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
        fun foreground() = view.isShown && view.hasWindowFocus() &&
            owner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        DisposableEffect(view, owner) {
            fun reset() { remaining = notice.secondsRemaining(android.os.SystemClock.elapsedRealtime(), false) }
            val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { if (!it) reset() }
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) reset()
            }
            val tree = view.viewTreeObserver
            tree.addOnWindowFocusChangeListener(listener)
            owner.lifecycle.addObserver(observer)
            onDispose {
                if (tree.isAlive) tree.removeOnWindowFocusChangeListener(listener)
                owner.lifecycle.removeObserver(observer)
            }
        }
        LaunchedEffect(view) {
            withFrameNanos { }
            while (true) {
                remaining = notice.secondsRemaining(android.os.SystemClock.elapsedRealtime(), foreground())
                delay(150)
            }
        }
        Column(Modifier.width(540.dp).background(Day.panel, Day.panelShape).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp)) {
            BasicText(stringResource(R.string.video_read_first), style = Type.Title.copy(color = Day.ink))
            BasicText(stringResource(R.string.video_warning_hd),
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), style = Type.Body.copy(color = Day.ink))
            Box(Modifier.fillMaxWidth().height(3.dp).background(Color(HaloSettingsMaterial.divider), CircleShape)) {
                Box(Modifier.fillMaxWidth((15 - remaining) / 15f).height(3.dp)
                    .background(Day.blue, CircleShape))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.weight(1f)) {
                    LibraryAction(stringResource(android.R.string.cancel), cancel, onClick = close)
                }
                Box(Modifier.weight(1.35f).graphicsLayer { alpha = if (remaining == 0) 1f else .55f }) {
                    val caption = if (remaining == 0) stringResource(R.string.video_accept_hd)
                        else stringResource(R.string.video_wait_hd, remaining)
                    LibraryAction(caption, accept, enabled = remaining == 0) {
                        if (remaining == 0) {
                            val accepted = Wallpapers.enableVideo(notice, foreground())
                            if (accepted) close()
                        }
                    }
                }
            }
        }
        RemoteDialogInitialFocus(cancel)
    }
}

@Composable
private fun BuiltinSources(showDialogs: Boolean) {
    val sidebar = LocalSettingsSidebarFocus.current
    val context = LocalContext.current
    val ids = Landscapes.entries(lite = false) + Wallpapers.AUTO + FamilyAlbum.ID
    var chooseMagic by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val mode = if (Wallpapers.selectedId == MagicAppView.STILL) MagicAppView.STILL else MagicAppView.MOTION
    val weather = remember { FocusRequester() }
    val targets = remember(ids) { List(ids.size) { FocusRequester() } }
    var last by remember(ids) { mutableIntStateOf(ids.indexOf(Wallpapers.selectedId).coerceAtLeast(0)) }
    val descriptions = ids.map {
        when (it) {
            FamilyAlbum.ID -> R.string.family_hint
            Wallpapers.AUTO -> R.string.wp_auto_note
            Landscapes.SEA -> R.string.land_sea_hint
            Landscapes.VINYL -> R.string.land_vinyl_hint
            Landscapes.BLOCKS -> R.string.land_blocks_hint
            Landscapes.LETTER -> R.string.land_letter_hint
            Landscapes.FIRE -> R.string.land_fire_hint
            Landscapes.DUO -> R.string.land_duo_hint
            else -> if (mode == MagicAppView.STILL) R.string.magic_still_hint else R.string.magic_motion_hint
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        ids.chunked(3).forEachIndexed { row, group ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(WALLPAPER_CARD_GAP)) {
                group.forEachIndexed { column, entry ->
                    val i = row * 3 + column
                    val magic = entry == MagicAppView.MOTION
                    val id = if (magic) mode else entry
                    val preview by produceState<ImageBitmap?>(null, entry) {
                        value = withContext(Dispatchers.Default) {
                            Wallpapers.thumbnail(entry)?.asImageBitmap()
                        }
                    }
                    WallpaperSourceCard(if (id == FamilyAlbum.ID) stringResource(R.string.family_wall) else if (id == Wallpapers.AUTO) stringResource(R.string.wallpaper_follow_app)
                        else Landscapes.installedTitle(id) ?: stringResource(Landscapes.title(id)), preview,
                        Modifier.weight(1f).onFocusChanged { if (it.hasFocus) last = i }
                            .focusProperties {
                                if (column == 0 && sidebar != null) left = sidebar
                                if (i >= 3) up = targets[i - 3]
                                down = if ((row + 1) * 3 >= ids.size) weather else targets[minOf(i + 3, ids.lastIndex)]
                            },
                        targets[i], badge = when (id) {
                            MagicAppView.MOTION -> stringResource(R.string.magic_label_motion)
                            MagicAppView.STILL -> stringResource(R.string.magic_label_still)
                            else -> null
                        }, selected = Wallpapers.selectedId == id) {
                        if (!AerialSettings.homeAppearanceLocked) {
                            if (id == FamilyAlbum.ID) {
                                FamilyEditor(context, { !AerialSettings.homeAppearanceLocked }) { Wallpapers.select(it) }.show()
                            } else if (magic) chooseMagic = true else Wallpapers.select(id)
                        }
                    }
                }
                repeat(3 - group.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        MotionSwitch(R.string.land_weather_all, AerialSettings.builtinWeather, weather,
            Modifier.fillMaxWidth().focusProperties {
                if (sidebar != null) left = sidebar
                up = targets[last]
            }) { AerialSettings.chooseBuiltinWeather(!AerialSettings.builtinWeather) }
        BasicText(Landscapes.installedTitle(ids[last]) ?: stringResource(descriptions[last]), style = Type.Callout.copy(color = Day.ink))
        BasicText(stringResource(R.string.land_weather_help),
            style = Type.Callout.copy(color = Day.ink))
    }
    if (chooseMagic && showDialogs) {
        val motion = remember { FocusRequester() }
        val still = remember { FocusRequester() }
        fun close() {
            chooseMagic = false
            scope.launch { withFrameNanos { }; runCatching { targets.first().requestFocus() } }
        }
        fun choose(id: String) {
            if (!AerialSettings.homeAppearanceLocked) Wallpapers.select(id)
            close()
        }
        RemoteDialog(onDismissRequest = { close() }) {
            Column(Modifier.width(420.dp).background(Day.panel, Day.panelShape).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.magic_app_effect), style = Type.Title.copy(color = Day.ink))
                SettingsGroup {
                    LibraryAction(stringResource(R.string.magic_label_motion), motion) { choose(MagicAppView.MOTION) }
                    LibraryAction(stringResource(R.string.magic_label_still), still) { choose(MagicAppView.STILL) }
                    MotionSwitch(R.string.magic_follow_shape, AerialSettings.magicFollowShape,
                        remember { FocusRequester() }, Modifier.fillMaxWidth()) {
                        AerialSettings.chooseMagicFollowShape(!AerialSettings.magicFollowShape)
                    }
                }
                BasicText(stringResource(R.string.magic_shape_hint), Modifier.padding(horizontal = HaloSettingsMaterial.rowInset.dp),
                    style = Type.Caption.copy(color = Color(HaloSettingsMaterial.hintInk)))
            }
            RemoteDialogInitialFocus(if (mode == MagicAppView.STILL) still else motion)
        }
    }
}

@Composable
private fun MotionSwitch(text: Int, on: Boolean, requester: FocusRequester, modifier: Modifier, change: () -> Unit) {
    Pressable(onClick = { if (!AerialSettings.homeAppearanceLocked) change() }, modifier = modifier,
        focusRequester = requester, focusedScale = 1f, animateScale = false) { state ->
        val ink = if (state.focused) Color.White else Day.ink
        val grouped = LocalGroupedOptions.current
        Row(Modifier.fillMaxWidth().height(if (grouped) HaloSettingsMaterial.rowHeight.dp else 46.dp)
            .optionSurface(state.focused, if (grouped) Color.Transparent else Day.row,
                HaloSettingsMaterial.rowRadius.dp, divider = grouped)
            .padding(horizontal = HaloSettingsMaterial.rowInset.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BasicText(stringResource(text), Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = Type.Body.copy(color = ink))
            VistaToggle(on)
        }
    }
}

@Composable
private fun rememberVideoChoice(): (String, () -> Unit) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val job = remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val prompt = remember { mutableStateOf<android.app.AlertDialog?>(null) }
    androidx.compose.runtime.DisposableEffect(context) {
        onDispose { job.value?.cancel(); prompt.value?.dismiss() }
    }
    return { id, apply ->
        job.value?.cancel()
        if (!Wallpapers.isVideo(id)) apply() else job.value = scope.launch {
            val detail = withContext(Dispatchers.IO) { app.orchard.tv.ui.home.VideoSpec.inspect(id) }
            if (detail == null) apply() else {
                prompt.value?.dismiss()
                val dialog = android.app.AlertDialog.Builder(context, HaloSettingsMaterial.dialogTheme).setTitle(R.string.tp_warn)
                    .setMessage(detail + "\n\n" + context.getString(R.string.tp_riskmsg))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.tp_apply) { _, _ -> if (!AerialSettings.homeAppearanceLocked) apply() }
                    .show()
                prompt.value = dialog
                dialog.applySettingsBackground()
                dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).requestFocus()
            }
        }
    }
}

@Composable
private fun LocalWallpaperLibrary(video: Boolean, onDismiss: () -> Unit) {
    val review = rememberVideoChoice()
    val firstCardFocus = remember { FocusRequester() }
    val firstOptionFocus = remember { FocusRequester() }
    var lastCardFocus by remember { mutableStateOf<FocusRequester?>(null) }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val selected = Wallpapers.selectedId
    val photos = Wallpapers.localPhotos()
    val films = if (video) Wallpapers.orderedItems.filter { it.id.startsWith(Wallpapers.VIDEO_PREFIX) } else emptyList()
    val media = if (video) films else photos
    val choices = if (video) buildList {
        if (films.size > 1 || selected == Wallpapers.VIDEOS) {
            add(Wallpaper(Wallpapers.VIDEOS, WallpaperKind.Video, stringResource(R.string.wp_videos_rotate)))
        }
        addAll(films)
    } else media
    val firstCardId = choices.firstOrNull()?.id
    val firstCardIndex = choices.indexOfFirst { it.id == firstCardId }
    var preview by remember { mutableStateOf<Wallpaper?>(null) }
    var hint by remember { mutableStateOf<String?>(null) }
    var canManage by remember { mutableStateOf(false) }
    val minutes = if (video) OnlineRotation.localVideoMinutes.takeIf { selected.startsWith(Wallpapers.VIDEO_PREFIX) } ?: 0
        else AerialSettings.photoMinutes.takeIf { selected == Wallpapers.ROTATE_PHOTOS } ?: 0
    RemoteDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        GalleryImmersive()
        Column(Modifier.fillMaxSize().background(Day.backdrop).padding(horizontal = 40.dp, vertical = 22.dp)) {
            LibraryHeader(if (video) R.string.wallpaper_local_video else R.string.wallpaper_local_photo, null, onDismiss) {
                val other = Int.MIN_VALUE
                val active = if (minutes in listOf(-1, 0, 1440)) minutes else other
                val custom = if (active == other) stringResource(R.string.rotation_custom_value, minutes)
                    else stringResource(R.string.rotation_custom)
                val select: (Int) -> Unit = {
                    when {
                        !video -> Wallpapers.chooseLocalPhotoRotation(it)
                        it == 0 -> OnlineRotation.chooseLocalVideoMinutes(0)
                        else -> review(Wallpapers.VIDEOS) { OnlineRotation.chooseLocalVideoMinutes(it) }
                    }
                }
                val edit = rememberDurationEditor(R.string.rotation_custom_minutes,
                    minutes.takeIf { it > 0 } ?: 60, maximum = 10080, save = select)
                if (media.isNotEmpty()) {
                    val intervals = listOf(0, 1440, -1, other)
                    val names = listOf(stringResource(R.string.rotation_off), stringResource(R.string.rotation_daily),
                        stringResource(R.string.rotation_home_return), custom)
                    val index = intervals.indexOf(active)
                    var expanded by remember { mutableStateOf(false) }
                    val title = stringResource(if (video) R.string.rotation_menu else R.string.gallery_photo_rotation)
                    Pressable({ expanded = true }, focusedScale = 1f) { state ->
                        Row(Modifier.fillMaxWidth().height(39.dp).background(
                            if (state.focused) Day.blue else Day.row, CircleShape)
                            .padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                            val ink = if (state.focused) Color.White else Day.ink
                            BasicText(title, Modifier.weight(1f), style = Type.Caption.copy(color = ink),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BasicText(names[index], Modifier.widthIn(max = 116.dp), style = Type.Caption.copy(color = ink),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (expanded) GalleryOptions(title, names, index, { expanded = false }) {
                        if (intervals[it] != other) select(intervals[it]) else edit()
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (media.isEmpty()) BasicText(
                stringResource(if (video) R.string.video_local_empty else R.string.wallpaper_empty_photo),
                modifier = Modifier.fillMaxWidth().padding(12.dp), style = Type.Body.copy(color = Day.ink),
            )
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = grid,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(8.dp),
                ) {
                    itemsIndexed(choices, key = { _, wp -> wp.id }) { index, wp ->
                        val note = wallpaperNote(wp)
                        val focus = if (wp.id == firstCardId) firstCardFocus else remember(wp.id) { FocusRequester() }
                        // A tall preview otherwise lands on the second row of the options panel.
                        val edge = video && index == minOf(2, choices.lastIndex)
                        WallpaperCard(wp, focus, rightFocus = firstOptionFocus.takeIf { edge }, onFocused = {
                            lastCardFocus = focus
                            canManage = true
                            hint = note
                        }, onClick = {
                            review(wp.id) {
                                if (video && wp.id == Wallpapers.VIDEOS) OnlineRotation.chooseLocalVideoMinutes(0)
                                Wallpapers.select(wp.id)
                                if (Wallpapers.selectedId == wp.id) onDismiss()
                            }
                        }, onLongClick = { preview = wp })
                    }
                }
                if (video) Column(Modifier.width(320.dp).fillMaxHeight().background(Day.panel, Day.panelShape).padding(14.dp)
                    .onPreviewKeyEvent { event ->
                        if (event.nativeKeyEvent.keyCode != android.view.KeyEvent.KEYCODE_DPAD_LEFT || firstCardIndex < 0) {
                            false
                        } else {
                            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 &&
                                !runCatching { lastCardFocus?.requestFocus() == true }.getOrDefault(false)) {
                                scope.launch {
                                    if (grid.layoutInfo.visibleItemsInfo.none { it.index == firstCardIndex }) grid.scrollToItem(firstCardIndex)
                                    withFrameNanos { }
                                    runCatching { firstCardFocus.requestFocus() }
                                }
                            }
                            true
                        }
                    }.verticalScroll(rememberScrollState())) {
                    CompositionLocalProvider(LocalSettingsSidebarFocus provides null) {
                        Group { note ->
                            Choices(R.string.video_play_order, stringResource(R.string.video_play_order_hint), note,
                                listOf(LocalVideoOrder.DEFAULT to R.string.video_order_default,
                                    LocalVideoOrder.FILENAME to R.string.video_order_filename,
                                    LocalVideoOrder.RANDOM to R.string.video_order_random),
                                OnlineRotation.localVideoOrder, OnlineRotation::chooseLocalVideoOrder,
                                firstFocusRequester = firstOptionFocus)
                            WallpaperMotionSetting(note)
                            Choices(R.string.video_sound, stringResource(R.string.video_sound_hint), note,
                                listOf(true to R.string.video_muted, false to R.string.video_unmuted),
                                AerialSettings.videoWallpaperMuted, AerialSettings::chooseVideoWallpaperMuted)
                            Choices(R.string.video_fit, stringResource(R.string.video_fit_hint), note,
                                listOf(false to R.string.video_fill, true to R.string.video_contain),
                                AerialSettings.videoWallpaperFit, AerialSettings::chooseVideoWallpaperFit)
                        }
                    }
                }
            }
            if (choices.isNotEmpty()) BasicText(
                listOfNotNull(hint, stringResource(R.string.wallpaper_hold_manage).takeIf { canManage }).joinToString("  ·  "),
                modifier = Modifier.padding(top = 8.dp), style = Type.Caption.copy(color = Day.muted),
            )
        }
        preview?.let { WallpaperPreview(it) { preview = null } }
        RemoteDialogInitialFocus(if (firstCardIndex >= 0) firstCardFocus else firstOptionFocus.takeIf { video })
    }
}

@Composable
private fun WallpaperMotionSetting(note: (String?) -> Unit) {
    Choices(R.string.st_play, stringResource(if (AerialSettings.smartPlayback) R.string.look_video_hint else R.string.st_play_hint), note,
        listOf(0 to R.string.look_video, 1 to R.string.st_play_still, 2 to R.string.st_play_always),
        if (AerialSettings.smartPlayback) 0 else if (AerialSettings.wallpaperAlwaysMoves) 2 else 1,
        { if (it == 0) AerialSettings.chooseSmartVideo() else AerialSettings.chooseWallpaperAlwaysMoves(it == 2) })
}

/** Browse the existing Apple aerial catalogue, shared with AerialViews, without copying its code. */
@Composable
private fun AerialLibrary(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val enteredAt = remember { android.os.SystemClock.elapsedRealtime() }
    // Let the dialog attach its first focus target before measuring the gallery. Never
    // block the UI behind a cold JSON parse (or a concurrent catalogue reader).
    val films by produceState<List<app.orchard.tv.wallpaper.Aerial>>(emptyList(), context) {
        withFrameNanos { }
        value = withContext(Dispatchers.IO) { Aerials.all(context.applicationContext) }
        DiagLog.detail { "gallery catalogue ready ms=" + (android.os.SystemClock.elapsedRealtime() - enteredAt) }
    }
    var preview by remember { mutableStateOf(PreviewState.Loading) }
    var retry by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf<app.orchard.tv.wallpaper.Aerial?>(null) }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var category by remember { mutableStateOf("") }
    val categories = remember(films) { films.map { it.category }.distinct().filter { it.isNotBlank() } }
    val results = remember(films, category) { if (category.isEmpty()) films else films.filter { it.category == category } }
    fun leave() {
        if (chosen == null) onDismiss() else chosen = null
    }
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
        DiagLog.detail { "gallery first visible grid ms=" + (android.os.SystemClock.elapsedRealtime() - enteredAt) }
    }
    val applyFocus = remember { FocusRequester() }
    val rotationFocus = remember { FocusRequester() }
    val cardFocus = remember { mutableMapOf<String, FocusRequester>() }
    var lastFocusedFilmId by remember { mutableStateOf<String?>(null) }
    RemoteDialog(onDismissRequest = ::leave, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        GalleryImmersive()
        Column(Modifier.fillMaxSize().background(Day.backdrop).padding(horizontal = 40.dp, vertical = 22.dp)) {
            GalleryHeader(true, category, categories, rotationFocus, ::leave, {
                chosen = null
                category = it
                scope.launch { gridState.scrollToItem(0) }
            })
            Spacer(Modifier.height(12.dp))
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LazyVerticalGrid(columns = GridCells.Fixed(3), state = gridState,
                    modifier = Modifier.weight(1f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(5.dp)) {
                    itemsIndexed(results, key = { _, film -> film.id }) { index, film ->
                        val requester = remember(film.id) { FocusRequester() }
                        DisposableEffect(film.id, requester) {
                            cardFocus[film.id] = requester
                            onDispose { if (cardFocus[film.id] === requester) cardFocus.remove(film.id) }
                        }
                        Pressable(onClick = {
                            if (chosen?.id != film.id || preview == PreviewState.Failed) {
                                preview = PreviewState.Loading
                                retry++
                                chosen = film
                            }
                        }, focusRequester = requester, focusedScale = 1f, animateScale = false,
                            onKey = { event ->
                                if (event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT && chosen != null && galleryRowEndsAt(index, results.size, 3)) {
                                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) runCatching { applyFocus.requestFocus() }; true
                                } else false
                            }) { state ->
                            LaunchedEffect(state.focused) { if (state.focused) lastFocusedFilmId = film.id }
                            val thumbnail = aerialThumbnail(film.preview, gridState, film.id)
                            val applied = Wallpapers.selectedId == Wallpapers.LIVE && Wallpapers.selectedAerialId == film.id
                            LibraryThumbnail(thumbnail, state.focused, applied, video = true,
                                title = film.captions.firstOrNull()?.second ?: film.label)
                        }
                    }
                }
                if (chosen != null) Column(Modifier.width(320.dp).fillMaxHeight().clip(RoundedCornerShape(30.dp)).background(Day.panel).verticalScroll(rememberScrollState()).padding(14.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                        chosen?.let { film ->
                            val playing = preview == PreviewState.Playing
                            var showPlayer by remember { mutableStateOf(false) }
                            LaunchedEffect(Unit) {
                                // Present the selection and its poster before creating the preview decoder.
                                withFrameNanos { }
                                withFrameNanos { }
                                showPlayer = true
                            }
                            val poster = libraryThumbnail(film.preview, visible = !playing)
                            if (showPlayer) {
                                AndroidView(factory = { AerialPreviewView(it) }, modifier = Modifier.fillMaxSize(),
                                    onRelease = { it.stopPreview() }, update = { view -> view.select(film, retry) { preview = it } })
                            }
                            if (!playing && poster != null) Image(poster, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            if (preview == PreviewState.Failed) {
                                BasicText(stringResource(R.string.bing_failed),
                                    Modifier.background(Color.Black.copy(alpha = .8f)).padding(10.dp),
                                    style = Type.Caption.copy(color = Color.White))
                            }
                        } ?: BasicText(stringResource(R.string.aerial_library_choose), style = Type.Caption.copy(color = Day.ink))
                    }
                    Spacer(Modifier.height(12.dp))
                    val film = chosen
                    if (film != null) {
                        BasicText(film.captions.firstOrNull()?.second ?: film.label, style = Type.Headline.copy(color = Day.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(5.dp))
                        BasicText(stringResource(R.string.aerial_creator_unknown), style = Type.Caption.copy(color = Day.muted))
                        Spacer(Modifier.height(12.dp))
                        LibraryAction(stringResource(R.string.wallpaper_apply), applyFocus, onKey = { event ->
                            if (event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0)
                                    cardFocus[lastFocusedFilmId ?: film.id]?.let { runCatching { it.requestFocus() } }; true
                            } else false
                        }) { Wallpapers.chooseAerial(film.id); OnlineRotation.markVideoApplied(); onDismiss() }

                    }
                    Spacer(Modifier.height(10.dp))
                    WallpaperMotionSetting(note = {})
                }
            }
        }
        RemoteDialogInitialFocus(rotationFocus)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AerialQualityControls(note: (String?) -> Unit, first: FocusRequester? = null, close: () -> Unit = {}) {
    val context = LocalContext.current
    val capabilities by produceState<Pair<Set<AerialQuality>, Boolean>?>(null, context) {
        value = withContext(Dispatchers.IO) {
            val app = context.applicationContext
            AerialFormats.supported(app) to AerialFormats.hasLegacySdrTrial(app)
        }
    }
    val (supported, manualTrial) = capabilities ?: run {
        Spacer(Modifier.height(72.dp))
        return
    }
    val options = listOf(
        AerialQuality.Auto to R.string.ss_quality_auto,
        AerialQuality.Hd to R.string.ss_quality_hd,
        AerialQuality.Uhd to if (manualTrial) R.string.aerial_quality_4k_trial else R.string.ss_quality_uhd,
        AerialQuality.DolbyVision to R.string.ss_quality_dv,
    ).filter { (quality, _) -> quality == AerialQuality.Auto || quality == AerialQuality.Hd ||
        quality in supported || quality == AerialQuality.Uhd && manualTrial }
    val status = stringResource(
        when {
            manualTrial -> R.string.aerial_quality_4k_trial_hint
            AerialQuality.Uhd !in supported -> R.string.aerial_quality_4k_unavailable
            AerialQuality.DolbyVision in supported -> R.string.aerial_quality_shared_hint
            else -> R.string.aerial_quality_hd_uhd
        },
    )
    if (first != null) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { index, (quality, label) ->
                Chip(stringResource(label), AerialSettings.aerialQuality == quality, compact = true,
                    focusRequester = first.takeIf { index == 0 }) {
                    if (!AerialSettings.homeAppearanceLocked) AerialSettings.chooseAerialQuality(quality)
                    close()
                }
            }
        }
        RemoteDialogInitialFocus(first)
    } else Choices(R.string.ss_quality, status, note, options, AerialSettings.aerialQuality, AerialSettings::chooseAerialQuality)
    BasicText(status, Modifier.padding(start = 12.dp, end = 9.dp, bottom = 9.dp),
        style = Type.Caption.copy(color = Day.muted))
}

@Composable
internal fun GalleryImmersive() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    // A gallery owns an opaque, full-window surface. Do not darken the
    // covered launcher or re-send window flags on each grid selection.
    DisposableEffect(window) {
        if (window != null) {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { } // The dialog disposes its own window.
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RotationChoices(video: Boolean, category: String, firstFocusRequester: FocusRequester? = null) {
    val minutes = if (video) OnlineRotation.videoMinutes else OnlineRotation.bingMinutes
    RotationOptions(minutes, firstFocusRequester = firstFocusRequester) {
        if (video) OnlineRotation.chooseVideoMinutes(it) else OnlineRotation.chooseBingMinutes(it, category)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RotationOptions(
    minutes: Int,
    firstFocusRequester: FocusRequester? = null,
    set: (Int) -> Unit,
) {
    val edit = rememberDurationEditor(R.string.rotation_custom_minutes,
        minutes.takeIf { it > 0 } ?: 60, maximum = 10080, save = set)
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Chip(stringResource(R.string.rotation_off), minutes == 0, compact = true,
            focusRequester = firstFocusRequester) { set(0) }
        Chip(stringResource(R.string.rotation_daily), minutes == 1440, compact = true) { set(1440) }
        Chip(stringResource(R.string.rotation_home_return), minutes == -1, compact = true) { set(-1) }
        val custom = minutes > 0 && minutes != 1440
        Chip(if (custom) stringResource(R.string.rotation_custom_value, minutes) else stringResource(R.string.rotation_custom),
            custom, compact = true) {
            edit()
        }
    }
}

@Composable
private fun GalleryHeader(
    video: Boolean, category: String, categories: List<String>, start: FocusRequester,
    leave: () -> Unit, filter: (String) -> Unit,
) {
    var menu by remember { mutableIntStateOf(0) }
    val heading = if (video) R.string.gallery_video_filter else R.string.gallery_photo_filter
    val names = if (video) mapOf(
        "cities" to stringResource(R.string.gallery_city), "landscapes" to stringResource(R.string.gallery_land),
        "space" to stringResource(R.string.gallery_space), "underwater" to stringResource(R.string.gallery_ocean)
    ) else emptyMap()
    LibraryHeader(if (video) R.string.aerial_library else R.string.bing_library,
        if (video) R.string.aerial_source_notice else R.string.bing_source_notice, leave, if (video) 348.dp else 237.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            for (id in 1..(if (video) 3 else 2)) {
                val label = if (id == 1) stringResource(R.string.rotation_menu)
                    else if (id == 3) stringResource(R.string.gallery_quality)
                    else if (category.isBlank()) stringResource(heading) else names[category] ?: category
                Pressable({ menu = id }, focusRequester = if (id == 1) start else null,
                    modifier = Modifier.weight(1f), focusedScale = 1f) { state ->
                    Box(Modifier.fillMaxWidth().height(39.dp).background(
                        if (state.focused) Day.blue else Day.row, CircleShape)
                        .padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                        BasicText(label, style = Type.Caption.copy(color = if (state.focused) Color.White else Day.ink),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    when (menu) {
        1 -> GalleryMenu(stringResource(R.string.rotation_menu), true, { menu = 0 }) { first ->
            RotationChoices(video, category, first)
        }
        2 -> {
            val keys = listOf("") + categories
            GalleryOptions(stringResource(heading), keys.map {
                if (it.isBlank()) stringResource(R.string.bing_all) else names[it] ?: it
            }, keys.indexOf(category), { menu = 0 }) { filter(keys[it]) }
        }
        3 -> GalleryMenu(stringResource(R.string.gallery_quality), true, { menu = 0 }) { first -> AerialQualityControls({}, first) { menu = 0 } }
    }
}

@Composable
private fun GalleryOptions(label: String, options: List<String>, current: Int, close: () -> Unit, pick: (Int) -> Unit) {
    GalleryMenu(label, false, close) { first ->
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { i, caption ->
                Pressable({ close(); pick(i) }, focusRequester = first.takeIf { i == current.coerceAtLeast(0) },
                    focusedScale = 1f) { state ->
                    val color = if (state.focused) Color.White else Day.ink
                    Row(Modifier.fillMaxWidth().height(43.dp)
                        .background(if (state.focused) Day.blue else Day.row, CircleShape)
                        .padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(caption, Modifier.weight(1f), style = Type.Body.copy(color = color),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (i == current) GlyphIcon(Glyph.Check, color, 17.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryMenu(label: String, wide: Boolean, close: () -> Unit, content: @Composable (FocusRequester) -> Unit) {
    val first = remember { FocusRequester() }
    RemoteDialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        RemoteDialogInitialFocus(first)
        Box(Modifier.fillMaxSize().dismissOnTap(close), contentAlignment = Alignment.Center) {
            Column(Modifier.width(if (wide) 564.dp else 464.dp).heightIn(max = 448.dp)
                .background(Day.panel, Day.panelShape)
                .consumeTaps().padding(23.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BasicText(label, Modifier.weight(1f), style = Type.Title.copy(color = Day.ink))
                    Box(Modifier.size(34.dp).background(Color.White.copy(alpha = .28f), CircleShape)
                        .dismissOnTap(close), contentAlignment = Alignment.Center) {
                        BasicText("×", style = Type.Title.copy(color = Day.ink))
                    }
                }
                content(first)
            }
        }
    }
}

/** Reuse the wallpaper's small blurred frame. No screen capture, full-sized bitmap or live blur. */
@Composable
private fun LibraryHeader(title: Int, notice: Int?, onDismiss: () -> Unit, optionsWidth: Dp = 237.dp, options: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).dismissOnTap(onDismiss), verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(Glyph.ChevronLeft, Day.ink, 19.dp)
            Spacer(Modifier.width(9.dp))
            Column {
                BasicText(stringResource(title), style = Type.LargeTitle.copy(color = Day.ink),
                    overflow = TextOverflow.Ellipsis, maxLines = 1)
                if (notice != null) BasicText(stringResource(notice), style = Type.Caption.copy(color = Day.muted), maxLines = 2)
            }
        }
        if (options != null) Box(Modifier.width(optionsWidth)) { options() }
    }
}

@Composable
private fun LibraryThumbnail(image: ImageBitmap?, focused: Boolean, selected: Boolean, video: Boolean = false,
                             title: String? = null, source: Boolean = false) {
    val shape = remember { RoundedCornerShape(22.dp) }
    // An opaque cover needs no second full-size pass underneath it.
    val placeholder = if (image == null) Modifier.background(Color(0xFF2C4058)) else Modifier
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).then(placeholder),
        contentAlignment = Alignment.Center) {
        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low) }
        if (title != null) {
            val shade = remember { Brush.verticalGradient(listOf(Color.Transparent, Color(0xD509132D))) }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.62f).background(shade))
            BasicText(title, Modifier.align(Alignment.BottomStart).padding(start = 17.dp, end = if (video) 40.dp else 14.dp, bottom = 12.dp),
                style = Type.Body.copy(color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (source) GlyphIcon(Glyph.Hdmi, Color.White, 30.dp)
        if (video) Box(Modifier.align(Alignment.BottomEnd).padding(10.dp).size(24.dp).background(Color(0x970D1D38), CircleShape),
            contentAlignment = Alignment.Center) { GlyphIcon(Glyph.Play, Color.White, 12.dp) }
        if (selected) Box(Modifier.align(Alignment.TopEnd).padding(11.dp).size(26.dp).background(Color.White, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center) { GlyphIcon(Glyph.Check, Day.blue, 15.dp) }
        if (focused) Box(Modifier.matchParentSize().border(3.dp, Day.blue, shape))
    }
}

@Composable
private fun LibraryAction(label: String, focusRequester: FocusRequester?, enabled: Boolean = true,
    onKey: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null, onClick: () -> Unit) {
    Pressable(onClick = onClick, modifier = Modifier.fillMaxWidth(), enabled = enabled,
        focusRequester = focusRequester, onKey = onKey, focusedScale = 1f, animateScale = false) { state ->
        val grouped = LocalGroupedOptions.current
        Row(Modifier.fillMaxWidth().height(if (grouped) HaloSettingsMaterial.rowHeight.dp else 46.dp)
            .optionSurface(state.focused, if (grouped) Color.Transparent else Day.row,
                HaloSettingsMaterial.rowRadius.dp, divider = grouped)
            .padding(horizontal = HaloSettingsMaterial.rowInset.dp), verticalAlignment = Alignment.CenterVertically) {
            val ink = if (state.focused) Color.White else Day.ink.copy(alpha = if (enabled) 1f else .50f)
            BasicText(label, Modifier.weight(1f), style = Type.Body.copy(color = ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
            GlyphIcon(Glyph.ChevronRight, if (state.focused || !enabled) ink else Color(HaloSettingsMaterial.arrow),
                HaloSettingsMaterial.valueArrow.dp)
        }
    }
}

private val aerialThumbSlots = Semaphore(3)
private val thumbnailRequests = ThumbnailRequests()
private val thumbCleanup = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

/** A visible card owns its request. A quick reversal can reuse the shared, bounded thumbnail cache. */
@Composable
private fun aerialThumbnail(url: String, grid: LazyGridState, key: String, fallback: (() -> ByteArray)? = null): ImageBitmap? {
    val visible by remember(grid, key) { derivedStateOf { grid.layoutInfo.visibleItemsInfo.any { it.key == key } } }
    return libraryThumbnail(url, visible, fallback, grid)
}

@Composable
private fun libraryThumbnail(url: String, visible: Boolean, fallback: (() -> ByteArray)? = null,
    grid: LazyGridState? = null): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    var image by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    val scope = rememberCoroutineScope()
    DisposableEffect(url, visible, grid) {
        val lock = Any()
        var connection: HttpURLConnection? = null
        var disposed = false
        val allowed = url.startsWith("https://sylvan.apple.com/") || url.startsWith("https://ygn-bing-wallpaper.pages.dev/thumbnails/")
        image = if (visible && allowed) Wallpapers.libraryThumb(url)?.asImageBitmap() else null
        val job = if (visible && allowed && image == null) scope.launch {
            // Skip transient rows while the D-pad is paging. A poster and a
            // visible card can share the same decoded pixels. Recheck on wake.
            if (grid != null && grid.isScrollInProgress) {
                delay(90)
                Wallpapers.libraryThumb(url)?.let {
                    image = it.asImageBitmap()
                    return@launch
                }
            }
            val apple = url.startsWith("https://sylvan.apple.com/")
            image = thumbnailRequests.get(url, { Wallpapers.libraryThumb(url) },
                { Wallpapers.libraryThumb(url, it) }) {
                var decoded: android.graphics.Bitmap? = null
                // A transient timeout must not leave a visible tile blank for the whole visit.
                repeat(2) { attempt ->
                    if (decoded == null) {
                        if (attempt > 0) kotlinx.coroutines.delay(700)
                        decoded = withContext(Dispatchers.IO) { aerialThumbSlots.withPermit {
                            runCatching {
                                val c = if (apple) {
                                    app.orchard.tv.system.CompatibleHttp.openAerialThumbnail(context, url)
                                } else {
                                    app.orchard.tv.system.CompatibleHttp.init(context)
                                    app.orchard.tv.system.CompatibleHttp.open(url)
                                }
                                synchronized(lock) { if (disposed) { c.disconnect(); return@runCatching null }; connection = c }
                                try {
                                    c.connectTimeout = 8_000; c.readTimeout = 12_000
                                    c.setRequestProperty("User-Agent", "HaloTV/3.0")
                                    check(c.responseCode == 200)
                                    val data = c.inputStream.use { input ->
                                        val out = LibraryThumbnailBuffer(c.contentLength)
                                        val buffer = ByteArray(16_384)
                                        while (true) {
                                            kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                            val n = input.read(buffer)
                                            if (n < 0) break
                                            require(out.size() + n <= 8_000_000)
                                            out.write(buffer, 0, n)
                                        }
                                        out
                                    }
                                    data.decode()
                                } finally { c.disconnect(); synchronized(lock) { connection = null } }
                            }.getOrNull()
                        } }
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    }
                }
                if (decoded == null && fallback != null) decoded = withContext(Dispatchers.IO) {
                    aerialThumbSlots.withPermit { runCatching { decodeLibraryThumbnail(fallback()) }.getOrNull() }
                }
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                decoded
            }?.asImageBitmap()
        } else null
        onDispose {
            val active = synchronized(lock) { disposed = true; connection.also { connection = null } }
            job?.cancel()
            if (active != null) thumbCleanup.launch { active.disconnect() }
            image = null
        }
    }
    return image
}

// Only the received prefix is valid. Decode it synchronously before releasing the buffer.
private class LibraryThumbnailBuffer(sizeHint: Int) :
    java.io.ByteArrayOutputStream(sizeHint.coerceIn(16_384, 262_144)) {
    fun decode() = decodeLibraryThumbnail(buf, count)
}

internal fun decodeLibraryThumbnail(bytes: ByteArray, length: Int = bytes.size): android.graphics.Bitmap? {
    if (length !in 12..bytes.size) return null
    // A captive portal may answer HTTP 200 with HTML rather than an image.
    val jpeg = bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte()
    val png = bytes[0] == 0x89.toByte() && String(bytes, 1, 3, Charsets.US_ASCII) == "PNG"
    val webp = String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP"
    if (!jpeg && !png && !webp) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, length, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > 640 || bounds.outHeight / sample > 400) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, length, BitmapFactory.Options().apply {
        inSampleSize = sample; inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
    })?.also { if (android.os.Build.VERSION.SDK_INT >= 24) it.prepareToDraw() }
}

@Composable
private fun photoCreditAsync(id: String): String? {
    if (!id.startsWith("photo:")) return null
    return androidx.compose.runtime.key(id, Wallpapers.contentRevision(id)) {
        produceState<String?>(null) {
            value = withContext(Dispatchers.IO) { Wallpapers.photoCredit(id) }
        }.value
    }
}

@Composable
private fun wallpaperNote(wp: Wallpaper): String? = when {
    wp.id == app.orchard.tv.system.Landscapes.SEA -> stringResource(R.string.land_sea_hint)
    wp.id == Landscapes.BLOCKS -> stringResource(R.string.land_blocks_hint)
    wp.id == Landscapes.LETTER -> stringResource(R.string.land_letter_hint)
    wp.id == Landscapes.FIRE -> stringResource(R.string.land_fire_hint)
    wp.id == Landscapes.DUO -> stringResource(R.string.land_duo_hint)
    wp.id == app.orchard.tv.system.Landscapes.VINYL -> stringResource(R.string.land_vinyl_hint)
    wp.id == MagicAppView.STILL -> stringResource(R.string.magic_still_hint)
    wp.id == MagicAppView.MOTION -> stringResource(R.string.magic_motion_hint)
    wp.kind == WallpaperKind.Live -> stringResource(R.string.wp_live)
    wp.id == Wallpapers.VIDEOS -> stringResource(R.string.wp_videos_note)
    wp.kind == WallpaperKind.Video -> stringResource(R.string.wp_video_note)
    wp.kind == WallpaperKind.Source -> stringResource(R.string.wp_source_note)
    wp.id == Wallpapers.LATEST_DAILY -> stringResource(R.string.wp_daily_note)
    wp.id == Wallpapers.ROTATE_PHOTOS -> stringResource(R.string.wp_photos_rotate_note)
    wp.kind == WallpaperKind.Photo -> photoCreditAsync(wp.id) ?: stringResource(R.string.wp_photo_note)
    wp.kind == WallpaperKind.Auto -> stringResource(R.string.wp_auto_note)
    wp.kind == WallpaperKind.Daily -> wp.caption
    else -> null
}

@Composable
private fun WallpaperCard(wp: Wallpaper, focusRequester: FocusRequester?, onFocused: () -> Unit, onClick: () -> Unit,
                          onLongClick: () -> Unit, rightFocus: FocusRequester? = null) {
    val selected = Wallpapers.selectedId == wp.id
    val previewVersion = if (wp.id == Wallpapers.BING_ROTATION || wp.kind == WallpaperKind.Live || wp.kind == WallpaperKind.Video) Wallpapers.pictureVersion else 0
    val thumb by produceState<ImageBitmap?>(null, wp.id, Wallpapers.items, previewVersion) {
        value = withContext(Dispatchers.Default) { Wallpapers.thumbnail(wp.id)?.asImageBitmap() }
    }
    Pressable(onClick = onClick, onLongClick = onLongClick, focusRequester = focusRequester, focusedScale = 1.022f,
        modifier = if (rightFocus != null) Modifier.focusProperties { right = rightFocus } else Modifier) { state ->
        LaunchedEffect(state.focused) { if (state.focused) onFocused() }
        LibraryThumbnail(thumb, state.focused, selected,
            video = wp.id == MagicAppView.MOTION || wp.kind == WallpaperKind.Live || wp.kind == WallpaperKind.Video,
            title = if (wp.kind == WallpaperKind.Live) stringResource(R.string.aerial_library) else wp.title,
            source = wp.kind == WallpaperKind.Source)
    }
}

@Composable
private fun RemovalConfirmation(title: String, detail: String?, action: String,
    cancel: () -> Unit, confirm: () -> Unit) {
    val first = remember { FocusRequester() }
    var submitted by remember { mutableStateOf(false) }
    RemoteDialog(onDismissRequest = { if (!submitted) cancel() }) {
        Column(Modifier.width(448.dp).background(Day.panel, Day.panelShape).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(58.dp).background(Day.row, RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center) { GlyphIcon(Glyph.Trash, Day.blue, 28.dp) }
            BasicText(title, style = Type.Title.copy(color = Day.ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center))
            if (!detail.isNullOrBlank()) BasicText(detail, style = Type.Body.copy(color = Day.muted),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) {
                    LibraryAction(stringResource(android.R.string.cancel), first) { if (!submitted) cancel() }
                }
                Box(Modifier.weight(1f)) {
                    LibraryAction(action, null) { if (!submitted) { submitted = true; confirm() } }
                }
            }
        }
        RemoteDialogInitialFocus(first)
    }
}

@Composable
private fun WallpaperPreview(wp: Wallpaper, onDismiss: () -> Unit) {
    val review = rememberVideoChoice()
    val applyFocus = remember { FocusRequester() }
    val deletionScope = rememberCoroutineScope()
    val notificationContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var deleting by remember(wp.id) { mutableStateOf(false) }
    var removing by remember(wp.id) { mutableStateOf(false) }
    val localFilm = wp.id.startsWith(Wallpapers.VIDEO_PREFIX)
    var playbackFailed by remember(wp.id) { mutableStateOf(false) }
    val selected = Wallpapers.selectedId == wp.id
    val deletable = wp.kind == WallpaperKind.Photo && wp.id.startsWith("photo:") ||
        wp.kind == WallpaperKind.Video && wp.id.startsWith(Wallpapers.VIDEO_PREFIX)
    // Do not extract a full preview frame while the codec is opening the same video.
    val picture by produceState<ImageBitmap?>(null, wp.id, playbackFailed) {
        if (!localFilm || playbackFailed) value = withContext(Dispatchers.IO) {
            Wallpapers.previewPicture(wp.id)?.asImageBitmap()
        }
    }
    val video by produceState<String?>(null, wp.id) {
        if (localFilm) {
            value = withContext(Dispatchers.IO) { Wallpapers.videoFilms(wp.id).firstOrNull()?.file?.absolutePath }
            if (value == null) playbackFailed = true
        }
    }
    RemoteDialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        GalleryImmersive()
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                if (video != null && !playbackFailed) {
                    AndroidView(factory = { ctx -> android.widget.VideoView(ctx).apply {
                        isFocusable = false
                        if (android.os.Build.VERSION.SDK_INT >= 26)
                            setAudioFocusRequest(android.media.AudioManager.AUDIOFOCUS_NONE)
                        // Returning true prevents a stack of vendor error dialogs on decoder failure.
                        setOnErrorListener { _, _, _ -> playbackFailed = true; true }
                        setOnPreparedListener { player ->
                            if (!playbackFailed) {
                                try {
                                    player.setVolume(0f, 0f)
                                    player.isLooping = true
                                    start()
                                } catch (_: IllegalStateException) { playbackFailed = true }
                            }
                        }
                        setVideoPath(video)
                    } }, modifier = Modifier.fillMaxSize(), onRelease = {
                        it.setOnPreparedListener(null)
                        it.setOnErrorListener { _, _, _ -> true }
                        runCatching { it.stopPlayback() }
                    })
                } else picture?.let { Image(it, contentDescription = wp.title, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            }
            Row(Modifier.align(Alignment.BottomCenter).padding(horizontal = 46.dp, vertical = 26.dp)
                .background(Day.panel, Day.panelShape).padding(horizontal = 17.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    BasicText(wp.title + if (selected) "  ·  " + stringResource(R.string.wallpaper_current) else "",
                        style = Type.Headline.copy(color = Day.ink), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (playbackFailed) BasicText(stringResource(
                        if (video != null) R.string.halo_video_preview_error else R.string.halo_video_missing),
                        style = Type.Body.copy(color = Day.ink), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    else photoCreditAsync(wp.id)?.let { credit ->
                        BasicText(credit, style = Type.Caption.copy(color = Day.muted), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                // The system VideoView is not the desktop Media3 decoder. Let the owner try a
                // present file, but never apply one removed over the phone or bypass consent.
                val missing = localFilm && playbackFailed && video == null
                Chip(stringResource(if (missing) R.string.halo_update_phone_back else R.string.wallpaper_apply),
                    on = selected && !missing, focusRequester = applyFocus) {
                    if (missing) onDismiss()
                    else review(wp.id) {
                        if (!AerialSettings.homeAppearanceLocked && (!localFilm ||
                                Wallpapers.selectable(wp.id) && Wallpapers.items.any { it.id == wp.id })) {
                            Wallpapers.select(wp.id)
                            onDismiss()
                        }
                    }
                }
                if (deletable) Chip(stringResource(R.string.wallpaper_delete), on = false) {
                    if (!AerialSettings.homeAppearanceLocked) removing = true
                }
            }
        }
        if (removing) RemovalConfirmation(stringResource(R.string.wallpaper_delete_confirm), wp.title,
            stringResource(R.string.wallpaper_delete), { removing = false }) {
            removing = false
            if (!AerialSettings.homeAppearanceLocked && !deleting) {
                deleting = true
                deletionScope.launch {
                    try {
                        val removed = if (wp.kind == WallpaperKind.Photo) Wallpapers.deletePhoto(wp.id)
                            else Wallpapers.deleteVideo(wp.id.removePrefix(Wallpapers.VIDEO_PREFIX))
                        if (removed) onDismiss()
                        else android.widget.Toast.makeText(notificationContext, R.string.catalog_delete_failed,
                            android.widget.Toast.LENGTH_SHORT).show()
                    } finally { deleting = false }
                }
            }
        }
        RemoteDialogInitialFocus(applyFocus)
    }
}

/**
 * A card of setting rows, as in tvOS Settings, with one note under it: the focused row's, or
 * [note] when the row has none or focus is elsewhere. The note keeps two lines of room so the
 * sheet does not shift as focus moves.
 */
@Composable
private fun Group(
    note: String? = null,
    modifier: Modifier = Modifier,
    footer: ((String?) -> Unit)? = null,
    rows: @Composable ColumnScope.(note: (String?) -> Unit) -> Unit,
) {
    var focusedNote by remember { mutableStateOf<String?>(null) }
    var inside by remember { mutableStateOf(false) }
    val message = if (inside) focusedNote ?: note else note
    if (footer != null) LaunchedEffect(message) { footer(message) }
    Column(modifier.fillMaxWidth().onFocusChanged { inside = it.hasFocus },
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        rows { focusedNote = it }
        if (footer == null) message?.let {
            BasicText(it, style = Type.Caption.copy(color = Day.muted),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        }
    }
}

/** A setting with several inline controls shares one surface for its label and controls. */
@Composable
private fun SettingRow(label: Int, hint: String?, note: ((String?) -> Unit)?, control: @Composable RowScope.() -> Unit) {
    val reportFocus = if (note != null) {
        var focused by remember { mutableStateOf(false) }
        if (focused) LaunchedEffect(hint) { note(hint) }
        Modifier.onFocusChanged { focused = it.hasFocus }
    } else Modifier
    Row(
        Modifier.fillMaxWidth().heightIn(min = 61.dp)
            .background(if (LocalGroupedOptions.current) Color.Transparent else Day.row,
                RoundedCornerShape(HaloSettingsMaterial.rowRadius.dp))
            .padding(start = HaloSettingsMaterial.rowInset.dp, end = HaloSettingsMaterial.rowInset.dp,
                top = 7.dp, bottom = 7.dp).then(reportFocus),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(stringResource(label), modifier = Modifier.fillMaxWidth(0.30f).padding(end = 10.dp),
            style = Type.Body.copy(color = Day.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = control)
    }
}

private val CompactChipHeight = 33.dp

/** One remote focus stop for the current value. OK opens its choices. */
// Settings.canDrawOverlays can cross into the system process. The local-only
// rows never consume it. MainActivity separately checks permission on activation.
@Composable
internal fun metricOverlayAccess(host: androidx.lifecycle.LifecycleOwner, required: Boolean, check: () -> Boolean): Boolean {
    if (!required) return false
    val permission = remember(host) { mutableStateOf(check()) }
    val latest by rememberUpdatedState(check)
    DisposableEffect(host) {
        // LifecycleRegistry synchronously replays ON_RESUME when already resumed.
        // We have just read that state. Keep listening for real returns from Settings.
        var attaching = true
        val watcher = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (!attaching && event == androidx.lifecycle.Lifecycle.Event.ON_RESUME)
                permission.value = latest()
        }
        host.lifecycle.addObserver(watcher)
        attaching = false
        onDispose { host.lifecycle.removeObserver(watcher) }
    }
    return permission.value
}

@Composable
private fun MetricChoices(note: (String?) -> Unit) {
    val host = androidx.activity.compose.LocalActivity.current as? app.orchard.tv.MainActivity ?: return
    val hint = stringResource(R.string.metric_scope_note)
    val needPermission = stringResource(R.string.metric_need_overlay)
    val ram = AerialSettings.globalRam && AerialSettings.showDeviceCapacity
    val speed = AerialSettings.globalSpeed && AerialSettings.showNetworkSpeed
    val allowed = metricOverlayAccess(host, ram || speed) { app.orchard.tv.system.StatusCapsules.permitted(host) }
    Choices(R.string.st_device_capacity, stringResource(R.string.st_device_capacity_hint) + " " +
        (if (ram && !allowed) needPermission else hint), note,
        DeviceCapacityDisplay.entries.map { it.position to it.label } + (3 to R.string.metric_everywhere),
        if (ram && allowed) 3 else AerialSettings.deviceCapacityDisplay.position,
        { value ->
            if (value == 3) host.setGlobalMetric(true, true)
            else AerialSettings.chooseDeviceCapacityDisplay(DeviceCapacityDisplay.entries.first { it.position == value })
        })
    Choices(R.string.halo_show_network_speed, stringResource(R.string.halo_network_speed_hint) + " " +
        (if (speed && !allowed) needPermission else hint), note,
        ON_OFF.map { (on, label) -> (if (on) 1 else 0) to label } + (2 to R.string.metric_everywhere),
        if (speed && allowed) 2 else if (AerialSettings.showNetworkSpeed) 1 else 0,
        { value ->
            if (value == 2) host.setGlobalMetric(false, true)
            else AerialSettings.chooseShowNetworkSpeed(value == 1)
        })
}

@Composable
internal fun <T : Any> Choices(
    label: Int,
    hint: String?,
    note: ((String?) -> Unit)?,
    options: List<Pair<T, Any>>,
    current: T,
    choose: (T) -> Unit,
    available: (T) -> Boolean = { true },
    firstFocusRequester: FocusRequester? = null,
    firstBackFocusRequester: FocusRequester? = LocalSettingsSidebarFocus.current,
    lastFocusRequester: FocusRequester? = null,
    homePreview: HomePreview<T>? = null,
    hintOf: (@Composable (T) -> String?)? = null,
) {
    val row = firstFocusRequester ?: remember { FocusRequester() }
    val host = LocalRemotePickerHost.current
    var picker by remember { mutableStateOf<RemotePicker<T>?>(null) }
    val scope = rememberCoroutineScope()
    DisposableEffect(host) {
        onDispose { picker?.let(host::remove) }
    }
    fun dismiss() {
        picker?.let(host::remove)
        picker = null
        scope.launch {
            repeat(3) {
                withFrameNanos { }
                if (runCatching { row.requestFocus() }.getOrDefault(false)) return@launch
            }
        }
    }
    val currentLabel = options.firstOrNull { it.first == current }?.second
    val valueText = when (currentLabel) {
        is Int -> stringResource(currentLabel)
        null -> "—"
        else -> currentLabel.toString()
    }
    val extra = if (note != null && hint == null) ControlTarget.entries.firstOrNull { it.setting != 0 && it.setting == label }?.hint else null
    val currentHint = hintOf?.invoke(current) ?: hint ?: extra?.let { stringResource(it) } ?: when (label) {
        R.string.clock_text_color -> stringResource(R.string.cx_help_ink)
        R.string.clock_bar_size -> stringResource(R.string.cx_help_clock_size)
        R.string.clock_bar -> stringResource(R.string.cx_help_clockposition)
        R.string.halo_desktop_clock_format -> stringResource(R.string.cx_help_hours)
        R.string.halo_show_home_time -> stringResource(R.string.cx_help_time)
        R.string.halo_show_home_date -> stringResource(R.string.cx_help_date)
        else -> null
    }
    val chooseValue by rememberUpdatedState(choose)
    val enabledValues by rememberUpdatedState({ options.mapNotNull { (value, _) -> value.takeIf(available) } })
    val render: @Composable (T?, (T) -> Unit) -> Unit = { highlighted, select ->
        SettingsPickerPanel(stringResource(label), options, current, highlighted, available,
            hintOf?.invoke(highlighted ?: current) ?: hint, select)
    }
    val renderPicker by rememberUpdatedState(render)
    ValueRow(stringResource(label), valueText, row, shortcut = label, toggle = (current as? Boolean)?.takeIf { options == ON_OFF },
        modifier = Modifier.then(if (lastFocusRequester != null) Modifier.focusRequester(lastFocusRequester) else Modifier)
            .focusProperties { firstBackFocusRequester?.let { left = it } }
            .onFocusChanged { if (it.hasFocus) note?.invoke(currentHint) },
        highlight = if (picker == null) null else false,
        action = {
            if (picker == null) {
                val opened = RemotePicker(current, { enabledValues() }, choose = { value ->
                    dismiss()
                    chooseValue(value)
                }, dismiss = ::dismiss, settingsChoice = true, homePreview = homePreview) { highlighted, select ->
                    renderPicker(highlighted, select)
                }
                picker = opened
                host.show(opened)
            }
        })
}

internal fun RemotePickerHost.showKeyPage(page: RemoteAppKeys.Menu.Page) {
    val options = page.rows.mapIndexed { index, title -> index to title }
    val enabled = page.rows.indices.toList()
    lateinit var picker: RemotePicker<Int>
    picker = RemotePicker(page.initial, { enabled }, owner = RemoteAppKeys, choose = { index ->
        remove(picker)
        page.select(index)
    }, dismiss = {
        remove(picker)
        page.back()
    }) { highlighted, select ->
        SettingsPickerPanel(page.title, options, page.checked, highlighted, { true }, page.hint, select, longMenu = options.size > 32)
    }
    show(picker)
}

@Composable
private fun <T : Any> SettingsPickerPanel(
    title: String, options: List<Pair<T, Any>>, checked: T, highlighted: T?,
    available: (T) -> Boolean, hint: String?, select: (T) -> Unit, longMenu: Boolean = false,
) {
    Column(Modifier.width(420.dp).heightIn(max = 450.dp).background(Day.panel, Day.panelShape).padding(22.dp)) {
        val owner = LocalRemotePickerHost.current
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicText(title, Modifier.weight(1f), style = Type.Title.copy(color = Day.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
            VistaClose { owner.dismiss() }
        }
        @Composable
        fun option(index: Int, modifier: Modifier = Modifier) {
            val (value, text) = options[index]
            ValueRow(if (text is Int) stringResource(text) else text.toString(),
                if (checked == value) "✓" else "", null,
                modifier = modifier.focusProperties { canFocus = false }.semantics { selected = checked == value },
                enabled = available(value), chevron = false, highlight = highlighted == value) { select(value) }
        }
        if (longMenu) {
            // Compose only visible apps. RemotePicker owns selection even on TVs without window focus.
            val target = (highlighted as? Int)?.coerceIn(options.indices) ?: 0
            val list = rememberLazyListState((target - 2).coerceAtLeast(0))
            LaunchedEffect(target) {
                withFrameNanos { }
                val layout = list.layoutInfo
                val item = layout.visibleItemsInfo.firstOrNull { it.index == target }
                when {
                    item == null -> list.scrollToItem(target)
                    item.offset < layout.viewportStartOffset ->
                        list.scrollBy((item.offset - layout.viewportStartOffset).toFloat())
                    item.offset + item.size > layout.viewportEndOffset ->
                        list.scrollBy((item.offset + item.size - layout.viewportEndOffset).toFloat())
                }
            }
            StandaloneOptions(grouped = true) {
                LazyColumn(Modifier.weight(1f, fill = false)
                    .settingsSurface(HaloSettingsMaterial.groupRadius.dp).padding(HaloSettingsMaterial.inset.dp),
                    state = list) {
                    items(options.size) { index ->
                        val between = index < options.lastIndex && options[index].first != highlighted &&
                            options[index + 1].first != highlighted
                        option(index, Modifier.pickerRule(between))
                    }
                }
            }
        } else {
            val scroll = rememberScrollState()
            val requesters = remember(options) { List(options.size) { BringIntoViewRequester() } }
            val target = requesters.getOrNull(options.indexOfFirst { it.first == highlighted })
            LaunchedEffect(target) {
                withFrameNanos { }
                target?.bringIntoView()
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll).latestBringIntoView(scroll)) {
                SettingsGroup {
                    options.indices.forEach { index ->
                        option(index, Modifier.bringIntoViewRequester(requesters[index]))
                    }
                }
            }
        }
        hint?.let {
            BasicText(it, style = Type.Caption.copy(color = Color(HaloSettingsMaterial.hintInk), lineHeight = 16.sp),
                modifier = Modifier.padding(horizontal = HaloSettingsMaterial.rowInset.dp, vertical = 10.dp))
        }
    }
}

@Composable
internal fun ValueRow(label: String, value: String, requester: FocusRequester?, modifier: Modifier = Modifier,
    first: Boolean = false, enabled: Boolean = true, chevron: Boolean = true, highlight: Boolean? = null, toggle: Boolean? = null,
    shortcut: Int = 0, action: () -> Unit) {
    if (shortcut != 0 && (LocalControlRow.current == shortcut || (LocalControlRow.current == R.string.show_lunar_date && shortcut == R.string.halo_show_home_date) || (LocalControlRow.current == R.string.halo_saver_interval && shortcut == R.string.halo_saver_switch_time)) && enabled) {
        LaunchedEffect(shortcut) {
            requester?.let { runCatching { it.requestFocus() } }
            action()
        }
    }
    Pressable(action, modifier.fillMaxWidth(), enabled = enabled,
        focusRequester = requester, focusedScale = 1f, animateScale = false) { state ->
        val focused = highlight ?: state.focused
        val ink = if (focused) Color.White else Day.ink.copy(alpha = if (enabled) 1f else 0.46f)
        val grouped = LocalGroupedOptions.current
        Row(Modifier.fillMaxWidth()
            .optionSurface(focused, if (grouped) Color.Transparent else Day.row,
                HaloSettingsMaterial.rowRadius.dp, divider = LocalGroupedOptions.current)
            .heightIn(min = HaloSettingsMaterial.rowHeight.dp)
            .padding(horizontal = HaloSettingsMaterial.rowInset.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HaloSettingsMaterial.rowGap.dp)) {
            BasicText(label, Modifier.weight(1f), style = Type.Body.copy(color = ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (toggle != null) VistaToggle(toggle)
            else if (value == "✓") GlyphIcon(Glyph.Check, if (focused) ink else Color(HaloSettingsMaterial.accent),
                HaloSettingsMaterial.selectionMark.dp)
            else if (value.isNotEmpty()) BasicText(value, Modifier.widthIn(max = 208.dp),
                style = Type.Body.copy(color = if (focused) ink else Color(HaloSettingsMaterial.rowValue),
                    fontSize = HaloSettingsMaterial.valueSize.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (chevron && toggle == null) GlyphIcon(Glyph.ChevronRight,
                if (focused || !enabled) ink else Color(HaloSettingsMaterial.arrow), HaloSettingsMaterial.valueArrow.dp)
        }
    }
}

@Composable
internal fun DesktopShortcutSetting(note: ((String?) -> Unit)?) {
    val shortcuts = AerialSettings.desktopShortcuts
    val all = DesktopShortcut.configurable
    val first = remember { FocusRequester() }
    val atLimit = shortcuts.size >= DesktopShortcut.LIMIT
    val firstEnabled = all.firstOrNull { !atLimit || it in shortcuts }
    if (LocalControlRow.current == R.string.desktop_shortcut_title) LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { first.requestFocus() }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        SettingsGroup {
            for (shortcut in all) {
                val chosen = shortcut in shortcuts
                ValueRow(stringResource(shortcut.label), if (chosen) "✓" else "",
                    first.takeIf { firstEnabled == shortcut }, Modifier.semantics { selected = chosen },
                    enabled = chosen || !atLimit, chevron = false) { AerialSettings.toggleDesktopShortcut(shortcut) }
            }
        }
        val hint = stringResource(R.string.desktop_shortcut_hint, shortcuts.size, DesktopShortcut.LIMIT)
        LaunchedEffect(hint) { note?.invoke(hint) }
        BasicText(hint,
            modifier = Modifier.padding(horizontal = HaloSettingsMaterial.rowInset.dp, vertical = 10.dp),
            style = Type.Caption.copy(color = Color(HaloSettingsMaterial.hintInk)))
    }
}

/** Parental PIN on or off; either way goes through the PIN pad (issue #10). */
@Composable
private fun PinChoice(onPin: (on: Boolean) -> Unit, firstFocus: FocusRequester, enableFocus: FocusRequester?) {
    val sidebarFocus = LocalSettingsSidebarFocus.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(false to R.string.st_pin_off, true to R.string.st_pin_on).forEachIndexed { index, (on, label) ->
            Chip(stringResource(label), on = AerialSettings.pinSet == on,
                focusRequester = if (on) enableFocus else firstFocus, leftFocusRequester = sidebarFocus.takeIf { index == 0 }, stopRight = index == 1) {
                if (AerialSettings.pinSet != on) onPin(on)
            }
        }
    }
}

@Composable
private fun WeatherCityRow() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val failed = stringResource(R.string.weather_city_failed)
    val sidebar = LocalSettingsSidebarFocus.current
    ValueRow(stringResource(R.string.wp_weather_city), Weather.place ?: stringResource(R.string.wp_weather_none), null, shortcut = R.string.wp_weather_city,
        modifier = Modifier.focusProperties { if (sidebar != null) left = sidebar }) {
        app.orchard.tv.ui.components.editSingleLine(context, R.string.weather_city_edit,
            R.string.weather_city_hint, Weather.place.orEmpty(), selectAll = true) { value ->
            val city = value.trim()
            if (city.isNotEmpty()) scope.launch {
                val ok = withContext(Dispatchers.IO) { Weather.choose(city) }
                if (!ok) android.widget.Toast.makeText(context, failed, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
}

/** A pill to pick one of a few options: a check on the chosen one, one blue fill when focused. */
@Composable
private fun Chip(
    label: String,
    on: Boolean,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
    enabled: Boolean = true,
    reserveCheck: Boolean = false,
    compact: Boolean = false,
    focusRequester: FocusRequester? = null,
    leftFocusRequester: FocusRequester? = null,
    isLeftBoundary: () -> Boolean = { true },
    stopRight: Boolean = false,
    onKey: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null,
    onClick: () -> Unit,
) {
    Pressable(onClick = onClick, enabled = enabled, focusRequester = focusRequester, onKey = onKey, focusedScale = 1f, animateScale = false,
        modifier = modifier.focusProperties {
            if (leftFocusRequester != null && isLeftBoundary()) left = leftFocusRequester
            if (stopRight) right = FocusRequester.Cancel
        },
    ) { state ->
        if (onFocused != null && state.focused) LaunchedEffect(Unit) { onFocused() }
        val bg = Color(when {
            state.focused -> HaloSettingsMaterial.focus
            on -> 0x330A7FFF
            else -> 0x130A7FFF
        })
        val fg = if (state.focused) Color.White else Day.ink
        val textStyle = Type.Body.copy(fontSize = (if (compact) 13 else 14).sp, color = fg)
        val shape = RoundedCornerShape(50)
        Row(
            Modifier.background(bg, shape)
                .height(if (compact) CompactChipHeight else 39.dp).padding(horizontal = if (compact) 11.dp else 20.dp)
                .then(if (enabled) Modifier else Modifier.graphicsLayer { alpha = 0.38f }),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 8.dp),
        ) {
            if (on && !reserveCheck) GlyphIcon(Glyph.Check, fg, if (compact) 10.dp else 14.dp)
            if (reserveCheck) {
                Box(contentAlignment = Alignment.Center) {
                    BasicText(label, modifier = Modifier.padding(horizontal = 10.dp), style = textStyle)
                    if (on) Box(Modifier.align(Alignment.CenterStart)) { GlyphIcon(Glyph.Check, fg, if (compact) 10.dp else 14.dp) }
                }
            } else BasicText(label, style = textStyle, maxLines = 1, softWrap = false)
        }
    }
}

/** A pill that does something rather than choosing a value: white when focused, a glyph after its label. */
@Composable
private fun ActionChip(
    label: String,
    glyph: Glyph,
    focusRequester: FocusRequester? = null,
    returnLeft: (() -> Unit)? = null,
    leading: Boolean = false,
    escapeDown: FocusRequester? = null,
    pairLeft: FocusRequester? = null,
    pairRight: FocusRequester? = null,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val sidebar = LocalSettingsSidebarFocus.current
    Pressable(onClick = onClick, focusRequester = focusRequester, focusedScale = 1f,
        onKey = returnLeft?.let { restore -> { event ->
            if (event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) restore()
                true
            } else false
        } },
        modifier = Modifier.focusProperties {
            (pairLeft ?: sidebar)?.let { left = it }
            pairRight?.let { right = it }
            escapeDown?.let { down = it }
        }) { state ->
        val shape = RoundedCornerShape(50)
        val fg = if (state.focused) Color.White else Day.ink
        Row(
            Modifier.background(Color(if (state.focused) HaloSettingsMaterial.focus else 0x130A7FFF), shape)
                .height(if (compact) CompactChipHeight else 36.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leading) GlyphIcon(glyph, fg, 17.dp)
            BasicText(label, style = Type.Body.copy(color = fg, fontSize = 13.sp), maxLines = 1)
            if (!leading) GlyphIcon(glyph, fg, 17.dp)
        }
    }
}

private data class BingEntry(val date: String, val title: String, val credit: String, val category: String, val thumbnail: String)
private data class BingCatalog(val entries: List<BingEntry>, val byCategory: Map<String, List<BingEntry>>)
private data class BingOriginal(val url: String, val uhd: Boolean)
private const val BING_ARCHIVE = "https://ygn-bing-wallpaper.pages.dev/"

/** Read a bounded response from the archive or Bing; no arbitrary redirects to other hosts. */
private val bingPreviewLock = Any()

/** Keep a single validated original for the preview. Hold the lock until the reader has
 * decoded or copied the file so another selection cannot evict it under the reader. */
private fun <T> withBingPreview(context: android.content.Context, url: String, active: () -> Unit,
    consume: (java.io.File, Int) -> T): T = synchronized(bingPreviewLock) {
    active()
    val dir = java.io.File(context.cacheDir, "bing-preview")
    check(dir.isDirectory || dir.mkdirs())
    val name = java.util.UUID.nameUUIDFromBytes(url.toByteArray(Charsets.UTF_8)).toString()
    val file = java.io.File(dir, name)
    fun sample(src: java.io.File): Int? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(src.path, bounds)
        if (bounds.outWidth !in 1..16384 || bounds.outHeight !in 1..16384 ||
            bounds.outMimeType !in setOf("image/jpeg", "image/png", "image/webp")) return null
        var factor = 1
        while (bounds.outWidth / factor > 640 || bounds.outHeight / factor > 400) factor *= 2
        return factor
    }
    if (file.length() in 1..16_000_000L) sample(file)?.let { return@synchronized consume(file, it) }
    val part = java.io.File(dir, "download.tmp")
    try {
        part.outputStream().use { PhoneOnlineLibrary.download(url, 16_000_000, it, active) }
        active()
        val factor = checkNotNull(sample(part))
        if (!part.renameTo(file)) return@synchronized consume(part, factor)
        dir.listFiles()?.filter { it != file }?.forEach { it.delete() }
        consume(file, factor)
    } finally { part.delete() }
}

@Composable
private fun BingLibrary(onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var catalog by remember { mutableStateOf<BingCatalog?>(null) }
    var category by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<BingEntry?>(null) }
    var previewRetry by remember { mutableIntStateOf(0) }
    val previews = remember { android.util.LruCache<String, Pair<BingOriginal, ImageBitmap>>(3) }
    var original by remember { mutableStateOf<BingOriginal?>(null) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    val applyFocus = remember { FocusRequester() }
    val rotationFocus = remember { FocusRequester() }
    var lastFocus by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(attempt) {
        loading = true; error = false
        val result = withContext(Dispatchers.IO) { runCatching {
            val array = app.orchard.tv.wallpaper.PhoneOnlineLibrary.index(context)
            val entries = buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i); val date = o.optString("date"); val thumb = o.optString("thumbnail")
                    add(BingEntry(date, o.optString("title"), o.optString("copyright"), o.optString("category"), BING_ARCHIVE + thumb))
                }
            }
            BingCatalog(entries, entries.groupBy { it.category }.filterKeys { it.isNotBlank() }.toSortedMap())
        } }
        result.onSuccess { catalog = it }.onFailure { error = true }; loading = false
    }
    LaunchedEffect(selected?.date, previewRetry) {
        original = null; image = null; saveError = false
        val item = selected ?: return@LaunchedEffect
        previews.get(item.date)?.let { (saved, preview) -> original = saved; image = preview; return@LaunchedEffect }
        val pair = app.orchard.tv.wallpaper.takeWallpaperResult<Pair<BingOriginal, android.graphics.Bitmap>>(
            Dispatchers.IO, current = { selected?.date == item.date }, discard = { it.second.recycle() }
        ) { runCatching {
            val o = app.orchard.tv.wallpaper.PhoneOnlineLibrary.original(item.date)
            val url = o.getString("url")
            val operation = coroutineContext
            val bitmap = withBingPreview(context, url, { operation.ensureActive() }) { file, factor ->
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
                    inSampleSize = factor
                    inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                }) ?: error("Invalid image")
            }
            BingOriginal(url, o.optBoolean("uhd")) to bitmap
        }.getOrNull() }
        if (pair == null) saveError = true else {
            val preview = pair.second.asImageBitmap()
            previews.put(item.date, pair.first to preview)
            original = pair.first
            image = preview
        }
    }
    fun leave() {
        if (selected == null) onDismiss() else if (!saving) selected = null
    }
    val filtered = catalog?.let { if (category.isEmpty()) it.entries else it.byCategory[category] }.orEmpty()
    RemoteDialog(onDismissRequest = ::leave, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        GalleryImmersive()
        Column(Modifier.fillMaxSize().background(Day.backdrop).padding(horizontal = 40.dp, vertical = 22.dp)) {
            GalleryHeader(false, category, catalog?.byCategory?.keys.orEmpty().toList(), rotationFocus, ::leave, {
                if (!saving) {
                    category = it
                    selected = null
                    scope.launch { grid.scrollToItem(0) }
                }
            })
            val status = when (OnlineRotation.bingStatus) {
                BingRotationStatus.Loading -> R.string.rotation_starting
                BingRotationStatus.Started -> R.string.rotation_started
                BingRotationStatus.Failed -> R.string.rotation_failed
                BingRotationStatus.Idle -> null
            }
            if (status != null) BasicText(stringResource(status), style = Type.Caption.copy(color = Day.muted))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (loading) BasicText(stringResource(R.string.bing_loading), style = Type.Caption.copy(color = Day.muted))
                    if (error) {
                        BasicText(stringResource(R.string.bing_failed), style = Type.Caption.copy(color = Day.muted))
                        Chip(stringResource(R.string.bing_retry), false, Modifier.background(Day.panel, CircleShape)) { attempt++ }
                    }
                    LazyVerticalGrid(columns = GridCells.Fixed(3), state = grid, modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(5.dp)) {
                        itemsIndexed(filtered, key = { _, item -> item.date }) { index, item ->
                            val focus = remember(item.date) { FocusRequester() }
                            Pressable(onClick = {
                                if (!saving && selected?.date != item.date) {
                                    // Invalidate the old apply target before the next composition.
                                    original = null
                                    image = null
                                    saveError = false
                                    selected = item
                                } else if (!saving && saveError && original == null) {
                                    saveError = false
                                    previewRetry++
                                }
                            }, focusRequester = focus, focusedScale = 1f, animateScale = false,
                                onKey = { event ->
                                    if (event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT && original != null &&
                                        galleryRowEndsAt(index, filtered.size, 3)) {
                                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) runCatching { applyFocus.requestFocus() }; true
                                    } else false
                                }) { state ->
                                LaunchedEffect(state.focused) { if (state.focused) lastFocus = focus }
                                val thumb = aerialThumbnail(item.thumbnail, grid, item.date) { app.orchard.tv.wallpaper.PhoneOnlineLibrary.legacyThumbnail(item.date) }
                                LibraryThumbnail(thumb ?: image.takeIf { selected?.date == item.date }, state.focused, selected?.date == item.date, title = item.title.ifBlank { item.date })
                            }
                        }
                    }
                }
                if (selected != null) Column(Modifier.width(320.dp).fillMaxHeight().clip(RoundedCornerShape(30.dp)).background(Day.panel).verticalScroll(rememberScrollState()).padding(14.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                        image?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                            ?: BasicText(stringResource(if (selected == null) R.string.bing_select else if (saveError) R.string.bing_failed else R.string.bing_loading), style = Type.Caption.copy(color = Day.muted))
                    }
                    Spacer(Modifier.height(9.dp))
                    selected?.let { item ->
                        BasicText(item.title, style = Type.Headline.copy(color = Day.ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(3.dp))
                        BasicText(item.credit.ifBlank { stringResource(R.string.bing_credit_unknown) },
                            style = Type.Caption.copy(color = Day.muted))
                        if (saveError && original == null) {
                            LibraryAction(stringResource(R.string.bing_retry), applyFocus) {
                                saveError = false
                                previewRetry++
                            }
                        } else if (saveError) BasicText(stringResource(R.string.bing_download_failed), style = Type.Caption.copy(color = Day.ink))
                        Spacer(Modifier.height(8.dp))
                        val source = original
                        if (source != null) LibraryAction(stringResource(if (saving) R.string.bing_applying else R.string.bing_apply), applyFocus, enabled = !saving,
                            onKey = { event ->
                                if (event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
                                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) runCatching { lastFocus?.requestFocus() }; true
                                } else false
                            }) {
                            saving = true; saveError = false
                            scope.launch {
                                val request = Wallpapers.beginBingRequest()
                                if (request == null) {
                                    saving = false
                                    saveError = true
                                    return@launch
                                }
                                var pending: java.io.File? = null
                                val id = try {
                                    val staged = withContext(Dispatchers.IO) {
                                        val file = java.io.File.createTempFile("halo-select-", ".part", context.cacheDir)
                                        pending = file
                                        val operation = coroutineContext
                                        val active = { operation.ensureActive() }
                                        val uhd = source.url.replace("_1920x1080.jpg", "_UHD.jpg")
                                        val large = source.uhd && uhd != source.url && ResourceBudget.current != ResourceBudget.SMALL
                                        val fetched = large && runCatching {
                                            file.outputStream().use { PhoneOnlineLibrary.download(uhd, 32_000_000, it, active) }
                                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                            BitmapFactory.decodeFile(file.path, bounds)
                                            check(bounds.outWidth in 1..16384 && bounds.outHeight in 1..16384)
                                        }.isSuccess
                                        if (!fetched) withBingPreview(context, source.url, active) { preview, _ ->
                                            preview.inputStream().use { input ->
                                                file.outputStream().use { copyLimited(input, it, 16_000_000, active) }
                                            }
                                        }
                                        file
                                    }
                                    if (Wallpapers.applyBingFile(staged, item.credit, request) {
                                            !AerialSettings.homeAppearanceLocked
                                        }) Wallpapers.BING_ROTATION else null
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    null
                                } finally {
                                    Wallpapers.finishBingRequest(request)
                                    pending?.delete()
                                }
                                saving = false
                                if (id == null) saveError = true else { OnlineRotation.markBingApplied(id, category, item.date); onDismiss() }
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                        BasicText(stringResource(R.string.bing_cache_note), style = Type.Caption.copy(color = Day.muted))
                    }
                }
            }
        }
        RemoteDialogInitialFocus(rotationFocus)
    }

}

/** Load the source list without retaining any full-size images in the settings sheet. */
@Composable
private fun LocalSaverControls(video: Boolean, note: (String?) -> Unit) {
    val context = LocalContext.current
    var subset by remember(video) { mutableStateOf(LocalSaverSelection.subset(context, video)) }
    var checked by remember(video) { mutableStateOf(LocalSaverSelection.selectedIds(context, video)) }
    var choosing by remember(video) { mutableStateOf(false) }
    val media by produceState<List<Pair<String, String>>?>(null, video, Wallpapers.items) {
        value = withContext(Dispatchers.IO) {
            if (video) ScreensaverVideos.all(context).map { it.id to it.name }
            else Wallpapers.localPhotos().mapIndexed { index, item -> item.id to context.getString(R.string.halo_saver_photo_number, index + 1) }
        }
    }
    Choices(R.string.halo_saver_playback, stringResource(R.string.halo_saver_missing_hint), note,
        listOf(false to R.string.halo_saver_all, true to R.string.halo_saver_subset), subset,
        { enabled ->
            subset = enabled
            LocalSaverSelection.chooseMode(context, video, enabled)
            choosing = enabled && media?.isNotEmpty() == true
        })
    val count = media?.count { it.first in checked } ?: 0
    val interval = R.string.halo_saver_interval
    val shortcut = LocalControlRow.current
    // Keep the request only while this local subset is still loading. A normal
    // category visit or a user-initiated mode change must not reopen a dialog.
    var waiting by remember(video, subset) { mutableStateOf(false) }
    val request = subset && (shortcut == interval || waiting)
    if (request) LaunchedEffect(media, shortcut) {
        waiting = media == null
        if (media != null && count <= 1) {
            android.widget.Toast.makeText(context, R.string.cx_saver_notice, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    if (subset) {
        val pickFocus = remember { FocusRequester() }
        val scope = rememberCoroutineScope()
        when {
            media?.isEmpty() == true -> BasicText(stringResource(R.string.halo_saver_empty), style = Type.Body.copy(color = Day.ink),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp))
            media != null -> ValueRow(stringResource(R.string.halo_saver_pick),
                stringResource(R.string.halo_saver_selected_count, count), pickFocus) { choosing = true }
        }
        if (choosing) media?.takeIf { it.isNotEmpty() }?.let { choices ->
            LocalSaverLibrary(video, choices, checked, toggle = { id ->
                checked = if (id in checked) checked - id else checked + id
                LocalSaverSelection.chooseItems(context, video, checked)
            }) {
                choosing = false
                scope.launch { withFrameNanos { }; runCatching { pickFocus.requestFocus() } }
            }
        }
    }
    if (!subset || count > 1) {
        var seconds by remember(video) { mutableIntStateOf(LocalSaverSelection.seconds(context, video)) }
        CompositionLocalProvider(LocalControlRow provides if (request) interval else shortcut) {
            SaverDuration(interval, seconds, video, note) { value ->
                LocalSaverSelection.chooseSeconds(context, video, value)
                seconds = value
            }
        }
    }
}

@Composable
private fun OnlineSaverDuration(video: Boolean, note: (String?) -> Unit) {
    val context = LocalContext.current
    var seconds by remember(video) { mutableIntStateOf(OnlineSaverIntervals.seconds(context, video)) }
    SaverDuration(R.string.halo_saver_switch_time, seconds, video, note) { value ->
        OnlineSaverIntervals.choose(context, video, value)
        seconds = value
    }
}

@Composable
private fun SaverDuration(label: Int, seconds: Int, video: Boolean, note: (String?) -> Unit, save: (Int) -> Unit) {
    val duration = if (seconds > 0) stringResource(R.string.halo_saver_seconds, seconds)
        else stringResource(R.string.rotation_custom)
    val editDuration = rememberDurationEditor(label, seconds, maximum = LocalSaverSelection.MAX_SECONDS,
        rangeError = R.string.halo_saver_seconds_range, save = save)
    if (video) Choices(label, null, note, listOf(false to R.string.halo_saver_play_to_end, true to duration),
        seconds > 0, { custom -> if (custom) editDuration() else save(0) })
    else ValueRow(stringResource(label), duration, null, shortcut = label, action = editDuration)
}

@Composable
private fun LocalSaverLibrary(
    video: Boolean, media: List<Pair<String, String>>, checked: Set<String>, toggle: (String) -> Unit, onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    RemoteDialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        GalleryImmersive()
        Column(Modifier.fillMaxSize().background(Day.backdrop).padding(horizontal = 40.dp, vertical = 22.dp)) {
            LibraryHeader(R.string.halo_saver_pick, null, onDismiss)
            BasicText(stringResource(R.string.halo_saver_selected_count, media.count { it.first in checked }),
                modifier = Modifier.padding(vertical = 10.dp), style = Type.Body.copy(color = Day.muted))
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(media, key = { _, item -> item.first }) { index, item ->
                    val id = item.first
                    val image by produceState<ImageBitmap?>(null, id) {
                        value = withContext(Dispatchers.IO) {
                            Wallpapers.thumbnail(if (video) Wallpapers.VIDEO_PREFIX + id else id)?.asImageBitmap()
                        }
                    }
                    Pressable(onClick = { toggle(id) }, focusRequester = first.takeIf { index == 0 }, focusedScale = 1.02f,
                        modifier = Modifier.semantics { selected = id in checked }) { state ->
                        LibraryThumbnail(image, state.focused, id in checked, video = video, title = item.second)
                    }
                }
            }
        }
        RemoteDialogInitialFocus(first.takeIf { media.isNotEmpty() })
    }
}

// Previews read the same image and app artwork as Home. They own no player or wallpaper decoder.
@Composable
internal fun VistaToggle(enabled: Boolean) {
    Box(Modifier.width(44.dp).height(24.dp).background(Color(if (enabled) HaloSettingsMaterial.toggleOn else HaloSettingsMaterial.toggleOff), CircleShape)
        .padding(2.dp), contentAlignment = if (enabled) Alignment.CenterEnd else Alignment.CenterStart) {
        Box(Modifier.size(20.dp).background(Color.White, CircleShape))
    }
}

@Composable
internal fun VistaClose(close: () -> Unit) {
    Box(Modifier.size(34.dp).background(Color(0xD9FFFFFF), RoundedCornerShape(12.dp))
        .dismissOnTap(close), contentAlignment = Alignment.Center) {
        BasicText("×", style = Type.Title.copy(color = Day.ink, fontSize = 20.sp))
    }
}

@Composable
private fun VistaArtwork(h: Dp, radius: Dp = HaloSettingsMaterial.previewRadius.dp, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(radius))
        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF4168D5), Color(0xFF9E86C9), Color(0xFF17366F))))) {
        val art = if (Wallpapers.blurStill && Wallpapers.isPhotoBackground(Wallpapers.selectedId))
            Wallpapers.frosted ?: Wallpapers.backdrop else Wallpapers.backdrop
        if (art != null) Image(art, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else Image(settingsFallbackArtwork(), null,
            Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.Brush.horizontalGradient(
            listOf(Color(0x64101B46), Color.Transparent))))
        content()
    }
    Spacer(Modifier.height(6.dp))
}

/** A thumbnail only needs minute ticks while visible. Do not register another clock receiver. */
@Composable
private fun previewTime(): java.time.LocalDateTime = produceState(java.time.LocalDateTime.now()) {
    while (true) {
        kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
        value = java.time.LocalDateTime.now()
    }
}.value

@Composable
private fun VistaClock(weather: Boolean) {
    val reading = Weather.now
    val place = Weather.place.orEmpty()
    val current = if (AerialSettings.lowEnd) remember { java.time.LocalDateTime.now() } else previewTime()
    val time = app.orchard.tv.ui.home.timeText(current)
    val text = if (weather && reading != null) "$place  " + reading.celsius + "°" else time
    val align = if (weather) Alignment.Start else when (AerialSettings.clockPosition) {
        1 -> Alignment.End
        2 -> Alignment.CenterHorizontally
        else -> Alignment.Start
    }
    // Leave room for the 60dp weather glyph and its 42dp trailing inset.
    val vertical = if (weather) 26.dp else 6.dp
    Column(Modifier.fillMaxSize().padding(26.dp, vertical, if (weather) 116.dp else 26.dp, vertical),
        verticalArrangement = Arrangement.Center, horizontalAlignment = align) {
        BasicText(text, style = Type.LargeTitle.copy(color = Color.White, fontSize = if (weather) 38.sp else 32.sp),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!weather) BasicText(app.orchard.tv.ui.home.dateText(current),
            style = Type.Body.copy(color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (weather && reading != null) Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            GlyphIcon(when (reading.kind) {
                app.orchard.tv.weather.WeatherKind.Snow -> Glyph.CloudSnow
                app.orchard.tv.weather.WeatherKind.Rain -> Glyph.CloudRain
                else -> Glyph.CloudSun
            }, Color.White, 20.dp)
            BasicText(time, style = Type.Body.copy(color = Color.White))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.VistaDock(apps: List<AppEntry>) {
    val count = AerialSettings.homeColumns.coerceIn(4, 10)
    val square = AerialSettings.iconShape != 0
    val factor = when (AerialSettings.dockSize) { 0 -> .85f; 2 -> 1.10f; else -> 1f }
    val w = minOf((if (square) 42.dp else (392 / count).dp) * factor, ((530 - 15 * (count - 1)) / count).dp, 88.dp)
    val h = if (square) w else w * .5625f
    val radius = if (AerialSettings.iconShape == 2) h else h * .45f
    val mask = RoundedCornerShape(if (AerialSettings.iconShape == 2) h else h * .30f)
    val active = (count - 2).coerceAtMost(apps.lastIndex)
    if (active < 0) return
    val surface = when (AerialSettings.plateStyle) {
        0 -> Color(FROST_DOCK_PREVIEW)
        1 -> Color(CLEAR_DOCK_PREVIEW)
        else -> Color.Transparent
    }
    Row(Modifier.align(Alignment.Center).background(surface, RoundedCornerShape(radius + 8.dp))
        .border(1.dp, if (AerialSettings.homePlate) Color(0x57FFFFFF) else Color.Transparent,
            RoundedCornerShape(radius + 8.dp)).padding(horizontal = 13.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
        apps.take(count).forEachIndexed { index, item ->
            val selected = index == active
            val scale = if (selected) 1.13f else 1f
            Box(Modifier.size(w * scale, h * scale).clip(mask)
                .border(if (selected) 2.dp else 0.dp, if (selected) Color.White else Color.Transparent, mask)) {
                Image(item.art.back, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                item.art.fore?.let { Image(it, null, Modifier.align(Alignment.Center).size(h * .64f)) }
            }
        }
    }
}

@Composable
private fun VistaFamily() {
    val colors = listOf(Color(0xFF279D9D), Color(0xFF70C4CF), Color(0xFF4768B8))
    Row(Modifier.fillMaxWidth().height(146.dp)
        .background(androidx.compose.ui.graphics.Brush.linearGradient(colors), RoundedCornerShape(HaloSettingsMaterial.previewRadius.dp)),
        horizontalArrangement = Arrangement.spacedBy(45.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        val icons = listOf(Glyph.Kids, Glyph.Elders)
        for (glyph in icons) Box(Modifier.size(80.dp).background(Color(0x2CFFFFFF), RoundedCornerShape(27.dp)),
            contentAlignment = Alignment.Center) { GlyphIcon(glyph, Color.White, 37.dp) }
    }
    Spacer(Modifier.height(5.dp))
}

@Composable
private fun VistaBrand() {
    Row(Modifier.fillMaxWidth().height(116.dp).background(androidx.compose.ui.graphics.Brush.linearGradient(
        listOf(Color(0xFF2D50CA), Color(0xFF74A5FB), Color(0xFF8186E9))), RoundedCornerShape(HaloSettingsMaterial.previewRadius.dp)),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        SettingsHeaderLogo(60.dp, 17.dp)
        BasicText("HaloTV " + app.orchard.tv.BuildConfig.VERSION_NAME, style = Type.Title.copy(color = Color.White, fontSize = 26.sp))
    }
    Spacer(Modifier.height(5.dp))
}

@Composable
private fun VistaShortcutSetting(note: (String?) -> Unit) {
    val caller = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    fun close() {
        open = false
        scope.launch { withFrameNanos { }; runCatching { caller.requestFocus() } }
    }
    val count = AerialSettings.desktopShortcuts.size
    val summary = stringResource(R.string.desktop_shortcut_hint, count, DesktopShortcut.LIMIT)
    var active by remember { mutableStateOf(false) }
    LaunchedEffect(active, summary) { if (active) note(summary) }
    ValueRow(stringResource(R.string.desktop_shortcut_title), "$count / " + DesktopShortcut.LIMIT,
        caller, modifier = Modifier.onFocusChanged { active = it.hasFocus },
        shortcut = R.string.desktop_shortcut_title) { open = true }
    if (open) RemoteDialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.width(438.dp).heightIn(max = 480.dp).background(Day.panel, Day.panelShape).padding(22.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText(stringResource(R.string.desktop_shortcut_title), Modifier.weight(1f), style = Type.Title.copy(color = Day.ink))
                VistaClose(::close)
            }
            Spacer(Modifier.height(16.dp))
            CompositionLocalProvider(LocalSettingsSidebarFocus provides null,
                LocalControlRow provides R.string.desktop_shortcut_title) {
                DesktopShortcutSetting(note)
            }
        }
    }
}

@Composable
private fun AnnouncementSetting() {
    fun currentNotice() = Announcements.unread() ?: Announcements.available()
    var notice by remember { mutableStateOf(currentNotice()) }
    var reading by remember { mutableStateOf<app.orchard.tv.announcements.RemoteAnnouncement?>(null) }
    DisposableEffect(Unit) {
        val update: () -> Unit = {
            notice = currentNotice()
            if (reading?.let { !Announcements.contains(it) } == true) reading = null
        }
        Announcements.observe(update)
        update()
        onDispose { Announcements.removeObserver(update) }
    }
    val requester = remember { FocusRequester() }
    var restore by remember { mutableStateOf(false) }
    notice?.let { item ->
        ValueRow(stringResource(R.string.halo_ann_entry), item.title, requester) {
            restore = true
            reading = item
        }
    }
    LaunchedEffect(reading) {
        if (restore && reading == null) {
            restore = false
            withFrameNanos { }
            runCatching { requester.requestFocus() }
        }
    }
    reading?.let { item ->
        fun later() { reading = null; Announcements.later(item) }
        RemoteDialog(onDismissRequest = ::later, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            AnnouncementReader(item, ::later, { reading = null; Announcements.acknowledge(item) }, settingsPage = true)
        }
    }
}
