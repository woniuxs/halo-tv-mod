package app.orchard.tv.wallpaper

import app.orchard.tv.system.copyLimited
import app.orchard.tv.settings.FirstInstallDefaults
import app.orchard.tv.system.MagicAppView
import app.orchard.tv.system.ResourceBudget
import app.orchard.tv.R
import app.orchard.tv.settings.Restricted
import app.orchard.tv.system.Landscapes
import app.orchard.tv.system.StoryView
import app.orchard.tv.system.SceneCards
import app.orchard.tv.weather.Weather

import android.content.Context
import app.orchard.tv.island.IslandPreferences
import android.os.Build
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.edit
import app.orchard.tv.BuildConfig
import app.orchard.tv.guard.GuardSetup
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.system.DiagLog
import app.orchard.tv.system.DiskCacheBudget
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.util.Locale
import kotlin.math.abs

/** Keep unusually wide or tall uploads bounded while preserving normal wallpaper detail. */
internal fun uploadSampleSize(width: Int, height: Int): Int {
    require(width > 0 && height > 0)
    val longest = maxOf(width, height)
    var sample = 1
    while ((longest.toLong() + sample - 1) / sample > 2560) sample *= 2
    return sample
}

enum class WallpaperKind { Daily, Builtin, Photo, Auto, Live, Video, Source }

/** Only for newly decoded images or private derivatives, never borrowed frames.
 * Cancellation can discard the result during dispatch back to the UI thread. */
internal suspend fun <T : Any> takeWallpaperResult(
    dispatcher: CoroutineDispatcher,
    current: (T) -> Boolean,
    discard: (T) -> Unit,
    load: suspend () -> T?,
): T? {
    var pending: T? = null
    try {
        val result = withContext(dispatcher) { load()?.also { pending = it } } ?: return null
        if (!current(result)) return null
        pending = null
        return result
    } finally {
        pending?.let(discard)
    }
}

internal fun nextLocalPicture(items: List<Wallpaper>, current: String?, kind: WallpaperKind?): Wallpaper? {
    val choices = items.filter { it.id != current && (it.kind == WallpaperKind.Daily ||
        it.kind == WallpaperKind.Photo || it.kind == WallpaperKind.Builtin) }
    return choices.filter { it.kind == kind }.randomOrNull() ?: choices.randomOrNull()
}

data class Wallpaper(
    val id: String,
    val kind: WallpaperKind,
    val title: String,
    /** Where the picture was taken, or who took it; shown in the screensaver. */
    val caption: String? = null,
)

/** System: none of Aerial's; the TV's own screensaver starts as the firmware has it (SystemScreensaver). */
enum class ScreensaverMode(val key: String) {
    Aerial("aerial"), Bing("bing_online"), Photos("photos"), Clock("clock"), FlipClock("flip_clock"), Videos("videos"),
    System("system"), DesktopResume("desktop_resume");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Aerial
    }
}

/**
 * Everything behind the home screen: which wallpaper is chosen, where pictures come from, and what
 * the screensaver shows. Sources:
 *
 * - Built-in: Native scenes rendered on the TV.
 * - Daily: Bing's photo of the day (cn.bing.com, reachable from China without a proxy). The last
 *   eight are kept; "daily:latest" always follows the newest.
 * - Photos: pictures uploaded from a phone through the setup page ([PhoneServer]). "photos:rotate"
 *   shows a different one of them each day (issue #27).
 * - Auto: the previous behaviour, light taken from the focused app's artwork.
 * - Live: Apple's aerial films, moving once Home has sat still a while (ui/home/LiveWallpaper.kt).
 *   Its picture is the frame the film last stopped on, so the glass and the grid match it.
 * - Video: the owner's own films, sent from the phone (ScreensaverVideos), moving the same way
 *   (ui/home/VideoWallpaper.kt), with the frame they stopped on as the picture (issues #410, #583).
 *   "videos:mine" plays all of them in turn; "video:<id>" just that one, on a loop (issue #762).
 * - Source: a TV input's picture behind Home, a set-top box on HDMI (ui/home/SourceWallpaper.kt,
 *   issue #267). Only inputs Android lists can be shown; its picture is a dark built-in one.
 *
 * State is Compose snapshot state, written on the main thread only.
 */
object Wallpapers {
    private const val TAG = "AerialWallpaper"
    const val LATEST_DAILY = "daily:latest"
    private const val DAILY_RETRY_MS = 30 * 60 * 1000L
    /** A video's poster (#1158): sharp enough for its card, small to keep (about 60 KB). */
    private const val POSTER_W = 960
    private const val POSTER_H = 540
    const val BING_ROTATION = "photo:bingrotation"
    const val AUTO = Landscapes.FOLLOW
    fun followsTile(id: String) = id == AUTO || MagicAppView.reactive(id)
    const val ROTATE_PHOTOS = "photos:rotate"
    const val LIVE = "aerial:live"
    const val VIDEOS = "videos:mine"
    const val VIDEO_PREFIX = "video:"
    const val SOURCE_PREFIX = "source:"
    private const val FOLLOW = "follow"
    private const val DEFAULT_FALLBACK = Landscapes.SEA

    /** Let go this close to where the picture was taken: the film did not move on from it. */
    private const val SAME_SPOT_MS = 2_000L

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val io = Mutex()
    // Background Bing history must not queue phone uploads or explicit wallpaper changes
    // behind up to eight network requests.
    private val dailyFetch = Mutex()
    private val bingRequests = OnlineWallpaperRequests()
    private val bakedWrite = Mutex()
    private val backdropBake = Mutex()
    @Volatile private var bakedWriteRequest = 0L
    private var bakedWriteJob: Job? = null
    private val prefs by lazy { app.getSharedPreferences("wallpaper", Context.MODE_PRIVATE) }
    private val dailyDir by lazy { File(app.filesDir, "daily").apply { mkdirs() } }
    private val photoDir by lazy { File(app.filesDir, "photos").apply { mkdirs() } }
    private val onlineBingFile by lazy { File(app.filesDir, "online-bing-current.jpg") }
    private val liveFrame by lazy { File(app.filesDir, "live-frame.jpg") }
    private val videoFrame by lazy { File(app.filesDir, "video-frame.jpg") }

    /** TV inputs that can play behind Home, by TvInputInfo id and name; set as Home lists inputs. */
    private var sources: List<Pair<String, String>> = emptyList()
    private var loadingInitialCatalog = true
    private val bakedDir by lazy { File(app.filesDir, "backdrop").apply { mkdirs() } }
    // Thumbnails are 384x216 ARGB (~324 KiB each). Photos can be uploaded without a limit,
    // so keep only a small working set instead of retaining every picker thumbnail for the
    // lifetime of the launcher. Evicted bitmaps are not recycled: Compose may still draw one.
    private val thumbs = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    var items by mutableStateOf<List<Wallpaper>>(emptyList()); private set
    // Keep the source catalogue in ID order. Do not re-sort on every focus change or phone poll.
    internal val orderedItems by derivedStateOf { LocalVideoOrder.cards(items, OnlineRotation.localVideoOrder) }
    var selectedId by mutableStateOf(LATEST_DAILY); private set
    var videoEnabled by mutableStateOf(false); private set
    private const val PREVIOUS_STILL = "desktop_before_video_hd"
    fun selectable(id: String) = (!moves(id) || videoEnabled) &&
        !id.startsWith("aerial:clip:") && (!id.startsWith("land:") || Landscapes.matches(id))

    var playlistTurn by mutableIntStateOf(0); private set
    /** Null keeps the original rotating aerial selection. */
    var selectedAerialId by mutableStateOf<String?>(null); private set
    // Changes even if the user returns to the same wallpaper while a frame is being decoded.
    @Volatile private var selectionGeneration = 0L
    private var frameSaveJob: Job? = null
    /** The screensaver the owner chose; null while it follows the wallpaper ([screensaver]). */
    private var chosenScreensaver by mutableStateOf<ScreensaverMode?>(ScreensaverMode.Aerial)

    /**
     * The screensaver in effect. Until one is chosen it follows the wallpaper: aerial films with the
     * aerial wallpaper (and in "Follow App", which has no picture), photos with a picture, starting
     * from that picture.
     */
    val screensaver: ScreensaverMode
        get() = chosenScreensaver ?: when {
            isVideo(selectedId) -> ScreensaverMode.Videos
            selectedId == LIVE || followsTile(selectedId) || isSource(selectedId) -> ScreensaverMode.Aerial
            else -> ScreensaverMode.Photos
        }

    /** A wallpaper that moves behind Home (aerial films, the owner's videos), with a frame as its picture. */
    fun moves(id: String = selectedId) = id == LIVE || isVideo(id)

    /** The owner's videos, all in turn or one of them. */
    fun isVideo(id: String = selectedId) = id == VIDEOS || id.startsWith(VIDEO_PREFIX)

    private val playlistSeed = kotlin.random.Random.nextLong()

    /** The films [id] plays behind Home: all the owner's videos, or the one chosen. Call off the main thread. */
    fun videoFilms(id: String = selectedId): List<ScreensaverVideo> {
        if (id.startsWith(VIDEO_PREFIX)) return listOfNotNull(ScreensaverVideos.find(app, id.removePrefix(VIDEO_PREFIX)))
        return LocalVideoOrder.playlist(ScreensaverVideos.all(app), OnlineRotation.localVideoOrder,
            playlistSeed + playlistTurn, prefs.getString("playlist_start", null))
    }

    internal fun refreshLocalVideoOrder() {
        if (selectedId == VIDEOS) playlistTurn++
    }

    /** Whether the frame the videos last stopped on is one of [id]'s films. */
    private fun videoFrameIsOf(id: String): Boolean {
        if (!videoFrame.exists()) return false
        val film = prefs.getString("video_film", null) ?: return false
        return !id.startsWith(VIDEO_PREFIX) || film == id.removePrefix(VIDEO_PREFIX)
    }

    fun isSource(id: String = selectedId) = id.startsWith(SOURCE_PREFIX)

    /** The TV input whose picture is the wallpaper, or null. */
    val sourceInput: String? get() = selectedId.takeIf(::isSource)?.removePrefix(SOURCE_PREFIX)

    /** No screensaver chosen: it follows the wallpaper. */
    val screensaverFollows: Boolean get() = chosenScreensaver == null

    /** The home backdrop for the selection, shading baked in; null while loading or in Auto. */
    var backdrop by mutableStateOf<ImageBitmap?>(null); private set

    /**
     * The same picture frosted: blurred small. The glass under the top row, the grid and the
     * panels sample it.
     */
    var frosted by mutableStateOf<ImageBitmap?>(null); private set

    /**
     * Whether the moving wallpaper's frames cannot be had for its glass on this TV: PixelCopy reads
     * the film too slowly to use and its file is not read (TCL MT5879), or the file's frames stuck
     * since the TV started (LiveWallpaper). Then the top row's plate is the smoke alone over the
     * film and panels are one solid colour, rather than the frosted frame of minutes before.
     */
    var filmGlassless by mutableStateOf(false)


    /** Changes when the contents behind a stable wallpaper ID change, including online photos. */
    var pictureVersion by mutableIntStateOf(0); private set
    @Volatile private var aerialPreview: Pair<String, Bitmap>? = null

