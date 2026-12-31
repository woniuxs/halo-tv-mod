package app.orchard.tv.apps

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

/** A folder on Home, as on tvOS: a tile in the grid that opens to show the apps put in it. */
data class Folder(val id: String, val name: String, val apps: List<String>) {
    val key: String get() = FOLDER_KEY_PREFIX + id
}

const val FOLDER_KEY_PREFIX = "folder:"
internal const val FOLDER_NAME_MAX = 24

/** What Home shows: its tiles in order (apps and folders), each folder's apps, and the hidden apps. */
class Arrangement(val home: List<AppEntry>, val folders: Map<String, List<AppEntry>>, val hidden: List<AppEntry>)

/**
 * The user's arrangement, keyed by package name: tile order, folders and hidden apps. A folder
 * holds its place in the order by its key; an app in a folder is not in the order itself.
 */
class LayoutStore(context: Context) {
    private val prefs = context.getSharedPreferences("layout", Context.MODE_PRIVATE)

    private var order: List<String> =
        prefs.getString("order", null)?.split(',')?.filter { it.isNotBlank() } ?: emptyList()
    private var hidden: Set<String> = prefs.getStringSet("hidden", null)?.toSet() ?: emptySet()
    // Never let package discovery overwrite malformed user data. Explicit edits can still
    // publish a repaired layout. Keep the unparseable original for recovery in that case.
    private var damaged: String? = null
    private var folders: Map<String, Folder> = restoreFolders()
    private var initialized = prefs.getBoolean("initialized", false) || order.isNotEmpty()
    private val observers = LinkedHashSet<() -> Unit>()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var notificationPosted = false

    @Volatile var revision = 0L
        private set

    @Synchronized fun observe(observer: () -> Unit) { observers.add(observer) }
    @Synchronized fun removeObserver(observer: () -> Unit) { observers.remove(observer) }

    companion object {
        private var shared: LayoutStore? = null

        /** One arrangement for every Home instance in this process. */
        @Synchronized fun shared(context: Context): LayoutStore =
            shared ?: LayoutStore(context.applicationContext).also { shared = it }
    }

    /**
     * Home in the user's order. Newly installed apps join at the end; [folderTile] makes the tile
     * for a folder from the apps in it that are installed and not hidden. A folder with none of
     * those shows no tile, but keeps its apps for when they come back.
     */
    @Synchronized fun arrange(all: List<AppEntry>, folderTile: (Folder, List<AppEntry>) -> AppEntry): Arrangement {
        val byKey = all.associateBy { it.key }
        if (!initialized && all.isNotEmpty()) {
            order = all.sortedWith(Defaults.comparator).map { it.key }
            hidden = Defaults.hidden(byKey.keys)
            initialized = true
            if (damaged == null) save()
        } else if (initialized) {
            val known = order.toHashSet().apply { folders.values.forEach { addAll(it.apps) } }
            val fresh = all.filter { it.key !in known }.sortedWith(Defaults.comparator)
            // A missing package may just be updating. Preserve its slot until it comes back.
            if (fresh.isNotEmpty()) {
                order = order + fresh.map { it.key }
                if (damaged == null) save()
            }
        }
        val contents = folders.mapValues { (_, f) -> f.apps.mapNotNull(byKey::get).filter { it.key !in hidden } }
        val home = order.mapNotNull { key ->
            val folder = folderOf(key)
            if (folder != null) contents[folder.id]?.takeIf { it.isNotEmpty() }?.let { folderTile(folder, it) }
            else byKey[key]?.takeIf { key !in hidden }
        }
        val inAnyOrder = order + folders.values.flatMap { it.apps }
        return Arrangement(home, contents, inAnyOrder.mapNotNull(byKey::get).filter { it.key in hidden })
    }

    @Synchronized fun folders(): List<Folder> = order.mapNotNull(::folderOf)

    /** Apps whose artwork the 1.56 home preloads before the rest on a cold start. */
    @Synchronized fun leading(tiles: Int, installed: Set<String>): Set<String> = buildSet {
        var n = 0
        for (key in order) {
            if (n >= tiles) break
            if (key in hidden) continue
            val folder = folderOf(key)
            if (folder != null) {
                val inside = folder.apps.filter { it !in hidden && it in installed }
                if (inside.isEmpty()) continue
                addAll(inside.take(9))
            } else if (key in installed) add(key)
            else if (!key.startsWith(SOURCE_KEY_PREFIX)) continue
            n++
        }
    }

    /** The folder [key] is in, if any. */
    @Synchronized fun folderHolding(key: String): Folder? = folders.values.firstOrNull { key in it.apps }

