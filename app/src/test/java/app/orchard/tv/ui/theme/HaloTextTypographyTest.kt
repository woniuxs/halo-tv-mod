package app.orchard.tv.ui.theme

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class HaloTextTypographyTest {
    @Test
    fun latinAndNumbersKeepTheSameAnnotatedString() {
        val text = AnnotatedString("Inter 21:45")
        assertSame(text, text.withHanWeight(FontWeight.Medium))
    }

    @Test
    fun hanRunsKeepOriginalSpanBoundariesAndAnnotations() {
        val text = buildAnnotatedString {
            append("TV 21:45 北京𠮷")
            addStyle(SpanStyle(fontWeight = FontWeight.Bold), 10, 11)
            addStringAnnotation("location", "city", 9, length)
        }
        val styled = text.withHanWeight(FontWeight.Medium)

        assertEquals(text.text, styled.text)
        assertEquals(text.spanStyles, styled.spanStyles.take(text.spanStyles.size))
        assertEquals(
            listOf(Triple(9, 10, FontWeight.W600), Triple(10, 11, FontWeight.W800), Triple(11, 13, FontWeight.W600)),
            styled.spanStyles.drop(text.spanStyles.size).map { Triple(it.start, it.end, it.item.fontWeight) },
        )
        assertEquals(FontFamily.SansSerif, styled.spanStyles.last().item.fontFamily)
        assertEquals(text.getStringAnnotations("location", 0, text.length), styled.getStringAnnotations("location", 0, styled.length))
    }
}
