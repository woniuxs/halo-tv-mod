package app.orchard.tv.ui.theme

import android.content.res.Resources
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import app.orchard.tv.settings.ControlSymbols
import kotlin.math.roundToInt

/** Focus and disabled colours belong to the caller. Keep one optical box in every state. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun GlyphIcon(glyph: Glyph, color: Color, size: Dp, modifier: Modifier = Modifier, level: Float = 1f,
              fit: Boolean = false, control: Boolean = false) {
    SymbolIcon(glyph.resource(level), color, size, modifier)
}

@Composable
internal fun SymbolIcon(id: Int, color: Color, size: Dp, modifier: Modifier = Modifier) {
    val res = LocalContext.current.resources
    val side = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx().coerceAtLeast(1) }
    val mask = remember(res, id, side) { ControlSymbols.mask(res, id, side).asImageBitmap() }
    Image(mask, contentDescription = null, modifier = modifier.size(size), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium, colorFilter = ColorFilter.tint(color))
}

fun DrawScope.drawGlyph(res: Resources, glyph: Glyph, color: Color) {
    val side = size.minDimension.roundToInt().coerceAtLeast(1)
    val mask = ControlSymbols.mask(res, glyph.icon, side).asImageBitmap()
    drawImage(mask, dstSize = IntSize(side, side), colorFilter = ColorFilter.tint(color))
}
