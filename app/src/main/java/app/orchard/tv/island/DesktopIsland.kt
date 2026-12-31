package app.orchard.tv.island

import android.os.SystemClock
import android.media.session.MediaSession
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import app.orchard.tv.ui.wallpaper.Day
import app.orchard.tv.ui.wallpaper.optionSurface
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.sp
import app.orchard.tv.settings.Restricted
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.orchard.tv.R
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.RemoteDialog
import app.orchard.tv.ui.components.RemoteDialogInitialFocus
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.update.Updates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import app.orchard.tv.ui.theme.withHanWeight
import app.orchard.tv.ui.theme.HaloText as BasicText

internal fun islandOnHome(
    resumed: Boolean,
    windowFocused: Boolean,
    overlayOpen: Boolean,
    saver: Boolean,
    restricted: Boolean,
    onShelf: Boolean,
): Boolean = resumed && windowFocused && !overlayOpen && !saver && !restricted && onShelf

internal class IslandFocus {
    val requester = FocusRequester()
    var panelSession by mutableStateOf<MediaSession.Token?>(null)
    var returningFromPanel by mutableStateOf(false)
    var hasContent by mutableStateOf(false)
    var available = false
    private var focused = false
    private var pendingRestore = false

    fun dockUp(settings: FocusRequester): FocusRequester = if (available) settings else FocusRequester.Default

    fun settingsUp(): FocusRequester = if (available) requester else FocusRequester.Default

    fun settingsDown(dock: FocusRequester): FocusRequester = if (available) dock else FocusRequester.Default

    fun onFocus(gained: Boolean, stillAvailable: Boolean) {
        if (gained || stillAvailable) focused = gained
    }

    fun becameUnavailable() {
        if (focused) pendingRestore = true
        focused = false
    }

    fun restoreOnHome(home: Boolean): Boolean {
        if (!home || !pendingRestore) return false
        pendingRestore = false
        return true
    }
}