    /** Reuse a frame already sampled for glass; never start another decoder for a card. */
    fun noteAerialPreview(film: String, frame: Bitmap) {
        if (aerialPreview?.first == film) return
        aerialPreview = film to frame
        synchronized(thumbs) { thumbs.remove(LIVE) }
        pictureVersion++
    }

    private var backdropJob: Job? = null
    private var started = false

    /**
     * The UI's size in pixels. Pictures are decoded to it: 1080p on most TVs, 4K where the UI is.
     * Portrait where the window is: a monitor stood on end, its box turned to portrait, gives Aerial
     * a 1080×1920 window though it asks for landscape, and a 16:9 picture drawn into it was
     * stretched to three times its height (HK1RBOX-X50, Android 14, #1416 #1255).
     */
    var screenW = 1920; private set
    var screenH = 1080; private set

    var blurStill by mutableStateOf(false); private set
    fun chooseStillBlur(on: Boolean) {
        blurStill = on
        prefs.edit().putBoolean("blur_still", on).apply()
    }
    fun isPhotoBackground(id: String) = id.startsWith("daily:") || id.startsWith("photo:") ||
        id == ROTATE_PHOTOS

    fun init(context: Context) {
        if (started) return
        started = true
        ResourceBudget.init(context)
        thumbs.resize(ResourceBudget.current.thumbsMb * 1024 * 1024)
        app = context.applicationContext
        FirstInstallDefaults.seed(context.applicationContext, lite = false)
        selectedAerialId = prefs.getString("selected_aerial_id", null)
        measure(context).let { (w, h) -> screenW = w; screenH = h }
        selectedId = (prefs.getString("selected", LATEST_DAILY) ?: LATEST_DAILY)
            .let { if (it in setOf("mac:alpine", "mac:coast", "mac:forest")) AUTO else it }
        Landscapes.bindInstalled(app.filesDir, prefs.getStringSet(Landscapes.INDEX, emptySet()).orEmpty())
        videoEnabled = prefs.getBoolean(FirstInstallDefaults.VIDEO_ACCESS, false)
        // Transitional test builds used an aerial ID in the selection itself.
        if (selectedId.startsWith("aerial:clip:") && videoEnabled) {
            selectedAerialId = selectedId.removePrefix("aerial:clip:")
            selectedId = LIVE
            prefs.edit { putString("selected_aerial_id", selectedAerialId); putString("selected", LIVE) }
        }
        if (!selectable(selectedId)) {
            selectedId = if (moves(selectedId)) MagicAppView.MOTION else Landscapes.SEA
            prefs.edit { putString("selected", selectedId) }
        }
        if (prefs.contains("online_video_enabled") || prefs.contains("online_video_confirmed")) {
            prefs.edit { remove("online_video_enabled"); remove("online_video_confirmed"); remove("before_online_video") }
        }
        blurStill = prefs.getBoolean("blur_still", false)
        chosenScreensaver = when (val key = prefs.getString("screensaver", null)) {
            null -> firstScreensaver()
            // "wallpaper" was a fourth kind in test builds of 1.38, for what following now is.
            FOLLOW, "wallpaper" -> null
            "clock", "system" -> ScreensaverMode.FlipClock.also { prefs.edit { putString("screensaver", it.key) } }
            else -> ScreensaverMode.of(key)
        }
        scope.launch {
            val media = withContext(Dispatchers.IO) { readMediaCatalog() }
            // An intervening import or deletion already published a newer catalog.
            if (loadingInitialCatalog) publishCatalog(media)
            val restored = availableSelection(selectedId)
            if (restored != selectedId) {
                setSelection(restored)
            }
            discardMissingVideoFrame()
            rebuildBackdrop()
        }
        OnlineRotation.init(app)
        scope.launch { refreshDaily() }
        scope.launch(Dispatchers.IO) {
            ScreensaverVideos.clearAbandonedImports(app)
            val removed = DiskCacheBudget.clearStaleTemporaryFiles(app.cacheDir)
            if (removed > 0) Log.i(TAG, "reclaimed $removed bytes from interrupted requests")
            // Let Home read its first wallpaper and tiles before indexing an unused video cache.
            delay(2_000L)
            runCatching { AerialStream.trimExisting(app) }
                .onFailure { Log.w(TAG, "could not trim the aerial cache", it) }
        }
        // Installs from before 1.42 have a baked picture but no copy yet.
        scope.launch(Dispatchers.IO) { bakedWrite.withLock { keepForLockedBoot() } }
    }

    private fun measure(context: Context): Pair<Int, Int> {
        val m = context.resources.displayMetrics
        return wallpaperBitmapSize(context, m.widthPixels, m.heightPixels)
    }

    /**
     * Pictures sized for [context]'s window, which is Home's or the screensaver's: [init] may have
     * come from a receiver first, and the box may be turned while Aerial runs. A new size bakes
     * the backdrop again (its key has the size in it).
     */
    fun fitScreen(context: Context) {
        if (!started) return
        val (w, h) = measure(context)
        if (w <= 0 || h <= 0 || (w == screenW && h == screenH)) return
        DiagLog.i("wallpaper size ${screenW}x$screenH -> ${w}x$h")
        screenW = w
        screenH = h
        rebuildBackdrop()
    }

    private fun availableSelection(id: String): String = when {
        !selectable(id) -> MagicAppView.MOTION
        id == FamilyAlbum.ID && !FamilyAlbum.exists(app) -> MagicAppView.STILL
        loadingInitialCatalog -> id
        id.startsWith("photo:") && id != BING_ROTATION ->
            if (resolve(id)?.let(::fileFor)?.let { it.isFile && it.length() > 0 } == true) id else AUTO
        id == ROTATE_PHOTOS -> if (localPhotos().isNotEmpty()) id else AUTO
        isVideo(id) && items.none { it.id == id } -> MagicAppView.MOTION
        else -> id
    }

    /** Only the foreground TV confirmation owns this token. There is no generic enable setting. */
    internal fun enableVideo(notice: VideoConsent, visible: Boolean): Boolean {
        if (AerialSettings.homeAppearanceLocked ||
            !notice.accept(android.os.SystemClock.elapsedRealtime(), visible)) return false
        prefs.edit { putBoolean(FirstInstallDefaults.VIDEO_ACCESS, true) }
        videoEnabled = true
        return true
    }

    internal fun disableVideo() {
        if (AerialSettings.homeAppearanceLocked) return
        videoEnabled = false
        prefs.edit { putBoolean(FirstInstallDefaults.VIDEO_ACCESS, false) }
        if (moves()) {
            val still = prefs.getString(PREVIOUS_STILL, null)?.takeIf {
                selectable(it) && !moves(it) && !isSource(it) && (resolve(it) != null || it == LATEST_DAILY)
            }
            setSelection(still ?: MagicAppView.MOTION)
        }
        OnlineRotation.stopVideoTimers()
    }

    internal fun familyLayout() = with(AerialSettings) {
        FamilyAlbum.layout(app, clockPosition, homeColumns, iconShape, homeDockSize, oneRowHome,
            homePlate, showAllNames, peekNextRow, largeClock, largeAppTitle || !showAllNames, showWeather, clockSizeMode,
            IslandPreferences.shared(app).options.enabled)
    }

    private var requestedFamily = ""
    internal fun refreshFamily(key: String) {
        if (selectedId == FamilyAlbum.ID && key != requestedFamily) rebuildBackdrop()
    }

    internal fun familyChanged() {
        pictureVersion++
        scope.launch(Dispatchers.IO) {
            bakedWrite.withLock {
                val marker = File(bakedDir, "key")
                if (!FamilyAlbum.exists(app) && marker.isFile &&
                    marker.readText().startsWith(FamilyAlbum.ID + "|")) {
                    marker.delete()
                    File(bakedDir, "home.jpg").delete()
                    File(bakedDir, "frost.png").delete()
                }
            }
        }
    }

    fun select(id: String) {
        if (!selectable(id)) return
        if (id == LATEST_DAILY && prefs.contains("daily_shuffle_pick")) {
            prefs.edit { remove("daily_shuffle_anchor"); remove("daily_shuffle_pick") }
            refreshGroup(id)
        } else {
            setSelection(availableSelection(id), refresh = id == FamilyAlbum.ID)
            if (selectedId.startsWith(VIDEO_PREFIX)) OnlineRotation.markLocalVideoApplied()
        }
    }

    /** Manual next. Keep stills and films separate without enabling either rotation timer. */
    internal suspend fun shuffleOnHome(
        visibleAerial: String?, visibleVideo: String?, online: Boolean, currentFrame: () -> Bitmap? = { null },
    ): Boolean {
        val id = selectedId
        val generation = selectionGeneration
        Landscapes.next(id, lite = false)?.let { return setSelection(it) }
        if (isSource(id) || followsTile(id)) return false
        if (id == BING_ROTATION) return online && OnlineRotation.shuffleCurrentPhoto()
        if (id == ROTATE_PHOTOS) {
            val count = localPhotos().size
            if (count < 2) return false
            // Advance relative to the current slot so the owner's interval still applies.
            val offset = prefs.getInt("photo_rotation_offset", 0)
            val next = randomOnlineIndex(Math.floorMod(offset, count), count)
            prefs.edit { putInt("photo_rotation_offset", next) }
            return refreshGroup(id)
        }
        if (id == LATEST_DAILY) {
            val latest = items.firstOrNull { it.kind == WallpaperKind.Daily }
            val current = resolve(id)?.id ?: DEFAULT_FALLBACK
            val next = items.filter { it.kind == WallpaperKind.Daily && it.id != current }.randomOrNull()
                ?: items.filter { it.id == Landscapes.SEA && it.id != current }.randomOrNull() ?: return false
            // Follow the newest daily again when a new day actually arrives.
            prefs.edit { putString("daily_shuffle_anchor", latest?.id.orEmpty()); putString("daily_shuffle_pick", next.id) }
            return refreshGroup(id)
        }
        if (id == VIDEOS) {
            val videos = orderedItems.filter { it.id.startsWith(VIDEO_PREFIX) }.map { it.id.removePrefix(VIDEO_PREFIX) }
            if (videos.size < 2) return false
            val start = playlistStart(videos)
            val current = visibleVideo ?: videoSpot()?.first?.takeIf { it in videos } ?: start
            val next = if (OnlineRotation.localVideoOrder == LocalVideoOrder.FILENAME) {
                videos[(videos.indexOf(current) + 1) % videos.size]
            } else videos.filter { it != current }.randomOrNull() ?: return false
            val poster = switchPoster(next)
            if (generation != selectionGeneration) return false
            prefs.edit { putString("playlist_start", next); remove("video_film"); remove("video_at") }
            leftVideoHere = next to 0L
            playlistTurn++
            return refreshGroup(id).also { if (it) stageSwitch(poster) }
        }
        if (!moves(id)) {
            val current = resolve()
            val target = nextLocalPicture(items, current?.id, current?.kind) ?: return false
            return setSelection(target.id)
        }
        if (isVideo(id) || !online) {
            val other = items.filter { it.id.startsWith(VIDEO_PREFIX) && it.id != id &&
                it.id.removePrefix(VIDEO_PREFIX) != visibleVideo }.randomOrNull()
            if (other != null) {
                val poster = switchPoster(other.id.removePrefix(VIDEO_PREFIX))
                if (generation != selectionGeneration) return false
                return setSelection(other.id).also { if (it) stageSwitch(poster) }
            }
        }
        if (isVideo(id) || !online || !videoEnabled) return false
        val exclude = setOfNotNull(visibleAerial, selectedAerialId.takeIf { id == LIVE })
        val next = withContext(Dispatchers.IO) { Aerials.all(app).filterNot { it.id in exclude }.randomOrNull() }
        if (next == null || generation != selectionGeneration) return false
        val neutral = switchPoster(null)
        if (generation != selectionGeneration) return false
        val cover = currentFrame() ?: neutral
        if (!chooseAerial(next.id)) return false
        stageSwitch(cover)
        OnlineRotation.markVideoApplied()
        return true
    }

