package app.orchard.tv.lite

import android.content.ComponentName
import android.graphics.Bitmap
import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.util.ReflectionHelpers
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class FolderInputTest {
    private val context = RuntimeEnvironment.getApplication()
    @Before fun setup() { Ui.init(context); LiteSettings.init(context) }
    @Test fun changingFolderFocusDuringConfirmDoesNotLaunchAnotherApp() {
        val apps = (0..1).map { i -> AppEntry("pkg.$i", "App $i", ComponentName("pkg.$i", "pkg.$i.Home"), false, true, Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)) }
        val launched = mutableListOf<String>()
        val folder = FolderView(context, {}, "f", "Folder", apps, { launched.add(it.key) }, { _, _ -> })
        folder.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        folder.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
        folder.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(emptyList<String>(), launched)
    }

    private fun entry(i: Int, label: String = "App $i", activity: String = "Home") =
        AppEntry("pkg.$i", label, ComponentName("pkg.$i", "pkg.$i.$activity"), false, true,
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))

    @Test fun cancelledBackDoesNotCloseTheFolder() {
        var closed = 0
        val folder = FolderView(context, { closed++ }, "f", "Folder", listOf(entry(0)), {}, { _, _ -> })
        val back = KeyEvent.KEYCODE_BACK
        folder.onKey(KeyEvent(KeyEvent.ACTION_DOWN, back))
        assertTrue(folder.onKey(KeyEvent.changeFlags(KeyEvent(KeyEvent.ACTION_UP, back), KeyEvent.FLAG_CANCELED)))
        assertEquals(0, closed)
        folder.onKey(KeyEvent(KeyEvent.ACTION_DOWN, back))
        folder.onKey(KeyEvent(KeyEvent.ACTION_UP, back))
        assertEquals(1, closed)
    }

    @Test fun menuNeedsAnUncancelledPressOnTheSameTargetAndTouchCancelsPendingOk() {
        val menus = mutableListOf<String>()
        val launches = mutableListOf<String>()
        val folder = FolderView(context, {}, "f", "Folder", listOf(entry(0), entry(1)),
            { launches.add(it.key) }, { app, _ -> menus.add(app.key) })
        val menu = KeyEvent.KEYCODE_MENU
        fun down(key: Int) { folder.onKey(KeyEvent(KeyEvent.ACTION_DOWN, key)) }
        fun up(key: Int) { folder.onKey(KeyEvent(KeyEvent.ACTION_UP, key)) }
        up(menu)
        down(menu)
        folder.onKey(KeyEvent(1L, 2L, KeyEvent.ACTION_UP, menu, 0, 0, -1, 0, KeyEvent.FLAG_CANCELED))
        down(menu)
        down(KeyEvent.KEYCODE_DPAD_RIGHT)
        up(menu)
        down(menu)
        folder.setApps(listOf(entry(0), entry(1, activity = "New")))
        up(menu)
        assertTrue(menus.isEmpty())
        down(menu)
        up(menu)
        assertEquals(listOf("pkg.1"), menus)
        val tiles = ReflectionHelpers.getField<List<HomeView.TileView>>(folder, "tiles")
        down(KeyEvent.KEYCODE_DPAD_CENTER)
        tiles[0].performClick()
        up(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("pkg.0"), launches)
        assertEquals(listOf(0), tiles.indices.filter { tiles[it].lifted })
    }

    @Test fun artworkRefreshKeepsConfirmButAChangedActivityCancelsIt() {
        val launched = mutableListOf<String>()
        val folder = FolderView(context, {}, "f", "Folder", listOf(entry(0)), { launched.add(it.label) }, { _, _ -> })
        folder.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        folder.setApps(listOf(entry(0, "New name")))
        folder.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(listOf("New name"), launched)
        folder.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        folder.setApps(listOf(entry(0, "Other", "Other")))
        folder.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(listOf("New name"), launched)
    }

    @Test fun refreshUnderMenuPreservesCurrentTargetButCancelsIfItLeaves() {
        val launched = mutableListOf<String>()
        val original = entry(0)
        val folder = FolderView(context, {}, "f", "Folder", listOf(original, entry(1)),
            { launched.add(it.label) }, { _, _ -> })
        val menu = TileMenu(context, {}, original.label, android.graphics.RectF(), listOf(MenuRow(context, null, "Move")), original)
        val stack = mutableListOf<Sheet>(folder, menu)
        fun refresh(vararg apps: AppEntry) = refreshOpenFolder(stack, mapOf("f" to apps.toList())) { stack.removeAt(stack.lastIndex) }
        refresh(entry(1), entry(0, "Renamed"))
        assertEquals(2, stack.size)
        stack.removeAt(stack.lastIndex)
        folder.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        folder.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(listOf("Renamed"), launched)

        stack.add(menu)
        menu.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        refresh(entry(1))
        assertEquals(folder, stack.single())
        folder.onKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(listOf("Renamed"), launched)
        stack.add(menu)
        refresh(entry(0, activity = "Other"))
        assertEquals(folder, stack.single())
        stack.add(menu)
        refresh()
        assertTrue(stack.isEmpty())
    }

    @Test fun removedMovingAppCannotMoveItsNeighbour() {
        val moves = mutableListOf<String>()
        val folder = FolderView(context, {}, "f", "Folder", List(3) { entry(it) }, {}, { _, _ -> },
            moveTo = { key, _ -> moves.add(key) })
        folder.startMove("pkg.0")
        folder.setApps(listOf(entry(1), entry(2)))
        folder.onKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
        assertTrue(moves.isEmpty())
    }

    @Test fun folderRowsRemainCenteredAndTheLastFocusRingFitsAtAllDockSizes() {
        val savedSize = LiteSettings.dockSize
        val savedColumns = LiteSettings.homeColumns
        try {
            for (columns in 4..8) for (size in 0..2) {
                LiteSettings.chooseHomeColumns(columns)
                LiteSettings.chooseDockSize(size)
                val folder = FolderView(context, {}, "f", "Folder", List(columns) { entry(it) }, {}, { _, _ -> })
                val tiles = ReflectionHelpers.getField<List<HomeView.TileView>>(folder, "tiles")
                val left = tiles.first().translationX + Ui.px(HomeView.TILE_EXT)
                val right = tiles.last().translationX + Ui.px(HomeView.TILE_EXT + HomeView.TILE_W)
                assertEquals(left, Ui.px(960f) - right, 0.1f)
                val overhang = HomeView.TILE_W * (HomeView.FOCUS_SCALE - 1f) / 2 +
                    (HomeView.RING_GAP + HomeView.RING_WIDTH) * HomeView.FOCUS_SCALE
                assertTrue(right + Ui.px(overhang) <= Ui.px(960f))
            }
        } finally {
            LiteSettings.chooseHomeColumns(savedColumns)
            LiteSettings.chooseDockSize(savedSize)
        }
    }
}
