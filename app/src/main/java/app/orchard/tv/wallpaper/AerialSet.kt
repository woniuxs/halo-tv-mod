package app.orchard.tv.wallpaper

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate

/**
 * The small collection of aerial films kept for the desktop wallpaper. Online screensavers
 * draw a fresh playlist independently and do not change this collection.
 *
 * - [MAX] films, newest first. Home plays them in order and saves its position in Wallpapers.liveSpot.
 * - A new film joins once a day (see [due]); [addNew] also replaces one on demand.
 */
object AerialSet {
    const val MAX = 3

    private const val PREFS = "aerial_set"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun ids(context: Context): List<String> =
        prefs(context).getString("films", null)?.split(',')?.filter { it.isNotEmpty() }.orEmpty()

    private fun save(context: Context, ids: List<String>, day: String? = null) = prefs(context).edit {
        putString("films", ids.joinToString(","))
        if (day != null) putString("day", day)
    }

    /** The set, newest first; on the first use, the film the wallpaper last showed, else any one. */
    @Synchronized
    fun films(context: Context): List<Aerial> {
        val all = Aerials.all(context)
        val known = ids(context).mapNotNull { id -> all.firstOrNull { it.id == id } }
        if (known.isNotEmpty()) return known
        val first = runCatching { Wallpapers.liveSpot() }.getOrNull()?.first?.let { id -> all.firstOrNull { it.id == id } } ?: all.random()
        save(context, listOf(first.id), today())
        return listOf(first)
    }

    /**
     * The films in playing order from [current]: it first, then those after it in the set, then
     * round to those before. A film not in the set (the wallpaper's from before 1.70) joins it.
     */
    @Synchronized
    fun playlist(context: Context, current: String?): List<Aerial> {
        var set = films(context)
        val all = Aerials.all(context)
        if (current != null && set.none { it.id == current }) {
            all.firstOrNull { it.id == current }?.let { film ->
                set = (listOf(film) + set).take(MAX)
                save(context, set.map { it.id })
            }
        }
        val at = set.indexOfFirst { it.id == current }.coerceAtLeast(0)
        return set.drop(at) + set.take(at)
    }

    /** The desktop uses one pinned film or its own rotating playlist. */
    fun wallpaperPlaylist(context: Context, pinned: String?, current: String?): List<Aerial> =
        pinned?.let { id -> Aerials.all(context).firstOrNull { it.id == id } }?.let(::listOf) ?: playlist(context, current)

    /** The film a new day brings in, chosen ahead so the screensaver's start can be fetched first. */
    @Synchronized
    fun nextNew(context: Context): Aerial {
        val all = Aerials.all(context)
        prefs(context).getString("next", null)?.let { id -> all.firstOrNull { it.id == id } }?.let { return it }
        val kept = ids(context).toSet()
        val film = all.filter { it.id !in kept }.randomOrNull() ?: all.random()
        prefs(context).edit { putString("next", film.id) }
        return film
    }

    /** A film joins the set as its newest, the oldest leaves, and the next new one is chosen afresh. */
    @Synchronized
    fun addNew(context: Context): Aerial {
        val film = nextNew(context)
        val set = (listOf(film.id) + ids(context).filter { it != film.id }).take(MAX)
        save(context, set, today())
        prefs(context).edit { remove("next") }
        app.orchard.tv.system.DiagLog.i("aerial films now ${set.joinToString(",") { it.take(8) }}")
        return film
    }

    /** Whether today has not had its new film yet. */
    fun due(context: Context): Boolean = prefs(context).getString("day", null) != today()

    /** Today's date; a test moves it on. */
    internal var today: () -> String = { LocalDate.now().toString() }
}
