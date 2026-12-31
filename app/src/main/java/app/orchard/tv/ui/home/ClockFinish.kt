package app.orchard.tv.ui.home

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import app.orchard.tv.settings.ClockMaterial
import app.orchard.tv.wallpaper.DesktopText

/** Small strokes must keep their contrast, even over moving video. Same colour as the header. */
internal fun ClockMaterial.detailInk(ink: Color): Color =
    if (this == ClockMaterial.Glass) ink.copy(alpha = .92f) else ink

/**
 * Shade a single run of native glyphs. The stops are relative to the whole text line,
 * including the space above the capitals and below the baseline. No second contour:
 * a raster highlight and the platform rasterizer can disagree by a pixel on curves.
 */
internal fun TextStyle.clockFinish(
    material: ClockMaterial,
    ink: Color,
    flat: Boolean,
    moving: Boolean,
): TextStyle {
    if (moving && !flat) return this
    if (material == ClockMaterial.Glass) {
        if (flat) return copy(color = ink.copy(alpha = .87f))
        val light = DesktopText.light(ink.toArgb())
        val body = if (light) .74f else .84f
        // A shadow on shader text can pick up the brush colour as a bright, fuzzy rim.
        // Keep the reflection inside the original anti-aliased silhouette instead.
        return copy(brush = Brush.verticalGradient(
            .15f to ink.copy(alpha = .98f),
            .34f to ink.copy(alpha = body + .07f),
            .55f to ink.copy(alpha = body),
            .76f to ink.copy(alpha = body + .06f),
            .88f to ink.copy(alpha = .96f),
        ), shadow = null)
    }
    if (flat) return this
    return copy(brush = Brush.verticalGradient(
        .18f to ink.copy(alpha = if (DesktopText.light(ink.toArgb())) .88f else .94f),
        .85f to ink.copy(alpha = .99f),
    ))
}
