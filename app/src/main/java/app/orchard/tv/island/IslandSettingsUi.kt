package app.orchard.tv.island

import app.orchard.tv.ui.components.TvSheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.ui.components.RemoteDialog
import app.orchard.tv.ui.components.RemoteDialogInitialFocus
import androidx.compose.ui.window.DialogProperties
import app.orchard.tv.R
import app.orchard.tv.apps.AppEntry
import app.orchard.tv.system.SystemProbe
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.wallpaper.Day
import app.orchard.tv.ui.wallpaper.optionSurface
import app.orchard.tv.ui.wallpaper.LocalGroupedOptions
import app.orchard.tv.ui.components.HaloSettingsMaterial
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.wallpaper.LocalSettingsSidebarFocus
import app.orchard.tv.ui.wallpaper.LocalControlRow
import app.orchard.tv.ui.theme.HaloText as BasicText

@Composable
internal fun IslandSettings(
    preferences: IslandPreferences,
    apps: () -> List<AppEntry>,
    master: FocusRequester,
    verifySystemAccess: (() -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val options = preferences.options
    val sourceButton = remember { FocusRequester() }
    var choosing by remember { mutableStateOf(false) }
    // The supplier merges visible, hidden and folder apps. Avoid building the merged
    // list for an empty source row or rebuilding it on each permission refresh.
    val packageName = context.packageName
    val candidates = if (options.enabled && options.music && (choosing || options.musicPackages.isNotEmpty())) {
        val selectedOnly = options.musicPackages.takeUnless { choosing }
        remember(apps, packageName, selectedOnly) {
            androidx.compose.runtime.derivedStateOf {
                val entries = apps().asSequence()
                    .filter { selectedOnly == null || it.packageName in selectedOnly }
                    .filter { it.source == null && it.folder == null && it.shortcut == null && it.packageName != packageName }
                    .distinctBy { it.packageName }
                if (selectedOnly == null) entries.sortedBy { it.label.lowercase() }.toList() else entries.toList()
            }
        }.value
    } else emptyList()
    var returnToSource by remember { mutableStateOf(false) }
    val musicShown = options.enabled && options.music
    var status by remember(context, musicShown, options.musicPackages) { mutableStateOf<Int?>(null) }
    var noEntry by remember(context, musicShown) { mutableStateOf(false) }
    var couldNotOpen by remember { mutableStateOf(false) }
    val window = LocalWindowInfo.current
    if (musicShown) {
        // Registration and notification manager reads can block on an OEM service.
        // Register first, then read, and invalidate on return even on silent firmware.
        LaunchedEffect(window, context, options.musicPackages) {
            val changes = callbackFlow<Unit> {
                val unregister = observeIslandAccess(context.applicationContext) { trySend(Unit) }
                trySend(Unit)
                awaitClose { unregister() }
            }.flowOn(Dispatchers.IO)
            val returns = snapshotFlow { window.isWindowFocused }.drop(1).filter { it }.map { Unit }
            val binding = app.orchard.tv.guard.RevivalListener.connection.drop(1).map { Unit }
            val sources = options.musicPackages
            merge(changes, returns, binding).conflate().collectLatest {
                val (label, missing) = withContext(Dispatchers.IO) {
                    val ctx = context.applicationContext
                    val access = islandNotificationAccess(ctx)
                    val connected = app.orchard.tv.guard.RevivalListener.isConnected
                    val available = runCatching { SystemProbe.revivalSettingsIntent(ctx) != null }.getOrDefault(false)
                    val label = when {
                        !access -> R.string.island_access_off
                        !connected -> R.string.island_access_wait
                        islandHasControls(ctx, sources) == false -> R.string.island_access_idle
                        else -> R.string.island_access_on
                    }
                    label to !available
                }
                noEntry = missing
                status = label
            }
        }
    }

    if (choosing) {
        CompositionLocalProvider(LocalSettingsSidebarFocus provides null) {
            IslandAppPicker(candidates, options.musicPackages, onClose = { choosing = false; returnToSource = true }) { pkg ->
                preferences.change { options ->
                    val selected = options.musicPackages
                    options.copy(musicPackages = if (pkg in selected) selected - pkg else selected + pkg)
                }
            }
        }
    }

    val info = remember { FocusRequester() }
    val target = LocalControlRow.current
    if (target != 0) LaunchedEffect(target) {
        when {
            !options.enabled || (target == R.string.island_source && !musicShown) -> {
                android.widget.Toast.makeText(context, R.string.cx_choose_music, android.widget.Toast.LENGTH_SHORT).show()
                runCatching { master.requestFocus() }
            }
            target == R.string.island_source -> choosing = true
            target == R.string.island_music -> runCatching { info.requestFocus() }
        }
    }

    LaunchedEffect(returnToSource) {
        if (returnToSource) {
            withFrameNanos { }
            runCatching { sourceButton.requestFocus() }
            returnToSource = false
        }
    }
    Column {
        IslandOption(R.string.island_enabled, options.enabled, master) { enabled -> preferences.change { it.copy(enabled = enabled) } }
        BasicText(
            stringResource(R.string.island_cost) + "\n" + stringResource(R.string.island_playback_hint),
            style = Type.Caption.copy(color = Day.muted),
            modifier = Modifier.padding(horizontal = HaloSettingsMaterial.rowInset.dp, vertical = 4.dp),
        )
        if (options.enabled) {
            IslandOption(R.string.island_music, options.music, info) { enabled -> preferences.change { it.copy(music = enabled) } }
            if (options.music) {
                val selected = if (choosing) candidates.filter { it.packageName in options.musicPackages } else candidates
                val sourceLabel = when (selected.size) {
                    0 -> stringResource(R.string.island_no_source)
                    1 -> selected.single().label
                    else -> stringResource(R.string.island_sources_selected, selected.size)
                }
                IslandSettingRow(stringResource(R.string.island_source), sourceLabel,
                    sourceButton, arrow = true, onClick = { choosing = true })
                IslandSettingRow(
                    stringResource(R.string.island_access),
                    status?.let { stringResource(it) } ?: "…",
                    arrow = !noEntry,
                ) {
                    if (noEntry) {
                        android.widget.Toast.makeText(context, R.string.island_access_missing, android.widget.Toast.LENGTH_LONG).show()
                    } else verifySystemAccess {
                        TvSheet(context).ask(context.getString(R.string.sheet_music),
                            context.getString(R.string.island_access_hint), context.getString(R.string.sheet_open),
                            R.drawable.ph_music_notes) {
                            couldNotOpen = !runCatching {
                                val intent = SystemProbe.revivalSettingsIntent(context) ?: return@runCatching false
                                context.startActivity(intent)
                                true
                            }.getOrDefault(false)
                        }
                    }
                }
                BasicText(stringResource(when {
                    noEntry -> R.string.island_access_missing
                    couldNotOpen -> R.string.island_access_manual
                    else -> R.string.island_access_hint
                }),
                    style = Type.Caption.copy(color = Day.muted),
                    modifier = Modifier.padding(horizontal = HaloSettingsMaterial.rowInset.dp, vertical = 4.dp))
            }
        }
        BasicText(stringResource(R.string.island_media_hint),
            style = Type.Caption.copy(color = Day.muted),
            modifier = Modifier.padding(horizontal = HaloSettingsMaterial.rowInset.dp, vertical = 4.dp))
    }
}

@Composable
private fun IslandOption(label: Int, current: Boolean, requester: FocusRequester? = null, choose: (Boolean) -> Unit) {
    IslandSettingRow(stringResource(label), requester = requester, toggle = current) {
        choose(!current)
    }
}

@Composable
private fun IslandAppPicker(apps: List<AppEntry>, selected: Set<String>, onClose: () -> Unit, onToggle: (String) -> Unit) {
    val first = remember { FocusRequester() }
    val done = remember { FocusRequester() }
    val initialApp = remember(apps) { apps.indexOfFirst { it.packageName in selected }.coerceAtLeast(0) }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = initialApp)
    RemoteDialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = 440.dp).fillMaxWidth()
                .background(Day.panel, Day.panelShape).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicText(stringResource(R.string.island_source), style = Type.Title.copy(color = Day.ink, fontWeight = FontWeight.SemiBold))
            BasicText(stringResource(if (apps.isEmpty()) R.string.island_empty_sources else R.string.island_sources_hint),
                style = Type.Caption.copy(color = Day.muted))
            LazyColumn(state = list, modifier = Modifier.heightIn(max = 288.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                    val checked = app.packageName in selected
                    IslandSettingRow(app.label, requester = if (index == initialApp) first else null,
                        check = checked, modifier = Modifier.semantics {
                            role = Role.Checkbox
                            toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                        }.focusProperties { right = done }) {
                        onToggle(app.packageName)
                    }
                }
            }
            IslandSettingRow(stringResource(R.string.island_sources_done), requester = done, onClick = onClose)
        }
        RemoteDialogInitialFocus(first.takeIf { apps.isNotEmpty() }, done)
    }
}

