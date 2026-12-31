package app.orchard.tv.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class LocalSaverSelectionTest {
    @Test fun intervalsAreSeparateAndVideosAreOnlyLimitedWhenRotating() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals(18, LocalSaverSelection.seconds(context, false))
        assertNull(LocalSaverSelection.videoLimitMs(context))
        LocalSaverSelection.chooseSeconds(context, false, 15)
        LocalSaverSelection.chooseSeconds(context, true, 60)
        assertEquals(15, LocalSaverSelection.seconds(context, false))
        assertEquals(60_000L, LocalSaverSelection.videoLimitMs(context))
        LocalSaverSelection.chooseSeconds(context, true, 3601)
        assertEquals(60_000L, LocalSaverSelection.videoLimitMs(context))
        LocalSaverSelection.chooseMode(context, true, true)
        assertNull(LocalSaverSelection.videoLimitMs(context))
        LocalSaverSelection.chooseItems(context, true, setOf("first", "second"))
        assertEquals(60_000L, LocalSaverSelection.videoLimitMs(context))
        LocalSaverSelection.chooseMode(context, true, false)
        assertEquals(60_000L, LocalSaverSelection.videoLimitMs(context))
    }

    @Test fun rotateAllKeepsEveryItemAndOrder() {
        assertEquals(listOf("a", "b", "c"), LocalSaverSelection.pick(listOf("a", "b", "c"), false, "b") { it })
    }
    @Test fun singleKeepsOnlyTheChosenId() {
        assertEquals(listOf("b"), LocalSaverSelection.pick(listOf("a", "b", "c"), true, "b") { it })
    }
    @Test fun deletedOrUnchosenItemUsesOneRemainingItem() {
        assertEquals(listOf("a"), LocalSaverSelection.pick(listOf("a", "c"), true, "b") { it })
        assertEquals(listOf("a"), LocalSaverSelection.pick(listOf("a", "c"), true, null) { it })
    }
    @Test fun emptyLibraryDoesNotCrashOrInventAFile() {
        assertEquals(emptyList<String>(), LocalSaverSelection.pick(emptyList<String>(), true, "deleted") { it })
    }
    @Test fun savedVideoSubsetIgnoresAnUnavailableFile() {
        val context = RuntimeEnvironment.getApplication()
        LocalSaverSelection.chooseItems(context, true, setOf("d", "b", "missing"))
        assertEquals(listOf("b", "d"), LocalSaverSelection.filter(context, true, listOf("a", "b", "c", "d")) { it })
        assertEquals(emptySet<String>(), LocalSaverSelection.selectedIds(context, false))
    }
}
