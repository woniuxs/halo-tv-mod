package app.orchard.tv.settings

import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DockSizeSettingsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    @Before fun before() { reset(); prefs.edit().clear().commit() }
    @After fun after() { reset(); prefs.edit().clear().commit() }
    private fun reset() { ReflectionHelpers.setStaticField(AerialSettings::class.java, "started", false) }

    @Test fun iconShapeDefaultsToExistingArtAndSurvivesReload() {
        AerialSettings.init(context)
        assertEquals(0, AerialSettings.iconShape)
        for (value in listOf(1, 2, 0)) {
            AerialSettings.chooseIconShape(value)
            AerialSettings.chooseIconShape(-1)
            reset()
            AerialSettings.init(context)
            assertEquals(value, AerialSettings.iconShape)
        }
        prefs.edit().putInt("icon_shape", 99).commit()
        reset()
        AerialSettings.init(context)
        assertEquals(0, AerialSettings.iconShape)
    }

    @Test fun upgradeWithoutPreferenceKeepsDefaultWithoutOverwritingOtherChoices() {
        prefs.edit().putInt("home_columns", 6).putBoolean("compact_dock_corners", true).commit()
        AerialSettings.init(context)
        assertEquals(1, AerialSettings.dockSize)
        assertFalse(prefs.contains("dock_size"))
        assertEquals(6, AerialSettings.homeColumns)
        assertEquals(21.5f, DockSize.corner(100f, 0), .001f)
        assertTrue(AerialSettings.dockWaveEnabled)
        assertFalse(prefs.contains("dock_wave"))
    }

    @Test fun homeColumnsAndLegacyTitleSurviveRestartWithoutChangingFamilyChoices() {
        prefs.edit().putInt("app_name_style", 2).commit()
        AerialSettings.init(context)
        assertEquals(6, AerialSettings.homeColumns)
        assertEquals(4..6, FamilyDesktop.COLUMNS)
        for (columns in 4..8) {
            AerialSettings.chooseHomeColumns(columns)
            reset(); AerialSettings.init(context)
            assertEquals(columns, AerialSettings.homeColumns)
            assertTrue(AerialSettings.largeAppTitle)
            assertFalse(AerialSettings.showAllNames)
        }
        AerialSettings.chooseHomeColumns(9)
        assertEquals(8, AerialSettings.homeColumns)
        AerialSettings.chooseIconShape(1)
        AerialSettings.chooseHomeColumns(10)
        AerialSettings.chooseIconShape(0)
        assertEquals(8, AerialSettings.homeColumns)
        reset(); AerialSettings.init(context)
        assertEquals(8, AerialSettings.homeColumns)
        AerialSettings.chooseIconShape(2)
        assertEquals(10, AerialSettings.homeColumns)
        AerialSettings.chooseHomeColumns(9)
        reset(); AerialSettings.init(context)
        assertEquals(9, AerialSettings.homeColumns)
        prefs.edit().putInt("home_columns", 11).commit()
        reset(); AerialSettings.init(context)
        assertEquals(6, AerialSettings.homeColumns)
    }

    @Test fun dockAnimationChoiceSurvivesReload() {
        AerialSettings.init(context)
        for (enabled in listOf(false, true)) {
            AerialSettings.chooseDockWave(enabled)
            reset(); AerialSettings.init(context)
            assertEquals(enabled, AerialSettings.dockWaveEnabled)
        }
    }

    @Test fun removedRightClockMigratesToLeftAndOtherPositionsStaySelectable() {
        prefs.edit().putInt("clock_position", 1).commit()
        AerialSettings.init(context)
        assertEquals(0, AerialSettings.clockPosition)
        assertEquals(0, prefs.getInt("clock_position", -1))
        AerialSettings.chooseClockPosition(3)
        reset(); AerialSettings.init(context)
        assertEquals(3, AerialSettings.clockPosition)
        AerialSettings.chooseClockPosition(2)
        reset(); AerialSettings.init(context)
        assertEquals(2, AerialSettings.clockPosition)
    }

    @Test fun desktopMetricsDefaultToCompactMemoryAndNetworkSpeedAndRespectOptOut() {
        AerialSettings.init(context)
        assertEquals(2, AerialSettings.deviceCapacityDisplay.position)
        assertTrue(AerialSettings.showNetworkSpeed)
        assertFalse(prefs.contains("device_capacity_position"))
        assertFalse(prefs.contains("show_network_speed"))
        prefs.edit().putBoolean("show_device_capacity", false).putBoolean("show_network_speed", false).commit()
        reset(); AerialSettings.init(context)
        assertFalse(AerialSettings.showDeviceCapacity)
        assertFalse(AerialSettings.showNetworkSpeed)
    }

    @Test fun memoryPreservesPreviousPositionsAndPersistsLegacyToggleAsOff() {
        for (position in 0..2) {
            val enabled = position != 0
            prefs.edit().putBoolean("show_device_capacity", !enabled)
                .putInt("device_capacity_position", position).commit()
            reset(); AerialSettings.init(context)
            assertEquals(enabled, AerialSettings.showDeviceCapacity)
            assertEquals(position, AerialSettings.deviceCapacityDisplay.position)
            assertEquals(position, prefs.getInt("device_capacity_position", -1))
        }

        prefs.edit().putInt("device_capacity_position", 1).commit()
        AerialSettings.chooseShowDeviceCapacity(false)
        assertEquals(0, prefs.getInt("device_capacity_position", -1))
        reset(); AerialSettings.init(context)
        assertFalse(AerialSettings.showDeviceCapacity)
    }

    @Test fun sizesPersistAndInvalidRequestsCannotReplaceChosenSize() {
        AerialSettings.init(context)
        for (size in 0..2) {
            AerialSettings.chooseDockSize(size)
            reset(); AerialSettings.init(context)
            assertEquals(size, AerialSettings.dockSize)
            assertEquals(size, prefs.getInt("dock_size", -1))
        }
        AerialSettings.chooseDockSize(-1); AerialSettings.chooseDockSize(99)
        assertEquals(2, AerialSettings.dockSize)
        prefs.edit().putInt("dock_size", 99).commit()
        reset(); AerialSettings.init(context)
        assertEquals(1, AerialSettings.dockSize)
    }
}
