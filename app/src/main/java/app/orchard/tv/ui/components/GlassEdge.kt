package app.orchard.tv.ui.components

import android.graphics.LinearGradient
import android.graphics.Shader

/**
 * Project light in the unit rectangle. A gradient drawn along the pixel diagonal
 * of a wide Dock would be almost vertical at its ends, lighting the whole left
 * cap equally. Here both axes contribute even on the thinnest button.
 * One anti-aliased stroke, with no wider stroke clipped at the edge of the texture.
 */
internal object GlassEdge {
    private val stops = floatArrayOf(0f, .08f, .17f, .27f, .38f, .5f, .62f, .73f, .83f, .92f, 1f)
    private val white = intArrayOf(
        0x9DFFFFFF.toInt(), 0x96FFFFFF.toInt(), 0x7FFFFFFF, 0x5AFFFFFF, 0x3AFFFFFF,
        0x30FFFFFF, 0x35FFFFFF, 0x48FFFFFF, 0x61FFFFFF, 0x74FFFFFF, 0x79FFFFFF,
    )

    fun shader(width: Float, height: Float): LinearGradient {
        val dx = .46f / width.coerceAtLeast(1f)
        val dy = .54f / height.coerceAtLeast(1f)
        val scale = 1f / (dx * dx + dy * dy)
        return LinearGradient(0f, 0f, dx * scale, dy * scale, white, stops, Shader.TileMode.CLAMP)
    }
}
