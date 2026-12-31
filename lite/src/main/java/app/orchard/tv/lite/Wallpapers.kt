package app.orchard.tv.lite

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

enum class WallpaperKind { Daily, Builtin, Photo, Online }

class Wallpaper(val id: String, val kind: WallpaperKind, val title: String, val caption: String? = null)

/** The full app's screensaver kinds that Lite has (no system screensaver: Lite is no DreamService). */
enum class ScreensaverMode(val key: String) {
    Photos("photos"), OnlinePictures("bing_online"), FlipClock("flip_clock"), Videos("videos"), DesktopResume("desktop_resume");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: FlipClock
    }
}

/**
 * What is behind Home, as the full app's wallpaper/Wallpapers.kt with its ids, so the phone page
 * works the same: Bing's photo of the day ("daily:latest" follows the newest; the last eight are
 * kept), native landscapes, the owner's photos from the phone
 * ("photo:<id>"; "photos:rotate" shows a different one each day). Lite has no moving wallpapers.
 *
 * Home's backdrop is baked once per picture at the screen's size, shaded, kept on disk; its frosted
 * copy makes the glass. Main thread for state; [load] and the fetches run on a background thread.
 */
object Wallpapers {
    private const val TAG = "AerialLite"
    const val AUTO = Landscapes.FOLLOW
    const val LATEST_DAILY = "daily:latest"
    const val ROTATE_PHOTOS = "photos:rotate"
    private const val ONLINE = "online:bing"
    const val VIDEOS = "videos:mine"
    private const val FOLLOW = "follow"

    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var dailyDir: File
    private lateinit var photoDir: File
    private val onlineRequests = OnlineWallpaperRequests()
    private var selectionGeneration = 0L
    @Volatile private var pictureVersion = 0L

    @Volatile var selectedId = LATEST_DAILY; private set
    @Volatile var items: List<Wallpaper> = emptyList(); private set
    /** Null: the screensaver follows the wallpaper. */
    private var chosenScreensaver: ScreensaverMode? = null

    val screensaverFollows: Boolean get() = chosenScreensaver == null

    /** Without an explicit choice Lite starts with the flip clock. */
    val screensaver: ScreensaverMode get() = chosenScreensaver ?: ScreensaverMode.FlipClock

    var blurStill = false; private set
    fun chooseStillBlur(on: Boolean) {
        blurStill = on
        prefs.edit().putBoolean("blur_still", on).apply()
    }
    fun isPhotoBackground(id: String) = id.startsWith("daily:") || id.startsWith("photo:") ||
        id == ROTATE_PHOTOS || id == ONLINE

    fun init(context: Context, deferCatalog: Boolean = false) {
        if (::app.isInitialized) return
        app = context.applicationContext
        ready = false
        items = emptyList()
        FirstInstallDefaults.seed(context.applicationContext, lite = true)
        prefs = app.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
        blurStill = prefs.getBoolean("blur_still", false)
        dailyDir = File(app.filesDir, "daily").apply { mkdirs() }
        photoDir = File(app.filesDir, "photos").apply { mkdirs() }
        Landscapes.bindInstalled(app.filesDir, prefs.getStringSet(Landscapes.INDEX, emptySet()).orEmpty())
        selectedId = prefs.getString("selected", LATEST_DAILY) ?: LATEST_DAILY
        // The 5.4 holiday scene was seasonal. Keep unrelated and temporarily missing ids intact.
        if (selectedId == "land:train2027") select(Landscapes.SEA)
        if (selectedId == FamilyAlbum.ID && !FamilyAlbum.exists(app)) select(MagicAppView.STILL)
        if (selectedId.startsWith("land:official:") && !Landscapes.installed(selectedId)) selectedId = Landscapes.SEA
        val savedSaver = prefs.getString("screensaver", null)
        chosenScreensaver = savedSaver?.takeUnless { it == FOLLOW }?.let(ScreensaverMode::of)
        if (savedSaver == "clock" || savedSaver == "aerial") {
            prefs.edit().putString("screensaver", ScreensaverMode.FlipClock.key).apply()
        }
        if (!deferCatalog) rebuildList()
    }

