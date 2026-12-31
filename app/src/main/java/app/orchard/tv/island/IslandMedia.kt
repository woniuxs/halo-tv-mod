package app.orchard.tv.island

import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import app.orchard.tv.system.ResourceBudget
import android.graphics.Canvas
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.content.pm.ApplicationInfo
import android.view.KeyEvent
import android.os.Looper
import android.provider.Settings
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import app.orchard.tv.R
import app.orchard.tv.guard.GuardHealth
import app.orchard.tv.guard.RevivalListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

private const val NotificationListeners = "enabled_notification_listeners"
private const val ArtPixels = 128

private fun listenerComponent(context: Context) = ComponentName(context, RevivalListener::class.java)

internal fun islandNotificationAccess(context: Context): Boolean = GuardHealth.listenerAllowed(context)

/** Snapshot for settings only. No cover decode, session callbacks or controller retention. */
internal fun islandHasControls(context: Context, sources: Set<String>): Boolean? = runCatching {
    val service = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        ?: return@runCatching null
    service.getActiveSessions(listenerComponent(context)).any { player ->
        val pkg = player.packageName
        if (pkg == context.packageName || sources.isNotEmpty() && pkg !in sources) return@any false
        val playback = player.playbackState ?: return@any false
        if (playback.actions == 0L && !qqMusic(pkg)) return@any false
        islandMusicSource(pkg, context.packageName, sources) {
            player.playbackInfo?.audioAttributes?.contentType == android.media.AudioAttributes.CONTENT_TYPE_MUSIC ||
                Build.VERSION.SDK_INT >= 26 && context.packageManager.getApplicationInfo(pkg, 0).category == ApplicationInfo.CATEGORY_AUDIO
        }
    }
}.getOrNull()

internal fun observeIslandAccess(context: Context, handler: Handler = Handler(Looper.getMainLooper()), onChange: () -> Unit): () -> Unit {
    val resolver = context.contentResolver
    val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = onChange()
    }
    val registered = runCatching {
        resolver.registerContentObserver(Settings.Secure.getUriFor(NotificationListeners), false, observer)
    }.isSuccess
    return { if (registered) runCatching { resolver.unregisterContentObserver(observer) } }
}

internal data class IslandTrack(
    val controller: MediaController,
    val source: String,
    val title: String,
    val revision: Long,
    val playing: Boolean,
    val actions: Long,
    val hasCurrentTitle: Boolean,
    val artist: String? = null,
    val controllable: Boolean = true,
    val appLabel: String = "",
) {
    fun can(command: MusicCommand): Boolean =
        controllable && command.available(actions, playing, qqMusic(source))
}

internal fun List<IslandTrack>.forIsland(expanded: MediaSession.Token?): IslandTrack? =
    expanded?.let { token -> firstOrNull { it.controller.sessionToken == token } }
        ?: firstOrNull { it.playing && it.hasCurrentTitle }
        ?: firstOrNull { it.hasCurrentTitle && it.can(MusicCommand.Play) }

private fun MediaMetadata.firstText(vararg keys: String): String? =
    keys.firstNotNullOfOrNull { getText(it)?.toString()?.trim()?.takeIf(String::isNotEmpty) }?.take(220)

private fun MediaMetadata.explicitTitle(): String? =
    firstText(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)

private fun MediaMetadata.trackTitle(): String? =
    explicitTitle() ?: description.title?.toString()?.trim()?.takeIf(String::isNotEmpty)?.take(220)

private fun MediaMetadata.trackArtist(): String? =
    firstText(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
        MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_AUTHOR)

// Album art may arrive after the title. A display icon is often just the app logo.
private val coverKeys = arrayOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART)
private val coverUris = arrayOf(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI)
private fun MediaMetadata.cover(key: String) = runCatching { getBitmap(key)?.takeUnless { it.isRecycled } }.getOrNull()

// Never follow network or file URLs, cross-user paths, or unrelated content providers.
// Decode one bounded, downsampled thumbnail off the main thread.
private fun localCover(context: Context, source: String, value: String?, pixels: Int = ArtPixels): Bitmap? = runCatching {
    val uri = android.net.Uri.parse(value?.takeIf { it.length in 1..2048 } ?: return null)
    val authority = uri.authority ?: return null
    if ('@' in authority) return null
    when (uri.scheme) {
        "content" -> if (context.packageManager.resolveContentProvider(authority, 0)?.packageName != source) return null
        "android.resource" -> if (authority != source) return null
        else -> return null
    }
    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16384)
        while (true) {
            val count = stream.read(buffer)
            if (count <= 0) break
            if (output.size() + count > 2097152) return null
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    } ?: return null
    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    val side = maxOf(opts.outWidth, opts.outHeight)
    if (side !in 1..8192) return null
    opts.inJustDecodeBounds = false
    opts.inSampleSize = Integer.highestOneBit((side / pixels).coerceAtLeast(1))
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}.getOrNull()

