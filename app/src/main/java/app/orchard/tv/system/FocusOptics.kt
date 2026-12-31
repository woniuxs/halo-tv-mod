package app.orchard.tv.system

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.ceil

/** Static parts of a focus frame. Call from the bounded artwork cache, never once per animation
 * frame. Both renderers supply their existing continuous-corner path, including the circle case. */
internal enum class FocusOptics {
    Soft, Contrast, Clear;

    companion object {
        // Fits the end tile's 13 dp clearance at 1.2x. Also leaves the name below uncovered.
        fun padding(dp: Float) = ceil(8f * dp).toInt()
    }

    fun render(w: Int, h: Int, corner: Float, dp: Float, outline: (RectF, Float) -> Path): Bitmap {
        val ext = padding(dp)
        val bitmap = Bitmap.createBitmap(w + 2 * ext, h + 2 * ext, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(ext.toFloat(), ext.toFloat())
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun path(offset: Float): Path {
            val d = offset * dp
            return outline(RectF(-d, -d, w + d, h + d), (corner + d).coerceAtLeast(0f))
        }
        fun line(p: Path, width: Float, color: Int, gradient: Shader? = null) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = width * dp
            paint.color = color
            paint.shader = gradient
            canvas.drawPath(p, paint)
        }
        fun diagonal(vararg colors: Int) =
            LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), colors, null, Shader.TileMode.CLAMP)

        when (this) {
            Soft -> {
                // The standard style is a lift, with one narrow catchlight on its top edge.
                line(path(-.65f), 1.3f, -1, LinearGradient(0f, 0f, 0f, h.toFloat(),
                    intArrayOf(0xCEFFFFFF.toInt(), 0x3EFFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP))
            }
            Contrast -> {
                // At the 1.20x Dock zoom this becomes a 2.5 dp highlight with a fine dark keyline.
                val edge = path(2f)
                line(edge, 3.4f, 0xb20b172b.toInt())
                line(edge, 2.1f, 0xfff6fbff.toInt())
            }
            Clear -> {
                // An air gap bounded by two fine, uncoloured reflections. The tile face
                // and the space outside the 2 dp lip remain fully transparent.
                val lip = path(.96f)
                line(lip, 1.85f, -1, diagonal(0x42ffffff, 0x12ffffff, 0x06ffffff,
                    0x0affffff, 0x3dffffff))
                line(path(1.5f), .96f, 0x40000000)
                line(path(1.45f), .94f, -1, diagonal(-1, 0xdcffffff.toInt(),
                    0x65ffffff, 0xdeffffff.toInt(), -1))
                line(path(.38f), .66f, -1, diagonal(0x70ffffff, 0x23ffffff,
                    0x0cffffff, 0x24ffffff, 0x82ffffff.toInt()))
            }
        }
        return bitmap
    }
}
