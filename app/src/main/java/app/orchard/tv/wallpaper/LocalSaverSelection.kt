package app.orchard.tv.wallpaper

import android.content.Context

/** Stable media IDs only: never duplicate uploaded files or hold decoded media in preferences. */
object LocalSaverSelection {
    const val MAX_SECONDS = 3600
    const val DEFAULT_PHOTO_SECONDS = 18

    fun seconds(context: Context, video: Boolean): Int =
        prefs(context).getInt(if (video) "video_seconds" else "photo_seconds", if (video) 0 else DEFAULT_PHOTO_SECONDS)
            .takeIf { it in (if (video) 0 else 1)..MAX_SECONDS } ?: if (video) 0 else DEFAULT_PHOTO_SECONDS

    fun chooseSeconds(context: Context, video: Boolean, seconds: Int) {
        if (seconds !in (if (video) 0 else 1)..MAX_SECONDS) return
        prefs(context).edit().putInt(if (video) "video_seconds" else "photo_seconds", seconds).apply()
    }

    /** A fixed video interval applies only when there can be another video to play. */
    fun videoLimitMs(context: Context): Long? =
        seconds(context, true).takeIf { it > 0 && (!subset(context, true) || selectedIds(context, true).size > 1) }?.times(1000L)

    private fun prefs(context: Context) = context.getSharedPreferences("local_saver_selection", Context.MODE_PRIVATE)
    // Keep the mode key so an upgrade opens a former single-item selection as a one-item subset.
    fun subset(context: Context, video: Boolean) = prefs(context).getBoolean(if (video) "video_single" else "photo_single", false)
    fun selectedIds(context: Context, video: Boolean): Set<String> {
        val prefs = prefs(context)
        val setKey = if (video) "video_ids" else "photo_ids"
        return if (prefs.contains(setKey)) prefs.getStringSet(setKey, emptySet()).orEmpty().toSet()
        else setOfNotNull(prefs.getString(if (video) "video_id" else "photo_id", null))
    }
    fun chooseMode(context: Context, video: Boolean, single: Boolean) {
        prefs(context).edit().putBoolean(if (video) "video_single" else "photo_single", single).apply()
    }
    fun choose(context: Context, video: Boolean, id: String) = chooseItems(context, video, setOf(id))
    fun chooseItems(context: Context, video: Boolean, ids: Set<String>) {
        prefs(context).edit().putStringSet(if (video) "video_ids" else "photo_ids", ids.toSet())
            .putBoolean(if (video) "video_single" else "photo_single", true).apply()
    }
    /** Keep the library order and use the first available item if every selected file is missing. */
    fun <T> pick(items: List<T>, single: Boolean, selected: String?, id: (T) -> String): List<T> =
        pickItems(items, single, setOfNotNull(selected), id)
    fun <T> pickItems(items: List<T>, subset: Boolean, selected: Set<String>, id: (T) -> String): List<T> =
        if (!subset) items else items.filter { id(it) in selected }.ifEmpty { items.take(1) }
    fun <T> filter(context: Context, video: Boolean, items: List<T>, id: (T) -> String) =
        pickItems(items, subset(context, video), selectedIds(context, video), id)
}
