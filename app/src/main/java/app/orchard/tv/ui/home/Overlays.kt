package app.orchard.tv.ui.home
import app.orchard.tv.ui.theme.LocalReducedMotion

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.orchard.tv.R
import app.orchard.tv.settings.TilePrompt
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.alpha
import app.orchard.tv.apps.AppEntry
import app.orchard.tv.apps.CustomIcons
import app.orchard.tv.apps.SourceDevice
import app.orchard.tv.apps.SourceLooks
import app.orchard.tv.apps.Folder
import app.orchard.tv.settings.DockSize
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.components.dismissOnTap
import app.orchard.tv.ui.components.editFolderName
import app.orchard.tv.ui.wallpaper.Day
import app.orchard.tv.ui.wallpaper.optionSurface
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.ui.components.smoothBorder
import app.orchard.tv.ui.components.smoothCut
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Palette
import app.orchard.tv.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import app.orchard.tv.ui.theme.HaloText as BasicText

/** Keeps the last non-null value, so an overlay still has its content while it animates out. */
@Composable
fun <T : Any> rememberLatest(value: T?): T? {
    val holder = remember { arrayOfNulls<Any>(1) }
    if (value != null) holder[0] = value
    @Suppress("UNCHECKED_CAST")
    return holder[0] as T?
}

