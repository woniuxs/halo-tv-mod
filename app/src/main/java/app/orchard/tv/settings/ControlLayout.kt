package app.orchard.tv.settings

import android.content.Context
import app.orchard.tv.R

/** Stable wire IDs are independent of translation, enum order and the set of controls on this TV. */
internal enum class ControlItem(val id: String, val group: Int, val title: Int, val icon: Int) {
    Hero("wall", 0, R.string.home_wallpaper_screensaver, R.drawable.ph_images),
    Settings("prefs", 1, R.string.cc_halo_settings, R.drawable.ph_sliders_horizontal),
    Guard("guard", 1, R.string.cc_setup_title, R.drawable.ph_shield_check),
    Input("input", 2, R.string.cc_inputs, R.drawable.ph_monitor_arrow_up),
    Network("net", 2, R.string.cc_network, R.drawable.ph_wifi_high_bold),
    SystemSettings("system", 2, R.string.cc_system_settings, R.drawable.ph_gear_six),
    Clean("clean", 2, R.string.home_clean_background, R.drawable.ph_broom),
    Power("power", 2, R.string.halo_power, R.drawable.ph_power_bold),
    Volume("vol", 3, R.string.cc_volume, R.drawable.ph_speaker_high),
    Brightness("light", 3, R.string.cc_brightness, R.drawable.ph_sun),
    Change("change", 4, R.string.v5_shuffle, R.drawable.ph_image),
    Scan("scan", 4, R.string.cc_phone_scan, R.drawable.ph_qr_code),
    Child("child", 4, R.string.halo_kids_mode, R.drawable.ph_baby),
    Elder("elder", 4, R.string.halo_elders_mode, R.drawable.ph_eyeglasses),
    Support("support", 4, R.string.cc_support_feedback, R.drawable.ph_coffee),
    Update("update", 4, R.string.halo_update_manage, R.drawable.ph_arrows_clockwise);
    val fixed get() = this == Hero || this == Settings || this == Guard || this == Support || this == Update
}

