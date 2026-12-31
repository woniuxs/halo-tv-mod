package app.orchard.tv.wallpaper

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class LocalVideoOrderTest {
    private fun film(id: String, name: String) = ScreensaverVideo(id, name, File(id))
    private val films = listOf(film("a", "第10集.mp4"), film("b", "第2集.mp4"), film("c", "第1集.mp4"),
        film("d", "第2集.mov"), film("e", "第02集.mp4"))
    private val sorted = listOf("c", "b", "d", "e", "a")
    private val fileName = LocalVideoOrder.FILENAME

    @Test fun filenameOrderMatchesCardsAndKeepsNonFilmsInPlace() {
        val actual = LocalVideoOrder.library(films.reversed(), fileName)
        assertEquals(sorted, actual.map { it.id })
        val group = Wallpaper(Wallpapers.VIDEOS, WallpaperKind.Video, "All")
        val cards = films.map { Wallpaper(Wallpapers.VIDEO_PREFIX + it.id, WallpaperKind.Video, it.title) }.toMutableList()
        cards.add(1, group)
        val ordered = LocalVideoOrder.cards(cards, fileName)
        assertSame(group, ordered[1])
        assertEquals(sorted, ordered.filterNot { it == group }.map { it.id.removePrefix(Wallpapers.VIDEO_PREFIX) })
        assertEquals("第10集", cards[0].title)
    }
    @Test fun comparesMultipleDigitRunsWithoutOverflow() {
        val names = listOf("s1e2", "S1e10", "s2e0", "s2e00", "s2e3", "s2e"+"9".repeat(35), "s2e1"+"0".repeat(35), "s11")
        val input = names.reversed().mapIndexed { index, name -> film(index.toString(), name + ".mp4") }
        assertEquals(names, LocalVideoOrder.library(input, fileName).map { it.title })
    }
    @Test fun playlistResumesAtIdAcrossRestartsAndMissingAnchors() {
        for (seed in listOf(1L, 100L)) {
            assertEquals(listOf("d", "e", "a", "c", "b"), LocalVideoOrder.playlist(films, fileName, seed, "d").map { it.id })
            assertEquals(sorted, LocalVideoOrder.playlist(films, fileName, seed, "missing").map { it.id })
        }
        assertTrue(LocalVideoOrder.playlist(emptyList(), fileName, 1L, "missing").isEmpty())
    }
    @Test fun existingOrderAndShuffleAreUnchanged() {
        assertSame(films, LocalVideoOrder.playlist(films, LocalVideoOrder.DEFAULT, 1L, null))
        assertSame(films, LocalVideoOrder.library(films, LocalVideoOrder.RANDOM))
        assertEquals(orderLocalVideos(films, true, 123), LocalVideoOrder.playlist(films, LocalVideoOrder.RANDOM, 123, null))
    }
    @Test fun preferencePrecedenceAndDesktopLock() {
        assertEquals(LocalVideoOrder.DEFAULT, LocalVideoOrder.decode(null, null, false))
        assertEquals(fileName, LocalVideoOrder.decode(null, null, true))
        assertEquals(LocalVideoOrder.DEFAULT, LocalVideoOrder.decode(null, false, true))
        assertEquals(LocalVideoOrder.RANDOM, LocalVideoOrder.decode(null, true, true))
        assertEquals(fileName, LocalVideoOrder.decode(fileName, true, false))
        assertEquals(LocalVideoOrder.DEFAULT, LocalVideoOrder.decode(99, false, false))
        assertTrue(DesktopEdits.changesSetting("localVideoOrder"))
        assertTrue(DesktopEdits.changesSetting("localVideoByName"))
    }
}
