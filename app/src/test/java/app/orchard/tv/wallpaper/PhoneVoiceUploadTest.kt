package app.orchard.tv.wallpaper

import app.orchard.tv.settings.AerialSettings
import android.content.Context
import app.orchard.tv.ui.home.VoicePacks
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class PhoneVoiceUploadTest {
    @Test fun packImportRequiresParentPinAndActualVerifiedBytes() {
        val context: Context = RuntimeEnvironment.getApplication()
        AerialSettings.init(context)
        AerialSettings.choosePin("1234")
        val server = startPhoneTestServer(context)
        try {
            val token = server.javaClass.getDeclaredField("token").apply { isAccessible = true }.get(server)
            val endpoint = URL("http://127.0.0.1:${server.listeningPort}/$token/api/kids/voice-pack.bin")
            fun post(pin: String?, size: Int, packFile: java.io.File? = null): JSONObject {
                val connection = endpoint.openConnection() as HttpURLConnection
                connection.connectTimeout = 4000
                connection.readTimeout = 15000
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/octet-stream")
                if (pin != null) connection.setRequestProperty("X-Aerial-Pin", pin)
                connection.setFixedLengthStreamingMode(size)
                return try {
                    connection.outputStream.use { out ->
                        if (packFile == null) out.write(ByteArray(size))
                        else packFile.inputStream().buffered().use { it.copyTo(out) }
                    }
                    assertEquals(200, connection.responseCode)
                    JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                } finally { connection.disconnect() }
            }
            assertTrue(post(null, 8).getBoolean("kidsLocked"))
            assertTrue(post("0000", 8).getBoolean("kidsLocked"))
            // Larger than ordinary form posts. Must reach pack verification and never report saved.
            val bad = post("1234", 1_048_577)
            assertFalse(bad.getBoolean("saved"))
            assertEquals("invalid", bad.getString("reason"))
            assertFalse(java.io.File(context.cacheDir, "quiz-voice-upload.bin").exists())
            System.getenv("HALO_TEST_VOICE_DIR")?.let { folder ->
                // Release validation: exercise the real import parser, staging and per-grade reader.
                assertEquals(setOf(5, 1), VoicePacks.packs.map { it.stage }.toSet())
                val reader = VoicePacks.Reader()
                for (pack in VoicePacks.packs) {
                    val file = java.io.File(folder).walkTopDown().single { it.name == pack.fileName }
                    assertTrue(post("1234", file.length().toInt(), file).getBoolean("saved"))
                    val installed = java.io.File(context.filesDir, pack.fileName)
                    val index = VoicePacks.index(installed, pack)
                    val key = index.keys.first()
                    var hits = 0
                    reader.read(context, pack.stage, key) { input, offset, length ->
                        input.seek(offset)
                        assertEquals(255, input.read())
                        assertEquals(0xf3, input.read())
                        assertEquals(index.getValue(key).size, length)
                        hits++
                    }
                    assertEquals(1,hits)
                    reader.read(context, 2, key) { _,_,_ -> fail("Unsupported grade") }
                    assertFalse(java.io.File(context.cacheDir, "quiz-voice-upload.bin").exists())
                    println("Verified import for stage " + pack.stage + " bytes " + file.length())
                }
            }
            val read = endpoint.openConnection() as HttpURLConnection
            read.readTimeout = 4000
            try { assertEquals(404, read.responseCode) } finally { read.disconnect() }
        } finally { server.stop() }
    }

    @Test fun boundedPrivateStagingCleansUpFailuresAndHoldsOnlyOnePack() {
        val context: Context = RuntimeEnvironment.getApplication()
        val cache = context.cacheDir
        val part = java.io.File(cache, "quiz-voice-upload.bin")
        val payload = ByteArray(65539) { (it % 251).toByte() }
        val headers = mapOf("content-type" to "application/octet-stream", "content-length" to payload.size.toString())
        fun rejected(h: Map<String, String>, body: ByteArray = payload) =
            PhoneVoiceUpload.receive(cache, h, body.inputStream()) { error("unexpected verifier call") }
        assertEquals("size", rejected(headers - "content-length"))
        assertEquals("size", rejected(headers + ("content-length" to "26214401")))
        assertEquals("size", rejected(headers + ("content-length" to "0")))
        assertEquals("size", rejected(headers + ("transfer-encoding" to "chunked")))
        assertEquals("invalid", rejected(headers + ("content-type" to "multipart/form-data")))
        assertEquals("interrupted", rejected(headers, byteArrayOf(1,2,3)))
        assertFalse(part.exists())
        assertEquals("ready", PhoneVoiceUpload.receive(cache, headers, payload.inputStream()) { file ->
            assertEquals(part, file)
            assertEquals("busy", rejected(headers))
            assertArrayEquals(payload, file.readBytes())
            true
        })
        assertFalse(part.exists())
        assertEquals("io", PhoneVoiceUpload.receive(cache, headers, payload.inputStream()) { throw java.io.IOException() })
        assertFalse(part.exists())
        assertEquals("invalid", PhoneVoiceUpload.receive(cache, headers, payload.inputStream()) { false })
        assertFalse(part.exists())
    }
}
