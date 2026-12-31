package app.orchard.tv

import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.settings.ControlSymbols
import app.orchard.tv.settings.ControlTarget
import app.orchard.tv.settings.ControlItem

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhosphorTest {
    private val res get() = RuntimeEnvironment.getApplication().resources

    @Test fun checkAndPlusDrawWithoutFontGlyphsAndFollowTint() {
        for (id in listOf(R.drawable.ph_check, R.drawable.ph_plus)) {
            val text = ControlSymbols.inline(res, id, "\uFFFC  10") as android.text.Spanned
            val span = text.getSpans(0, 1, android.text.style.ReplacementSpan::class.java).single()
            assertEquals(1, text.getSpanEnd(span))
            for (tint in listOf(Color.BLUE, Color.WHITE)) {
                val paint = Paint().apply { color = tint; textSize = 36f }
                val bmp = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
                assertEquals(36, span.getSize(paint, text, 0, 1, null))
                span.draw(Canvas(bmp), text, 0, 1, 4f, 0, 35, 48, paint)
                assertTrue((0 until 48*48).count { bmp.getPixel(it % 48, it / 48) == tint } > 5)
            }
        }
    }

    @Test fun allEditorDestinationsResolveAndKeepTheControlBox() {
        for (id in ControlItem.entries.map { it.icon } + ControlTarget.entries.map { it.icon }) {
            assertTrue(res.getResourceEntryName(id), Glyph.entries.any { it.controlSize && it.icon == id })
        }
        assertEquals(Glyph.HaloDesktopGuard.icon, Glyph.Shield.icon)
        assertEquals(Glyph.HaloSignalSource.icon, Glyph.Input.icon)
        assertEquals(Glyph.HaloPower.icon, Glyph.Power.icon)
        assertEquals(Glyph.Gear.icon, Glyph.HaloSystemSettings.icon)
        assertEquals(3, listOf(.1f, .5f, 1f).map { Glyph.Wifi.resource(it) }.distinct().size)
    }

    @Test fun allPathsHaveClearMarginsAndMatchThePlatformRasterizer() {
        val assets = R.drawable::class.java.fields.filter { it.name.startsWith("ph_") }
        assertTrue(assets.size >= 100)
        val paths = HashSet<String>()
        val errors = mutableListOf<String>()
        for (field in assets) {
            val id = field.getInt(null)
            val name = field.name
            assertTrue(name, paths.add(ControlSymbols.data(res, id)))
            val image = ControlSymbols.mask(res, id)
            val side = image.width
            val legacy = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(legacy)
            canvas.scale(side / 256f, side / 256f)
            canvas.drawPath(ControlSymbols.path(res, id), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            var ink = 0
            var difference = 0
            var edge = 0
            for (i in 0 until side * side) {
                val x = i % side
                val y = i / side
                val alpha = Color.alpha(image.getPixel(x, y))
                if (x == 0 || y == 0 || x == side - 1 || y == side - 1) edge += alpha
                ink += alpha
                difference += kotlin.math.abs(alpha - Color.alpha(legacy.getPixel(x, y)))
            }
            assertTrue("empty $name", ink > 30 * side)
            if (edge != 0) errors.add("clipped $name")
            if (difference >= ink * .07) errors.add("$name drift: $difference / $ink")
        }
        assertTrue(errors.joinToString(), errors.isEmpty())
    }

    @Test fun memoryPressureEvictsSharedMasksWithoutInvalidatingDisplayedDrawables() {
        val mask = ControlSymbols.mask(res, Glyph.Gear.icon, 34)
        val drawable = ControlSymbols.drawable(res, Glyph.Gear.icon, 34)
        assertTrue(drawable.bitmap === mask)
        ControlSymbols.trimMemory()
        assertTrue(!mask.isRecycled)
        assertTrue(drawable.bitmap !== ControlSymbols.mask(res, Glyph.Gear.icon, 34))
    }

    @Test fun smallMasksHaveFractionalCoverageAndAreCachedAtTheRequestedSize() {
        for (side in listOf(17, 20, 26, 32, 40, 46, 65)) {
            for (id in listOf(Glyph.Gear.icon, Glyph.Power.icon, Glyph.Wifi.icon, Glyph.Shield.icon)) {
                val mask = ControlSymbols.mask(res, id, side)
                assertEquals(side, mask.width)
                assertTrue(mask === ControlSymbols.mask(res, id, side))
                assertTrue((0 until side * side).count {
                    Color.alpha(mask.getPixel(it % side, it / side)) in 1..254
                } > side)
            }
        }
    }

    @Test fun focusTintIsIsolatedAndLegibleAtSmallSizes() {
        for (id in Glyph.entries.map { it.icon }.distinct()) {
            val plain = ControlSymbols.drawable(res, id)
            val focused = ControlSymbols.drawable(res, id)
            focused.setColorFilter(Color.BLACK, android.graphics.PorterDuff.Mode.SRC_IN)
            for ((icon, bg) in listOf(plain to Color.BLACK, focused to Color.WHITE)) {
                val out = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
                out.eraseColor(bg)
                icon.setBounds(0, 0, 20, 20)
                icon.draw(Canvas(out))
                val count = (0 until 400).count {
                    kotlin.math.abs(Color.red(bg) - Color.red(out.getPixel(it % 20, it / 20))) > 110
                }
                assertTrue(res.getResourceEntryName(id), count >= 7)
            }
        }
    }

    @Test fun phoneMarkupUsesOnlyLocalVectorIds() {
        val html = res.assets.open("web/index.html").bufferedReader().use { it.readText() }
        val js = res.assets.open("web/halo.js").bufferedReader().use { it.readText() }
        val svg = ControlSymbols.sprite(res)
        val fixed = Regex("href=\"#ph-([a-z-]+)").findAll(html).map { it.groupValues[1] }
        val dynamic = Regex(":'([a-z-]+)'").findAll(js.substringAfter("const iconFiles=").substringBefore(';')).map { it.groupValues[1] }
        for (name in fixed + dynamic) assertTrue(name, svg.contains("id=\"ph-$name\""))
        assertTrue(html.contains("<!-- HALO_SYMBOLS -->"))
        assertTrue(!js.contains("icons/"))
    }
}
