package app.orchard.tv.wallpaper

import app.orchard.tv.system.CompatibleHttp
import app.orchard.tv.system.DiagLog

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import java.io.File
import app.orchard.tv.system.ResourceBudget

/** Best-effort wallpaper rotation while the launcher process is alive; checks again on restart. */
object OnlineRotation {
    private const val BASE = "https://ygn-bing-wallpaper.pages.dev/"
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs by lazy { app.getSharedPreferences("online_wallpaper_rotation", Context.MODE_PRIVATE) }
    var bingMinutes by mutableIntStateOf(0); private set
    var videoMinutes by mutableIntStateOf(0); private set
    var localVideoMinutes by mutableIntStateOf(0); private set
    var localVideoOrder by mutableIntStateOf(LocalVideoOrder.DEFAULT); private set
    val localVideoRandom get() = localVideoOrder == LocalVideoOrder.RANDOM
    var bingStatus by mutableStateOf(BingRotationStatus.Idle); private set
    private var generation = 0
    private var running: Job? = null
    private var timer: Job? = null
    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true; app = context.applicationContext
        CompatibleHttp.init(app)
        bingMinutes = prefs.getInt("bing_minutes", 0).coerceIn(-1, 10080)
        videoMinutes = if (Wallpapers.videoEnabled) prefs.getInt("video_minutes", 0).coerceIn(-1, 10080) else 0
        localVideoMinutes = if (Wallpapers.videoEnabled) prefs.getInt("local_video_minutes", 0).coerceIn(-1, 10080) else 0
        // A later explicit 5.x selection supersedes the retired 4.5 filename preference.
        val stored = prefs.all
        localVideoOrder = LocalVideoOrder.decode(stored["local_video_order"] as? Int,
            stored["local_video_random"] as? Boolean, stored["local_video_by_name"] == true)
        scheduleTimer(checkImmediately = true)
    }

    private fun scheduleTimer(checkImmediately: Boolean = false) {
        if (bingMinutes <= 0 && videoMinutes <= 0 && localVideoMinutes <= 0) {
            timer?.cancel()
            timer = null
            return
        }
        timer?.cancel()
        timer = scope.launch {
            // Switching wallpaper or changing the interval must wake a previously idle timer.
            androidx.compose.runtime.snapshotFlow { Wallpapers.selectedId }.collectLatest { selected ->
                var checkNow = checkImmediately
                while (true) {
                    val now = System.currentTimeMillis()
                    val wait = nextRotationDelay(now,
                        prefs.getLong("bing_next", 0).takeIf { bingMinutes > 0 && selected == prefs.getString("bing_target", null) },
                        prefs.getLong("video_next", 0).takeIf { videoMinutes > 0 && selected == Wallpapers.LIVE },
                        prefs.getLong("local_video_next", 0).takeIf { localVideoMinutes > 0 && selected.startsWith(Wallpapers.VIDEO_PREFIX) })
                        ?: return@collectLatest
                    if (!checkNow || wait > 0) delay(if (wait > 0) wait else 30_000L)
                    checkNow = false
                    try { checkDue() } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { Log.w("OnlineRotation", "rotation check failed", e) }
                }
            }
        }
    }

    fun clockChanged() { if (initialized) scheduleTimer(checkImmediately = true) }

    fun chooseBingMinutes(minutes: Int, category: String) {
        bingMinutes = minutes.coerceIn(-1, 10080); generation++; running?.cancel()
        val target = Wallpapers.selectedId
        bingStatus = if (bingMinutes != 0) BingRotationStatus.Loading else BingRotationStatus.Idle
        prefs.edit {
            putInt("bing_minutes", bingMinutes); putString("bing_category", category)
            if (bingMinutes != 0) putString("bing_target", target)
            putLong("bing_next", if (bingMinutes != 0) System.currentTimeMillis() else 0L)
        }
        scheduleTimer()
        if (bingMinutes != 0) {
            val expected = generation
            scope.launch { if (isBingGenerationCurrent(expected)) checkDue(applyBingNow = true) }
        }
    }
    // Do not run chooseVideoMinutes(0) here: that can select a film and cancel a photo request.
    fun stopVideoTimers() {
        if (!initialized) return
        videoMinutes = 0
        localVideoMinutes = 0
        prefs.edit {
            remove("video_minutes"); remove("video_next")
            remove("local_video_minutes"); remove("local_video_next")
        }
        scheduleTimer()
    }

    fun chooseVideoMinutes(minutes: Int) {
        if (!Wallpapers.videoEnabled) return
        videoMinutes = minutes.coerceIn(-1, 10080); generation++; running?.cancel()
        if (bingStatus == BingRotationStatus.Loading) bingStatus = BingRotationStatus.Idle
        prefs.edit { putInt("video_minutes", videoMinutes); putLong("video_next", next(videoMinutes)) }
        scheduleTimer()
        val films = Aerials.all(app)
        if (videoMinutes != 0 && films.isNotEmpty()) {
            val current = if (Wallpapers.selectedId == Wallpapers.LIVE) films.indexOfFirst { it.id == Wallpapers.selectedAerialId } else -1
            Wallpapers.chooseAerial(films[randomOnlineIndex(current, films.size)].id)
        } else if (videoMinutes == 0 && Wallpapers.selectedId == Wallpapers.LIVE && Wallpapers.selectedAerialId == null) {
            films.firstOrNull()?.let { Wallpapers.chooseAerial(it.id) }
        }
    }
    /** Called only after an explicit user download succeeds. */
    fun markBingApplied(id: String, category: String?, date: String) {
        generation++; running?.cancel()
        bingStatus = if (bingMinutes != 0) BingRotationStatus.Started else BingRotationStatus.Idle
        prefs.edit {
            putString("bing_target", id)
            if (category != null) putString("bing_category", category)
            putString("bing_last_date", date); putLong("bing_next", next(bingMinutes))
        }
        scheduleTimer()
    }
    fun isBingGenerationCurrent(expected: Int): Boolean = initialized && expected == generation && bingMinutes != 0
    fun markVideoApplied() {
        prefs.edit { putLong("video_next", next(videoMinutes)) }
        scheduleTimer()
    }

    fun chooseLocalVideoOrder(order: Int) {
        if (order !in LocalVideoOrder.DEFAULT..LocalVideoOrder.FILENAME || order == localVideoOrder) return
        localVideoOrder = order
        prefs.edit {
            putInt("local_video_order", order)
            putBoolean("local_video_random", order == LocalVideoOrder.RANDOM)
            putBoolean("local_video_by_name", order == LocalVideoOrder.FILENAME)
        }
        Wallpapers.refreshLocalVideoOrder()
    }

    fun chooseLocalVideoMinutes(minutes: Int) {
        if (!Wallpapers.videoEnabled) return
        val videos = Wallpapers.orderedItems.filter { it.id.startsWith(Wallpapers.VIDEO_PREFIX) }
        if (minutes != 0 && videos.isEmpty()) return
        localVideoMinutes = minutes.coerceIn(-1, 10080)
        prefs.edit { putInt("local_video_minutes", localVideoMinutes); putLong("local_video_next", next(localVideoMinutes)) }
        if (localVideoMinutes != 0) {
            val current = if (Wallpapers.selectedId == Wallpapers.VIDEOS) Wallpapers.videoSpot()?.first?.let { Wallpapers.VIDEO_PREFIX + it }
                else Wallpapers.selectedId
            Wallpapers.select(videos.firstOrNull { it.id == current }?.id ?: videos.first().id)
        }
        scheduleTimer()
    }

    fun markLocalVideoApplied() {
        if (initialized && localVideoMinutes > 0) prefs.edit { putLong("local_video_next", next(localVideoMinutes)) }
    }

    /** The currently displayed online photo can change even when its rotation timer is off. */
    internal suspend fun shuffleCurrentPhoto(
        fetch: ((String, String, Boolean, () -> Unit) -> Triple<ByteArray, String, String>)? = null,
    ): Boolean {
        val ticket = Wallpapers.beginBingRequest() ?: return false
        val expectedGeneration = generation
        val category = prefs.getString("bing_category", "").orEmpty()
        val last = prefs.getString("bing_last_date", "").orEmpty()
        val part = rotationPart()
        try {
            val image = kotlinx.coroutines.withTimeoutOrNull(18_000L) {
                withContext(Dispatchers.IO) {
                    val operation = kotlinx.coroutines.currentCoroutineContext()
                    val check = { operation.ensureActive() }
                    if (fetch == null) nextFile(category, last, false, part, check)
                    else fetch(category, last, false, check).let {
                        part.writeBytes(it.first)
                        Triple(part, it.second, it.third)
                    }
                }
            } ?: return false
            if (image.third == last) return false
            val applied = Wallpapers.applyBingFile(image.first, image.second, ticket) { generation == expectedGeneration }
            if (!applied) return false
            markBingApplied(Wallpapers.BING_ROTATION, category, image.third)
            return true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            Log.w("OnlineRotation", "Could not shuffle online photo", e)
            return false
        } finally { part.delete(); Wallpapers.finishBingRequest(ticket) }
    }
    private fun next(minutes: Int) = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L

    /** Set only when launching an external app, not when opening a Compose panel. */
    fun noteExternalAppOpened() { if (initialized) prefs.edit { putBoolean("return_pending", true) } }
    fun cancelExternalReturn() { if (initialized) prefs.edit { putBoolean("return_pending", false) } }
    fun onHomeReturned() {
        if (!initialized) return
        val external = prefs.getBoolean("return_pending", false)
        // Coroutine delays use uptime; the TV may have slept past a wall-clock deadline.
        if (!external) {
            scheduleTimer(checkImmediately = true)
            return
        }
        cancelExternalReturn()
        Wallpapers.rotateLocalPhotosOnReturn()
        scope.launch {
            try { checkDue(returnedHome = true) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Log.w("OnlineRotation", "return check failed", e) }
            finally { scheduleTimer() }
        }
    }

    private suspend fun checkDue(returnedHome: Boolean = false, applyBingNow: Boolean = false) {
        val now = System.currentTimeMillis()
        val target = prefs.getString("bing_target", null)
        val nextBing = prefs.getLong("bing_next", 0)
        if (rotationDue(bingMinutes, nextBing, now, returnedHome, applyBingNow) && target != null && Wallpapers.selectedId == target && running?.isActive != true) {
            val expectedGeneration = generation
            val category = prefs.getString("bing_category", "").orEmpty()
            val lastDate = prefs.getString("bing_last_date", "").orEmpty()
            bingStatus = BingRotationStatus.Loading
            running = scope.launch {
                val request = Wallpapers.beginBingRequest(explicit = false)
                    ?: run { bingStatus = BingRotationStatus.Idle; return@launch }
                val part = rotationPart()
                try {
                    val result = withContext(Dispatchers.IO) {
                        val operation = kotlinx.coroutines.currentCoroutineContext()
                        try {
                            nextFile(category, lastDate, ResourceBudget.current != ResourceBudget.SMALL, part) {
                                operation.ensureActive()
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (e: Exception) {
                            Log.w("OnlineRotation", "unable to obtain a random image", e)
                            null
                        }
                    }
                    if (expectedGeneration != generation || bingMinutes == 0 || Wallpapers.selectedId != target) {
                        if (expectedGeneration == generation) bingStatus = BingRotationStatus.Idle
                        return@launch
                    }
                    if (result != null && Wallpapers.applyBingFile(result.first, result.second, request) { isBingGenerationCurrent(expectedGeneration) }) {
                        prefs.edit { putString("bing_target", Wallpapers.BING_ROTATION); putString("bing_last_date", result.third); putLong("bing_next", next(bingMinutes)) }
                        bingStatus = BingRotationStatus.Started
                    } else if (expectedGeneration == generation && bingMinutes != 0 && Wallpapers.selectedId == target) {
                        bingStatus = BingRotationStatus.Failed
                        prefs.edit { putLong("bing_next", System.currentTimeMillis() + 5 * 60_000L) }
                    }
                } finally { part.delete(); Wallpapers.finishBingRequest(request) }
            }
        }
        val dueVideo = prefs.getLong("video_next", 0)
        if (Wallpapers.videoEnabled && Wallpapers.selectedId == Wallpapers.LIVE &&
            rotationDue(videoMinutes, dueVideo, now, returnedHome)) {
            val films = Aerials.all(app)
            if (films.isNotEmpty()) {
                val current = films.indexOfFirst { it.id == Wallpapers.selectedAerialId }
                Wallpapers.chooseAerial(films[randomOnlineIndex(current, films.size)].id)
            }
            prefs.edit { putLong("video_next", next(videoMinutes)) }
        }
        if (Wallpapers.selectedId.startsWith(Wallpapers.VIDEO_PREFIX) &&
            rotationDue(localVideoMinutes, prefs.getLong("local_video_next", 0), now, returnedHome)) {
            val current = Wallpapers.selectedId
            val videos = Wallpapers.orderedItems.filter { it.id.startsWith(Wallpapers.VIDEO_PREFIX) }
            if (videos.isNotEmpty()) {
                val index = videos.indexOfFirst { it.id == current }
                val next = if (localVideoRandom) randomOnlineIndex(index, videos.size) else (index + 1) % videos.size
                if (videos[next].id != current) Wallpapers.select(videos[next].id)
            }
            markLocalVideoApplied()
        }
    }

    /** Independent saver fetch: does not select a desktop wallpaper or add to local photos. */
    suspend fun saverPhoto(lastDate: String): Triple<ByteArray, String, String> = withContext(Dispatchers.IO) {
        val coroutine = kotlinx.coroutines.currentCoroutineContext()
        try {
            fetchNext("", lastDate, false, { coroutine.ensureActive() }) { url, limit ->
                val bytes = get(url, limit) { coroutine.ensureActive() }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0)
                bytes
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            coroutine.ensureActive()
            DiagLog.i("Bing saver archive: ${e.javaClass.simpleName}; trying Bing daily")
            bingDailyPhoto(lastDate) { url, limit -> get(url, limit) { coroutine.ensureActive() } }
        }
    }

    // Give each request its own file. A cancelled older rotation must never delete a newer one.
    private val fileSerial = java.util.concurrent.atomic.AtomicLong()
    private fun rotationPart() = File(app.cacheDir, "halo-rotation-${fileSerial.incrementAndGet()}.part")

    private fun nextFile(category: String, last: String, uhd: Boolean, part: File, check: () -> Unit) =
        fetchNext(category, last, uhd, check) { url, limit ->
            part.outputStream().use { PhoneOnlineLibrary.download(url, limit, it, check) }
            check()
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(part.path, bounds)
            require(bounds.outWidth in 1..16384 && bounds.outHeight in 1..16384)
            part
        }

    private fun get(address: String, maxBytes: Int, checkActive: () -> Unit): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        PhoneOnlineLibrary.download(address, maxBytes, out, checkActive)
        return out.toByteArray()
    }

    private fun <T> fetchNext(category: String, last: String, preferUhd: Boolean, checkActive: () -> Unit,
        download: (String, Int) -> T): Triple<T, String, String> {
        val index = PhoneOnlineLibrary.index(app) { get(BASE + "data/index.json", 4_000_000, checkActive) }
        checkActive()
        // parseIndex has already validated the date and removed duplicate rows.
        val candidates = ArrayList<org.json.JSONObject>()
        for (i in 0 until index.length()) {
            val row = index.getJSONObject(i)
            if (category.isEmpty() || row.optString("category") == category) candidates.add(row)
        }
        require(candidates.isNotEmpty())
        // Old Bing images can expire. Try other random entries before reporting a network error.
        if (candidates.size > 1) {
            val skip = candidates.indexOfFirst { it.optString("date") == last }
            if (skip >= 0) candidates.removeAt(skip)
        }
        candidates.shuffle()
        val pool = candidates.take(if (preferUhd) 8 else 3)
        var failure: Exception? = null
        for (choice in pool) {
            try {
                val date = choice.getString("date")
                checkActive()
                val entry = PhoneOnlineLibrary.original(date)
                checkActive()
                val url = entry.getString("url")
                val image = if (preferUhd && entry.optBoolean("uhd") && "_1920x1080.jpg" in url) {
                    try { download(url.replace("_1920x1080.jpg", "_UHD.jpg"), 32_000_000) }
                    catch (e: Exception) {
                        if (e is CancellationException || e is InterruptedException) throw e
                        checkActive()
                        download(url, 16_000_000)
                    }
                } else download(url, 16_000_000)
                return Triple(image, choice.optString("copyright"), date)
            } catch (e: Exception) {
                if (e is CancellationException || e is InterruptedException) throw e
                failure = e
                Log.w("OnlineRotation", "skipped unavailable archive entry ${choice.optString("date")}", e)
            }
        }
        throw failure ?: IllegalStateException("No available images")
    }

}

enum class BingRotationStatus { Idle, Loading, Started, Failed }

// Stable for every reader of one playlist, including the poster and the screensaver.
internal fun <T> orderLocalVideos(videos: List<T>, shuffle: Boolean, seed: Long): List<T> =
    if (!shuffle || videos.size < 2) videos else videos.shuffled(kotlin.random.Random(seed))

/** Uniform random index, avoiding immediate repeats when alternatives exist. */
internal fun randomOnlineIndex(current: Int, count: Int, random: kotlin.random.Random = kotlin.random.Random.Default): Int {
    require(count > 0)
    if (count == 1) return 0
    if (current !in 0 until count) return random.nextInt(count)
    val candidate = random.nextInt(count - 1)
    return if (candidate >= current) candidate + 1 else candidate
}
