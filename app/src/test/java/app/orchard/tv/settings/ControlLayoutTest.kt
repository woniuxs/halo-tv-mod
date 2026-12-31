package app.orchard.tv.settings

import org.junit.Assert.*
import org.junit.Test

class ControlLayoutTest {
    @Test fun everyNewShortcutRoundTripsAndRespectsPinnedSlots() {
        assertEquals(51, ControlTarget.entries.size)
        assertEquals(46, ControlTarget.entries.count { it.liteCategory >= 0 })
        assertEquals(51, ControlTarget.entries.distinctBy { it.key }.size)
        for (section in 0..6) assertEquals(when (section) { 1 -> 6; 0, 3, 5 -> 7; else -> 8 }, ControlTarget.entries.count { it.group == section })
        for (target in ControlTarget.entries) for (slot in ControlItem.entries) {
            val next = ControlLayout.default.replace(slot, target)
            assertEquals(if (slot.fixed) null else target, next.replacements[slot])
            assertEquals(next, ControlLayout.decode(next.encode()))
        }
    }

    @Test fun removedCornerChoiceRestoresItsOwnSlotWithoutChangingNeighbours() {
        val after = ControlLayout.decode("net:corners,input:layout")
        assertNull(after.replacements[ControlItem.Network])
        assertEquals(ControlTarget.Layout, after.replacements[ControlItem.Input])
        assertEquals(after, ControlLayout.decode(after.encode()))
    }

    @Test fun retiredDestinationsMapToTheirParentAndDoNotDuplicate() {
        val migrated = ControlLayout.decode("net:peek,input:islandposition,system:layout")
        assertEquals(ControlTarget.Layout, migrated.replacements[ControlItem.Network])
        assertEquals(ControlTarget.Island, migrated.replacements[ControlItem.Input])
        assertFalse(migrated.replacements.containsKey(ControlItem.SystemSettings))
    }

    @Test fun onlyVisibleSupportedSlidersParticipateInHorizontalNavigation() {
        val reordered = ControlLayout.default.move(ControlItem.Brightness, -1)
        assertEquals(listOf(ControlItem.Brightness, ControlItem.Volume), reordered.sliders(true, true))
        assertEquals(listOf(ControlItem.Volume), reordered.sliders(true, false))
        assertEquals(listOf(ControlItem.Brightness), reordered.sliders(false, true))
        val hidden = reordered.toggle(ControlItem.Volume)
        assertEquals(listOf(ControlItem.Brightness), hidden.sliders(true, true))
        assertTrue(hidden.sliders(true, false).isEmpty())
    }

    @Test fun fiveAnchorsSurviveHideAllAndCanRestoreEveryItem() {
        val empty = ControlItem.entries.fold(ControlLayout.default) { layout, item -> layout.toggle(item) }
        assertEquals(listOf(ControlItem.Hero, ControlItem.Settings, ControlItem.Guard, ControlItem.Support, ControlItem.Update), empty.order - empty.hidden)
        val reloaded = ControlLayout.decode(empty.encode())
        assertEquals(empty, reloaded)
        assertEquals(ControlLayout.default, reloaded.hidden.fold(reloaded) { l, i -> l.toggle(i) })
    }

    @Test fun migratedGuardIsPinnedWithoutResettingOtherEdits() {
        val v = ControlLayout.decode("net,-guard:weight,input,system:size,-clean")
        assertEquals(listOf(ControlItem.Settings, ControlItem.Guard), v.visible(1))
        assertEquals(ControlItem.Network, v.visible(2).first())
        assertEquals(mapOf(ControlItem.SystemSettings to ControlTarget.Size), v.replacements)
        assertEquals(setOf(ControlItem.Clean), v.hidden)
        assertEquals(v, v.replace(ControlItem.Guard, ControlTarget.Color).toggle(ControlItem.Guard))
        assertEquals(v, ControlLayout.decode(v.encode()))
        for (lite in listOf(false, true)) {
            val phone = if (lite) 11 else 10
            val profile = if (lite) 13 else 11
            assertEquals(listOf(app.orchard.tv.R.string.cc_phone_scan), SettingsGroups.labels(phone, lite))
            assertEquals(0, SettingsGroups.page(profile, 0, lite))
            assertEquals(1, SettingsGroups.page(1, app.orchard.tv.R.string.icon_shape, lite))
        }
    }

    @Test fun reorderingSkipsInvisibleItemsAndStaysInItsGroup() {
        val old = ControlLayout.default.toggle(ControlItem.Network)
        val changed = old.move(ControlItem.Input, 1)
        assertEquals(ControlItem.SystemSettings, changed.visible(2).first())
        assertEquals(old.visible(4), changed.visible(4))
        assertEquals(changed, changed.move(ControlItem.Power, 1))
        assertEquals(changed, changed.move(ControlItem.Guard, -1))
        assertEquals(changed, changed.move(ControlItem.Network, -1))
        assertEquals(changed, ControlLayout.decode(changed.encode()))
    }

    @Test fun unknownOrRepeatedKeysCannotLoseSettingsOrDuplicateTiles() {
        val recovered = ControlLayout.decode("-prefs,-prefs,unknown,net,-net,input")
        assertEquals(ControlItem.entries.toSet(), recovered.order.toSet())
        assertEquals(ControlItem.entries.size, recovered.order.size)
        assertTrue(recovered.hidden.isEmpty())
        assertEquals(ControlItem.Network, recovered.visible(2).first())
    }

    @Test fun upgradedLayoutsPinAnchorsAndPreserveEditableSlots() {
        val migrated = ControlLayout.decode("-support,-prefs,-wall,-update,elder,scan,-net,guard:wave,change:wave")
        for (slot in ControlItem.entries.filter { it.fixed }) {
            assertEquals(slot, migrated.order[slot.ordinal])
            assertFalse(slot in migrated.hidden)
            assertEquals(migrated, migrated.replace(slot, ControlTarget.Sounds).move(slot, 1).toggle(slot))
        }
        assertEquals(mapOf(ControlItem.Change to ControlTarget.Wave), migrated.replacements)
        assertEquals(migrated, ControlLayout.decode(migrated.encode()))
        assertTrue(ControlItem.Network in migrated.hidden)
        val changed = migrated.replace(ControlItem.Network, ControlTarget.ClockSize)
            .replace(ControlItem.Volume, ControlTarget.Size)
        assertEquals(listOf(ControlItem.Volume), changed.sliders(false, false))
        assertTrue(changed.visible(2).contains(ControlItem.Network))
        assertEquals(changed, changed.replace(ControlItem.Scan, ControlTarget.Size))
        assertEquals(changed, ControlLayout.decode(changed.encode()))
        assertTrue(changed.replace(ControlItem.Volume, null).sliders(false, false).isEmpty())
    }
}