private const val MUSIC_INTENT = -2

private val musicPackageFamilies = setOf("com.tencent.qqmusic", "com.tencent.qqmusictv", "com.netease.cloudmusic",
    "com.kugou.android", "com.kugou.tv", "cn.kuwo", "com.spotify", "com.apple.android.music",
    "com.dangbei.dbmusic", "com.tencent.karaoketv", "cn.jmake.karaoke.box.open",
    "com.luna.music", "com.huawei.music", "com.miui.player",
    "com.google.android.apps.youtube.music", "com.maxmpz.audioplayer",
    "com.tencent.qqmusiclite", "com.tencent.qqmusiccar", "com.tencent.karaoke", "cn.toside.music.mobile",
    "com.android.music", "com.sonyericsson.music", "com.sec.android.app.music", "com.android.bbkmusic",
    "com.oppo.music", "com.coloros.music", "com.heytap.music", "com.meizu.media.music",
    "com.google.android.music", "com.amazon.mp3", "com.aspiro.tidal", "deezer.android.app",
    "com.foobar2000.foobar2000", "com.neutroncode.mp", "com.aimp.player", "com.zionhuang.music",
    "it.fast4x.rimusic", "com.metrolist.music")

internal fun islandMusicSource(pkg: String, own: String, chosen: Set<String>, categorizedAudio: () -> Boolean): Boolean {
    if (pkg == own) return false
    if (chosen.isNotEmpty()) return pkg in chosen
    return musicPackageFamilies.any { pkg == it || pkg.startsWith("$it.") } || categorizedAudio()
}

internal fun qqMusic(pkg: String): Boolean = pkg == "com.tencent.qqmusic" || pkg == "com.tencent.qqmusictv" ||
    pkg.startsWith("com.tencent.qqmusic.") || pkg.startsWith("com.tencent.qqmusictv.")

