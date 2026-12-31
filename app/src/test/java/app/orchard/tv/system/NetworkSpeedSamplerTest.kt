package app.orchard.tv.system

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetworkSpeedSamplerTest {
    @Test fun usesCounterDeltasAndActualElapsedTime() {
        val counters = Counters()
        assertNull(counters.sample(millis = 1_000, tx = 100_000, rx = 200_000))
        assertEquals(NetworkSpeed(1_500, 3_000), counters.sample(millis = 3_000, tx = 103_000, rx = 206_000))
        assertEquals(NetworkSpeed(0, 0), counters.sample(millis = 4_000, tx = 103_000, rx = 206_000))
    }

    @Test fun unavailableAndResetCountersRebaselineRatherThanShowingFalseRates() {
        val counters = Counters()
        assertNull(counters.sample(millis = 1_000, tx = 50_000, rx = 80_000))
        assertNull(counters.sample(millis = 2_000, tx = -1, rx = 82_000))
        assertNull(counters.sample(millis = 3_000, tx = 50_000, rx = 83_000))
        assertNull(counters.sample(millis = 4_000, tx = 250, rx = 100))
        assertEquals(NetworkSpeed(300, 600), counters.sample(millis = 5_000, tx = 550, rx = 700))
        assertNull(counters.sample(millis = 5_000, tx = 600, rx = 800))
    }

    @Test fun inaccessibleCountersNeverBridgeTheMissingInterval() {
        var now = 0L
        val sampler = NetworkSpeedSampler(
            transmittedBytes = { now },
            receivedBytes = { if (now == 1_000L) throw SecurityException() else now * 2 },
            elapsedRealtime = { now },
        )
        assertNull(sampler.sample())
        now = 1_000L
        assertNull(sampler.sample())
        now = 2_000L
        assertNull(sampler.sample())
        now = 3_000L
        assertEquals(NetworkSpeed(1_000, 2_000), sampler.sample())
    }

    @Test fun compactsUploadAndDownloadWithIndependentUnits() {
        assertEquals("↑500B/s  ↓2.5M/s", NetworkSpeed(500, 2_500_000).compactLabel(Locale.US))
        assertEquals("↑1,5K/s  ↓0B/s", NetworkSpeed(1_500, 0).compactLabel(Locale.FRANCE))
        assertEquals("↑1M/s  ↓1G/s", NetworkSpeed(999_500, 1_000_000_000).compactLabel(Locale.US))
    }

    @Test fun formatsAvailableMemoryInBinaryUnits() {
        assertEquals("512M", StatusMetricFormat.memory(512L * 1_024 * 1_024, Locale.US))
        assertEquals("1,5G", StatusMetricFormat.memory(1_536L * 1_024 * 1_024, Locale.FRANCE))
    }

    private class Counters {
        private var millis = 0L
        private var tx = 0L
        private var rx = 0L
        private val sampler = NetworkSpeedSampler(transmittedBytes = { tx }, receivedBytes = { rx }, elapsedRealtime = { millis })

        fun sample(millis: Long, tx: Long, rx: Long): NetworkSpeed? {
            this.millis = millis
            this.tx = tx
            this.rx = rx
            return sampler.sample()
        }
    }
}
