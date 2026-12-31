package app.orchard.tv.weather

import app.orchard.tv.R

internal enum class WeatherDisplay(val key: String, val label: Int) {
    Detailed("detailed", R.string.weather_detailed_display),
    Simple("simple", R.string.weather_simple_display),
    Off("off", R.string.st_off);

    companion object {
        fun from(visible: Boolean, simple: Boolean): WeatherDisplay = when {
            !visible -> Off
            simple -> Simple
            else -> Detailed
        }

        fun of(key: String?): WeatherDisplay? = entries.firstOrNull { it.key == key }
    }
}
