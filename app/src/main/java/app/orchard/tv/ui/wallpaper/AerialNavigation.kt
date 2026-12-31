package app.orchard.tv.ui.wallpaper

/** Move to preview only after the rightmost populated cell of a grid row. */
internal fun galleryRowEndsAt(index: Int, count: Int, columns: Int): Boolean =
    columns > 0 && index >= 0 && index < count && (index % columns == columns - 1 || index == count - 1)