@Composable
internal fun DesktopIsland(
    home: Boolean,
    preferences: IslandPreferences,
    focus: IslandFocus,
    downTarget: FocusRequester,
    restoreFocus: () -> Unit,
    openTask: (IslandTask) -> Unit,
    modifier: Modifier = Modifier,
    widthLimit: Float = 420f,
    position: IslandPosition = IslandPosition.Left,
    textScale: Float = 1f,
    mediaCallbackHandler: android.os.Handler? = null,
    placement: (Size) -> Rect? = { Rect(0f, 0f, it.width, it.height) },
    surface: () -> IslandSurface = { IslandSurface() },
    expandedPlacement: ((Rect) -> Rect)? = null,
    vinyl: androidx.compose.runtime.MutableState<android.graphics.Bitmap?>? = null,
    wallPlayer: androidx.compose.runtime.MutableState<String?>? = null,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val options = preferences.options
    val active = home && options.enabled
    // The wallpaper remains mounted under the grid. Keep this same observer alive
    // across the shelf boundary, without retaining interactive island controls.
    val forVinyl = vinyl != null
    val musicActive = (home || forVinyl || wallPlayer != null) && options.enabled && options.music
    val sources = options.musicPackages
    var observed by remember(sources, musicActive) { mutableStateOf(emptyList<IslandTrack>()) }
    if (musicActive) IslandWhileResumed(sources, clear = {
        observed = emptyList()
        focus.panelSession = null
        focus.returningFromPanel = false
    }) {
        // Starting a HandlerThread and waiting for its looper can block the first Home frame.
        val tracks = islandTracks(app, sources, mediaCallbackHandler)
        val events = if (mediaCallbackHandler == null) tracks.flowOn(Dispatchers.IO) else tracks
        events.conflate().collect { observed = it }
    }
    DisposableEffect(focus) {
        onDispose {
            focus.panelSession = null
            focus.returningFromPanel = false
        }
    }
    val held = focus.panelSession
    val playing = observed.forIsland(held)
    val token = playing?.controller?.sessionToken
    val source = playing?.source
    if (wallPlayer != null) {
        // Ignore retained paused controls, and never light a song from stale album art.
        val audible = playing?.takeIf { it.playing && it.hasCurrentTitle }
            ?: observed.firstOrNull { it.playing && it.hasCurrentTitle }
        SideEffect { wallPlayer.value = audible?.source }
    }
    var image by remember(source, token, playing?.revision, forVinyl) { mutableStateOf<IslandArtwork?>(null) }
    LaunchedEffect(source, token, playing?.revision, forVinyl) {
        if (playing != null && source != null) image = withContext(Dispatchers.IO) {
            playing.loadArtwork(app, source, forVinyl)
        }
    }
    val artwork = remember(image) { image?.image?.asImageBitmap() }
    if (vinyl != null) {
        val cover = image?.takeIf { it.album && playing?.playing == true && playing.hasCurrentTitle }?.image
        SideEffect { vinyl.value = cover }
    }
    LaunchedEffect(held, token, active) {
        if (held != null && (held != token || !active)) {
            focus.returningFromPanel = active
            focus.panelSession = null
        }
    }

    var transfer by remember(active) { mutableStateOf<IslandProgress?>(null) }
    if (active) IslandWhileResumed(Unit, clear = { transfer = null }) {
        islandTransfers.observe().collectLatest { event ->
            transfer = event?.takeUnless { it.remaining(SystemClock.elapsedRealtime()) == 0L }
        }
    }
    var update by remember(active) { mutableStateOf<IslandProgress?>(null) }
    if (active) IslandWhileResumed(Unit, clear = { update = null }) {
        snapshotFlow { Updates.install }.collectLatest { state ->
            update = when (state) {
                is Updates.Install.Downloading -> IslandProgress(IslandTask.Update, (state.fraction * 20).toInt().coerceIn(0, 20) * 5)
                Updates.Install.Ready -> readyIslandResult(Updates.readyAt, SystemClock.elapsedRealtime())
                else -> null
            }
        }
    }
    // A completion received behind the music controls gets its display time after the panel closes.
    val task = if (held == null) preferredTask(transfer, update) else null
    // Start a full, actionable interval when a queued result finally becomes visible.
    val resultUntil = remember(task) {
        if (task?.finishedAt == null) 0L else SystemClock.elapsedRealtime() + IslandProgress.RESULT_MS
    }
    LaunchedEffect(task, held) {
        if (task?.finishedAt != null && held == null) {
            delay(IslandProgress.RESULT_MS)
            if (task == transfer) transfer = null
            if (task == update) update = null
        }
    }
    val title = if (!active) null else when (task?.task) {
        null -> playing?.title
        IslandTask.Photos -> stringResource(if (task.finishedAt == null) R.string.island_receiving_photos else R.string.island_received_photos)
        IslandTask.Video -> stringResource(if (task.finishedAt == null) R.string.island_receiving_video else R.string.island_received_video)
        IslandTask.Update -> stringResource(if (task.finishedAt == null) R.string.island_downloading else R.string.island_update_ready)
    }
    val progress = task?.percent?.let { stringResource(R.string.island_percent, it) }
    val music = task == null && playing != null
    val canOpen = task != null || music
    var inspecting by remember(task?.task, task?.finishedAt, home, active) { mutableStateOf(false) }
    val compact = position == IslandPosition.Status
    val cover = if (compact) 15f * textScale else 24f
    val measured = title?.let { islandContentSize(it, progress, position, cover, canOpen, widthLimit, music, textScale) }
    // Track changes while expanded must not move the controls under the remote focus.
    val pinned = remember(held, position, widthLimit, textScale) { measured }
    val wanted = if (held != null && held == token && music && measured != null) pinned ?: measured else measured
    SideEffect { focus.hasContent = wanted != null }
    val place by rememberUpdatedState(placement)
    val area = remember(wanted) { androidx.compose.runtime.derivedStateOf { wanted?.let(place) } }
    val extent by remember(area) { androidx.compose.runtime.derivedStateOf { area.value?.size } }
    val actionable = extent != null && canOpen
    val stillAvailable by rememberUpdatedState(actionable)
    val returnFocus by rememberUpdatedState(restoreFocus)
    val stillHome by rememberUpdatedState(home)
    SideEffect { focus.available = actionable }
    LaunchedEffect(actionable, home) {
        if (!actionable) focus.becameUnavailable()
        if (home) {
            withFrameNanos { }
            if (focus.restoreOnHome(stillHome)) returnFocus()
        }
    }

    val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focus.returningFromPanel, actionable, windowFocused, home) {
        if (focus.returningFromPanel && windowFocused) {
            if (home && actionable) {
                withFrameNanos { }
                runCatching { focus.requester.requestFocus() }
            } else if (home) returnFocus()
            focus.returningFromPanel = false
        }
    }
    val size = extent ?: return
    if (title == null) return
    val material = surface()
    val glyph = when (task?.task) {
        IslandTask.Photos -> Glyph.Photo
        IslandTask.Video -> Glyph.Play
        null -> Glyph.Music
        IslandTask.Update -> Glyph.Download
    }
    if (inspecting && home && task != null && task.finishedAt == null) {
        TransferDetails(title, glyph, progress, task.percent) { inspecting = false }
    }
    val expanded = held != null && held == token && active && source != null
    val coverArt = artwork.takeIf { task == null }
    val shape = RoundedCornerShape(percent = 50)
    val coverSize = minOf(cover, size.height - if (compact) 5f else 14f).dp
    // Anchor the popup outside the pressed-scale layer. A 5% press inset is very visible on long titles.
    Box(Modifier.absoluteOffset {
        val position = area.value
        if (position == null) androidx.compose.ui.unit.IntOffset.Zero
        else androidx.compose.ui.unit.IntOffset(position.left.dp.roundToPx(), position.top.dp.roundToPx())
    }) {
        Pressable(
            enabled = actionable,
            focusedScale = 1f,
            focusRequester = focus.requester,
            modifier = modifier.focusProperties { down = downTarget }
                .onFocusChanged { focus.onFocus(it.isFocused, stillAvailable) },
            holdMillis = 550L,
            onLongClick = if (task == null && token != null) ({ focus.panelSession = token }) else null,
            onClick = {
                when {
                    task != null && task.finishedAt == null -> inspecting = true
                    task != null && task.finishedAt != null &&
                        SystemClock.elapsedRealtime() < resultUntil &&
                        (task.task != IslandTask.Update || Updates.install == Updates.Install.Ready) -> openTask(task.task)
                    task == null && playing != null && source != null -> {
                        if (!playing.openSource(context, source)) android.widget.Toast.makeText(
                            context, R.string.v5_failed, android.widget.Toast.LENGTH_SHORT).show()
                        else focus.becameUnavailable()
                    }
                }
            },
        ) { state ->
            val fg = material.ink
            Box {
                Row(
                    Modifier.width(size.width.dp).height(size.height.dp).graphicsLayer { alpha = if (expanded) 0f else 1f }.clip(shape)
                        .islandMaterial(material, area, state.focused)
                        .border(if (state.focused) 2.dp else 1.dp,
                            if (state.focused) Color(0xFF79C8FF) else material.rim, shape)
                        .padding(horizontal = if (compact) 6.dp else IslandPad.dp, vertical = if (compact) 1.dp else 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else IslandGap.dp),
                ) {
                    Box(Modifier.size(cover.dp), contentAlignment = Alignment.Center) {
                        if (coverArt != null) Image(coverArt, null, Modifier.size(coverSize).clip(RoundedCornerShape(5.dp)), contentScale = ContentScale.Crop)
                        else GlyphIcon(glyph, fg, minOf(17.dp, coverSize))
                    }
                    BasicText(title, Modifier.weight(1f), style = if (compact)
                        Type.Caption.copy(color = fg, fontSize = Type.Caption.fontSize * textScale) else Type.Body.copy(color = fg),
                        maxLines = if (compact || size.height < 48f) 1 else 2, overflow = TextOverflow.Ellipsis)
                    progress?.let { BasicText(it, style = Type.Caption.copy(color = fg)) }
                    if (music) IslandSpectrum(fg, !expanded && playing?.playing == true)
                    else if (actionable) GlyphIcon(Glyph.ChevronRight, fg, IslandArrow.dp)
                }
            }
        }
        val anchor = if (expanded) area.value else null
        if (anchor != null && playing != null && source != null) {
            val bounds = expandedPlacement?.invoke(anchor) ?: musicCardArea(position, anchor, 960f, 540f, emptyList())
            IslandMusicPanel(playing, artwork, source, anchor, bounds, material, position) {
                focus.returningFromPanel = true
                focus.panelSession = null
            }
        }
    }
}


