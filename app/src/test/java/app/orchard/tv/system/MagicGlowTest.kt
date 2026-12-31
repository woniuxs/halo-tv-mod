package app.orchard.tv.system

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import app.orchard.tv.settings.DockSize
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MagicGlowTest {
    private fun face(color: Int) = Bitmap.createBitmap(96,54,Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test fun coloursFollowTheRenderedFaceAndTheTrimmedForeground() {
        val white = face(Color.WHITE)
        val red = face(Color.RED)
        val green = face(Color.GREEN)
        val one = IconLight.read(white,red,.28f,.16f,.72f,.84f)
        val two = IconLight.read(white,green,.28f,.16f,.72f,.84f)
        assertTrue(Color.red(one.base) > 235 && Color.green(one.base) < 60)
        assertTrue(Color.green(two.base) > 235 && Color.red(two.base) < 60)
        assertEquals(one,IconLight.read(red))
        assertEquals(FocusLight.neutral,IconLight.read(white))
        assertEquals(FocusLight.neutral,IconLight.read(face(Color.TRANSPARENT)))
        assertNotEquals(one,two)
        val custom = face(Color.BLUE)
        Canvas(custom).drawRect(0f,0f,96f,22f,Paint().apply { color = Color.MAGENTA })
        val dual = IconLight.read(custom)
        assertTrue(dual.dy < -12 && Color.red(dual.accent)>235)
    }

    @Test fun bottomReflectionTracksTheArtworkAndStaysInsideTheFootprint() {
        val hue = IconLight.read(face(Color.GREEN))
        for ((w, r) in listOf(112f to 24f, 64f to 18f, 64f to 32f)) {
            val bm = MagicGlow.image(hue, w, 64f, r, false)
            assertSame(bm, MagicGlow.image(hue, w, 64f, r, false))
            assertTrue(bm.rowBytes * bm.height < 56 * 1024)
            val x = bm.width / 2
            val y = bm.height / 2
            val p = bm.getPixel(x, y + 9)
            assertTrue(Color.alpha(p) > 90 && Color.green(p) > Color.red(p) + 40)
            assertTrue(Color.alpha(bm.getPixel(x, y + 1)) > 180)
            for (i in 0 until bm.height) {
                assertEquals(0, bm.getPixel(0, i))
                assertEquals(0, bm.getPixel(bm.width - 1, i))
            }
            for (i in 0 until bm.width) {
                assertEquals(0, bm.getPixel(i, 0))
                assertEquals(0, bm.getPixel(i, bm.height - 1))
            }
            assertNotSame(bm, MagicGlow.image(IconLight.read(face(Color.RED)), w, 64f, r, false))
        }
        MagicGlow.trim()
    }

    @Test fun visibleCaptionGetsASeparateReflectionWithClearSpaceAtFullZoom() {
        for ((w, r) in listOf(112f to 24f, 64f to 18f, 64f to 32f)) {
            val normal = MagicGlow.image(FocusLight.neutral, w, 64f, r, false)
            val b = MagicGlow.image(FocusLight.neutral, w, 64f, r, true)
            assertNotSame(normal, b)
            val x = b.width / 2
            val y = b.height / 2
            assertTrue(Color.alpha(b.getPixel(x, y + 1)) > 180)
            assertTrue(Color.alpha(normal.getPixel(x, y + 11)) > 40)
            val pxPerDp = y.toFloat() / MagicGlow.DEPTH
            for (row in y until b.height) {
                val reach = (row + .5f - y) * DockSize.FOCUS_SCALE / pxPerDp
                if (reach >= DockSize.LABEL_GAP / 2) {
                    for (col in 0 until b.width) assertEquals(0, b.getPixel(col, row))
                }
            }
            assertSame(normal, MagicGlow.image(FocusLight.neutral, w, 64f, r, false))
        }
    }

    @Test fun roundIconHasASmallerPoolThanSquare() {
        val circle = MagicGlow.image(FocusLight.neutral, 64f, 64f, 32f, false)
        val square = MagicGlow.image(FocusLight.neutral, 64f, 64f, 17f, false)
        assertNotSame(circle, square)
        val y = circle.height / 2 + 1
        assertTrue(Color.alpha(circle.getPixel(9, y)) < Color.alpha(square.getPixel(9, y)))
    }

    @Test fun dockMeasuresOnlyVisibleInkAndRestoresTheLatinFace() {
        val face = android.graphics.Typeface.SANS_SERIF
        val bold = android.graphics.Typeface.DEFAULT_BOLD
        val paint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 24f }
        val title = "TV 影视play"
        val ink = app.orchard.tv.ui.home.captionInk(title, paint, bold, 400)
        val line = DockSize.captionBaseline(42, ink.top, ink.bottom, 0)
        assertTrue(ink.height() > 0 && (42 - line - ink.bottom) - (line + ink.top) in 0..1)
        assertSame(face, paint.typeface)
        val compact = app.orchard.tv.ui.home.captionInk("TTTTTTTTTTTg", paint, bold, 100)
        val visible = app.orchard.tv.ui.home.captionInk("TTTTTTTTTTTA", paint, bold, 100)
        assertEquals(visible, compact)
        assertTrue(app.orchard.tv.ui.home.captionInk("", paint, bold, 90).isEmpty)
    }

    @Test fun letterNeverMirrorsTheYearAndFireMovesWhenClockMoves() {
        val ctx = RuntimeEnvironment.getApplication()
        fun scene(id:String, pos:Int) = Landscapes.still(ctx,Landscapes.variant(id,null),480,270,pos)!!
        val year = scene(Landscapes.LETTER,0)
        assertTrue(year.sameAs(scene(Landscapes.LETTER,2)))
        assertFalse(scene(Landscapes.FIRE,0).sameAs(scene(Landscapes.FIRE,2)))
        assertFalse(Landscapes.matches("land:zen"))
        assertEquals(Landscapes.LETTER, Landscapes.next(Landscapes.DUO, true))
        assertTrue(Landscapes.weatherEligible(Landscapes.LETTER))
    }
}
