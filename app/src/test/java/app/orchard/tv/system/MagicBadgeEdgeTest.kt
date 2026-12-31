package app.orchard.tv.system

import android.graphics.*
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MagicBadgeEdgeTest {
    private fun face(side: Int) = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).apply {
        Canvas(this).drawRoundRect(RectF(1f, 1f, side - 1f, side - 1f), side * .234f, side * .234f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xffe769a0.toInt() })
    }

    @Test fun secondaryHasClearGuttersAtAllFourEdgesWithoutShrinkingArt() {
        for (side in listOf(224, 416)) for (requested in listOf(64, 118, 177, 354)) {
            val original = face(side)
            val id = original.generationId
            val n = minOf(requested, side)
            val icon = MagicAppView.secondaryBadge(original, requested)
            val end = icon.width - 1
            val inside = icon.width - 2 * MagicAppView.SECONDARY_PAD
            assertTrue(inside in n..(n * 1.25f).toInt())
            assertEquals(inside.toFloat(), icon.width / MagicAppView.secondaryScale(icon), .001f)
            assertFalse(original.isRecycled)
            assertEquals(id, original.generationId)
            for (i in 0..end) for (k in 0..1) {
                assertEquals(0, icon.getPixel(i, k))
                assertEquals(0, icon.getPixel(k, i))
                assertEquals(0, icon.getPixel(i, end - k))
                assertEquals(0, icon.getPixel(end - k, i))
            }
            assertEquals(original.getPixel(side / 2, side / 2), icon.getPixel(end / 2, end / 2))
        }
    }

    @Test fun fineLetteringSurvivesWithoutWhiteRim() {
        val original = face(416)
        val canvas = Canvas(original)
        val stripes = Paint().apply { color = Color.WHITE }
        for (x in 160..252 step 4) canvas.drawRect(x.toFloat(), 160f, x + 2f, 256f, stripes)
        val expected = Bitmap.createScaledBitmap(original, 208, 208, true)
        val icon = MagicAppView.secondaryBadge(original, 177)
        val pad = MagicAppView.SECONDARY_PAD
        for (y in 80..127) for (x in 80..127) {
            assertEquals(expected.getPixel(x, y), icon.getPixel(x + pad, y + pad))
        }
        for (y in 0..pad + 10) {
            val c = icon.getPixel(icon.width / 2, y)
            if (Color.alpha(c) >= 100) assertTrue("bright fringe at y=$y", Color.green(c) in 102..108)
        }
    }

    @Test fun rotatedUpperEdgeBlendsAcrossColumnsAtTvResolutions() {
        for (side in listOf(224, 416)) for (target in listOf(64, 89, 118, 177, 354)) {
            val icon = MagicAppView.secondaryBadge(face(side), target)
            val out = Bitmap.createBitmap(target * 2, target * 2, Bitmap.Config.ARGB_8888)
            val xs = (target * .94f).roundToInt()..(target * 1.27f).roundToInt()
            val ys = (target * .38f).roundToInt()..(target * .68f).roundToInt()
            val width = xs.count()
            val pixels = IntArray(width * ys.count())
            for (angle in listOf(10.4f, 14f, 16.6f, 17.6f)) for (phase in listOf(0f, .25f, .5f, .75f)) {
                out.eraseColor(Color.TRANSPARENT)
                val half = target / 2f * MagicAppView.secondaryScale(icon)
                Canvas(out).apply {
                    translate(target + .23f, target + phase)
                    rotate(angle)
                    scale(.95f, 1f)
                    drawBitmap(icon, null, RectF(-half, -half, half, half), Paint(Paint.FILTER_BITMAP_FLAG))
                }
                out.getPixels(pixels, 0, width, xs.first, ys.first, width, ys.count())
                var maxStep = 0
                for (j in width until pixels.size) {
                    val delta = Color.alpha(pixels[j]) - Color.alpha(pixels[j - width])
                    maxStep = maxOf(maxStep, kotlin.math.abs(delta))
                }
                val blended = (0 until width).count { x ->
                    (x until pixels.size step width).any { Color.alpha(pixels[it]) in 12..243 }
                }
                val context = "side=$side target=$target angle=$angle phase=$phase"
                assertTrue("$context blended=$blended", blended >= width * .84f)
                assertTrue("$context maxStep=$maxStep", maxStep <= 130)
            }
        }
    }
}
