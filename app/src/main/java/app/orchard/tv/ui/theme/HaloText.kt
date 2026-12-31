package app.orchard.tv.ui.theme

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

private fun hanWeight(base: FontWeight) =
    FontWeight(maxOf(base.weight, (base.weight + 100).coerceAtMost(900)))

private fun hanSpan(base: FontWeight) =
    SpanStyle(fontFamily = FontFamily.SansSerif, fontWeight = hanWeight(base))

// A single run of common Han glyphs needs no spans. Keep rare glyphs, variation
// selectors, mixed scripts and layout observers on the existing annotated path.
internal fun shortHanLabelStyle(text: String, style: TextStyle, hasLayoutCallback: Boolean): TextStyle? {
    if (hasLayoutCallback || text.length !in 1..12 || style.brush != null) return null
    if (!text.all { it in '\u4E00'..'\u9FFF' }) return null
    return style.copy(fontFamily = FontFamily.SansSerif, fontWeight = hanWeight(style.fontWeight ?: FontWeight.Normal))
}

/** Han glyphs come from the TV's system fonts. Leave the original Inter runs untouched. */
internal fun AnnotatedString.withHanWeight(weight: FontWeight?): AnnotatedString {
    if (!hasHan(text)) return this
    val original = this
    val weightedSpans = spanStyles.filter { it.item.fontWeight != null }
    val default = hanSpan(weight ?: FontWeight.Normal)
    return buildAnnotatedString {
        append(original)
        forEachHanRun(original.text) { start, end ->
            if (weightedSpans.isEmpty()) {
                addStyle(default, start, end)
                return@forEachHanRun
            }
            val boundaries = sortedSetOf(start, end)
            for (span in weightedSpans) {
                if (span.start in (start + 1) until end) boundaries.add(span.start)
                if (span.end in (start + 1) until end) boundaries.add(span.end)
            }
            for ((from, to) in boundaries.zipWithNext()) {
                val weightAtStart = weightedSpans.lastOrNull { from >= it.start && from < it.end }?.item?.fontWeight
                addStyle(weightAtStart?.let(::hanSpan) ?: default, from, to)
            }
        }
    }
}

@Composable
internal fun HaloText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    emphasizeHan: Boolean = true,
) {
    val containsHan = emphasizeHan && remember(text) { hasHan(text) }
    val labelStyle = if (containsHan) remember(text, style, onTextLayout != null) {
        shortHanLabelStyle(text, style, onTextLayout != null)
    } else null
    if (containsHan && labelStyle == null) {
        val annotated = remember(text, style.fontWeight) { AnnotatedString(text).withHanWeight(style.fontWeight) }
        BasicText(
            text = annotated, modifier = modifier, style = style, onTextLayout = onTextLayout,
            overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines,
        )
    } else {
        BasicText(
            text = text, modifier = modifier, style = labelStyle ?: style, onTextLayout = onTextLayout,
            overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines,
        )
    }
}

@Composable
internal fun HaloText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, androidx.compose.foundation.text.InlineTextContent> = emptyMap(),
) {
    val annotated = remember(text, style.fontWeight) { text.withHanWeight(style.fontWeight) }
    BasicText(
        text = annotated, inlineContent = inlineContent, modifier = modifier, style = style, onTextLayout = onTextLayout,
        overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines,
    )
}