    // Prepare the target poster while the outgoing player is still visible, without opening a decoder.
    private suspend fun switchPoster(video: String?): Bitmap = withContext(Dispatchers.IO) {
        video?.let { videoPoster(it, POSTER_W, POSTER_H) } ?: previewScene(Landscapes.NIGHT, 192, 108)
    }

    private fun stageSwitch(cover: Bitmap) {
        // Keep this frame in memory only. An outgoing capture must never become the new film's saved position.
        if (selectedId == LIVE) backdropJob?.cancel()
        bakedKey = null
        frosted = null
        videoGridFrost = null
        backdrop = cover.asImageBitmap()
    }

    private fun refreshGroup(id: String): Boolean {
        pictureVersion++
        synchronized(thumbs) { thumbs.remove(id) }
        prefs.edit { putLong("group_shuffle_revision", prefs.getLong("group_shuffle_revision", 0) + 1) }
        return setSelection(id, refresh = true)
    }

    private fun setSelection(id: String, beforeDeletion: Boolean = false, refresh: Boolean = false): Boolean {
        if (!selectable(id)) return false
        if (id == selectedId && !beforeDeletion && !refresh) return true
        val change = prefs.edit().putString("selected", id)
        if (moves(id) && !moves() && !isSource()) {
            change.putString(PREVIOUS_STILL, selectedId)
        }
        if (beforeDeletion) {
            // Persist a usable choice before unlinking the current file.
            if (!change.commit()) {
                // A failed disk write can still have changed the in-memory preferences.
                prefs.edit { putString("selected", selectedId) }
                return false
            }
        } else change.apply()
        if (id != selectedId) leftVideoHere = null
        selectionGeneration++
        dropFilmFrost()
        frameSaveJob?.cancel()
        bakedWriteJob?.cancel()
        selectedId = id
        if (followsTile(id)) scope.launch(Dispatchers.IO) { bakedWrite.withLock { keepForLockedBoot() } }
        rebuildBackdrop()
        return true
    }

    fun chooseAerial(id: String?): Boolean {
        if (!videoEnabled) return false
        val changed = selectedAerialId != id
        selectedAerialId = id
        prefs.edit { putString("selected_aerial_id", id) }
        if (selectedId == LIVE && changed) {
            selectionGeneration++
            frameSaveJob?.cancel()
            bakedWriteJob?.cancel()
            dropLeftLiveSpot()
            visibleLiveSpot = null
            prefs.edit { remove("live_film"); remove("live_at") }
            dropFilmFrost()
            rebuildBackdrop()
        } else select(LIVE)
        return true
    }

    /**
     * New installs start with the flip clock. Older installs without a saved preference retain
     * their legacy aerial screensaver, and explicit choices are never overwritten.
     */
    private fun firstScreensaver(): ScreensaverMode? {
        val fresh = runCatching {
            app.packageManager.getPackageInfo(app.packageName, 0).let { it.firstInstallTime == it.lastUpdateTime }
        }.getOrDefault(false)
        val initial = if (fresh) ScreensaverMode.FlipClock else ScreensaverMode.Aerial
        prefs.edit { putString("screensaver", initial.key) }
        return initial
    }

    /** The wallpaper's picture, when the photo screensaver starts from it: a picture wallpaper, not the aerial one. */
    fun screensaverPicture(): Wallpaper? =
        if (LocalSaverSelection.subset(app, false) || screensaver != ScreensaverMode.Photos || moves() || isSource() || followsTile(selectedId)) null else resolve()

    fun chooseScreensaver(mode: ScreensaverMode) {
        chosenScreensaver = mode
        prefs.edit { putString("screensaver", mode.key) }
        GuardSetup.screensaverModeChanged(app)
    }

    /** The concrete wallpaper the selection points at today. */
    fun resolve(id: String = selectedId): Wallpaper? = when (id) {
        FamilyAlbum.ID -> if (FamilyAlbum.exists(app)) Wallpaper(id, WallpaperKind.Photo, app.getString(R.string.family_wall)) else null
        MagicAppView.STILL, MagicAppView.MOTION -> Wallpaper(id, WallpaperKind.Auto, app.getString(R.string.magic_app_effect))
        LATEST_DAILY -> items.firstOrNull { it.kind == WallpaperKind.Daily }.let { latest ->
            if (prefs.getString("daily_shuffle_anchor", null) != latest?.id.orEmpty()) latest else {
                val pick = prefs.getString("daily_shuffle_pick", null)
                items.firstOrNull { it.id == pick } ?: latest
            }
        }
        BING_ROTATION -> if (onlineBingFile.exists() || File(photoDir, "bingrotation.jpg").exists())
            Wallpaper(BING_ROTATION, WallpaperKind.Photo, "Bing wallpaper") else null
        ROTATE_PHOTOS -> localPhotos().let { photos ->
            if (photos.isEmpty()) resolve(LATEST_DAILY) else photos[(photoSlot() + prefs.getInt("photo_rotation_offset", 0)).mod(photos.size)]
        }
        // Inputs are listed after Home starts; until then the input is taken on trust.
        else -> items.firstOrNull { it.id == id }
            ?: if (isSource(id)) Wallpaper(id, WallpaperKind.Source, id.substringAfterLast('/')) else null
    }

    /**
     * Which turn "My Photos, in turn" is on: the day, or with a shorter interval chosen
     * (AerialSettings.photoMinutes, #1314), the count of such intervals in local time.
     */
    private fun photoSlot(): Long {
        val minutes = AerialSettings.photoMinutes
        if (minutes == -1) return 0L
        if (minutes == AerialSettings.DAY_MINUTES) return java.time.LocalDate.now().toEpochDay()
        val now = System.currentTimeMillis()
        return (now + java.util.TimeZone.getDefault().getOffset(now)) / 60_000L / minutes
    }

    /** The turn the rotating photo was last picked for; a new one picks the next photo. */
    private var rotatedOn = Long.MIN_VALUE

    /**
     * Moves "My Photos, in turn" on to the photo for now; Aerial calls it whenever Home comes back,
     * and each minute while Home is in front.
     */
    fun rotateIfDue() {
        if (!started || selectedId != ROTATE_PHOTOS || rotatedOn == photoSlot()) return
        rebuildBackdrop()
    }

    internal fun localPhotos(): List<Wallpaper> =
        items.filter { it.kind == WallpaperKind.Photo && it.id != BING_ROTATION }.sortedBy { it.id }

    fun chooseLocalPhotoRotation(minutes: Int) {
        val current = resolve()
        if (minutes == 0) {
            if (selectedId == ROTATE_PHOTOS) select(current?.id ?: LATEST_DAILY)
            return
        }
        val photos = localPhotos()
        if (photos.isEmpty()) return
        val index = photos.indexOfFirst { it.id == current?.id }.coerceAtLeast(0)
        AerialSettings.choosePhotoMinutes(minutes)
        prefs.edit { putInt("photo_rotation_offset", (index - photoSlot()).mod(photos.size)) }
        if (selectedId == ROTATE_PHOTOS) refreshGroup(ROTATE_PHOTOS) else select(ROTATE_PHOTOS)
    }

    fun rotateLocalPhotosOnReturn() {
        if (selectedId != ROTATE_PHOTOS || AerialSettings.photoMinutes != -1) return
        val count = localPhotos().size
        if (count < 2) return
        prefs.edit { putInt("photo_rotation_offset", (prefs.getInt("photo_rotation_offset", 0) + 1) % count) }
        refreshGroup(ROTATE_PHOTOS)
    }

    // ---- pictures ----

    private fun fileFor(w: Wallpaper): File? = when (w.kind) {
        WallpaperKind.Daily -> File(dailyDir, w.id.removePrefix("daily:") + ".jpg")
        WallpaperKind.Photo -> if (w.id == FamilyAlbum.ID) FamilyAlbum.file(app, familyLayout()) else if (w.id == BING_ROTATION) onlineBingFile.takeIf { it.exists() } ?: File(photoDir, "bingrotation.jpg") else File(photoDir, w.id.removePrefix("photo:") + ".jpg")
        else -> null
    }

    /**
     * For the photo screensaver: a portrait photo of the owner's whole, on a blurred copy of itself
     * (Images.decodeWhole, issue #647); anything else as [picture]. Call off the main thread.
     */
    fun saverPicture(wp: Wallpaper, w: Int, h: Int): Bitmap? =
        if (wp.kind == WallpaperKind.Photo) fileFor(wp)?.takeIf { it.exists() }?.let { Images.decodeWhole(it, w, h) }
        else picture(wp, w, h)

    /** Full picture at [w]×[h] without shading, for the photo screensaver. Call off the main thread. */
    fun picture(wp: Wallpaper, w: Int, h: Int): Bitmap? = when (wp.kind) {
        WallpaperKind.Builtin -> if (Landscapes.installed(wp.id)) {
            Landscapes.installedImage(wp.id)?.let { Images.decodeCover(it, w, h) }
                ?: Landscapes.picture(Landscapes.NIGHT, w, h, layoutPosition())
        } else if (Landscapes.quiet(wp.id)) Landscapes.still(app,scene(wp.id),w,h,layoutPosition())
        else if (Landscapes.story(wp.id)) previewScene(scene(wp.id),w,h) else Landscapes.picture(scene(wp.id), w, h, layoutPosition())
        WallpaperKind.Daily, WallpaperKind.Photo -> fileFor(wp)?.takeIf { it.exists() }?.let { Images.decodeCover(it, w, h) }
        WallpaperKind.Auto -> null
        // Until a film has stopped on a frame, the first built-in stands in.
        WallpaperKind.Live -> liveFrame.takeIf { savedLiveFrameMatches() && it.isFile }?.let { Images.decodeCover(it, w, h) }
            ?: Landscapes.picture(Landscapes.NIGHT, w, h, layoutPosition())
        WallpaperKind.Video -> videoPicture(wp.id, w, h) ?: Landscapes.picture(Landscapes.NIGHT, w, h, layoutPosition())
        WallpaperKind.Source -> Landscapes.picture(Landscapes.NIGHT, w, h)
    }

    private fun savedLiveFrameMatches(): Boolean {
        val film = prefs.getString("live_film", null) ?: return false
        return selectedAerialId == null || selectedAerialId == film
    }

    /** A read-only preview shared by TV and phone. Call off the main thread; never recycle the result. */
    fun previewPicture(id: String): Bitmap? {
        val wp = resolve(id) ?: return null
        if (MagicAppView.matches(id)) return magicPreview()
        if (wp.kind == WallpaperKind.Auto) return previewScene(Landscapes.NIGHT, 960, 540)
        if (wp.kind == WallpaperKind.Builtin && !Landscapes.installed(wp.id)) return previewScene(scene(wp.id), 960, 540)
        return picture(wp, 960, 540)
    }

