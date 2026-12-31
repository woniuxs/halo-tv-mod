package app.orchard.tv.lite

import java.lang.reflect.Proxy
import android.content.Context
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23])
class ParentQuizPhoneTest {
    @Test fun readAndWriteRequireTheExistingParentalPinEvenOutsideKidsMode() {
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
            val endpoint = URL("http://127.0.0.1:${server.listeningPort}/$token/api/kids/questions")
            fun post(pin: String?, body: Map<String,String>): JSONObject {
                val connection = endpoint.openConnection() as HttpURLConnection
                connection.connectTimeout = 4000
                connection.readTimeout = 4000
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type","application/x-www-form-urlencoded")
                if (pin != null) connection.setRequestProperty("X-Aerial-Pin", pin)
                val bytes = body.entries.joinToString("&") { (k,v) -> k+"="+URLEncoder.encode(v,"UTF-8") }.toByteArray()
                connection.setFixedLengthStreamingMode(bytes.size)
                return try {
                    connection.outputStream.use { it.write(bytes) }
                    assertEquals(200, connection.responseCode)
                    JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                } finally { connection.disconnect() }
            }
            val read = mapOf("action" to "read")
            val banks = """[{"name":"周末","questions":[{"prompt":"一加一？","options":["一","二"],"answer":1}]}]"""
            val save = mapOf("action" to "save","banks" to banks,"selected" to "0","enabled" to "1","revision" to "0")
            assertEquals(0L, post("1234",read).getLong("revision"))
            assertTrue(post("0000",save).getBoolean("kidsLocked"))
            assertEquals(1L, post("1234",save).getLong("revision"))
            val protected = post(null,read)
            assertTrue(protected.getBoolean("kidsLocked"))
            assertFalse(protected.has("banks"))
            assertFalse(protected.has("builtinQuestions"))
            val restored = post("1234",read)
            assertEquals(2400, restored.getInt("builtinQuestions"))
            assertEquals("一加一？",restored.getJSONArray("banks").getJSONObject(0).getJSONArray("questions").getJSONObject(0).getString("prompt"))
            // At maximum CJK lengths, form encoding exceeds the usual 1 MiB phone cap.
            val options = listOf("甲","乙","丙","丁").joinToString(",") { JSONObject.quote(it.repeat(18)) }
            val questions = (1..1000).joinToString(",", "[", "]") {
                val prompt = it.toString().padStart(56, '问')
                """{"prompt":"$prompt","options":[$options],"answer":2}"""
            }
            assertTrue(URLEncoder.encode(questions, "UTF-8").length > 1_048_576)
            val edit = mapOf("action" to "edit", "index" to "0", "revision" to "1", "name" to "千题",
                "questions" to questions, "selected" to "0", "enabled" to "1")
            assertEquals(2L, post("1234",edit).getLong("revision"))
            val metadata = post("1234", mapOf("action" to "list")).getJSONArray("banks").getJSONObject(0)
            assertEquals(1000, metadata.getInt("count"))
            assertFalse(metadata.has("questions"))
            val fetch = mapOf("action" to "bank", "index" to "0", "revision" to "2")
            assertTrue(post(null,fetch).getBoolean("kidsLocked"))
            val rows = post("1234",fetch).getJSONArray("questions")
            assertEquals(1000, rows.length())
            assertEquals(2, rows.getJSONObject(999).getInt("answer"))
            assertTrue(rows.getJSONObject(999).getString("prompt").endsWith("1000"))
            val wrongMethod = endpoint.openConnection() as HttpURLConnection
            wrongMethod.readTimeout = 4000
            try { assertEquals(404,wrongMethod.responseCode) } finally { wrongMethod.disconnect() }
        } finally { PhoneServer.stop(ops) }
    }
}
