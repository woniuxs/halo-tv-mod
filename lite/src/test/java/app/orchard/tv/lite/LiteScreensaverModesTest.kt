package app.orchard.tv.lite

import android.graphics.Bitmap
import android.os.Looper
import android.view.SurfaceView
import android.widget.ImageView
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.LooperMode
import org.robolectric.annotation.GraphicsMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class LiteScreensaverModesTest {
    @Before @After fun resetWallpaperContext() {
        Wallpapers::class.java.getDeclaredField("app").apply { isAccessible = true }.set(Wallpapers, null)
    }

    @Test fun upgradeFromHolidayEditionReplacesOnlyTheRetiredTrainAndKeepsSaver() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("wallpaper", 0)
        prefs.edit().putBoolean("magic_defaults_5_0", true).putString("selected", "land:train2027")
            .putString("screensaver", ScreensaverMode.DesktopResume.key).putBoolean("blur_still", true).apply()
        Wallpapers.init(app)
        assertEquals(Landscapes.SEA, Wallpapers.selectedId)
        assertEquals(Landscapes.SEA, prefs.getString("selected", null))
        assertEquals(ScreensaverMode.DesktopResume, Wallpapers.screensaver)
        assertTrue(Wallpapers.blurStill)
        for (id in listOf(Landscapes.VINYL, Landscapes.DUO, Wallpapers.ROTATE_PHOTOS,
                "photo:unavailable", "land:future", MagicAppView.STILL)) {
            resetWallpaperContext()
            prefs.edit().putString("selected", id).apply()
            Wallpapers.init(app)
            assertEquals(id, Wallpapers.selectedId)
            assertEquals(id, prefs.getString("selected", null))
        }
    }

    @Test fun legacyClockChoiceMigratesAndOnlinePicturesPersist() {
        val app = RuntimeEnvironment.getApplication()
        val prefs = app.getSharedPreferences("wallpaper", 0)
        prefs.edit().putString("screensaver", "clock").commit()

        Wallpapers.init(app)

        assertEquals(ScreensaverMode.FlipClock, Wallpapers.screensaver)
        assertEquals("flip_clock", prefs.getString("screensaver", null))
        assertFalse(ScreensaverMode.entries.any { it.key == "clock" })
        Wallpapers.chooseScreensaver(ScreensaverMode.OnlinePictures)
        assertEquals("bing_online", prefs.getString("screensaver", null))
        assertEquals(ScreensaverMode.OnlinePictures, ScreensaverMode.of(prefs.getString("screensaver", null)))
    }

    @Test fun shortFilmWithoutStartCallbackRequiresPlaybackEvidenceAtCompletion() {
        fun completed(duration: Int = 1_500, elapsed: Long = 1_520, video: Boolean = true,
                      frames: Int = 36, dropped: Int = 0, error: Boolean = false) =
            shortFilmCompleted(duration, elapsed, video, frames, dropped, error)

        assertTrue(completed())
        assertTrue(completed(duration = 2_500, elapsed = 2_504, dropped = 1))
        assertFalse(completed(video = false))
        assertFalse(completed(frames = 0))
        assertFalse(completed(dropped = 36))
        assertFalse(completed(frames = 1))
        assertFalse(completed(error = true))
        assertFalse(completed(elapsed = 200))
        assertFalse(completed(elapsed = 10_000))
        assertFalse(completed(duration = 0))
        assertFalse(completed(duration = 4_000, elapsed = 4_010))
    }

    @Test fun videoSaverShowsItsSurfaceBeforeScanAndFallsBackForAnEmptyLibrary() {
        val app = RuntimeEnvironment.getApplication()
        Ui.init(app)
        LiteSettings.init(app)
        val loader = Executors.newSingleThreadExecutor()
        val saver = SaverView(app, ScreensaverMode.Videos, null, loader)
        try {
            assertTrue(saver.getChildAt(0) is SurfaceView)
            loader.submit {}.get(5, TimeUnit.SECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(saver.getChildAt(0) is FlipClockView)
        } finally {
            saver.release()
        }
    }

    @Test fun leavingBeforeVideoLibraryResultDoesNotStartTheClockOrPlay() {
        val app = RuntimeEnvironment.getApplication()
        Ui.init(app)
        LiteSettings.init(app)
        val loader = Executors.newSingleThreadExecutor()
        val saver = SaverView(app, ScreensaverMode.Videos, null, loader)
        try {
            loader.submit {}.get(5, TimeUnit.SECONDS)
            saver.release()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(saver.getChildAt(0) is SurfaceView)
        } finally {
            saver.release()
        }
    }

    @Test fun flipClockSecondsReuseInfoButAdvanceAcrossTheMinute() {
        val app = RuntimeEnvironment.getApplication()
        Ui.init(app)
        LiteSettings.init(app)
        LiteSettings.chooseFlipClock24Hour(true)
        LiteSettings.chooseFlipClockSeconds(true)
        val saver = SaverView(app, ScreensaverMode.FlipClock, null)
        try {
            val clock = saver.getChildAt(0) as FlipClockView
            val start = java.util.Calendar.getInstance().apply {
                clear()
                set(2026, 11, 25, 19, 23, 58)
            }.timeInMillis
            fun advance(delta: Long) {
                ReflectionHelpers.callInstanceMethod<Unit>(saver, "updateFlipClock",
                    ReflectionHelpers.ClassParameter.from(FlipClockView::class.java, clock),
                    ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType, start + delta))
            }
            advance(0)
            val info = ReflectionHelpers.getField<String>(clock, "info")
            advance(1000)
            assertSame(info, ReflectionHelpers.getField<String>(clock, "info"))
            assertEquals("1923", ReflectionHelpers.getField<String>(clock, "current"))
            assertEquals("59", ReflectionHelpers.getField<String>(clock, "seconds"))
            advance(2000)
            assertEquals("1924", ReflectionHelpers.getField<String>(clock, "current"))
            assertEquals("00", ReflectionHelpers.getField<String>(clock, "seconds"))
        } finally {
            saver.release()
        }
    }

    @Test fun photoFallbackDropsBothSlidesWithoutRecyclingTheDesktop() {
        val app = RuntimeEnvironment.getApplication()
        Ui.init(app)
        LiteSettings.init(app)
        Wallpapers.init(app)
        val original = Wallpapers.items
        val missing = Wallpaper("photo:missing", WallpaperKind.Photo, "Missing")
        val desktop = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val loader = Executors.newSingleThreadExecutor()
        ReflectionHelpers.setStaticField(Wallpapers::class.java, "items", listOf(missing))
        val saver = try {
            SaverView(app, ScreensaverMode.Photos, desktop, loader)
        } finally {
            ReflectionHelpers.setStaticField(Wallpapers::class.java, "items", original)
        }
        try {
            // Model an interrupted fade followed by the last missing file in a slideshow.
            loader.submit {}.get(5, TimeUnit.SECONDS)
            val frames = ReflectionHelpers.getField<Array<ImageView?>>(saver, "frames")
            val slides = frames.map { frame ->
                Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).also { checkNotNull(frame).setImageBitmap(it) }
            }
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(saver.getChildAt(0) is FlipClockView)
            assertTrue(slides.all { it.isRecycled })
            assertTrue(frames.all { it == null })
            assertFalse(desktop.isRecycled)
        } finally {
            saver.release()
            desktop.recycle()
        }
    }

    // ShadowLegacyBitmap only implements 4-byte buffer copies. The light masks
    // use Android's one-byte ALPHA_8 format, so run the actual Skia operations.
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun leavingWithADecodedPhotoQueuedRecyclesItWithoutTouchingTheDesktop() {
        val app = RuntimeEnvironment.getApplication()
        Ui.init(app)
        LiteSettings.init(app)
        Wallpapers.init(app)
        // Exercise every built-in instead of testing just the first random pick.
        val original = Wallpapers.items
        val builtins = original.filter { it.kind == WallpaperKind.Builtin }
        assertTrue(builtins.any { it.id == Landscapes.BLOCKS })
        assertTrue(builtins.any { it.id == Landscapes.DUO })
        try {
            for (scene in builtins) {
                ReflectionHelpers.setStaticField(Wallpapers::class.java, "items", listOf(scene))
                verifyQueuedPhoto(scene.id)
            }
        } finally {
            ReflectionHelpers.setStaticField(Wallpapers::class.java, "items", original)
        }
    }

    private fun verifyQueuedPhoto(id: String) {
        val app = RuntimeEnvironment.getApplication()
        val desktop = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
        val loader = Executors.newSingleThreadExecutor()
        val saver = SaverView(app, ScreensaverMode.Photos, desktop, loader)
        try {
            // Finish the decode while the main looper is paused, then leave before delivery.
            loader.submit {}.get(5, TimeUnit.SECONDS)
            val slot = ReflectionHelpers.getField<AtomicReference<Bitmap?>>(saver, "pendingPhoto")
            val queued = checkNotNull(slot.get()) { "No photo queued for $id" }
            assertFalse(queued.isRecycled)
            saver.release()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(queued.isRecycled)
            assertFalse(desktop.isRecycled)
        } finally {
            saver.release()
            loader.shutdownNow()
            desktop.recycle()
        }
    }

    @Test fun onlineSlideshowIgnoresLocalChoiceAndKeepsCachedPicturesOffline() {
        val app = RuntimeEnvironment.getApplication()
        Wallpapers.init(app)
        val fallback = Wallpapers.onlineSaverPictures()
        assertTrue(fallback.isNotEmpty())
        assertTrue(fallback.all { it.kind == WallpaperKind.Builtin })

        File(app.filesDir, "photos/own.jpg").writeText("local fixture")
        File(app.filesDir, "daily/20261121.jpg").writeText("online fixture")
        File(app.filesDir, "daily/index.json").writeText("""[{"date":"20261121","title":"Landscape","caption":""}]""")
        Wallpapers.rebuildList()
        LocalSaverSelection.chooseMode(app, video = false, single = true)
        LocalSaverSelection.choose(app, video = false, id = "photo:own")
        assertEquals(listOf("photo:own"), Wallpapers.saverPictures().map { it.id })
        assertEquals(listOf("daily:20261121"), Wallpapers.onlineSaverPictures().map { it.id })
    }
}
