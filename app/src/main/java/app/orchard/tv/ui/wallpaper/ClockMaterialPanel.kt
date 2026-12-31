package app.orchard.tv.ui.wallpaper

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.R
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.ClockMaterial
import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.ui.theme.HaloText
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Type

private val finishInk = Color(0xFF101E34)
private val finishBlue = Color(0xFF005BD6)
private val selectedFinish = Brush.linearGradient(listOf(Color(0xFF0E8AFF), Color(0xFF0060DF)))
private val finishCard = Brush.linearGradient(listOf(Color(0xFAF5F7FF), Color(0xFCE7EFFB)))
private val finishShape = RoundedCornerShape(34.dp)

@Composable
internal fun ClockMaterial.homeHint(): Int = when {
    this == ClockMaterial.Frosted -> hint
    AerialSettings.clockPosition == 3 -> R.string.clock_glass_compact
    LocalReducedMotion.current || AerialSettings.lite ||
        ResourceBudget.current.staticGlass(LocalView.current.isHardwareAccelerated) -> R.string.clock_glass_static
    else -> hint
}

/** D-pad focus stays with RemotePickerHost. Touch and pointer use the same staged selection. */
@Composable
internal fun ClockMaterialPanel(
    material: ClockMaterial,
    preview: (ClockMaterial) -> Unit,
    apply: () -> Unit,
    back: () -> Unit,
) {
    Column(Modifier.padding(bottom = 28.dp).widthIn(max = 630.dp).fillMaxWidth()
        .shadow(9.dp, finishShape).background(finishCard, finishShape)
        .padding(start = 21.dp, end = 21.dp, top = 17.dp, bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                HaloText(stringResource(R.string.settings_category_clock) + "   ›   " + stringResource(R.string.cx_clock_tab),
                    style = Type.Body.copy(color = Color(0xFF57657D), fontSize = 13.sp, lineHeight = 18.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                HaloText(stringResource(R.string.clock_material), Modifier.padding(top = 3.dp),
                    style = Type.Body.copy(color = finishInk, fontWeight = FontWeight.SemiBold,
                        fontSize = 23.sp, lineHeight = 29.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.widthIn(min = 240.dp, max = 320.dp).width(IntrinsicSize.Max)
                .background(Color(0xCFD3DFEF), CircleShape).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                for (option in ClockMaterial.entries) {
                    val active = option == material
                    val ink = if (active) Color.White else finishInk
                    Row(Modifier.weight(1f).height(44.dp)
                        .then(if (active) Modifier.background(selectedFinish, CircleShape) else Modifier)
                        .focusProperties { canFocus = false }.clickable { preview(option) }
                        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center) {
                        val tint = if (active) Color.White else Color(0xFF8299B8)
                        val sample = if (option == ClockMaterial.Glass)
                            listOf(tint.copy(alpha = .9f), tint.copy(alpha = .14f), tint.copy(alpha = .45f))
                        else listOf(Color.White, Color(0xFFDFE9FC))
                        Box(Modifier.size(18.dp).background(Brush.linearGradient(sample), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = .86f), CircleShape))
                        Spacer(Modifier.width(7.dp))
                        HaloText(stringResource(option.label), style = Type.Body.copy(color = ink,
                            fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 21.sp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Spacer(Modifier.padding(top = 14.dp, bottom = 11.dp).fillMaxWidth().height(1.dp)
            .background(Color(0x367B93B3)))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HaloText(stringResource(material.homeHint()), Modifier.weight(1f),
                style = Type.Body.copy(color = Color(0xFF435168), fontSize = 14.5.sp, lineHeight = 19.sp),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            FinishKey(R.string.clock_finish_back, finishInk, back)
            FinishKey(R.string.clock_finish_apply, finishBlue, apply)
        }
    }
}

@Composable
private fun FinishKey(label: Int, ink: Color, click: () -> Unit) {
    HaloText(stringResource(label), Modifier.background(Color(0xCCDBE5F4), CircleShape)
        .focusProperties { canFocus = false }.clickable(onClick = click).padding(horizontal = 13.dp, vertical = 6.dp),
        style = Type.Body.copy(color = ink, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp),
        maxLines = 1)
}