@Composable
private fun IslandSettingRow(
    title: String,
    value: String? = null,
    requester: FocusRequester? = null,
    toggle: Boolean? = null,
    arrow: Boolean = false,
    check: Boolean = false,
    highlight: Boolean? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val sidebar = LocalSettingsSidebarFocus.current
    Pressable(onClick, modifier.fillMaxWidth().focusProperties {
        if (sidebar != null) left = sidebar
    }, focusRequester = requester, focusedScale = 1f) { state ->
        val focused = highlight ?: state.focused
        val fg = if (focused) Color.White else Day.ink
        Row(
            Modifier.fillMaxWidth().heightIn(min = HaloSettingsMaterial.rowHeight.dp)
                .optionSurface(focused, if (LocalGroupedOptions.current) Color.Transparent else Day.row,
                    HaloSettingsMaterial.rowRadius.dp, divider = LocalGroupedOptions.current)
                .padding(horizontal = HaloSettingsMaterial.rowInset.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HaloSettingsMaterial.rowGap.dp),
        ) {
            BasicText(title, Modifier.weight(1f), style = Type.Body.copy(color = fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (toggle != null) app.orchard.tv.ui.wallpaper.VistaToggle(toggle)
            if (value != null) BasicText(value, Modifier.widthIn(max = 208.dp),
                style = Type.Body.copy(fontSize = HaloSettingsMaterial.valueSize.sp,
                    color = if (focused) fg else Color(HaloSettingsMaterial.rowValue)), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (arrow) GlyphIcon(Glyph.ChevronRight, if (focused) fg else Color(HaloSettingsMaterial.arrow),
                HaloSettingsMaterial.valueArrow.dp)
            if (check) GlyphIcon(Glyph.Check, if (focused) fg else Color(HaloSettingsMaterial.accent),
                HaloSettingsMaterial.selectionMark.dp)
        }
    }
}