    /** The frame one of [id]'s films last stopped on, else the first film's poster or opening frame. */
    private fun videoPicture(id: String, w: Int, h: Int): Bitmap? =
        videoFrame.takeIf { videoFrameIsOf(id) }?.let { Images.decodeCover(it, w, h) } ?: firstVideoFrame(id, w, h)

    /** A film's own picture for its card, kept beside it, so it goes when the film is deleted. */
    private fun posterOf(film: ScreensaverVideo) = File(film.file.parentFile, "poster.jpg")

    /** The poster kept for the owner's video [film], if one was; never read from the film itself. */
    fun videoPoster(film: String, w: Int, h: Int): Bitmap? =
        ScreensaverVideos.find(app, film)?.let(::posterOf)?.takeIf { it.exists() }?.let { Images.decodeCover(it, w, h) }

    fun hasVideoPoster(id: String): Boolean = ScreensaverVideos.find(app, id)?.let(::posterOf)?.exists() == true

    @Synchronized
    private fun keepPoster(film: ScreensaverVideo, frame: Bitmap) {
        val poster = posterOf(film)
        if (poster.exists()) return
        val part = File(poster.path + ".part")
        runCatching {
            val scaled = Images.cover(frame, POSTER_W, POSTER_H)
            try {
                part.outputStream().use { check(scaled.compress(Bitmap.CompressFormat.JPEG, 85, it)) }
                check(part.renameTo(poster))
            } finally { if (scaled !== frame) scaled.recycle() }
        }.onFailure { part.delete(); Log.w(TAG, "could not keep a video's poster", it) }
    }

    /** Save a frame already obtained from the running player, without opening a second decoder. */
    suspend fun keepPlayingVideoPoster(id: String, frame: Bitmap) {
        val saved = withContext(Dispatchers.IO) {
            val film = ScreensaverVideos.find(app, id) ?: return@withContext false
            if (posterOf(film).exists()) return@withContext false
            keepPoster(film, frame)
            posterOf(film).exists()
        }
        if (saved) videoPosterChanged(id)
    }

    /**
     * The first film's poster, else its opening frame, kept as the poster once read. The read gave
     * nothing at times on TCL MT9655 (issue #1158, 4K films, perhaps while one played behind Home),
     * and the card then showed the first built-in picture until Aerial restarted. Not read where
     * the media server would jam on the file (TCL's extractor, TCL MT5879; issue #1188).
     */
    private fun firstVideoFrame(id: String, w: Int, h: Int): Bitmap? {
        val film = videoFilms(id).firstOrNull() ?: return null
        val poster = posterOf(film)
        if (poster.exists()) Images.decodeCover(poster, w, h)?.let { return it }
        // Uploads provide a poster, and the playing surface can save one later. A retriever
        // here competes with the wallpaper decoder and can wedge vendor media services.
        return null
    }

    // Remote thumbnails share the same 2/4 MiB ceiling and trim path as
    // local previews. Never put full screen posters or failed requests here.
    internal fun libraryThumb(url: String, decoded: Bitmap? = null): Bitmap? {
        val key = "library:$url"
        return synchronized(thumbs) {
            thumbs[key] ?: decoded?.also { thumbs.put(key, it) }
        }
    }

    // Index by the actual plate, not just the family. Never shade or recycle cached previews.
    private fun magicPreview(): Bitmap? {
        val shape = AerialSettings.magicShape
        val clock = layoutPosition()
        val key = "magic:$shape:$clock"
        synchronized(thumbs) { thumbs[key] }?.let { return it }
        val result = MagicAppView.preview(app, shape, clock) ?: return null
        return synchronized(thumbs) { thumbs[key] ?: result.also { thumbs.put(key, it) } }
    }

    private fun previewScene(variant: Int, w: Int, h: Int): Bitmap {
        val clock = layoutPosition()
        val key = "native:$variant:$w:$h:$clock"
        synchronized(thumbs) { thumbs[key] }?.let { return it }
        val result = Landscapes.still(app, variant, w, h, clock) ?: StoryView.preview(app, variant, w, h, clock) ?: Landscapes.picture(variant, w, h, clock)
        return synchronized(thumbs) { thumbs[key] ?: result.also { thumbs.put(key, it) } }
    }

    private fun layoutPosition() = if (Restricted.elderHome) 2 else AerialSettings.clockPosition
    private fun sceneKey(id: String) = scene(id) * 4 + layoutPosition()
    fun scene(id: String): Int = Landscapes.variant(id, if (id == Landscapes.SEA && AerialSettings.builtinWeather) Weather.now?.kind?.name else null)

    /** A 16:9 thumbnail for pickers and the phone page. Call off the main thread. */
    fun thumbnail(id: String): Bitmap? {
        if (SceneCards.supports(id)) return SceneCards.image(app,id)
        synchronized(thumbs) { thumbs[id] }?.let { return it }
        // A frame kept meanwhile (useLiveFrame) makes this one old: shown, not kept.
        val version = pictureVersion
        val wp = (if (id == LATEST_DAILY || id == ROTATE_PHOTOS || id == BING_ROTATION) resolve(id) else items.firstOrNull { it.id == id }) ?: return null
        val b = when (wp.kind) {
            WallpaperKind.Auto -> previewScene(Landscapes.NIGHT, 384, 216)
            WallpaperKind.Builtin -> picture(wp, 384, 216)
            WallpaperKind.Live -> aerialPreview?.second ?: picture(wp, 384, 216)
            // Not kept while no frame of the film can be had: the next look tries again (issue #1158).
            WallpaperKind.Video -> videoPicture(id, 384, 216) ?: return previewScene(Landscapes.NIGHT, 384, 216)
            else -> picture(wp, 384, 216)
        }
        if (b != null) synchronized(thumbs) { if (version == pictureVersion) thumbs.put(id, b) }
        return b
    }

    /** Release the bounded thumbnail cache when the system reports memory pressure. */
    fun trimMemory() { SceneCards.trim(); synchronized(thumbs) { thumbs.evictAll() } }

