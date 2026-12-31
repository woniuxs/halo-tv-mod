package app.orchard.tv.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FilmKeyFrameSeekTest {
    @Test fun platformAliasesAreMimeSpecificAndNeverSelectHardware() {
        val avc = "video/avc"
        val list = mapOf(
            "c2.vendor.avc.decoder" to setOf(avc),
            "c2.android.avc.decoder.secure" to setOf(avc),
            "OMX.google.avc.old.decoder" to setOf(avc),
            "c2.android.hevc.decoder" to setOf("video/hevc"),
            "OMX.google.h264.decoder" to setOf(avc),
        )
        assertEquals(listOf("OMX.google.h264.decoder", "OMX.google.avc.old.decoder"), FilmKeyFrame.softwareDecoders(avc, list))
        assertEquals(emptyList<String>(), FilmKeyFrame.softwareDecoders("video/av01", list))
        assertEquals(emptyList<String>(), FilmKeyFrame.softwareDecoders(avc, emptyMap()))
    }

    @Test fun trimInvalidatesReadersEvenWhileParsingAnIndex() {
        val stamp = FilmKeyFrame.trimRevision
        FilmKeyFrame.trimMemory()
        assertEquals(stamp + 1, FilmKeyFrame.trimRevision)
    }

    @Test fun growthFromAnOddSizedSampleNeverExceedsTheEightMegabyteLimit() {
        val mb = 1024 * 1024
        assertEquals(mb, FilmKeyFrame.sampleCapacity(mb, 384, 32))
        assertEquals(2 * mb, FilmKeyFrame.sampleCapacity(mb, mb, 1))
        val initial = FilmKeyFrame.sampleCapacity(mb, 0, 5 * mb)
        assertEquals(5 * mb, initial)
        assertEquals(8 * mb, FilmKeyFrame.sampleCapacity(initial, initial, 1))
        assertEquals(8 * mb, FilmKeyFrame.sampleCapacity(initial, initial, 3 * mb))
        for (bad in listOf(-1, 3 * mb + 1, Int.MAX_VALUE)) {
            assertThrows(IllegalArgumentException::class.java) { FilmKeyFrame.sampleCapacity(initial, initial, bad) }
        }
    }

    @Test fun fractionalKeyframeTimestampsSeekIntoTheSameGroup() {
        val syncSamplesUs = listOf(0L, 8_333_333L, 16_666_666L, 25_000_000L)
        for (sampleUs in syncSamplesUs) {
            val resumeUs = FilmKeyFrame.resumePositionMs(sampleUs) * 1_000L
            assertEquals(sampleUs, syncSamplesUs.last { it <= resumeUs })
            assertEquals(true, resumeUs - sampleUs in 0L..999L)
        }
    }

    @Test fun exactMillisecondsStayExactAndPrerollStartsAtZero() {
        assertEquals(25_000L, FilmKeyFrame.resumePositionMs(25_000_000L))
        assertEquals(0L, FilmKeyFrame.resumePositionMs(-500L))
    }
}
