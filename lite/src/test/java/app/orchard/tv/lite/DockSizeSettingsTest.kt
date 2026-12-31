package app.orchard.tv.lite

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.KeyEvent
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DockSizeSettingsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private fun reset() { LiteSettings::class.java.getDeclaredField("prefs").apply { isAccessible = true }.set(LiteSettings, null) }
    @Before fun before() { reset(); prefs.edit().clear().commit() }
    @After fun after() { reset(); prefs.edit().clear().commit() }

    @Test fun iconShapeDefaultsToExistingArtAndSurvivesReload() {
        LiteSettings.init(context)
        assertEquals(0, LiteSettings.iconShape)
        for (value in listOf(1, 2, 0)) {
            LiteSettings.chooseIconShape(value)
            LiteSettings.chooseIconShape(-1)
            reset()
            LiteSettings.init(context)
            assertEquals(value, LiteSettings.iconShape)
        }
        prefs.edit().putInt("icon_shape", 99).commit()
        reset()
        LiteSettings.init(context)
        assertEquals(0, LiteSettings.iconShape)
    }

    @Test fun toolbarPreservesSelectionOrderAndValidatesOldOrMalformedPreferences() {
        LiteSettings.init(context)
        assertTrue(LiteSettings.desktopShortcuts.isEmpty())
        listOf(DesktopShortcut.Power, DesktopShortcut.Network, DesktopShortcut.Input).forEach { assertTrue(LiteSettings.toggleShortcut(it)) }
        assertFalse(LiteSettings.toggleShortcut(DesktopShortcut.Clean))
        assertTrue(LiteSettings.toggleShortcut(DesktopShortcut.Network))
        assertTrue(LiteSettings.toggleShortcut(DesktopShortcut.Wallpaper))
        reset(); LiteSettings.init(context)
        assertEquals(listOf(DesktopShortcut.Power, DesktopShortcut.Input, DesktopShortcut.Wallpaper), LiteSettings.desktopShortcuts)
        prefs.edit().putString("desktop_shortcuts", "removed,network,network,input,clean,power").commit()
        reset(); LiteSettings.init(context)
        assertEquals(listOf(DesktopShortcut.Network, DesktopShortcut.Input, DesktopShortcut.Clean), LiteSettings.desktopShortcuts)
    }

    @Test fun oldInstallKeepsOriginalDockAndOtherSettings() {
        prefs.edit().putInt("home_columns", 4).putBoolean("compact_dock_corners", true).commit()
        LiteSettings.init(context)
        assertEquals(1, LiteSettings.dockSize)
        assertFalse(prefs.contains("dock_size"))
        assertEquals(4, LiteSettings.homeColumns)
        assertEquals(152f, HomeView.TILE_W, .001f)
        assertEquals(832f, HomeView.TILE_W * 4 + HomeView.GAP * 3, .001f)
        assertEquals(21.5f, DockSize.corner(100f, 0), .001f)
        assertTrue(LiteSettings.dockWaveEnabled)
        assertFalse(prefs.contains("dock_wave"))
    }

    @Test fun homeColumnsAndLegacyTitleSurviveRestartWithoutChangingFamilyChoices() {
        prefs.edit().putInt("app_name_style", 2).commit()
        LiteSettings.init(context)
        assertEquals(6, LiteSettings.homeColumns)
        assertEquals(4..6, FamilyDesktop.COLUMNS)
        for (columns in 4..8) {
            LiteSettings.chooseHomeColumns(columns)
            reset(); LiteSettings.init(context)
            assertEquals(columns, LiteSettings.homeColumns)
            assertTrue(LiteSettings.largeAppTitle)
            assertFalse(LiteSettings.showAllNames)
        }
        LiteSettings.chooseHomeColumns(9)
        assertEquals(8, LiteSettings.homeColumns)
        LiteSettings.chooseIconShape(1)
        LiteSettings.chooseHomeColumns(10)
        LiteSettings.chooseIconShape(0)
        assertEquals(8, LiteSettings.homeColumns)
        reset(); LiteSettings.init(context)
        assertEquals(8, LiteSettings.homeColumns)
        LiteSettings.chooseIconShape(2)
        assertEquals(10, LiteSettings.homeColumns)
        LiteSettings.chooseHomeColumns(9)
        reset(); LiteSettings.init(context)
        assertEquals(9, LiteSettings.homeColumns)
        prefs.edit().putInt("home_columns", 11).commit()
        reset(); LiteSettings.init(context)
        assertEquals(6, LiteSettings.homeColumns)
    }

    @Test fun dockAnimationChoiceSurvivesReload() {
        LiteSettings.init(context)
        for (enabled in listOf(false, true)) {
            LiteSettings.chooseDockWave(enabled)
            reset(); LiteSettings.init(context)
            assertEquals(enabled, LiteSettings.dockWaveEnabled)
        }
    }

    @Test fun changedSizeSurvivesRestartAndKeepsDockLength() {
        LiteSettings.init(context)
        LiteSettings.chooseHomeColumns(5)
        var previous = 0f
        for (size in 0..2) {
            LiteSettings.chooseDockSize(size)
            reset(); LiteSettings.init(context)
            assertEquals(size, LiteSettings.dockSize)
            assertTrue(HomeView.TILE_W > previous)
            previous = HomeView.TILE_W
            assertEquals(832f, HomeView.TILE_W * 5 + HomeView.GAP * 4, .001f)
            assertEquals(896f, 960f - 2 * (HomeView.TILE_MARGIN - HomeView.PLATE_PAD_H), .001f)
            assertEquals(86f, HomeView.MARGIN, 0f)
        }
        LiteSettings.chooseDockSize(-1); LiteSettings.chooseDockSize(99)
        assertEquals(2, LiteSettings.dockSize)
        prefs.edit().putInt("dock_size", -8).commit()
        reset(); LiteSettings.init(context)
        assertEquals(1, LiteSettings.dockSize)
    }

    @Test fun clockAndStatusInsetsFollowSizeChangesOnTheExistingHomeView() {
        Ui.init(context)
        LiteSettings.init(context)
        LiteSettings.chooseShowDeviceCapacity(false)
        val home = HomeView(context, object : HomeView.Host {
            override fun launch(app: AppEntry) {}
            override fun openFolder(folder: AppEntry) {}
            override fun openMenu(app: AppEntry, tile: View) {}
            override fun openControlCenter() {}
            override fun activateShortcut(shortcut: DesktopShortcut) {}
            override fun openWallpaperSettings() {}
            override fun openNetworkSettings() {}
            override fun startSaver() {}
            override fun moved(key: String, target: String) {}
            override fun inGrid(grid: Boolean) {}
        })
        for (position in listOf(0, 3, 2)) {
            LiteSettings.chooseClockPosition(position)
            for (size in listOf(0, 2, 1)) {
                LiteSettings.chooseDockSize(size)
                home.applySettings()
                home.measure(View.MeasureSpec.makeMeasureSpec(Ui.screenW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(Ui.screenH, View.MeasureSpec.EXACTLY))
                home.layout(0, 0, Ui.screenW, Ui.screenH)
                val margin = Ui.pxi(DockSize.TILE_INSET)
                val clockParams = home.clock.layoutParams as FrameLayout.LayoutParams
                val room = maxOf(margin, Ui.screenW - home.topRight.left + Ui.pxi(6f))
                val clockMargin = if (position == 2) room else margin
                assertEquals(clockMargin, clockParams.leftMargin)
                val endMargin = if (position == 3) Ui.screenW - home.networkSpeed.left + Ui.pxi(6f) else room
                assertEquals(endMargin, clockParams.rightMargin)
                val gear = home.topRight.getChildAt(home.topRight.childCount - 1) as StatusPill
                assertEquals(Ui.screenW - margin, home.topRight.right - gear.restingGearRightInset)
                when (position) {
                    0, 3 -> assertEquals(margin, home.clock.left)
                    2 -> assertEquals(Ui.screenW / 2f, (home.clock.left + home.clock.right) / 2f, 1f)
                }
            }
        }
    }

    @Test fun desktopMetricsDefaultToCompactMemoryAndNetworkSpeedAndRespectOptOut() {
        LiteSettings.init(context)
        assertEquals(2, LiteSettings.deviceCapacityDisplay.position)
        assertTrue(LiteSettings.showHomeNetworkSpeed)
        assertFalse(prefs.contains("device_capacity_position"))
        assertFalse(prefs.contains("show_home_network_speed"))
        prefs.edit().putBoolean("show_device_capacity", false).putBoolean("show_home_network_speed", false).commit()
        reset(); LiteSettings.init(context)
        assertFalse(LiteSettings.showDeviceCapacity)
        assertFalse(LiteSettings.showHomeNetworkSpeed)
    }

    @Test fun oldClockAndMemorySelectionsMigrateAndPersist() {
        prefs.edit().putInt("halo_clock_position", 1).putBoolean("clock_right", true)
            .putBoolean("show_device_capacity", false).apply()
        LiteSettings.init(context)
        assertEquals(0, LiteSettings.clockPosition)
        assertEquals(0, prefs.getInt("clock_position", -1))
        assertFalse(prefs.getBoolean("clock_right", true))
        assertFalse(LiteSettings.showDeviceCapacity)
        for (previous in 0..2) {
            prefs.edit().putInt("device_capacity_position", previous)
                .putBoolean("show_device_capacity", previous == 0).apply()
            reset(); LiteSettings.init(context)
            assertEquals(previous != 0, LiteSettings.showDeviceCapacity)
            assertEquals(previous, LiteSettings.deviceCapacityDisplay.position)
            assertEquals(previous, prefs.getInt("device_capacity_position", -1))
        }
        LiteSettings.chooseShowDeviceCapacity(false)
        LiteSettings.chooseClockPosition(3)
        reset(); LiteSettings.init(context)
        assertEquals(3, LiteSettings.clockPosition)
        assertFalse(LiteSettings.showDeviceCapacity)
        assertEquals(0, prefs.getInt("device_capacity_position", -1))
        LiteSettings.chooseClockPosition(1)
        assertEquals(3, LiteSettings.clockPosition)
    }

    @Test fun verticalZoomPivotFollowsShapeAndSizeOnTheExistingView() {
        Ui.init(context)
        LiteSettings.init(context)
        val home = HomeView(context, object : HomeView.Host {
            override fun launch(app: AppEntry) {}
            override fun openFolder(folder: AppEntry) {}
            override fun openMenu(app: AppEntry, tile: View) {}
            override fun openControlCenter() {}
            override fun activateShortcut(shortcut: DesktopShortcut) {}
            override fun openWallpaperSettings() {}
            override fun openNetworkSettings() {}
            override fun startSaver() {}
            override fun moved(key: String, target: String) {}
            override fun inGrid(grid: Boolean) {}
        })
        val image = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        home.setApps((1..10).map { AppEntry("p.$it", "App $it", ComponentName("p.$it", "p.$it.Main"), false, true, image) })
        home.reset()
        for (shape in listOf(0, 1, 2, 0)) {
            LiteSettings.chooseIconShape(shape)
            for (cols in DockSize.columns(shape)) {
                LiteSettings.chooseHomeColumns(cols)
                home.applySettings()
                home.measure(View.MeasureSpec.makeMeasureSpec(Ui.screenW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(Ui.screenH, View.MeasureSpec.EXACTLY))
                home.layout(0, 0, Ui.screenW, Ui.screenH)
                var count = 0
                home.forEachVisibleTile { view ->
                    assertEquals(view.height / 2f, view.pivotY, .01f)
                    assertEquals(if (count == 0) DockSize.FOCUS_SCALE else 1f, view.scaleY, .001f)
                    if (shape != 0) assertEquals(view.width, view.height)
                    count++
                }
                assertTrue(count >= cols)
                fun slots(): List<Float> {
                    val left = mutableListOf<Float>()
                    home.forEachVisibleTile { view ->
                        left.add(view.translationX)
                    }
                    return left
                }
                val original = slots()
                for (key in listOf(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT)) {
                    assertTrue(home.onKey(KeyEvent(KeyEvent.ACTION_DOWN, key)))
                    home.onKey(KeyEvent(KeyEvent.ACTION_UP, key))
                    assertEquals(original, slots())
                }
            }
        }
    }

    @Test fun hidingAppsDoesNotMoveRightGearOrMetrics() {
        Ui.init(context)
        LiteSettings.init(context)
        LiteSettings.chooseHomeColumns(6)
        LiteSettings.chooseDockSize(2)
        LiteSettings.chooseShowHomeNetworkSpeed(true)
        val home = HomeView(context, object : HomeView.Host {
            override fun launch(app: AppEntry) {}
            override fun openFolder(folder: AppEntry) {}
            override fun openMenu(app: AppEntry, tile: View) {}
            override fun openControlCenter() {}
            override fun activateShortcut(shortcut: DesktopShortcut) {}
            override fun openWallpaperSettings() {}
            override fun openNetworkSettings() {}
            override fun startSaver() {}
            override fun moved(key: String, target: String) {}
            override fun inGrid(grid: Boolean) {}
        })
        val icon = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val apps = (1..7).map { AppEntry("pkg.$it", "App $it", ComponentName("pkg.$it", "pkg.$it.Home"), false, true, icon) }
        fun layout() {
            home.measure(View.MeasureSpec.makeMeasureSpec(Ui.screenW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Ui.screenH, View.MeasureSpec.EXACTLY))
            home.layout(0, 0, Ui.screenW, Ui.screenH)
        }
        for (count in listOf(1, 3, 7)) {
            val slot = HomeView.COLS - 1
            val dockEdge = Ui.pxi(HomeView.TILE_MARGIN + slot * (HomeView.TILE_W + HomeView.GAP) + HomeView.TILE_W)
            home.setApps(apps.take(count))
            LiteSettings.chooseShowDeviceCapacity(true)
            for (gearPosition in listOf(1, 2)) {
                LiteSettings.chooseShowHomeGreeting(gearPosition == 1)
                LiteSettings.chooseClockPosition(0)
                home.applySettings()
                layout()
                val gear = home.topRight.getChildAt(home.topRight.childCount - 1) as StatusPill
                assertEquals(Ui.screenW - Ui.pxi(DockSize.TILE_INSET), home.topRight.right - gear.restingGearRightInset)
                assertEquals(Ui.screenW - Ui.pxi(DockSize.TILE_INSET), home.memoryPill.right)
                assertTrue(home.networkSpeed.right < home.memoryPill.left)
                val expected = home.clock.greetingGeometry(home.clock.width)?.let { it.centerY + home.clock.top } ?: Ui.px(44f)
                assertEquals(Ui.pxi(89f), home.topRight.top)
                assertEquals(expected, (home.memoryPill.top + home.memoryPill.bottom) / 2f, 1f)
                assertEquals(expected, (home.networkSpeed.top + home.networkSpeed.bottom) / 2f, 1f)
            }
            LiteSettings.chooseClockPosition(3)
            home.applySettings()
            layout()
            assertTrue(home.clock.width > Ui.pxi(200f))
            assertTrue(home.clock.right <= home.topRight.left || home.clock.bottom <= home.topRight.top)
        }
        LiteSettings.chooseShowDeviceCapacity(false)
        home.applySettings()
        layout()
        assertEquals(View.INVISIBLE, home.memoryPill.visibility)
        assertEquals(Ui.screenW - Ui.pxi(DockSize.TILE_INSET), home.networkSpeed.right)
    }

    @Test fun cornerStatusPillsAndControlsFitBesideEveryClockPosition() {
        Ui.init(context)
        LiteSettings.init(context)
        LiteSettings.chooseShowHomeNetworkSpeed(true)
        LiteSettings.chooseShowHomeGreeting(false)
        assertEquals(1, LiteSettings.settingsIconPosition)
        listOf(DesktopShortcut.Input, DesktopShortcut.Power, DesktopShortcut.Wallpaper).forEach { LiteSettings.toggleShortcut(it) }
        val home = HomeView(context, object : HomeView.Host {
            override fun launch(app: AppEntry) {}
            override fun openFolder(folder: AppEntry) {}
            override fun openMenu(app: AppEntry, tile: View) {}
            override fun openControlCenter() {}
            override fun activateShortcut(shortcut: DesktopShortcut) {}
            override fun openWallpaperSettings() {}
            override fun openNetworkSettings() {}
            override fun startSaver() {}
            override fun moved(key: String, target: String) {}
            override fun inGrid(grid: Boolean) {}
        })
        LiteSettings.chooseClockSizeMode(2)
        fun overlaps(first: View, second: View) =
            first.left < second.right && second.left < first.right &&
                first.top < second.bottom && second.top < first.bottom
        for (gear in 0..1) {
            prefs.edit().putInt("settings_icon_position", gear).putInt("clock_position", 1).commit()
            reset()
            LiteSettings.init(context)
            assertEquals(1, LiteSettings.settingsIconPosition)
            assertEquals(0, LiteSettings.clockPosition)
            for (dock in 0..2) {
                LiteSettings.chooseDockSize(dock)
                for (clock in listOf(0, 2, 3)) {
                    LiteSettings.chooseClockPosition(clock)
                    home.applySettings()
                    home.measure(View.MeasureSpec.makeMeasureSpec(Ui.screenW, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(Ui.screenH, View.MeasureSpec.EXACTLY))
                    home.layout(0, 0, Ui.screenW, Ui.screenH)
                    assertEquals(4, home.topRight.childCount)
                    assertTrue(home.topRight.width >= 4 * Ui.pxi(40f))
                    assertTrue(home.topRight.left >= 0 && home.topRight.right <= Ui.screenW)
                    val description = "clock=$clock, dock=$dock, gear=$gear"
                    assertFalse(description, overlaps(home.clock, home.topRight))
                    val margin = Ui.pxi(DockSize.TILE_INSET)
                    assertEquals(Ui.pxi(110f), home.networkSpeed.width)
                    assertEquals(Ui.pxi(72f), home.memoryPill.width)
                    assertEquals(Ui.pxi(19f), home.memoryPill.height)
                    assertEquals((home.memoryPill.top + home.memoryPill.bottom) / 2f,
                        (home.networkSpeed.top + home.networkSpeed.bottom) / 2f, 1f)
                    assertTrue(home.networkSpeed.right < home.memoryPill.left)
                    assertTrue((home.networkSpeed.left + home.networkSpeed.right) / 2 > Ui.screenW / 2)
                    assertEquals(Ui.screenW - margin, home.memoryPill.right)
                    for (metric in listOf(home.networkSpeed, home.memoryPill)) {
                        assertFalse(description, overlaps(metric, home.clock))
                        assertFalse(description, overlaps(metric, home.topRight))
                        assertFalse(metric.isFocusable)
                    }
                    assertEquals(Ui.pxi(89f), home.topRight.top)
                    if (clock == 3) assertTrue(home.clock.bottom <= home.topRight.top)
                    val gearButton = home.topRight.getChildAt(home.topRight.childCount - 1) as StatusPill
                    assertEquals(Ui.screenW - margin, home.topRight.right - gearButton.restingGearRightInset)
                }
            }
        }
    }

}
