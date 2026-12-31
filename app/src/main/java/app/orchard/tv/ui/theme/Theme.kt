package app.orchard.tv.ui.theme
import app.orchard.tv.settings.TvMotion
import app.orchard.tv.system.ResourceBudget

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.orchard.tv.R

/**
 * Pixels per dp of Aerial's 960×540 design canvas on this screen: 2 for a 1080p UI, 4 for a TV
 * that draws its UI at 4K. Anything rasterized ahead of time (tile art, wallpapers) is sized from
 * this too, so it stays as sharp as the text drawn live.
 */
fun canvasDensity(metrics: android.util.DisplayMetrics): Float =
    minOf(metrics.widthPixels, metrics.heightPixels * 16 / 9) / 960f

/** tvOS dark appearance. Values follow Apple's system colors for the dark, elevated context. */
object Palette {
    val Label = Color(0xFFFFFFFF)
    val SecondaryLabel = Color(0x99EBEBF5)
    val Glass = Color(0xE6202022)
    val Fill = Color(0x2E787880)
    val Hairline = Color(0x1AFFFFFF)
    val Green = Color(0xFF30D158)
    val Orange = Color(0xFFFF9F0A)
    val Red = Color(0xFFFF453A)

    /** tvOS draws a focused control as a near-white plate with dark content. */
    val Focus = Color(0xFFF5F5F7)
    val OnFocus = Color(0xFF1D1D1F)
}

object Motion {
    internal val profile: TvMotion get() =
        if (ResourceBudget.current == ResourceBudget.SMALL) TvMotion.Light else TvMotion.Natural
    val Follow = CubicBezierEasing(.2f, .72f, .22f, 1f)
    val Flow = CubicBezierEasing(.28f, .08f, .14f, 1f)

    val ShelfTravel = androidx.compose.animation.core.Easing { app.orchard.tv.settings.DockSize.cross(it) }

    /** Strong ease-out: entrances, anything that answers the user. */
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

    /** On-screen movement between two resting places. */
    val EaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

}

/** True when the TV's animator scale is 0 ("remove animations"). Motion collapses to fades. */
val LocalReducedMotion = staticCompositionLocalOf { false }

// Inter has an optical size axis. Text sizes get the 14pt master, display sizes the 32pt master,
// the way SF Pro switches between Text and Display. Font variations need Android 8.0; before that
// every weight would come out as Inter Regular, so those TVs use the system's Roboto instead.
@OptIn(ExperimentalTextApi::class)
private fun inter(opticalSize: Float, weights: Iterable<Int> = 100..900 step 100): FontFamily {
    if (Build.VERSION.SDK_INT < 26) return FontFamily.SansSerif
    return FontFamily(weights.map { w ->
        Font(
            R.font.inter,
            FontWeight(w),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(w),
                FontVariation.Setting("opsz", opticalSize),
            ),
        )
    })
}

val InterText = inter(14f, (100..900 step 100) + 375)
val InterDisplay = inter(32f)
private const val HomeClockWeight = 650

internal fun interTypeface(context: Context, weight: Int, display: Boolean = false): Typeface {
    val fallback = if (weight >= 600) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    if (Build.VERSION.SDK_INT < 26) return fallback
    return runCatching {
        createFontFamilyResolver(context.applicationContext)
            .resolve(if (display) InterDisplay else InterText, FontWeight(weight)).value as Typeface
    }.getOrDefault(fallback)
}

object Type {
    val Clock = TextStyle(
        fontFamily = InterDisplay, fontWeight = FontWeight.W700,
        fontSize = 104.sp, letterSpacing = (-0.04).em, color = Palette.Label,
    )
    val HomeClock = Clock.copy(
        fontFamily = inter(32f, listOf(HomeClockWeight)),
        fontWeight = if (Build.VERSION.SDK_INT >= 26) FontWeight(HomeClockWeight) else FontWeight.Medium,
        // Keep the time in one run so Inter can position the colon between digits.
        letterSpacing = (-0.005).em,
    )
    /** Over and under the large clock: the date, and the weather. */
    val ClockDate = TextStyle(
        fontFamily = InterDisplay, fontWeight = FontWeight.W600,
        fontSize = 19.sp, letterSpacing = (-0.005).em, color = Palette.Label,
    )
    val ClockDetail = TextStyle(
        fontFamily = InterText, fontWeight = FontWeight.W600,
        fontSize = 16.sp, color = Palette.Label,
    )
    /**
     * The smaller clocks (Home's small clock, Control Center, the screensaver). Display cuts and
     * negative tracking made their digits run together at these sizes (#494), so they take the
     * text cut and open tracking. Size is set where used.
     */
    val SmallClock = TextStyle(
        fontFamily = InterText, fontWeight = FontWeight.W600,
        letterSpacing = 0.05.em, color = Palette.Label,
    )
    val LargeTitle = TextStyle(
        fontFamily = InterDisplay, fontWeight = FontWeight.W600,
        fontSize = 26.sp, letterSpacing = (-0.015).em, color = Palette.Label,
    )
    val Title = TextStyle(
        fontFamily = InterDisplay, fontWeight = FontWeight.W600,
        fontSize = 19.sp, letterSpacing = (-0.01).em, color = Palette.Label,
    )
    val Headline = TextStyle(
        fontFamily = InterText, fontWeight = FontWeight.W600,
        fontSize = 15.sp, letterSpacing = (-0.005).em, color = Palette.Label,
    )
    val Body = TextStyle(
        fontFamily = InterText, fontWeight = FontWeight.W500,
        fontSize = 15.sp, color = Palette.Label,
    )
    val Callout = TextStyle(
        fontFamily = InterText, fontWeight = FontWeight.W500,
        fontSize = 13.sp, color = Palette.SecondaryLabel,
    )
    val Caption = TextStyle(
        fontFamily = InterText, fontWeight = FontWeight.W500,
        fontSize = 12.sp, letterSpacing = 0.01.em, color = Palette.SecondaryLabel,
    )
}
