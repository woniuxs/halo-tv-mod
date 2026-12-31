package app.orchard.tv.ui.home
import app.orchard.tv.ui.theme.LocalReducedMotion

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.orchard.tv.apps.AppEntry
import app.orchard.tv.R
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.editFolderName
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.sp
import app.orchard.tv.ui.components.dismissOnTap
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.theme.HaloText as BasicText

/**
 * An open folder, as on tvOS: its name over its apps, at Home's tile size, on Home blurred and
 * dimmed. Apps open from here as from Home; holding one gives its menu, which comes back here.
 * Back closes the folder, and focus returns to its tile.
 */
@Composable
fun FolderView(
    name: String?,
    apps: List<AppEntry>,
    /** Open; the folder may still be on screen under its app's menu without taking keys. */
    visible: Boolean,
    enabled: Boolean,
    canEdit: Boolean,
    rename: (String) -> Unit,
    /** The app being moved inside this folder, which follows the remote; null when none is. */
    movingKey: String? = null,
    tileW: Dp,
    tileH: Dp,
    gap: Dp,
    columns: Int,
    onLaunch: (AppEntry, Rect?) -> Unit,
    onLongPress: (AppEntry, Rect?) -> Unit,
    onDismiss: () -> Unit,
) {
    val shownName = rememberLatest(name) ?: return
    val shownApps = rememberLatest(apps.takeIf { it.isNotEmpty() }) ?: return
    val requesters = remember(visible) { HashMap<String, FocusRequester>() }
    val editFocus = remember { FocusRequester() }
    val allowRename = canEdit && movingKey == null
    val context = LocalContext.current
    fun requester(key: String) = requesters.getOrPut(key) { FocusRequester() }
    var focusedKey by remember(shownName) { mutableStateOf<String?>(null) }
    var focusedRow by remember(shownName) { mutableIntStateOf(-1) }
    var focusedSlot by remember(shownName) { mutableIntStateOf(0) }
    // The app whose menu is open: a closing menu hands focus to whatever lies under it first.
    var menuKey by remember(shownName) { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    // Where each row and the folder's window are, to scroll a focused row into sight.
    val rows = remember(visible) { HashMap<Int, LayoutCoordinates>() }
    var window by remember(visible) { mutableStateOf<LayoutCoordinates?>(null) }
    val ringRoom = with(LocalDensity.current) { 20.dp.toPx() }
    /**
     * Scrolls the row whole into sight: with the room under it (its zoom, ring and name, which lie
     * outside the tile's box), and a little over it for the ring. Focus alone scrolled only the
     * tile's own box in, and in a folder of four rows the last one stayed cut by the screen's edge
     * (issue #1748). Above the focus's own scroll in priority, so that one cannot cut it short.
     */
    fun showRow(r: Int) {
        val w = window?.takeIf { it.isAttached } ?: return
        val row = rows[r]?.takeIf { it.isAttached } ?: return
        val box = w.localBoundingBoxOf(row, clipBounds = false)
        val needed = when {
            // The first row with the folder's name over it, as it opened.
            r == 0 && scroll.value > 0 -> -scroll.value.toFloat()
            box.top - ringRoom < 0f -> box.top - ringRoom
            box.bottom > w.size.height -> box.bottom - w.size.height
            else -> return
        }
        scope.launch {
            scroll.scroll(MutatePriority.UserInput) {
                var done = 0f
                animate(0f, needed, animationSpec = tween(Motion.profile.grid, easing = Motion.Follow)) { v, _ -> done += scrollBy(v - done) }
            }
        }
    }
    BackHandler(enabled = visible && enabled, onBack = onDismiss)
    // On opening, the first app; back from a menu, the app it was for, or its neighbour if it left.
    LaunchedEffect(visible, enabled, shownApps, movingKey) {
        if (!visible || !enabled) return@LaunchedEffect
        withFrameNanos { }
        // A move and a layout refresh can land on the same frame. Request only one target.
        val wanted = movingKey ?: menuKey ?: focusedKey
        menuKey = null
        val index = shownApps.indexOfFirst { it.key == wanted }.takeIf { it >= 0 }
            ?: focusedSlot.coerceIn(0, shownApps.lastIndex)
        focusedSlot = index
        runCatching { requester(shownApps[index].key).requestFocus() }
    }

    AnimatedVisibility(
        visible = visible,
        enter = if (LocalReducedMotion.current) androidx.compose.animation.EnterTransition.None else
            fadeIn(tween(Motion.profile.focus, easing = Motion.Follow)) + scaleIn(tween(Motion.profile.focus, easing = Motion.Follow), initialScale = .964f),
        exit = if (LocalReducedMotion.current) androidx.compose.animation.ExitTransition.None else
            fadeOut(tween(Motion.profile.header, easing = Motion.Follow)) + scaleOut(tween(Motion.profile.header, easing = Motion.Follow), targetScale = .964f),
        modifier = Modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().dismissOnTap(onDismiss).background(Color(0x38102751))) {
            if (canEdit && movingKey == null) BasicText(stringResource(R.string.vista_help),
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 54.dp, bottom = 28.dp),
                style = Type.Body.copy(color = Color(0xE8FFFFFF), fontSize = 14.sp))
            val inset = 83.dp
            // Home's tile can be wider than the folder allows. Fit the whole row before measuring
            // its children, so the last item does not get only the leftover width.
            val fittedWidth = with(LocalDensity.current) {
                val available = maxWidth.roundToPx() - 2 * inset.roundToPx() - (columns - 1) * gap.roundToPx()
                minOf(tileW.roundToPx(), (available / columns).coerceAtLeast(1)).toDp()
            }
            val fittedHeight = tileH * (fittedWidth / tileW)
            if (visible) TileFaces.WarmRows(shownApps, focusedRow.coerceAtLeast(0), columns, fittedWidth, fittedHeight)
            Row(Modifier.fillMaxWidth().padding(start = 51.dp, end = 43.dp, top = 33.dp),
                verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(Glyph.ChevronLeft, Color.White, 23.dp)
                BasicText(shownName, style = Type.LargeTitle, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 14.dp))
                if (allowRename) {
                    Pressable(onClick = { editFolderName(context, shownName, rename) }, enabled = enabled,
                        focusRequester = editFocus, focusedScale = 1f,
                        modifier = Modifier.padding(end = 27.dp).focusProperties {
                            down = requester(shownApps[focusedSlot.coerceIn(0, shownApps.lastIndex)].key)
                        }) { state ->
                        val ink = if (state.focused) Color(0xff162340) else Color.White
                        Row(Modifier.background(if (state.focused) Color.White else Color(0x30FFFFFF), RoundedCornerShape(50))
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            GlyphIcon(Glyph.Pencil, ink, 15.dp)
                            BasicText(stringResource(R.string.menu_rename_folder), style = Type.Body.copy(color = ink, fontSize = 14.sp))
                        }
                    }
                }
                BasicText(java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
                    style = Type.Headline)
            }
            Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 53.dp, vertical = 85.dp)
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(Color(0x745570A1), Color(0x88344D73))), RoundedCornerShape(48.dp))
                    .onPlaced { window = it }
                    .verticalScroll(scroll)
                    // Room around the grid for a focused tile's zoom and its name.
                    .padding(start = 29.dp, end = 29.dp, top = 39.dp, bottom = 18.dp),
            ) {

                shownApps.chunked(columns).forEachIndexed { r, row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        modifier = Modifier.onPlaced { rows[r] = it }.padding(bottom = 50.dp),
                    ) {
                        row.forEachIndexed { column, app ->
                            key(app.key) {
                                AppTile(
                                    label = app.label,
                                    inFolder = true,
                                    showName = true,
                                    component = app.component,
                                    art = app.art,
                                    width = fittedWidth,
                                    height = fittedHeight,
                                    focusRequester = requester(app.key),
                                    enabled = enabled,
                                    moving = app.key == movingKey,
                                    rowEnd = column == row.lastIndex,
                                    modifier = Modifier.focusProperties {
                                        if (column == 0) left = FocusRequester.Cancel
                                        if (r == 0) up = if (allowRename) editFocus else FocusRequester.Cancel
                                    },
                                    onFocused = {
                                        focusedKey = app.key
                                        focusedSlot = r * columns + column
                                        // A move within this row should leave its scroll animation alone.
                                        if (focusedRow != r) {
                                            focusedRow = r
                                            showRow(r)
                                        }
                                    },
                                    // While an app moves, a tap opens nothing (OK ends the move on Home's keys).
                                    onClick = { bounds -> if (movingKey == null) onLaunch(app, bounds) },
                                    onLongPress = { bounds -> if (movingKey == null) { menuKey = app.key; onLongPress(app, bounds) } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
