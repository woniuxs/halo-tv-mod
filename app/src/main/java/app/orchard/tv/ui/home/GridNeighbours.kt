// HaloTV 5.0 — LICENSE-HaloTV.md, see LICENSE-SCOPE.md
package app.orchard.tv.ui.home

import app.orchard.tv.settings.DockSize

/** Horizontal repeat cycles through occupied cells only. */
internal inline fun gridNeighbours(
    index: Int, size: Int, columns: Int,
    previous: (Int) -> Unit, next: (Int) -> Unit, above: (Int) -> Unit, below: (Int) -> Unit,
) {
    if (columns <= 0 || index !in 0 until size) return
    previous(DockSize.horizontal(index, size, columns, -1))
    next(DockSize.horizontal(index, size, columns, 1))
    if (index >= columns) above(index - columns)
    if (index / columns < (size - 1) / columns) below(minOf(index + columns, size - 1))
}
