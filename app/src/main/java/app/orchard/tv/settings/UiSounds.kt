package app.orchard.tv.settings

import app.orchard.tv.R

/** Selected bank only. First three slots are move, OK and back. Menu and Home are optional. */
enum class UiSounds(val key: String, val label: Int, val samples: List<Int> = emptyList()) {
    Crystal("crystal", R.string.sound_crystal, listOf(R.raw.ui_move, R.raw.ui_select, R.raw.ui_back, R.raw.ui_limit)),
    Mix("mix", R.string.sound_mix, listOf(R.raw.ui_drop_move, R.raw.ui_wave_ok, R.raw.ui_wave_back, R.raw.ui_bounce_menu, R.raw.ui_air_home)),
    Air("air", R.string.sound_air, listOf(R.raw.ui_air_move, R.raw.ui_air_ok, R.raw.ui_air_back, R.raw.ui_air_menu, R.raw.ui_air_home)),
    Wave("wave", R.string.sound_wave, listOf(R.raw.ui_wave_move, R.raw.ui_wave_ok, R.raw.ui_wave_back, R.raw.ui_wave_menu, R.raw.ui_wave_home)),
    Pulse("pulse", R.string.sound_pulse, listOf(R.raw.ui_pulse_move, R.raw.ui_pulse_ok, R.raw.ui_pulse_back, R.raw.ui_pulse_menu, R.raw.ui_pulse_home)),
    Chime("chime", R.string.sound_chime, listOf(R.raw.ui_chime_move, R.raw.ui_chime_ok, R.raw.ui_chime_back, R.raw.ui_chime_menu, R.raw.ui_chime_home)),
    Drop("drop", R.string.sound_drop, listOf(R.raw.ui_drop_move, R.raw.ui_drop_ok, R.raw.ui_drop_back, R.raw.ui_drop_menu, R.raw.ui_drop_home)),
    Bloom("bloom", R.string.sound_bloom, listOf(R.raw.ui_bloom_move, R.raw.ui_bloom_ok, R.raw.ui_bloom_back, R.raw.ui_bloom_menu, R.raw.ui_bloom_home)),
    Bounce("bounce", R.string.sound_bounce, listOf(R.raw.ui_bounce_move, R.raw.ui_bounce_ok, R.raw.ui_bounce_back, R.raw.ui_bounce_menu, R.raw.ui_bounce_home)),
    Off("off", R.string.sound_silent),
    Tv("tv", R.string.st_sounds_tv);

    // Older selections stay playable and selectable until the owner chooses another sound.
    fun visible() = (listOf(Crystal, Bounce, Mix, Air, Wave, Tv, Off) + this).distinct()

    val hasMenuAndHome get() = samples.size == 5

    companion object {
        fun of(key: String?) = when (key) {
            "wood", "bell", "aerial", "soft", "pop" -> Crystal
            else -> entries.firstOrNull { it.key == key }
        }
    }
}
