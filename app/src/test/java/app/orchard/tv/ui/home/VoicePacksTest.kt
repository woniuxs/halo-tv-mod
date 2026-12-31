package app.orchard.tv.ui.home

import java.io.File
import java.io.DataOutputStream
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class VoicePacksTest {
    @Test fun downloadsReserveSuccessForIntegrityVerification() {
        val pack = VoicePacks.packs.maxOf { it.size }
        assertEquals(0, VoicePacks.downloadedPercent(pack,pack))
        assertEquals(50, VoicePacks.downloadedPercent(pack,pack / 2))
        assertEquals(99, VoicePacks.downloadedPercent(pack,0))
        assertTrue(runCatching { VoicePacks.downloadedPercent(pack,-1) }.isFailure)
    }

    @Test fun damagedDownloadsOrOutOfBoundsClipsAreNeverPlayed() {
        val file = File.createTempFile("voice", ".tmp")
        fun descriptor(): VoicePacks.Pack {
            val sha = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
            return VoicePacks.Pack(5, 0, file.length(), sha)
        }
        try {
            DataOutputStream(file.outputStream()).use {
                it.writeInt(0x48565131)
                it.writeInt(1)
                it.writeUTF("星星")
                it.writeInt(24)
                it.writeInt(2)
                it.writeShort(77)
            }
            val pack = descriptor()
            assertEquals(VoicePacks.Slice(24, 2), VoicePacks.index(file, pack)["星星"])
            val bytes = file.readBytes()
            bytes[25] = 76
            file.writeBytes(bytes)
            assertTrue(runCatching { VoicePacks.index(file, pack) }.isFailure)
            file.writeBytes(bytes.copyOf(25))
            assertTrue(runCatching { VoicePacks.index(file, pack) }.isFailure)
            assertTrue(runCatching { VoicePacks.index(file, descriptor()) }.isFailure)
        } finally { file.delete() }
    }

    @Test fun onlyIntroAndPreschoolHaveNarration() {
        val all = QuizBank.inventory()
        val expected = mapOf(5 to 300, 1 to 300)
        assertEquals(expected.keys, VoicePacks.packs.map { it.stage }.toSet())
        assertEquals(expected.size, VoicePacks.packs.map { it.fileName }.distinct().size)
        VoicePacks.packs.forEach { pack ->
            assertTrue(pack.size in 1L..25_000_000L)
            assertTrue(pack.sha.matches(Regex("[0-9a-f]{64}")))
            val questions = all.filter { it.stage == pack.stage }
            assertEquals(expected[pack.stage], questions.size)
            // Exercise actual on-demand files in release validation without shipping them in the APK.
            System.getenv("HALO_TEST_VOICE_DIR")?.let { root ->
                val file = File(root).walkTopDown().single { it.name == pack.fileName }
                val table = VoicePacks.index(file, pack)
                assertEquals(questions.flatMap { it.choices + it.prompt }.toSet(), table.keys)
                questions.forEach { q ->
                    assertEquals(4, q.choices.size)
                    (q.choices + q.prompt).forEach { assertTrue(it, it in table) }
                }
            }
        }
    }
}