    private fun rebuildBackdrop() {
        if (loadingInitialCatalog) return
        backdropJob?.cancel()
        val id = selectedId
        val generation = selectionGeneration
        requestedFamily = if (id == FamilyAlbum.ID) familyLayout().key else ""
        requestedScene = if (Landscapes.matches(id)) sceneKey(id) else -1
        backdropJob = scope.launch {
            val available = availableSelection(id)
            if (available != id) {
                select(available)
                return@launch
            }
            if (followsTile(id)) {
                backdrop = null
                frosted = null
                return@launch
            }
            rotatedOn = photoSlot()
            val wp = resolve(id) ?: resolve(DEFAULT_FALLBACK)
            // A video without a saved frame can require reading the entire library's metadata.
            val key = wp?.let { withContext(Dispatchers.IO) { bakedKey(it) } }
            val film = wp?.kind == WallpaperKind.Live || wp?.kind == WallpaperKind.Video
            // The still behind a film has the same pixel budget as any other still.
            // This does not change the video decoder's resolution.
            val (w, h) = if (wp?.kind == WallpaperKind.Builtin || wp?.kind == WallpaperKind.Source || film)
                Landscapes.size(screenW, screenH) else wallpaperBitmapSize(app, screenW, screenH, static = true)
            if (backdrop == null && wp != null) backdropBake.withLock { loadBaked(wp, id, key, w, h) }
            if (key != null && key == bakedKey && backdrop != null) return@launch
            var pending: Pair<Bitmap, Bitmap>? = null
            val baked = try {
                wp?.let {
                    withContext(Dispatchers.Default) {
                        // An in-flight decode can outlive cancellation. Do not allocate two bakes at once.
                        backdropBake.withLock {
                            retryWallpaperAllocation(w, h, { width, height ->
                                Log.w(TAG, "wallpaper memory pressure; retrying at ${width}x$height")
                            }) { width, height ->
                                bakeBackdrop(it, width, height, shade = !film).also { result -> pending = result }
                            }
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // A decoder can finish after cancellation, including during dispatch back to Main.
                // These two images are still private to this bake.
                pending?.let { (home, glass) -> home.recycle(); glass.recycle() }
                throw e
            } catch (e: OutOfMemoryError) {
                Log.w(TAG, "could not allocate wallpaper; keeping the current selection", e)
                return@launch
            } catch (e: Exception) {
                Log.w(TAG, "could not bake wallpaper", e)
                null
            }
            val bmp = baked?.first
            val frost = baked?.second
            // A replacement of this selection cancels the job, including same-ID refreshes.
            // pictureVersion also counts unrelated video thumbnails, which must not drop a bake.
            if (generation != selectionGeneration || id != selectedId) {
                bmp?.recycle()
                frost?.recycle()
                return@launch
            }
            if (bmp == null && (id == FamilyAlbum.ID || id.startsWith("photo:") && id != BING_ROTATION)) {
                select(AUTO)
                return@launch
            }
            backdrop = bmp?.asImageBitmap()
            frosted = frost?.asImageBitmap()
            if (isVideo(id)) videoGridFrost = frosted
            rememberSelectionFilmFrost(frosted, if (id == LIVE) livePictureSpot()?.first else null)
            if (key != null && bmp != null && frost != null && bmp.width == w && bmp.height == h) {
                saveBaked(key, bmp, frost)
            } else {
                bakedKey = null
            }
        }
    }

    private fun bakeBackdrop(wp: Wallpaper, w: Int, h: Int, shade: Boolean): Pair<Bitmap, Bitmap>? {
        val picture = picture(wp, w, h) ?: return null
        var frost: Bitmap? = null
        var home: Bitmap? = null
        try {
            // Frost before shading, to keep the bottom glass from turning into a grey slab.
            val glass = Images.frost(picture)
            frost = glass
            val output = if (shade) Images.shadeForHome(picture) else picture
            home = output
            return output to glass
        } finally {
            if (home !== picture) picture.recycle()
            if (home == null) frost?.recycle()
        }
    }

    // ---- the baked backdrop, kept for the next start ----

    /**
     * What the backdrop on disk was baked from; null when there is none. Baking takes a cold start
     * about two seconds on Xiaomi MiTV-MFTR0 (decoding, or drawing a built-in picture pixel by pixel,
     * then shading and frosting), and Home showed black, then the focused app's light, meanwhile
     * (issues #277, #294). Reading the baked pair back takes tens of milliseconds.
     */
    private var bakedKey: String? = null

    /** Changes with the picture behind [wp], the screen size, and Aerial's version (the baking may change). */
    private var requestedScene = -1

    fun refreshScene(id: String) {
        if (selectedId == id && Landscapes.matches(id) && requestedScene != sceneKey(id)) rebuildBackdrop()
    }

    private fun bakedKey(wp: Wallpaper): String {
        if (wp.id == FamilyAlbum.ID) return wp.id + "|" + FamilyAlbum.cacheToken(app) + "|" + familyLayout().key + "|" + screenW + "x" + screenH
        val stamp = when (wp.kind) {
            WallpaperKind.Builtin -> sceneKey(wp.id)
            WallpaperKind.Daily, WallpaperKind.Photo -> if (wp.id == BING_ROTATION)
                "${fileFor(wp)?.lastModified() ?: 0}:${prefs.getLong("online_bing_revision", 0)}"
                else fileFor(wp)?.lastModified() ?: 0L
            WallpaperKind.Live -> "${selectedAerialId.orEmpty()}:${if (savedLiveFrameMatches()) liveFrame.lastModified() else 0L}"
            WallpaperKind.Video -> if (videoFrameIsOf(wp.id)) videoFrame.lastModified()
                else videoFilms(wp.id).firstOrNull()?.let { "${it.id}:${posterOf(it).lastModified()}" } ?: 0L
            else -> 0L
        }
        // "clear": a film's picture baked unshaded, not one kept from when it was shaded.
        val film = if (wp.kind == WallpaperKind.Live || wp.kind == WallpaperKind.Video) "|clear" else ""
        // The photo pipeline is unchanged since 445. Version its output, not the APK,
        // to avoid uploading the same 1080p image twice after every update.
        val format = if (wp.kind == WallpaperKind.Daily || wp.kind == WallpaperKind.Photo) PHOTO_BAKE
            else BuildConfig.VERSION_CODE.toString()
        return "${wp.id}|$stamp|${screenW}x$screenH|$format$film"
    }

    private const val PHOTO_BAKE = "still-v1"

    internal fun compatiblePhotoBake(saved: String, expected: String?): Boolean {
        if (expected == null || !expected.endsWith("|$PHOTO_BAKE")) return false
        val identity = expected.substringBeforeLast('|')
        return saved.substringBeforeLast('|') == identity &&
            saved.substringAfterLast('|') in listOf("445", "446", "447")
    }

    /** Race catalog startup with a small, temporary cover for the current online still.
     * Never consult a previous user photo, video, or a different wallpaper's cache. */
    internal suspend fun onlineBootCover(id: String): ImageBitmap? {
        if (id != BING_ROTATION && !id.startsWith("daily:")) return null
        val generation = selectionGeneration
        val preview = takeWallpaperResult(Dispatchers.IO,
            current = { generation == selectionGeneration && id == selectedId && backdrop == null },
            discard = Bitmap::recycle
        ) {
            bakedWrite.withLock {
                try {
                    val key = File(bakedDir, "key").takeIf { it.isFile }?.readText()
                    val file = when {
                        matchesOnlineCover(id, key) -> File(bakedDir, "home.jpg")
                        id == BING_ROTATION -> onlineBingFile
                        else -> return@withLock null
                    }
                    decodeOnlineCover(file)
                } catch (_: java.io.IOException) {
                    null
                } catch (_: OutOfMemoryError) {
                    null
                } catch (_: RuntimeException) {
                    null
                }
            }
        } ?: return null
        return preview.asImageBitmap()
    }

    internal fun matchesOnlineCover(id: String, key: String?): Boolean {
        if (key == null || '|' !in key) return false
        val cached = key.substringBefore('|')
        return when {
            id == BING_ROTATION -> cached == id
            id == LATEST_DAILY -> cached.startsWith("daily:")
            id.startsWith("daily:") -> cached == id
            else -> false
        }
    }

    internal fun decodeOnlineCover(file: File): Bitmap? {
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val side = maxOf(bounds.outWidth, bounds.outHeight)
        if (side !in 1..16384) return null
        var step = 1
        while (side > 640 * step) step *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
            inSampleSize = step
            inPreferredConfig = Bitmap.Config.RGB_565
        })
    }

    /** Decode the last complete pair off the UI thread. A superseded selection cancels publication. */
    private suspend fun loadBaked(current: Wallpaper, id: String, expectedKey: String?, width: Int, height: Int) {
        val windowW = screenW
        val windowH = screenH
        val generation = selectionGeneration
        val cached = takeWallpaperResult<Triple<String, Bitmap, Bitmap>>(Dispatchers.IO,
            current = { (key, _, _) ->
                val cachedId = key.substringBefore('|')
                generation == selectionGeneration && id == selectedId && screenW == windowW && screenH == windowH &&
                    availableSelection(cachedId) == cachedId
            },
            discard = { (_, home, glass) -> home.recycle(); glass.recycle() }
        ) {
            bakedWrite.withLock {
                try {
                    val marker = File(bakedDir, "key")
                    if (!marker.isFile) return@withLock null
                    val key = marker.readText()
                    if (id == FamilyAlbum.ID && key != expectedKey) return@withLock null
                    val cachedId = key.substringBefore('|')
                    val matches = when (id) {
                        LATEST_DAILY -> cachedId == current.id || cachedId.startsWith("daily:")
                        ROTATE_PHOTOS -> cachedId.startsWith("photo:") && cachedId != BING_ROTATION
                        else -> cachedId == current.id
                    }
                    if (!matches || ((current.kind == WallpaperKind.Live || current.kind == WallpaperKind.Video) &&
                            key != expectedKey)) return@withLock null
                    val path = File(bakedDir, "home.jpg").path
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(path, bounds)
                    if (bounds.outWidth != width || bounds.outHeight != height) return@withLock null
                    val home = BitmapFactory.decodeFile(path) ?: return@withLock null
                    var frost: Bitmap? = null
                    try {
                        val glass = BitmapFactory.decodeFile(File(bakedDir, "frost.png").path) ?: return@withLock null
                        frost = glass
                        Triple(key, home, glass)
                    } finally {
                        if (frost == null) home.recycle()
                    }
                } catch (e: OutOfMemoryError) {
                    Log.w(TAG, "could not allocate the baked backdrop", e)
                    null
                } catch (e: java.io.IOException) {
                    Log.w(TAG, "could not read the baked backdrop", e)
                    null
                }
            }
        } ?: return
        val cachedId = cached.first.substringBefore('|')
        bakedKey = if (compatiblePhotoBake(cached.first, expectedKey)) expectedKey else cached.first
        backdrop = cached.second.asImageBitmap()
        frosted = cached.third.asImageBitmap()
        if (isVideo(id) && id == cachedId) videoGridFrost = frosted
    }

    private fun saveBaked(key: String, home: Bitmap, frost: Bitmap) {
        bakedKey = key
        val request = ++bakedWriteRequest
        val generation = selectionGeneration
        bakedWriteJob?.cancel()
        // Saving a cold-start picture must not hold up releasing or resuming the video player.
        bakedWriteJob = scope.launch(Dispatchers.IO) {
            bakedWrite.withLock {
                if (request != bakedWriteRequest || generation != selectionGeneration) return@withLock
                val homePart = File(bakedDir, "home.pending")
                val frostPart = File(bakedDir, "frost.pending")
                try {
                    check(homePart.outputStream().use { home.compress(Bitmap.CompressFormat.JPEG, 95, it) })
                    check(frostPart.outputStream().use { frost.compress(Bitmap.CompressFormat.PNG, 100, it) })
                    if (request != bakedWriteRequest || generation != selectionGeneration) return@withLock
                    // A crash before the last write leaves no key for a mismatched pair.
                    val storedKey = File(bakedDir, "key")
                    check(!storedKey.exists() || storedKey.delete())
                    check(homePart.renameTo(File(bakedDir, "home.jpg")))
                    check(frostPart.renameTo(File(bakedDir, "frost.png")))
                    storedKey.writeText(key)
                    keepForLockedBoot()
                } catch (e: OutOfMemoryError) {
                    Log.w(TAG, "could not allocate the backdrop encoder", e)
                } catch (e: Exception) {
                    Log.w(TAG, "could not keep the baked backdrop", e)
                } finally {
                    homePart.delete()
                    frostPart.delete()
                }
            }
        }
    }

    /**
     * Before the user is unlocked at power-on, Home can read only device-protected storage, so the
     * baked picture is copied there and MainActivity shows it until the rest can be read. Only
     * that picture: settings, the parental PIN, photos and icons stay in credential storage. Not
     * in "Follow App", which has no picture of its own.
     */
    fun lockedBootBackdrop(context: Context): File? =
        if (Build.VERSION.SDK_INT >= 24) File(context.createDeviceProtectedStorageContext().filesDir, "boot-backdrop.jpg") else null

    private fun keepForLockedBoot() {
        val copy = lockedBootBackdrop(app) ?: return
        runCatching {
            val home = File(bakedDir, "home.jpg")
            if (selectedId == FamilyAlbum.ID || followsTile(selectedId) || !home.exists() ||
                File(bakedDir, "key").let { it.isFile && it.readText().startsWith(FamilyAlbum.ID + "|") }) { copy.delete(); return }
            if (copy.exists() && copy.lastModified() >= home.lastModified()) return
            val part = File(copy.parentFile, copy.name + ".part")
            home.copyTo(part, overwrite = true)
            check(part.renameTo(copy))
        }.onFailure { Log.w(TAG, "could not keep the backdrop for a locked boot", it) }
    }

    /**
     * [frame] shows as the picture at once, before [useLiveFrame] has kept and frosted it: the
     * aerial film let go into an app shows its last frame rather than black (LiveWallpaper).
     */
    fun showLiveFrame(frame: Bitmap) {
        if (!moves()) return
        backdropJob?.cancel()
        bakedKey = null
        backdrop = frame.asImageBitmap()
    }

    /** Reuse the playing film's glass sample when a full poster for that film has not arrived. */
    internal fun useAerialReturnPreview(film: String, frame: Bitmap) {
        if (selectedId != LIVE || selectedAerialId?.let { it != film } == true) return
        val current = backdrop
        if (current != null && (livePictureSpot()?.first == film || current.asAndroidBitmap() === frame)) return
        showLiveFrame(frame)
    }

    /** A frame of the aerial film made ready to be the picture ([prepareLiveFrame]), its glass made. */
    class PreparedFrame(val frame: Bitmap, val frost: Bitmap)

    /** The slow part of a picture ahead of time, off the main thread: its glass (Images.frost). */
    suspend fun prepareLiveFrame(frame: Bitmap): PreparedFrame =
        withContext(Dispatchers.Default) { PreparedFrame(frame, Images.frost(frame)) }

    /**
     * [prepared] becomes the moving wallpaper's picture at once, as film [film] at [atMs]; its file
     * and the baked Home are written after, apart, so Home coming back on it does not wait for them
     * (the screensaver's pictures: LiveWallpaper.SaverFrames for the aerials, VideoSaverFrames for
     * the owner's videos). Not a film the wallpaper does not play (another video than the one chosen).
     */
    fun applyLiveFrame(prepared: PreparedFrame, film: String, atMs: Long): Boolean {
        val id = selectedId
        if (!moves()) return false
        val video = isVideo(id)
        if (id.startsWith(VIDEO_PREFIX) && film != id.removePrefix(VIDEO_PREFIX)) return false
        backdropJob?.cancel()
        if (video) leftVideoHere = film to atMs else {
            dropLeftLiveSpot()
            visibleLiveSpot = film to atMs
        }
        bakedKey = null
        synchronized(thumbs) { thumbs.remove(id); if (video) { thumbs.remove(VIDEOS); thumbs.remove(VIDEO_PREFIX + film) } }
        backdrop = prepared.frame.asImageBitmap()
        frosted = prepared.frost.asImageBitmap()
        rememberSelectionFilmFrost(frosted, film)
        pictureVersion++
        val target = if (video) videoFrame else liveFrame
        val key = if (video) "video" else "live"
        frameSaveJob?.cancel()
        val generation = selectionGeneration
        frameSaveJob = scope.launch {
            val part = File(target.path + ".handoff-" + java.util.UUID.randomUUID() + ".part")
            try {
                val written = withContext(Dispatchers.IO) {
                    part.outputStream().use { prepared.frame.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                }
                if (!written || generation != selectionGeneration || !part.renameTo(target)) return@launch
                prefs.edit { putString("${key}_film", film).putLong("${key}_at", atMs).remove("${key}_left_film").remove("${key}_left_at") }
                resolve(id)?.let { saveBaked(bakedKey(it), prepared.frame, prepared.frost) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "could not keep the film's frame", e)
            } finally { part.delete() }
        }
        return true
    }

    /** Keep a screen-sized [frame] and resume [film] at [atMs] after an interruption. */
    suspend fun useLiveFrame(frame: Bitmap, film: String, atMs: Long, wanted: () -> Boolean = { true }): Boolean {
        if (!moves() || !wanted()) return false
        val id = selectedId
        if (id.startsWith(VIDEO_PREFIX) && film != id.removePrefix(VIDEO_PREFIX)) return false
        val generation = selectionGeneration
        val key = if (isVideo(id)) "video" else "live"
        val target = if (isVideo(id)) videoFrame else liveFrame
        // Separate staging files: a cancelled capture and a new capture can still overlap while
        // their IO jobs finish. Sharing one path let either capture overwrite or delete the other.
        val part = File(target.parentFile, target.name + "." + java.util.UUID.randomUUID() + ".part")
        // The slow part first, the spot, the file and the picture after, all at once: written
        // first, the spot had caught up while Home, back in between, still showed the old
        // picture (0.5-1.5 s on TCL MT5879). [wanted] no longer, nothing changes.
        val (written, frost) = try {
            takeWallpaperResult<Pair<Boolean, Bitmap>>(Dispatchers.IO,
                current = { wanted() && selectedId == id && selectionGeneration == generation },
                discard = { (_, glass) -> glass.recycle() }
            ) {
                val saved = runCatching { part.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
                    .onFailure { Log.w(TAG, "could not keep the film's frame", it) }.getOrDefault(false)
                saved to Images.frost(frame)
            }
        } catch (e: Throwable) {
            part.delete()
            throw e
        } ?: run {
            part.delete()
            return false
        }
        backdropJob?.cancel()
        frameSaveJob?.cancel()
        val saved = written && part.renameTo(target)
        if (!saved) part.delete()
        if (!isVideo(id)) {
            dropLeftLiveSpot()
            visibleLiveSpot = film to atMs
        } else leftVideoHere = if (saved) null else film to atMs
        if (saved) prefs.edit {
            putString("${key}_film", film).putLong("${key}_at", atMs).remove("${key}_left_film").remove("${key}_left_at")
        }
        synchronized(thumbs) { thumbs.remove(id); if (isVideo(id)) { thumbs.remove(VIDEOS); thumbs.remove(VIDEO_PREFIX + film) } }
        bakedKey = null
        backdrop = frame.asImageBitmap()
        frosted = frost.asImageBitmap()
        rememberSelectionFilmFrost(frosted, film)
        pictureVersion++
        if (saved) resolve(id)?.let { saveBaked(bakedKey(it), frame, frost) }
        // A slow poster write must not delay showing the current wallpaper frame.
        if (isVideo(id)) withContext(Dispatchers.IO) { ScreensaverVideos.find(app, film)?.let { keepPoster(it, frame) } }
        return true
    }

    /**
     * Where the aerial film goes on from: where it was let go without a frame taken ([leftLiveSpot]),
     * else the moment the wallpaper's picture was taken from, so the film starts again on the
     * picture on screen rather than cutting to another place. Null until one has stopped on a frame.
     */
    fun liveSpot(): Pair<String, Long>? = leftLiveSpot() ?: livePictureSpot()

    /** The film and moment the wallpaper's picture was taken from. */
    @Volatile private var visibleLiveSpot: Pair<String, Long>? = null

    fun livePictureSpot(): Pair<String, Long>? {
        visibleLiveSpot?.let { return it }
        val film = prefs.getString("live_film", null)?.takeIf { it.isNotEmpty() } ?: return null
        return film to prefs.getLong("live_at", 0L)
    }

    /**
     * Where the aerial film was let go with no frame taken, past the picture: Home went behind an
     * app, or a screensaver of aerials played on from the wallpaper's film. Without it the film
     * started again from the same picture every time, and the wallpaper never changed (Weibo
     * report, 2026-10-28). Null once the picture has caught up ([useLiveFrame]).
     */
    fun leftLiveSpot(): Pair<String, Long>? {
        leftHere?.let { return it }
        val film = prefs.getString("live_left_film", null)?.takeIf { it.isNotEmpty() } ?: return null
        return film to prefs.getLong("live_left_at", 0L)
    }

    /**
     * The newest left spot, ahead of prefs: the screensaver moves it on every second, so Home comes
     * back on its film and moment, and writes it to prefs only now and then ([leaveLiveFilm]).
     */
    @Volatile
    private var leftHere: Pair<String, Long>? = null

    /**
     * The aerial film was let go at [atMs] into [film] with no frame taken: it goes on from there.
     * Not [persist]ed: kept in memory only, for a screensaver that reports where it is every second.
     */
    /** Forgets where the film was let go: it goes on from the picture's own moment ([liveSpot]). */
    fun dropLeftLiveSpot() {
        leftHere = null
        prefs.edit { remove("live_left_film").remove("live_left_at") }
    }

    fun leaveLiveFilm(film: String, atMs: Long, persist: Boolean = true) {
        // Kept whatever the wallpaper: a screensaver of aerials over another one leaves its film
        // here too, so the aerial wallpaper chosen later begins on it (AerialSet).
        if (!persist) { leftHere = film to atMs; return }
        val picture = livePictureSpot()
        // Let go where the picture is (stopped there, or never moved): nothing to catch up.
        if (picture != null && picture.first == film && abs(picture.second - atMs) < SAME_SPOT_MS) {
            leftHere = null
            prefs.edit { remove("live_left_film").remove("live_left_at") }
        } else {
            leftHere = film to atMs
            prefs.edit { putString("live_left_film", film).putLong("live_left_at", atMs) }
        }
    }

    // The stopped frame and the playback position are different things: many TVs cannot copy a
    // video frame. Keep the position in memory without falsely associating an older frame with it.
    private var leftVideoHere: Pair<String, Long>? = null

    fun leaveVideoFilm(film: String, atMs: Long) {
        if (isVideo()) leftVideoHere = film to atMs.coerceAtLeast(0L)
    }

    /** The owner's last playback position, even if this TV could not copy its video frame. */
    fun videoLeftSpot(): Pair<String, Long>? = leftVideoHere

    fun videoSpot(): Pair<String, Long>? {
        leftVideoHere?.let { (film, at) ->
            if (selectedId == VIDEOS || selectedId == VIDEO_PREFIX + film) return film to at
        }
        val film = prefs.getString("video_film", null)?.takeIf { it.isNotEmpty() }
        if (film != null) return film to prefs.getLong("video_at", 0L)
        return if (selectedId == VIDEOS) prefs.getString("playlist_start", null)?.let { it to 0L } else null
    }

    // Media mutations share the import mutex. Do not re-read an entire library on the UI
    // thread, or let a slow upload republish a photo the owner has since removed.
    suspend fun deleteVideo(id: String): Boolean = io.withLock {
        val key = VIDEO_PREFIX + id
        if (items.none { it.id == key && it.kind == WallpaperKind.Video }) return@withLock false
        val another = items.any { it.id.startsWith(VIDEO_PREFIX) && it.id != key }
        removeMedia(key, VIDEOS, another, if (another) VIDEOS else AUTO,
            unlink = { ScreensaverVideos.delete(app, id) }) {
            items = items.filterNot { it.id == key || !another && it.id == VIDEOS }
            syncVideos()
        }
    }

    /** The owner can change the selection while storage is busy. Never overwrite that choice. */
    private suspend fun removeMedia(key: String, rotation: String, another: Boolean, fallback: String,
                                    unlink: () -> Boolean, update: () -> Unit): Boolean {
        fun affected() = selectedId == key || !another && selectedId == rotation
        val previous = selectedId
        val moved = affected()
        if (moved && !setSelection(fallback, beforeDeletion = true)) return false
        val ticket = selectionGeneration
        // Once deletion starts, navigation away from the preview cannot strand the catalog.
        return withContext(kotlinx.coroutines.NonCancellable) {
            val removed = withContext(Dispatchers.IO) {
                try { unlink() } catch (_: SecurityException) { false } catch (_: java.io.IOException) { false }
            }
            if (removed) {
                if (affected()) setSelection(fallback)
                update()
            } else if (moved && ticket == selectionGeneration) setSelection(previous)
            removed
        }
    }

    fun scheduleVideoRefresh(done: () -> Unit) {
        scope.launch {
            try {
                videosChanged()
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                Log.w(TAG, "Video list refresh failed", error)
            } finally { done() }
        }
    }

    internal suspend fun videosChanged() = io.withLock {
        val films = if (loadingInitialCatalog) {
            val catalog = withContext(Dispatchers.IO) { readMediaCatalog() }
            if (loadingInitialCatalog) publishCatalog(catalog)
            catalog.filter { it.kind == WallpaperKind.Video }
        } else withContext(Dispatchers.IO) { videoCards() }
        val current = items.filterNot { it.kind == WallpaperKind.Video }
        val live = current.takeWhile { it.kind == WallpaperKind.Live }
        items = live + films + current.drop(live.size)
        syncVideos()
    }

    private fun syncVideos() {
        synchronized(thumbs) { thumbs.snapshot().keys.filter { isVideo(it) }.forEach(thumbs::remove) }
        discardMissingVideoFrame()
        if (isVideo()) {
            val available = availableSelection(selectedId)
            if (available != selectedId) select(available) else rebuildBackdrop()
        }
    }

    private fun discardMissingVideoFrame() {
        leftVideoHere?.let { (id, _) ->
            if (items.none { it.id == VIDEO_PREFIX + id }) leftVideoHere = null
        }
        val seed = prefs.getString("playlist_start", null)
        if (seed != null && items.none { it.id == VIDEO_PREFIX + seed }) prefs.edit { remove("playlist_start") }
        val spot = prefs.getString("video_film", null) ?: return
        if (items.none { it.id == VIDEO_PREFIX + spot }) {
            videoFrame.delete()
            prefs.edit { remove("video_film").remove("video_at") }
        }
    }

    private fun playlistStart(videos: List<String>): String? =
        prefs.getString("playlist_start", null)?.takeIf { it in videos } ?: videos.firstOrNull()

    /** A phone supplied a video cover after the video itself was added. */
    fun videoPosterChanged(id: String) {
        synchronized(thumbs) { thumbs.remove(VIDEO_PREFIX + id); thumbs.remove(VIDEOS) }
        val activePoster = selectedId == VIDEO_PREFIX + id ||
            (selectedId == VIDEOS && playlistStart(orderedItems.filter { it.id.startsWith(VIDEO_PREFIX) }
                .map { it.id.removePrefix(VIDEO_PREFIX) }) == id)
        pictureVersion++
        if (activePoster && !videoFrameIsOf(selectedId)) rebuildBackdrop()
    }

    /** The TV inputs Home lists that can play behind it, as (TvInputInfo id, name). */
    fun setSources(list: List<Pair<String, String>>) {
        if (list == sources) return
        sources = list
        if (!loadingInitialCatalog) items = items.filterNot { isSource(it.id) } + sourceCards()
    }

    /**
     * The glass for a moving wallpaper film that has just stopped, from a small frame near it: the
     * plate can stand over the paused film at once, before the exact frame is decoded for
     * [useLiveFrame]. [frame] is used up.
     */
    suspend fun useLiveFrost(frame: Bitmap, film: String?) {
        if (selectedId != LIVE) return
        val generation = selectionGeneration
        backdropJob?.cancel()
        // The frame the plate's glass was made from while the film moved: that glass, at once.
        val next = filmFrost?.takeIf { frame === filmFrostOf?.get() }
            ?: withContext(Dispatchers.Default) { Images.frost(frame) }.asImageBitmap()
        if (selectedId == LIVE && selectionGeneration == generation) {
            frosted = next
            rememberSelectionFilmFrost(next, film)
        }
    }

    /**
     * The glass for a moving film: a small frame of it taken every few seconds while it plays
     * (LiveWallpaper, VideoWallpaper), frosted. Null until the first, when [frosted] (the frame
     * the film started from) stands in.
     */
    var filmFrost by mutableStateOf<ImageBitmap?>(null); private set
    /** The first matching glass for a wallpaper choice. Freeze this palette instead of sampling each frame. */
    var selectionFilmFrost by mutableStateOf<ImageBitmap?>(null); private set

    // The local poster bake has no player media ID. It can safely cover the grid
    // for this selection without pinning a placeholder as the permanent Dock palette.
    var videoGridFrost by mutableStateOf<ImageBitmap?>(null); private set

    // On a fast start showLiveFrame can cancel the normal poster bake before
    // it produces glass. No decoder, retriever or additional full-size copy.
    internal suspend fun ensureVideoGridFrost() {
        val image = backdrop ?: return
        val generation = selectionGeneration
        fun needed() = isVideo() && selectionGeneration == generation && backdrop === image &&
            selectionFilmFrost == null && videoGridFrost == null
        if (!needed()) return
        val blurred = takeWallpaperResult(Dispatchers.Default, { needed() }, Bitmap::recycle) {
            try {
                Images.frost(image.asAndroidBitmap())
            } catch (_: OutOfMemoryError) {
                null
            }
        } ?: return
        videoGridFrost = blurred.asImageBitmap()
    }

    private fun rememberSelectionFilmFrost(image: ImageBitmap?, film: String?) {
        if (!moves() || image == null || selectionFilmFrost != null) return
        if (matchesWallpaperFilm(selectedId, selectedAerialId, film)) {
            selectionFilmFrost = image
            videoGridFrost = null
        }
    }

    // An identity check must not keep the source video frame alive.
    private var filmFrostOf: java.lang.ref.WeakReference<Bitmap>? = null
    private var filmFrostGeneration = 0L

    suspend fun useFilmFrost(frame: Bitmap, film: String?) {
        if (!moves()) return
        val wallpaperGeneration = selectionGeneration
        val frostGeneration = filmFrostGeneration
        val next = takeWallpaperResult(Dispatchers.Default,
            current = { moves() && selectionGeneration == wallpaperGeneration && filmFrostGeneration == frostGeneration },
            discard = Bitmap::recycle
        ) { Images.frost(frame) }?.asImageBitmap() ?: return
        filmFrost = next
        filmFrostOf = java.lang.ref.WeakReference(frame)
        rememberSelectionFilmFrost(next, film)
    }

    /**
     * Where no frame can be taken while the film moves (LiveWallpaper.sampleGlass): the glass of the
     * frame it started from ([frosted]), blurred down to its broad colours, so the shapes that move
     * on behind the plate do not show twice through it.
     */
    suspend fun useStillFilmFrost() {
        val start = frosted ?: return
        if (!moves()) return
        val wallpaperGeneration = selectionGeneration
        val frostGeneration = filmFrostGeneration
        val next = takeWallpaperResult(Dispatchers.Default,
            current = { moves() && selectionGeneration == wallpaperGeneration && filmFrostGeneration == frostGeneration },
            discard = Bitmap::recycle
        ) {
            val src = start.asAndroidBitmap()
            val quarter = Bitmap.createScaledBitmap(src, (src.width / 4).coerceAtLeast(1), (src.height / 4).coerceAtLeast(1), true)
            val tiny = Bitmap.createScaledBitmap(quarter, 16, 9, true)
            try { Images.frost(tiny) } finally {
                if (tiny !== src && tiny !== quarter) tiny.recycle()
                if (quarter !== src) quarter.recycle()
            }
        }?.asImageBitmap() ?: return
        filmFrostOf = null
        filmFrost = next
    }

    /** Cancel stale samples while retaining the same wallpaper's already-prepared glass. */
    fun freezeFilmFrost() { filmFrostGeneration++ }

    private fun dropFilmFrost() {
        filmFrostGeneration++
        selectionFilmFrost = null
        videoGridFrost = null
        filmFrost = null
        filmFrostOf = null
    }

    private val clipGlassDir by lazy { File(app.filesDir, "clip-glass").apply { mkdirs() } }

    /**
     * The grid's glass while the aerial wallpaper shows [clip][showClipGlass]: one for each film,
     * made once from the first frame taken of it ([keepClipGlass]) and kept on disk, so the grid
     * comes in on the same glass wherever the film stopped, and a film met again has it at once
     * (issue #727: a glass made where the film stopped came in seconds late, or changed in sight).
     */
    var clipGlass by mutableStateOf<Pair<String, ImageBitmap>?>(null); private set

    /** Shows [clip]'s glass if it has one: from memory, else from disk. */
    suspend fun showClipGlass(clip: String?) {
        if (clip == null) return
        clipGlass?.takeIf { it.first == clip }?.let {
            rememberSelectionFilmFrost(it.second, clip)
            return
        }
        val generation = selectionGeneration
        val file = File(clipGlassDir, "$clip.png")
        val bmp = withContext(Dispatchers.IO) { if (file.exists()) BitmapFactory.decodeFile(file.path) else null }
        if (bmp != null) {
            if (generation == selectionGeneration) publishClipGlass(clip, bmp) else bmp.recycle()
        }
    }

    /** [frame], a small frame of [clip], becomes its glass unless it has one already. */
    suspend fun keepClipGlass(clip: String, frame: Bitmap, showing: () -> String?) {
        if (clipGlass?.first == clip) return
        val generation = selectionGeneration
        val file = File(clipGlassDir, "$clip.png")
        val bmp = withContext(Dispatchers.IO) {
            // Older builds wrote directly to the final path. Recreate incomplete PNG files
            // from the current sample, and only expose a fully written replacement.
            if (file.isFile) BitmapFactory.decodeFile(file.path)?.let { return@withContext it }
            val started = System.nanoTime()
            val frost = Images.frost(frame)
            DiagLog.i("clip glass made in ${(System.nanoTime() - started) / 1_000_000} ms")
            runCatching { check(file.replaceWithOutput { frost.compress(Bitmap.CompressFormat.PNG, 100, it) }) }
                .onFailure { Log.w(TAG, "could not keep the clip's glass", it) }
            frost
        }
        if (generation == selectionGeneration && showing() == clip) publishClipGlass(clip, bmp)
        else bmp.recycle()
    }

    private fun publishClipGlass(clip: String, bitmap: Bitmap) {
        val image = bitmap.asImageBitmap()
        clipGlass = clip to image
        rememberSelectionFilmFrost(image, clip)
    }

    /** Puts back the glass from before [useLiveFrost] when the exact frame could not be had. */
    fun restoreFrost(before: ImageBitmap?) {
        if (selectedId == LIVE && before != null) frosted = before
    }

    private fun sourceCards() = sources.map { (id, name) ->
        Wallpaper(SOURCE_PREFIX + id, WallpaperKind.Source, name)
    }

    private fun publishCatalog(media: List<Wallpaper>) {
        loadingInitialCatalog = false
        items = media + sourceCards()
    }

    private fun readMediaCatalog(): List<Wallpaper> {
        val daily = readDailyIndex().map { Wallpaper("daily:${it.first}", WallpaperKind.Daily, it.second, it.third) }
        val builtins = Landscapes.scenes.map { Wallpaper(it, WallpaperKind.Builtin, Landscapes.installedTitle(it) ?: app.getString(Landscapes.title(it))) }
        val photos = (photoDir.listFiles { f -> f.extension == "jpg" && f.name != "bingrotation.jpg" } ?: emptyArray())
            .sortedByDescending { it.lastModified() }
            .map { Wallpaper("photo:${it.nameWithoutExtension}", WallpaperKind.Photo, app.getString(R.string.catalog_my_photo)) }
        val auto = Wallpaper(AUTO, WallpaperKind.Auto, app.getString(R.string.wallpaper_follow_app))
        val live = Wallpaper(LIVE, WallpaperKind.Live, app.getString(R.string.catalog_aerial))
        return listOf(live) + videoCards() + daily + builtins + photos + auto
    }

    private fun videoCards(): List<Wallpaper> {
        // All of them in turn, then each on its own (#762); the pickers show the first only for two or more.
        val films = ScreensaverVideos.all(app)
        return if (films.isEmpty()) emptyList() else
            listOf(Wallpaper(VIDEOS, WallpaperKind.Video, app.getString(R.string.catalog_video_rotation))) +
                films.map { Wallpaper(VIDEO_PREFIX + it.id, WallpaperKind.Video, it.title) }
    }

    // ---- daily photos ----

    private fun readDailyIndex(): List<Triple<String, String, String>> = runCatching {
        val arr = JSONArray(File(dailyDir, "index.json").readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Triple(o.getString("date"), o.getString("title"), o.getString("caption"))
        }.filter { File(dailyDir, it.first + ".jpg").exists() }
    }.getOrDefault(emptyList())

    private var lastDailyRefresh = 0L
    private var dailyFailed = false

    /**
     * Bing publishes one photo a day, at midnight in China; checking a few times a day is plenty,
     * plus once the day has turned (the date-change broadcast, or the first look after it), retried
     * every half hour until the new photo is out: a TV left on Home overnight kept yesterday's
     * photo for up to six hours (issue #286). A check that failed, usually because the TV was on
     * before its network was, is retried as soon as the network connects ([networkCameUp]), or
     * else a few minutes later (issue #129).
     */
    fun refreshDailyIfStale(networkCameUp: Boolean = false) {
        if (!started) return
        val since = System.currentTimeMillis() - lastDailyRefresh
        // A clock set back (a TV that booted ahead of the time) makes since negative: due as well.
        val due = since < 0 || since >= 6 * 60 * 60 * 1000L ||
            (dailyFailed && (networkCameUp || since >= 10 * 60 * 1000L)) ||
            (since >= DAILY_RETRY_MS && !hasTodaysDaily())
        if (due) scope.launch { refreshDaily() }
    }

    /**
     * Whether the newest photo on hand is still the current one. Bing's `startdate` is not the day
     * the photo is shown in China: the one up from 00:00 on the 20th (China time) is dated the 19th,
     * its `fullstartdate` 202611191600 being UTC (checked against cn.bing.com 2026-11-20). Compared
     * with China's date, today's photo never seemed to be there: the half-hourly retry ran all day,
     * and a Home coming back after midnight within half an hour of one did not look again, so the
     * new photo waited for the next round (Sony BRAVIA 2015, Android 7, issue #1630). The next photo
     * is due a day after the newest one's start; an index from before has no start and is fetched.
     */
    private fun hasTodaysDaily(): Boolean = runCatching {
        val arr = JSONArray(File(dailyDir, "index.json").readText())
        dailyIsCurrent((0 until arr.length()).map { arr.getJSONObject(it).optString("start") }, System.currentTimeMillis())
    }.getOrDefault(false)

    private var dailyRetry: Job? = null

    /** Looks again in half an hour while today's photo is not out; Home may stay up all night. */
    private fun retryDailyLater() {
        dailyRetry?.cancel()
        if (hasTodaysDaily()) return
        dailyRetry = scope.launch {
            kotlinx.coroutines.delay(DAILY_RETRY_MS)
            refreshDailyIfStale()
        }
    }

    suspend fun refreshDaily() {
        if (!dailyFetch.tryLock()) return
        try {
            lastDailyRefresh = System.currentTimeMillis()
            val update = withContext(Dispatchers.IO) {
                runCatching {
                    val market = if (Locale.getDefault().language == "zh") "zh-CN" else "en-US"
                    val path = "/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=$market"
                    val images = JSONObject(DailyImage.bytes(path, 256 * 1024).decodeToString()).getJSONArray("images")
                    val changed = DailyImage.updateDaily(dailyDir, images, market, "zh-CN",
                        screenW > 1920 || screenH > 1080, { prefs.getString("selected", null).orEmpty() })
                    val daily = readDailyIndex().map { Wallpaper("daily:${it.first}", WallpaperKind.Daily, it.second, it.third) }
                    changed to daily
                }.onFailure { Log.w(TAG, "daily photos unavailable", it) }.getOrNull()
            }
            dailyFailed = update == null
            retryDailyLater()
            if (update != null) {
                val (changed, daily) = update
                if (changed) synchronized(thumbs) {
                    pictureVersion++
                    thumbs.snapshot().keys.filter { it.startsWith("daily:") }.forEach(thumbs::remove)
                }
                // Merge only the daily section into the latest catalog. Never enumerate local
                // video metadata and sort the entire photo library on the UI thread here.
                if (loadingInitialCatalog) {
                    val media = withContext(Dispatchers.IO) { readMediaCatalog() }
                    if (loadingInitialCatalog) publishCatalog(media)
                }
                val current = items
                val prefix = current.takeWhile { it.kind == WallpaperKind.Live || it.kind == WallpaperKind.Video }
                val old = current.filter { it.kind == WallpaperKind.Daily }
                val stale = old.map { it.id } != daily.map { it.id }
                if (changed || stale) {
                    items = prefix + daily + current.drop(prefix.size).filterNot { it.kind == WallpaperKind.Daily }
                    if (selectedId.startsWith("daily:")) rebuildBackdrop()
                }
            }
        } finally {
            dailyFetch.unlock()
        }
    }

    // ---- uploads ----

    fun photoCredit(id: String): String? = runCatching {
        if (!id.matches(Regex("photo:[a-z0-9]+"))) return null
        val data = JSONObject((if (id == BING_ROTATION) File(app.filesDir, "online-bing-current.credit.json").takeIf { it.exists() } ?: File(photoDir, "bingrotation.credit.json") else File(photoDir, id.removePrefix("photo:") + ".credit.json")).takeIf { it.isFile }?.readText() ?: return null)
        listOf(data.optString("author"), data.optString("license"), data.optString("licenseUrl"), data.optString("page"))
            .filter { it.isNotBlank() }.joinToString(" · ")
    }.getOrNull()

    /** Stores an uploaded picture, downscaled to at most 2560 px wide, and returns its id. */
    suspend fun addPhoto(input: InputStream, credit: String? = null): String? = io.withLock {
        val generation = selectionGeneration
        val id = storeUpload(input, credit)
        if (id != null) publishUploads(id, generation)
        id
    }

    internal suspend fun addPhotos(files: List<File>): Int = io.withLock {
        val generation = selectionGeneration
        val ids = withContext(Dispatchers.IO) {
            files.mapNotNull { file ->
                try {
                    file.inputStream().use { storeUpload(it, null) }
                } catch (_: java.io.IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
        if (ids.isNotEmpty()) publishUploads(ids.singleOrNull()?.takeIf { files.size == 1 }, generation)
        ids.size
    }

    private suspend fun publishUploads(single: String?, generation: Long) {
        val catalog = withContext(Dispatchers.IO) { readMediaCatalog() }
        synchronized(thumbs) { thumbs.remove(ROTATE_PHOTOS) }
        publishCatalog(catalog)
        if (single != null && generation == selectionGeneration) select(single)
    }

    private suspend fun storeUpload(input: InputStream, credit: String?): String? =
        withContext(Dispatchers.IO) {
            val tmp = File.createTempFile("upload", ".bin", app.cacheDir)
            try {
                tmp.outputStream().use { input.copyTo(it) }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(tmp.path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                // Bound both dimensions: unusually tall photos must not exhaust the TV's heap.
                // EXIF rotation does not change the longest side.
                val orientation = Images.exifOrientation(tmp)
                val sample = uploadSampleSize(bounds.outWidth, bounds.outHeight)
                val decoded = BitmapFactory.decodeFile(tmp.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@withContext null
                val bmp = Images.upright(decoded, orientation)
                val name = try {
                    PhotoImport.store(photoDir) { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                } finally {
                    bmp.recycle()
                } ?: return@withContext null
                if (!credit.isNullOrBlank()) File(photoDir, "$name.credit.json").writeText(JSONObject().put("author", credit).put("page", "https://ygn-bing-wallpaper.pages.dev/").toString())
                "photo:$name"
            } finally {
                tmp.delete()
            }
        }

    internal fun beginBingRequest(explicit: Boolean = true): OnlineWallpaperRequests.Ticket? =
        bingRequests.begin(selectedId, selectionGeneration, explicit)

    internal fun finishBingRequest(request: OnlineWallpaperRequests.Ticket) = bingRequests.finish(request)
    internal fun contentRevision(id: String = selectedId): Long =
        when (id) {
            Landscapes.SEA, Landscapes.VINYL, Landscapes.BLOCKS, Landscapes.DUO, Landscapes.LETTER, Landscapes.FIRE -> sceneKey(id).toLong()
            BING_ROTATION -> prefs.getLong("online_bing_revision", 0)
            ROTATE_PHOTOS, LATEST_DAILY, VIDEOS -> prefs.getLong("group_shuffle_revision", 0)
            else -> 0
        }

    /** Replaces only our dedicated rotation file, leaving every user-uploaded photo untouched. */
    internal suspend fun storeBingRotation(bytes: ByteArray, credit: String, request: OnlineWallpaperRequests.Ticket, expectedGeneration: Int): Boolean =
        replaceBingCached(bytes, credit, request) { OnlineRotation.isBingGenerationCurrent(expectedGeneration) }

    /** Explicitly setting an online image keeps only one replaceable local cache file. */
    internal suspend fun applyBingCached(bytes: ByteArray, credit: String, request: OnlineWallpaperRequests.Ticket,
        wanted: () -> Boolean = { true }): Boolean = replaceBingCached(bytes, credit, request, wanted)

    private suspend fun replaceBingCached(bytes: ByteArray, credit: String, request: OnlineWallpaperRequests.Ticket, wanted: () -> Boolean) =
        publishBing(credit, request, wanted) { it.writeBytes(bytes) }

    internal suspend fun applyBingFile(source: File, credit: String, request: OnlineWallpaperRequests.Ticket, wanted: () -> Boolean) =
        publishBing(credit, request, wanted) { temp ->
            if (!source.renameTo(temp)) source.inputStream().use { input ->
                temp.outputStream().use { copyLimited(input, it, 32_000_000) }
            }
        }

    private suspend fun publishBing(credit: String, request: OnlineWallpaperRequests.Ticket, wanted: () -> Boolean,
        stage: (File) -> Unit): Boolean {
        fun current() = bingRequests.accepts(request, selectedId, selectionGeneration) && wanted()
        return io.withLock {
            if (!current()) return@withLock false
            val temp = File(app.filesDir, "online-bing-current.pending")
            val creditPart = File(app.filesDir, "online-bing-credit.pending")
            val creditFile = File(app.filesDir, "online-bing-current.credit.json")
            try {
                withContext(Dispatchers.IO) {
                    stage(temp)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(temp.path, bounds)
                    require(bounds.outWidth > 0 && bounds.outHeight > 0)
                    requireNotNull(Images.decodeCover(temp, 64, 64)).recycle()
                    creditPart.writeText(JSONObject().put("author", credit).put("page", "https://ygn-bing-wallpaper.pages.dev/").toString())
                }
                if (!current()) return@withLock false
                if (!temp.renameTo(onlineBingFile)) return@withLock false
                if (!creditPart.renameTo(creditFile)) creditFile.delete()
                pictureVersion++
                synchronized(thumbs) { thumbs.remove(BING_ROTATION) }
                // Publish browser cache keys only after obsolete in-memory thumbnails are gone.
                prefs.edit { putLong("online_bing_revision", prefs.getLong("online_bing_revision", 0) + 1) }
                // Same ID, new bytes: invalidate the render generation and bake even when the
                // filesystem timestamp has not advanced. Existing valid pixels remain until ready.
                bakedKey = null
                setSelection(BING_ROTATION, refresh = true)
                true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "could not cache the Bing wallpaper", e)
                false
            } finally {
                temp.delete()
                creditPart.delete()
            }
        }
    }

    suspend fun deletePhoto(id: String): Boolean = io.withLock {
        // Never turn an arbitrary phone-supplied id into a path (#57).
        val photo = items.firstOrNull { it.id == id && it.kind == WallpaperKind.Photo && id.startsWith("photo:") }
            ?: return@withLock false
        val file = fileFor(photo) ?: return@withLock false
        val another = items.any { it.kind == WallpaperKind.Photo && it.id != id }
        removeMedia(id, ROTATE_PHOTOS, another, AUTO, unlink = {
            if (!file.isFile || !file.delete()) false else {
                runCatching { File(photoDir, id.removePrefix("photo:") + ".credit.json").delete() }
                true
            }
        }) {
            synchronized(thumbs) { pictureVersion++; thumbs.remove(id); thumbs.remove(ROTATE_PHOTOS) }
            items = items.filterNot { it.id == id }
            if (selectedId == ROTATE_PHOTOS) rebuildBackdrop()
        }
    }
}

/** A generic slot such as LIVE can point to a different film without changing its wallpaper ID. */
internal fun matchesWallpaperFilm(wallpaper: String, aerial: String?, film: String?): Boolean {
    if (film.isNullOrEmpty()) return false
    return when {
        wallpaper == Wallpapers.LIVE -> aerial == null || aerial == film
        wallpaper == Wallpapers.VIDEOS -> true
        wallpaper.startsWith(Wallpapers.VIDEO_PREFIX) -> wallpaper.removePrefix(Wallpapers.VIDEO_PREFIX) == film
        else -> false
    }
}
