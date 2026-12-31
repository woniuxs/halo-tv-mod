package app.orchard.tv.settings

import android.content.SharedPreferences
import app.orchard.tv.R

/** Home only. The clock colour, type size, weight, Dock and saver remain independent. */
internal enum class ClockMaterial(val key: String, val label: Int, val hint: Int) {
    Glass("glass", R.string.clock_material_glass, R.string.clock_glass_hint),
    Frosted("frosted", R.string.clock_material_frosted, R.string.clock_frosted_hint);

    companion object {
        const val PREF = "clock_material"
        fun read(prefs: SharedPreferences): ClockMaterial {
            val key = try { prefs.getString(PREF, null) } catch (_: ClassCastException) { null }
            return if (key == Frosted.key) Frosted else Glass
        }
    }
}