private const val IslandPad = 10f
private const val IslandGap = 7f
private const val IslandArrow = 13f
private const val SpectrumWidth = 20f

/** Observe the existing transfer only. Closing this surface does not abort a phone upload. */
@Composable
internal fun TransferDetails(title: String, glyph: Glyph, progress: String?, percent: Int?, detail: String? = null, close: () -> Unit) {
    val closeFocus = remember { FocusRequester() }
    RemoteDialog(onDismissRequest = close, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        RemoteDialogInitialFocus(closeFocus)
        Column(Modifier.fillMaxSize().background(Day.backdrop).padding(44.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlyphIcon(Glyph.ChevronLeft, Day.ink, 21.dp)
                BasicText(title, style = Type.Title.copy(color = Day.ink), maxLines = 2)
            }
            Column(Modifier.fillMaxSize().background(Day.panel, Day.panelShape)
                .padding(horizontal = 72.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(30.dp, Alignment.CenterVertically)) {
                Box(Modifier.size(102.dp).background(androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(Color(0xFF3459CF), Color(0xFF73AAF8), Color(0xFF6043D6))), RoundedCornerShape(34.dp)),
                    contentAlignment = Alignment.Center) { GlyphIcon(glyph, Color.White, 48.dp) }
                if (!detail.isNullOrBlank()) BasicText(detail, style = Type.Headline.copy(color = Day.ink))
                if (percent != null && progress != null) {
                    Row(Modifier.fillMaxWidth(.84f), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(50)).background(Color(0xFFD8E0F0))) {
                            Box(Modifier.fillMaxWidth(percent.coerceIn(0, 100) / 100f).height(10.dp)
                                .background(Day.blue, RoundedCornerShape(50)))
                        }
                        BasicText(progress, style = Type.Headline.copy(color = Day.ink))
                    }
                }
                Pressable(close, focusedScale = 1f, focusRequester = closeFocus) { state ->
                    Box(Modifier.width(182.dp).height(48.dp)
                        .optionSurface(state.focused, Color.White, 24.dp),
                        contentAlignment = Alignment.Center) {
                        BasicText(stringResource(R.string.halo_update_phone_back),
                            style = Type.Headline.copy(color = if (state.focused) Color.White else Day.ink))
                    }
                }
            }
        }
    }
}