// A single title can be a video. Require two independent music fields or explicit music audio.
internal fun musicEvidence(metadata: MediaMetadata?, contentType: Int): Boolean {
    if (contentType == android.media.AudioAttributes.CONTENT_TYPE_MOVIE ||
        contentType == android.media.AudioAttributes.CONTENT_TYPE_SPEECH) return false
    if (contentType == android.media.AudioAttributes.CONTENT_TYPE_MUSIC) return true
    if (metadata?.trackTitle() == null) return false
    val credit = metadata.firstText(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
    return credit != null && (metadata.firstText(MediaMetadata.METADATA_KEY_ALBUM,
        MediaMetadata.METADATA_KEY_GENRE) != null || metadata.getLong(MediaMetadata.METADATA_KEY_TRACK_NUMBER) > 0 ||
        metadata.getLong(MediaMetadata.METADATA_KEY_DISC_NUMBER) > 0 ||
        metadata.firstText(MediaMetadata.METADATA_KEY_ALBUM_ART_URI) != null)
}

/** Observe controllers from the chosen apps in the system's session priority order. */
internal fun islandTracks(
    context: Context,
    sources: Set<String>,
    callbackHandler: Handler? = null,
    saverTextOnly: Boolean = false,
) = callbackFlow<List<IslandTrack>> {
    val sessions = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
    if (sessions == null) {
        close()
        return@callbackFlow
    }
    val thread = if (callbackHandler == null) android.os.HandlerThread("Halo-island-media").apply { start() } else null
    val handler = callbackHandler ?: Handler(checkNotNull(thread).looper)
    fun dispatch(work: () -> Unit) {
        if (Looper.myLooper() == handler.looper) work() else handler.post(work)
    }
    val component = listenerComponent(context)
    val observed = LinkedHashMap<MediaSession.Token, IslandSession>()
    val categories = HashMap<String, Int>()
    var subscribed = false
    var closed = false
    var last = emptyList<IslandTrack>()

    fun publish() {
        val next = observed.values.mapNotNull { it.track() }
        if (next != last) {
            last = next
            trySend(next)
        }
    }

    fun replace(controllers: List<MediaController>) {
        val previous = LinkedHashMap(observed)
        observed.clear()
        for (controller in controllers) {
            // A session can disappear while its package name is still being resolved.
            val pkg = runCatching { controller.packageName }.getOrNull()?.takeIf(String::isNotBlank) ?: continue
            if (pkg == context.packageName || (sources.isNotEmpty() && pkg !in sources)) continue
            val category = categories.getOrPut(pkg) {
                val pm = context.packageManager
                val declared = if (Build.VERSION.SDK_INT >= 26) runCatching {
                    pm.getApplicationInfo(pkg, 0).category
                }.getOrDefault(-1) else -1
                // Only resolve an active session's package, once per observer. Some older players
                // declare APP_MUSIC without ApplicationInfo.category. Never promote video this way.
                if (declared != -1 || sources.isNotEmpty()) declared else runCatching {
                    val music = android.content.Intent(android.content.Intent.ACTION_MAIN)
                        .addCategory(android.content.Intent.CATEGORY_APP_MUSIC).setPackage(pkg)
                    if (pm.queryIntentActivities(music, 0).any { it.activityInfo?.packageName == pkg })
                        MUSIC_INTENT else declared
                }.getOrDefault(declared)
            }
            val selected = islandMusicSource(pkg, context.packageName, sources) { category == MUSIC_INTENT || category == ApplicationInfo.CATEGORY_AUDIO }
            if (!selected && category == ApplicationInfo.CATEGORY_VIDEO) continue
            val token = controller.sessionToken
            if (token in observed) continue
            val session = previous.remove(token) ?: IslandSession(
                controller, pkg, if (saverTextOnly) "" else musicLabel(context, pkg), selected, saverTextOnly, ::publish,
            ) {
                observed.remove(token)?.dispose()
                publish()
            }.takeIf { it.start(handler) }
            if (session != null) observed[token] = session
        }
        previous.values.forEach(IslandSession::dispose)
        publish()
    }

    val activeChanged = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        if (subscribed && islandNotificationAccess(context)) replace(controllers.orEmpty())
        else replace(emptyList())
    }

    fun detach() {
        if (subscribed) runCatching { sessions.removeOnActiveSessionsChangedListener(activeChanged) }
        subscribed = false
        replace(emptyList())
    }

    fun refresh() {
        // A ContentObserver notification may already be queued when the screen is dismissed.
        if (closed) return
        if (!islandNotificationAccess(context)) {
            detach()
            return
        }
        runCatching {
            if (!subscribed) {
                sessions.addOnActiveSessionsChangedListener(activeChanged, component, handler)
                subscribed = true
            }
            replace(sessions.getActiveSessions(component))
        }.onFailure { detach() }
    }

    var unsubscribe: (() -> Unit)? = null
    dispatch {
        unsubscribe = observeIslandAccess(context, handler, ::refresh)
        refresh()
    }
    awaitClose {
        dispatch {
            closed = true
            unsubscribe?.invoke()
            detach()
            thread?.quitSafely()
        }
    }
}

private fun musicLabel(context: Context, pkg: String) = runCatching {
    context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString().take(220)
}.getOrNull()?.takeIf(String::isNotBlank) ?: context.getString(R.string.island_music)

