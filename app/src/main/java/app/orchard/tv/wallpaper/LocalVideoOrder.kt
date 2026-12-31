package app.orchard.tv.wallpaper

/** Playback is an explicit choice. Only the filename mode changes the visible library order. */
internal object LocalVideoOrder {
    const val DEFAULT = 0
    const val RANDOM = 1
    const val FILENAME = 2

    fun decode(saved: Int?, shuffle: Boolean?, oldByName: Boolean): Int = when {
        saved != null && saved in DEFAULT..FILENAME -> saved
        shuffle != null -> if (shuffle) RANDOM else DEFAULT
        oldByName -> FILENAME
        else -> DEFAULT
    }

    // Compare digit runs without converting to integers (including very long camera timestamps).
    // Equal titles retain their stable library ID order on every surface.
    private fun compareTitle(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            if (a[i] in '0'..'9' && b[j] in '0'..'9') {
                val startA = i
                val startB = j
                while (i < a.length && a[i] == '0') i++
                while (j < b.length && b[j] == '0') j++
                val firstA = i
                val firstB = j
                while (i < a.length && a[i] in '0'..'9') i++
                while (j < b.length && b[j] in '0'..'9') j++
                val length = (i - firstA).compareTo(j - firstB)
                if (length != 0) return length
                for (offset in 0 until i - firstA) {
                    val digit = a[firstA + offset].compareTo(b[firstB + offset])
                    if (digit != 0) return digit
                }
                val padding = (i - startA).compareTo(j - startB)
                if (padding != 0) return padding
            } else {
                val c = a[i++].lowercaseChar().compareTo(b[j++].lowercaseChar())
                if (c != 0) return c
            }
        }
        return (a.length - i).compareTo(b.length - j)
    }

    private fun <T> byTitle(list: List<T>, name: (T) -> String, id: (T) -> String): List<T> =
        list.sortedWith { a, b ->
            val order = compareTitle(name(a), name(b))
            if (order != 0) order else id(a).compareTo(id(b))
        }

    fun library(films: List<ScreensaverVideo>, order: Int): List<ScreensaverVideo> {
        if (order != FILENAME || films.size < 2) return films
        return byTitle(films, { it.title }, { it.id })
    }

    fun cards(items: List<Wallpaper>, order: Int): List<Wallpaper> {
        if (order != FILENAME) return items
        val videos = items.filter { it.id.startsWith(Wallpapers.VIDEO_PREFIX) }
        if (videos.size < 2) return items
        val sorted = byTitle(videos, { it.title }, { it.id }).iterator()
        return items.map { if (it.id.startsWith(Wallpapers.VIDEO_PREFIX)) sorted.next() else it }
    }

    fun playlist(films: List<ScreensaverVideo>, order: Int, seed: Long, start: String?): List<ScreensaverVideo> {
        val sorted = orderLocalVideos(library(films, order), order == RANDOM, seed)
        val index = if (start == null) -1 else sorted.indexOfFirst { it.id == start }
        return if (index > 0) sorted.drop(index) + sorted.take(index) else sorted
    }
}
