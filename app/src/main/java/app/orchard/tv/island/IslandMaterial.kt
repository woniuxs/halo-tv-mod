package app.orchard.tv.island

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.orchard.tv.ui.home.NEUTRAL_DOCK_TINT
import app.orchard.tv.ui.home.PlateTint
import app.orchard.tv.ui.home.dockSampleOpacity
import app.orchard.tv.ui.home.dockTextWash
import app.orchard.tv.ui.home.STILL_DOCK_RIM_ALPHA
import app.orchard.tv.ui.home.VIDEO_DOCK_RIM_ALPHA
import app.orchard.tv.ui.home.VIDEO_DOCK_FILL_ALPHA
import kotlin.math.roundToInt

internal enum class IslandMaterial { Frosted, Liquid, Plain;
    companion object {
        fun fromDock(style: Int): IslandMaterial = when (style) {
            0 -> Frosted
            1 -> Liquid
            else -> Plain
        }
    }
}

internal data class IslandSurface(
    val material: IslandMaterial = IslandMaterial.Plain,
    val screen: Size = Size.Zero,
    val frost: ImageBitmap? = null,
    val moving: Boolean = false,
    val ink: Color = Color.White,
    val dockTint: () -> Color = { Color(NEUTRAL_DOCK_TINT) },
)

private val plateFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(PlateTint))

internal val IslandSurface.rim: Color
    get() = if (material == IslandMaterial.Liquid) Color.White.copy(alpha = if (moving) VIDEO_DOCK_RIM_ALPHA else STILL_DOCK_RIM_ALPHA) else Color(0x42FFFFFF)

internal fun Modifier.islandMaterial(surface: IslandSurface, bounds: androidx.compose.runtime.State<Rect?>, focused: Boolean): Modifier = drawWithCache {
    val image = surface.frost?.takeIf { surface.screen.width > 0f && surface.screen.height > 0f }
    val source = image?.let {
        val area = bounds.value ?: return@let null
        val sx = it.width / surface.screen.width
        val sy = it.height / surface.screen.height
        val left = (area.left * sx).roundToInt().coerceIn(0, it.width - 1)
        val top = (area.top * sy).roundToInt().coerceIn(0, it.height - 1)
        Rect(left.toFloat(), top.toFloat(),
            (area.right * sx).roundToInt().coerceIn(left + 1, it.width).toFloat(),
            (area.bottom * sy).roundToInt().coerceIn(top + 1, it.height).toFloat())
    }
    val dst = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
    val style = when (surface.material) {
        IslandMaterial.Frosted -> 0
        IslandMaterial.Liquid -> 1
        IslandMaterial.Plain -> 2
    }
    val opacity = dockSampleOpacity(style, surface.moving)
    val wash = Color(dockTextWash(style, surface.ink.green < .5f, source != null))
    onDrawBehind {
        if (image != null && source != null && opacity > 0f) {
            drawImage(image, IntOffset(source.left.toInt(), source.top.toInt()),
                IntSize(source.width.toInt(), source.height.toInt()), dstSize = dst,
                alpha = opacity, colorFilter = plateFilter, filterQuality = FilterQuality.Low)
        }
        if (style == 1 && surface.moving) drawRect(surface.dockTint().copy(alpha = VIDEO_DOCK_FILL_ALPHA))
        drawRect(wash)
        if (focused) drawRect(Color.White.copy(alpha = .12f))
    }
}
