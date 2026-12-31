package app.orchard.tv.lite

import android.view.View
import android.view.ViewGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutPageFitTest {
    @Test fun completeAboutContentFitsOnePageInEverySupportedLanguage() {
        for (language in listOf("en", "zh-rCN", "ru", "uk", "kk")) {
            RuntimeEnvironment.setQualifiers("$language-w960dp-h540dp-land-mdpi")
            val context = RuntimeEnvironment.getApplication()
            Ui.init(context)
            val page = AboutCards(context)
            page.measure(View.MeasureSpec.makeMeasureSpec(Ui.pxi(596f), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            page.layout(0, 0, page.measuredWidth, page.measuredHeight)
            val available = Ui.screenH - Ui.pxi(218f)
            assertTrue(language + " exceeds the product description pane: " + page.measuredHeight, page.measuredHeight <= available)
            assertEquals("All four notice cards must remain present", 4, page.rows.flatten().size)
            for (card in page.rows.flatten()) {
                assertTrue(card.parent is ViewGroup && card.measuredHeight > 0 && card.measuredWidth > 0)
            }
        }
    }
}
