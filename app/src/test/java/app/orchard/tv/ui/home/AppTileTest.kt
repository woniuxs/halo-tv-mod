package app.orchard.tv.ui.home

import android.graphics.Bitmap
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.DockSize
import app.orchard.tv.settings.FocusStyle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class AppTileTest {
    @Test fun revealPredictionClampsToInstalledAppsAndRespectsTwoRowDocks() {
        for (columns in 3..10) for (rows in 1..2) {
            val first = columns * rows
            for (i in 0 until first) {
                assertEquals(first + i % columns, TileFaces.revealTarget(i, columns, rows, first + columns))
                assertEquals(first, TileFaces.revealTarget(i, columns, rows, first + 1))
                assertEquals(-1, TileFaces.revealTarget(i, columns, rows, first))
            }
            assertEquals(-1, TileFaces.revealTarget(-1, columns, rows, first + 1))
            assertEquals(-1, TileFaces.revealTarget(first, columns, rows, first + 1))
        }
    }

    @Test fun dockFocusFacesRespectTheLiveGlassAndCaptionGeometry() {
        val zoom = DockSize.FOCUS_SCALE
        for (style in FocusStyle.entries) {
            assertEquals(1f, tileFocusZoom(1f, style, 60f, false), 0f)
            assertEquals(zoom,
                tileFocusZoom(zoom, style, 60f, false), 0f)
        }
        // Wide rings and thin rings have identical optical centres.
        assertEquals(zoom, tileFocusZoom(zoom, FocusStyle.HighContrast, 60f, true), 0f)
        assertEquals(zoom, tileFocusZoom(zoom, FocusStyle.Magic, 60f, true), 0f)
        assertEquals(1f + 16f/120f, tileFocusZoom(zoom, FocusStyle.LiquidSlide, 120f, true), .0001f)
    }

    @Test fun captionLimitsTheWarmFaceEvenWhenThePlateIsHidden() {
        AerialSettings.init(org.robolectric.RuntimeEnvironment.getApplication())
        for (plate in listOf(false, true)) {
            AerialSettings.chooseHomePlate(plate)
            AerialSettings.chooseShowAllNames(true)
            assertEquals(1f + 16f / 120f, TileFaces.dockPreloadZoom(120f), .0001f)
            AerialSettings.chooseShowAllNames(false)
            assertEquals(DockSize.FOCUS_SCALE, TileFaces.dockPreloadZoom(120f), .0001f)
        }
    }

    @Test fun focusedPrewarmOnlyUsesTheSpaceRemainingAfterHiddenRowsAreReady() {
        val budget = 6L * 1024 * 1024
        val copy = 300L * 169 * 4
        assertEquals(6, TileFaces.focusSlots(6, 0, 300, 169, 6))
        assertEquals(2, TileFaces.focusSlots(6, budget - copy * 2, 300, 169, 6))
        assertEquals(0, TileFaces.focusSlots(6, budget - copy + 1, 300, 169, 6))
        assertEquals(0, TileFaces.focusSlots(3, budget, 300, 169, 6))
    }

    @Test fun defaultFirstPageWarmsAllFourVisibleRowsOnlyIfTheyFit() {
        val grid = GridMetrics(960.dp, 540.dp, 6, true, false, false, true, true, false)
        val rows = grid.shelfRows + grid.track.firstRows
        assertEquals(4, rows)
        assertEquals(24, TileFaces.preloadCount(207, 116, 6, false, 6, rows))
        assertEquals(18, TileFaces.preloadCount(207, 116, 6, false, 3, rows))
        assertEquals(14, TileFaces.preloadCount(416, 234, 6, false, 6, rows))
    }

    @Test fun neverShareAPartialWarmupWindowOnSmallerTvs() {
        assertEquals(listOf(1, 1, 1, 1, 4, 5), (0..5).map { TileFaces.preloadAnchor(it, 4, true) })
        assertEquals(listOf(1, 1, 2, 3, 4, 5), (0..5).map { TileFaces.preloadAnchor(it, 4, false) })
    }

    @Test fun neverPreuploadOnSmallHeapsLowEndOrLaterPages() {
        assertEquals(0L, TileFaces.uploadAllowance(3, 1, false))
        assertEquals(0L, TileFaces.uploadAllowance(8, 1, true))
        assertEquals(0L, TileFaces.uploadAllowance(8, 2, false))
        assertEquals(1536L * 1024, TileFaces.uploadAllowance(6, 1, false))
        assertEquals(1536L * 1024, TileFaces.uploadAllowance(8, 1, false))
    }

    @Test fun noSpeculativeUploadStartsDuringNavigation() = runBlocking {
        var starts = 0
        TileFaces.uploadWhileIdle({ false }) { starts++ }
        assertEquals(0, starts)
        TileFaces.uploadWhileIdle({ true }) { starts++ }
        assertEquals(1, starts)
    }

    @Test fun inputInterruptsHiddenRowUploadsWithoutCancellingTheCaller() = runBlocking {
        val idle = mutableStateOf(true)
        val first = CompletableDeferred<Unit>()
        val caller = Thread.currentThread()
        var stopped = false
        withTimeout(5_000L) {
            val navigation = launch {
                first.await()
                idle.value = false
                Snapshot.sendApplyNotifications()
            }
            TileFaces.uploadWhileIdle({
                assertEquals(caller, Thread.currentThread())
                idle.value
            }) {
                first.complete(Unit)
                try { awaitCancellation() } finally { stopped = true }
            }
            navigation.join()
        }
        assertEquals(true, stopped)
    }

    @Test fun speculativeFaceWorkFitsLowRamEvenOnLargePanels() {
        assertEquals(0, TileFaces.preloadCount(1200, 700, 4, true, 3))
        assertEquals(0, TileFaces.preloadCount(1200, 700, 4, false, 3))
        assertEquals(18, TileFaces.preloadCount(207, 116, 6, false, 3))
        assertEquals(6, TileFaces.preloadCount(207, 116, 6, true, 3))
        val rest = TileFaces.preloadCount(416, 234, 6, false, 3)
        assertEquals(6, rest)
        assertEquals(1, TileFaces.preloadCount(416, 234, 6, true, 3))
    }

    @Test fun aFaceWakesOnlyTilesWaitingForItsOwnArtwork() {
        val first = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImageBitmap()
        val second = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImageBitmap()
        val observer = SnapshotStateObserver { it() }
        val changed = mutableListOf<String>()
        val redraw: (String) -> Unit = { changed.add(it) }
        observer.start()
        try {
            observer.observeReads("first", redraw) { assertNull(TileFaces.forDrawing(first, 32, 18)) }
            observer.observeReads("second", redraw) { assertNull(TileFaces.forDrawing(second, 32, 18)) }
            // Match the production worker. No intervening frame or snapshot notification.
            runBlocking(Dispatchers.Default) { TileFaces.face(first, 32, 18, 4f, .5f) }
            Snapshot.sendApplyNotifications()
            assertEquals(listOf("first"), changed)
            observer.observeReads("first", redraw) { assertNotNull(TileFaces.forDrawing(first, 32, 18)) }
            // Preparing the larger face in advance must leave a resting tile alone.
            runBlocking(Dispatchers.Default) {
                TileFaces.face(first, 36, 20, 4.5f, .5f)
                TileFaces.face(second, 32, 18, 4f, .5f)
            }
            Snapshot.sendApplyNotifications()
            assertEquals(listOf("first", "second"), changed)
        } finally {
            observer.stop()
            observer.clear()
        }
    }

    @Test fun cancelledMismatchedAndOrphanReleasesDoNothingAndHeldOkFiresOnce() {
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        val press = TileKeyPress()
        val actions = mutableListOf<String>()
        val ok = KeyEvent.KEYCODE_DPAD_CENTER
        val menu = KeyEvent.KEYCODE_MENU
        fun key(action: Int, code: Int, repeat: Int = 0, flags: Int = 0) {
            press.handle(KeyEvent(1L, 2L, action, code, repeat, 0, -1, 0, flags), scope,
                { actions.add("launch") }, { actions.add("menu") })
        }
        try {
            key(KeyEvent.ACTION_DOWN, ok)
            key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)
            key(KeyEvent.ACTION_UP, ok)
            for (code in listOf(ok, menu)) {
                key(KeyEvent.ACTION_DOWN, code)
                key(KeyEvent.ACTION_UP, code, flags = KeyEvent.FLAG_CANCELED)
                key(KeyEvent.ACTION_DOWN, code)
                press.cancel()
                key(KeyEvent.ACTION_UP, code)
            }
            shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
            assertEquals(emptyList<String>(), actions)
            key(KeyEvent.ACTION_DOWN, ok)
            key(KeyEvent.ACTION_UP, ok)
            key(KeyEvent.ACTION_DOWN, menu)
            key(KeyEvent.ACTION_UP, menu)
            assertEquals(listOf("launch", "menu"), actions)
            key(KeyEvent.ACTION_DOWN, ok)
            key(KeyEvent.ACTION_DOWN, ok, repeat = 1)
            key(KeyEvent.ACTION_DOWN, ok, repeat = 2)
            key(KeyEvent.ACTION_UP, ok)
            shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
            assertEquals(listOf("launch", "menu", "menu"), actions)
            key(KeyEvent.ACTION_DOWN, ok)
            shadowOf(Looper.getMainLooper()).idleFor(600, TimeUnit.MILLISECONDS)
            key(KeyEvent.ACTION_UP, ok)
            assertEquals(listOf("launch", "menu", "menu", "menu"), actions)
            assertFalse(press.pressed)
            key(KeyEvent.ACTION_DOWN, menu)
            shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS)
            assertEquals(5, actions.size)
            key(KeyEvent.ACTION_UP, menu)
            assertEquals(5, actions.size)
            key(KeyEvent.ACTION_DOWN, menu)
            press.cancel()
            shadowOf(Looper.getMainLooper()).idleFor(350, TimeUnit.MILLISECONDS)
            assertEquals(5, actions.size)
        } finally {
            scope.cancel()
        }
    }
}