private class IslandSession(
    private val controller: MediaController,
    private val source: String,
    private val fallbackTitle: String,
    private val knownAudio: Boolean,
    private val saverTextOnly: Boolean,
    private val changed: () -> Unit,
    private val destroyed: () -> Unit,
) : MediaController.Callback() {
    private var active = false
    private var identified = knownAudio
    private var contentType = android.media.AudioAttributes.CONTENT_TYPE_UNKNOWN
    private var state = PlaybackState.STATE_NONE
    private var actions = 0L
    private var title: String? = null
    private var artist: String? = null
    private var hasCurrentTitle = false
    private var revision = 0L
    private var artworkKey: String? = null

    fun start(handler: Handler): Boolean = runCatching {
        controller.registerCallback(this, handler)
        active = true
        if (!knownAudio) contentType = runCatching { controller.playbackInfo?.audioAttributes?.contentType }.getOrNull() ?: 0
        val playback = controller.playbackState
        state = playback?.state ?: PlaybackState.STATE_NONE
        actions = playback?.actions ?: 0L
        if (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_PAUSED) updateMetadata(controller.metadata)
    }.onFailure { dispose() }.isSuccess

    fun dispose() {
        if (active) runCatching { controller.unregisterCallback(this) }
        active = false
        title = null
    }

    fun track(): IslandTrack? {
        if (!identified) return null
        val playing = state == PlaybackState.STATE_PLAYING
        if (saverTextOnly && (!playing || !hasCurrentTitle)) return null
        if (state == PlaybackState.STATE_NONE || state == PlaybackState.STATE_STOPPED || state == PlaybackState.STATE_ERROR) return null
        // A player may buffer or skip for a moment. Keep its window, but issue no commands then.
        val stable = playing || state == PlaybackState.STATE_PAUSED
        val displayTitle = title ?: fallbackTitle.takeIf { stable } ?: return null
        return IslandTrack(controller, source, displayTitle, revision, playing, if (stable) actions else 0L,
            hasCurrentTitle || title == null, artist?.takeUnless { it == displayTitle }, stable, fallbackTitle)
    }

    override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) {
        if (!active || knownAudio) return
        contentType = info.audioAttributes.contentType
        updateMetadata(runCatching { controller.metadata }.getOrNull())
        changed()
    }

    private fun updateMetadata(metadata: MediaMetadata?) {
        identified = knownAudio || runCatching { musicEvidence(metadata, contentType) }.getOrDefault(false)
        // MediaDescription may fill its title with the artist or album if the title is blank.
        val next = runCatching {
            if (saverTextOnly) metadata?.explicitTitle() else metadata?.trackTitle()
        }.getOrNull()
        hasCurrentTitle = next != null
        artist = runCatching { metadata?.trackArtist() }.getOrNull()
        // No sleeve, fallback app label or artwork revision tracking on the clock.
        if (saverTextOnly) {
            title = next
            return
        }
        if (next != null || title == null) {
            val identity = runCatching {
                val key = metadata?.let { listOf(MediaMetadata.METADATA_KEY_MEDIA_ID, MediaMetadata.METADATA_KEY_ALBUM,
                    MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                    .joinToString("|") { field -> it.getString(field).orEmpty() } }
                key.orEmpty() + "|" + artist + "|" +
                    (coverKeys + MediaMetadata.METADATA_KEY_DISPLAY_ICON).joinToString("|") {
                        metadata?.cover(it)?.generationId.toString()
                    }
            }.getOrNull()
            if (next != title || identity != artworkKey) revision++
            title = next
            artworkKey = identity
        }
    }

    override fun onPlaybackStateChanged(state: PlaybackState?) {
        if (!active) return
        val next = state?.state ?: PlaybackState.STATE_NONE
        val supported = state?.actions ?: 0L
        if (this.state == next && actions == supported) return
        val wasStable = this.state == PlaybackState.STATE_PLAYING || this.state == PlaybackState.STATE_PAUSED
        this.state = next
        actions = supported
        // Some sessions publish the next song during a skip without delivering a metadata
        // callback. Re-read once when playback settles, never on position-only updates.
        if ((next == PlaybackState.STATE_PLAYING || next == PlaybackState.STATE_PAUSED) &&
            (!wasStable || !hasCurrentTitle || title == null)) {
            runCatching { controller.metadata }.getOrNull()?.let(::updateMetadata)
        }
        if (next == PlaybackState.STATE_STOPPED || next == PlaybackState.STATE_NONE || next == PlaybackState.STATE_ERROR) {
            title = null
            artist = null
            artworkKey = null
            hasCurrentTitle = false
        }
        changed()
    }

    override fun onMetadataChanged(metadata: MediaMetadata?) {
        if (active && (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_PAUSED || title != null)) {
            updateMetadata(metadata)
            changed()
        }
    }

    override fun onSessionDestroyed() {
        if (active) destroyed()
    }
}

internal enum class MusicCommand(val action: Long, @androidx.annotation.StringRes val label: Int, val keyCode: Int) {
    Previous(PlaybackState.ACTION_SKIP_TO_PREVIOUS, R.string.island_media_previous, KeyEvent.KEYCODE_MEDIA_PREVIOUS),
    Pause(PlaybackState.ACTION_PAUSE, R.string.island_media_pause, KeyEvent.KEYCODE_MEDIA_PAUSE),
    Play(PlaybackState.ACTION_PLAY, R.string.island_media_play, KeyEvent.KEYCODE_MEDIA_PLAY),
    Next(PlaybackState.ACTION_SKIP_TO_NEXT, R.string.island_media_next, KeyEvent.KEYCODE_MEDIA_NEXT);

    fun sessionKey(actions: Long, qq: Boolean): Int = when {
        this == Next || this == Previous -> keyCode
        qq || actions and PlaybackState.ACTION_PLAY_PAUSE != 0L -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        else -> keyCode
    }

    fun available(actions: Long, playing: Boolean, allowSessionKeys: Boolean = false): Boolean {
        if ((this == Play && playing) || (this == Pause && !playing)) return false
        val supported = if (this == Play || this == Pause) action or PlaybackState.ACTION_PLAY_PAUSE else action
        return allowSessionKeys || actions == 0L || actions and supported != 0L
    }
}