internal enum class ControlTarget(
    val key: String, val label: Int, val shortLabel: Int, val icon: Int, val category: Int,
    val liteCategory: Int, val group: Int, val hint: Int, val setting: Int,
) {
    Appearance("appearance", R.string.cx_appearance, R.string.cx_sm_appearance, R.drawable.ph_palette, 0, 7, 0, R.string.cx_help_appearance, 0),
    Color("ink", R.string.cx_ink, R.string.cx_sm_ink, R.drawable.ph_text_a_underline, 0, 7, 0, R.string.cx_help_ink, 0),
    SettingsVisibility("settingsvisibility", R.string.cx_settingsvisibility, R.string.cx_sm_settingsvisibility, R.drawable.ph_eye, 0, 7, 0, R.string.cx_help_settingsvisibility, R.string.settings_icon_visibility),
    Shortcuts("shortcuts", R.string.cx_shortcuts, R.string.cx_sm_shortcuts, R.drawable.ph_squares_four, 0, 7, 0, R.string.cx_help_shortcuts, 0),
    Profile("profile", R.string.cx_profile, R.string.cx_sm_profile, R.drawable.ph_user, 11, 13, 0, R.string.cx_help_profile, 0),
    Avatar("avatar", R.string.cx_avatar, R.string.cx_avatar, R.drawable.ph_user_circle, 11, 13, 0, R.string.cx_help_avatar, R.string.profile_show_avatar),
    Greeting("greeting", R.string.cx_greeting, R.string.cx_sm_greeting, R.drawable.ph_hand_waving, 11, 13, 0, R.string.cx_help_greeting, R.string.profile_show_greeting),
    Apps("apps", R.string.cx_apps, R.string.cx_sm_apps, R.drawable.ph_grid_nine, 1, 1, 1, R.string.cx_help_apps, 0),
    Layout("layout", R.string.cx_layout, R.string.cx_layout, R.drawable.ph_layout, 1, 1, 1, R.string.cx_help_layout, R.string.st_layout),
    Columns("columns", R.string.cx_columns, R.string.cx_sm_columns, R.drawable.ph_columns, 1, 1, 1, R.string.cx_help_columns, R.string.st_columns),
    Plate("plate", R.string.cx_plate, R.string.cx_plate, R.drawable.ph_rectangle, 1, 1, 1, R.string.cx_help_plate, R.string.st_plate),
    Wave("wave", R.string.cx_wave, R.string.cx_wave, R.drawable.ph_wave_sine, 1, 1, 1, R.string.cx_help_wave, R.string.halo_dock_animation),
    Size("size", R.string.cx_size, R.string.cx_sm_size, R.drawable.ph_arrows_out, 1, 1, 1, R.string.cx_help_size, R.string.halo_dock_size),
    Info("info", R.string.cx_info, R.string.cx_sm_info, R.drawable.ph_list_bullets, 2, 2, 2, R.string.cx_help_info, 0),
    ClockPosition("clockposition", R.string.cx_clockposition, R.string.cx_clockposition, R.drawable.ph_arrows_out_cardinal, 2, 2, 2, R.string.cx_help_clockposition, 0),
    ClockSize("clock_size", R.string.cx_clock_size, R.string.cx_clock_size, R.drawable.ph_clock, 2, 2, 2, R.string.cx_help_clock_size, 0),
    Weight("weight", R.string.cx_weight, R.string.cx_sm_weight, R.drawable.ph_text_b, 2, 2, 2, R.string.cx_help_weight, R.string.desktop_weight),
    Hours("hours", R.string.cx_hours, R.string.cx_hours, R.drawable.ph_clock_afternoon, 2, 2, 2, R.string.cx_help_hours, 0),
    Time("time", R.string.cx_time, R.string.cx_time, R.drawable.ph_clock, 2, 2, 2, R.string.cx_help_time, 0),
    Date("date", R.string.cx_date, R.string.cx_date, R.drawable.ph_calendar_blank, 2, 2, 2, R.string.cx_help_date, 0),
    Lunar("lunar", R.string.cx_lunar, R.string.cx_lunar, R.drawable.ph_moon, 2, 2, 2, R.string.cx_help_lunar, R.string.show_lunar_date),
    Weather("weather", R.string.cx_weather, R.string.cx_weather, R.drawable.ph_cloud_sun, 2, 2, 3, R.string.cx_help_weather, R.string.wp_weather),
    City("city", R.string.cx_city, R.string.cx_city, R.drawable.ph_map_pin, 2, 2, 3, R.string.cx_help_city, R.string.wp_weather_city),
    Capacity("capacity", R.string.cx_capacity, R.string.cx_sm_capacity, R.drawable.ph_hard_drives, 0, 7, 3, R.string.cx_help_capacity, 0),
    Speed("speed", R.string.cx_speed, R.string.cx_speed, R.drawable.ph_speedometer, 0, 7, 3, R.string.cx_help_speed, R.string.halo_show_network_speed),
    Island("island", R.string.cx_island, R.string.cx_sm_island, R.drawable.ph_music_notes, 8, -1, 3, R.string.cx_help_island, 0),
    Source("source", R.string.cx_source, R.string.cx_source, R.drawable.ph_vinyl_record, 8, -1, 3, R.string.cx_help_source, 0),
    Playing("playing", R.string.cx_playing, R.string.cx_playing, R.drawable.ph_equalizer, 8, -1, 3, R.string.cx_help_playing, 0),
    SaverType("savertype", R.string.cx_savertype, R.string.cx_savertype, R.drawable.ph_monitor_play, 3, 3, 4, R.string.cx_help_savertype, R.string.ss_kind),
    Delay("delay", R.string.cx_delay, R.string.cx_sm_delay, R.drawable.ph_hourglass, 3, 3, 4, R.string.cx_help_delay, R.string.ss_delay),
    Saver("saver", R.string.cx_saver, R.string.cx_sm_saver, R.drawable.ph_speaker_high, 3, 3, 4, R.string.cx_help_saver, R.string.saver_sound),
    SaverTime("savertime", R.string.cx_savertime, R.string.cx_sm_savertime, R.drawable.ph_clock_countdown, 3, 3, 4, R.string.cx_help_savertime, R.string.ss_show_time),
    Back("back", R.string.cx_back, R.string.cx_sm_back, R.drawable.ph_arrow_u_up_left, 3, 3, 4, R.string.cx_help_back, R.string.ss_back),
    Playback("playback", R.string.cx_playback, R.string.cx_sm_playback, R.drawable.ph_play_circle, 3, 3, 4, R.string.cx_help_playback, R.string.halo_saver_playback),
    Interval("interval", R.string.cx_interval, R.string.cx_sm_interval, R.drawable.ph_timer, 3, 3, 4, R.string.cx_help_interval, R.string.halo_saver_interval),
    Flip("flip", R.string.cx_flip, R.string.cx_sm_flip, R.drawable.ph_calendar_dots, 3, 3, 4, R.string.cx_help_flip, 0),
    Remote("remote", R.string.cx_remote, R.string.cx_sm_remote, R.drawable.ph_game_controller, 4, 4, 5, R.string.cx_help_remote, 0),
    Focus("focus", R.string.cx_focus, R.string.cx_focus, R.drawable.ph_frame_corners, 4, 4, 5, R.string.cx_help_focus, R.string.st_focus_style),
    Sounds("sounds", R.string.cx_sounds, R.string.cx_sounds, R.drawable.ph_speaker_low, 4, 4, 5, R.string.cx_help_sounds, R.string.st_sounds),
    Effects("effects", R.string.cx_effects, R.string.cx_effects, R.drawable.ph_gauge, 11, -1, 5, R.string.cx_help_effects, 0),
    Names("names", R.string.cx_names, R.string.cx_sm_names, R.drawable.ph_text_aa, 1, 1, 5, R.string.cx_help_names, R.string.st_names),
    Hidden("hidden", R.string.cx_hidden, R.string.cx_sm_hidden, R.drawable.ph_eye_slash, 1, 1, 5, R.string.cx_help_hidden, R.string.st_hidden_apps),
    Lock("lock", R.string.cx_lock, R.string.cx_sm_lock, R.drawable.ph_lock_simple, 1, 1, 5, R.string.cx_help_lock, R.string.st_home_lock),
    InputPin("inputpin", R.string.cx_inputpin, R.string.cx_sm_inputpin, R.drawable.ph_monitor_arrow_up, 1, 1, 6, R.string.cx_help_inputpin, R.string.v5_pin),
    Parent("parent", R.string.cx_parent, R.string.cx_parent, R.drawable.ph_lock_key, 5, 5, 6, R.string.cx_help_parent, R.string.st_pin),
    Kids("kids", R.string.cx_kids, R.string.cx_sm_kids, R.drawable.ph_baby, 5, 5, 6, R.string.cx_help_kids, 0),
    Elders("elders", R.string.cx_elders, R.string.cx_sm_elders, R.drawable.ph_eyeglasses, 9, 9, 6, R.string.cx_help_elders, 0),
    Local("local", R.string.cx_local, R.string.cx_local, R.drawable.ph_folder, 3, 12, 6, R.string.cx_help_local, 0),
    Online("online", R.string.cx_online, R.string.cx_online, R.drawable.ph_images, 3, 0, 6, R.string.cx_help_online, 0),
    About("about", R.string.cx_about, R.string.cx_sm_about, R.drawable.ph_info, 7, 6, 6, R.string.cx_help_about, 0),
    Diagnostic("diagnostic", R.string.cx_diagnostic, R.string.cx_diagnostic, R.drawable.ph_first_aid_kit, 7, -1, 6, R.string.cx_help_diagnostic, 0)
}