    internal fun familyLayout() = with(LiteSettings) {
        FamilyAlbum.layout(app, clockPosition, homeColumns, iconShape, homeDockSize, oneRowHome,
            homePlate, showAllNames, peekNextRow, largeClock, largeAppTitle || !showAllNames, showWeather, clockSizeMode)
    }

    internal fun familyChanged() {
        synchronized(thumbs) { pictureVersion++; thumbs.remove(FamilyAlbum.ID) }
    }

    fun select(id: String) {
        if (id.startsWith("grad:") || id.startsWith("land:") && !Landscapes.matches(id)) return
        if (id == "aerial:live" || id.startsWith("aerial:clip:") || id == VIDEOS || id.startsWith("video:") || id == MagicAppView.MOTION) return
        selectionGeneration++
        selectedId = id
        prefs.edit().putString("selected", id).apply {
            if (id == LATEST_DAILY) { remove("daily_override"); remove("daily_anchor") }
        }.apply()
    }

    /** Manual next on the desktop. Group selections stay groups so their next scheduled turn still occurs. */
    fun shuffle(): Boolean {
        Landscapes.next(selectedId, lite = true)?.let { select(it); return true }
        val pool = items
        val current = resolve()?.id ?: Landscapes.SEA
        if (selectedId == ROTATE_PHOTOS) {
            val photos = pool.filter { it.kind == WallpaperKind.Photo }
            if (photos.size < 2) return false
            val offset = prefs.getInt("photo_shuffle_offset", 0)
            val next = (offset.toLong() + kotlin.random.Random.nextInt(1, photos.size)) % photos.size
            prefs.edit().putInt("photo_shuffle_offset", next.toInt()).apply()
            selectionGeneration++
            return true
        }
        val kind = if (selectedId == LATEST_DAILY) WallpaperKind.Daily else resolve()?.kind
        val alternatives = pool.filter { it.id != current }
        val next = alternatives.filter { it.kind == kind }.randomOrNull()
            ?: alternatives.firstOrNull { Landscapes.matches(it.id) } ?: return false
        if (selectedId == LATEST_DAILY) {
            val latest = pool.firstOrNull { it.kind == WallpaperKind.Daily }
            prefs.edit().putString("daily_anchor", latest?.id.orEmpty()).putString("daily_override", next.id).apply()
            selectionGeneration++
        } else select(next.id)
        return true
    }

    fun chooseScreensaver(mode: ScreensaverMode) {
        chosenScreensaver = mode
        prefs.edit().putString("screensaver", mode.key).apply()
    }

    /** The concrete wallpaper the selection points at today. */
    fun resolve(id: String = selectedId): Wallpaper? = when (id) {
        FamilyAlbum.ID -> if (FamilyAlbum.exists(app)) Wallpaper(id, WallpaperKind.Photo, app.getString(R.string.family_wall)) else null
        AUTO -> Wallpaper(id, WallpaperKind.Builtin, app.getString(R.string.wallpaper_follow_app))
        MagicAppView.STILL -> Wallpaper(id, WallpaperKind.Builtin, app.getString(R.string.magic_app_effect))
        LATEST_DAILY -> items.firstOrNull { it.kind == WallpaperKind.Daily }.let { latest ->
            val pick = prefs.getString("daily_override", null)
            if (pick != null && prefs.getString("daily_anchor", null) == latest?.id.orEmpty())
                items.firstOrNull { it.id == pick } ?: latest else latest
        }
        ROTATE_PHOTOS -> items.filter { it.kind == WallpaperKind.Photo }.sortedBy { it.id }.let { photos ->
            if (photos.isEmpty()) resolve(LATEST_DAILY) else photos[((photoSlot() + prefs.getInt("photo_shuffle_offset", 0)) % photos.size).toInt()]
        }
        else -> items.firstOrNull { it.id == id }
    }

