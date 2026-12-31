package app.orchard.tv.ui.theme

import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.UpdateAppearance

internal const val HAN_STROKE_EM = 0.025f

// UnicodeScript is unavailable on the oldest supported Android versions.
private fun isHan(codePoint: Int): Boolean =
    codePoint == 0x3007 || codePoint in 0x3400..0x4DBF || codePoint in 0x4E00..0x9FFF ||
        codePoint in 0xF900..0xFAFF || codePoint in 0x20000..0x2FA1F ||
        codePoint in 0x30000..0x323AF

internal fun hasHan(text: CharSequence): Boolean {
    var index = 0
    while (index < text.length) {
        val codePoint = Character.codePointAt(text, index)
        if (isHan(codePoint)) return true
        index += Character.charCount(codePoint)
    }
    return false
}

internal fun forEachHanRun(text: CharSequence, action: (Int, Int) -> Unit) {
    var start = -1
    var index = 0
    while (index < text.length) {
        val codePoint = Character.codePointAt(text, index)
        if (isHan(codePoint)) {
            if (start < 0) start = index
        } else if (start >= 0 && codePoint !in 0xFE00..0xFE0F && codePoint !in 0xE0100..0xE01EF) {
            action(start, index)
            start = -1
        }
        index += Character.charCount(codePoint)
    }
    if (start >= 0) action(start, index)
}

/** Thicken only the glyphs drawn by the CJK fallback without changing layout metrics. */
internal fun emphasizeHan(text: CharSequence): CharSequence {
    if (!hasHan(text)) return text
    return SpannableString(text).apply {
        forEachHanRun(text) { start, end ->
            setSpan(HanWeightSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}

private class HanWeightSpan : CharacterStyle(), UpdateAppearance {
    override fun updateDrawState(paint: TextPaint) {
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeWidth = paint.textSize * HAN_STROKE_EM
    }
}