/** Never send a global media key. A stale action can only target the selected session. */
internal fun IslandTrack.send(context: Context, source: String, command: MusicCommand): Boolean = runCatching {
    if (controller.packageName != source || !islandNotificationAccess(context)) return false
    val state = controller.playbackState ?: return false
    if (state.state != PlaybackState.STATE_PLAYING && state.state != PlaybackState.STATE_PAUSED) return false
    val qq = qqMusic(source)
    if (!command.available(state.actions, state.state == PlaybackState.STATE_PLAYING, qq)) return false
    if (qq || state.actions and command.action == 0L) {
        // Some TV clients expose an incomplete action mask or only implement media buttons.
        // Never replay an accepted down event, especially for a toggle or skip.
        val key = command.sessionKey(state.actions, qq)
        val now = android.os.SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 0)
        val accepted = controller.dispatchMediaButtonEvent(down)
        if (accepted) return controller.dispatchMediaButtonEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP))
        if (state.actions != 0L && state.actions and command.action == 0L) return false
    }
    val controls = controller.transportControls
    when (command) {
        MusicCommand.Previous -> controls.skipToPrevious()
        MusicCommand.Play -> controls.play()
        MusicCommand.Pause -> controls.pause()
        MusicCommand.Next -> controls.skipToNext()
    }
    true
}.getOrDefault(false)

internal data class IslandArtwork(val image: Bitmap, val album: Boolean)

internal fun IslandTrack.art(context: Context, source: String): Bitmap? =
    loadArtwork(context, source, vinyl = false)?.image

/** One bounded copy per revision shared by the island, sleeve and label. An app or
 * display icon is valid for the player badge only. Never recycle the session's bitmap. */
internal fun IslandTrack.loadArtwork(context: Context, source: String, vinyl: Boolean): IslandArtwork? {
    if (source != runCatching { controller.packageName }.getOrNull() || !islandNotificationAccess(context)) return null
    val pixels = when {
        !vinyl -> ArtPixels
        ResourceBudget.current == ResourceBudget.SMALL -> 256
        else -> 384
    }
    val metadata = runCatching { controller.metadata?.takeIf { (it.trackTitle() ?: appLabel) == title } }.getOrNull()
    val album = metadata?.let {
        runCatching {
            coverKeys.firstNotNullOfOrNull { key -> it.cover(key) }
                ?: coverUris.firstNotNullOfOrNull { key -> localCover(context, source, it.getString(key), pixels) }
        }.getOrNull()
    }
    val cover = album ?: runCatching {
        metadata?.cover(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            ?: localCover(context, source, metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI))
    }.getOrNull()
    if (cover != null && !cover.isRecycled) {
        runCatching {
            val limit = if (album != null) pixels else ArtPixels
            val scale = minOf(1f, limit.toFloat() / maxOf(cover.width, cover.height))
            if (scale < 1f) cover.scale(
                (cover.width * scale).toInt().coerceAtLeast(1),
                (cover.height * scale).toInt().coerceAtLeast(1),
            ) else cover.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull()?.let { return IslandArtwork(it, album != null) }
    }
    return runCatching {
        val icon = context.packageManager.getApplicationIcon(source).mutate()
        createBitmap(ArtPixels, ArtPixels).also { bitmap ->
            icon.setBounds(0, 0, ArtPixels, ArtPixels)
            icon.draw(Canvas(bitmap))
        }
    }.getOrNull()?.let { IslandArtwork(it, false) }
}


/** Use only the displayed session and its own application. Never fall back to a global music intent. */
internal fun IslandTrack.openSource(context: Context, source: String): Boolean = runCatching {
    if (source == context.packageName || controller.packageName != source || !islandNotificationAccess(context)) return false
    val sessions = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return false
    val matching = sessions.getActiveSessions(listenerComponent(context)).firstOrNull {
        it.sessionToken == controller.sessionToken && it.packageName == source
    } ?: return false
    val state = matching.playbackState?.state
    if (state != PlaybackState.STATE_PLAYING && state != PlaybackState.STATE_PAUSED) return false
    val app = context.packageManager.getApplicationInfo(source, 0)
    if (!app.enabled) return false
    val session = runCatching { matching.sessionActivity }.getOrNull()
    if (session != null && session.creatorPackage == source && session.creatorUid == app.uid &&
        Build.VERSION.SDK_INT >= 31 && session.isActivity && runCatching { session.send() }.isSuccess) return true
    val pm = context.packageManager
    val intent = pm.getLeanbackLaunchIntentForPackage(source) ?: pm.getLaunchIntentForPackage(source) ?: return false
    if (intent.component?.packageName != source) return false
    context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)
