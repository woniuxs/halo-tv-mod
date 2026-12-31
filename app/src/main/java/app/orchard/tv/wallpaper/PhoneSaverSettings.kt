package app.orchard.tv.wallpaper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Phone and TV use the same interval preferences and local library IDs. */
internal object PhoneSaverSettings {
    private val intervals = mapOf(
        "saverPhotoSeconds" to (false to false),
        "saverVideoSeconds" to (false to true),
        "saverOnlinePhotoSeconds" to (true to false),
        "saverOnlineVideoSeconds" to (true to true),
    )

    fun append(context: Context, state: JSONObject, lite: Boolean) {
        for ((key, mode) in intervals) {
            val (online, video) = mode
            if (lite && online && video) continue
            state.put(key, if (online) OnlineSaverIntervals.seconds(context, video, if (lite) 18 else 30)
                else LocalSaverSelection.seconds(context, video))
        }
        for (video in listOf(false, true)) {
            val key = if (video) "saverVideo" else "saverPhoto"
            state.put(key + "Subset", LocalSaverSelection.subset(context, video))
            state.put(key + "Ids", JSONArray(LocalSaverSelection.selectedIds(context, video).sorted()))
        }
    }

    /** Resolve the library on the request thread. Only apply a validated change after checking the lock. */
    fun change(context: Context, key: String?, raw: String?, lite: Boolean): (() -> Unit)? {
        if (key == null || raw == null) return null
        intervals[key]?.let { (online, video) ->
            if (lite && online && video) return null
            val seconds = raw.toIntOrNull() ?: return null
            if (seconds !in (if (video) 0 else 1)..LocalSaverSelection.MAX_SECONDS) return null
            return {
                if (online) OnlineSaverIntervals.choose(context, video, seconds)
                else LocalSaverSelection.chooseSeconds(context, video, seconds)
            }
        }
        val video = when (key) {
            "saverPhotoIds" -> false
            "saverVideoIds" -> true
            else -> return null
        }
        if (raw == "all") return { LocalSaverSelection.chooseMode(context, video, false) }
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return null
        if (array.length() == 0) return null
        val available = if (video) ScreensaverVideos.all(context).map { it.id }.toSet()
            else Wallpapers.items.filter { it.kind == WallpaperKind.Photo && it.id != "photo:bingrotation" }.map { it.id }.toSet()
        if (array.length() > available.size) return null
        val ids = mutableSetOf<String>()
        for (index in 0 until array.length()) {
            val id = array.opt(index) as? String ?: return null
            if (id !in available || !ids.add(id)) return null
        }
        return { LocalSaverSelection.chooseItems(context, video, ids) }
    }
}
