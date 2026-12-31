package app.orchard.tv.ui.wallpaper

import androidx.core.util.forEach
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.ui.components.HaloSettingsMaterial
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import kotlin.math.roundToInt

internal val LocalGroupedOptions = staticCompositionLocalOf { false }
private val LocalRules = staticCompositionLocalOf<OptionRules?> { null }

/**
 * Only two adjoining, resting rows own a separator. A header, a note, a focus
 * highlight or the end of a group never gets an underline. Use measured bounds
 * so optional rows, wrapped translations and nested sections work identically.
 * Observe positions only while placing. Scrolling the whole card does not change
 * these local coordinates and the drawing cache only observes the row map.
 */
private class OptionRules {
    var root: LayoutCoordinates? = null
    val rows = mutableStateMapOf<Any, IntRange>()

    fun place(key: Any, row: LayoutCoordinates) {
        val group = root ?: return
        if (!group.isAttached || !row.isAttached ||
            row.findRootCoordinates() !== group.findRootCoordinates()) return
        val y = group.localPositionOf(row, Offset.Zero).y.roundToInt()
        val last = rows[key]
        if (last?.first != y || last.last != y + row.size.height) rows[key] = y..(y + row.size.height)
    }
}

@Composable
private fun Modifier.idleOption(): Modifier {
    val group = LocalRules.current ?: return this
    val key = remember(group) { Any() }
    DisposableEffect(group, key) { onDispose { group.rows.remove(key) } }
    return onPlaced { group.place(key, it) }
}

private fun Modifier.optionRules(group: OptionRules) = onPlaced { group.root = it }.drawWithCache {
    val edges = android.util.SparseIntArray(group.rows.size * 2)
    for (span in group.rows.values) {
        edges.put(span.first, edges.get(span.first) or 1)
        edges.put(span.last, edges.get(span.last) or 2)
    }
    val pad = HaloSettingsMaterial.rowInset.dp.roundToPx().toFloat()
    val shade = Color(HaloSettingsMaterial.divider)
    onDrawBehind {
        edges.forEach { edge, mask ->
            if (mask != 3) return@forEach
            val y = edge - .5f
            drawLine(shade, Offset(pad, y), Offset(size.width - pad, y), 1f)
        }
    }
}

@Composable
internal fun StandaloneOptions(grouped: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGroupedOptions provides grouped, LocalRules provides null, content = content)
}

// Lazy pickers know their adjacent items even when the next item is off screen.
internal fun Modifier.pickerRule(show: Boolean) = if (!show) this else drawWithCache {
    val pad = HaloSettingsMaterial.rowInset.dp.roundToPx().toFloat()
    val ink = Color(HaloSettingsMaterial.divider)
    val y = size.height - .5f
    onDrawBehind { drawLine(ink, Offset(pad, y), Offset(size.width - pad, y), 1f) }
}

@Composable
internal fun staticSettings() = LocalReducedMotion.current || AerialSettings.lowEnd ||
    ResourceBudget.current.staticGlass(LocalView.current.isHardwareAccelerated)

// Identical, size-cached geometry for native Lite and Compose. No copied
// backdrop, shadow bitmap or retained full-screen layer under pickers.
internal fun Modifier.settingsSurface(radius: Dp, rail: Boolean = false) = drawWithCache {
    val plate = HaloSettingsMaterial.group(radius.toPx(), density, rail)
    plate.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
    onDrawBehind { plate.draw(drawContext.canvas.nativeCanvas) }
}

@Composable
internal fun SettingsGroup(grouped: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val rules = if (grouped) remember { OptionRules() } else null
    val surface = if (rules != null) Modifier.settingsSurface(HaloSettingsMaterial.groupRadius.dp)
        .padding(HaloSettingsMaterial.inset.dp).optionRules(rules) else Modifier
    CompositionLocalProvider(LocalGroupedOptions provides grouped, LocalRules provides rules) {
        Column(Modifier.fillMaxWidth().then(surface),
            verticalArrangement = Arrangement.spacedBy(if (grouped) 0.dp else 5.dp), content = content)
    }
}

@Composable
internal fun Modifier.optionSurface(
    active: Boolean, rest: Color, radius: Dp, divider: Boolean = false,
    tab: Boolean = false, rim: Boolean = false,
): Modifier {
    val shape = RoundedCornerShape(radius)
    if (!active) {
        val base = if (rest == Color.Transparent) this else background(rest, shape)
        if (rim) return base.border(1.dp, Color.White.copy(alpha = .65f), shape)
        return if (divider) base.idleOption() else base
    }
    if (staticSettings()) return background(Day.blue, shape)
    // Only the incoming row animates. Leaving the row cancels its coroutine
    // immediately, including on key repeats. Focus and hit bounds never move.
    val progress = remember { Animatable(0f) }
    LaunchedEffect(progress) {
        progress.animateTo(1f, tween(if (tab) Motion.profile.category else Motion.profile.option, easing = Motion.Follow))
    }
    return drawWithCache {
        val brush = Day.focus
        val corner = androidx.compose.ui.geometry.CornerRadius(radius.toPx())
        val travel = if (tab) 6.dp.toPx() else 3.dp.toPx()
        onDrawBehind {
            val delta = 1f - progress.value
            withTransform({
                translate(left = delta * travel)
                scale(1f - .023f * delta, 1f - .055f * delta)
            }) { drawRoundRect(brush, cornerRadius = corner) }
        }
    }
}
