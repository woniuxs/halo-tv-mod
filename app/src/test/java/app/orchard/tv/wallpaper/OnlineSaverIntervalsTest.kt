package app.orchard.tv.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OnlineSaverIntervalsTest {
    @Test fun existingDefaultsAndIndependentPlaybackIntervals() {
        val context = RuntimeEnvironment.getApplication()
        assertEquals(30, OnlineSaverIntervals.seconds(context, video = false))
        assertEquals(18, OnlineSaverIntervals.seconds(context, video = false, defaultPhotoSeconds = 18))
        assertEquals(0, OnlineSaverIntervals.seconds(context, video = true))

        val localPhotos = LocalSaverSelection.seconds(context, video = false)
        OnlineSaverIntervals.choose(context, video = false, seconds = 7)
        OnlineSaverIntervals.choose(context, video = true, seconds = 12)
        assertEquals(7, OnlineSaverIntervals.seconds(context, video = false))
        assertEquals(12, OnlineSaverIntervals.seconds(context, video = true))
        assertEquals(localPhotos, LocalSaverSelection.seconds(context, video = false))

        OnlineSaverIntervals.choose(context, video = false, seconds = 0)
        OnlineSaverIntervals.choose(context, video = true, seconds = OnlineSaverIntervals.MAX_SECONDS + 1)
        assertEquals(7, OnlineSaverIntervals.seconds(context, video = false))
        assertEquals(12, OnlineSaverIntervals.seconds(context, video = true))

        OnlineSaverIntervals.choose(context, video = true, seconds = 0)
        assertEquals(0, OnlineSaverIntervals.seconds(context, video = true))
    }
}
