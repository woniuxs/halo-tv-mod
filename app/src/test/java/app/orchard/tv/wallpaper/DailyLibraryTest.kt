package app.orchard.tv.wallpaper

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DailyLibraryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val jpg by lazy { javaClass.getResourceAsStream("/poster-test.jpg")!!.use { it.readBytes() } }
    private fun days(vararg dates: String) = JSONArray().apply {
        for (day in dates) put(JSONObject().put("startdate", day).put("url", "/$day").put("title", day))
    }

    @Test fun abandonedPartsDoNotRemainAndUserMediaIsNeverConsidered() {
        val directory = tmp.newFolder()
        val part = File(directory, "daily-old.part").apply { writeText("old"); setLastModified(1L) }
        val other = File(directory, "keep.part").apply { writeText("other"); setLastModified(1L) }
        val current = File(directory, "daily-now.part").apply { writeText("current") }
        DailyImage.updateDaily(directory, days("20261215"), "zh-CN", "zh-CN", false, { "" }) { _, out -> out.writeBytes(jpg) }
        assertFalse(part.exists())
        assertTrue(other.isFile && current.isFile)
    }

    @Test fun pinnedDayKeepsOriginalCaptionThenRefreshesAfterUnpin() {
        val dir = tmp.newFolder()
        val day = "20261215"
        val feed = days(day)
        var selected = "daily:$day"
        var loads = 0
        fun sync(market: String) {
            feed.getJSONObject(0).put("title", market)
            DailyImage.updateDaily(dir, feed, market, "zh-CN", false, { selected }) { _, part ->
                loads++
                part.writeBytes(jpg)
            }
        }
        fun title() = JSONArray(File(dir, "index.json").readText()).getJSONObject(0).getString("title")
        sync("zh-CN")
        sync("en-US")
        sync("en-US")
        assertEquals("zh-CN", title())
        assertEquals(1, loads)
        selected = "daily:latest"
        sync("en-US")
        sync("en-US")
        assertEquals("en-US", title())
        assertEquals(2, loads)
    }

    @Test fun failedSwitchAndInvalidCatalogKeepAllPublishedPictures() {
        val dir = tmp.newFolder()
        val marker = File(dir, "market").apply { writeText("zh-CN") }
        val index = File(dir, "index.json").apply { writeText("previous") }
        val picture = File(dir, "20261215.jpg").apply { writeBytes(jpg) }
        for (images in listOf(days(), days("invalid"), days("20261215", "20261215"), days("20261215", "20261216"))) {
            val error = runCatching {
                DailyImage.updateDaily(dir, images, "en-US", "zh-CN", false, { "daily:latest" }) { path, part ->
                    if (path == "/20261216") throw IOException("connection dropped")
                    part.writeBytes(jpg + byteArrayOf(0))
                }
            }.exceptionOrNull()
            assertTrue(error is IOException)
            assertArrayEquals(jpg, picture.readBytes())
            assertEquals("zh-CN", marker.readText())
            assertEquals("previous", index.readText())
            assertTrue(dir.listFiles().orEmpty().none { it.extension == "part" })
        }
    }

    @Test fun selectionDuringDownloadSurvivesAndUnchangedCatalogNeedsNoDownload() {
        val dir = tmp.newFolder()
        val index = File(dir, "index.json").apply {
            writeText("""[{"date":"20261210","title":"old","caption":"test"}]""")
        }
        val old = File(dir, "20261210.jpg").apply { writeBytes(jpg) }
        var selected = "daily:latest"
        val feed = days("20261216")
        assertTrue(DailyImage.updateDaily(dir, feed, "zh-CN", "zh-CN", false, { selected }) { _, part ->
            selected = "daily:20261210"
            part.writeBytes(jpg)
        })
        assertTrue(old.exists())
        assertEquals("20261210", JSONArray(index.readText()).getJSONObject(1).getString("date"))
        assertFalse(DailyImage.updateDaily(dir, feed, "zh-CN", "zh-CN", false, { selected }) { _, _ ->
            fail("download repeated")
        })
        selected = "daily:latest"
        assertTrue(DailyImage.updateDaily(dir, feed, "zh-CN", "zh-CN", false, { selected }))
        assertFalse(old.exists())
        assertEquals(1, JSONArray(index.readText()).length())
    }
}
