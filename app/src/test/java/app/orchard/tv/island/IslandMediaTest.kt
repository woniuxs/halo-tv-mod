package app.orchard.tv.island

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Looper
import android.provider.Settings
import app.orchard.tv.guard.RevivalListener
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class IslandMediaTest {
    @Test fun incompleteQqActionsDoNotDisableSessionButtonsOrChangeOtherPlayers() {
        assertTrue(qqMusic("com.tencent.qqmusic.tv"))
        assertFalse(qqMusic("com.tencent.qqmusicplayer"))
        val actions = PlaybackState.ACTION_PAUSE
        assertTrue(MusicCommand.Next.available(actions, true, true))
        assertFalse(MusicCommand.Next.available(actions, true))
        assertFalse(MusicCommand.Play.available(actions, true, true))
        assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, MusicCommand.Pause.sessionKey(actions, true))
        assertEquals(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS, MusicCommand.Previous.sessionKey(actions, true))
    }

    @Test fun unknownAppsNeedMusicEvidenceAndExplicitVideoStaysExcluded() {
        val meta = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Title")
        assertFalse(musicEvidence(meta.build(), 0))
        val song = meta.putString(MediaMetadata.METADATA_KEY_ARTIST, "Artist")
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "Album").build()
        assertTrue(musicEvidence(song, 0))
        assertFalse(musicEvidence(song, android.media.AudioAttributes.CONTENT_TYPE_MOVIE))
        assertFalse(musicEvidence(song, android.media.AudioAttributes.CONTENT_TYPE_SPEECH))
    }

    @Test fun albumArtUriWithCreditIsEvidenceButGenericDisplayArtAndLookalikesAreNot() {
        val b = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Track")
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "A")
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI, "content://cover")
        assertFalse(musicEvidence(b.build(), 0))
        b.putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, "content://album")
        assertTrue(musicEvidence(b.build(), 0))
        assertFalse(musicEvidence(b.build(), android.media.AudioAttributes.CONTENT_TYPE_MOVIE))
        assertFalse(islandMusicSource("com.android.musicvideo", "own", emptySet()) { false })
    }

    private val app: Context = RuntimeEnvironment.getApplication()
    private val listener = ComponentName(app, RevivalListener::class.java)
    private val setting = "enabled_notification_listeners"

    private fun setAccess(allowed: Boolean) {
        val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        shadowOf(manager).setNotificationListenerAccessGranted(listener, allowed)
        Settings.Secure.putString(app.contentResolver, setting, if (allowed) listener.flattenToString() else "")
        app.contentResolver.notifyChange(Settings.Secure.getUriFor(setting), null)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun automaticDetectionAcceptsMusicYetHonoursAnExplicitSelection() {
        for (pkg in listOf("com.dangbei.dbmusic", "com.tencent.karaoketv", "com.luna.music", "cn.jmake.karaoke.box.open",
            "com.tencent.qqmusiclite", "com.tencent.karaoke", "com.sec.android.app.music",
            "cn.toside.music.mobile", "com.aspiro.tidal", "com.foobar2000.foobar2000")) {
            assertTrue(islandMusicSource(pkg, "halotv", emptySet()) { false })
            assertFalse(islandMusicSource(pkg, "halotv", setOf("manual")) { true })
        }
        assertTrue(islandMusicSource("com.tencent.qqmusictv", "halotv", emptySet()) { false })
        assertTrue(islandMusicSource("com.netease.cloudmusic.tv", "halotv", emptySet()) { false })
        assertTrue(islandMusicSource("new.audio.app", "halotv", emptySet()) { true })
        assertFalse(islandMusicSource("video.app", "halotv", emptySet()) { false })
        assertFalse(islandMusicSource("halotv", "halotv", setOf("halotv")) { true })
        assertFalse(islandMusicSource("com.spotify.music", "halotv", setOf("other")) { error("must only use selection") })
        assertTrue(islandMusicSource("chosen", "halotv", setOf("chosen")) { error("must only use selection") })
        assertTrue(MusicCommand.Pause.available(0L, playing = true))
        assertFalse(MusicCommand.Play.available(0L, playing = true))
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun changingOnlyTheDisplayedIconRefreshesTheCoverAndQueuedEventsCannotReattach() = runBlocking {
        setAccess(true)
        val registry = shadowOf(app.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager)
        val session = MediaSession(app, "station")
        val controller = MediaController(app, session.sessionToken)
        val shadow = shadowOf(controller)
        val album = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        fun song(width: Int) = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Station")
            .putBitmap(MediaMetadata.METADATA_KEY_ART, album)
            .putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, Bitmap.createBitmap(width, 24, Bitmap.Config.ARGB_8888))
            .build()
        shadow.setPackageName("radio.source")
        shadow.setMetadata(song(32))
        shadow.setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
        registry.addController(controller)
        var track: IslandTrack? = null
        val observer = launch(start = CoroutineStart.UNDISPATCHED) {
            islandTracks(app, setOf("radio.source"), android.os.Handler(Looper.getMainLooper()))
                .collect { track = it.forIsland(null) }
        }
        try {
            repeat(3) { yield() }
            val before = checkNotNull(track)
            assertEquals("radio.source", before.source)
            assertEquals(100, before.art(app, before.source)?.width)
            val changed = song(48)
            shadow.setMetadata(changed)
            shadow.executeOnMetadataChanged(changed)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            val after = checkNotNull(track)
            assertTrue(after.revision > before.revision)
            assertEquals(100, after.art(app, after.source)?.width)
            val withAlbum = MediaMetadata.Builder(changed)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, Bitmap.createBitmap(86, 86, Bitmap.Config.ARGB_8888)).build()
            shadow.setMetadata(withAlbum)
            shadow.executeOnMetadataChanged(withAlbum)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            val updated = checkNotNull(track)
            assertTrue(updated.revision > after.revision)
            assertEquals(86, updated.art(app, updated.source)?.width)
            val vinylArt = checkNotNull(updated.loadArtwork(app, updated.source, vinyl = true))
            assertTrue(vinylArt.album)
            assertEquals(86, vinylArt.image.width)
            assertNull(updated.loadArtwork(app, "other.source", vinyl = true))
            assertNull(updated.art(app, "other.source"))
            val iconOnly = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Station")
                .putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, "file:///untrusted")
                .putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, Bitmap.createBitmap(25, 25, Bitmap.Config.ARGB_8888)).build()
            shadow.setMetadata(iconOnly)
            assertEquals(25, updated.art(app, updated.source)?.width)
            assertFalse(checkNotNull(updated.loadArtwork(app, updated.source, vinyl = true)).album)
            val big = Bitmap.createBitmap(1024, 512, Bitmap.Config.ARGB_8888)
            shadow.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Station")
                .putBitmap(MediaMetadata.METADATA_KEY_ART, big).build())
            val bounded = checkNotNull(updated.loadArtwork(app, updated.source, vinyl = true))
            assertTrue(bounded.album)
            assertTrue(bounded.image.width in setOf(256, 384))
            assertEquals(bounded.image.width, bounded.image.height * 2)
            assertEquals(128, updated.art(app, updated.source)?.width)
            assertFalse(big.isRecycled)
            app.contentResolver.notifyChange(Settings.Secure.getUriFor(setting), null)
            observer.cancelAndJoin()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(shadow.callbacks.isEmpty())
        } finally {
            observer.cancelAndJoin()
            session.release()
        }
    }

    @Test fun onlySelectedPlaybackIsObservedAndRevocationDetachesCallbacks() = runBlocking {
        val manager = app.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val registry = shadowOf(manager)
        val chosenSession = MediaSession(app, "selected")
        val otherSession = MediaSession(app, "other")
        val chosen = MediaController(app, chosenSession.sessionToken)
        val other = MediaController(app, otherSession.sessionToken)
        val chosenShadow = shadowOf(chosen)
        val otherShadow = shadowOf(other)
        val actions = PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY or PlaybackState.ACTION_SKIP_TO_NEXT
        fun state(value: Int) = PlaybackState.Builder().setActions(actions).setState(value, 0, 1f).build()
        val playing = state(PlaybackState.STATE_PLAYING)
        val paused = state(PlaybackState.STATE_PAUSED)
        val cover = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val song = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Song one")
            .putBitmap(MediaMetadata.METADATA_KEY_ART, cover).build()
        chosenShadow.setPackageName("music.selected")
        chosenShadow.setPlaybackState(playing)
        chosenShadow.setMetadata(song)
        otherShadow.setPackageName("music.other")
        otherShadow.setPlaybackState(playing)
        otherShadow.setMetadata(song)
        registry.addController(other)
        registry.addController(chosen)
        Settings.Secure.putString(app.contentResolver, setting, "other.app/other.app.Listener")
        assertFalse(islandNotificationAccess(app))
        var tracks = emptyList<IslandTrack>()
        var expanded: MediaSession.Token? = null
        fun track() = tracks.forIsland(expanded)
        val observe = launch(start = CoroutineStart.UNDISPATCHED) {
            islandTracks(app, setOf("music.selected"), android.os.Handler(Looper.getMainLooper())).collect { tracks = it }
        }
        try {
            yield()
            assertTrue(chosenShadow.callbacks.isEmpty())

            setAccess(true)
            repeat(3) { yield() }
            assertTrue(islandNotificationAccess(app))
            assertEquals(1, chosenShadow.callbacks.size)
            assertTrue(otherShadow.callbacks.isEmpty())
            assertEquals("Song one", track()?.title)
            assertFalse(checkNotNull(track()).openSource(app, "music.unrelated"))
            assertFalse(checkNotNull(track()).openSource(app, app.packageName))
            checkNotNull(checkNotNull(track()).art(app, "music.selected")).let {
                assertEquals(128, it.width)
                assertEquals(64, it.height)
            }

            val next = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Song two").build()
            chosenShadow.setMetadata(next)
            chosenShadow.executeOnMetadataChanged(next)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            assertEquals("Song two", track()?.title)

            chosenShadow.executeOnPlaybackStateChanged(paused)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            assertEquals(false, track()?.playing)
            assertEquals("Song two", track()?.title)
            chosenShadow.executeOnPlaybackStateChanged(playing)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            assertEquals("Song two", track()?.title)

            expanded = chosen.sessionToken
            val shown = checkNotNull(track())
            assertFalse(shown.send(app, "music.other", MusicCommand.Next))
            assertFalse(shown.send(app, "music.selected", MusicCommand.Previous))
            assertTrue(shown.send(app, "music.selected", MusicCommand.Pause))
            assertEquals(PlaybackState.ACTION_PAUSE, shadowOf(chosen.transportControls).lastPerformedAction)
            // Some players clear metadata before (not after) reporting the skip/buffering state.
            chosenShadow.executeOnMetadataChanged(null)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            assertEquals("Song two", track()?.title)
            assertEquals(shown.revision, track()?.revision)
            assertNull(tracks.forIsland(null))
            chosenShadow.setPlaybackState(paused)
            chosenShadow.executeOnPlaybackStateChanged(paused)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            assertEquals(shown.revision, track()?.revision)
            assertEquals(false, track()?.playing)
            assertTrue(checkNotNull(track()).send(app, "music.selected", MusicCommand.Play))
            assertEquals(PlaybackState.ACTION_PLAY, shadowOf(chosen.transportControls).lastPerformedAction)
            val buffering = state(PlaybackState.STATE_BUFFERING)
            chosenShadow.setPlaybackState(buffering)
            chosenShadow.executeOnPlaybackStateChanged(buffering)
            chosenShadow.executeOnMetadataChanged(null)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            assertEquals("Song two", track()?.title)
            assertEquals(0L, track()?.actions)
            assertEquals(1, chosenShadow.callbacks.size)
            assertFalse(shown.send(app, "music.selected", MusicCommand.Next))
            chosenShadow.setPlaybackState(playing)
            chosenShadow.executeOnPlaybackStateChanged(playing)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            assertTrue(checkNotNull(track()).send(app, "music.selected", MusicCommand.Next))
            assertEquals(PlaybackState.ACTION_SKIP_TO_NEXT, shadowOf(chosen.transportControls).lastPerformedAction)
            setAccess(false)
            assertFalse(shown.send(app, "music.selected", MusicCommand.Next))
            repeat(3) { yield() }
            assertNull(track())
            assertTrue(chosenShadow.callbacks.isEmpty())

            setAccess(true)
            repeat(3) { yield() }
        } finally {
            observe.cancelAndJoin()
            chosenSession.release()
            otherSession.release()
        }
        assertTrue(chosenShadow.callbacks.isEmpty())
    }

    @Test fun skipRefreshesTheTrackEvenWithoutAMetadataCallback() = runBlocking {
        setAccess(true)
        val registry = shadowOf(app.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager)
        val session = MediaSession(app, "music")
        val controller = MediaController(app, session.sessionToken)
        val shadow = shadowOf(controller)
        fun state(value: Int) = PlaybackState.Builder().setState(value, 0, 1f).build()
        fun song(name: String) = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, name).build()
        val playing = state(PlaybackState.STATE_PLAYING)
        shadow.setPackageName("music.source")
        shadow.setMetadata(song("First"))
        shadow.setPlaybackState(playing)
        registry.addController(controller)
        var track: IslandTrack? = null
        val observer = launch(start = CoroutineStart.UNDISPATCHED) {
            islandTracks(app, setOf("music.source"), android.os.Handler(Looper.getMainLooper()))
                .collect { track = it.forIsland(null) }
        }
        try {
            repeat(3) { yield() }
            val original = checkNotNull(track)
            assertEquals("First", original.title)
            shadow.executeOnPlaybackStateChanged(state(PlaybackState.STATE_SKIPPING_TO_NEXT))
            shadowOf(Looper.getMainLooper()).idle()
            shadow.setMetadata(song("Next"))
            shadow.executeOnPlaybackStateChanged(playing)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            assertEquals("Next", track?.title)
            assertTrue(checkNotNull(track).revision > original.revision)
        } finally {
            observer.cancelAndJoin()
            session.release()
        }
    }

    @Test fun closingAPausedPanelSelectsAnotherPlayingSource() = runBlocking {
        setAccess(true)
        val registry = shadowOf(app.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager)
        val sessions = listOf(MediaSession(app, "music"), MediaSession(app, "cast"))
        val controllers = sessions.map { MediaController(app, it.sessionToken) }
        val playing = PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build()
        controllers.forEachIndexed { index, controller ->
            val shadow = shadowOf(controller)
            shadow.setPackageName("music.source" + index)
            shadow.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Song $index").build())
            shadow.setPlaybackState(playing)
            registry.addController(controller)
        }
        var tracks = emptyList<IslandTrack>()
        val observer = launch(start = CoroutineStart.UNDISPATCHED) { islandTracks(app, setOf("music.source0", "music.source1"), android.os.Handler(Looper.getMainLooper())).collect { tracks = it } }
        try {
            repeat(3) { yield() }
            val pinned = checkNotNull(tracks.forIsland(null)).controller
            val other = controllers.first { it.sessionToken != pinned.sessionToken }
            val paused = PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 0, 0f).build()
            shadowOf(pinned).setPlaybackState(paused)
            shadowOf(pinned).executeOnPlaybackStateChanged(paused)
            shadowOf(Looper.getMainLooper()).idle()
            repeat(3) { yield() }
            assertEquals(pinned.sessionToken, tracks.forIsland(pinned.sessionToken)?.controller?.sessionToken)
            assertEquals(other.sessionToken, tracks.forIsland(null)?.controller?.sessionToken)
            assertEquals(1, shadowOf(pinned).callbacks.size)
            assertEquals(1, shadowOf(other).callbacks.size)
        } finally {
            observer.cancelAndJoin()
            sessions.forEach { it.release() }
        }
    }

    @Test fun islandIsOffByDefaultAndSourceChoicesPersistIndependently() {
        val preferences = IslandPreferences(app)
        assertFalse(preferences.options.enabled)
        assertTrue(preferences.options.musicPackages.isEmpty())
        preferences.change { it.copy(enabled = true, musicPackages = setOf("selected.pkg", "another.pkg")) }
        preferences.change { it.copy(enabled = false) }
        val reread = IslandPreferences(app).options
        assertFalse(reread.enabled)
        assertEquals(setOf("selected.pkg", "another.pkg"), reread.musicPackages)
    }

    @Test fun legacySourceMigratesAndClearingDoesNotRestoreIt() {
        val stored = app.getSharedPreferences("desktop_island", Context.MODE_PRIVATE)
        stored.edit().putString("music_package", "legacy.pkg").apply()
        val preferences = IslandPreferences(app)
        assertEquals(setOf("legacy.pkg"), preferences.options.musicPackages)
        preferences.change { it.copy(musicPackages = emptySet()) }
        assertTrue(IslandPreferences(app).options.musicPackages.isEmpty())
        assertFalse(stored.contains("music_package"))
    }

    @Test fun saverShowsOnlyPlayingMetadataAndIgnoresCoverOnlyUpdates() = runBlocking {
        setAccess(true)
        val registry = shadowOf(app.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager)
        val session = MediaSession(app, "saver")
        val controller = MediaController(app, session.sessionToken)
        val player = shadowOf(controller)
        fun state(code: Int) = PlaybackState.Builder().setState(code, 0, 1f).build()
        fun song(name: String, cover: String) = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, name)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, "Artist")
            .putString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, cover).build()
        player.setPackageName("music.selected")
        player.setPlaybackState(state(PlaybackState.STATE_PLAYING))
        player.setMetadata(song("Song one", "cover-1"))
        registry.addController(controller)
        val events = mutableListOf<List<IslandTrack>>()
        val observer = launch(start = CoroutineStart.UNDISPATCHED) {
            islandTracks(app, setOf("music.selected"), android.os.Handler(Looper.getMainLooper()), saverTextOnly = true)
                .collect { events += it }
        }
        suspend fun settle() {
            shadowOf(Looper.getMainLooper()).idle()
            repeat(4) { yield() }
        }
        try {
            settle()
            assertEquals("Song one", events.last().single().title)
            assertEquals("Artist", events.last().single().artist)
            val before = events.size
            player.executeOnMetadataChanged(song("Song one", "cover-2"))
            settle()
            assertEquals(before, events.size)
            player.executeOnMetadataChanged(song("Song two", "cover-3"))
            settle()
            assertEquals("Song two", events.last().single().title)
            player.executeOnPlaybackStateChanged(state(PlaybackState.STATE_PAUSED))
            settle()
            assertTrue(events.last().isEmpty())
            player.executeOnPlaybackStateChanged(state(PlaybackState.STATE_PLAYING))
            settle()
            assertEquals("Song two", events.last().single().title)
            player.executeOnMetadataChanged(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Singer without a track").build())
            settle()
            assertTrue(events.last().isEmpty())
            player.executeOnMetadataChanged(song("Song three", "cover-4"))
            settle()
            assertEquals("Song three", events.last().single().title)
            setAccess(false)
            settle()
            assertTrue(events.last().isEmpty())
        } finally {
            observer.cancelAndJoin()
            session.release()
        }
        assertTrue(player.callbacks.isEmpty())
    }

    @Test fun captionsAreSingleLineAndNeverHaveAnEmptyOrRepeatedCredit() {
        assertEquals(SaverCaption("夜 空", "歌手"), saverCaption(" 夜\n空\r", "\t歌手  "))
        assertEquals(SaverCaption("One", null), saverCaption("One", " one "))
        assertEquals(SaverCaption("二", null), saverCaption("二", "\u00a0 "))
        assertEquals(SaverCaption("三", null), saverCaption("三", null))
        assertEquals(null, saverCaption("\n \t", "artist"))
    }

    @Test fun saverAnimatesAtTwoBrightnessLevelsButRespectsMotionLimits() {
        for (mask in 0..7) {
            val interval = saverTickMs(mask and 1 != 0, mask and 2 != 0, mask and 4 != 0)
            assertEquals(if (mask == 0) 50L else if (mask == 1) 80L else 0L, interval)
        }
    }

    @Test fun allFiveBarsMoveIndependentlyWithinTheClippedLayerAndLoopCleanly() {
        for (step in listOf(50, 80)) {
            val bars = (0..4).map { index ->
                (0..2400 step step).map { ms -> spectrumBarFraction(ms / 2400f, index) }
            }
            assertEquals(5, bars.distinct().size)
            for (series in bars) {
                assertTrue(series.all { it in 0.24f..0.94f })
                assertTrue(series.max() - series.min() > .60f)
                assertEquals(series.first(), series.last(), .001f)
                assertTrue(series.zipWithNext().all { (a, b) -> kotlin.math.abs(a - b) < .30f })
            }
        }
    }

}
