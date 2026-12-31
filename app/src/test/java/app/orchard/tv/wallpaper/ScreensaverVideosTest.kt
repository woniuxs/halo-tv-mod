package app.orchard.tv.wallpaper

import android.content.Context
import android.media.MediaMetadataRetriever
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaMetadataRetriever
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class ScreensaverVideosTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val root get() = File(context.filesDir, "screensaver-videos")

    @Test fun storedVideosFollowTheUpgradedPreferenceWithoutRenamingOrReseeding() {
        val prefs = context.getSharedPreferences("online_wallpaper_rotation", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("local_video_by_name", true).putInt("local_video_minutes", 15).commit()
        val files = listOf(10, 1, 2).map { number ->
            requireNotNull(ScreensaverVideos.store(context, upload(), "海边$number.mov").video)
        }
        OnlineRotation.init(context)
        val films = ScreensaverVideos.all(context)
        val ids = films.map { it.id }
        assertEquals(LocalVideoOrder.FILENAME, OnlineRotation.localVideoOrder)
        assertEquals(listOf("海边1", "海边2", "海边10"),
            LocalVideoOrder.library(films, OnlineRotation.localVideoOrder).map { it.title })
        OnlineRotation.chooseLocalVideoOrder(LocalVideoOrder.RANDOM)
        assertTrue(prefs.getBoolean("local_video_random", false))
        assertFalse(prefs.getBoolean("local_video_by_name", true))
        OnlineRotation.chooseLocalVideoOrder(LocalVideoOrder.FILENAME)
        OnlineRotation.chooseLocalVideoOrder(99)
        assertEquals(LocalVideoOrder.FILENAME, prefs.getInt("local_video_order", -1))
        assertEquals(15, prefs.getInt("local_video_minutes", -1))
        assertEquals(ids, ScreensaverVideos.all(context).map { it.id })
        assertTrue(files.all { it.file.isFile })
    }

    @Test fun videoTrackAcceptsUploadWhenVendorMetadataReaderReturnsNothing() {
        val file = File.createTempFile("video-track", ".mp4", context.cacheDir).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        org.robolectric.shadows.ShadowMediaExtractor.addTrack(
            org.robolectric.shadows.util.DataSource.toDataSource(file.absolutePath),
            android.media.MediaFormat.createVideoFormat("video/avc", 1920, 1080), byteArrayOf(1, 2, 3),
        )
        val video = ScreensaverVideos.store(context, file, "phone.mp4").video
        assertNotNull(video)
        assertEquals(3, video!!.file.length().toInt())
    }

    @Test fun audioTrackFallbackStillRefusesAudioOnlyFiles() {
        val file = File.createTempFile("audio-track", ".mp4", context.cacheDir).apply { writeBytes(byteArrayOf(1, 2, 3)) }
        org.robolectric.shadows.ShadowMediaExtractor.addTrack(
            org.robolectric.shadows.util.DataSource.toDataSource(file.absolutePath),
            android.media.MediaFormat.createAudioFormat("audio/mp4a-latm", 44100, 2), byteArrayOf(1, 2, 3),
        )
        assertNull(ScreensaverVideos.store(context, file, "audio.mp4").video)
        assertTrue(file.exists())
    }

    private fun upload(): File = File.createTempFile("video", ".mov", context.cacheDir).apply {
        writeText("uploaded bytes")
        ShadowMediaMetadataRetriever.addMetadata(absolutePath, MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO, "yes")
        ShadowMediaMetadataRetriever.addMetadata(absolutePath, MediaMetadataRetriever.METADATA_KEY_DURATION, "2000")
    }

    private fun stored(id: String, bytes: Long = 1) = File(root, id).apply {
        mkdirs()
        File(this, "info.json").writeText(JSONObject().put("name", "scene.mov").toString())
        RandomAccessFile(File(this, "video.mp4"), "rw").use { it.setLength(bytes) }
    }

    @Test
    fun uploadIsPublishedWithItsNameAndBytesButDoesNotSelectIt() {
        val original = upload()
        val bytes = original.readText()
        val video = ScreensaverVideos.store(context, original, "../phone/scene.mov").video
        assertNotNull(video)
        assertEquals("scene.mov", video!!.name)
        assertEquals(bytes, video.file.readText())
        assertEquals(listOf(video), ScreensaverVideos.all(context))
        assertFalse(root.listFiles().orEmpty().any { it.name.startsWith("import-") })
        assertFalse(context.getSharedPreferences("wallpaper", Context.MODE_PRIVATE).contains("screensaver"))
    }

    @Test
    fun rejectsEmptyFilesAudioAndUnknownExtensionsWithoutPublishing() {
        val empty = File.createTempFile("empty", ".mp4", context.cacheDir)
        assertNull(ScreensaverVideos.store(context, empty, "empty.mp4").video)
        val audio = upload()
        ShadowMediaMetadataRetriever.addMetadata(audio.absolutePath, MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO, "no")
        assertNull(ScreensaverVideos.store(context, audio, "audio.mov").video)
        assertNull(ScreensaverVideos.store(context, upload(), "script.html").video)
        assertTrue(ScreensaverVideos.all(context).isEmpty())
    }

    @Test
    fun rejectsOversizedUploadBeforeCopyingAndPreservesTheLibrary() {
        val old = stored("a".repeat(32))
        val large = upload()
        RandomAccessFile(large, "rw").use { it.setLength(ScreensaverVideos.MAX_FILE_BYTES + 1) }
        assertNull(ScreensaverVideos.store(context, large, "large.mov").video)
        assertEquals(listOf(old.name), ScreensaverVideos.all(context).map { it.id })
    }

    @Test
    fun aFullLibraryHasNoRoomAndDoesNotEvictExistingFilms() {
        repeat(64) { stored(it.toString().padStart(32, '0')) }
        assertEquals(0L, ScreensaverVideos.room(context))
        assertNull(ScreensaverVideos.store(context, upload(), "one-more.mp4").video)
        assertEquals(64, ScreensaverVideos.all(context).size)
    }

    @Test
    fun roomLeavesHalfTheFreeSpaceAndNeverPassesTheFileCap() {
        val free = File(context.filesDir, "screensaver-videos").apply { mkdirs() }.usableSpace
        val room = ScreensaverVideos.room(context)
        assertTrue(room <= free / 2 && room <= ScreensaverVideos.MAX_FILE_BYTES)
    }

    @Test
    fun smallUploadsCanFitBelowOneGiBWithoutUsingTheLast256MiB() {
        val mib = 1024L * 1024
        assertEquals(128 * mib, ScreensaverVideos.uploadBudget(384 * mib, 0))
        assertEquals(0L, ScreensaverVideos.uploadBudget(256 * mib, 0))
        assertEquals(64 * mib, ScreensaverVideos.uploadBudget(384 * mib, 256 * mib))
    }

    @Test
    fun brokenOrOversizedStreamsLeaveNothingBehind() {
        val short = "short".toByteArray().inputStream()
        assertEquals(ScreensaverVideos.UploadError.Interrupted, ScreensaverVideos.receive(context, short, 100, "cut.mp4").error)
        val unread = "never read".toByteArray().inputStream()
        assertEquals(ScreensaverVideos.UploadError.TooLarge, ScreensaverVideos.receive(context, unread, ScreensaverVideos.MAX_FILE_BYTES + 1, "huge.mp4").error)
        assertEquals(10, unread.available())
        assertTrue(ScreensaverVideos.all(context).isEmpty())
        assertFalse(root.listFiles().orEmpty().any { it.name.startsWith("import-") })
    }

    @Test
    fun shortNetworkReadAndInvalidCompleteFileReturnDifferentResults() {
        val bad = byteArrayOf(1, 2, 3)
        val incomplete = ScreensaverVideos.receive(context, bad.inputStream(), 100, "cut.mp4")
        val invalid = ScreensaverVideos.receive(context, bad.inputStream(), bad.size.toLong(), "broken.mp4")
        assertEquals(ScreensaverVideos.UploadError.Interrupted, incomplete.error)
        assertEquals(ScreensaverVideos.UploadError.InvalidVideo, invalid.error)
        assertTrue(root.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun startupReclaimsOnlyAbandonedUnpublishedImports() {
        val film = stored("a".repeat(32))
        val old = System.currentTimeMillis() - 7_200_000L
        val partial = File(root, "import-" + "b".repeat(32) + ".part").apply { writeText("partial"); setLastModified(old) }
        val scratch = stored("import-" + "c".repeat(32)).apply { setLastModified(old) }
        val fresh = File(root, "import-" + "d".repeat(32) + ".part").apply { writeText("partial") }
        val unrelated = File(root, "import-other.part").apply { writeText("personal"); setLastModified(old) }
        val unknown = stored("import-" + "e".repeat(32))
        File(unknown, "extra").writeText("keep")
        unknown.setLastModified(old)
        ScreensaverVideos.clearAbandonedImports(context)
        assertTrue(film.resolve("video.mp4").isFile)
        assertTrue(unrelated.isFile)
        assertTrue(fresh.isFile)
        assertTrue(unknown.resolve("extra").exists())
        assertFalse(partial.exists())
        assertFalse(scratch.exists())
    }

    @Test
    fun twoPhonesCannotClaimTheLastLibrarySlot() {
        for (n in 1..63) stored(n.toString(16).padStart(32, '0'))
        val first = object : java.io.ByteArrayInputStream(byteArrayOf(7)) {
            override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
                assertEquals(0L, ScreensaverVideos.library(context).room)
                val second = ScreensaverVideos.receive(context, byteArrayOf(8).inputStream(), 1, "second.mp4")
                assertEquals(ScreensaverVideos.UploadError.InsufficientRoom, second.error)
                return -1
            }
        }
        assertEquals(ScreensaverVideos.UploadError.Interrupted,
            ScreensaverVideos.receive(context, first, 1, "first.mp4").error)
        assertEquals(63, ScreensaverVideos.all(context).size)
        assertTrue(ScreensaverVideos.room(context) > 0L)
    }

    @Test
    fun requestingSpaceAfterOneHourReapsOnlyAbandonedFiles() {
        root.mkdirs()
        val abandoned = File(root, "import-" + "c".repeat(32) + ".part").apply { writeText("unfinished") }
        ScreensaverVideos.room(context)
        assertTrue(abandoned.exists())
        abandoned.setLastModified(System.currentTimeMillis() - 3_650_000L)
        val first = object : java.io.ByteArrayInputStream(byteArrayOf(9)) {
            override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
                val active = root.listFiles()!!.single { it != abandoned && it.name.endsWith(".part") }
                active.setLastModified(abandoned.lastModified())
                org.robolectric.shadows.ShadowSystemClock.advanceBy(61, TimeUnit.SECONDS)
                ScreensaverVideos.room(context)
                assertFalse(abandoned.exists())
                assertTrue(active.exists())
                return -1
            }
        }
        assertEquals(ScreensaverVideos.UploadError.Interrupted,
            ScreensaverVideos.receive(context, first, 1, "test.mp4").error)
    }

    @Test
    fun publishingTheLastReservedSlotDoesNotChargeItTwice() {
        for (n in 1..63) stored(n.toString(16).padStart(32, '0'))
        val first = object : java.io.ByteArrayInputStream(byteArrayOf(1, 2, 3)) {
            override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
                val part = root.listFiles()!!.single { it.name.endsWith(".part") }
                assertEquals(0L, ScreensaverVideos.room(context))
                assertTrue(ScreensaverVideos.library(context, publishing = part).room > 0L)
                return -1
            }
        }
        ScreensaverVideos.receive(context, first, 3, "last.mp4")
        assertTrue(ScreensaverVideos.room(context) > 0L)
    }

    @Test
    fun zeroByteReadAbortsInsteadOfLoopingForever() {
        val input = object : java.io.ByteArrayInputStream(byteArrayOf(1)) {
            var calls = 0
            override fun read(buffer: ByteArray, offset: Int, count: Int) = if (calls++ == 0) 0 else -1
        }
        val result = ScreensaverVideos.receive(context, input, 1, "scene.mp4")
        assertEquals(ScreensaverVideos.UploadError.Interrupted, result.error)
        assertEquals(1, input.calls)
        assertTrue(root.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun streamedVideoReturnsItsCommittedIdAndKeepsItsBytes() {
        val bytes = byteArrayOf(1, 2, 3)
        val input = object : java.io.ByteArrayInputStream(bytes) {
            override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
                val part = root.listFiles()!!.single { it.name.endsWith(".part") }
                part.setLastModified(System.currentTimeMillis() - 7_200_000L)
                ScreensaverVideos.clearAbandonedImports(context)
                assertTrue(part.exists())
                val path = part.absolutePath
                ShadowMediaMetadataRetriever.addMetadata(path, MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO, "yes")
                ShadowMediaMetadataRetriever.addMetadata(path, MediaMetadataRetriever.METADATA_KEY_DURATION, "2000")
                return super.read(buffer, offset, count)
            }
        }
        val result = ScreensaverVideos.receive(context, input, bytes.size.toLong(), "new-video.mp4")
        assertNull(result.error)
        val saved = ScreensaverVideos.all(context).single()
        assertEquals(saved.id, result.video?.id)
        assertTrue(bytes.contentEquals(saved.file.readBytes()))
        assertFalse(root.listFiles().orEmpty().any { it.name.startsWith("import-") })
    }

    @Test
    fun posterUploadRejectsInvalidTargetsAndMalformedData() {
        val film = stored("f".repeat(32))
        val data = byteArrayOf(1, 2, 3)
        assertFalse(ScreensaverVideos.savePoster(context, "../outside", data.inputStream(), data.size.toLong()))
        assertFalse(ScreensaverVideos.savePoster(context, film.name, data.inputStream(), 2L * 1024 * 1024 + 1))
        assertFalse(ScreensaverVideos.savePoster(context, film.name, data.inputStream(), data.size.toLong()))
        assertFalse(File(film, "poster.jpg").exists())
        assertTrue(File(film, "video.mp4").exists())
    }

    @Test
    fun posterUploadStoresAValidSmallJpegForTheMatchingVideo() {
        val film = stored("9".repeat(32))
        val bytes = javaClass.getResourceAsStream("/poster-test.jpg")!!.use { it.readBytes() }
        assertTrue(ScreensaverVideos.savePoster(context, film.name, bytes.inputStream(), bytes.size.toLong()))
        assertTrue(File(film, "poster.jpg").readBytes().contentEquals(bytes))
        assertTrue(File(film, "video.mp4").exists())
    }

    @Test
    fun stalledPosterDoesNotBlockLibraryAccessOrReviveADeletedFilm() {
        val film = stored("c".repeat(32))
        val bytes = javaClass.getResourceAsStream("/poster-test.jpg")!!.use { it.readBytes() }
        val reading = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val input = object : java.io.ByteArrayInputStream(bytes) {
            override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
                reading.countDown()
                check(resume.await(10, TimeUnit.SECONDS))
                return super.read(buffer, offset, count)
            }
        }
        val executor = Executors.newFixedThreadPool(2)
        try {
            val saving = executor.submit<Boolean> { ScreensaverVideos.savePoster(context, film.name, input, bytes.size.toLong()) }
            assertTrue(reading.await(5, TimeUnit.SECONDS))
            executor.submit {
                assertEquals(film.name, ScreensaverVideos.all(context).single().id)
                assertTrue(ScreensaverVideos.delete(context, film.name))
            }.get(5, TimeUnit.SECONDS)
            resume.countDown()
            assertFalse(saving.get(5, TimeUnit.SECONDS))
            assertFalse(film.exists())
        } finally {
            resume.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun phonePageOffersFlipClockOnlyOnce() {
        val page = context.assets.open("web/index.html").bufferedReader().use { it.readText() }
        assertEquals(1, Regex("data-mode=\"flip_clock\"").findAll(page).count())
        assertFalse(page.contains("data-mode=\"clock\""))
    }

    @Test
    fun partialAndMalformedImportsAreNotPlayable() {
        val good = stored("a".repeat(32))
        stored("b".repeat(32)).resolve("info.json").writeText("broken")
        stored("import-" + "c".repeat(32))
        stored("d".repeat(32)).resolve("video.mp4").delete()
        assertEquals(listOf(good.name), ScreensaverVideos.all(context).map { it.id })
    }

    @Test
    fun directFrameLookupResolvesOnlyACompletePublishedFilmByItsLibraryId() {
        val good = stored("a".repeat(32))
        val broken = stored("b".repeat(32)).also { it.resolve("info.json").writeText("{}") }
        val empty = stored("c".repeat(32), 0)
        val incomplete = stored("import-" + "d".repeat(32))
        assertEquals(ScreensaverVideos.all(context).single(), ScreensaverVideos.find(context, good.name))
        for (id in listOf(broken.name, empty.name, incomplete.name, "z".repeat(32), "../screensaver-videos/" + good.name)) {
            assertNull(ScreensaverVideos.find(context, id))
        }
        assertTrue(ScreensaverVideos.delete(context, good.name))
        assertNull(ScreensaverVideos.find(context, good.name))
    }

    @Test
    fun deletionAcceptsOnlyLibraryIdsAndLeavesOtherOwnerFilesAlone() {
        val photo = File(context.filesDir, "keep.jpg").apply { writeText("owner photo") }
        assertFalse(ScreensaverVideos.delete(context, "../keep.jpg"))
        assertTrue(photo.exists())
        val film = stored("e".repeat(32))
        assertTrue(ScreensaverVideos.delete(context, film.name))
        assertTrue(photo.exists())
        assertFalse(ScreensaverVideos.delete(context, film.name))
    }
}
