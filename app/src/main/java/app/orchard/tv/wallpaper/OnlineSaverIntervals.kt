package app.orchard.tv.wallpaper

import android.content.Context

/** Online rotation has its own timing, independent of Home and local media. */
internal object OnlineSaverIntervals {
    const val MAX_SECONDS = LocalSaverSelection.MAX_SECONDS

    fun seconds(context: Context, video: Boolean, defaultPhotoSeconds: Int = 30): Int {
        val fallback = if (video) 0 else defaultPhotoSeconds
        val minimum = if (video) 0 else 1
        return prefs(context).getInt(key(video), fallback).takeIf { it in minimum..MAX_SECONDS } ?: fallback
    }

    fun choose(context: Context, video: Boolean, seconds: Int) {
        val minimum = if (video) 0 else 1
        if (seconds in minimum..MAX_SECONDS) prefs(context).edit().putInt(key(video), seconds).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("online_saver", Context.MODE_PRIVATE)
    private fun key(video: Boolean) = if (video) "video_seconds" else "photo_seconds"
}