    /**
     * Puts [key] into folder [id], at its end, or into a new folder called [newName] that takes
     * the app's place on Home. Returns the folder's id.
     */
    @Synchronized fun putInFolder(key: String, id: String?, newName: String): String {
        val list = order.toMutableList()
        // A new folder takes the app's place, or sits beside the folder the app comes from.
        val at = list.indexOf(key).takeIf { it >= 0 }
            ?: folderHolding(key)?.let { list.indexOf(it.key) + 1 }?.takeIf { it > 0 }
            ?: list.size
        takeOut(key, list)
        val folder = id?.let(folders::get)
        val into = if (folder != null) {
            folder.copy(apps = folder.apps + key)
        } else {
            val newId = ((folders.keys.mapNotNull { it.toIntOrNull() }.maxOrNull() ?: 0) + 1).toString()
            Folder(newId, newName, listOf(key)).also { list.add(at.coerceAtMost(list.size), it.key) }
        }
        folders = folders + (into.id to into)
        dropEmpty(list)
        order = list
        save()
        return into.id
    }

    /** Takes [key] out of its folder and puts it on Home just after the folder. */
    @Synchronized fun takeOutOfFolder(key: String) {
        val folder = folderHolding(key) ?: return
        val list = order.toMutableList()
        takeOut(key, list)
        val at = list.indexOf(folder.key)
        list.add(if (at >= 0) at + 1 else list.size, key)
        dropEmpty(list)
        order = list
        save()
    }

    /** Moves [key] onto the slot of [target] inside the folder that holds them both. */
    @Synchronized fun moveInFolder(key: String, target: String): Boolean {
        if (key == target) return false
        val folder = folderHolding(key)?.takeIf { target in it.apps && target !in hidden && key !in hidden } ?: return false
        val list = folder.apps.toMutableList()
        val from = list.indexOf(key)
        val to = list.indexOf(target)
        list.removeAt(from)
        list.add(list.indexOf(target).let { if (from < to) it + 1 else it }, key)
        folders = folders + (folder.id to folder.copy(apps = list))
        save()
        return true
    }

    @Synchronized fun renameFolder(id: String, name: String) {
        val folder = folders[id] ?: return
        val trimmed = name.trim().take(FOLDER_NAME_MAX)
        if (trimmed.isEmpty() || trimmed == folder.name) return
        folders = folders + (id to folder.copy(name = trimmed))
        save()
    }

    /** Ungroups folder [id]: its apps take its place on Home, in the folder's order. */
    @Synchronized fun ungroup(id: String) {
        val folder = folders[id] ?: return
        val list = order.toMutableList()
        val at = list.indexOf(folder.key)
        list.remove(folder.key)
        list.addAll(if (at >= 0) at else list.size, folder.apps.filter { it !in list })
        folders = folders - id
        order = list
        save()
    }

    private fun folderOf(key: String): Folder? =
        if (key.startsWith(FOLDER_KEY_PREFIX)) folders[key.removePrefix(FOLDER_KEY_PREFIX)] else null

    /** Removes [key] from Home's [list] and from whatever folder holds it. */
    private fun takeOut(key: String, list: MutableList<String>) {
        list.remove(key)
        folders = folders.mapValues { (_, f) -> if (key in f.apps) f.copy(apps = f.apps - key) else f }
    }

    /** A folder whose last app left goes away, tile and all. */
    private fun dropEmpty(list: MutableList<String>) {
        val empty = folders.values.filter { it.apps.isEmpty() }
        empty.forEach { list.remove(it.key) }
        folders = folders - empty.map { it.id }.toSet()
    }

    /** Rebind a port tile in place, even inside a folder. Remove a remembered stale slot first. */
    @Synchronized fun replaceSource(old: String, new: String): Boolean {
        if (old == new || !old.startsWith(SOURCE_KEY_PREFIX) || !new.startsWith(SOURCE_KEY_PREFIX)) return false
        if (old !in order && folderHolding(old) == null) return false
        val list = order.toMutableList()
        takeOut(new, list)
        dropEmpty(list)
        order = list.map { if (it == old) new else it }
        folders = folders.mapValues { (_, f) ->
            if (old in f.apps) f.copy(apps = f.apps.map { if (it == old) new else it }) else f
        }
        hidden = hidden - old - new
        save()
        return true
    }

    @Synchronized fun hide(key: String) { hidden = hidden + key; save() }
    @Synchronized fun unhide(key: String) { hidden = hidden - key; save() }

    /**
     * Moves [key] onto the slot of [target] among the visible tiles, shifting the ones in between,
     * the way tvOS reflows its grid while an app is being moved.
     */
    @Synchronized fun move(key: String, target: String): Boolean {
        if (key == target || key in hidden || target in hidden) return false
        val list = order.toMutableList()
        val from = list.indexOf(key)
        val to = list.indexOf(target)
        if (from < 0 || to < 0) return false
        list.removeAt(from)
        val insertAt = list.indexOf(target).let { if (from < to) it + 1 else it }
        list.add(insertAt, key)
        order = list
        save()
        return true
    }

