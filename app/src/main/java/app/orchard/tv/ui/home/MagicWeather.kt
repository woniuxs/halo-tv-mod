package app.orchard.tv.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.system.Landscapes
import app.orchard.tv.system.MagicAppView
import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.weather.Weather
import app.orchard.tv.weather.WeatherNow

/** Observe the same report as the clock. No location lookup or separate weather schedule. */
@Composable
internal fun rememberMagicWeather(wallpaper: String, clockPosition: Int, dockTop: Float): MagicAppView.Atmosphere? {
    if (!MagicAppView.reactive(wallpaper) || !AerialSettings.builtinWeather) return null
    val effect = MagicSky.forReport(Weather.now) ?: return null
    val compact = AerialSettings.lite || AerialSettings.lowEnd || ResourceBudget.current == ResourceBudget.SMALL
    // Switching apps or receiving an updated temperature must not restart the particle field.
    return remember(effect, compact, clockPosition, dockTop, wallpaper) {
        MagicWeatherLayer(effect, compact, clockPosition, dockTop,
            if (wallpaper == Landscapes.VINYL) Landscapes.RECORD else -1)
    }
}

internal fun MagicSky.Companion.forReport(report: WeatherNow?): MagicSky? =
    fromKind(report?.kind?.name, report?.day == true)
