package app.orchard.tv.wallpaper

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
    @Test fun phoneIntervalsAreValidatedAndUseTheSamePreferencesAsTheTv() {
        val context = RuntimeEnvironment.getApplication()
        val state = org.json.JSONObject()
        PhoneSaverSettings.append(context, state, lite = true)
        assertEquals(18, state.getInt("saverOnlinePhotoSeconds"))
        assertEquals(false, state.has("saverOnlineVideoSeconds"))
        assertNull(PhoneSaverSettings.change(context, "saverOnlineVideoSeconds", "30", lite = true))
        assertNull(PhoneSaverSettings.change(context, "saverPhotoSeconds", "0", lite = false))
        assertNull(PhoneSaverSettings.change(context, "saverVideoSeconds", "3601", lite = false))
        assertNull(PhoneSaverSettings.change(context, "saverPhotoIds", "[]", lite = false))
        assertNull(PhoneSaverSettings.change(context, "saverPhotoIds", "bad", lite = false))
        assertNull(PhoneSaverSettings.change(context, "saverVideoIds", "[1]", lite = false))
        val timing = mapOf("saverPhotoSeconds" to 21, "saverVideoSeconds" to 0,
            "saverOnlinePhotoSeconds" to 3600, "saverOnlineVideoSeconds" to 47)
        for ((key, seconds) in timing) {
            assertEquals(false, DesktopEdits.changesSetting(key))
            requireNotNull(PhoneSaverSettings.change(context, key, seconds.toString(), lite = false)).invoke()
        }
        assertEquals(true, DesktopEdits.changesSetting("localVideoRandom"))
        assertEquals(true, DesktopEdits.changesSetting("localPhotoMinutes"))
        assertEquals(false, DesktopEdits.changesSetting("flipClockDimText"))
        PhoneSaverSettings.append(context, state, lite = false)
        for ((key, seconds) in timing) assertEquals(seconds, state.getInt(key))
        assertEquals(21, LocalSaverSelection.seconds(context, false))
        assertEquals(47, OnlineSaverIntervals.seconds(context, true))
        LocalSaverSelection.chooseItems(context, true, setOf("v1", "v2"))
        requireNotNull(PhoneSaverSettings.change(context, "saverVideoIds", "all", lite = true)).invoke()
        assertEquals(false, LocalSaverSelection.subset(context, true))
        assertEquals(setOf("v1", "v2"), LocalSaverSelection.selectedIds(context, true))
    }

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
    @Test fun existingSingleSelectionCanBeExpandedAndCleared() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("local_saver_selection", 0).edit()
            .putBoolean("photo_single", true).putString("photo_id", "b").commit()
        val library = listOf("a", "b", "c", "d")
        assertEquals(listOf("b"), LocalSaverSelection.filter(context, false, library) { it })
        LocalSaverSelection.chooseItems(context, false, setOf("d", "b", "missing"))
        assertEquals(listOf("b", "d"), LocalSaverSelection.filter(context, false, library) { it })
        assertEquals(listOf("a"), LocalSaverSelection.filter(context, false, listOf("a", "c")) { it })
        LocalSaverSelection.chooseItems(context, false, emptySet())
        assertEquals(emptySet<String>(), LocalSaverSelection.selectedIds(context, false))
        LocalSaverSelection.chooseMode(context, false, false)
        assertEquals(library, LocalSaverSelection.filter(context, false, library) { it })
    }
}
