package app.orchard.tv.island

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

internal data class IslandOptions(
    val enabled: Boolean = false,
    val music: Boolean = true,
    val musicPackages: Set<String> = emptySet(),
)

internal class IslandPreferences(context: Context) {
    companion object {
        @Volatile private var instance: IslandPreferences? = null
        fun shared(context: Context): IslandPreferences = instance ?: synchronized(this) {
            instance ?: IslandPreferences(context.applicationContext).also { instance = it }
        }
    }

    private val prefs = context.getSharedPreferences("desktop_island", Context.MODE_PRIVATE)
    var options by mutableStateOf(
        IslandOptions(
            enabled = prefs.getBoolean("enabled", false),
            music = prefs.getBoolean("music", true),
            musicPackages = prefs.getStringSet("music_packages", null)?.toSet()
                ?: setOfNotNull(prefs.getString("music_package", null)?.takeIf(String::isNotBlank)),
        ),
    )
        private set

    fun change(transform: (IslandOptions) -> IslandOptions) {
        val next = transform(options)
        if (next == options) return
        options = next
        prefs.edit {
            putBoolean("enabled", next.enabled)
            putBoolean("music", next.music)
            putStringSet("music_packages", next.musicPackages)
            remove("music_package")
        }
    }
}
