package app.orchard.tv.ui.wallpaper

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.R
import app.orchard.tv.ui.components.HaloSettingsMaterial
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.wallpaper.PhoneAccess
import app.orchard.tv.wallpaper.PhoneDestination
import app.orchard.tv.wallpaper.PhoneGuideFeature
import app.orchard.tv.wallpaper.PhoneServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import app.orchard.tv.ui.theme.HaloText as BasicText

internal data class PhoneLink(val url: String, val qr: ImageBitmap)
internal data class PhoneLinkState(val link: PhoneLink? = null, val message: Int = R.string.phone_guide_connecting)

private val guideInk = Color(0xFF465675)
private val guideRows = PhoneGuideFeature.entries.chunked(2)
private val uploadRows = listOf(PhoneGuideFeature.AppIcons, PhoneGuideFeature.Arrange, PhoneGuideFeature.Family, PhoneGuideFeature.Feedback).chunked(2)

@Composable
internal fun rememberPhoneLink(active: Boolean, refresh: Int = 0): PhoneLinkState {
    val context = LocalContext.current.applicationContext
    var state by remember(context, active) { mutableStateOf(PhoneLinkState()) }
    var cachedLink by remember(context) { mutableStateOf<PhoneLink?>(null) }
    // Refresh only the worker. Clearing the link for one frame collapses the address
    // row, scrolls the TV panel up and pushes the focused reset control off screen.
    LaunchedEffect(context, active, refresh) {
        if (!active) return@LaunchedEffect
        // Do not start a server lookup or QR encoding when passing through the rail.
        if (cachedLink == null && refresh == 0) delay(130)
        while (isActive) {
            val url = withContext(Dispatchers.IO) { runCatching { PhoneServer.start(context) }.getOrNull() }
            if (url != state.link?.url || state.link == null) {
                val link = url?.let {
                    cachedLink?.takeIf { saved -> saved.url == it } ?: withContext(Dispatchers.Default) {
                        runCatching { PhoneLink(it, PhoneServer.qr(it).asImageBitmap()) }.getOrNull()
                    }
                }
                cachedLink = link
                state = PhoneLinkState(link, if (link == null) R.string.wp_phone_offline else R.string.halo_phone_same_network)
            }
            delay(5_000)
        }
    }
    return state
}

@Composable
internal fun PhoneQr(link: PhoneLink?, size: Dp) {
    Box(Modifier.size(size).background(Color.White, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center) {
        if (link == null) GlyphIcon(Glyph.Wifi, Color(0xFF1C3F64), 38.dp)
        else {
            val side = with(LocalDensity.current) {
                PhoneAccess.qrSide(link.qr.width, size.roundToPx()).toDp()
            }
            Image(link.qr, stringResource(R.string.wp_phone_title), Modifier.size(side), filterQuality = FilterQuality.None)
        }
    }
}

@Composable
internal fun PhoneConnectionGuide(link: PhoneLink?, destination: PhoneDestination, modifier: Modifier = Modifier, message: Int = R.string.phone_guide_connecting) {
    val upload = destination == PhoneDestination.Media
    val accent = Day.blue
    val divider = Color(HaloSettingsMaterial.divider)
    val qrColumn = 172.dp
    val gap = 18.dp
    val rule = with(androidx.compose.ui.platform.LocalDensity.current) { 1.toDp() }
    Row(modifier.fillMaxWidth().drawBehind {
        // The row already knows the taller column's height when drawing the divider.
        val start = (qrColumn.roundToPx() + gap.roundToPx()).toFloat()
        val width = 1f
        if (start + width <= size.width) {
            val left = if (layoutDirection == LayoutDirection.Ltr) start else size.width - start - width
            drawRect(divider, topLeft = Offset(left, 0f), size = Size(width, size.height))
        }
    }, horizontalArrangement = Arrangement.spacedBy(gap)) {
        PhoneScanColumn(link, message, qrColumn)
        Spacer(Modifier.width(rule))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            BasicText(stringResource(if (upload) R.string.phone_guide_upload_heading else R.string.phone_guide_settings_heading),
                style = Type.Title.copy(color = Day.ink))
            if (upload) {
                BasicText(stringResource(PhoneGuideFeature.Media.detail), style = Type.Body.copy(color = guideInk))
                BasicText(stringResource(R.string.phone_guide_upload_return), style = Type.Body.copy(color = guideInk))
            }
            val featuresByRow = if (upload) uploadRows else guideRows
            featuresByRow.forEachIndexed { index, features ->
                if (index > 0 && !upload) Box(Modifier.fillMaxWidth().height(rule).background(divider))
                Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    features.forEach { feature ->
                        Row(Modifier.weight(1f).then(if (upload) Modifier.background(Color(HaloSettingsMaterial.chip), RoundedCornerShape(9.dp)).padding(9.dp) else Modifier), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlyphIcon(feature.glyph, accent, 15.dp, modifier = Modifier.padding(top = 2.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                val emphasis = if (upload && feature == PhoneGuideFeature.Media) accent else Day.ink
                                BasicText(stringResource(feature.title), style = Type.Headline.copy(color = emphasis))
                                if (!upload) BasicText(stringResource(feature.detail),
                                    style = Type.Caption.copy(color = guideInk, fontSize = 12.sp, lineHeight = 16.sp))
                            }
                        }
                    }
                }
            }
            if (!upload) BasicText(stringResource(R.string.phone_guide_available),
                modifier = Modifier.padding(top = 2.dp), style = Type.Caption.copy(color = guideInk, fontSize = 12.sp))
        }
    }
}

@Composable
internal fun PhoneScanColumn(link: PhoneLink?, message: Int, width: Dp) {
    Column(Modifier.width(width), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(11.dp)) {
        BasicText(stringResource(R.string.phone_guide_scan), style = Type.Headline.copy(color = Day.ink, textAlign = TextAlign.Center))
        PhoneQr(link, 164.dp)
        BasicText(stringResource(message), style = Type.Caption.copy(color = guideInk, textAlign = TextAlign.Center, fontSize = 12.sp))
    }
}

@Composable
internal fun PhoneBrowserAddress(link: PhoneLink?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (link != null) {
            BasicText(stringResource(R.string.phone_guide_browser_address), style = Type.Caption.copy(color = guideInk))
            BasicText(link.url, style = Type.Caption.copy(color = Day.blue),
                maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