    /** Which turn "My Photos, in turn" is on: the local day, or the count of the chosen minutes (#1314). */
    private fun photoSlot(): Long {
        if (LiteSettings.photoMinutes == -1) return 0L
        val now = System.currentTimeMillis()
        return (now + TimeZone.getDefault().getOffset(now)) / 60_000L / LiteSettings.photoMinutes.coerceAtLeast(1)
    }

    /** The turn the backdrop was last baked for, as [photoSlot]. */
    private var bakedSlot = Long.MIN_VALUE

    /** Whether "My Photos, in turn" is due for its next photo; notes the turn as baked when so. */
    fun rotationDue(): Boolean {
        if (selectedId != ROTATE_PHOTOS) return false
        val slot = photoSlot()
        if (slot == bakedSlot) return false
        bakedSlot = slot
        return true
    }

    fun chooseLocalPhotoRotation(minutes: Int) {
        val current = resolve()
        if (minutes == 0) {
            if (selectedId == ROTATE_PHOTOS) select(current?.id ?: LATEST_DAILY)
            return
        }
        val photos = items.filter { it.kind == WallpaperKind.Photo }.sortedBy { it.id }
        if (photos.isEmpty()) return
        LiteSettings.choosePhotoMinutes(minutes)
        val index = photos.indexOfFirst { it.id == current?.id }.coerceAtLeast(0)
        val relative = ((index - photoSlot()) % photos.size).toInt()
        prefs.edit().putInt("photo_shuffle_offset", (relative + photos.size) % photos.size).apply()
        select(ROTATE_PHOTOS)
    }

    fun rotateLocalPhotosOnReturn(): Boolean {
        if (selectedId != ROTATE_PHOTOS || LiteSettings.photoMinutes != -1) return false
        val count = items.count { it.kind == WallpaperKind.Photo }
        if (count < 2) return false
        prefs.edit().putInt("photo_shuffle_offset", (prefs.getInt("photo_shuffle_offset", 0) + 1) % count).apply()
        selectionGeneration++
        return true
    }

    /** The key the baked backdrop is kept under: the picture, and its file's age. */
    private fun bakeKey(wp: Wallpaper?): String {
        if (wp?.id == FamilyAlbum.ID) return FamilyAlbum.ID + "@" + FamilyAlbum.cacheToken(app) + "@" + familyLayout().key
        if (wp == null) return "fallback-native:${scene(Landscapes.SEA)}"
        val revision = if (wp.id == ONLINE) "@${prefs.getLong("online_revision", 0)}" else ""
        // The fire ID survives the redesign. Never reuse a previous release's flattened campsite.
        if (wp.id == Landscapes.FIRE) return "camp3@" + contentRevision(wp.id)
        if (Landscapes.matches(wp.id)) return "native2:" + wp.id + "@" + contentRevision(wp.id)
        return wp.id + "@" + (fileFor(wp)?.lastModified() ?: 0) + revision
    }

    // Only workers scan the disk. Publish a complete immutable list, preserving a concurrent
    // online selection without holding the publication lock during directory or bitmap I/O.
    private val scanLock = Any()
    private val catalogLock = Any()
    @Volatile private var ready = false
    @Volatile private var photosReadable = false

    fun ensureCatalog() = synchronized(scanLock) {
        if (!ready) rebuildList()
    }

    private fun onlineCard() = Wallpaper(ONLINE, WallpaperKind.Online, app.getString(R.string.lite_bing_title))

    fun rebuildList() = synchronized(scanLock) {
        val daily = readDailyIndex().map { Wallpaper("daily:${it.first}", WallpaperKind.Daily, it.second, it.third) }
        val builtins = Landscapes.scenes.map { Wallpaper(it, WallpaperKind.Builtin, Landscapes.installedTitle(it) ?: app.getString(Landscapes.title(it))) }
        val files = photoDir.listFiles { f -> f.isFile && f.name.endsWith(".jpg") }
        val photos = files?.asList()
            ?.sortedByDescending { it.lastModified() }
            ?.map { Wallpaper("photo:${it.name.removeSuffix(".jpg")}", WallpaperKind.Photo, app.getString(R.string.catalog_my_photo)) } ?: items.filter { it.kind == WallpaperKind.Photo }
        val online = onlineFile().isFile
        val catalog = daily + builtins + photos
        synchronized(catalogLock) {
            items = if (online || items.any { it.id == ONLINE }) catalog + onlineCard() else catalog
            photosReadable = files != null
            ready = true
        }
    }

