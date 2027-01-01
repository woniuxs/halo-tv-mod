package app.orchard.tv.ui.home
import app.orchard.tv.ui.components.TaskCard
import app.orchard.tv.guard.HomeGuardService
import app.orchard.tv.ui.components.showTaskPanel
import app.orchard.tv.settings.TvMotion

import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.system.MagicAppView
import app.orchard.tv.system.StoryView
import app.orchard.tv.system.StoryArt
import app.orchard.tv.system.Landscapes
import app.orchard.tv.ui.components.LocalRemotePickerHost
import app.orchard.tv.settings.ClockMaterial
import app.orchard.tv.ui.wallpaper.showKeyPage
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import android.content.Intent
import android.content.res.Configuration
import android.graphics.RectF
import android.view.KeyEvent as NativeKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import app.orchard.tv.wallpaper.FamilyStrip
import app.orchard.tv.wallpaper.FamilyAlbum
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.layout.size
import app.orchard.tv.settings.DesktopShortcut
import app.orchard.tv.settings.FocusStyle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.orchard.tv.settings.PortDialogs
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.orchard.tv.CcPage
import app.orchard.tv.apps.SourceLooks
import app.orchard.tv.HomeViewModel
import app.orchard.tv.Overlay
import app.orchard.tv.SettingsEntry
import app.orchard.tv.R
import app.orchard.tv.island.DesktopIsland
import app.orchard.tv.island.IslandFocus
import app.orchard.tv.island.IslandMaterial
import app.orchard.tv.island.IslandSurface
import app.orchard.tv.island.IslandPosition
import app.orchard.tv.island.IslandClockBounds
import app.orchard.tv.island.IslandClockPart
import app.orchard.tv.island.placeIsland
import app.orchard.tv.island.musicCardArea
import app.orchard.tv.island.IslandPreferences
import app.orchard.tv.island.IslandTask
import app.orchard.tv.island.islandOnHome
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.DockSize
import app.orchard.tv.settings.Restricted
import app.orchard.tv.settings.RestrictedKind
import app.orchard.tv.guard.KidsWatch
import app.orchard.tv.apps.AppEntry
import app.orchard.tv.ui.control.PowerConfirmation
import app.orchard.tv.ui.control.ControlCenter
import app.orchard.tv.ui.wallpaper.WallpaperSheet
import app.orchard.tv.ui.components.settingsBackground
import app.orchard.tv.usesSettingsBackground
import app.orchard.tv.wallpaper.ScreensaverMode
import app.orchard.tv.wallpaper.DesktopText
import app.orchard.tv.wallpaper.ControlCenterFrost
import app.orchard.tv.wallpaper.Wallpapers
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.components.diagLayer
import androidx.compose.runtime.snapshotFlow
import app.orchard.tv.system.DiagLog
import app.orchard.tv.system.DeviceCapacityDisplay
import app.orchard.tv.system.LaunchFallback
import app.orchard.tv.system.SystemProbe
import app.orchard.tv.system.NetKind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import app.orchard.tv.ui.theme.HaloText as BasicText

private val TopStatusY = 24.dp
private val SideStatusY = 89.dp

/** Holding a panel key opens it once. TVs with their own source picker must receive every event. */
internal fun repeatedHomePanelKey(code: Int, repeatCount: Int, firmwareInputPanel: Boolean): Boolean =
    repeatCount > 0 && when (code) {
        NativeKeyEvent.KEYCODE_MENU, NativeKeyEvent.KEYCODE_SETTINGS -> true
        NativeKeyEvent.KEYCODE_TV_INPUT -> !firmwareInputPanel
        else -> false
    }

/** A past Up press must not wake hidden controls on a later visit to Home. */
@Composable
internal fun settingsIconAwake(mode: Int, resumed: Boolean, wakeSequence: Int): Boolean {
    val wakeOnEntry = remember(mode, resumed) { wakeSequence }
    var awake by remember(mode, resumed) { mutableStateOf(resumed && mode != 2) }
    LaunchedEffect(mode, resumed, wakeSequence) {
        if (resumed && mode != 0) {
            awake = mode != 2 || wakeSequence != wakeOnEntry
            if (awake) {
                delay(if (mode == 2) 1_000L else 5_000L)
                awake = false
            }
        }
    }
    return awake
}

/** The centered block clears the toolbar vertically. Keep at least 432 dp for large digits on a 960 dp canvas. */
internal fun centeredClockInset(headerMargin: Dp, settingsPosition: Int, shortcutCount: Int): Dp =
    if (settingsPosition == 1 && shortcutCount > 0)
        (headerMargin + HomeSettingsButtonWidth + HomeShortcutStep * shortcutCount + 8.dp).coerceAtMost(264.dp)
    else 0.dp

/** The highest the row above may sit once Home has scrolled into the grid: clear of the status pill. */

/** A tile's width at rest on a screen [screenW] wide; TileFaces works out the same size. */
internal fun restTileWidth(screenW: Dp, columns: Int, dockSize: Int = DockSize.DEFAULT): Dp =
    DockSize.tileWidth(screenW.value, columns, dockSize).dp

/** Grid geometry for the screen at hand. On a 1080p TV this is a 960×540 dp canvas. */
internal class GridMetrics(screenW: Dp, screenH: Dp, val columns: Int, oneRow: Boolean, private val plateNames: Boolean, peek: Boolean, plate: Boolean, largeClock: Boolean, clockRight: Boolean, dockSize: Int = DockSize.DEFAULT, val iconShape: Int = 0, private val appCount: Int = columns * 2) {
    val margin = DockSize.tileInset(iconShape).dp
    val dockInset = DockSize.plateInset(iconShape).dp
    val headerRight = screenW - margin
    val dockRight = screenW - dockInset
    // Header and shortcuts align with the first and last resting tiles.
    val headerMargin = margin
    val statusInset = headerMargin
    val gap = DockSize.tileGap(screenW.value, columns, dockSize, iconShape).dp
    val tileW = DockSize.tileWidth(screenW.value, columns, dockSize, iconShape).dp
    val tileH = DockSize.tileHeight(tileW.value, iconShape).dp
    fun focusZoom(index: Int, style: FocusStyle = AerialSettings.focusStyle): Float {
        return tileFocusZoom(Motion.profile.zoom(index, columns), style, tileH.value,
            plateNames && index in 0 until columns * shelfRows)
    }
    fun focusedShift(index: Int, style: FocusStyle = AerialSettings.focusStyle) =
        Motion.profile.shift(index, columns, tileW.value, focusZoom(index, style)).dp
    val pitchX = tileW + gap
    private val canvasWidth = screenW.value
    fun dockShift(index: Int) = if (index / columns >= shelfRows) 0.dp else
        DockSize.dockShift(index, appCount, columns, iconShape, tileW.value, gap.value, canvasWidth).dp
    val pitchY = tileH + 50.dp

    private val shelf = DockSize.Shelf(screenH.value, tileH.value, dockSize, oneRow,
        plateNames, peek, plate, largeClock, minClockTop = if (clockRight) 56f else 28f)
    val firstGap = shelf.namesHeight.dp
    val shelfSecond = shelf.second.dp
    val clockY = shelf.clockY.dp
    val plateTop = shelf.top.dp
    val plateHeight = shelf.height.dp
    val platePadV = shelf.tileInset.dp
    val topRowY = plateTop + platePadV
    // Reserve a constant band for the tallest wave to keep the clock steady across columns.
    private val widest = restTileWidth(screenW, 4, dockSize).value
    val bubbleRoom = DockSize.bubbleRoom(widest, plate, true, maxOf(tileH.value, widest * 9f / 16f)).dp

    val screenH = screenH
    val track = DockSize.Track(screenH.value, pitchY.value, topRowY.value, platePadV.value,
        if (oneRow) 1 else 2, shelfSecond.value, firstGap.value)
    val collapse = track.entry.dp

    /**
     * How far Home lifts, still on its shelf, for the second row in two-row mode: what did not fit
     * under the large clock, so the second row and its names clear the bottom edge. Nothing in
     * almost every layout; it used to lift whenever a name went under the second row.
     */
    val shelfLift = shelf.lift.dp

    /** The rows on the shelf, over the plate: the top row, and in two-row mode the second too. */
    val shelfRows = if (oneRow) 1 else 2
    fun needsReveal(index: Int) = track.slot(index / columns) - track.entry * GRID_REVEAL_END - tileH.value - shelfLift.value <= screenH.value
    fun movesWithShelf(index: Int) = track.slot(index / columns) - track.entry <= screenH.value + tileH.value

    fun slot(index: Int, onTop: Boolean): Pair<Dp, Dp> =
        Pair(margin + pitchX * (index % columns) + (if (onTop) dockShift(index) else 0.dp), track.slot(index / columns).dp)

    fun scrollFor(row: Int, rows: Int): Dp = track.target(row, rows).dp

    // Every row parked below the Dock on its first page uses the same layout and target.
    // The actual index stays with the focus manager, wallpaper and individual tiles.
    fun viewportRow(row: Int): Int =
        if (row in shelfRows until shelfRows + track.firstRows) shelfRows else row

}

/** A phone edit or uninstall may remove a menu's target while its parent still exists. */
internal fun Overlay.afterCatalogRefresh(home: List<AppEntry>, folders: Map<String, List<AppEntry>>): Overlay {
    val folder = when (this) {
        is Overlay.Folder -> id
        is Overlay.AppMenu -> inFolder
        else -> return this
    }
    val entries = if (folder == null) home else folders[folder].orEmpty()
    if (folder != null && entries.isEmpty()) return Overlay.None
    if (this is Overlay.AppMenu && entries.none { it.key == key }) {
        return if (folder == null) Overlay.None else Overlay.Folder(folder)
    }
    return this
}

/** How long the screensaver waits for the wallpaper's film to move before playing its own. */
private const val FILM_SAVER_WAIT_MS = 10_000L

/** How long the large clock's time takes back from the screensaver's corner (ShelfClock waits for it). */
internal val CLOCK_BACK_MS get() = if (Motion.profile == TvMotion.Light) 1000 else Motion.profile.carry

@Composable
fun HomeScreen(
    vm: HomeViewModel,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onOpen: (Intent) -> Unit,
    onAppInfo: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onStartScreensaver: () -> Unit,
    bootCover: Pair<String?, ImageBitmap>? = null,
    onGift: () -> Unit = {},
) {
    remember { HomeSceneState() }.RenderHome(vm, onLaunch, onOpen, onAppInfo, onUninstall, onStartScreensaver, bootCover, onGift)
}

// These handles share the lifetime of the home composition. Group them to keep
// the constraint lambda's capture list small even after release optimisation.
// The state keyed by app list, wallpaper or settings stays in the composition.
private class HomeSceneState {
    val requesters = HashMap<String, FocusRequester>()
    val settingsRequester = FocusRequester()
    val gridSource = FocusRequester()
    var onGridSource by mutableStateOf(false)
    val islandFocus = IslandFocus()
    var lastHeaderFocus by mutableStateOf<DesktopShortcut?>(null)
    var restoreHeader by mutableStateOf(false)
    var headerAtLaunch by mutableStateOf<DesktopShortcut?>(null)
    var focusedKey by mutableStateOf<String?>(null)
    // Where focus goes when the overlay closes, when that is not the tile it was on. Kept apart
    // from focusedKey: a closing menu hands focus to whatever tile lies under it first.
    var focusAfterOverlay by mutableStateOf<String?>(null)
    var indexAfterOverlay by mutableIntStateOf(0)
    var pillFocused by mutableStateOf(false)
    var settingsFocused by mutableStateOf(false)
    var lastFocusedIndex by mutableIntStateOf(0)
    var iconWakeSequence by mutableIntStateOf(0)

    // Grid scroll offset (px). The remote sets it from the focused row; a finger drags it freely
    // (issue #60), and then it stays where the finger left it until the next key press.
    val scroll = Animatable(0f)
    var dragged by mutableStateOf(false)
    var dragging by mutableStateOf(false)

    var dockVideoTint by mutableStateOf<State<Color>?>(null)
    val bindDockVideoTint: (State<Color>?) -> Unit = { dockVideoTint = it }
    // The aerial wallpaper's film, and how far it shows through.
    val filmCover = Animatable(0f)
    val liveFilm = LiveFilm()
    val homeVideo = HomeVideo()
    var saverImage by mutableStateOf<ImageBitmap?>(null)
    val saverReveal = Animatable(0f)
    val saverPush = Animatable(0f)
    val toSaver = Animatable(0f)
    val clockToSaver = Animatable(0f)
}

