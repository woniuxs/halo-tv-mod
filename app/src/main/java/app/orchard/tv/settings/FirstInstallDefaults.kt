package app.orchard.tv.settings

import android.content.Context
import app.orchard.tv.system.MagicAppView
import app.orchard.tv.system.Landscapes

/** Both managers can start first. Never reinterpret missing keys in an existing profile. */
internal object FirstInstallDefaults {
    const val VIDEO_ACCESS = "video_desktop_opt_in_hd_51"
    private const val FOCUS_SEEDED = "magic_focus_v1"
    const val WEATHER = "builtin_weather"

    /** Migrate the visible scene's old choice once. Changing scenes must not flip the switch. */
    @Synchronized
    fun builtInWeather(context: Context, lite: Boolean): Boolean {
        val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        if (settings.contains(WEATHER)) return settings.getBoolean(WEATHER, !lite)
        val selected = context.getSharedPreferences("wallpaper", Context.MODE_PRIVATE).getString("selected", null)
        val enabled = when (selected) {
            Landscapes.SEA -> settings.getBoolean("land_sea_weather", true)
            "land:tree" -> settings.getBoolean("land_tree_weather", !lite)
            else -> settings.getBoolean("magic_weather", !lite)
        }
        settings.edit().putBoolean(WEATHER, enabled).apply()
        return enabled
    }

    @Suppress("UseKtx") // Shared with Lite, which has no AndroidX dependency.
    @Synchronized
    fun seed(context: Context, lite: Boolean) {
        val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val wallpaper = context.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
        val installed = wallpaper.getBoolean("magic_defaults_5_0", false)
        // Capture the install state before any migration writes. Both managers can run first.
        val fresh = !installed && settings.all.isEmpty() && wallpaper.all.isEmpty() && runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).let {
                it.firstInstallTime > 0L && it.firstInstallTime == it.lastUpdateTime
            }
        }.getOrDefault(false)
        val selected = wallpaper.getString("selected", null).orEmpty()
        if (!settings.getBoolean(FOCUS_SEEDED, false)) {
            val family = context.getSharedPreferences("restricted", Context.MODE_PRIVATE)
            // Older builds can seed an empty allowlist even if a family desktop was never set up.
            val configured = family.contains("enabled") || family.contains("kind") ||
                family.contains("elders_follow_app") || family.contains("elders_desktop_locked") ||
                family.contains("elders_dock_columns") || family.contains("kids_dock_columns") ||
                !family.getString("allowed_kids", null).isNullOrBlank() ||
                !family.getString("allowed_elders", null).isNullOrBlank() ||
                family.contains("allowed")
            if (!configured && !family.contains("family_pet_default"))
                family.edit().putBoolean("family_pet_default", true).apply()
            // The only intentional reset. Persist the marker with the choice, including on upgrade.
            settings.edit().putString("focus_style", FocusStyle.Magic.key)
                .putBoolean(FOCUS_SEEDED, true).apply()
        }
        if (selected == "land:zen") wallpaper.edit().putString("selected", Landscapes.LETTER).apply()
        if (installed && !settings.contains(WEATHER)) builtInWeather(context, lite)
        // A current, user-selected 5.0 video keeps playing after an in-place upgrade.
        // Never grant access based on a stale online catalogue or a quality preference.
        val selectedVideo = selected == "videos:mine" || selected.startsWith("video:") || selected == "aerial:live"
        val previousAccess = selectedVideo || wallpaper.getBoolean("online_video_enabled", false)
        if (!lite && previousAccess && !wallpaper.contains(VIDEO_ACCESS)) {
            wallpaper.edit().putBoolean(VIDEO_ACCESS, true).apply()
        }
        val fallback = if (lite) MagicAppView.STILL else MagicAppView.MOTION
        if (lite && selected == MagicAppView.MOTION) wallpaper.edit().putString("selected", fallback).apply()
        if (installed) return
        if (fresh) {
            settings.edit().apply {
                putString("ui_sounds_kind", UiSounds.Bounce.key)
                putString("desktop_shortcuts", listOf(DesktopShortcut.Clean, DesktopShortcut.Wallpaper,
                    DesktopShortcut.PhoneSettings).joinToString(",") { it.key })
                putInt("screensaver_minutes", 10)
                putInt("app_name_style", 2)
                if (lite) {
                    putInt("plate_style", 1)
                    putString("clock_hours", ClockHours.H24.key)
                } else putBoolean("magic_weather", true)
            }.apply()
        }
        wallpaper.edit().apply {
            // Upgraders predating the defaults marker may already have selected their own media.
            if (fresh) putString("selected", Landscapes.BLOCKS)
            else if (selected.isBlank() || selected.startsWith("grad:")) putString("selected", fallback)
            putBoolean("magic_defaults_5_0", true)
        }.apply()
    }
}