    private fun fileFor(w: Wallpaper): File? = when (w.kind) {
        WallpaperKind.Daily -> File(dailyDir, w.id.removePrefix("daily:") + ".jpg")
        WallpaperKind.Online -> onlineFile()
        WallpaperKind.Photo -> if (w.id == FamilyAlbum.ID) FamilyAlbum.file(app, familyLayout()) else File(photoDir, w.id.removePrefix("photo:") + ".jpg")
        else -> null
    }

    /** The full picture at [w]×[h], unshaded. Off the main thread. */
    fun picture(wp: Wallpaper, w: Int, h: Int, whole: Boolean = false): Bitmap? = when (wp.kind) {
        WallpaperKind.Builtin -> if (Landscapes.matches(wp.id)) landscape(wp.id, w, h) else null
        else -> fileFor(wp)?.takeIf { it.exists() }?.let { Images.decodeCover(it, w, h, whole = whole && wp.kind == WallpaperKind.Photo) }
    }

    private fun onlineFile() = File(app.filesDir, "bing-current.jpg")

    /** Bounded decode; the preview and the wallpaper share a single staged image. */
    fun onlinePicture(bytes: ByteArray): Bitmap? = sampledPicture {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it)
    }

    fun onlinePicture(file: File): Bitmap? = sampledPicture { BitmapFactory.decodeFile(file.path, it) }

    private inline fun sampledPicture(decode: (BitmapFactory.Options) -> Bitmap?): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        decode(options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        val size = maxOf(options.outWidth, options.outHeight)
        var sample = 1
        while (size / sample > 1920) sample *= 2
        return decode(BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        })
    }

    internal fun beginOnlineRequest() = onlineRequests.begin(selectedId, selectionGeneration)!!
    internal fun finishOnlineRequest(request: OnlineWallpaperRequests.Ticket) = onlineRequests.finish(request)
    internal fun contentRevision(id: String = selectedId): Long =
        if (Landscapes.matches(id)) (scene(id)*4 + position()).toLong()
        else if (id == ONLINE) prefs.getLong("online_revision", 0) else 0

    /** Encode off the UI thread, keeping the currently valid file untouched until commit. */
    internal fun prepareOnline(bitmap: Bitmap): File {
        // One replaceable private cache; never add online imagery to the upload library.
        val target = onlineFile()
        val temp = File.createTempFile("bing-", ".part", target.parentFile)
        try {
            check(!Thread.currentThread().isInterrupted)
            check(FileOutputStream(temp).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) })
            check(!Thread.currentThread().isInterrupted)
            return temp
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
    }

    /** Main-thread validation and publication cannot interleave with another selection. */
    internal fun commitOnline(temp: File, request: OnlineWallpaperRequests.Ticket): String? {
        if (!onlineRequests.accepts(request, selectedId, selectionGeneration)) return null
        if (!temp.renameTo(onlineFile())) return null
        pictureVersion++
        synchronized(thumbs) { thumbs.remove(ONLINE) }
        prefs.edit().remove("baked").putLong("online_revision", prefs.getLong("online_revision", 0) + 1).apply()
        synchronized(catalogLock) {
            if (items.none { it.id == ONLINE }) items = items + onlineCard()
        }
        select(ONLINE)
        return ONLINE
    }

    private val thumbs = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?) = size > 12
    }

    /** Groups keep their selection ID while their visible photo changes. */
    internal fun previewKey(id: String): String {
        if (SceneCards.supports(id)) return "cover:$id"
        val picture = resolve(id)?.id ?: return id
        return if (picture == ONLINE || Landscapes.matches(picture)) "${picture}@${contentRevision(picture)}" else picture
    }

    fun trimMemory() { SceneCards.trim(); synchronized(thumbs) { thumbs.clear() } }

    private fun position() = if (Kids.elderHome) 2 else LiteSettings.clockPosition

    internal fun sky(id: String): MagicSky? {
        val enabled = LiteSettings.builtinWeather && Landscapes.weatherEligible(id)
        val report = Weather.now ?: return null
        return if (enabled) MagicSky.fromKind(report.kind.name,report.day) else null
    }

    fun scene(id: String): Int = Landscapes.variant(id,
        if (id == Landscapes.SEA && LiteSettings.builtinWeather) Weather.now?.kind?.name else null)

    private fun landscape(id: String, w: Int, h: Int): Bitmap {
        val variant = scene(id)
        val position = position()
        val image = Landscapes.installedImage(id)?.let { Images.decodeCover(it, w, h) }
            ?: Landscapes.still(app, variant, w, h, position)
            ?: StoryView.preview(app, variant, w, h, position)
            ?: Landscapes.picture(variant, w, h, position)
        return image
    }

    /** A tint only. The low-resolution sample is private to the worker. */
    fun followTint(tile: Bitmap?): android.graphics.drawable.GradientDrawable {
        val color = if (tile == null || tile.isRecycled) 0xff427dcd.toInt() else {
            val sample = Bitmap.createScaledBitmap(tile, 28, 18, true)
            try { MagicAppView.accent(sample) } finally { if (sample !== tile) sample.recycle() }
        }
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color, hsv)
        hsv[1] = hsv[1].coerceIn(.48f, .86f)
        fun stop(v: Float): Int { hsv[2] = v; return android.graphics.Color.HSVToColor(hsv) }
        return android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TR_BL,
            intArrayOf(stop(.63f), stop(.31f), stop(.09f))).apply { setDither(true) }
    }

    fun thumbnail(id: String): Bitmap? {
        if (SceneCards.supports(id)) return SceneCards.image(app,id)
        val revision = pictureVersion
        val wp = resolve(id) ?: return null
        val key = if (Landscapes.matches(wp.id)) previewKey(wp.id) else wp.id
        synchronized(thumbs) { thumbs[key] }?.let { return it }
        val b = picture(wp, 384, 216) ?: return null
        synchronized(thumbs) { if (revision == pictureVersion) thumbs[key] = b }
        return b
    }

    /** Use the existing online wallpaper cache, independently from the local photo selection. */
    fun onlineSaverPictures(): List<Wallpaper> {
        val shuffled = items.filter { it.kind == WallpaperKind.Daily || it.kind == WallpaperKind.Online }
            .ifEmpty { items.filter { it.kind == WallpaperKind.Builtin } }
            .shuffled()
        val last = prefs.getString("last_online_saver_picture", null)
        val first = shuffled.firstOrNull { it.id != last } ?: shuffled.firstOrNull() ?: return emptyList()
        prefs.edit().putString("last_online_saver_picture", first.id).apply()
        return listOf(first) + shuffled.filter { it.id != first.id }
    }

    /** The photo screensaver's pictures: the owner's photos when there are any, else the daily ones, else the built-ins (issue #27). */
    fun saverPictures(): List<Wallpaper> {
        val photos = items.filter { it.kind == WallpaperKind.Photo }.ifEmpty { items.filter { it.kind == WallpaperKind.Daily } }
        return LocalSaverSelection.filter(app, false, photos.ifEmpty { items.filter { it.kind == WallpaperKind.Builtin } }) { it.id }.shuffled()
    }

    // ---- the backdrop ----

    /** Home's backdrop, shaded and baked at the screen's size, and the same picture frosted (before the shading) for the glass. */
    class Backdrop(val key: String, val home: Bitmap, val frost: Bitmap)

    private fun homeFile() = File(app.filesDir, "backdrop.png")
    private fun frostFile() = File(app.filesDir, "frost.png")

    /** The backdrop of the current choice. Off the main thread. */
    fun load(): Backdrop = requireNotNull(loadIfChanged(null))

    fun loadIfChanged(displayedKey: String?): Backdrop? {
        bakedSlot = photoSlot()
        // A second manual switch can arrive mid-bake. Key and pixels must refer to the same picture.
        val wallpaper = resolve()
        val (w, h) = if (wallpaper == null || wallpaper.kind == WallpaperKind.Builtin)
            Landscapes.size(Ui.screenW, Ui.screenH) else wallpaperBitmapSize(app, Ui.screenW, Ui.screenH, static = true)
        val key = bakeKey(wallpaper) + "@${w}x$h"
        if (key == displayedKey) return null
        return retryWallpaperAllocation(w, h, { width, height ->
            Log.w(TAG, "wallpaper memory pressure; retrying at ${width}x$height")
        }) { width, height ->
            loadBackdrop(wallpaper, key, width, height, cache = wallpaper?.id != FamilyAlbum.ID && width == w && height == h)
        }
    }

    private fun loadBackdrop(wallpaper: Wallpaper?, key: String, w: Int, h: Int, cache: Boolean): Backdrop {
        val f = homeFile()
        val ff = frostFile()
        if (cache && prefs.getString("baked", null) == key && f.exists() && ff.exists()) {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.RGB_565
                @Suppress("DEPRECATION")
                inDither = true
            }
            val home = BitmapFactory.decodeFile(f.path, opts)
            if (home != null) {
                var frost: Bitmap? = null
                try {
                    val glass = BitmapFactory.decodeFile(ff.path)
                    frost = glass
                    if (glass != null) return Backdrop(key, home, glass)
                } finally {
                    if (frost == null) home.recycle()
                }
            }
        }
        val full = wallpaper?.let { picture(it, w, h) }
            ?: Landscapes.picture(scene(Landscapes.SEA), w, h)
        var frost: Bitmap? = null
        var home: Bitmap? = null
        try {
            val glass = Images.frost(full)
            frost = glass
            Images.shadeForHome(full)
            val display = full.copy(Bitmap.Config.RGB_565, false) ?: throw OutOfMemoryError("wallpaper display bitmap")
            home = display
            if (cache) runCatching {
                val tmp = File(f.path + ".part")
                val ftmp = File(ff.path + ".part")
                try {
                    check(FileOutputStream(tmp).use { full.compress(Bitmap.CompressFormat.PNG, 100, it) })
                    check(FileOutputStream(ftmp).use { glass.compress(Bitmap.CompressFormat.PNG, 100, it) })
                    prefs.edit().remove("baked").apply()
                    if (tmp.renameTo(f) && ftmp.renameTo(ff)) prefs.edit().putString("baked", key).apply()
                } finally {
                    tmp.delete()
                    ftmp.delete()
                }
            }.onFailure { Log.w(TAG, "could not keep the baked backdrop", it) }
            return Backdrop(key, display, glass)
        } finally {
            full.recycle()
            if (home == null) frost?.recycle()
        }
    }

    // ---- daily photos ----

    private fun readDailyIndex(): List<Triple<String, String, String>> = runCatching {
        val arr = JSONArray(File(dailyDir, "index.json").readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Triple(o.getString("date"), o.getString("title"), o.getString("caption"))
        }.filter { File(dailyDir, it.first + ".jpg").exists() }
    }.getOrDefault(emptyList())

    /**
     * Whether the newest photo on hand is still the current one. Bing's `startdate` is not China's
     * day: the photo up from 00:00 on the 20th is dated the 19th, its `fullstartdate` 202611191600
     * being UTC (the full app's issue #1630), so today's never seemed to be there. The next one is
     * due a day after the newest one's start; an index from before has no start and is fetched.
     */
    fun hasTodaysDaily(): Boolean = runCatching {
        val arr = JSONArray(File(dailyDir, "index.json").readText())
        val fmt = SimpleDateFormat("yyyyMMddHHmm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC"); isLenient = false }
        val newest = (0 until arr.length()).mapNotNull { i ->
            arr.getJSONObject(i).optString("start").takeIf { it.length == 12 }?.let { runCatching { fmt.parse(it)?.time }.getOrNull() }
        }.maxOrNull() ?: return@runCatching false
        System.currentTimeMillis() - newest < 24 * 60 * 60 * 1000L
    }.getOrDefault(false)

    /**
     * Fetches the last eight of Bing's photos (cn.bing.com, reachable from China), as the full app:
     * at most every six hours, or every half hour until today's is out. True when something new
     * arrived. Off the main thread. Old Androids do not trust Bing's root; it answers over HTTP too.
     * [newDay]: the date just changed, so the photo on hand is yesterday's whatever it says. A clock
     * set back since the last look (a TV that booted ahead of the time) makes it due as well.
     */
    fun refreshDaily(newDay: Boolean = false): Boolean {
        val now = System.currentTimeMillis()
        val since = now - prefs.getLong("daily_checked", 0)
        if (!newDay && since in 0 until 6 * 60 * 60 * 1000L && (hasTodaysDaily() || since < 30 * 60 * 1000L)) return false
        return runCatching {
            val market = if (Locale.getDefault().language == "zh") "zh-CN" else "en-US"
            val json = JSONObject(bing("/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=$market"))
            val added = DailyImage.updateDaily(dailyDir, json.getJSONArray("images"), market, market,
                Ui.screenW > 1920, { selectedId })
            prefs.edit().putLong("daily_checked", now).apply()
            if (added) synchronized(thumbs) {
                pictureVersion++
                // Lite caches daily thumbnails by concrete date, not the 'latest' alias.
                thumbs.keys.filter { it.startsWith("daily:") }.forEach(thumbs::remove)
            }
            dailyFailed = false
            added
        }.onFailure { dailyFailed = true; Log.w(TAG, "daily photos unavailable", it) }.getOrDefault(false)
    }

    /**
     * Whether the last fetch of Bing's photos failed: tried again as soon as a network comes up,
     * not hours later. Lite in /system, Home at boot before Wi-Fi joined, never had the day's photo
     * until restarted (ZTE W152D, Android 11, issue #1443), as the full app before #129.
     */
    @Volatile var dailyFailed = false; private set

    private fun bing(path: String): String = DailyImage.bytes(path, 256 * 1024).toString(Charsets.UTF_8)

    // ---- photos from the phone ----

    /** Stores an uploaded picture, at most 2560 wide, and returns its id. Off the main thread. */
    fun addPhoto(input: InputStream): String? {
        val tmp = File.createTempFile("upload", ".bin", app.cacheDir)
        return try {
            FileOutputStream(tmp).use { input.copyTo(it) }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tmp.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            // Bound both dimensions for low-memory devices; EXIF rotation keeps the longest side.
            val orientation = Images.exifOrientation(tmp)
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            var sample = 1
            while (longest / sample > 2560) sample *= 2
            val decoded = BitmapFactory.decodeFile(tmp.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
            val bmp = Images.upright(decoded, orientation)
            val name = try {
                PhotoImport.store(photoDir) { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            } finally {
                bmp.recycle()
            } ?: return null
            synchronized(thumbs) { thumbs.remove(ROTATE_PHOTOS) }
            "photo:$name"
        } finally {
            tmp.delete()
        }
    }

    /** Only a listed photo: the id comes from the phone page (the full app's #57). */
    fun deletePhoto(id: String): Boolean = synchronized(scanLock) {
        val photo = items.firstOrNull { it.id == id && it.kind == WallpaperKind.Photo && id.startsWith("photo:") }
            ?: return false
        val file = fileFor(photo) ?: return false
        if (!runCatching { file.isFile && file.delete() }.getOrDefault(false)) return false
        synchronized(thumbs) { pictureVersion++; thumbs.remove(id); thumbs.remove(ROTATE_PHOTOS) }
        synchronized(catalogLock) { items = items.filterNot { it.id == id } }
        true
    }

    /** Apply after a successful unlink, on main. An unrelated newer selection wins. */
    fun reconcilePhotos(deleted: String? = null) {
        if (ready && (selectedId == deleted ||
                photosReadable && selectedId == ROTATE_PHOTOS && items.none { it.kind == WallpaperKind.Photo })) select(LATEST_DAILY)
    }
}
