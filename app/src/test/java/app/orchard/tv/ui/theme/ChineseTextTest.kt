package app.orchard.tv.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChineseTextTest {
    @Test
    fun commonCaptionsAndMixedScriptNamesUseTheCorrectLayout() {
        assertFalse(needsBidiLayout("长按确定键或按菜单键管理应用"))
        assertFalse(needsBidiLayout("音乐 · HaloTV，45 分钟"))
        assertTrue(needsBidiLayout("电视 שלום"))
        assertTrue(needsBidiLayout("音乐 العربية"))
    }

    @Test
    fun onlyHanCharactersFormRuns() {
        val text = "HaloTV 4.2 · 惠州 25°，農曆十月 𠮷\uDB40\uDD00🌙"
        val runs = mutableListOf<String>()

        forEachHanRun(text) { start, end -> runs += text.substring(start, end) }

        assertEquals(listOf("惠州", "農曆十月", "𠮷\uDB40\uDD00"), runs)
        assertTrue(hasHan(text))
    }

    @Test
    fun latinDigitsPunctuationAndEmojiKeepTheOriginalText() {
        val text = "Wi-Fi 9:08 · 25°，🌙"

        assertFalse(hasHan(text))
        assertSame(text, emphasizeHan(text))
    }
}
