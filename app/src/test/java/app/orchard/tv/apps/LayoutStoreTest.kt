package app.orchard.tv.apps

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Home's order, folders and hidden apps as the user arranges them (HANDOFF: "自动化测试"). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LayoutStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    // Through android.graphics: Compose's ImageBitmap(w, h) passes a color space Robolectric's Bitmap lacks.
    private val art = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).asImageBitmap()
        .let { TileArt(it, null, Rect.Zero, Color.Black, it) }

    private fun app(pkg: String, label: String = pkg.substringAfterLast('.')) =
        AppEntry(pkg, label, ComponentName(pkg, "$pkg.Main"), leanback = true, removable = true, art = art)

    private val a = app("test.a")
    private val b = app("test.b")
    private val c = app("test.c")
    private val d = app("test.d")
    private val installed = listOf(a, b, c, d)

    private fun folderTile(f: Folder, apps: List<AppEntry>) = app(f.key, f.name)

    /** The keys of Home's tiles, a folder's as its key. */
    private fun LayoutStore.home(all: List<AppEntry> = installed) = arrange(all, ::folderTile).home.map { it.key }

    /** A store whose first arrangement is [installed] in label order (a, b, c, d). */
    private fun store() = LayoutStore(context).also { it.home() }

    @Test fun repeatMountRestoresHiddenAndNestedAppsInTheirOriginalSlots() {
        val prefs = context.getSharedPreferences("layout", Context.MODE_PRIVATE)
        val nested = """[{"id":"f","name":"Family","apps":["test.b","test.a"]}]"""
        prefs.edit().clear().putBoolean("initialized", true)
            .putString("folders", nested).putString("order", "test.d,folder:f,test.c")
            .putStringSet("hidden", setOf(c.key)).commit()
        val original = prefs.all
        repeat(3) {
            val layout = LayoutStore(context)
            assertEquals(listOf(d.key), layout.home(listOf(c, d)))
            assertEquals(listOf("folder:f"), layout.home(listOf(a, b)))
            val back = layout.arrange(installed.reversed(), ::folderTile)
            assertEquals(listOf(d.key, "folder:f"), back.home.map { it.key })
            assertEquals(listOf(c.key), back.hidden.map { it.key })
            assertEquals(listOf(b.key, a.key), back.folders.values.single().map { it.key })
            assertEquals(original, prefs.all)
        }
    }

    @Test fun oneDamagedRowNeverWipesOtherFoldersOnScan() {
        val prefs = context.getSharedPreferences("layout", Context.MODE_PRIVATE)
        val row = """[{"id":"1","name":"A","apps":["test.a"]},{"id":"2","name":"B"}]"""
        prefs.edit().clear().putBoolean("initialized", true).putString("folders", row)
            .putString("order", "folder:1,folder:2").putStringSet("hidden", setOf("test.c")).apply()
        repeat(2) {
            assertEquals(listOf("folder:1", b.key, d.key), LayoutStore(context).home())
            assertEquals(row, prefs.getString("folders", null))
            assertEquals("folder:1,folder:2", prefs.getString("order", null))
        }
        val editing = LayoutStore(context)
        editing.home()
        editing.renameFolder("1", "Kept")
        assertEquals(row, prefs.getString("folders_damaged", null))
        assertEquals("folder:1,test.b,test.c,test.d", prefs.getString("order", null))
        assertEquals("Kept", LayoutStore(context).folders().single().name)
        prefs.edit().putString("folders", "[{").apply()
        assertEquals("Kept", LayoutStore(context).folders().single().name)
    }

    @Test fun truncatedFolderDataUsesLastValidLayoutWithoutRewritingDuringScans() {
        val layout = store()
        val one = layout.putInFolder(a.key, null, "A")
        val two = layout.putInFolder(b.key, null, "B")
        val prefs = context.getSharedPreferences("layout", Context.MODE_PRIVATE)
        prefs.edit().putString("folders", "[{").apply()
        repeat(2) {
            val restart = LayoutStore(context)
            assertEquals(listOf("folder:$two", c.key, d.key), restart.home(installed - a))
            assertEquals(listOf("folder:$one", "folder:$two", c.key, d.key), restart.home())
            assertEquals("[{", prefs.getString("folders", null))
        }
        LayoutStore(context).renameFolder(one, "Changed")
        assertEquals("[{", prefs.getString("folders_damaged", null))
        assertEquals(listOf("Changed", "B"), LayoutStore(context).folders().map { it.name })
    }

    @Test fun inputReplacementPreservesItsSlotAndClearsAnOldPortSlot() {
        val layout = store()
        val old = app(SOURCE_KEY_PREFIX + "hdmi1")
        val next = app(SOURCE_KEY_PREFIX + "hdmi2")
        layout.home(installed + old + next)
        layout.move(old.key, b.key)
        val position = layout.home(installed + old).indexOf(old.key)
        assertFalse(layout.replaceSource(a.key, next.key))
        assertTrue(layout.replaceSource(old.key, next.key))
        val restored = LayoutStore(context).home(installed + next)
        assertEquals(position, restored.indexOf(next.key))
        assertEquals(1, restored.count { it == next.key })
        assertEquals(installed.map { it.key }, restored - next.key)
    }

    @Test fun moveForwardTakesTheTargetsSlot() {
        val s = store()
        s.move("test.a", "test.c")
        assertEquals(listOf("test.b", "test.c", "test.a", "test.d"), s.home())
    }

    @Test fun thePhoneMoveNotifiesEveryLiveHome() {
        val phone = LayoutStore.shared(context)
        val home = LayoutStore.shared(context.applicationContext)
        assertSame(phone, home)
        home.home()
        var visibleOrder = emptyList<String>()
        val redraw = { visibleOrder = home.home() }
        home.observe(redraw)
        try {
            assertTrue(phone.move("test.d", "test.a"))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(listOf("test.d", "test.a", "test.b", "test.c"), visibleOrder)
            assertFalse(phone.move("test.d", "test.missing"))
        } finally {
            home.removeObserver(redraw)
        }
    }

    @Test fun moveBackTakesTheTargetsSlot() {
        val s = store()
        s.move("test.d", "test.b")
        assertEquals(listOf("test.a", "test.d", "test.b", "test.c"), s.home())
    }

    @Test fun moveOverAHiddenAppLandsOnTheVisibleSlot() {
        val s = store()
        s.hide("test.b")
        s.move("test.a", "test.c")
        assertEquals(listOf("test.c", "test.a", "test.d"), s.home())
        s.move("test.a", "test.c")
        assertEquals(listOf("test.a", "test.c", "test.d"), s.home())
    }

    @Test fun moveOntoItselfOrAnUnknownAppChangesNothing() {
        val s = store()
        s.move("test.b", "test.b")
        s.move("test.b", "test.missing")
        s.move("test.missing", "test.b")
        assertEquals(listOf("test.a", "test.b", "test.c", "test.d"), s.home())
    }

    @Test fun theOrderOutlivesTheStore() {
        store().move("test.d", "test.a")
        assertEquals(listOf("test.d", "test.a", "test.b", "test.c"), LayoutStore(context).home())
    }

    @Test fun newAppsJoinAtTheEndAndMissingOnesKeepTheirPlace() {
        val s = store()
        s.move("test.d", "test.a")
        // b is updating: gone for now, back in its place after.
        assertEquals(listOf("test.d", "test.a", "test.c"), s.home(listOf(a, c, d)))
        val e = app("test.e")
        assertEquals(listOf("test.d", "test.a", "test.b", "test.c", "test.e"), s.home(installed + e))
    }

    @Test fun aNewFolderTakesTheAppsPlace() {
        val s = store()
        val id = s.putInFolder("test.b", null, "Kids")
        val folder = FOLDER_KEY_PREFIX + id
        assertEquals(listOf("test.a", folder, "test.c", "test.d"), s.home())
        s.putInFolder("test.d", id, "")
        assertEquals(listOf("test.a", folder, "test.c"), s.home())
        assertEquals(listOf("test.b", "test.d"), s.folderHolding("test.d")?.apps)
    }

    @Test fun takenOutOfAFolderTheAppSitsJustAfterIt() {
        val s = store()
        val id = s.putInFolder("test.b", null, "Kids")
        s.putInFolder("test.c", id, "")
        s.takeOutOfFolder("test.b")
        assertEquals(listOf("test.a", FOLDER_KEY_PREFIX + id, "test.b", "test.d"), s.home())
        assertNull(s.folderHolding("test.b"))
    }

    @Test fun aFolderWhoseLastAppLeavesGoesAway() {
        val s = store()
        val id = s.putInFolder("test.b", null, "Kids")
        s.takeOutOfFolder("test.b")
        assertEquals(listOf("test.a", "test.b", "test.c", "test.d"), s.home())
        assertEquals(emptyList<Folder>(), s.folders())
        // The id is gone too: a later folder does not find the old one.
        assertEquals(id, s.putInFolder("test.c", null, "Again"))
    }

    @Test fun ungroupPutsTheFoldersAppsInItsPlace() {
        val s = store()
        val id = s.putInFolder("test.c", null, "Kids")
        s.putInFolder("test.a", id, "")
        assertEquals(listOf("test.b", FOLDER_KEY_PREFIX + id, "test.d"), s.home())
        s.ungroup(id)
        assertEquals(listOf("test.b", "test.c", "test.a", "test.d"), s.home())
    }

    @Test fun aFolderOfHiddenAppsShowsNoTileButKeepsThem() {
        val s = store()
        val id = s.putInFolder("test.b", null, "Kids")
        s.hide("test.b")
        assertEquals(listOf("test.a", "test.c", "test.d"), s.home())
        s.unhide("test.b")
        assertEquals(listOf("test.a", FOLDER_KEY_PREFIX + id, "test.c", "test.d"), s.home())
    }

    @Test fun moveInFolderReordersOnlyThatFolder() {
        val s = store()
        val id = s.putInFolder("test.a", null, "Kids")
        s.putInFolder("test.b", id, "")
        s.putInFolder("test.c", id, "")
        s.moveInFolder("test.a", "test.c")
        assertEquals(listOf("test.b", "test.c", "test.a"), s.folderHolding("test.a")?.apps)
        s.moveInFolder("test.a", "test.d") // d is on Home, not in the folder
        assertEquals(listOf("test.b", "test.c", "test.a"), s.folderHolding("test.a")?.apps)
    }

    @Test fun firstRunPutsStreamingFirstAndSettingsLast() {
        val youtube = app("com.google.android.youtube.tv", "YouTube")
        val settings = app("com.android.tv.settings", "Settings")
        val other = app("test.other", "Another")
        val home = LayoutStore(context).home(listOf(settings, other, youtube))
        assertEquals(listOf(youtube.key, other.key, settings.key), home)
    }

    @Test fun staleCatalogEntriesDoNotDrawTilesAfterAnUpgrade() {
        val old = store()
        val folder = old.putInFolder("test.b", null, "Saved")
        old.putInFolder("test.c", folder, "")
        old.hide("test.d")

        val upgraded = LayoutStore(context)
        val arrangement = upgraded.arrange(listOf(a, c), ::folderTile)
        assertEquals(listOf("test.a", FOLDER_KEY_PREFIX + folder), arrangement.home.map { it.key })
        assertEquals(listOf("test.c"), arrangement.folders.getValue(folder).map { it.key })
        assertEquals(emptyList<AppEntry>(), arrangement.hidden)
        assertEquals(listOf("test.b", "test.c"), upgraded.folderHolding("test.c")?.apps)
    }

    @Test fun firstRunHidesAospSettingsBesideXiaomis() {
        val aosp = app("com.android.tv.settings", "Settings")
        val xiaomi = app("com.xiaomi.mitv.settings", "设置")
        val arrangement = LayoutStore(context).arrange(listOf(aosp, xiaomi), ::folderTile)
        assertEquals(listOf(xiaomi.key), arrangement.home.map { it.key })
        assertEquals(listOf(aosp.key), arrangement.hidden.map { it.key })
    }

    @Test fun emptyCatalogBeforeFirstScanDoesNotConsumeFirstRunDefaults() {
        LayoutStore(context).home(emptyList())
        val aosp = app("com.android.tv.settings")
        val xiaomi = app("com.xiaomi.mitv.settings")
        val layout = LayoutStore(context).arrange(listOf(aosp, xiaomi), ::folderTile)
        assertEquals(listOf(xiaomi.key), layout.home.map { it.key })
        assertEquals(listOf(aosp.key), layout.hidden.map { it.key })
    }
}