internal fun spectrumBarFraction(elapsed: Float, index: Int): Float {
    val wave = kotlin.math.sin((elapsed * (3 + index % 2) + index * 0.173f) * 2f * kotlin.math.PI).toFloat()
    return 0.25f + (wave + 1f) * 0.34f
}

/** The time state is observed by this clipped draw layer only. A zero interval keeps a static profile. */
@Composable
internal fun IslandSpectrum(color: Color, playing: Boolean, tickMs: Long = 50L) {
    val phase = remember { mutableFloatStateOf(0f) }
    val animated = playing && tickMs > 0L && !LocalReducedMotion.current
    if (animated) LaunchedEffect(tickMs) {
        while (true) {
            phase.floatValue = (SystemClock.uptimeMillis() % 2_400L) / 2_400f
            delay(tickMs)
        }
    }
    Canvas(Modifier.size(SpectrumWidth.dp, 15.dp).graphicsLayer { clip = true }) {
        val elapsed = if (animated) phase.floatValue else 0f
        val step = size.width / 5f
        val width = step * 0.57f
        for (index in 0..4) {
            val peak = when {
                animated -> spectrumBarFraction(elapsed, index)
                playing -> 0.40f + (2 - kotlin.math.abs(2 - index)) * 0.17f
                else -> 0.22f
            }
            val bar = size.height * peak
            drawRoundRect(color, Offset(index * step + (step - width) / 2f, (size.height - bar) / 2f),
                Size(width, bar), CornerRadius(width / 2f))
        }
    }
}


@Composable
internal fun islandContentSize(
    title: String, progress: String?, position: IslandPosition, cover: Float, canOpen: Boolean, limit: Float, music: Boolean = false, textScale: Float = 1f,
): Size {
    val text = rememberTextMeasurer()
    val density = LocalDensity.current
    val compact = position == IslandPosition.Status
    val titleStyle = if (compact) Type.Caption.copy(fontSize = Type.Caption.fontSize * textScale) else Type.Body
    val progressStyle = Type.Caption
    return remember(text, density, title, titleStyle, progress, progressStyle, position, cover, canOpen, limit, music) {
        with(density) {
            val gap = if (compact) 4f else IslandGap
            val trail = (if (music) SpectrumWidth + gap else if (canOpen) IslandArrow + gap else 0f) + (progress?.let {
                text.measure(AnnotatedString(it).withHanWeight(progressStyle.fontWeight), style = progressStyle, maxLines = 1).size.width.toDp().value + IslandGap
            } ?: 0f)
            val chrome = (if (compact) 12f else IslandPad * 2) + cover + gap + trail
            val available = (limit - chrome - 2f).coerceAtLeast(1f).dp.roundToPx().coerceAtLeast(1)
            val label = text.measure(AnnotatedString(title).withHanWeight(titleStyle.fontWeight), style = titleStyle,
                constraints = Constraints(maxWidth = available), maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
            Size(
                (chrome + label.size.width.toDp().value + 2f).coerceAtLeast(65f),
                if (compact) minOf(28f, position.height * textScale) else maxOf(position.height, label.size.height.toDp().value + 12f),
            )
        }
    }
}

/** An activity can pause before Compose draws again. Cancel subscriptions at the lifecycle event. */
@Composable
private fun IslandWhileResumed(key: Any, clear: () -> Unit, collect: suspend CoroutineScope.() -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, key) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                collect()
            } finally {
                clear()
            }
        }
    }
}

