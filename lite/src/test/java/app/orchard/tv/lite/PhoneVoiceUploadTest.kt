package app.orchard.tv.lite

import java.lang.reflect.Proxy
import android.content.Context
import java.net.HttpURLConnection
import java.net.ServerSocket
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
        LiteSettings.init(context)
        LiteSettings.choosePin("1234")
        val ops = Proxy.newProxyInstance(PhoneServer.Ops::class.java.classLoader, arrayOf(PhoneServer.Ops::class.java)) { _, m, _ ->
            error("Quiz editing should not need " + m.name)
        } as PhoneServer.Ops
        // Keep the test server separate from a connected emulator's forwarded IPv4 port.
        val reservation = runCatching { ServerSocket(PhoneServer.PORT) }.getOrNull()
        val server = try { checkNotNull(PhoneServer.listen(context, ops)) }
        finally { reservation?.close() }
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
        } finally { PhoneServer.stop(ops) }
    }
}
