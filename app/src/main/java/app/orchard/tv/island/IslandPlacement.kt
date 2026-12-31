package app.orchard.tv.island

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned

internal enum class IslandPosition(val height: Float) {
    Left(42f), Right(42f), Center(42f), Status(23f);

    companion object {
        fun forClock(clock: Int) = when (clock) {
            1 -> Right
            2 -> Center
            3 -> Status
            else -> Left
        }
    }
}

internal enum class IslandClockPart { Greeting, Avatar, Time, Date, Weather, Capacity, Block }

/** The clock reports the actual text rectangles after layout, including the clock's scale. */
internal class IslandClockBounds {
    val areas = mutableStateMapOf<IslandClockPart, Rect>()

    fun Modifier.trackIslandClock(part: IslandClockPart): Modifier = onGloballyPositioned { coordinates ->
        val area = coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = false)
        if (!area.isEmpty) areas[part] = area else areas.remove(part)
    }
}

/** Use the final measured clock bounds, including font scaling and optional date/weather. */
internal fun placeIsland(
    position: IslandPosition, screenWidth: Float, dockLeft: Float, bottom: Float,
    clock: Rect, statusRight: Float, wanted: Size,
): Rect? {
    val inline = position == IslandPosition.Status
    val width = minOf(wanted.width, if (inline) statusRight - clock.right - 8f else screenWidth * .50f)
    if (width < 65f) return null
    val x = when (position) {
        IslandPosition.Left -> dockLeft
        IslandPosition.Right -> screenWidth - dockLeft - width
        IslandPosition.Center -> (screenWidth - width) / 2
        IslandPosition.Status -> clock.right + 8f
    }
    val y = if (inline) clock.center.y - wanted.height / 2f else clock.bottom + 10f
    val height = minOf(wanted.height, bottom - y)
    if (height < (if (inline) 19f else 32f)) return null
    return Rect(x, y, x + width, y + height)
}

/** Keep the same edge even in a crowded layout. Use a compact player before covering other rows. */
internal fun musicCardArea(
    position: IslandPosition, anchor: Rect, screenWidth: Float, dockTop: Float, obstacles: List<Rect>,
): Rect {
    val width = maxOf(anchor.width, 432f).coerceAtMost((screenWidth - 16f).coerceAtLeast(anchor.width))
    val left = (when (position) { IslandPosition.Center -> anchor.center.x - width / 2; IslandPosition.Right -> anchor.right - width; else -> anchor.left })
        .coerceIn(8f, (screenWidth - width - 8f).coerceAtLeast(8f))
    val floor = obstacles.filter { it.right > left && it.left < left + width && it.top >= anchor.bottom }
        .minOfOrNull { it.top } ?: dockTop
    val room = minOf(floor, dockTop) - anchor.top - 7f
    val height = maxOf(anchor.height, room.coerceIn(64f, 82f))
    val top = minOf(anchor.top, dockTop - height).coerceAtLeast(0f)
    return Rect(left, top, left + width, top + height)
}

internal fun musicPivot(position: IslandPosition, anchor: Rect, card: Rect): Float = when {
    position == IslandPosition.Center -> .5f
    card.width - anchor.width < .5f -> 0f
    else -> ((anchor.left - card.left) / (card.width - anchor.width)).coerceIn(0f, 1f)
}
