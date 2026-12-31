package app.orchard.tv.settings

import android.app.Dialog
import android.content.Context
import app.orchard.tv.R
import app.orchard.tv.system.Sounds
import app.orchard.tv.ui.components.TvSheet
import app.orchard.tv.ui.theme.Glyph

/** The platform window isolates key presses from the menu beneath it, including on Lite. */
internal enum class TilePrompt(val glyph: Glyph, val title: Int, val detail: Int, val accept: Int) {
    Hide(Glyph.EyeSlash, R.string.menu_hide, R.string.tile_hide_detail, R.string.tile_hide),
    Ungroup(Glyph.Folder, R.string.menu_ungroup, R.string.tile_ungroup_detail, R.string.menu_ungroup),
    Info(Glyph.Info, R.string.menu_info, R.string.tile_info_detail, R.string.tile_details),
    Uninstall(Glyph.Trash, R.string.menu_uninstall, R.string.tile_remove_detail, R.string.tile_continue),
    Replace(Glyph.Power, R.string.tile_replace, R.string.v5_replace, R.string.v5_replace_yes);

    fun show(context: Context, name: String, commit: () -> Unit): Dialog =
        TvSheet(context).ask(context.getString(title), context.getString(detail, name), context.getString(accept),
            glyph.icon, danger = this == Uninstall, onAccept = commit).apply {
            setOnKeyListener { _, _, event -> Sounds.editorKey(event); false }
            setCanceledOnTouchOutside(true)
        }
}
