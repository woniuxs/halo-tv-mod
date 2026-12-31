package app.orchard.tv.lite

import android.content.Context
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LiteTileCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val pkg = "example.app"
    private val index = RuntimeEnvironment.getApplication().getSharedPreferences("tiles", Context.MODE_PRIVATE)

    @Before fun setup() { index.edit().putString(pkg, "old|Label").apply() }

    @Test fun interruptedEmptyOrFailedEncodingKeepsTheExistingPair() {
        val file = folder.newFile("$pkg.png").apply { writeText("old") }
        AppCatalog.cacheTile(file, index, pkg, "new|Label") { it.write(1); false }
        AppCatalog.cacheTile(file, index, pkg, "new|Label") { true }
        AppCatalog.cacheTile(file, index, pkg, "new|Label") { it.write(2); throw IOException("interrupted") }
        assertEquals("old", file.readText())
        assertEquals("old|Label", index.getString(pkg, null))
        assertEquals(listOf(file.name), folder.root.list()?.toList())
    }

    @Test fun failedRenameDoesNotPublishTheIndex() {
        val file = folder.newFolder("$pkg.png")
        AppCatalog.cacheTile(file, index, pkg, "new|Label") { it.write(1); true }
        assertTrue(file.isDirectory)
        assertEquals("old|Label", index.getString(pkg, null))
        assertEquals(listOf(file.name), folder.root.list()?.toList())
    }

    @Test fun readersSeeTheOldFileUntilCompressionFinishes() {
        val file = folder.newFile("$pkg.png").apply { writeText("old") }
        AppCatalog.cacheTile(file, index, pkg, "new|Label") {
            it.write("new".toByteArray())
            assertEquals("old", file.readText())
            assertEquals("old|Label", index.getString(pkg, null))
            true
        }
        assertEquals("new", file.readText())
        assertEquals("new|Label", index.getString(pkg, null))
        assertEquals(listOf(file.name), folder.root.list()?.toList())
    }
}