internal data class ControlLayout private constructor(
    val order: List<ControlItem>,
    val hidden: Set<ControlItem>,
    val replacements: Map<ControlItem, ControlTarget> = emptyMap(),
) {
    fun visible(group: Int) = order.filter { it.group == group && it !in hidden }
    fun available(item: ControlItem, volume: Boolean, brightness: Boolean) = replacements.containsKey(item) || when (item) {
        ControlItem.Volume -> volume
        ControlItem.Brightness -> brightness
        else -> true
    }
    fun sliders(volume: Boolean, brightness: Boolean) = visible(3).filter { available(it, volume, brightness) }
    fun toggle(item: ControlItem) = when {
        item.fixed -> this
        item in hidden -> copy(hidden = hidden - item)
        else -> copy(hidden = hidden + item)
    }
    fun replace(item: ControlItem, target: ControlTarget?): ControlLayout {
        if (item.fixed || (target != null && replacements.any { it.key != item && it.value == target })) return this
        return copy(hidden = hidden - item, replacements = if (target == null) replacements - item else replacements + (item to target))
    }
    fun move(item: ControlItem, step: Int): ControlLayout {
        val group = visible(item.group).filterNot { it.fixed }
        if (item !in group || step !in -1..1 || step == 0) return this
        val target = group.getOrNull(group.indexOf(item) + step) ?: return this
        return copy(order = order.toMutableList().apply { java.util.Collections.swap(this, indexOf(item), indexOf(target)) })
    }
    fun encode() = order.joinToString(",") { slot ->
        (if (slot in hidden) "-" else "") + slot.id + (replacements[slot]?.let { ":" + it.key } ?: "")
    }
    fun save(context: Context) {
        context.getSharedPreferences("control_center", 0).edit().putString("items", encode()).apply()
    }
    companion object {
        val default = ControlLayout(ControlItem.entries.toList(), emptySet())
        fun load(context: Context) = decode(context.getSharedPreferences("control_center", 0).getString("items", null))
        fun decode(value: String?): ControlLayout {
            if (value.isNullOrBlank()) return default
            val seen = linkedSetOf<ControlItem>()
            val hidden = mutableSetOf<ControlItem>()
            val overrides = mutableMapOf<ControlItem, ControlTarget>()
            for (token in value.split(',')) {
                val key = token.removePrefix("-").substringBefore(':')
                val item = ControlItem.entries.find { it.id == key } ?: continue
                if (item.fixed || !seen.add(item)) continue
                if (token.startsWith("-")) hidden.add(item)
                val shortcut = when (val route = token.substringAfter(':', "")) {
                    "peek" -> ControlTarget.Layout
                    "islandposition" -> ControlTarget.Island
                    else -> ControlTarget.entries.find { it.key == route }
                }
                if (shortcut != null && shortcut !in overrides.values) overrides[item] = shortcut
            }
            seen.addAll(default.order.filterNot { it.fixed })
            // Preserve a legacy custom order within each group but always pin the five anchors.
            val sorted = seen.sortedBy { it.group }.iterator()
            return ControlLayout(default.order.map { if (it.fixed) it else sorted.next() }, hidden, overrides)
        }
    }
}