/** A row in a glass menu: transparent at rest, the tvOS white plate when focused. */
@Composable
fun MenuRow(
    glyph: Glyph,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    destructive: Boolean = false,
    trailing: String? = null,
    rowHeight: Dp = 44.dp,
    iconSize: Dp = 18.dp,
) {
    Pressable(onClick = onClick, focusRequester = focusRequester, focusedScale = 1.008f, modifier = modifier.fillMaxWidth()) { state ->
        val light = LocalLightMenu.current
        val tile = if (light) Modifier.optionSurface(state.focused, Day.row,
            app.orchard.tv.ui.components.HaloSettingsMaterial.rowRadius.dp) else {
            val bg by animateColorAsState(if (state.focused) Palette.Focus else Color(0x20FFFFFF),
                tween(115, easing = Motion.EaseOut), label = "row-bg")
            Modifier.background(bg, RoundedCornerShape(50))
        }
        val fg = when {
            light && state.focused -> Color.White
            light -> if (destructive) Color(0xFFAF173D) else Color(0xFF101A31)
            state.focused -> if (destructive) Color(0xFFD70015) else Palette.OnFocus
            destructive -> Palette.Red
            else -> Palette.Label
        }
        Row(
            Modifier
                .fillMaxWidth()
                .then(tile)
                .height(rowHeight)
                .padding(horizontal = if (light) app.orchard.tv.ui.components.HaloSettingsMaterial.rowInset.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlyphIcon(glyph, fg, iconSize, fit = iconSize == 20.dp)
            BasicText(text, style = Type.Body.copy(color = fg), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (trailing == "›") {
                GlyphIcon(Glyph.ChevronRight, fg.copy(alpha = 0.75f), 13.dp)
            } else if (trailing != null) {
                BasicText(
                    trailing,
                    style = Type.Callout.copy(color = fg.copy(alpha = 0.75f)),
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp),
                )
            }
        }
    }
}

private enum class MenuPage { Main, Folders, Rename, Device }

internal val LocalLightMenu = androidx.compose.runtime.staticCompositionLocalOf { true }

private val MenuWidth = 495.dp

/**
 * Long-press menu, opening out of the tile it belongs to. Choosing a folder or a folder's name
 * opens a list in the same menu; Back returns from it.
 */
@Composable
fun AppMenu(
    app: AppEntry?,
    anchor: Rect?,
    /** The menu belongs to an app inside a folder. */
    inFolder: Boolean,
    /** The folders on Home, for Move to Folder. */
    folders: List<Folder>,
    onMove: (String) -> Unit,
    onHide: (String) -> Unit,
    onInfo: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onUnpin: (String) -> Unit,
    onResetIcon: (String) -> Unit,
    /** Opens [AppEntry.key] when the TV is switched on, or stops opening it. */
    onBootTarget: (String) -> Unit,
    /** What is plugged into a pinned input, by its input id; null puts the input's own tile back. */
    onSourceDevice: (String, SourceDevice?) -> Unit,
    /** Into folder id, or a new folder when null. */
    onToFolder: (String, String?) -> Unit,
    onOutOfFolder: (String) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onUngroup: (String) -> Unit,
    onDismiss: () -> Unit,
    onRebind: (String) -> Unit = {},
) {
    val visible = app != null
    val shownApp = rememberLatest(app) ?: return
    
    val first = remember { FocusRequester() }
    val origin = TransformOrigin.Center
    val scroll = rememberScrollState()
    var page by remember(shownApp.key, visible) { mutableStateOf(MenuPage.Main) }
    val context = LocalContext.current
    var prompt by remember(shownApp.key, visible) { mutableStateOf<android.app.Dialog?>(null) }
    DisposableEffect(shownApp.key, visible) {
        onDispose { prompt?.dismiss() }
    }
    fun ask(action: TilePrompt, accept: () -> Unit) {
        if (!visible || prompt != null) return
        prompt = action.show(context, shownApp.label, accept).apply {
            setOnDismissListener { prompt = null }
        }
    }
    val folder = shownApp.folder
    val holder = folders.firstOrNull { shownApp.key in it.apps }
    // Most entries already have an answer from the catalogue. Rare shortcuts
    // without artwork resolve asynchronously, keeping disk IO out of composition.
    val customIcon by androidx.compose.runtime.key(shownApp.key, CustomIcons.version) {
        val known = remember { CustomIcons.cachedPresence(shownApp.key) }
        produceState(initialValue = known == true) {
            if (known == null) value = withContext(Dispatchers.IO) { CustomIcons.has(shownApp.key) }
        }
    }

    BackHandler(enabled = visible) { if (page != MenuPage.Main) page = MenuPage.Main else onDismiss() }
    LaunchedEffect(visible, page) {
        if (visible) {
            scroll.scrollTo(0)
            withFrameNanos { }
            runCatching { first.requestFocus() }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            // A tap beside the menu closes it, as Back does.
            .then(if (visible) Modifier.dismissOnTap(onDismiss) else Modifier)
            .background(if (visible) Color(0x5807132F) else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = if (LocalReducedMotion.current) androidx.compose.animation.EnterTransition.None else
                fadeIn(tween(Motion.profile.focus, easing = Motion.Follow)) + scaleIn(tween(Motion.profile.focus, easing = Motion.Follow), initialScale = .964f, transformOrigin = origin),
            exit = if (LocalReducedMotion.current) androidx.compose.animation.ExitTransition.None else
                fadeOut(tween(Motion.profile.header, easing = Motion.Follow)) + scaleOut(tween(Motion.profile.header, easing = Motion.Follow), targetScale = .964f, transformOrigin = origin),
        ) {
            Column(
                Modifier
                    .width(MenuWidth)
                    .alpha(if (prompt == null) 1f else 0f)
                    .consumeTaps()
                    .heightIn(max = 484.dp)
                    .background(Day.panel, Day.panelShape)
                    .padding(horizontal = 24.dp, vertical = 22.dp)
                    .then(if (page == MenuPage.Device) Modifier else Modifier.verticalScroll(scroll)),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                val title = when (page) {
                    MenuPage.Main -> shownApp.label
                    MenuPage.Folders -> stringResource(R.string.menu_to_folder)
                    MenuPage.Rename -> stringResource(R.string.menu_rename_folder)
                    MenuPage.Device -> stringResource(R.string.menu_source_device)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    if (shownApp.source == null) MiniTile(shownApp, false, Modifier.width(85.dp).height(48.dp))
                    BasicText(title, style = Type.Title.copy(color = Day.ink), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Box(Modifier.size(34.dp).background(Day.row, RoundedCornerShape(12.dp))
                        .dismissOnTap(onDismiss), contentAlignment = Alignment.Center) {
                        BasicText("×", style = Type.Title.copy(color = Day.ink))
                    }
                }
                when (page) {
                    MenuPage.Main -> when {
                        folder != null -> {
                            MenuRow(Glyph.Move, stringResource(R.string.menu_move), { onMove(shownApp.key) }, focusRequester = first)
                            MenuRow(Glyph.Pencil, stringResource(R.string.menu_rename_folder), { page = MenuPage.Rename }, trailing = "›")
                            MenuRow(Glyph.Folder, stringResource(R.string.menu_ungroup), { ask(TilePrompt.Ungroup) { onUngroup(folder.id) } })
                        }
                        else -> {
                            // In a folder too: its apps keep an order of their own (issue #1344).
                            MenuRow(Glyph.Move, stringResource(R.string.menu_move), { onMove(shownApp.key) }, focusRequester = first)
                            if (inFolder) MenuRow(Glyph.Folder, stringResource(R.string.menu_out_of_folder), { onOutOfFolder(shownApp.key) })
                            MenuRow(Glyph.Folder, stringResource(R.string.menu_to_folder), { page = MenuPage.Folders }, trailing = "›")
                            if (shownApp.source != null) {
                                // A pinned TV input: no app info or uninstall, and "remove" unpins it.
                                MenuRow(Glyph.Input, stringResource(R.string.v5_port),
                                    { onRebind(shownApp.source.id) }, trailing = "›")
                                MenuRow(Glyph.Input, stringResource(R.string.menu_source_device), { page = MenuPage.Device },
                                    trailing = SourceLooks.of(shownApp.source.id)?.device?.let { stringResource(it.label) + "  ›" } ?: "›")
                                if (customIcon) {
                                    MenuRow(Glyph.Photo, stringResource(R.string.menu_reset_icon), { onResetIcon(shownApp.key) })
                                }
                                MenuRow(Glyph.EyeSlash, stringResource(R.string.menu_unpin_source), { onUnpin(shownApp.key) })
                            } else {
                                MenuRow(Glyph.EyeSlash, stringResource(R.string.menu_hide), { ask(TilePrompt.Hide) { onHide(shownApp.key) } })
                                // A picture chosen on the phone page; changing it is done there.
                                if (customIcon) {
                                    MenuRow(Glyph.Photo, stringResource(R.string.menu_reset_icon), { onResetIcon(shownApp.key) })
                                }
                                if (shownApp.shortcut == null) MenuRow(Glyph.Info, stringResource(R.string.menu_info), { ask(TilePrompt.Info) { onInfo(shownApp.key) } })
                            }
                            // What the TV starts on, for homes that switch it on to watch television.
                            val boots = shownApp.source?.let { it.id == AerialSettings.bootSource } ?: (shownApp.key == AerialSettings.bootApp)
                            MenuRow(
                                if (boots) Glyph.Check else Glyph.Power,
                                stringResource(if (boots) R.string.menu_boot_off else R.string.menu_boot_on),
                                { onBootTarget(shownApp.key) },
                            )
                            if (shownApp.removable) {
                                MenuRow(Glyph.Trash, stringResource(R.string.menu_uninstall), { ask(TilePrompt.Uninstall) { onUninstall(shownApp.key) } }, destructive = true)
                            }
                        }
                    }
                    MenuPage.Folders -> {
                        MenuRow(Glyph.Folder, stringResource(R.string.menu_new_folder), { onToFolder(shownApp.key, null) }, focusRequester = first)
                        // The folder the app is already in is not offered.
                        folders.filter { it.id != holder?.id }.forEach { f ->
                            MenuRow(Glyph.Folder, f.name, { onToFolder(shownApp.key, f.id) })
                        }
                    }
                    MenuPage.Device -> {
                        // Picking one names the tile after the device, as folders take a name from
                        // a list: typing on a remote is slow. A name of one's own is typed on the
                        // phone page. The tile's current choice comes first, ticked.
                        val source = shownApp.source
                        val current = source?.let { SourceLooks.of(it.id)?.device }
                        val choices = listOfNotNull(current) + listOf(null) + SourceDevice.entries.filter { it != current }
                        Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            choices.forEachIndexed { i, device ->
                                MenuRow(
                                    if (device == current) Glyph.Check else Glyph.Input,
                                    device?.let { stringResource(it.label) } ?: (source?.label ?: ""),
                                    { source?.let { onSourceDevice(it.id, device) } },
                                    focusRequester = if (i == 0) first else null,
                                    trailing = if (device == null) stringResource(R.string.menu_source_plain) else null,
                                    rowHeight = 38.dp,
                                )
                            }
                        }
                    }
                    MenuPage.Rename -> {
                        if (folder != null) {
                            MenuRow(Glyph.Pencil, stringResource(R.string.menu_custom_folder_name), {
                                editFolderName(context, folder.name) { onRenameFolder(folder.id, it) }
                            }, focusRequester = first, trailing = "›")
                        }
                        val names = context.resources.getStringArray(R.array.folder_names).toList()
                        val current = folder?.name
                        // The folder's own name first, ticked, so OK on it changes nothing.
                        (listOfNotNull(current) + names.filter { it != current }).forEach { name ->
                            MenuRow(
                                if (name == current) Glyph.Check else Glyph.Pencil, name,
                                { folder?.let { onRenameFolder(it.id, name) } },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A small, flat copy of a tile for lists. */
@Composable
fun MiniTile(app: AppEntry, focused: Boolean, modifier: Modifier = Modifier, framed: Boolean = true) {
    // As AppTile: the artwork cut to the continuous outline once, in the background, and until then
    // drawn as it is inside the layer's plain rounded clip, which holds the outline.
    var px by remember { mutableStateOf(IntSize.Zero) }
    val corner = DockSize.corner(px.width.toFloat(), 0)
    val radius = with(LocalDensity.current) { corner.toDp() }
    val face by produceState<ImageBitmap?>(null, app.art.back, px) {
        if (px.width > 0 && px.height > 0) {
            value = withContext(Dispatchers.Default) { smoothCut(app.art.back.asAndroidBitmap(), px.width, px.height, corner).asImageBitmap() }
        }
    }
    Canvas(
        modifier
            .onSizeChanged { px = it }
            .clip(RoundedCornerShape(radius))
            .then(if (framed) Modifier.smoothBorder(if (focused) 2.dp else 1.dp, if (focused) Palette.Focus else Palette.Hairline, radius) else Modifier),
    ) {
        drawImage(face ?: app.art.back, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
        app.art.fore?.let {
            val at = app.art.foreAt
            drawImage(
                it,
                dstOffset = IntOffset((at.left * size.width).roundToInt(), (at.top * size.height).roundToInt()),
                dstSize = IntSize((at.width * size.width).roundToInt(), (at.height * size.height).roundToInt()),
                filterQuality = FilterQuality.Medium,
            )
        }
        // Draw the disabled tint inside the exact same mask as the art, even while scaling.
    }
}

/** Hidden apps, to put back on Home. Reached from Control Center. */
@Composable
fun HiddenAppsSheet(
    visible: Boolean,
    apps: List<AppEntry>,
    onUnhide: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    val done = remember { FocusRequester() }
    BackHandler(enabled = visible, onBack = onDismiss)
    LaunchedEffect(visible, apps.size) {
        if (visible) {
            withFrameNanos { }
            runCatching { (if (apps.isEmpty()) done else first).requestFocus() }
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180, easing = Motion.EaseOut)),
        exit = fadeOut(tween(140, easing = Motion.EaseOut)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize().background(Day.backdrop).consumeTaps()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 30.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    GlyphIcon(Glyph.ChevronLeft, Day.ink, 17.dp)
                    Spacer(Modifier.width(6.dp))
                    BasicText(stringResource(R.string.hidden_title), Modifier.weight(1f), style = Type.LargeTitle.copy(color = Day.ink))
                    Pressable(onClick = onDismiss, focusRequester = done, focusedScale = 1f) { state ->
                        val ink = if (state.focused) Color.White else Day.ink
                        Row(Modifier.height(40.dp).optionSurface(state.focused, Day.row, 20.dp).padding(horizontal = 24.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            GlyphIcon(Glyph.Check, ink, 15.dp)
                            BasicText(stringResource(R.string.v5_done), style = Type.Headline.copy(color = ink))
                        }
                    }
                }
                if (apps.isEmpty()) {
                    Column(Modifier.fillMaxWidth().weight(1f).padding(bottom = 38.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Box(Modifier.size(74.dp).background(Color(0x28FFFFFF), RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                            GlyphIcon(Glyph.Check, Day.blue, 35.dp)
                        }
                        Spacer(Modifier.height(16.dp))
                        BasicText(stringResource(R.string.hidden_empty), style = Type.Title.copy(color = Day.ink))
                    }
                } else {
                    BasicText(stringResource(R.string.hidden_hint), style = Type.Body.copy(color = Day.muted),
                        modifier = Modifier.padding(top = 10.dp, bottom = 24.dp))
                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterVertically)) {
                        apps.chunked(5).forEachIndexed { r, row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                                row.forEachIndexed { c, app ->
                                    Pressable(onClick = { onUnhide(app.key) },
                                        focusRequester = if (r == 0 && c == 0) first else null, focusedScale = 1.08f) { state ->
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            MiniTile(app, state.focused, Modifier.size(132.dp, 74.dp))
                                            Spacer(Modifier.height(8.dp))
                                            BasicText(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                style = Type.Callout.copy(color = if (state.focused) Day.blue else Day.ink,
                                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                                                modifier = Modifier.width(132.dp))
                                        }
                                    }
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
 * A line at the top of the screen that confirms a choice and goes away by itself (HomeViewModel
 * .notify): glass, like the menus, falling in from the top edge.
 */
@Composable
fun NoticeBanner(text: String?, modifier: Modifier = Modifier, glyph: Glyph = Glyph.Power, ink: Color = Color.White) {
    val shown = rememberLatest(text) ?: return
    val style = if (app.orchard.tv.settings.Restricted.active) 0 else AerialSettings.plateStyle
    val fill = Color(app.orchard.tv.settings.DockSize.glassWash(style, ink.green < .5f, false))
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    AnimatedVisibility(
        visible = text != null,
        modifier = modifier,
        enter = fadeIn(tween(Motion.profile.header)) + slideInVertically(tween(Motion.profile.focus, easing = Motion.Follow)) { -it / 6 },
        exit = fadeOut(tween(Motion.profile.header)) + slideOutVertically(tween(Motion.profile.header, easing = Motion.Follow)) { -it / 6 },
    ) {
        Row(
            Modifier
                .widthIn(max = 520.dp)
                .background(fill, shape)
                .border(1.dp, Color(app.orchard.tv.settings.DockSize.glassRim(style)), shape)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlyphIcon(glyph, ink, 16.dp)
            BasicText(shown, style = Type.Callout.copy(color = ink), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