@Composable
private fun HomeSceneState.RenderHome(
    vm: HomeViewModel,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onOpen: (Intent) -> Unit,
    onAppInfo: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onStartScreensaver: () -> Unit,
    bootCover: Pair<String?, ImageBitmap>?,
    onGift: () -> Unit,
) {
    val uiContext = LocalContext.current
    val apps = vm.apps
    val overlay = vm.overlay
    val moving = vm.movingKey
    val reduced = LocalReducedMotion.current
    val tempo = remember { TvMotion.Tempo() }
    val density = LocalDensity.current
    val clockNow = rememberNow()
    val scope = rememberCoroutineScope()

    LaunchedEffect(apps) { requesters.keys.retainAll(apps.mapTo(HashSet()) { it.key }) }
    fun requester(key: String) = requesters.getOrPut(key) { FocusRequester() }
    val elderHome = Restricted.elderHome
    val familyMagic = Restricted.active && (!elderHome || Restricted.desktop.followApp)
    val wallpaper = when {
        !familyMagic -> Wallpapers.selectedId
        Restricted.desktop.pets -> Landscapes.DUO
        else -> MagicAppView.STILL
    }
    if (wallpaper == app.orchard.tv.wallpaper.FamilyAlbum.ID) {
        val layoutKey by remember { derivedStateOf { Wallpapers.familyLayout().key } }
        LaunchedEffect(layoutKey) { Wallpapers.refreshFamily(layoutKey) }
    }
    val movingWallpaper = Wallpapers.moves(wallpaper)
    val giftVisible = vm.giftAvailable && !Restricted.active
    val configured = AerialSettings.desktopShortcuts
    val shortcuts = remember(configured, giftVisible, Restricted.active) {
        when {
            Restricted.active -> emptyList()
            giftVisible -> configured + DesktopShortcut.Gift
            else -> configured
        }
    }
    LaunchedEffect(giftVisible) {
        if (!giftVisible && lastHeaderFocus == DesktopShortcut.Gift) {
            lastHeaderFocus = null
            if (pillFocused && vm.resumed && vm.overlay == Overlay.None && !vm.screensaverVisible) {
                runCatching { settingsRequester.requestFocus() }
            }
        }
    }
    val shortcutRequesters = remember(shortcuts) { shortcuts.associateWith { FocusRequester() } }
    fun headerRequester(action: DesktopShortcut?) = shortcutRequesters[action] ?: settingsRequester
    val appContext = LocalContext.current
    val islandPreferences = remember(appContext) { IslandPreferences.shared(appContext) }
    val islandOptions = islandPreferences.options
    val firmwareInputPanel = remember {
        SystemProbe.tclInputPanel(appContext) != null || SystemProbe.coocaaInputPanel(appContext) ||
            SystemProbe.tclSourceManagerPanel(appContext) || SystemProbe.tclQuickPanel(appContext)
    }

    val indicesByKey = remember(apps) { apps.withIndex().associate { (index, app) -> app.key to index } }
    val focusIndex = remember(indicesByKey) { derivedStateOf { indicesByKey[focusedKey] ?: -1 } }
    val focusedIndex by focusIndex
    val columns = AerialSettings.homeColumns
    val dockIconCount = minOf(columns, apps.size)
    val lastDock = remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    // Moving between tiles in the same row does not change the shelf or the scroll target.
    val rowState = remember(focusIndex, columns) {
        derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy<Int>()) {
            if (pillFocused || focusedIndex < 0) 0 else focusedIndex / columns
        }
    }
    val focusedRow by rowState
    // Kids mode's lock covers Home: nothing under it takes focus.
    val kidsLock = if (Restricted.active) Restricted.lock else null
    val gridEnabled = overlay == Overlay.None && kidsLock == null

    DisposableEffect(liveFilm) {
        LiveFilm.onHome = liveFilm
        onDispose { if (LiveFilm.onHome === liveFilm) LiveFilm.onHome = null }
    }
    DisposableEffect(homeVideo) {
        HomeVideo.onHome = homeVideo
        onDispose { if (HomeVideo.onHome === homeVideo) HomeVideo.onHome = null }
    }
    // Desktop Resume keeps Home's player, including a paused wallpaper under the grid.
    // The local video saver can also share it when both playlists match. If the wallpaper could
    // not start, the saver opens its own player after the wallpaper gives up its decoder.
    var filmFailed by remember(vm.screensaverVisible) { mutableStateOf(false) }
    val desktopResume = Wallpapers.screensaver == ScreensaverMode.DesktopResume
    val filmSaverChosen = remember(vm.screensaverVisible, Wallpapers.screensaver, wallpaper) {
        vm.screensaverVisible && movingWallpaper && saverCarriesWallpaper(appContext) &&
            (desktopResume || filmCover.value > 0.5f || focusedRow == 0 && overlay == Overlay.None && moving == null)
    }
    val filmSaver = filmSaverChosen && !filmFailed
    var saverHasDecoder by remember(vm.screensaverVisible, Wallpapers.screensaver) { mutableStateOf(false) }
    LaunchedEffect(filmSaverChosen) {
        if (!filmSaverChosen) return@LaunchedEffect
        val moved = withTimeoutOrNull(FILM_SAVER_WAIT_MS) { snapshotFlow {
            val ready = if (Wallpapers.isVideo()) homeVideo.frameReady else liveFilm.frameReady
            ready && filmCover.value > 0.99f
        }.first { it } }
        if (moved == null) {
            DiagLog.i("wallpaper film did not move for the screensaver; its own films instead")
            filmFailed = true
        }
    }
    // The plate over a stopped film, once its glass is ready; out as the film moves again.
    val filmStopped by animateFloatAsState(
        if (liveFilm.stopped) 1f else 0f,
        tween(if (liveFilm.stopped) 250 else 900, easing = Motion.EaseOut), label = "film-stopped",
    )
    // A photo screensaver over a picture wallpaper carries the picture on the same way: its shading
    // lifts and it slowly draws in from just as Home shows it (HomeBackground), and the photos move
    // on from it.
    val stillSaver = remember(vm.screensaverVisible, Wallpapers.screensaver, wallpaper) {
        if (wallpaper != Wallpapers.AUTO && vm.screensaverVisible && Wallpapers.screensaver == ScreensaverMode.Photos && focusedRow == 0 && overlay == Overlay.None && moving == null && Wallpapers.backdrop != null) {
            Wallpapers.screensaverPicture()
        } else null
    }
    val stillCarry = remember(stillSaver) { stillSaver?.let { SaverCarry.Still(it) } }
    LaunchedEffect(stillSaver) {
        if (stillSaver != null) {
            saverPush.snapTo(0f)
            saverImage = readLocalSaverPicture(appContext) { w, h -> Wallpapers.picture(stillSaver, w, h) }
            if (saverImage == null) {
                // The existing Home backdrop remains visible if its unshaded copy cannot be loaded.
                saverReveal.snapTo(0f)
                return@LaunchedEffect
            }
            coroutineScope {
                val pushing = if (reduced) null else launch { drawIn(saverPush) }
                val revealing = launch { saverReveal.animateTo(1f, tween(Motion.profile.carry, easing = Motion.Flow)) }
                // Covered by the next photo: nothing of it shows, so it stops drawing.
                snapshotFlow { stillCarry?.covered == true }.first { it }
                pushing?.cancel()
                revealing.cancel()
                saverReveal.snapTo(0f)
                saverPush.snapTo(0f)
                // A later slide now covers Home. Drop our reference, not the image still in a render pass.
                saverImage = null
            }
        } else if (saverImage != null && Wallpapers.moves()) {
            saverReveal.snapTo(0f)
            saverPush.snapTo(0f)
            saverImage = null
        } else if (saverImage != null) {
            // Back to Home: the picture settles back as the shading returns.
            coroutineScope {
                launch { saverPush.animateTo(0f, tween(Motion.profile.carry, easing = Motion.Follow)) }
                saverReveal.animateTo(0f, tween(Motion.profile.carry, easing = Motion.Follow))
            }
            saverImage = null
        }
    }
    // A reactive backdrop already lives beneath the shelf. Reuse it on Home only.
    // System Dream and a scrolled grid have no visible native layer to carry.
    val nativeResume = vm.screensaverVisible && desktopResume && MagicAppView.reactive(wallpaper) &&
        !Restricted.active && !vm.holidayPlaying && overlay == Overlay.None && moving == null &&
        focusedRow == 0 && scroll.value < 1f
    val carrying = filmSaver || stillSaver != null || nativeResume
    LaunchedEffect(carrying) {
        when {
            reduced -> toSaver.snapTo(if (carrying) 1f else 0f)
            carrying -> toSaver.animateTo(1f, tween(Motion.profile.carry, easing = Motion.Flow))
            // A key woke it: Home comes back at once and settles in, the way it went. At 380 ms the
            // apps' part of it (60% of the way) was over in a blink and read as a cut (issue #357).
            else -> toSaver.animateTo(0f, tween(if (Motion.profile == TvMotion.Light) 650 else Motion.profile.carry, easing = Motion.EaseInOut))
        }
    }
    // Light devices need a longer return for the clock. On Home's 650 ms ease-out
    // it was most of the way back in two or three frames (Xiaomi MiTV-MFTR0: 45-57 ms a frame as it
    // wakes) and leapt; out of the corner and back are one motion run both ways.
    LaunchedEffect(carrying) {
        when {
            reduced -> clockToSaver.snapTo(if (carrying) 1f else 0f)
            carrying -> clockToSaver.animateTo(1f, tween(Motion.profile.carry, easing = Motion.Flow))
            else -> clockToSaver.animateTo(0f, tween(CLOCK_BACK_MS, easing = Motion.EaseInOut))
        }
    }

    val launchNow by rememberUpdatedState(onLaunch)
    val movingNow by rememberUpdatedState(moving)

    fun focusApp(index: Int) {
        val app = apps.getOrNull(index.coerceIn(0, (apps.size - 1).coerceAtLeast(0))) ?: return
        runCatching { requester(app.key).requestFocus() }
    }

    // First focus once the apps are in; afterwards, put focus back wherever it was when an overlay closes.
    LaunchedEffect(vm.loaded, overlay) {
        if (!vm.loaded || overlay != Overlay.None) return@LaunchedEffect
        if (vm.homeResetPending) return@LaunchedEffect
        withFrameNanos { }
        val wanted = focusAfterOverlay
        focusAfterOverlay = null
        if (wanted != null) { focusedKey = wanted; pillFocused = false }
        val index = focusedIndex
        // A tile that went while the overlay was up (hidden, put in a folder, a folder ungrouped)
        // leaves focus where it was.
        if (restoreHeader || pillFocused) {
            val target = if (restoreHeader) headerAtLaunch else lastHeaderFocus
            restoreHeader = false
            runCatching { headerRequester(target).requestFocus() }
        }
        else focusApp(if (index >= 0) index else if (wanted != null) indexAfterOverlay else lastFocusedIndex)
    }
    // An invisible menu has no BackHandler and would leave the grid disabled.
    val refreshedOverlay = overlay.afterCatalogRefresh(apps, vm.folderApps)
    if (refreshedOverlay != overlay) LaunchedEffect(overlay, refreshedOverlay) {
        if (vm.overlay === overlay) vm.overlay = refreshedOverlay
    }
    // An app vanished from under the focus (uninstalled or hidden): take its neighbour.
    LaunchedEffect(apps) {
        if (focusedKey != null && focusedIndex < 0 && overlay == Overlay.None) {
            withFrameNanos { }
            focusApp(lastFocusedIndex)
        }
        // While moving, focus follows the app to its new slot.
        moving?.let { withFrameNanos { }; runCatching { requester(it).requestFocus() } }
    }
    // Moving starts from the menu, which is still on screen for a frame: focus the app once it is gone.
    LaunchedEffect(moving) {
        val key = moving ?: return@LaunchedEffect
        withFrameNanos { }
        runCatching { requester(key).requestFocus() }
    }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused, vm.homeResetPending, vm.loaded) {
        if (windowFocused && vm.homeResetPending && vm.loaded) {
            withFrameNanos { }
            dragged = false
            restoreHeader = false
            pillFocused = false
            focusApp(0)
            vm.homeResetPending = false
        }
    }

    BackHandler(enabled = overlay == Overlay.None && moving == null) {
        // tvOS: Back from inside the grid returns to the top row; Back on the top row starts the
        // screensaver. A grid scrolled by touch counts as being inside it.
        val scrolled = dragged && scroll.value > 1f
        dragged = false
        // Handled even when that is turned off: unhandled, Back would close Home itself.
        if (focusedRow > 0 || scrolled) focusApp(lastDock.value?.let { indicesByKey[it] }?.takeIf { it in 0 until dockIconCount } ?: (focusedIndex.coerceAtLeast(0) % columns))
        else if (AerialSettings.backStartsScreensaver) onStartScreensaver()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                if (gridEnabled && !Restricted.active && moving == null && !dragging && windowFocused &&
                    vm.resumed && !vm.screenOff && !vm.screensaverVisible && !vm.holidayPlaying &&
                    islandFocus.panelSession == null &&
                    app.orchard.tv.system.RemoteAppKeys.handle(appContext, e.nativeKeyEvent) { id ->
                        val chosen = (apps.asSequence() + vm.folderApps.values.asSequence().flatten())
                            .firstOrNull { it.key == id && it.folder == null && it.source == null && it.shortcut == null }
                        if (chosen != null) launchNow(chosen, null)
                        chosen != null
                    }) return@onPreviewKeyEvent true
                if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0 && gridEnabled &&
                    vm.resumed && !vm.screensaverVisible && moving == null &&
                    (e.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_DPAD_UP || e.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_MENU)) {
                    iconWakeSequence++
                }
                // The remote takes the grid back from the finger: scroll follows focus again.
                // Back leaves it to BackHandler, which needs to know the grid was dragged
                // (gesture navigation sends Back as a key too).
                if (e.nativeKeyEvent.keyCode != NativeKeyEvent.KEYCODE_BACK) dragged = false
                // Moving takes the remote here rather than on the moving tile: the tile does not
                // always get focus back when the menu closes, and focus then landed on the first
                // tile, which moved focus instead of the app (#58).
                if (moving != null) {
                    val code = e.nativeKeyEvent.keyCode
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent code != NativeKeyEvent.KEYCODE_HOME
                    when (code) {
                        NativeKeyEvent.KEYCODE_DPAD_LEFT -> vm.moveBy(-1)
                        NativeKeyEvent.KEYCODE_DPAD_RIGHT -> vm.moveBy(1)
                        NativeKeyEvent.KEYCODE_DPAD_UP -> vm.moveBy(-columns)
                        NativeKeyEvent.KEYCODE_DPAD_DOWN -> vm.moveBy(columns)
                        NativeKeyEvent.KEYCODE_BACK, NativeKeyEvent.KEYCODE_DPAD_CENTER,
                        NativeKeyEvent.KEYCODE_ENTER, NativeKeyEvent.KEYCODE_NUMPAD_ENTER -> vm.endMove()
                        else -> return@onPreviewKeyEvent false
                    }
                    return@onPreviewKeyEvent true
                }
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val key = e.nativeKeyEvent
                if (gridEnabled && key.keyCode in NativeKeyEvent.KEYCODE_DPAD_UP..NativeKeyEvent.KEYCODE_DPAD_RIGHT)
                    tempo.direction(key.eventTime, key.repeatCount > 0)
                if (repeatedHomePanelKey(key.keyCode, key.repeatCount, firmwareInputPanel)) return@onPreviewKeyEvent true
                when (key.keyCode) {
                    NativeKeyEvent.KEYCODE_MENU -> {
                        if (kidsLock != null) {
                            // A quiz owns Menu for replay. Never send it to the underlying desktop.
                            return@onPreviewKeyEvent overlay is Overlay.Pin ||
                                (kidsLock as? app.orchard.tv.settings.KidsLock.Break)?.untilMs != Long.MAX_VALUE
                        }
                        // On an app tile, Menu opens that app's menu (AppTile): remotes whose held
                        // OK never reads as held had no other way to it (issue #28). Control
                        // Center stays one press up, on the status pill, where Menu still opens it.
                        if (overlay == Overlay.None && !pillFocused && focusedIndex >= 0) return@onPreviewKeyEvent false
                        // Inside a folder, Menu is the focused app's, as on Home.
                        if (overlay is Overlay.Folder) return@onPreviewKeyEvent false
                        app.orchard.tv.system.Sounds.menu()
                        vm.overlay = if (overlay is Overlay.ControlCenter) Overlay.None else Overlay.ControlCenter()
                        true
                    }
                    NativeKeyEvent.KEYCODE_SETTINGS -> {
                        // The remote's gear key reaches Home where no firmware answers it: a stock
                        // Android TV launcher opens the settings on it, and with Aerial as Home it did
                        // nothing (Riviera RLED-GLT32TPQ10, MediaTek, Android 14, issue #1190).
                        // Kids and Elders mode keeps the settings shut, as Control Center does.
                        if (kidsLock != null || Restricted.active) return@onPreviewKeyEvent true
                        vm.verifyParentIfConfigured {
                            LaunchFallback.arm(SystemProbe.settingsFallbacks(appContext))
                            onOpen(SystemProbe.settingsIntent(appContext))
                        }
                        true
                    }
                    NativeKeyEvent.KEYCODE_TV_INPUT -> {
                        // Kids and Elders mode switches only to the inputs it shows, as tiles.
                        if (Restricted.active && !firmwareInputPanel) return@onPreviewKeyEvent true
                        // TCL's firmware opens its own input panel on this key; answering it here
                        // as well drew both panels at once (TCL MT5879, PR #334).
                        if (firmwareInputPanel) return@onPreviewKeyEvent false
                        vm.overlay = if (vm.sources.isEmpty() && SystemProbe.openInputPicker(appContext)) Overlay.None
                        else Overlay.ControlCenter(CcPage.Inputs)
                        true
                    }
                    else -> false
                }
            },
    ) {
        val reduced = LocalReducedMotion.current
        val staticGlass = reduced || ResourceBudget.current.staticGlass(androidx.compose.ui.platform.LocalView.current.isHardwareAccelerated)
        val clockPosition = if (Restricted.active) 2 else AerialSettings.clockPosition
        val settingsPosition = AerialSettings.settingsIconPosition
        val homeAvatar = AerialSettings.homeAvatar.takeIf { !elderHome && AerialSettings.showHomeAvatar }
        val islandClock = remember(clockPosition, islandOptions.enabled) {
            if (islandOptions.enabled) IslandClockBounds() else null
        }
        val rows = (apps.size + columns - 1) / columns
        // A column change must not collapse the selected two-row Dock when the last row empties.
        val oneRow = if (Restricted.active) elderHome || rows <= 1 else AerialSettings.oneRowHome
        // In two rows the second is on screen already: down to it stays on the shelf, under the
        // same picture and plate, and only the row after it goes into the grid (issue #633: the
        // grid's frosted picture flashed up on the way to an app in the second row).
        // Only all-names mode adds a caption band to the plate. Selected-only keeps the
        // original compact Dock; its focused caption appears outside the plate/in the grid.
        val plateNames = AerialSettings.showAllNames
        val peek = !Restricted.active && AerialSettings.peekNextRow
        val hasPlate = Restricted.active || AerialSettings.homePlate
        val largeClock = elderHome || AerialSettings.largeClock
        val iconIdleAlpha by homeIconAlpha(vm.resumed,iconWakeSequence)
        val metrics = rememberGridMetrics(maxWidth,maxHeight,columns,oneRow,plateNames,peek,hasPlate,
            largeClock,clockPosition,apps.size)
        val viewportRow by remember(rowState, metrics) {
            derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy<Int>()) {
                metrics.viewportRow(rowState.value)
            }
        }
        val inGrid = viewportRow >= metrics.shelfRows
        val dockSize = AerialSettings.homeDockSize
        val iconShape = AerialSettings.iconShape
        val collapsePx = with(density) { metrics.collapse.toPx() }
        // Rows below the shelf fade in only once Home scrolls to them.
        val hiddenFrom = when {
            !oneRow -> columns * 2
            !peek -> columns
            else -> Int.MAX_VALUE
        }

        // Into the grid as from one row: the first row whole at the top. Two rows go in a row
        // further down, from the second shelf row to the third, so they scroll a row less; scrolled
        // for the focused row itself, they opened on the first row cut in half under the pill.
        val target = with(density) { metrics.scrollFor(if (inGrid) viewportRow - (metrics.shelfRows - 1) else 0, rows).toPx() }
        val lift by homeShelfLift(metrics, viewportRow > 0 && !inGrid)
        val entryDistance = collapsePx.coerceAtLeast(1f)
        val maxScroll = with(density) { metrics.scrollFor(rows - metrics.shelfRows, rows).toPx() }.coerceAtLeast(0f)
        val gridSettled = {
            !dragging && !scroll.isRunning &&
                (dragged || kotlin.math.abs(scroll.value - target.coerceIn(0f, maxScroll)) < 1f)
        }
        // Only the parent scrolls through the entire list. Once the shelf has disappeared
        // its children must not all observe every pixel of a deeper row transition.
        val revealedRows = remember(scroll, collapsePx) {
            derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy<Float>()) {
                gridRowOpacity(scroll.value, collapsePx)
            }
        }
        val shelfScroll = remember(scroll, collapsePx) {
            derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy<Float>()) {
                scroll.value.coerceAtMost(collapsePx)
            }
        }
        LaunchedEffect(maxScroll) { scroll.updateBounds(0f, maxScroll) }
        val scrolledPastShelf by remember(scroll, collapsePx) { derivedStateOf { scroll.value > collapsePx / 2 } }
        // Remote navigation already knows the destination. Avoid a second whole-home
        // state transition half way down. Touch/drag and the return still follow position.
        val stripRequester = remember { FocusRequester() }
        val showAlbum = wallpaper==FamilyAlbum.ID && !Restricted.active && !AerialSettings.homeAppearanceLocked &&
            remember(Wallpapers.pictureVersion){ FamilyAlbum.panorama(appContext) }
        var browsingAlbum by remember(showAlbum,gridEnabled) { mutableStateOf(false) }
        val pastShelf = (inGrid && !dragging && !dragged) || scrolledPastShelf
        val showNetworkMetric = !elderHome && AerialSettings.showNetworkSpeed
        val capacityDisplay = if (elderHome) DeviceCapacityDisplay.Off else AerialSettings.deviceCapacityDisplay
        // Don't create two new collectors and reread system counters on every quick
        // Down/Up pair. Keep the sample interval through a single row transition.
        // Background, locked and covered windows still stop immediately.
        val metricsAllowed = (showNetworkMetric || capacityDisplay != DeviceCapacityDisplay.Off) &&
            vm.resumed && !vm.screenOff && overlay == Overlay.None &&
            !vm.screensaverVisible && kidsLock == null && !elderHome
        val metricsOnShelf = viewportRow == 0 && !pastShelf
        // Only the sampling coroutines read this gate. A delayed stop must not
        // recompose the grid when the row animation has already settled.
        val sampleStatusMetrics = remember(metricsAllowed) { mutableStateOf(metricsAllowed && metricsOnShelf) }
        if (metricsAllowed) LaunchedEffect(sampleStatusMetrics, metricsOnShelf) {
            if (!metricsOnShelf) delay(680L)
            sampleStatusMetrics.value = metricsOnShelf
        }
        val capacity = if (capacityDisplay != DeviceCapacityDisplay.Off)
            rememberDeviceCapacity(sampleStatusMetrics, capacityDisplay == DeviceCapacityDisplay.Detailed) else null
        val availableMemory = capacity.takeIf { capacityDisplay == DeviceCapacityDisplay.Compact }
        val detailedCapacity = capacity.takeIf { capacityDisplay == DeviceCapacityDisplay.Detailed }
        val netKindBadge = !elderHome && !Restricted.active &&
            (vm.network.kind == NetKind.Wifi || vm.network.kind == NetKind.Ethernet)
        val vpnBadge = !elderHome && !Restricted.active && vm.network.vpn
        val netBadgeWidths = buildList {
            if (netKindBadge) add(HomeNetworkKindMetricWidth)
            if (vpnBadge) add(HomeVpnMetricWidth)
        }
        val baseHeader = homeHeaderLayout(metrics,maxWidth,showNetworkMetric,availableMemory != null,
            netBadgeWidths, shortcuts.size,homeAvatar != null,elderHome,hasPlate,clockPosition,islandFocus.hasContent,
            settingsPosition,oneRow,clockPosition == 2 && Landscapes.quiet(wallpaper))
        val stripFloor=minOf(baseHeader.islandFloor.value,332f).toInt().coerceAtLeast(125)
        val (stripW,stripH)=FamilyStrip.size(stripFloor,islandFocus.hasContent || !oneRow)
        val stripY=stripFloor-stripH-4
        val headerLayout=if(showAlbum && clockPosition==0){
            val limit=(stripY-5).dp
            baseHeader.copy(islandFloor=limit,clockFloor=limit-if(baseHeader.reserveIsland)56.dp else 0.dp)
        }else baseHeader
        val decay = rememberSplineBasedDecay<Float>()
        val load = remember { TvMotion.Load() }
        val auto = AerialSettings.effects == app.orchard.tv.settings.Effects.Auto
        LaunchedEffect(target, dragged, reduced) {
            if (dragged) return@LaunchedEffect
            if (reduced) scroll.snapTo(target)
            else {
                // Restart at the current offset on reversal. Keep short hops snappy.
                val remaining = kotlin.math.abs(target - scroll.value)
                val crossing = target == 0f || scroll.value < entryDistance
                val now = android.os.SystemClock.uptimeMillis()
                val rapid = tempo.rapid(now)
                if (remaining < .5f) scroll.snapTo(target)
                else {
                    // Observe both phases. A short crossing may supply too few frame
                    // intervals on its own to notice a struggling renderer.
                    val busy = auto && load.busy(now)
                    val ms = if (crossing) Motion.profile.dockTravel(remaining / entryDistance, rapid, busy)
                        else Motion.profile.rowTravel(rapid || busy)
                    var frame = 0L
                    scroll.animateTo(target, tween(ms, easing = if (crossing) Motion.ShelfTravel else Motion.Follow)) {
                        if (auto) {
                            val tick = android.os.SystemClock.elapsedRealtimeNanos()
                            if (frame != 0L) load.observe(tick - frame, android.os.SystemClock.uptimeMillis())
                            frame = tick
                        }
                    }
                }
            }
        }

        // The folder open, or under its app's menu.
        val openFolder = (overlay as? Overlay.Folder)?.id ?: (overlay as? Overlay.AppMenu)?.inFolder
        val folderOpen = openFolder != null
        val controlOverlay = overlay is Overlay.ControlCenter || overlay == Overlay.Power
        val statusPillsAlpha by animateFloatAsState(
            if (controlOverlay || inGrid || pastShelf || (!Restricted.active && viewportRow > 0)) 0f else 1f,
            if (reduced) snap() else tween(Motion.profile.header, easing = Motion.Follow),
            label = "status-pills",
        )
        val compactClockAlpha by animateFloatAsState(
            if (viewportRow > 0 && !controlOverlay) 0f else 1f,
            if (reduced) snap() else tween(Motion.profile.header, easing = Motion.Follow),
            label = "compact-clock",
        )
        // The folder and Control Center each own a single low-resolution glass layer.
        // Full-screen settings already have an opaque backing. Cover Home at entry instead of
        // drawing its wallpaper and tiles underneath another full-screen fade.
        val clockPreview = if (overlay is Overlay.Wallpaper) LocalRemotePickerHost.current.desktopPreview as? ClockMaterial else null
        val previewingClock = clockPreview != null
        val clockMaterial = clockPreview ?: AerialSettings.clockMaterial
        val staticFinish = staticGlass || AerialSettings.lite
        val settingsOpaque = overlay.usesSettingsBackground && !previewingClock
        val backdropFrost by animateFloatAsState(
            if (folderOpen) 1f else 0f,
            if (reduced) snap() else tween(Motion.profile.focus, easing = Motion.Follow), label = "backdrop-frost",
        )
        // The UI render node already retains Home's commands. Re-recording a second full-screen
        // layer on every opening competed with the panel's first frames on TCL MT5879.
        // The locked boot window can already have a picture before the unlocked wallpaper decodes.
        // Keep it in the first Compose frames for that same selection so the hand-off has no blank.
        val magic = MagicAppView.reactive(wallpaper)
        val sceneMist = remember(wallpaper) { mutableStateOf<ImageBitmap?>(null) }
        val islandWindow = windowFocused || islandFocus.panelSession != null || islandFocus.returningFromPanel
        val islandEligible = islandOnHome(vm.resumed, islandWindow, !gridEnabled || moving != null,
            vm.screensaverVisible, Restricted.active, vm.loaded)
        val isVinyl = wallpaper == app.orchard.tv.system.Landscapes.VINYL
        val wallPlayer = if (wallpaper == Landscapes.BLOCKS && islandEligible && islandOptions.enabled &&
            islandOptions.music && !vm.screenOff && !vm.holidayPlaying) {
            remember { mutableStateOf<String?>(null) }
        } else null
        val vinylCover = if (isVinyl && islandEligible && islandOptions.enabled && islandOptions.music &&
            !vm.screenOff && !vm.holidayPlaying) {
            remember { mutableStateOf<android.graphics.Bitmap?>(null) }
        } else null
        // A fast focus move often changes the icon before its backdrop is available.
        // Only recompose the whole desktop when the fallback picture actually changes.
        val focusedPicture by remember(apps, focusIndex) {
            derivedStateOf { (apps.getOrNull(focusIndex.value) ?: apps.firstOrNull())?.art?.backdrop }
        }
        // The magic view covers the fallback on the shelf. Reading focusedPicture here on
        // each key previously started a hidden 450 ms dissolve and rebuilt glass bitmaps.
        // Re-enable it before the grid starts moving, or as soon as a panel needs its frost.
        val atTop by remember(scroll) { derivedStateOf { scroll.value < 1f } }
        val coveredShelf = magic && !inGrid && atTop && !dragging && moving == null &&
            overlay == Overlay.None && !vm.screensaverVisible && !vm.holidayPlaying &&
            !liveFilm.stopped && filmStopped <= 0.001f
        // An opaque low-res sample comes from the scene that was visible on the shelf.
        // In particular do not observe the newly selected grid app or start a dissolve
        // for every vertical key. A first-frame fallback lasts only until the sample arrives.
        val originalPicture = when {
            coveredShelf -> null
            magic -> sceneMist.value ?: focusedPicture
            Wallpapers.followsTile(wallpaper) -> focusedPicture
            else -> Wallpapers.backdrop ?: bootCover?.takeIf { it.first == wallpaper }?.second ?: focusedPicture
        }
        // Reuse the bounded glass texture. Never blur a second full-size bitmap.
        val homePicture = if (!coveredShelf && Wallpapers.blurStill && Wallpapers.isPhotoBackground(wallpaper))
            Wallpapers.frosted ?: originalPicture else originalPicture
        // Reactive wallpapers use the opaque glow baked by TileArt, not a film.
        // Pause alone stops invalidations but leaves the full native display list
        // replaying underneath every grid frame. Cull only after complete coverage.
        val reactiveLayer = magic && !vm.holidayPlaying &&
            !liveFilm.stopped && filmStopped <= 0.001f &&
            (familyMagic || Wallpapers.backdrop == null || Wallpapers.frosted == null)
        val poster = if (movingWallpaper) Wallpapers.selectionFilmFrost ?: homePicture else homePicture
        val colorMode = AerialSettings.clockTextColor.let { if (magic && it == DesktopText.AUTO) { if (wallpaper == Landscapes.DUO) 1 else 0 } else it }
        val headerBounds = remember(clockPosition, colorMode, showNetworkMetric, capacityDisplay, shortcuts, Landscapes.story(wallpaper), elderHome, AerialSettings.showHomeTime,
            AerialSettings.showHomeDate, AerialSettings.showHomeGreeting, AerialSettings.showWeather, vm.network.kind, vm.network.vpn) {
            if (colorMode == DesktopText.AUTO || Landscapes.story(wallpaper)) HeaderBounds {
                !vm.screensaverVisible && clockToSaver.value == 0f && scroll.value < 1f
            } else null
        }
        // Observe just the already-cropped wallpaper. Scene generators with no
        // readable poster retain their authored contrast instead of sampling an app.
        val inks = headerInk(colorMode, headerBounds, clockPosition, poster, wallpaper, movingWallpaper, liveFilm)
        val textInk = Color(inks.main)

        val dragState = rememberDraggableState { delta ->
            dragged = true
            scope.launch(start = CoroutineStart.UNDISPATCHED) { scroll.snapTo(scroll.value - delta) }
        }
        // A moving wallpaper's film, under everything; it moves only on the shelf with nothing
        // over it (in two rows the second row too, which is on screen over the same film, issue
        // #810); the owner's videos there only once Home is still unless set to keep moving.
        // Beside Home rather than in it: Home is not drawn (alpha 0) under a whole frost or once
        // its picture stands in under Control Center, and a SurfaceView in a layer that is not
        // drawn cuts no hole in the window, so the paused film showed as the window's black
        // (Xiaomi MiTV-MFTR0, the aerial wallpaper under Control Center).
        val filmMoves = vm.filmFront && !vm.screenOff && (overlay == Overlay.None || controlOverlay ||
            overlay is Overlay.AppMenu || overlay is Overlay.Pin) && !vm.screensaverVisible &&
            (AerialSettings.gridFrostClear || (!pastShelf && !inGrid)) && moving == null
        val sourceInput = if (Wallpapers.followsTile(wallpaper)) null else Wallpapers.sourceInput
        // Nothing over Home blurs it: a paused film stays (why: at LiveWallpaper below).
        val filmStandsIn = overlay == Overlay.None || controlOverlay || overlay is Overlay.Wallpaper ||
            overlay is Overlay.WallpaperPicker || (overlay is Overlay.AppMenu && overlay.inFolder == null)
        // An opaque photo/clock saver stays in this window and covers a paused wallpaper.
        // It needs no second decoder, so return can reuse the already rendered surface.
        val waitingForSaverPoster = !saverHasDecoder && (Wallpapers.screensaver == ScreensaverMode.Aerial ||
            Wallpapers.screensaver == ScreensaverMode.Videos || desktopResume && movingWallpaper)
        // A burst suspends playback without tossing the surface or affecting a screensaver.
        val watchVideo = movingWallpaper && filmMoves && !vm.screensaverVisible && !filmSaver &&
            overlay == Overlay.None && AerialSettings.smartPlayback
        var holdVideo by remember(wallpaper, watchVideo, focusIndex) { mutableStateOf(false) }
        LaunchedEffect(wallpaper, watchVideo, focusIndex) {
            if (!watchVideo) return@LaunchedEffect
            // Observe actual tile changes, not key-up, clock updates or the idle timer.
            snapshotFlow { focusIndex.value }.collectLatest { index ->
                val fast = index >= 0 && tempo.rapid(android.os.SystemClock.uptimeMillis())
                if (fast || holdVideo) {
                    holdVideo = true
                    kotlinx.coroutines.delay(580L)
                    holdVideo = false
                }
            }
        }
        val retainForSaver = vm.screensaverVisible && (saverRetainsWallpaper(Wallpapers.screensaver) || waitingForSaverPoster)
        when {
            vm.holidayPlaying -> Unit
            magic -> ReactiveHomeWallpaper(
                wallpaper, clockPosition, metrics, apps, focusIndex, reduced, vinylCover, wallPlayer, headerBounds, sceneMist,
                canCover = reactiveLayer && homePicture != null && overlay == Overlay.None &&
                    !vm.screensaverVisible && moving == null,
                covered = remember(shelfScroll, collapsePx, toSaver) {
                    derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy<Boolean>()) {
                        gridFrostOpacity(shelfScroll.value, collapsePx, toSaver.value) >= 1f
                    }
                },
                playing = vm.resumed && !vm.screenOff && (!vm.screensaverVisible || nativeResume) &&
                    overlay == Overlay.None && (AerialSettings.gridFrostClear || (!inGrid && atTop)) && moving == null,
            )
            wallpaper == Wallpapers.LIVE -> LiveWallpaper(
                behindApp = !vm.filmFront && !vm.wallpaperTransientPause && !vm.screensaverVisible && !vm.screenOff,
                moving = filmMoves && !holdVideo,
                releaseForPicker = overlay is Overlay.WallpaperPicker,
                keep = (vm.filmFront || vm.wallpaperTransientPause) && (!vm.screensaverVisible || filmSaver || retainForSaver),
                retainPaused = holdVideo || vm.screenOff || retainForSaver || vm.wallpaperTransientPause || overlay != Overlay.None && !controlOverlay,
                cover = filmCover,
                hold = filmSaver && vm.filmFront && !vm.screenOff,
                // Control Center, Personalize and an app's menu on Home leave Home sharp (dimmed,
                // above the sheet, beside the menu): the paused film stays. Swapped for its picture
                // there, the background jumped (another plane and processing; a key frame a second
                // off where the exact frame did not decode, Xiaomi MiTV-MFTR0 and TCL MT5879); the
                // menu flashed so as it opened (the owner, MFTR0). In a folder Home is frosted.
                standIn = filmStandsIn,
                panel = overlay != Overlay.None,

                otherFormatSaver = vm.screensaverVisible && Wallpapers.screensaver == ScreensaverMode.Aerial,
                lastInputAt = { vm.lastInputAt },
                gridSettled = gridSettled,
                live = liveFilm,
            )
            // Anew for each choice, so another of the owner's videos does not keep the last one's player.
            Wallpapers.isVideo(wallpaper) -> key(wallpaper, Wallpapers.playlistTurn) {
                VideoWallpaper(
                    moving = filmMoves && !holdVideo,
                    releaseForPicker = overlay is Overlay.WallpaperPicker,
                    retainPaused = holdVideo || vm.screenOff || retainForSaver || vm.wallpaperTransientPause || overlay != Overlay.None && !controlOverlay,
                    keep = (vm.filmFront || vm.wallpaperTransientPause) && (!vm.screensaverVisible || filmSaver || retainForSaver),
                    hold = filmSaver && vm.filmFront && !vm.screenOff,
                    home = homeVideo,
                    standIn = filmStandsIn,
                    lastInputAt = { vm.lastInputAt },
                    gridSettled = gridSettled,
                    cover = filmCover,
                    behindApp = !vm.filmFront,
                )
            }
            sourceInput != null -> SourceWallpaper(sourceInput, show = vm.resumed && !vm.screensaverVisible, cover = filmCover)
        }
        Box(
            Modifier
                .fillMaxSize()
                .draggable(
                    dragState,
                    Orientation.Vertical,
                    enabled = gridEnabled && rows > 1,
                    onDragStarted = { dragging = true },
                    onDragStopped = { velocity ->
                        try {
                            if (!reduced) scroll.animateDecay(-velocity, decay)
                        } finally {
                            dragging = false
                        }
                    },
                )
                // On a touchscreen, a tap on bare wallpaper reveals idle controls without activating them.
                .pointerInput(gridEnabled) {
                    detectTapGestures {
                        if (movingNow != null) vm.endMove()
                        else if (gridEnabled && vm.resumed && !vm.screensaverVisible && AerialSettings.settingsIconVisibility != 0)
                            iconWakeSequence++
                    }
                }
                .graphicsLayer {
                    // Under the frost once it is whole, Home is not drawn at all: on MFTR0 the
                    // picture, plate and tiles cost the GPU as much again as the panel over them.
                    alpha = if (backdropFrost > 0.999f || settingsOpaque) 0f else 1f
                }
        ) {
            // The glass plate under the top row (tvOS 26), the row's full width however few apps
            // there are, which sit at its left: sized to three apps it read as a stray panel (#284).
            // In two rows it holds both: under the top row alone, the second sat beside it on the
            // bare wallpaper, as if left off the shelf.
            val plate = if (apps.isEmpty() || !hasPlate) null else with(density) {
                Rect(
                    metrics.dockInset.toPx(),
                    metrics.plateTop.toPx(),
                    metrics.dockRight.toPx(),
                    (metrics.plateTop + metrics.plateHeight).toPx(),
                )
            }
            val shelfFocused = gridEnabled && !browsingAlbum && !pillFocused && !settingsFocused && !inGrid &&
                moving == null && !dragging && windowFocused && vm.resumed &&
                !vm.screenOff && !vm.screensaverVisible && islandFocus.panelSession == null
            val dockWave = if (plate != null && AerialSettings.dockWaveEnabled) {
                val visible = shelfFocused
                val tileWidth = with(density) { metrics.tileW.toPx() }
                val center = remember(metrics, density) {
                    Animatable(with(density) { (metrics.margin + metrics.tileW / 2).toPx() })
                }
                val amount = remember(center) { Animatable(0f) }
                // Read focus in the effect and the animation values in the plate draw phase.
                LaunchedEffect(focusIndex, center, dockIconCount, visible, staticGlass) {
                    snapshotFlow { focusIndex.value.takeIf { visible && it in 0 until dockIconCount } }
                        .collectLatest { index ->
                            val height = if (index == null) 0f else 1f
                            val started = android.os.SystemClock.uptimeMillis()
                            coroutineScope {
                                // collectLatest cancels both the animation and this one-shot idle timeout.
                                if (index != null) {

                                    val target = with(density) {
                                        (metrics.slot(index, true).first + metrics.tileW / 2 + (if (staticGlass) 0.dp else metrics.focusedShift(index))).toPx()
                                    }
                                    if (staticGlass || amount.value < 0.05f) center.snapTo(target)
                                    else launch {
                                        center.animateTo(target, tween(Motion.profile.follow(tempo.rapid(started)), easing = Motion.Follow))
                                    }
                                }
                                if (staticGlass || !visible) amount.snapTo(height)
                                else if (amount.value != height) {
                                    amount.animateTo(height, tween(Motion.profile.focus, easing = Motion.Follow))
                                }
                            }
                            if (index != null) {
                                delay((DockSize.WAVE_HOLD_MS - (android.os.SystemClock.uptimeMillis() - started)).coerceAtLeast(0L))
                                if (staticGlass) amount.snapTo(0f)
                                else amount.animateTo(0f, tween(DockSize.WAVE_FADE_MS, easing = Motion.EaseOut))
                            }
                        }
                }
                remember(center, amount, tileWidth) { DockWaveState(center.asState(), amount.asState(), tileWidth) }
            } else null
            // Another wallpaper chosen: nothing shows through until the new one has a frame.
            LaunchedEffect(wallpaper) { filmCover.snapTo(0f) }
            // The aerial film's own glass for the grid: the one playing or stopped, else the one
            // the picture was taken from.
            val pictureClip = remember(Wallpapers.backdrop) { Wallpapers.livePictureSpot()?.first }
            val clip = if (wallpaper == Wallpapers.LIVE) {
                (liveFilm.film?.id ?: pictureClip)?.takeIf { Wallpapers.selectedAerialId == null || it == Wallpapers.selectedAerialId }
            } else null
            LaunchedEffect(clip) { Wallpapers.showClipGlass(clip) }
            val clipGlass = Wallpapers.clipGlass?.takeIf { it.first == clip }?.second
            val stableFilmGlass = Wallpapers.selectionFilmFrost
            val videoGrid = if (Wallpapers.isVideo(wallpaper)) stableFilmGlass ?: Wallpapers.videoGridFrost else null
            val shelfFrost = (if (movingWallpaper) stableFilmGlass else Wallpapers.frosted)
                .takeIf { !Wallpapers.followsTile(wallpaper) && Wallpapers.backdrop != null }
            val finish = if (plate == null || staticGlass || movingWallpaper || AerialSettings.plateStyle != 1) null
                else remember(metrics, apps, density, dockIconCount) {
                    with(density) {
                        DockFinish(metrics.tileW.toPx(), List(dockIconCount) { index ->
                            val x = (metrics.slot(index, true).first - metrics.dockInset + metrics.tileW / 2).toPx()
                            DockReflection(x, apps[index].art.tint.toArgb())
                        })
                    }
                }
            HomeBackground(
                finish = finish,
                // The chosen wallpaper; in "Follow App" mode, light from the focused app.
                backdrop = homePicture,
                reactiveLayer = reactiveLayer,
                frosted = shelfFrost,
                plate = if (previewingClock) null else plate,
                scroll = { if (previewingClock) 0f else shelfScroll.value },
                collapse = collapsePx,
                cover = {
                    val ready = when {
                        Wallpapers.isVideo() -> homeVideo.frameReady
                        Wallpapers.selectedId == Wallpapers.LIVE -> liveFilm.frameReady
                        else -> true
                    }
                    if (magic && !vm.holidayPlaying) 1f
                    else if (ready && wallpaper != Wallpapers.AUTO) filmCover.value else 0f
                },
                // An input's picture gets the shade a picture has; in the grid it gives way to the
                // glass, as any wallpaper does (it cannot be blurred). Not a film, moving or not
                // (the owner, 2026-10-29): since the aerial wallpaper keeps moving under keys
                // it was still shaded here, a full-screen draw each frame
                // (Xiaomi MiTV-MFTR0: GPU 9.8 -> 6.9 ms a frame moving focus over the film).
                shadeMoving = sourceInput != null,
                filmStopped = { filmStopped },
                toSaver = { toSaver.value },
                filmGlass = stableFilmGlass.takeIf { movingWallpaper && Wallpapers.backdrop != null },
                saverImage = saverImage,
                saverReveal = { saverReveal.value },
                saverPush = { saverPush.value },
                lift = { lift },
                wallpaper = wallpaper,
                glassAwaitsStop = wallpaper == Wallpapers.LIVE && clipGlass == null,
                gridGlass = videoGrid ?: clipGlass,
                onVideoDockTint = bindDockVideoTint.takeIf { islandOptions.enabled || AerialSettings.largeAppTitle },
                dockWave = dockWave,
            )

            if (vm.resumed && !vm.screenOff && !vm.screensaverVisible && !vm.holidayPlaying &&
                overlay == Overlay.None && moving == null && !pastShelf && !inGrid) {
                if (!magic && Landscapes.weatherEligible(wallpaper)) {
                    LandscapeOverlay(wallpaper, reduced || dragging || !atTop, clockPosition) { vm.lastInputAt }
                }
            }
            // Below the first page the clip stops moving. Only the translation layer
            // needs per-pixel scroll updates there, not the parent drawing the clip.
            val clipLimit by remember(metrics, scroll, density.density) {
                derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy<Float>()) {
                    (metrics.track.limit(scroll.value / density.density) - 3f) * density.density
                }
            }
            Box(Modifier.fillMaxSize().drawWithContent {
                val amount = if (previewingClock || !AerialSettings.showDockInputs) 0f else DockSize.footer(shelfScroll.value / collapsePx.coerceAtLeast(1f))
                if (amount <= 0f) drawContent() else {
                    val limit = clipLimit
                    clipRect(bottom = size.height + (limit - size.height) * amount) { this@drawWithContent.drawContent() }
                }
            }.graphicsLayer { translationY = if (previewingClock) 0f else -scroll.value.roundToInt().toFloat() }) {
                val headerFade = Modifier.graphicsLayer {
                    alpha = if (previewingClock) 1f else 1f - (shelfScroll.value / collapsePx * 1.6f).coerceIn(0f, 1f)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
                if (Restricted.active) {
                    FamilyClock(clockNow, elderHome, metrics.plateTop - metrics.shelfLift, textInk,
                        Modifier.align(Alignment.TopCenter).then(headerFade))
                } else when (clockPosition) {
                    0 -> {
                        val fitClock = showAlbum || headerLayout.reserveIsland || !oneRow || headerLayout.shortDockMetrics || detailedCapacity != null || AerialSettings.largeAppTitle
                        var clockHeight by remember { mutableIntStateOf(0) }
                        val room = with(density) { (headerLayout.clockFloor - headerLayout.leftClockTop).toPx() }
                        val scale = if (fitClock && clockHeight > 0) (room / clockHeight).coerceIn(0.1f, headerLayout.clockScale) else headerLayout.clockScale
                        val greetingLabel = if (headerLayout.alignWithGreeting) Modifier.onGloballyPositioned { coordinates ->
                            if (viewportRow == 0 && !pastShelf) {
                                val bounds = coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = false)
                                if (!bounds.isEmpty && scroll.value < 1f) headerLayout.greetingCenterPx.intValue = bounds.center.y.roundToInt()
                            }
                        } else Modifier
                        CleanStyleClock(
                            clockNow = clockNow, alignment = Alignment.Start, ink = textInk, inlineAvatar = homeAvatar,
                            material = clockMaterial, staticFinish = staticFinish,
                            bounds = headerBounds,
                            greetingLabel = greetingLabel,
                            greetingMaxWidth = if (headerLayout.alignWithGreeting) (headerLayout.greetingRoom / headerLayout.clockScale).coerceAtMost(330.dp) else 330.dp,
                            modifier = Modifier.align(Alignment.TopStart)
                                .padding(horizontal = metrics.headerMargin).padding(top = headerLayout.leftClockTop)
                                .then(if (fitClock) Modifier.onSizeChanged { clockHeight = it.height } else Modifier)
                                .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
                                .then(headerFade)
                                .then(islandClock?.run { Modifier.trackIslandClock(IslandClockPart.Block) } ?: Modifier),
                            toSaver = { clockToSaver.value },
                            detailedCapacity = detailedCapacity,
                        )
                    }
                    2 -> {
                        CleanStyleClock(clockNow = clockNow, alignment = Alignment.CenterHorizontally, scale = headerLayout.clockScale,
                            weatherWidth = if (wallpaper == Landscapes.LETTER)
                                Landscapes.LETTER_WEATHER_WIDTH.dp / headerLayout.centerFit else Dp.Infinity,
                            material = clockMaterial, staticFinish = staticFinish,
                            essentialsOnly = elderHome, ink = textInk, inlineAvatar = homeAvatar,
                            bounds = headerBounds,
                            detailedCapacity = detailedCapacity,
                            modifier = Modifier.align(Alignment.TopCenter)
                                .padding(horizontal = centeredClockInset(metrics.headerMargin, settingsPosition, shortcuts.size))
                                .padding(top = headerLayout.centerClockTop)
                                .onSizeChanged { headerLayout.centerClockHeight.intValue = it.height }
                                .graphicsLayer { scaleX = headerLayout.centerFit; scaleY = headerLayout.centerFit; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f) }
                                .then(headerFade)
                                .then(islandClock?.run { Modifier.trackIslandClock(IslandClockPart.Block) } ?: Modifier),
                            toSaver = { clockToSaver.value })
                    }
                }
                // The first two focus rows share a working set. Do not cancel it and
                // launch a new cache scan on every Down/Up pair.
                if (apps.size > columns && vm.resumed && !vm.screenOff && !vm.screensaverVisible) {
                    HomeIconWarmup(apps, rowState, metrics, staticGlass, focusIndex, { vm.lastInputAt }) {
                        gridEnabled && !inGrid && !pastShelf && !dragging && !scroll.isRunning &&
                            moving == null && !vm.holidayPlaying && vm.resumed && !vm.screenOff &&
                            !vm.screensaverVisible
                    }
                }
                if (!previewingClock) FocusedShelfDecoration(
                    apps, focusIndex, metrics, pillFocused || onGridSource || browsingAlbum, gridEnabled, moving != null, staticGlass,
                    shelfFocused, tempo, { vm.lastInputAt }, textInk, shelfFrost, movingWallpaper, dockVideoTint, dockWave, collapsePx, { lift }, { scroll.value }, { toSaver.value },
                )
                // Observed only by the captions on row one and the final row's Down rule.
                // Forward one stable gate into the grid. Changing overlays must
                // disable every input immediately, without rebuilding every tile.
                val gridAccess = rememberUpdatedState(gridEnabled)
                val gridMode = rememberUpdatedState(inGrid)
                val sourceReachable = rememberUpdatedState(pastShelf && AerialSettings.showDockInputs)
                HomeTiles(apps) { index, app ->
                    val (x, gridY) = metrics.slot(index, onTop = true)
                    val movesWithShelf = metrics.movesWithShelf(index)
                    val slotPx = with(density) { IntOffset(x.roundToPx(), gridY.roundToPx()) }
                    val slot = animateIntOffsetAsState(
                        slotPx,
                        spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
                        label = "slot",
                    )
                    val saverFade = remember(toSaver, index, columns) {
                        { ((toSaver.value - 0.05f * (index % columns)) / 0.6f).coerceIn(0f, 1f) }
                    }
                    val entryNow by rememberUpdatedState(app)
                    AppTile(
                        label = app.label,
                        edge = DockSize.edge(index, columns),
                        focusScale = metrics.focusZoom(index),
                        firstRow = index < columns,
                        staticGlass = staticGlass,
                        tempo = tempo,
                        component = app.component,
                        art = app.art,
                        width = metrics.tileW,
                        height = metrics.tileH,
                        focusRequester = requester(app.key),
                        enabled = true,
                        access = gridAccess,
                        moving = moving == app.key,
                        opacity = if (previewingClock) ({ 0f }) else remember(saverFade) { { 1f - saverFade() } },
                        onFocused = remember(app.key, index, columns) {
                            val key = app.key
                            {
                                focusedKey = key
                                if (index < columns) lastDock.value = key
                                lastFocusedIndex = index
                                pillFocused = false
                            }
                        },
                        onClick = remember(index, indicesByKey, vm, requesters) {
                            { bounds ->
                                val entry = entryNow
                                val mover = movingNow
                                if (mover == null) {
                                    val folder = entry.folder
                                    if (folder == null) launchNow(entry, bounds)
                                    else {
                                        focusAfterOverlay = entry.key
                                        indexAfterOverlay = index
                                        vm.overlay = Overlay.Folder(folder.id)
                                    }
                                } else if (mover == entry.key) vm.endMove()
                                else indicesByKey[mover]?.let { from ->
                                    vm.moveBy(index - from)
                                    runCatching { requester(mover).requestFocus() }
                                    Unit
                                }
                                Unit
                            }
                        },
                        onLongPress = remember(index, vm) {
                            { bounds ->
                                if (movingNow == null && !Restricted.active && !vm.noteHomeLocked()) {
                                    focusAfterOverlay = entryNow.key
                                    indexAfterOverlay = index
                                    vm.overlay = Overlay.AppMenu(entryNow.key, bounds ?: Rect.Zero)
                                }
                            }
                        },
                        modifier = Modifier
                            .focusProperties {
                                // Explicit neighbours avoid a geometric search through every moving tile.
                                if (gridAccess.value && moving == null) {
                                    gridNeighbours(index, apps.size, columns,
                                        { start = if (it == index) FocusRequester.Cancel else requester(apps[it].key) }, { end = if (it == index) FocusRequester.Cancel else requester(apps[it].key) },
                                        { up = requester(apps[it].key) }, { down = requester(apps[it].key) })
                                    if (index / columns == apps.lastIndex / columns && sourceReachable.value &&
                                        !Restricted.active && !AerialSettings.homeAppearanceLocked && !vm.screensaverVisible) {
                                        down = gridSource
                                    }
                                }
                                if (index < columns) up = if (showAlbum && !sourceReachable.value && gridAccess.value && !vm.screensaverVisible && moving==null) stripRequester else if (shortcuts.isNotEmpty()) headerRequester(lastHeaderFocus)
                                    else islandFocus.dockUp(settingsRequester)
                            }
                            .diagLayer("tiles")
                            .then(if (index >= hiddenFrom && metrics.needsReveal(index)) {
                                // Hidden rows already have an alpha layer. Keep the resting slot
                                // in layout and translate that same layer instead of re-placing
                                // the entire app list for every frame of a row change.
                                Modifier.offset { slot.value }.graphicsLayer {
                                    val alphaNow = revealedRows.value
                                    alpha = alphaNow
                                    if (alphaNow > 0f) {
                                        val sink = (saverFade() * 18.dp.toPx()).roundToInt()
                                        translationY = (sink - lift.roundToInt()).toFloat()
                                    } else translationY = 0f
                                    compositingStrategy = CompositingStrategy.ModulateAlpha
                                }
                            } else {
                                // Keep shelf tiles on their original layout path. A surrounding
                                // alpha layer clipped the focus ring on some Android 9 TVs.
                                Modifier.offset {
                                    val resting = slot.value
                                    val sink = (saverFade() * 18.dp.toPx()).roundToInt()
                                    IntOffset(resting.x, resting.y - (if (movesWithShelf) lift.roundToInt() else 0) + sink)
                                }
                            }),
                        rowEnd = index % columns == columns - 1 || index == apps.lastIndex,
                        // Magic mode only replaces the first row caption. Other rows use the focused label.
                        // Keep first-row glyphs measured. The draw layer alone observes the
                        // switch to the grid instead of rebuilding six BasicText nodes per press.
                        showName = if (AerialSettings.largeAppTitle) index >= columns || apps.size > columns * metrics.shelfRows
                            else !hasPlate || index >= columns * metrics.shelfRows || plateNames,
                        gridCaption = if (AerialSettings.largeAppTitle && index < columns) gridMode else null,
                        nameOnPlate = (hasPlate || plateNames) && index < columns * metrics.shelfRows,
                    )
                }
            }
        }

        val panelFrost = (if (movingWallpaper) Wallpapers.selectionFilmFrost else Wallpapers.frosted)
            .takeIf { !Wallpapers.followsTile(wallpaper) && Wallpapers.backdrop != null }
        PanelBackdrop { backdropFrost }
        val controlFrost = rememberControlFrost(
            vm, overlay, metrics, maxWidth.value, apps, hiddenFrom, revealedRows, panelFrost,
            homePicture.takeUnless { movingWallpaper }, staticGlass,
            if (magic && controlOverlay) apps.getOrNull(focusedIndex)?.art?.back else null, { scroll.value + lift },
        )

        if (folderOpen || overlay is Overlay.AppMenu) controlFrost.value?.let {
            androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.FillBounds)
        }

        // No catalog scans or snapshot work during normal navigation.
        val taskDialog = remember(uiContext) { arrayOfNulls<android.app.Dialog>(1) }
        DisposableEffect(overlay, vm.resumed, vm.screenOff, vm.screensaverVisible, Restricted.active) {
            onDispose { taskDialog[0]?.dismiss(); taskDialog[0] = null }
        }
        fun taskMenu() {
            val origin = vm.overlay
            fun allowed() = (origin == Overlay.None || origin is Overlay.ControlCenter) &&
                vm.overlay == origin && vm.resumed && !vm.screenOff && !vm.screensaverVisible &&
                !Restricted.active && !vm.noteHomeLocked()
            if (!allowed() || taskDialog[0]?.isShowing == true) return
            fun visibleEntries() = (vm.apps.asSequence() + vm.folderApps.values.asSequence().flatten())
                .filter { it.folder == null && it.source == null && it.shortcut == null }
            fun current(key: String) = visibleEntries().firstOrNull { it.key == key }
            val entries = visibleEntries().toList()
            showTaskPanel(uiContext, entries.associate { it.key to it.component.packageName },
                entries.filter { it.removable }.map { it.component.packageName }.toSet(),
                includeUnreported = true,
                card = { key -> current(key)?.let { item ->
                    val art = item.art
                    val at = art.foreAt
                    TaskCard(item.key, item.label, art.back.asAndroidBitmap(), art.fore?.asAndroidBitmap(),
                        android.graphics.RectF(at.left, at.top, at.right, at.bottom))
                } }, allowed = ::allowed,
                system = if (!HomeGuardService.isRunning) null else ({
                    if (allowed()) vm.verifyParentIfConfigured {
                        if (allowed()) {
                            vm.overlay = Overlay.None
                            if (!HomeGuardService.showSystemTasks()) android.widget.Toast.makeText(
                                uiContext, R.string.task_unavailable, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                }),
                details = { pkg -> if (allowed() && visibleEntries().any { it.component.packageName == pkg }) {
                    vm.overlay = Overlay.None
                    onAppInfo(pkg)
                } },
            ) { key, bounds ->
                if (allowed()) current(key)?.let { selected ->
                    vm.overlay = Overlay.None
                    launchNow(selected, Rect(bounds.left, bounds.top, bounds.right, bounds.bottom))
                }
            }.also { dialog ->
                taskDialog[0] = dialog
                dialog.setOnDismissListener { if (taskDialog[0] === dialog) taskDialog[0] = null }
            }
        }

        // These desktop details fade together when entering the grid or control center.
        // Keep the small footer laid out between shelf transitions. Its focus target
        // is disabled until the grid takes input, and stays absent on family desktops.
        val gridOpen = pastShelf || moving != null
        val keepFooter = !Restricted.active && rows > metrics.shelfRows && collapsePx > 0f
        if ((gridOpen || keepFooter || Restricted.active) && !folderOpen && !vm.screensaverVisible &&
            !controlOverlay && !settingsOpaque && kidsLock == null) {
            if (gridOpen || keepFooter) {
                if (AerialSettings.showDockInputs) GridChrome(metrics.margin, moving != null, !Restricted.active && !AerialSettings.homeAppearanceLocked,
                    gridOpen = gridOpen, inputsFocus = gridSource, returnFocus = { apps.getOrNull(focusIndex.value)?.let { requester(it.key) } },
                    focused = { onGridSource = it },
                    reveal = {
                        if (moving != null || onGridSource || collapsePx <= 0f) 1f
                        else DockSize.footer(shelfScroll.value / collapsePx)
                    },
                    onInputs = { vm.runDesktopShortcut(DesktopShortcut.Source, onOpen, ::taskMenu) })
            } else {
                FamilyBrand(elderHome, if (settingsPosition == 1) textInk else Color(inks.toolbar), Modifier.align(if (settingsPosition == 1) Alignment.TopStart else Alignment.TopEnd)
                    .padding(horizontal = 52.dp, vertical = 34.dp))
            }
        }
        if (!Restricted.active && headerLayout.statusMetricsWidth > 0.dp) {
            HomeStatusMetrics(showNetworkMetric, availableMemory, sampleStatusMetrics, Color(inks.metrics), network = vm.network, stacked = headerLayout.stackStatusMetrics,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = headerLayout.statusMetricsTop, end = maxWidth - headerLayout.dockTileRight)
                    .then(headerBounds?.metricsModifier ?: Modifier)
                    .graphicsLayer {
                        alpha = statusPillsAlpha * (1f - (toSaver.value * 2f).coerceIn(0f, 1f))
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    })
        }
        if (clockPosition == 3) {
            val statusScale = when (AerialSettings.clockSizeMode) { 1 -> 1.2f; 2 -> 1.4f; else -> 1f }
            CornerClock(clockNow = clockNow, scale = statusScale, ink = textInk, avatar = homeAvatar,
                material = clockMaterial,
                bounds = headerBounds,
                detailedCapacity = detailedCapacity,
                islandRow = islandClock?.run { Modifier.trackIslandClock(IslandClockPart.Block) } ?: Modifier,
                modifier = Modifier.align(Alignment.TopStart)
                    .padding(
                        start = headerLayout.compactStart, end = headerLayout.compactEnd + if (islandFocus.hasContent) 152.dp else 0.dp,
                    )
                    .padding(top = headerLayout.compactTop)
                    .graphicsLayer {
                        alpha = if (previewingClock) 1f else compactClockAlpha * (1f - (toSaver.value * 2f).coerceIn(0f, 1f))
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
                toSaver = { toSaver.value }, saving = vm.screensaverVisible)
        }
        val positionModifier = Modifier.align(Alignment.TopEnd).padding(top = headerLayout.toolbarTop, end = headerLayout.toolbarInset)
        val acceptHeaderTouch by remember(giftVisible) { derivedStateOf { giftVisible || settingsFocused || iconIdleAlpha > 0f } }
        StatusPills(
            family = Restricted.active,
            restingInk = Color(inks.toolbar),
            shortcuts = shortcuts,
            network = vm.network,
            enabled = gridEnabled && moving == null && viewportRow == 0 && !vm.screensaverVisible,
            pointerEnabled = vm.resumed && acceptHeaderTouch,
            otherAlpha = if (giftVisible) { { if (settingsFocused) 1f else iconIdleAlpha } } else null,
            requesterFor = ::headerRequester,
            modifier = positionModifier.then(headerBounds?.toolbarModifier ?: Modifier).graphicsLayer {
                alpha = statusPillsAlpha * (if (settingsFocused || giftVisible) 1f else iconIdleAlpha) *
                    (1f - (toSaver.value * 2f).coerceIn(0f, 1f))
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
            upTarget = { islandFocus.settingsUp() },
            downTarget = {
                val index = lastFocusedIndex.coerceIn(0, (dockIconCount - 1).coerceAtLeast(0))
                val returnTile = apps.getOrNull(index)?.let { requester(it.key) } ?: FocusRequester.Default
                if(showAlbum && moving==null) stripRequester else if (shortcuts.isEmpty()) islandFocus.settingsDown(returnTile) else returnTile
            },
            onFocusWithin = { settingsFocused = it },
            onButtonFocused = { shortcut ->
                lastHeaderFocus = shortcut
                // First launch focuses the first app as soon as the catalog arrives.
                if (focusedKey != null) pillFocused = true
            },
            onClick = { shortcut ->
                lastHeaderFocus = shortcut
                pillFocused = true
                if (Restricted.active && shortcut == null) vm.leaveKidsMode()
                else if (shortcut == null) vm.overlay = Overlay.ControlCenter()
                else vm.runDesktopShortcut(shortcut, onOpen, ::taskMenu, onGift)
                if (vm.overlay != Overlay.None) {
                    restoreHeader = true
                    headerAtLaunch = shortcut
                }
            },
        )

        if (showAlbum && !pastShelf && moving==null && !vm.screensaverVisible && gridEnabled) {
            val album = remember(Wallpapers.pictureVersion) { FamilyAlbum.revision(appContext) }
            val strip = remember(appContext) { FamilyStrip(appContext) }
            Box(Modifier.offset(x=metrics.headerMargin-5.dp,y=stripY.dp).size(stripW.dp,stripH.dp)
                .focusRequester(stripRequester)
                .focusProperties {
                    up = if(shortcuts.isNotEmpty()) headerRequester(lastHeaderFocus) else settingsRequester
                    down = apps.getOrNull(lastFocusedIndex.coerceIn(0,columns-1))?.let { requester(it.key) } ?: settingsRequester
                    left = FocusRequester.Cancel;right = FocusRequester.Cancel
                }
                .onFocusChanged { browsingAlbum=it.isFocused; strip.browsing=it.isFocused }
                .onPreviewKeyEvent { strip.handle(it.nativeKeyEvent) }
                .focusable()) {
                androidx.compose.ui.viewinterop.AndroidView(factory={strip}, modifier=Modifier.fillMaxSize(),update={it.bind(album)})
                BackHandler(enabled=browsingAlbum){focusApp(lastFocusedIndex)}
            }
        }
        DesktopIsland(
            home = islandEligible && !pastShelf,
            vinyl = vinylCover, wallPlayer = wallPlayer,
            preferences = islandPreferences,
            focus = islandFocus,
            downTarget = if(showAlbum && moving==null) stripRequester else settingsRequester,
            restoreFocus = {
                if (pillFocused || apps.isEmpty()) {
                    val previous = headerRequester(lastHeaderFocus)
                    if (!runCatching { previous.requestFocus() }.getOrDefault(false)) focusApp(lastFocusedIndex)
                } else focusApp(lastFocusedIndex)
            },
            openTask = { task ->
                vm.overlay = when (task) {
                    IslandTask.Photos, IslandTask.Video -> if (vm.noteHomeLocked()) Overlay.None else Overlay.WallpaperPicker(localVideos = task == IslandTask.Video)
                    IslandTask.Update -> Overlay.ControlCenter(CcPage.Update)
                }
            },
            modifier = Modifier.align(AbsoluteAlignment.TopLeft),
            position = headerLayout.islandPosition,
            textScale = headerLayout.clockScale,
            widthLimit = if (headerLayout.inlineIsland) 255f else maxWidth.value * .50f,
            surface = {
                IslandSurface(
                    material = IslandMaterial.fromDock(AerialSettings.plateStyle),
                    screen = Size(maxWidth.value, maxHeight.value),
                    frost = panelFrost,
                    ink = textInk,
                    moving = movingWallpaper,
                    dockTint = { dockVideoTint?.value ?: Color(NEUTRAL_DOCK_TINT) },
                )
            },
            expandedPlacement = { anchor ->
                val unit = density.density
                val obstacles = islandClock?.areas?.values.orEmpty().map {
                    Rect(it.left / unit, it.top / unit, it.right / unit, it.bottom / unit)
                }
                musicCardArea(headerLayout.islandPosition, anchor, maxWidth.value,
                    metrics.plateTop.value - (scroll.value + lift) / unit, obstacles)
            },
            placement = { wanted ->
                val px = density.density
                val block = islandClock?.areas?.get(IslandClockPart.Block)?.let {
                    Rect(it.left / px, it.top / px, it.right / px, it.bottom / px)
                } ?: if (headerLayout.inlineIsland) Rect(headerLayout.compactStart.value - 8f, headerLayout.compactTop.value, headerLayout.compactStart.value - 8f, headerLayout.compactBottom.value)
                else Rect(0f, 0f, 0f, (if (clockPosition == 2) headerLayout.centerClockTop else headerLayout.leftClockTop).value)
                placeIsland(headerLayout.islandPosition, maxWidth.value, metrics.headerMargin.value,
                    headerLayout.islandFloor.value - scroll.value / px, block, (maxWidth - headerLayout.compactEnd).value, wanted)
            },
        )

        AnimatedVisibility(
            visible = moving != null,
            enter = fadeIn(tween(Motion.profile.header)) + slideInVertically(tween(Motion.profile.focus, easing = Motion.Follow)) { it / 6 },
            exit = fadeOut(tween(Motion.profile.header)) + slideOutVertically(tween(Motion.profile.header, easing = Motion.Follow)) { it / 6 },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
        ) {
            // Screens that can be touched also say how to move with a finger.
            val touch = LocalConfiguration.current.touchscreen != Configuration.TOUCHSCREEN_NOTOUCH
            BasicText(
                stringResource(if (touch) R.string.move_hint_touch else R.string.move_hint),
                style = Type.Body.copy(color = app.orchard.tv.ui.wallpaper.Day.ink),
                modifier = Modifier
                    .background(app.orchard.tv.ui.wallpaper.Day.panel, androidx.compose.foundation.shape.CircleShape)
                    .height(40.dp)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }


        app.orchard.tv.feedback.SupportHost(vm)

        ControlCenter(
            visible = overlay is Overlay.ControlCenter,
            page = (overlay as? Overlay.ControlCenter)?.page ?: CcPage.Main,
            vm = vm,
            clockNow = clockNow,
            onOpen = { vm.overlay = Overlay.None; onOpen(it) },
            onClose = { vm.overlay = Overlay.None },
            frostedHome = if (folderOpen || overlay is Overlay.AppMenu) null else controlFrost,
            onTasks = ::taskMenu,
            focusInputSettings = (overlay as? Overlay.ControlCenter)?.focusInputSettings == true,
        )

        if (overlay == Overlay.Power && !Restricted.active) PowerConfirmation(
            onDismiss = { vm.overlay = Overlay.None },
            onOpenGuard = {
                vm.guardSetupFocus = R.string.guide_access
                vm.overlay = Overlay.ControlCenter(CcPage.ManualSetup)
            },
        )
        if (overlay == Overlay.PhoneSettings && !Restricted.active) {
            app.orchard.tv.ui.wallpaper.PhoneScanSettingsDialog { vm.overlay = Overlay.None }
        }

        FolderView(
            name = openFolder?.let { id -> apps.firstOrNull { it.folder?.id == id }?.label },
            apps = openFolder?.let { vm.folderApps[it] }.orEmpty(),
            visible = openFolder != null,
            enabled = overlay is Overlay.Folder,
            canEdit = !Restricted.active && !AerialSettings.homeAppearanceLocked,
            rename = { name ->
                if (openFolder != null && vm.overlay == Overlay.Folder(openFolder) && !Restricted.active &&
                    vm.resumed && !vm.noteHomeLocked()) vm.renameFolder(openFolder, name)
            },
            movingKey = moving?.takeIf { vm.movingInFolder != null },
            tileW = metrics.tileW,
            tileH = metrics.tileH,
            gap = metrics.gap,
            columns = columns,
            onLaunch = onLaunch,
            onLongPress = { app, bounds ->
                if (!vm.noteHomeLocked()) vm.overlay = Overlay.AppMenu(app.key, bounds ?: Rect.Zero, inFolder = openFolder)
            },
            onDismiss = { vm.overlay = Overlay.None },
        )

        val menu = refreshedOverlay as? Overlay.AppMenu
        // A menu opened in a folder closes back to the folder.
        fun menuIsCurrent() = menu != null && vm.overlay == menu && vm.resumed &&
            !vm.screensaverVisible && !Restricted.active && !vm.noteHomeLocked()
        fun closeMenu() { vm.overlay = menu?.inFolder?.let { Overlay.Folder(it) } ?: Overlay.None }
        fun editPorts(from: String? = null) {
            val origin = vm.overlay
            scope.launch {
                val ports = vm.freshShortcutSources()
                if (vm.overlay != origin) return@launch
                val names = ports.associate { it.id to (it.deviceName?.let { name -> "${it.label} · $name" } ?: it.label) }
                val before = AerialSettings.pinnedSources
                PortDialogs.choose(uiContext, names, before, from, fallback = {
                    vm.overlay = Overlay.ControlCenter(if (vm.sources.isEmpty()) CcPage.Inputs else CcPage.InputSettings)
                }) { selected, replacing ->
                    val to = (selected - before).singleOrNull()
                    val oldBoot = AerialSettings.bootSource
                    val replacesBoot = replacing != null && oldBoot == replacing
                    PortDialogs.confirm(uiContext, names[to].orEmpty(), replacesBoot) {
                        if (!Restricted.active && !vm.noteHomeLocked() && vm.overlay == origin &&
                            AerialSettings.pinnedSources == before && oldBoot == AerialSettings.bootSource)
                            vm.changeSourcePins(selected, replacing)
                    }
                }
            }
        }
        AppMenu(
            app = menu?.let { target ->
                val entries = target.inFolder?.let { vm.folderApps[it] } ?: apps
                entries.firstOrNull { it.key == target.key }
            },
            anchor = menu?.anchor,
            inFolder = menu?.inFolder != null,
            folders = rememberLatest(if (menu != null) remember(menu, apps, vm.folderApps) { vm.folders() } else null).orEmpty(),
            onMove = { vm.startMove(it, menu?.inFolder) },
            onHide = { key ->
                if (menuIsCurrent()) { closeMenu(); vm.hide(key) }
            },
            onInfo = { if (menuIsCurrent()) { closeMenu(); onAppInfo(it) } },
            onUninstall = { if (menuIsCurrent()) { closeMenu(); onUninstall(it) } },
            onUnpin = { key ->
                closeMenu()
                vm.entry(key)?.source?.let { vm.setSourcePinned(it, false) }
            },
            onResetIcon = { key ->
                closeMenu()
                vm.resetIcon(key)
            },
            onBootTarget = { key ->
                closeMenu()
                val entry = vm.entry(key)
                val source = entry?.source
                if (entry != null) {
                    val clear = if (source != null) source.id == AerialSettings.bootSource else key == AerialSettings.bootApp
                    val target = AerialSettings.bootApp to AerialSettings.bootSource
                    PortDialogs.confirm(uiContext, entry.label, AerialSettings.hasBootTarget && !clear) {
                        if (Restricted.active || vm.noteHomeLocked() ||
                            target != (AerialSettings.bootApp to AerialSettings.bootSource)) return@confirm
                        when {
                            clear -> vm.chooseBootTarget()
                            source != null -> vm.chooseBootTarget(sourceId = source.id)
                            else -> vm.chooseBootTarget(pkg = key)
                        }
                    }
                }
            },
            onRebind = { id ->
                closeMenu()
                editPorts(id)
            },
            onSourceDevice = { id, device ->
                closeMenu()
                SourceLooks.chooseDevice(id, device)
            },
            onToFolder = { key, id ->
                val folderKey = vm.putInFolder(key, id)
                // From Home, focus goes to the folder the app went into.
                if (menu?.inFolder == null) focusAfterOverlay = folderKey
                closeMenu()
            },
            onOutOfFolder = { key ->
                vm.takeOutOfFolder(key)
                closeMenu()
            },
            onRenameFolder = { id, name ->
                vm.renameFolder(id, name)
                closeMenu()
            },
            onUngroup = { id ->
                if (menuIsCurrent()) { vm.ungroup(id); closeMenu() }
            },
            onDismiss = { closeMenu() },
        )

        // Over an open folder too, where an app can move as well (issue #1344).
        AnimatedVisibility(
            visible = moving != null,
            enter = fadeIn(tween(Motion.profile.header)) + slideInVertically(tween(Motion.profile.focus, easing = Motion.Follow)) { it / 6 },
            exit = fadeOut(tween(Motion.profile.header)) + slideOutVertically(tween(Motion.profile.header, easing = Motion.Follow)) { it / 6 },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp),
        ) {
            // Screens that can be touched also say how to move with a finger.
            val touch = LocalConfiguration.current.touchscreen != Configuration.TOUCHSCREEN_NOTOUCH
            BasicText(
                stringResource(if (touch) R.string.move_hint_touch else R.string.move_hint),
                style = Type.Body.copy(color = app.orchard.tv.ui.wallpaper.Day.ink),
                modifier = Modifier
                    .background(app.orchard.tv.ui.wallpaper.Day.panel, androidx.compose.foundation.shape.CircleShape)
                    .height(40.dp)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )
        }

        if (settingsOpaque) {
            Box(Modifier.fillMaxSize().settingsBackground())
        }

        HomeSettingsSheets(vm, overlay, apps, kidsLock, islandPreferences, { editPorts() }, onStartScreensaver, onLaunch)

        val videoHint = videoNotice(
            visible = movingWallpaper && filmMoves && !holdVideo && vm.resumed && overlay == Overlay.None &&
                !Restricted.active && !vm.holidayPlaying && vm.notice == null,
            video = homeVideo, live = liveFilm,
        )
        val reminder = vm.notice ?: videoHint
        if (reminder != null && Restricted.kind == RestrictedKind.Kids &&
            reminder == Restricted.warning?.first && vm.noticeGlyph == app.orchard.tv.ui.theme.Glyph.Kids) {
            // A second row can push the clock up into the centre notice slot.
            val compact = headerLayout.centerClockTop < 83.dp
            val slot = if (compact) Modifier.align(Alignment.TopStart).padding(start = 54.dp,top = 80.dp)
                else Modifier.align(Alignment.TopCenter).padding(top = 13.dp)
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { KidsScene(it,banner = true) },update = { it.notice(reminder) },
                modifier = slot.size(256.dp,64.dp))
        } else NoticeBanner(reminder, Modifier.align(Alignment.TopCenter).padding(top = 24.dp),
            if (videoHint != null) app.orchard.tv.ui.theme.Glyph.Photo else vm.noticeGlyph, textInk)

        Screensaver(visible = vm.screensaverVisible, apps = apps, clockNow = clockNow, skips = vm.screensaverSkips, startingPicture = originalPicture,
            gridCoversHeader = pastShelf,
            onDecoderHandoff = { saverHasDecoder = true }, isVisibleNow = { vm.screensaverVisible }, carry = when {
                nativeResume -> SaverCarry.Native(clockPosition == 3 || !AerialSettings.showHomeTime)
                filmSaver && desktopResume && wallpaper == Wallpapers.LIVE -> SaverCarry.OnlineVideo(liveFilm)
                filmSaver -> SaverCarry.Video(homeVideo)
                stillCarry != null -> stillCarry
                else -> null
            },
        )
    }
}

// Keep settings outside the grid's large constraint lambda. Its callbacks don't
// depend on tile position or animation ticks, and older ART has tight register limits.
@Composable
private fun HomeSettingsSheets(
    vm: HomeViewModel,
    overlay: Overlay,
    apps: List<AppEntry>,
    kidsLock: app.orchard.tv.settings.KidsLock?,
    islandPreferences: IslandPreferences,
    editPorts: () -> Unit,
    onStartScreensaver: () -> Unit,
    launchNow: (AppEntry, Rect?) -> Unit,
) {
    val settingsPage = overlay is Overlay.Wallpaper || overlay is Overlay.WallpaperPicker
    fun withFamilyPin(kind: RestrictedKind, action: () -> Unit) {
        if (Restricted.kidsActive) vm.verifyParentIfConfigured(action = action)
        else if (kind == RestrictedKind.Elders || AerialSettings.pinSet) action()
        else vm.overlay = Overlay.Pin(PinMode.Create, cancelTo = Overlay.Kids(kind)) {
            vm.overlay = Overlay.Kids(kind)
            action()
        }
    }
    KidsSetupSheet(
        mode = (overlay as? Overlay.Kids)?.kind,
        candidates = vm.kidsCandidates,
        onStart = { kind -> withFamilyPin(kind) {
            Restricted.enter(kind)
            vm.overlay = Overlay.None
            vm.homeResetPending = true
            KidsWatch.poke()
        } },
        onStartup = { kind, on -> withFamilyPin(kind) { Restricted.chooseStartup(kind.takeIf { on }) } },
        onDismiss = { kind -> vm.overlay = Overlay.Wallpaper(
            if (kind == RestrictedKind.Kids) SettingsEntry.Family else SettingsEntry.Elders) },
    )

    // Locked mid-panel (the day's time ran out with Control Center open): the lock is all there is.
    LaunchedEffect(kidsLock != null, Restricted.active, overlay) {
        val ownerShortcut = overlay == Overlay.Power || (overlay as? Overlay.ControlCenter)?.inputsFromDesktop == true
        if ((kidsLock != null && overlay !is Overlay.Pin) || (Restricted.active && ownerShortcut)) vm.overlay = Overlay.None
    }
    KidsLockScreen(
        lock = kidsLock,
        pinOpen = overlay is Overlay.Pin,
        onParent = { right -> vm.overlay = Overlay.Pin(PinMode.Verify) { vm.overlay = Overlay.None; right() } },
        onLeave = { Restricted.suspend(); KidsWatch.poke() },
        onContinue = { pkg ->
            if (Restricted.kidsActive && Restricted.lock == null && Restricted.lockNow() == null &&
                pkg in Restricted.allowed && pkg in Restricted.allowedPackages && vm.overlay == Overlay.None) {
                vm.kidsCandidates.firstOrNull { it.key == pkg && it.component.packageName == pkg &&
                    it.folder == null && it.source == null && it.shortcut == null }?.let { launchNow(it, null) }
            }
        },
    )

    HiddenAppsSheet(
        visible = overlay is Overlay.HiddenApps,
        apps = vm.hiddenApps,
        onUnhide = { key ->
            vm.unhide(key)
            if (vm.hiddenApps.isEmpty()) vm.overlay = Overlay.Wallpaper(SettingsEntry.HiddenApps)
        },
        onDismiss = { vm.overlay = Overlay.Wallpaper(SettingsEntry.HiddenApps) },
    )

    val settingsContext = LocalContext.current
    val keyPicker = LocalRemotePickerHost.current
    WallpaperSheet(
        visible = settingsPage,
        picker = overlay as? Overlay.WallpaperPicker,
        settings = overlay as? Overlay.Wallpaper,
        islandPreferences = islandPreferences,
        onSettingsAction = { id ->
            when (id) {
                R.string.category_static, R.string.land_builtin, R.string.video_desktop, R.string.category_saver ->
                    if (!vm.noteHomeLocked()) vm.overlay = Overlay.WallpaperPicker(settingsTab = when (id) {
                        R.string.land_builtin -> 1
                        R.string.video_desktop -> 5
                        R.string.category_saver -> 2
                        else -> 0
                    })
                R.string.map_title -> if (!vm.noteHomeLocked()) vm.verifyParentIfConfigured {
                    app.orchard.tv.system.RemoteAppKeys.Menu(settingsContext,
                        (apps + vm.folderApps.values.flatten())
                            .filter { it.folder == null && it.source == null && it.shortcut == null }
                            .map { it.key to it.label }) { page ->
                        app.orchard.tv.system.RemoteAppKeys.capture(settingsContext, page) { keyPicker.showKeyPage(page) }
                    }.overview()
                }
                R.string.v5_edit -> if (!vm.noteHomeLocked()) vm.verifyParentIfConfigured {
                    vm.controlEditPending = true
                    vm.overlay = Overlay.ControlCenter(fromSettings = true)
                }
                R.string.cc_setup_title, R.string.local_permissions_title -> { vm.guardSetupFocus = 0; vm.overlay = Overlay.ControlCenter(CcPage.Setup) }
                R.string.local_manual_title -> vm.verifyParentIfConfigured {
                    vm.guardSetupFocus = if (app.orchard.tv.BuildConfig.HALO_EDITION == "standard") R.string.cc_setup_home else R.string.guide_access
                    vm.overlay = Overlay.ControlCenter(CcPage.ManualSetup)
                }
                R.string.halo_update_manage -> vm.overlay = Overlay.ControlCenter(CcPage.Update, fromSettings = true)
                R.string.cc_support_feedback -> vm.overlay = Overlay.Support(fromSettings = true)
            }
        },
        dockApps = { apps },
        islandApps = { apps + vm.hiddenApps + vm.folderApps.values.flatten() },
        verifySystemAccess = { action -> vm.verifyParentIfConfigured(action = action) },
        onDismiss = {
            when (val current = vm.overlay) {
                is Overlay.WallpaperPicker -> vm.overlay = if (current.settingsTab != null) Overlay.Wallpaper(category = 3) else if (current.localVideos == null) Overlay.ControlCenter(focusWallpaper = true) else Overlay.None
                is Overlay.Wallpaper -> vm.overlay = Overlay.ControlCenter(focusSettings = true)
                else -> Unit
            }
        },

        hiddenCount = vm.hiddenApps.size,
        onSourceShortcuts = { vm.whenUnlocked(cancelTo = vm.overlay) { editPorts() } },
        onRecoverApps = { vm.whenUnlocked(cancelTo=vm.overlay) {
            app.orchard.tv.system.AppRecovery.open(settingsContext,
                (apps+vm.folderApps.values.flatten()).mapTo(HashSet()){it.key},
                vm.hiddenApps.associate{it.key to it.label},
                { !Restricted.active },{vm.unhide(it)},{vm.reload()})
        } },
        onHiddenApps = { vm.whenUnlocked(cancelTo = Overlay.Wallpaper(SettingsEntry.HiddenApps)) { vm.overlay = Overlay.HiddenApps } },
        // Locking needs nothing; unlocking, the PIN where one is set.
        onHomeLock = { on ->
            if (on == AerialSettings.homeLocked) Unit
            else if (on) AerialSettings.chooseHomeLocked(true)
            else if (AerialSettings.locked) vm.overlay = Overlay.Pin(PinMode.Unlock, cancelTo = Overlay.Wallpaper(SettingsEntry.HomeUnlock)) {
                AerialSettings.chooseHomeLocked(false)
                vm.overlay = Overlay.Wallpaper(SettingsEntry.HomeUnlock)
            }
            else AerialSettings.chooseHomeLocked(false)
        },
        onKids = vm::setUpKidsMode,
        onStartScreensaver = {
            vm.overlay = Overlay.None
            onStartScreensaver()
        },
        onPin = { on ->
            val returnTo = Overlay.Wallpaper(if (on) SettingsEntry.PinEnable else SettingsEntry.PinDisable)
            if (on) vm.overlay = Overlay.Pin(PinMode.Create, cancelTo = returnTo) { vm.overlay = returnTo }
            // Kids mode cannot be left without a PIN: it goes with it.
            else vm.verifyParentIfConfigured(cancelTo = returnTo) {
                AerialSettings.choosePin(null)
                Restricted.turnOffKids()
                vm.overlay = returnTo
            }
        },
    )

    val pin = overlay as? Overlay.Pin
    PinPad(
        request = pin,
        isCurrent = { vm.overlay === it && vm.resumed },
        onCancel = { if (pin != null && vm.overlay === pin) vm.overlay = pin.cancelTo },
    )
}

@Composable
private fun rememberControlFrost(
    vm: HomeViewModel, overlay: Overlay, metrics: GridMetrics, screenWidth: Float,
    apps: List<AppEntry>, hiddenFrom: Int, revealedRows: State<Float>,
    panelFrost: ImageBitmap?, homePicture: ImageBitmap?, staticGlass: Boolean, ambient: ImageBitmap?,
    offsetPx: () -> Float,
): State<ImageBitmap?> {
    val window = androidx.activity.compose.LocalActivity.current?.window
    val wasHome = remember { booleanArrayOf(false) }
    val fromHome = remember(overlay) { wasHome[0] }
    androidx.compose.runtime.SideEffect { wasHome[0] = overlay == Overlay.None && vm.resumed && !vm.screensaverVisible }
    val controlPage = (overlay as? Overlay.ControlCenter)?.page
    val controlsVisible = controlPage != null && !Restricted.active && vm.resumed && !vm.screensaverVisible
    var openedMainControls by remember { mutableStateOf(false) }
    LaunchedEffect(controlsVisible, controlPage) {
        if (!controlsVisible) openedMainControls = false
        else if (controlPage == CcPage.Main) openedMainControls = true
    }
    // A folder and its tile menus share one small baked background.
    val menu = overlay is Overlay.AppMenu || overlay is Overlay.Folder
    val keepControlGlass = (!staticGlass && controlsVisible && (controlPage == CcPage.Main || openedMainControls)) || menu
    val controlWallpaper = if (keepControlGlass) panelFrost ?: homePicture else null
    val density = LocalDensity.current
    val atRight = LocalLayoutDirection.current == LayoutDirection.Ltr
    // A folder is fully frosted, while controls must leave the left edge live.
    // Reuse the one panel sample during a quick reversal of the closing animation:
    // PixelCopy at that point would capture the outgoing panel itself.
    val frost = remember(menu, metrics, atRight, staticGlass) { mutableStateOf<ImageBitmap?>(null) }
    val homeVisible = vm.resumed && !vm.screensaverVisible
    LaunchedEffect(frost, keepControlGlass, homeVisible, if (menu) controlWallpaper else null, if (menu) apps else null) {
        if (!keepControlGlass || !homeVisible) {
            if (homeVisible && !menu) delay(160)
            frost.value = null
            return@LaunchedEffect
        }
        if (!menu) {
            if (frost.value != null) return@LaunchedEffect
            frost.value = buildPanelTexture(
                capture = { ready -> if (fromHome) ControlCenterFrost.sample(window, ready) else ready(null) }
            ) { snapshot ->
                if (snapshot != null) ControlCenterFrost.diffuse(snapshot)
                else ControlCenterFrost.bake(screenWidth, metrics.screenH.value, controlWallpaper?.asAndroidBitmap(),
                    emptyList(), wallpaperOnly = true, ambient = ambient?.asAndroidBitmap())
            }
            return@LaunchedEffect
        }
        val offset = with(density) { offsetPx().toDp().value }
        val revealed = revealedRows.value
        val tiles = apps.mapIndexedNotNull { index, app ->
            val opacity = if (index >= hiddenFrom) revealed else 1f
            if (opacity == 0f) return@mapIndexedNotNull null
            val (x, gridY) = metrics.slot(index, onTop = true)
            val top = gridY.value - offset
            if (top >= metrics.screenH.value || top + metrics.tileH.value <= 0f) return@mapIndexedNotNull null
            val currentX = x.value
            val left = if (atRight) currentX else screenWidth - currentX - metrics.tileW.value
            ControlCenterFrost.Tile(app.art.back.asAndroidBitmap(),
                RectF(left, top, left + metrics.tileW.value, top + metrics.tileH.value), opacity)
        }
        frost.value = buildPanelTexture {
            ControlCenterFrost.bake(screenWidth, metrics.screenH.value, controlWallpaper?.asAndroidBitmap(), tiles)
        }
    }
    return frost
}

// The PixelCopy callback and caller share the main thread. A cancelled opening owns
// only its private sample, never a wallpaper or a bitmap already displayed by Compose.
// withContext waits for the renderer to finish, even on cancellation, before cleanup.
internal suspend fun buildPanelTexture(
    capture: (((android.graphics.Bitmap?) -> Unit) -> Unit)? = null,
    render: (android.graphics.Bitmap?) -> android.graphics.Bitmap,
): ImageBitmap {
    var pending: android.graphics.Bitmap? = null
    try {
        if (capture != null) kotlinx.coroutines.suspendCancellableCoroutine<Unit> { job ->
            capture { frame ->
                if (job.isActive) {
                    pending = frame
                    job.resume(Unit)
                } else frame?.recycle()
            }
        }
        withContext(Dispatchers.Default) {
            val source = pending
            val result = render(source)
            if (source !== result) source?.recycle()
            pending = result
            if (android.os.Build.VERSION.SDK_INT >= 24 && capture != null) runCatching { result.prepareToDraw() }
        }
        val image = checkNotNull(pending).asImageBitmap()
        pending = null
        return image
    } finally {
        pending?.recycle()
    }
}

// Keep status, shortcut and clock measurements together. Their layout is independent of
// the scrolling grid, and the desktop composition no longer has to carry dozens of locals.
private data class HeaderLayout(
    val dockTileRight: Dp,
    val stackStatusMetrics: Boolean,
    val statusMetricsWidth: Dp,
    val toolbarInset: Dp,
    val compactTop: Dp,
    val compactBottom: Dp,
    val compactStart: Dp,
    val clockScale: Float,
    val islandPosition: IslandPosition,
    val inlineIsland: Boolean,
    val reserveIsland: Boolean,
    val islandFloor: Dp,
    val clockFloor: Dp,
    val greetingRoom: Dp,
    val alignWithGreeting: Boolean,
    val greetingCenterPx: androidx.compose.runtime.MutableIntState,
    val statusMetricsTop: Dp,
    val toolbarTop: Dp,
    val compactEnd: Dp,
    val shortDockMetrics: Boolean,
    val leftClockTop: Dp,
    val centerClockTop: Dp,
    val centerClockHeight: androidx.compose.runtime.MutableIntState,
    val centerFit: Float,
)

@Composable
private fun homeHeaderLayout(metrics: GridMetrics, maxWidth: Dp, showNetworkMetric: Boolean,
    memoryVisible: Boolean, netBadgeWidths: List<Dp>, shortcutCount: Int, avatarVisible: Boolean, elderHome: Boolean,
    hasPlate: Boolean, clockPosition: Int, islandVisible: Boolean, settingsPosition: Int,
    oneRow: Boolean, scenicCenter: Boolean): HeaderLayout {
    val density = LocalDensity.current
    val dockTileRight = metrics.headerRight
    val horizontalMetricsWidth = homeStatusMetricsWidth(showNetworkMetric, memoryVisible, badges = netBadgeWidths)
    val statusPillCount = netBadgeWidths.size + (if (showNetworkMetric) 1 else 0) + (if (memoryVisible) 1 else 0)
    val stackStatusMetrics = statusPillCount > 1 && horizontalMetricsWidth + 8.dp > dockTileRight
    val statusMetricsWidth = homeStatusMetricsWidth(showNetworkMetric, memoryVisible, stackStatusMetrics, netBadgeWidths)
    val statusMetricsHeight = homeStatusMetricsHeight(stackStatusMetrics, statusPillCount)
    val statusMetricsLeft = (dockTileRight - statusMetricsWidth).coerceAtLeast(0.dp)
    val extraHeaderWidth = HomeShortcutStep * shortcutCount
    val toolbarInset = (maxWidth - dockTileRight - HomeSettingsGlyphEndInset).coerceAtLeast(0.dp)
    val toolbarWidth = HomeSettingsButtonWidth + extraHeaderWidth
    val toolbarLeft = maxWidth - toolbarInset - toolbarWidth
    fun touchesToolbar(top: Dp, bottom: Dp, toolbarTop: Dp): Boolean =
        top < toolbarTop + HomeSettingsButtonHeight && bottom > toolbarTop

    val compactTop = TopStatusY + (HomeSettingsButtonHeight - HomeSettingsFocusSize) / 2
    val compactBottom = compactTop + HomeSettingsFocusSize
    val compactStart = metrics.headerMargin
    val compactWidth = (if (AerialSettings.simpleWeather && AerialSettings.showWeather) 285.dp else 225.dp) +
        if (avatarVisible) HomeAvatarSize + 8.dp else 0.dp
    val clockScale = when (if (elderHome) 2 else AerialSettings.clockSizeMode) { 1 -> 1.2f; 2 -> 1.4f; else -> 1f }
    val headerClearance = DockSize.headerClearance(metrics.shelfLift.value, hasPlate,
        AerialSettings.dockWaveEnabled, metrics.tileW.value, metrics.tileH.value,
        if (AerialSettings.largeAppTitle) metrics.bubbleRoom.value else 0f)
    val islandPosition = IslandPosition.forClock(clockPosition)
    val inlineIsland = islandPosition == IslandPosition.Status
    val reserveIsland = islandVisible && !inlineIsland
    val islandFloor = metrics.plateTop - headerClearance.dp
    val clockFloor = islandFloor - if (reserveIsland) 56.dp else 0.dp
    val baseLeftClockTop = metrics.clockY
    val greetingRoom = statusMetricsLeft - metrics.headerMargin - 10.dp
    val alignWithGreeting = statusMetricsWidth > 0.dp && clockPosition == 0 && AerialSettings.showHomeGreeting &&
        greetingRoom >= 112.dp && statusMetricsLeft >= maxWidth * .52f && !stackStatusMetrics
    val greetingCenterPx = remember(alignWithGreeting) { mutableIntStateOf(-1) }
    val statusCenter = when {
        alignWithGreeting && greetingCenterPx.intValue >= 0 -> with(density) { greetingCenterPx.intValue.toDp() }
        alignWithGreeting -> baseLeftClockTop + 10.dp * clockScale
        clockPosition == 3 -> compactTop + HomeSettingsFocusSize / 2
        else -> TopStatusY + HomeSettingsButtonHeight / 2
    }
    val toolbarBaseTop = SideStatusY
    var statusMetricsTop = statusCenter - statusMetricsHeight / 2
    val reachesToolbar = statusMetricsWidth > 0.dp && statusMetricsLeft < toolbarLeft + toolbarWidth && dockTileRight > toolbarLeft
    // On a short Dock the right-side group can start too far left to share the compact clock row.
    if (statusMetricsWidth > 0.dp && clockPosition == 3 && statusMetricsLeft < compactStart + compactWidth &&
        statusMetricsTop < compactBottom && statusMetricsTop + statusMetricsHeight > compactTop) {
        statusMetricsTop = compactBottom + 5.dp
    }
    val statusMetricsBottom = statusMetricsTop + statusMetricsHeight
    val toolbarTop = if (reachesToolbar && touchesToolbar(statusMetricsTop, statusMetricsBottom, toolbarBaseTop))
        statusMetricsBottom + 6.dp else toolbarBaseTop
    val compactMetricsEnd = if (statusMetricsWidth > 0.dp && statusMetricsTop < compactBottom &&
        statusMetricsBottom > compactTop) maxWidth - statusMetricsLeft + 8.dp else 0.dp
    val compactToolbarEnd = if (settingsPosition != 0 && touchesToolbar(compactTop, compactBottom, toolbarTop))
        maxWidth - toolbarLeft + 8.dp else 0.dp
    val compactEnd = maxOf(metrics.statusInset + 8.dp, compactToolbarEnd, compactMetricsEnd)
    val shortDockMetrics = statusMetricsWidth > 0.dp && statusMetricsLeft < maxWidth * 0.52f
    val leftClockTop = if (shortDockMetrics)
        maxOf(baseLeftClockTop, statusMetricsBottom + 7.dp) else baseLeftClockTop
    val preferred = if (oneRow) SideStatusY else DockSize.centeredClockTop(clockFloor.value).dp
    val centerPreferred = if (scenicCenter) minOf(preferred, Landscapes.SCENE_TOP.dp) else preferred
    val centerFloor = if (scenicCenter) minOf(clockFloor, Landscapes.SCENE_FLOOR.dp) else clockFloor
    val centerClockTop = maxOf(centerPreferred, statusMetricsBottom + 7.dp)
    val centerClockHeight = remember { mutableIntStateOf(0) }
    val centerFit = if (centerClockHeight.intValue > 0) with(density) {
        ((centerFloor - centerClockTop).toPx() / centerClockHeight.intValue).coerceIn(0.1f, 1f)
    } else 1f
    return HeaderLayout(
        dockTileRight,
        stackStatusMetrics,
        statusMetricsWidth,
        toolbarInset,
        compactTop,
        compactBottom,
        compactStart,
        clockScale,
        islandPosition,
        inlineIsland,
        reserveIsland,
        islandFloor,
        clockFloor,
        greetingRoom,
        alignWithGreeting,
        greetingCenterPx,
        statusMetricsTop,
        toolbarTop,
        compactEnd,
        shortDockMetrics,
        leftClockTop,
        centerClockTop,
        centerClockHeight,
        centerFit,
    )
}

// Keep these animation states out of the large desktop lambda. In particular, never mix
// the lifted float and the reduced-motion boolean in a single high-register DEX block.
@Composable
private fun homeShelfLift(metrics: GridMetrics, raised: Boolean): State<Float> =
    animateFloatAsState(
        with(LocalDensity.current) { if (raised) metrics.shelfLift.toPx() else 0f },
        if (LocalReducedMotion.current) snap() else tween(Motion.profile.focus, easing = Motion.Follow),
        label = "shelf-lift",
    )

@Composable
private fun homeIconAlpha(resumed: Boolean, wake: Int): State<Float> {
        val iconVisibility = if (Restricted.active) 0 else AerialSettings.settingsIconVisibility
        val iconAwake = settingsIconAwake(iconVisibility, resumed, wake)
        return animateFloatAsState(
            targetValue = if (iconVisibility == 0 || iconAwake) 1f else 0f,
            animationSpec = if (LocalReducedMotion.current || iconVisibility == 2) snap() else tween(if (iconAwake) 180 else 1200, easing = Motion.EaseOut),
            label = "settings-icon-idle",
        )
}

@Composable
private fun rememberGridMetrics(maxWidth: Dp, maxHeight: Dp, columns: Int, oneRow: Boolean,
    plateNames: Boolean, peek: Boolean, hasPlate: Boolean, largeClock: Boolean, clockPosition: Int,
    appCount: Int): GridMetrics {
        val dockSize = AerialSettings.homeDockSize
        val iconShape = AerialSettings.iconShape
        return remember(maxWidth, maxHeight, columns, oneRow, plateNames, peek, hasPlate, largeClock, dockSize, iconShape, clockPosition, appCount) {
            GridMetrics(maxWidth, maxHeight, columns, oneRow, plateNames, peek, hasPlate, largeClock, clockRight = false, dockSize = dockSize, iconShape = iconShape, appCount = appCount)
        }
}

private fun AppEntry.storyArt(): StoryArt {
    val tile = art
    if (tile.placeholder) return StoryArt(component.packageName)
    return StoryArt(component.packageName, tile.back.asAndroidBitmap(), tile.fore?.asAndroidBitmap(),
        tile.foreAt.let { RectF(it.left,it.top,it.right,it.bottom) })
}

@Composable
private fun ReactiveHomeWallpaper(
    wallpaper: String, clockPosition: Int, metrics: GridMetrics, apps: List<AppEntry>,
    focusIndex: State<Int>, reduced: Boolean, vinylCover: State<android.graphics.Bitmap?>?,
    wallPlayer: State<String?>?, bounds: HeaderBounds?, mist: androidx.compose.runtime.MutableState<ImageBitmap?>,
    canCover: Boolean, covered: State<Boolean>, playing: Boolean,
) {
    val onSample = remember(mist) { { b: android.graphics.Bitmap -> mist.value=b.asImageBitmap() } }
    val isVinyl = wallpaper == app.orchard.tv.system.Landscapes.VINYL
    val weather = rememberMagicWeather(wallpaper, clockPosition,
        (metrics.plateTop - metrics.shelfLift).value / metrics.screenH.value.coerceAtLeast(1f))
    if (Landscapes.story(wallpaper)) {
        val pair = wallpaper == Landscapes.DUO
        val dock = (metrics.plateTop - metrics.shelfLift).value / metrics.screenH.value.coerceAtLeast(1f)
        // A new track can take over an idle desktop. Any deliberate selection has
        // priority for four seconds, even if the player publishes more metadata.
        val steering = remember(pair) { mutableStateOf(false) }
        if (!pair && wallPlayer != null) LaunchedEffect(focusIndex, wallPlayer) {
            var previous = focusIndex.value
            steering.value = false
            snapshotFlow { focusIndex.value }.collectLatest { next ->
                if (next >= 0 && previous >= 0 && next != previous && wallPlayer.value != null) {
                    previous = next
                    steering.value = true
                    kotlinx.coroutines.delay(4000L)
                } else previous = next
                steering.value = false
            }
        }
        val names = remember(apps, pair) { if (pair) emptyList() else apps.map { it.component.packageName } }
        val shelf = remember(apps, pair) { if (pair) emptyList() else apps.take(19).map { it.storyArt() } }
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { StoryView(it) },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (canCover && covered.value) 0f else 1f },
            update = { view ->
                view.mist.publish=onSample
                if (!playing && canCover) {
                    view.pause()
                    return@AndroidView
                }
                val focused = focusIndex.value.coerceAtLeast(0)
                val cursor = (metrics.margin + metrics.dockShift(focused) + metrics.pitchX * (focused % metrics.columns) +
                    metrics.tileW / 2).value / (metrics.margin + metrics.headerRight).value
                val source = if (steering.value) null else wallPlayer?.value
                val pick = StoryView.selection(names, focused, source)
                val extra = if (pair || pick < shelf.size) null else apps.getOrNull(pick)?.storyArt()
                    ?: source?.let { StoryArt(it,revision=app.orchard.tv.apps.CustomIcons.version.toLong().shl(32)+app.orchard.tv.apps.IconLibrary.version) }
                val tiles = if (extra == null) shelf else shelf + extra
                view.bind(pair, cursor*1440f, tiles, minOf(pick, shelf.size), source != null,
                    clockPosition, dock, weather, !reduced, playing,
                    maxOf(bounds?.clock?.right ?: 0f, bounds?.weather?.right ?: 0f, bounds?.greeting?.right ?: 0f))
            }
        )
        return
    }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { MagicAppView(it) },
        modifier = Modifier.fillMaxSize().graphicsLayer {
            alpha = if (canCover && covered.value) 0f else 1f
        },
        update = { view ->
            view.mist.publish=onSample
            // Keep the last rendered badge for the return trip. While the grid covers it,
            // skip subscriptions to every newly focused tile and music cover.
            if (!playing && canCover) {
                view.pauseForGrid()
                return@AndroidView
            }
            val art = (apps.getOrNull(focusIndex.value) ?: apps.firstOrNull())?.art
            view.bind(art?.back?.asAndroidBitmap(), art?.fore?.asAndroidBitmap(),
                art?.foreAt?.let { RectF(it.left,it.top,it.right,it.bottom) },
                animated = wallpaper != MagicAppView.STILL && !reduced, playing = playing, weather = weather,
                shape = if (isVinyl) AerialSettings.iconShape else AerialSettings.magicShape, clockPosition = clockPosition,
                vinyl = isVinyl, album = vinylCover?.value)
        },
    )
}

