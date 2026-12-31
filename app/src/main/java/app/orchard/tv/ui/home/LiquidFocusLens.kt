package app.orchard.tv.ui.home

import android.graphics.BitmapShader
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import app.orchard.tv.settings.FocusStyle
import app.orchard.tv.system.FocusOptics
import app.orchard.tv.ui.components.baked
import app.orchard.tv.ui.components.frozen
import app.orchard.tv.ui.components.smoothMask
import app.orchard.tv.ui.components.smoothRectPath
import kotlin.math.roundToInt

internal fun focusArtwork(style: FocusStyle, w: Int, h: Int, corner: Float, dp: Float): ImageBitmap {
    val material = when (style) {
        FocusStyle.LiquidSlide -> FocusOptics.Clear
        // Also used as the temporary outline during rearrangement.
        FocusStyle.Standard, FocusStyle.Magic -> FocusOptics.Soft
        FocusStyle.HighContrast -> FocusOptics.Contrast
    }
    return baked(listOf("focus-optics", material, w, h, corner, dp)) {
        material.render(w, h, corner, dp) { rect, radius ->
            smoothRectPath(Rect(rect.left, rect.top, rect.right, rect.bottom), radius).asAndroidPath()
        }.frozen().asImageBitmap()
    }
}

/** The bounds match the tile. The edge extends into the same clearance as the local folder ring. */
internal fun Modifier.slidingFrame(style: FocusStyle, corner: Dp, stationary: Boolean, pulse: () -> Float): Modifier = drawWithCache {
    val w = size.width.roundToInt().coerceAtLeast(1)
    val h = size.height.roundToInt().coerceAtLeast(1)
    val ext = FocusOptics.padding(density)
    val offset = IntOffset(-ext, -ext)
    val frame = focusArtwork(style, w, h, corner.toPx(), density)
    if (stationary || style != FocusStyle.LiquidSlide) {
        onDrawBehind { drawImage(frame, dstOffset = offset) }
    } else {
        // Only clear glass has a moving specular glint. Stop drawing it when the slide ends.
        val mask = BitmapShader(smoothMask(w, h, corner.toPx()), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val sweep = LinearGradient(0f, 0f, w * .43f, h * .18f,
            intArrayOf(0x00ffffff, 0x50ffffff, 0x00ffffff), null, Shader.TileMode.CLAMP)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = ComposeShader(sweep, mask, PorterDuff.Mode.DST_IN)
        }
        val shift = Matrix()
        onDrawBehind {
            drawImage(frame, dstOffset = offset)
            val progress = pulse().coerceIn(0f, 1f)
            if (progress > .001f) {
                shift.setTranslate(w * (1.6f * (1f - progress) - .53f), 0f)
                sweep.setLocalMatrix(shift)
                drawContext.canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
            }
        }
    }
}
