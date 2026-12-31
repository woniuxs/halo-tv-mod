package app.orchard.tv.island

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.settings.TvMotion
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.HaloText
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Type

internal data class SaverCaption(val title: String, val artist: String?)

private val captionWhitespace = Regex("""[\s\p{Z}]+""")

internal fun saverCaption(title: String, artist: String?): SaverCaption? {
    val name = title.replace(captionWhitespace, " ").trim()
    if (name.isEmpty()) return null
    val credit = artist?.replace(captionWhitespace, " ")?.trim()
        ?.takeUnless { it.isEmpty() || it.equals(name, ignoreCase = true) }
    return SaverCaption(name, credit)
}

// Only the five bars observe this clock. Never poll a player or capture audio.
internal fun saverTickMs(dim: Boolean, reduced: Boolean, light: Boolean): Long = when {
    reduced || light -> 0L
    dim -> 80L
    else -> 50L
}

@Composable
internal fun SaverMusicLine(caption: SaverCaption, dim: Boolean, modifier: Modifier = Modifier) {
    val period = saverTickMs(dim, LocalReducedMotion.current, Motion.profile != TvMotion.Natural)
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val ink = Type.Body.copy(lineHeight = (22f / scale).sp, fontWeight = FontWeight.Normal)
    val accent = if (dim) Color(0xFFAD927E) else Color(0xFFFFCAA8)
    val secondary = if (dim) Color(0xFF808080) else Color(0xFFB8B9BF)
    val reveal = remember(caption, period > 0L) { Animatable(if (period > 0L) 0f else 1f) }
    if (period > 0L) LaunchedEffect(reveal) { reveal.animateTo(1f, tween(240)) }
    // Same baseline in mixed scripts. Constrain the credit first so the title
    // retains most of the line when both strings are long.
    Row(modifier.widthIn(max = 336.dp).height(24.dp).graphicsLayer { alpha = reveal.value },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GlyphIcon(Glyph.Music, accent, 19.dp)
        HaloText(caption.title, Modifier.weight(1f, fill=false).alignByBaseline(),
            style = ink.copy(fontSize = (17f / scale).sp,
                color = if (dim) Color(0xFF999999) else Color(0xFFE9E9EB)),
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        caption.artist?.let { artist ->
            Canvas(Modifier.size(5.dp)) { drawCircle(secondary, 1.45.dp.toPx()) }
            HaloText(artist, Modifier.widthIn(max = 96.dp).alignByBaseline(),
                style = ink.copy(fontSize = (15f / scale).sp, color = secondary),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
        // A saver caption only exists while playing. Keep both ends even without an artist.
        IslandSpectrum(accent, playing = true, tickMs = period)
    }
}