// Keep row-specific cache misses local. Only share a window if the *entire* first
// page fits the existing budget, including space for a focused tile. Never grow the cache.
@Composable
private fun HomeIconWarmup(
    apps: List<AppEntry>, row: State<Int>, metrics: GridMetrics, staticGlass: Boolean,
    selected: State<Int>, inputAt: () -> Long, canUpload: () -> Boolean,
) {
    val firstPage = metrics.shelfRows + metrics.track.firstRows
    val d = LocalDensity.current.density
    val mb = ResourceBudget.current.artworkMb
    val lean = AerialSettings.lowEnd
    val fits = remember(metrics, d, mb, lean, staticGlass, apps.size) {
        val window = if (!lean && !staticGlass && mb > 3) firstPage.coerceIn(3, 5) else 3
        TileFaces.preloadCount((metrics.tileW.value * d).roundToInt().coerceAtLeast(1),
            (metrics.tileH.value * d).roundToInt().coerceAtLeast(1), metrics.columns, false, mb, window) >=
            minOf(apps.size, firstPage * metrics.columns)
    }
    val anchor by remember(row, firstPage, fits) {
        derivedStateOf(androidx.compose.runtime.structuralEqualityPolicy<Int>()) {
            TileFaces.preloadAnchor(row.value, firstPage, fits)
        }
    }
    TileFaces.WarmRows(apps, anchor, metrics.columns, metrics.tileW, metrics.tileH,
        firstPageRows = firstPage, canUpload = canUpload, inputAt = inputAt, selected = selected,
        shelfRows = metrics.shelfRows, nextZoom = metrics.focusZoom(metrics.shelfRows * metrics.columns))
}

