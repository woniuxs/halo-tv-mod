package app.orchard.tv.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OptionColumnTest {
    @Test fun rulesOnlyJoinVisibleRestingRowsAndNeverDoubleInThickness() {
        val context = RuntimeEnvironment.getApplication()
        val group = HaloSettingsMaterial.OptionColumn(context, 2f)
        group.setBackgroundColor(Color.WHITE)
        val rows = List(4) {
            View(context).also { group.addView(it, LinearLayout.LayoutParams(-1, 84)) }
        }
        group.active = { it.isSelected }
        fun draw(): Bitmap {
            group.measure(View.MeasureSpec.makeMeasureSpec(660, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            group.layout(0, 0, group.measuredWidth, group.measuredHeight)
            val out = Bitmap.createBitmap(group.width, group.height, Bitmap.Config.ARGB_8888)
            group.draw(Canvas(out))
            return out
        }
        val before = draw()
        val first = rows.first().bottom
        val x = group.paddingLeft + 32
        assertEquals(Color.WHITE, before.getPixel(x - 1, first - 1))
        assertNotEquals(Color.WHITE, before.getPixel(x, first - 1))
        assertEquals(Color.WHITE, before.getPixel(x, first - 2))
        assertEquals(Color.WHITE, before.getPixel(x, first))
        assertEquals(Color.WHITE, before.getPixel(x, rows.last().bottom - 1))
        rows[1].isSelected = true
        val focus = draw()
        assertEquals(Color.WHITE, focus.getPixel(x, first - 1))
        assertEquals(Color.WHITE, focus.getPixel(x, rows[1].bottom - 1))
        assertNotEquals(Color.WHITE, focus.getPixel(x, rows[2].bottom - 1))
        rows[1].visibility = View.GONE
        val gone = draw()
        assertNotEquals(Color.WHITE, gone.getPixel(x, first - 1))
        rows[2].visibility = View.GONE
        rows[3].visibility = View.GONE
        val single = draw()
        assertEquals(Color.WHITE, single.getPixel(x, first - 1))
    }
}