    private fun save() {
        if (damaged != null) {
            // Only an explicit edit can reach here after a failed parse. A stale folder key
            // would otherwise invalidate the new backup on the very next scan.
            order = order.filter { !it.startsWith(FOLDER_KEY_PREFIX) || folderOf(it) != null }
        }
        prefs.edit {
            putString("order", order.joinToString(","))
            putStringSet("hidden", hidden)
            damaged?.let { putString("folders_damaged", it) }
            val serialized = JSONArray().apply {
                folders.values.forEach { f ->
                    put(JSONObject().put("id", f.id).put("name", f.name).put("apps", JSONArray(f.apps)))
                }
            }.toString()
            putString("folders", serialized)
            putString("folders_last_valid", serialized)
            putBoolean("initialized", true)
        }
        damaged = null
        revision++
        if (!notificationPosted && observers.isNotEmpty()) {
            notificationPosted = true
            main.post {
                val pending = synchronized(this) {
                    notificationPosted = false
                    observers.toList()
                }
                pending.forEach { it() }
            }
        }
    }

    private fun restoreFolders(): Map<String, Folder> {
        val raw = prefs.getString("folders", null)
        if (raw == null && order.none { it.startsWith(FOLDER_KEY_PREFIX) }) return emptyMap()
        val parsed = parseFolders(raw)
        val ids = order.filter { it.startsWith(FOLDER_KEY_PREFIX) }
            .mapTo(HashSet()) { it.removePrefix(FOLDER_KEY_PREFIX) }
        if (parsed.second && parsed.first.keys == ids) return parsed.first
        damaged = raw.orEmpty()
        val backup = parseFolders(prefs.getString("folders_last_valid", null))
        if (backup.second && backup.first.keys == ids) return backup.first
        // Do not leave apps trapped in a folder absent from the persisted order.
        return parsed.first.filterKeys { it in ids }
    }

    private fun parseFolders(raw: String?): Pair<Map<String, Folder>, Boolean> {
        val result = LinkedHashMap<String, Folder>()
        val array = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return result to false
        val assigned = HashSet<String>()
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            val id = row.opt("id") as? String ?: continue
            val name = row.opt("name") as? String ?: continue
            val members = row.optJSONArray("apps") ?: continue
            if (id.isBlank() || id in result || members.length() == 0) continue
            val apps = LinkedHashSet<String>()
            for (j in 0 until members.length()) {
                val key = members.opt(j) as? String ?: continue
                if (key.isNotBlank() && !key.startsWith(FOLDER_KEY_PREFIX) && key !in assigned) apps.add(key)
            }
            if (apps.size != members.length()) continue
            assigned.addAll(apps)
            result[id] = Folder(id, name, apps.toList())
        }
        return result to (array.length() == result.size)
    }
}

/** First-run arrangement: streaming apps first, the TV's own utilities last. */
private object Defaults {
    private val preferred = listOf(
        "com.ktcp.video",                  // 云视听极光
        "com.gitvdemo.video",              // 银河奇异果
        "com.cibn.tv",                     // CIBN 酷喵
        "com.hunantv.license",             // 芒果 TV
        "com.xiaodianshi.tv.yst",          // 云视听小电视
        "com.netflix.ninja",
        "com.google.android.youtube.tv",
        "com.apple.atve.androidtv.appletv",
        "com.disney.disneyplus",
        "com.amazon.amazonvideo.livingroom",
        "com.hbo.hbonow",
        "com.spotify.tv.android",
        "com.mitv.mivideoplayer",
        "com.quark.yun.tv",
    )

    private val utilities = listOf(
        "com.xiaomi.mitv.settings",
        "com.android.tv.settings",
        "com.xiaomi.mitv.tvmanager",
        "com.mitv.tvhome",
        "com.google.android.tvlauncher",
        "com.google.android.apps.tv.launcherx",
    )

    val comparator = compareBy<AppEntry>(
        { preferred.indexOf(it.key).let { i -> if (i < 0) Int.MAX_VALUE else i } },
        { if (it.key in utilities || it.key.startsWith("com.android.")) 1 else 0 },
        { utilities.indexOf(it.key) },
        { it.label.lowercase() },
    )

    @Synchronized fun hidden(installed: Set<String>): Set<String> = buildSet {
        // Xiaomi's own settings app covers everything AOSP settings does, and more.
        if ("com.xiaomi.mitv.settings" in installed) add("com.android.tv.settings")
    }
}