// The parent updates for row, clock and wallpaper changes. Keep the keyed slot walk
// independently skippable without adding a layout node or changing focus ancestry.
@Composable
private fun HomeTiles(apps: List<AppEntry>, tile: @Composable (Int, AppEntry) -> Unit) {
    apps.forEachIndexed { index, app -> key(app.key) { tile(index, app) } }
}

/** The moving focus lens and the selected name read the individual tile index. */
@Composable
private fun FocusedShelfDecoration(
    apps: List<AppEntry>,
    focusIndex: State<Int>,
    metrics: GridMetrics,
    pillFocused: Boolean,
    gridEnabled: Boolean,
    moving: Boolean,
    reduced: Boolean,
    shelfFocused: Boolean,
    tempo: TvMotion.Tempo,
    lastInput: () -> Long,
    textInk: Color,
    shelfFrost: ImageBitmap?,
    movingWallpaper: Boolean,
    videoTint: State<Color>?,
    dockWave: DockWaveState?,
    collapsePx: Float,
    lift: () -> Float,
    scrollOffset: () -> Float,
    saverProgress: () -> Float,
) {
    val focusedIndex by focusIndex
    val followMs = Motion.profile.follow(tempo.rapid(android.os.SystemClock.uptimeMillis()))
    val density = LocalDensity.current
    if (AerialSettings.focusStyle.sliding && focusedIndex >= 0 && !pillFocused && gridEnabled && !moving) {
        val (targetX, targetY) = metrics.slot(focusedIndex, onTop = true)
        val style = AerialSettings.focusStyle
        // Match the focused artwork instead of enclosing it in another oversized frame.
        val focusScale = metrics.focusZoom(focusedIndex)
        val radius = appTileCorner(metrics.tileW, metrics.iconShape) * focusScale
        val frameWidth = metrics.tileW * focusScale
        val frameHeight = metrics.tileH * focusScale
        val frameTarget = with(density) { IntOffset((targetX + metrics.focusedShift(focusedIndex) - (frameWidth - metrics.tileW) / 2).roundToPx(), (targetY - (frameHeight - metrics.tileH) / 2).roundToPx()) }
        val frame by animateIntOffsetAsState(frameTarget,
            if (reduced) snap() else tween(followMs, easing = Motion.Follow), label = "liquid-focus-slide")
        val gleam = remember { Animatable(0f) }
        LaunchedEffect(focusedIndex, reduced) {
            if (reduced) gleam.snapTo(0f) else {
                gleam.snapTo(1f)
                gleam.animateTo(0f, tween(300, easing = Motion.EaseOut))
            }
        }
        Box(Modifier.zIndex(1f).size(frameWidth, frameHeight)
            .graphicsLayer {
                // Follow the moving tile on its existing layer, without an extra placement pass.
                val position = frame
                translationX = position.x.toFloat()
                translationY = (position.y - lift().roundToInt()).toFloat()
                alpha = 1f - (saverProgress() / 0.6f).coerceIn(0f, 1f)
                // Keep the outside rim visible while the shelf fades into the screensaver.
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .slidingFrame(style, radius, reduced) { gleam.value })
    }
    if (AerialSettings.largeAppTitle && shelfFocused && focusedIndex in 0 until metrics.columns) {
        val app = apps.getOrNull(focusedIndex) ?: return
        val input = lastInput()
        val burst = tempo.rapid(input) && !reduced
        var visible by remember(focusedIndex, input) { mutableStateOf(!burst) }
        LaunchedEffect(focusedIndex, input) {
            if (burst) {
                delay(120L)
                visible = true
            }
            delay(DockSize.BUBBLE_HOLD_MS)
            visible = false
        }
        if (!visible) return
        val context = LocalContext.current
        val bubble = remember(context, density) { DockNameBubble(context, density.density, android.graphics.ColorMatrixColorFilter(PlateTint)) }
        val room = DockSize.bubbleRoom(metrics.tileW.value, AerialSettings.homePlate, dockWave != null, metrics.tileH.value).dp
        val top = metrics.plateTop - room
        val target = with(density) { (metrics.slot(focusedIndex, true).first + metrics.tileW / 2 + metrics.focusedShift(focusedIndex)).toPx() }
        // The pointer and both edges must travel together, even after the crest has faded.
        val travel = remember(target, reduced) { Animatable(if (reduced) 1f else 0f) }
        LaunchedEffect(travel) {
            if (!reduced) travel.animateTo(1f, tween(followMs, easing = Motion.Follow))
        }
        Canvas(Modifier.fillMaxWidth().height(DockNameBubble.HEIGHT.dp)
            .offset { IntOffset(0, top.roundToPx() - lift().roundToInt()) }
            .graphicsLayer {
                alpha = (1f - (scrollOffset() / collapsePx * 2f).coerceIn(0f, 1f)) *
                    (1f - (saverProgress() / 0.6f).coerceIn(0f, 1f))
            }) {
            // Share the plate's static frost or the live film tint. Never read the video surface.
            val style = if (Restricted.active) 0 else AerialSettings.plateStyle
            val clear = style == 1
            val opacity = dockSampleOpacity(style, movingWallpaper)
            val wash = dockTextWash(style, textInk.green < .5f, shelfFrost != null && opacity > 0f)
            val fill = if (clear && movingWallpaper) {
                val tint = videoTint?.value ?: Color(NEUTRAL_DOCK_TINT)
                Color(wash).compositeOver(tint.copy(alpha = VIDEO_DOCK_FILL_ALPHA)).toArgb()
            } else wash
            val rim = if (!clear) 0x42FFFFFF else Color.White.copy(
                alpha = if (movingWallpaper) VIDEO_DOCK_RIM_ALPHA else STILL_DOCK_RIM_ALPHA).toArgb()
            bubble.draw(drawContext.canvas.nativeCanvas, app.label, target, top.toPx() - lift(), size.width,
                metrics.screenH.toPx(), shelfFrost?.asAndroidBitmap(), opacity, fill, rim, if (clear) 1.4f else 1.2f,
                metrics.margin.toPx(), DockSize.edge(focusedIndex, metrics.columns), target, ink = textInk.toArgb(), progress = travel.value)
        }
    }
}