/** Shared presentation groups. Keep persisted routes and PIN return destinations stable. */
internal object SettingsGroups {
    // Keep the IDs used by saved shortcuts. The sidebar only groups their destinations.
    fun rail(category: Int, lite: Boolean): Int = when (category) {
        9 -> 5
        else -> category
    }
    fun tab(category: Int, page: Int, lite: Boolean): Int = when (category) {
        9 -> 1
        else -> page
    }
    fun destination(rail: Int, index: Int, lite: Boolean): Pair<Int, Int> = when {
        rail == 5 && index == 1 -> 9 to 1
        else -> rail to index
    }

    fun labels(category: Int, lite: Boolean): List<Int> = when (category) {
        1 -> listOf(R.string.cx_arrange, R.string.cx_dock, R.string.cx_manage)
        2 -> listOf(R.string.cx_clock_tab, R.string.cx_weather_tab)
        4 -> listOf(R.string.cx_remote_tab)
        7 -> if (!lite) listOf(R.string.cx_version, R.string.cx_credits) else listOf(R.string.cx_display)
        5, 9 -> listOf(R.string.settings_children, R.string.settings_elders)
        8 -> listOf(R.string.cx_music)
        0 -> listOf(R.string.cx_display)
        (if (lite) 13 else 11) -> listOf(R.string.cx_personal)
        (if (lite) 11 else 10) -> listOf(R.string.cc_phone_scan)
        else -> listOf(R.string.cx_version, R.string.cx_credits)
    }
    fun page(category: Int, row: Int, lite: Boolean): Int {
        if (category == 9) return 1
        if (row == 0) return 0
        return when (category) {
            1 -> when (row) {
                R.string.st_plate, R.string.halo_dock_animation, R.string.halo_dock_size,
                R.string.icon_shape, R.string.st_names -> 1
                R.string.v5_pin, R.string.st_home_lock, R.string.st_hidden_apps -> 2
                else -> 0
            }
            2 -> when (row) {
                R.string.wp_weather, R.string.wp_weather_city -> 1
                else -> 0
            }
            else -> 0
        }
    }
}

/** Upgrade cleanup runs off the home thread. Do not change wallpaper/video opt-ins or other preferences. */
internal fun removeRetiredDisplayChoices(context: Context) {
    fun discard(file: String, vararg keys: String) {
        val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
        if (keys.none { prefs.contains(it) }) return
        val edit = prefs.edit()
        for (key in keys) edit.remove(key)
        edit.apply()
    }
    // 467/468 and Lite 300 wrote a private package with its own enable marker.
    // Only retire these two directories, using the existing background cleanup.
    for (name in arrayOf("misans", "misans.tmp")) {
        runCatching {
            val folder = java.io.File(context.filesDir.canonicalFile, name)
            if (folder.isDirectory && folder.canonicalFile == folder.absoluteFile) folder.deleteRecursively()
        }
    }
    discard("display_lab", "starting", "confirmed")
    discard("uhd_canvas", "forced", "slow", "slow_why", "halo_4k_removed")
}
