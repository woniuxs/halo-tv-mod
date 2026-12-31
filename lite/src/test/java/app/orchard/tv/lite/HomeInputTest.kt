package app.orchard.tv.lite

import android.app.Activity
import android.content.ComponentName
import android.graphics.Bitmap
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class HomeInputTest {
    private val context = RuntimeEnvironment.getApplication()
    private class Host : HomeView.Host {
        var launched = mutableListOf<String>()
        var menus = mutableListOf<String>()
        var center = 0
        var storyChanges = 0
        override fun storyLayoutChanged() { storyChanges++ }
        val shortcuts = mutableListOf<DesktopShortcut>()
        override fun launch(app: AppEntry) { launched.add(app.key) }
        override fun openFolder(folder: AppEntry) {}
        override fun openMenu(app: AppEntry, tile: View) { menus.add(app.key) }
        override fun openControlCenter() { center++ }
        override fun activateShortcut(shortcut: DesktopShortcut) { shortcuts.add(shortcut) }
        override fun openWallpaperSettings() {}
        override fun openNetworkSettings() {}
        override fun startSaver() {}
        override fun moved(key: String, target: String) {}
        override fun inGrid(grid: Boolean) {}
    }
    @Before fun setup() { Ui.init(context); LiteSettings.init(context) }
    private fun home(host: Host): HomeView {
        val h = HomeView(context, host)
        h.setApps((0..1).map { i -> AppEntry("pkg.$i", "App $i", ComponentName("pkg.$i", "pkg.$i.Home"), false, true, Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)) })
        return h
    }
    private fun HomeView.key(action: Int, code: Int) { onKey(KeyEvent(action, code)) }
    @Test fun sharedPlaceholdersMoveTheSceneAndNonFocusedArtworkReplacesOnlyTheStaleShelf() {
        val host = Host()
        val view = home(host)
        val shared = view.apps.first().tile
        fun item(i: Int, art: Bitmap) = AppEntry("pkg.$i", "App $i",
            ComponentName("pkg.$i", "pkg.$i.Home"), false, true, art)
        view.setApps(listOf(item(0, shared), item(1, shared)))
        view.reset()
        val scene = StoryView(context)
        fun render(): List<StoryArt> {
            view.bindStory(scene, false, 0, null, false)
            return ReflectionHelpers.getField(scene, "art")
        }
        val first = render()
        val before = host.storyChanges
        view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        view.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(host.storyChanges > before)
        assertSame(first, render())
        assertEquals(1, ReflectionHelpers.getField<Int>(scene, "index"))
        val replacement = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val moved = host.storyChanges
        view.setApps(listOf(item(0, replacement), item(1, shared)))
        assertTrue(host.storyChanges > moved)
        val updated = render()
        assertNotSame(first, updated)
        assertSame(replacement, updated.first().back)
        assertSame(shared, updated.last().back)
    }

    @Test fun sameOrderRefreshKeepsRenamesAndDeepArtworkIndependent() {
        LiteSettings.chooseHomeColumns(4)
        LiteSettings.chooseHomeLayout(0)
        LiteSettings.chooseShowAllNames(true)
        val view = home(Host())
        val shared = view.apps.first().tile
        val entries = (0..18).map { i ->
            AppEntry("app.$i", "App $i", ComponentName("app.$i", "app.$i.Home"), false, true, shared)
        }
        view.setApps(entries)
        view.applySettings()
        val replacement = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val changed = entries.toMutableList()
        changed[0] = entries.first().named("My app")
        changed[16] = AppEntry("app.16", "Changed", entries[16].component, false, true, replacement)
        view.setApps(changed)
        val labels = ReflectionHelpers.getField<List<android.widget.TextView>>(view, "names")
        val tiles = ReflectionHelpers.getField<List<HomeView.TileView>>(view, "tiles")
        assertEquals("My app", labels.first().text.toString())
        assertSame(shared, tiles.first().entry.tile)
        assertSame(replacement, tiles[16].entry.tile)
        repeat(4) {
            view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
            view.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_DOWN)
        }
        assertEquals("Changed", labels[16].text.toString())
        assertEquals(View.VISIBLE, labels[16].visibility)
        assertTrue(tiles[16].lifted)
    }

    @Test fun downAndBackRestoresShelfVisibilityAcrossAllLayouts() {
        LiteSettings.chooseHomeColumns(4)
        for (mode in 0..2) for (names in listOf(false, true)) {
            LiteSettings.chooseHomeLayout(mode)
            LiteSettings.chooseShowAllNames(names)
            val view = home(Host())
            val icon = view.apps.first().tile
            view.setApps((0..12).map { i ->
                AppEntry("app.$i", "App $i", ComponentName("app.$i", "app.$i.Home"), false, true, icon)
            })
            view.reset()
            view.applySettings()
            view.measure(View.MeasureSpec.makeMeasureSpec(Ui.screenW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Ui.screenH, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, Ui.screenW, Ui.screenH)
            fun visibleTiles(): Int {
                var count = 0
                view.forEachVisibleTile {
                    assertFalse("Each tile must not add a second system focus highlight", it.isFocusable)
                    if (it.alpha > 0f) count++
                }
                return count
            }
            fun press(code: Int) {
                view.key(KeyEvent.ACTION_DOWN, code)
                view.key(KeyEvent.ACTION_UP, code)
            }
            val labels = ReflectionHelpers.getField<List<View>>(view, "names")
            val atRest = listOf(4,13,8)[mode]
            val presses = if (mode == 2) 2 else 1
            assertEquals(atRest, visibleTiles())
            repeat(3) {
                repeat(presses) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
                assertEquals(13, visibleTiles())
                if (names) {
                    assertTrue(labels.all { it.visibility == View.VISIBLE })
                    assertEquals(1f, labels[4 * presses].alpha, .001f)
                    assertEquals(.7f, labels.last().alpha, .001f)
                }
                repeat(presses) { press(KeyEvent.KEYCODE_DPAD_UP) }
                assertEquals(atRest, visibleTiles())
                if (names) assertEquals(atRest, labels.count { it.visibility == View.VISIBLE })
            }
        }
    }

    @Test fun reversingBeforeTheGridSettlesRetainsTheSecondRowUntilTheShelfArrives() {
        LiteSettings.chooseHomeColumns(4)
        LiteSettings.chooseHomeLayout(0)
        val view = home(Host())
        val icon = view.apps.first().tile
        view.setApps((0..16).map { i ->
            AppEntry("app.$i", "App $i", ComponentName("app.$i", "app.$i.Home"), false, true, icon)
        })
        view.applySettings()
        val tiles = ReflectionHelpers.getField<List<View>>(view, "tiles")
        fun step(fraction: Float) {
            ReflectionHelpers.callInstanceMethod<Unit>(view, "revealGridRows",
                ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType, fraction))
            ReflectionHelpers.setField(view, "gridBlend", fraction)
        }
        step(.6f)
        assertTrue(tiles.all { it.alpha == 1f })
        step(.2f)
        assertEquals(.5f, tiles[4].alpha, .001f)
        step(.3f)
        assertTrue(tiles[4].alpha in .7f.. .8f)
        step(0f)
        assertTrue(tiles.take(4).all { it.alpha == 1f })
        assertTrue(tiles.drop(4).all { it.alpha == 0f })
    }

    @Test fun refreshingArtworkPreservesOkButRemovingThePressedTileCancelsIt() {
        val host = Host()
        val view = home(host)
        view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        view.setApps(home(Host()).apps)
        view.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("pkg.0"), host.launched)
        view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        view.setApps(view.apps.drop(1))
        view.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("pkg.0"), host.launched)
    }

    @Test fun changedLaunchActivityOrWindowFocusCancelsPendingHomeActions() {
        val host = Host()
        val view = home(host)
        val first = view.apps.first()
        val other = AppEntry(first.key, first.label, ComponentName(first.key, "Other"), false, true, first.tile)
        view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        view.setApps(listOf(other, view.apps.last()))
        view.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU)
        view.setApps(listOf(view.apps.last(), first))
        view.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU)
        view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        view.onWindowFocusChanged(false)
        view.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(host.launched.isEmpty())
        assertTrue(host.menus.isEmpty())
        view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        view.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("pkg.0"), host.launched)
    }

    @Test fun onlyBackStartedOnHomeReturnsFromTheToolbar() {
        val view = home(Host())
        val tiles = ReflectionHelpers.getField<List<HomeView.TileView>>(view, "tiles")
        val back = KeyEvent.KEYCODE_BACK
        view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(tiles.none { it.lifted })
        view.key(KeyEvent.ACTION_UP, back)
        assertTrue(tiles.none { it.lifted })
        view.key(KeyEvent.ACTION_DOWN, back)
        view.onKey(KeyEvent(1L, 2L, KeyEvent.ACTION_UP, back, 0, 0, -1, 0, KeyEvent.FLAG_CANCELED))
        assertTrue(tiles.none { it.lifted })
        view.key(KeyEvent.ACTION_DOWN, back)
        view.onWindowFocusChanged(false)
        view.key(KeyEvent.ACTION_UP, back)
        assertTrue(tiles.none { it.lifted })
        view.onWindowFocusChanged(true)
        view.key(KeyEvent.ACTION_DOWN, back)
        view.key(KeyEvent.ACTION_UP, back)
        assertTrue(tiles.first().lifted)
    }

    @Test fun albumBrowsingDoesNotOpenTheMenuOfTheTileBelowIt() {
        val host = Host()
        val view = home(host)
        val strip = FamilyStrip(context)
        view.addView(strip)
        ReflectionHelpers.setField(view, "strip", strip)
        fun key(code: Int) { view.key(KeyEvent.ACTION_DOWN, code); view.key(KeyEvent.ACTION_UP, code) }
        key(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(strip.browsing)
        key(KeyEvent.KEYCODE_MENU)
        assertTrue(host.menus.isEmpty())
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_MENU)
        assertEquals(listOf("pkg.0"), host.menus)
    }

    @Test fun inputFooterActivatesOnlyAfterTheLastRowAndReturnsToTheSameTile() {
        LiteSettings.chooseHomeColumns(4)
        LiteSettings.chooseOneRowHome(true)
        val host = Host()
        val view = home(host)
        val icon = view.apps.first().tile
        view.setApps(List(7) { i -> AppEntry("pkg.$i", "App $i", ComponentName("pkg.$i", "Home"), false, true, icon) })
        fun key(code: Int) { view.key(KeyEvent.ACTION_DOWN, code); view.key(KeyEvent.ACTION_UP, code) }
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_MENU)
        assertTrue(host.menus.isEmpty())
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(DesktopShortcut.Input), host.shortcuts)
        assertTrue(host.launched.isEmpty())
        key(KeyEvent.KEYCODE_DPAD_UP)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, host.launched.size)
        assertEquals(view.apps[4].key, host.launched.first())
    }

    @Test fun changingRowsKeepsOneLiftedTileEvenWhenMovingToAndFromTheToolbar() {
        LiteSettings.chooseHomeColumns(4)
        LiteSettings.chooseOneRowHome(false)
        val view = home(Host())
        val icon = view.apps.first().tile
        view.setApps(List(16) { i -> AppEntry("pkg.$i", "App $i", ComponentName("pkg.$i", "Home"), false, true, icon) })
        val tiles = ReflectionHelpers.getField<List<HomeView.TileView>>(view, "tiles")
        fun step(key: Int, index: Int) {
            view.key(KeyEvent.ACTION_DOWN, key)
            assertEquals(if (index < 0) emptyList() else listOf(index), tiles.indices.filter { tiles[it].lifted })
        }
        step(KeyEvent.KEYCODE_DPAD_UP, -1)
        step(KeyEvent.KEYCODE_DPAD_DOWN, 0)
        for (i in listOf(4, 8, 12)) step(KeyEvent.KEYCODE_DPAD_DOWN, i)
        for (i in listOf(8, 4, 0)) step(KeyEvent.KEYCODE_DPAD_UP, i)
    }

    @Test fun phoneOrderArrivingDuringMoveIsDisplayedOnExit() {
        val view = home(Host())
        view.startMove(view.apps.first())
        val remote = view.apps.reversed()
        view.setApps(remote)
        view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        view.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(remote.map { it.key }, view.apps.map { it.key })
    }

    @Test fun customButtonsSupportDpadAndReturnToTheOriginTile() {
        val host = Host()
        val home = home(host)
        assertEquals(1, home.topRight.childCount)
        val actions = listOf(DesktopShortcut.Network, DesktopShortcut.Clean, DesktopShortcut.Input)
        actions.forEach { assertTrue(LiteSettings.toggleShortcut(it)) }
        assertFalse(LiteSettings.toggleShortcut(DesktopShortcut.Power))
        home.applySettings()
        val labels = (0 until home.topRight.childCount).map { home.topRight.getChildAt(it).contentDescription }
        assertEquals(actions.map { context.getString(it.label) } + context.getString(R.string.cc_title), labels)
        fun key(code: Int) { home.key(KeyEvent.ACTION_DOWN, code); home.key(KeyEvent.ACTION_UP, code) }
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        key(KeyEvent.KEYCODE_DPAD_UP)
        for (action in actions.asReversed()) {
            key(KeyEvent.KEYCODE_DPAD_LEFT)
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(action, host.shortcuts.last())
        }
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("pkg.1"), host.launched)
        assertEquals(actions.asReversed(), host.shortcuts)
        assertEquals(0, host.center)
        Kids.init(context)
        Kids.chooseAllowed(listOf("pkg.1"))
        Kids.chooseEnabled(true)
        Kids.start()
        home.applySettings()
        assertEquals(1, home.topRight.childCount)
        Kids.leave()
        home.applySettings()
        assertEquals(4, home.topRight.childCount)
    }

    @Test fun capsulesAndWrappingOnlyOnOccupiedDockAndGridSlots() {
        LiteSettings.chooseOneRowHome(true)
        LiteSettings.chooseHomePlate(true)
        LiteSettings.chooseIconShape(2)
        LiteSettings.chooseHomeColumns(10)
        LiteSettings.chooseAppNameStyle(1)
        val home = HomeView(context, Host())
        val icon = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        home.setApps((0..13).map { i ->
            AppEntry("pkg.$i", "App $i", ComponentName("pkg.$i", "pkg.$i.Home"), false, true, icon)
        })
        home.applySettings()
        home.reset()
        val names = ReflectionHelpers.getField<List<View>>(home, "names")
        fun step(code: Int, index: Int) {
            home.key(KeyEvent.ACTION_DOWN, code)
            assertEquals(index, ReflectionHelpers.getField<Int>(home, "focus"))
        }
        assertTrue(names.take(10).all { it.background != null })
        step(KeyEvent.KEYCODE_DPAD_LEFT, 9)
        step(KeyEvent.KEYCODE_DPAD_RIGHT, 0)
        step(KeyEvent.KEYCODE_DPAD_DOWN, 10)
        assertTrue(names.take(10).all { it.background != null })
        assertTrue(names.drop(10).all { it.background == null })
        step(KeyEvent.KEYCODE_DPAD_LEFT, 13)
        step(KeyEvent.KEYCODE_DPAD_RIGHT, 10)
        step(KeyEvent.KEYCODE_DPAD_UP, 0)
        assertTrue(names.take(10).all { it.background != null })
    }

    @Test fun magicLabelFollowsOnlyTheTopRowAndHidesWhenCovered() {
        LiteSettings.chooseOneRowHome(false)
        LiteSettings.chooseHomeColumns(8)
        LiteSettings.chooseAppNameStyle(2)
        LiteSettings.chooseDockWave(false)
        val home = HomeView(context, Host())
        val icon = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val choices = (0..16).map { i ->
            AppEntry("pkg.$i", "App $i", ComponentName("pkg.$i", "pkg.$i.Home"), false, true, icon)
        }
        home.setApps(choices)
        val bubble = ReflectionHelpers.getField<View>(home, "shelfName")
        val names = ReflectionHelpers.getField<List<View>>(home, "names")
        val plate = ReflectionHelpers.getField<View>(home, "plate")
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            host.get().setContentView(home)
            // Attach the native View and dispatch the queued window-focus event before the first draw.
            shadowOf(Looper.getMainLooper()).idle()
            host.windowFocusChanged(true)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("Home must be attached to a focused window", home.hasWindowFocus())
            // Robolectric API 28 can focus the host but leave its simulated window GONE.
            // Supply the window-manager visibility event, without changing any Home state.
            val window = ReflectionHelpers.getField<Any>(home, "mAttachInfo")
            fun showWindow(visibility: Int) {
                ReflectionHelpers.setField(window, "mWindowVisibility", visibility)
                home.dispatchWindowVisibilityChanged(visibility)
                assertEquals(visibility, home.windowVisibility)
            }
            showWindow(View.VISIBLE)
            home.setIconActive(true)
            for (showPlate in listOf(true, false)) {
                LiteSettings.chooseHomePlate(showPlate)
                home.applySettings()
                home.reset()
                assertEquals(if (showPlate) View.VISIBLE else View.INVISIBLE, plate.visibility)
                assertEquals(View.VISIBLE, bubble.visibility)
                assertTrue(names.none { it.visibility == View.VISIBLE })
                home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
                // Advancing the looper also runs animation frames. Advance the clock
                // independently so a slow frame cannot jump past the bubble deadline.
                assertEquals(5000L, DockSize.BUBBLE_HOLD_MS)
                fun elapse(ms: Long) {
                    org.robolectric.shadows.ShadowSystemClock.advanceBy(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
                    shadowOf(Looper.getMainLooper()).idle()
                }
                elapse(2500L)
                home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
                elapse(3000L)
                assertEquals(View.VISIBLE, bubble.visibility)
                elapse(2000L)
                assertEquals(View.INVISIBLE, bubble.visibility)
                home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)
                assertEquals(View.VISIBLE, bubble.visibility)
                showWindow(View.GONE)
                assertEquals(View.INVISIBLE, bubble.visibility)
                showWindow(View.VISIBLE)
                assertEquals(View.VISIBLE, bubble.visibility)
                home.setIconCovered(true)
                assertEquals(View.INVISIBLE, bubble.visibility)
                home.setIconCovered(false)
                assertEquals(View.VISIBLE, bubble.visibility)
                // Three left presses wrapped from column zero to five.
                for (index in listOf(13, 16)) {
                    home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
                    assertEquals(View.INVISIBLE, bubble.visibility)
                    assertEquals(listOf(index), names.indices.filter { names[it].visibility == View.VISIBLE })
                }
            }
            home.setIconActive(false)
        }
    }

    @Test fun previewPlateTracksTileHeightsKeepingTheSixColumnInset() {
        LiteSettings.chooseOneRowHome(false)
        LiteSettings.chooseHomePlate(true)
        val home = HomeView(context, Host())
        val icon = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        home.setApps((0..5).map { i ->
            AppEntry("pkg.$i", "App $i", ComponentName("pkg.$i", "pkg.$i.Home"), false, true, icon)
        })
        val plate = ReflectionHelpers.getField<View>(home, "plate")
        for (size in 0..2) {
            LiteSettings.chooseDockSize(size)
            val dimensions = (4..8).map { columns ->
                LiteSettings.chooseHomeColumns(columns)
                home.applySettings()
                val inset = ReflectionHelpers.getField<Float>(home, "topRowY") -
                    ReflectionHelpers.getField<Float>(home, "plateTop")
                assertEquals(20f * DockSize.scale(size), inset, .002f)
                plate.layoutParams.width to plate.layoutParams.height
            }
            assertEquals(1, dimensions.map { it.first }.distinct().size)
            assertTrue(dimensions.zipWithNext().all { (a, b) -> a.second > b.second })
        }
    }

    @Test fun missingMenuReleaseOpensOnceOnOriginalTileOnly() {
        val host = Host()
        val view = home(host)
        Robolectric.buildActivity(Activity::class.java).setup().use { activity ->
            val main = shadowOf(Looper.getMainLooper())
            activity.get().setContentView(view)
            main.idle()
            activity.windowFocusChanged(true)
            main.idle()
            assertTrue(view.hasWindowFocus())
            view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU)
            main.idleFor(350, java.util.concurrent.TimeUnit.MILLISECONDS)
            assertEquals(listOf("pkg.0"), host.menus)
            view.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU)
            view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU)
            view.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
            main.idleFor(350, java.util.concurrent.TimeUnit.MILLISECONDS)
            assertEquals(listOf("pkg.0"), host.menus)
            assertTrue(host.launched.isEmpty())
        }
    }

    @Test fun menuOnTileOpensItsMenuForAllIconVisibilityModes() {
        for (mode in 0..2) {
            LiteSettings.chooseSettingsIconVisibility(mode)
            val host = Host(); val home = home(host)
            home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU); home.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU)
            assertEquals(listOf("pkg.0"), host.menus)
            assertEquals(0, host.center)
        }
    }
    @Test fun directionBetweenConfirmDownAndUpDoesNotLaunchNewTile() {
        val host = Host(); val home = home(host)
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        home.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(emptyList<String>(), host.launched)
    }
    @Test fun pointerClickCancelsAnEarlierConfirm() {
        val host = Host(); val home = home(host)
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        val tap = HomeView::class.java.getDeclaredMethod("tapped", Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        tap.invoke(home, 1, false)
        home.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("pkg.1"), host.launched)
    }
    @Test fun orphanOrMovedMenuReleaseDoesNotOpenAMenu() {
        val host = Host(); val home = home(host)
        home.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU)
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU)
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        home.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU)
        assertEquals(emptyList<String>(), host.menus)
        assertEquals(0, host.center)
    }
    @Test fun hiddenOrCoveredToolbarDoesNotInterceptTouchesOrFinishAnEarlierKey() {
        LiteSettings.chooseSettingsIconVisibility(2)
        LiteSettings.toggleShortcut(DesktopShortcut.Network)
        val host = Host()
        val home = home(host)
        home.setIconActive(true)
        fun allClickable(visible: Boolean) = (0 until home.topRight.childCount)
            .all { home.topRight.getChildAt(it).isClickable == visible }
        assertTrue(allClickable(false))
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(allClickable(true))
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        home.setIconCovered(true)
        assertTrue(allClickable(false))
        home.setIconCovered(false)
        home.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(0, host.center)
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SETTINGS)
        home.setIconActive(false)
        home.setIconActive(true)
        home.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SETTINGS)
        assertEquals(0, host.center)
    }

    @Test fun settingsKeyOpensOnceOnlyForItsOwnCompletedPress() {
        val host = Host()
        val home = home(host)
        val settings = KeyEvent.KEYCODE_SETTINGS
        home.key(KeyEvent.ACTION_UP, settings)
        home.key(KeyEvent.ACTION_DOWN, settings)
        home.onKey(KeyEvent(1L, 2L, KeyEvent.ACTION_UP, settings, 0, 0, -1, 0, KeyEvent.FLAG_CANCELED))
        home.key(KeyEvent.ACTION_DOWN, settings)
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        home.key(KeyEvent.ACTION_UP, settings)
        assertEquals(0, host.center)
        home.key(KeyEvent.ACTION_DOWN, settings)
        home.key(KeyEvent.ACTION_UP, settings)
        home.key(KeyEvent.ACTION_UP, settings)
        assertEquals(1, host.center)
    }
    @Test fun menuOnPillOpensControlCenter() {
        val host = Host(); val home = home(host)
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MENU); home.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MENU)
        assertEquals(1, host.center)
        assertEquals(emptyList<String>(), host.menus)
    }

    @Test fun resizingKeepsTheSelectedAppAndCancelsAnOldConfirmPress() {
        val host = Host(); val home = home(host)
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)
        for (size in listOf(0, 2, 1)) {
            home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
            LiteSettings.chooseDockSize(size)
            home.applySettings()
            home.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
            assertEquals(emptyList<String>(), host.launched)
        }
        home.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        home.key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf("pkg.1"), host.launched)
    }
}