/** Display only. The saver keeps ownership of every key and tap, including OK. */
@Composable
internal fun SaverMusicIsland(modifier: Modifier = Modifier, dim: Boolean = false) {
    val app = LocalContext.current.applicationContext
    val options = IslandPreferences.shared(app).options
    if (!options.enabled || !options.music || Restricted.active) return
    val sources = options.musicPackages
    var caption by remember(sources) { mutableStateOf<SaverCaption?>(null) }
    IslandWhileResumed(sources, clear = { caption = null }) {
        islandTracks(app, sources, saverTextOnly = true).flowOn(Dispatchers.IO).conflate().collect { list ->
            val track = list.firstOrNull()
            caption = track?.let { saverCaption(it.title, it.artist) }
        }
    }
    caption?.let { SaverMusicLine(it, dim, modifier) }
}

@Composable
internal fun IslandPreview(preferences: IslandPreferences) {
    val context = LocalContext.current.applicationContext
    val options = preferences.options
    val sources = options.musicPackages
    // islandTracks observes grant/revocation and checks access before querying sessions.
    val enabled = options.enabled && options.music
    var track by remember(sources, enabled) { mutableStateOf<IslandTrack?>(null) }
    if (enabled) IslandWhileResumed(sources, clear = { track = null }) {
        delay(110) // no media thread for a quick pass through the rail
        islandTracks(context, sources).flowOn(Dispatchers.IO).conflate().collect { list -> track = list.firstOrNull { it.hasCurrentTitle } }
    }
    val song = track
    var image by remember(song?.controller?.sessionToken, song?.revision) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(song?.controller?.sessionToken, song?.revision) {
        if (song != null) image = withContext(Dispatchers.IO) { song.art(context, song.source)?.asImageBitmap() }
    }
    Row(Modifier.fillMaxWidth().height(134.dp).background(androidx.compose.ui.graphics.Brush.linearGradient(
        listOf(Color(0xFFBB3D6B), Color(0xFF912450), Color(0xFF342553))), RoundedCornerShape(app.orchard.tv.ui.components.HaloSettingsMaterial.previewRadius.dp))
        .padding(horizontal = 30.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(74.dp).clip(RoundedCornerShape(20.dp)).background(Color(0x700F1124)),
            contentAlignment = Alignment.Center) {
            image?.let { Image(it, null, Modifier.size(74.dp)) } ?: GlyphIcon(Glyph.Music, Color.White, 36.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            BasicText(song?.title ?: stringResource(R.string.island_title), style = Type.Title.copy(color = Color.White, fontSize = 23.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(song?.artist ?: song?.appLabel ?: stringResource(R.string.island_no_source),
                style = Type.Body.copy(color = Color.White.copy(alpha = .84f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val middle = if (song?.playing == true) MusicCommand.Pause else MusicCommand.Play
        for (command in listOf(MusicCommand.Previous, middle, MusicCommand.Next)) {
            val can = song?.can(command) == true
            Pressable({ if (song != null && can) song.send(context, song.source, command) },
                label = stringResource(command.label), enabled = can, focusedScale = 1.06f) { state ->
                Box(Modifier.size(48.dp).background(if (state.focused) Color.White else Color(0x34FFFFFF),
                    RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    app.orchard.tv.ui.theme.SymbolIcon(when (command) {
                        MusicCommand.Previous -> R.drawable.ph_skip_back
                        MusicCommand.Play -> R.drawable.ph_play
                        MusicCommand.Pause -> R.drawable.ph_pause
                        MusicCommand.Next -> R.drawable.ph_skip_forward
                    }, if (state.focused) Color.Black else Color.White.copy(alpha = if (can) 1f else .53f), 18.dp)
                }
            }
        }
    }
}
