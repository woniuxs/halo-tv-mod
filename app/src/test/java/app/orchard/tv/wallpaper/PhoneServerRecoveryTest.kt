package app.orchard.tv.wallpaper

import android.content.Context
import android.text.TextUtils
import app.orchard.tv.R
import java.net.ServerSocket
import java.net.Socket
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// A device tunnel can already own the IPv4 loopback address on 8790 while the JVM binds the wildcard.
// Reserving the wildcard for startup makes the test request go to its own server.
internal fun startPhoneTestServer(context: Context): PhoneServer {
    val reservation = runCatching { ServerSocket(PhoneServer.PORT) }.getOrNull()
    return try { checkNotNull(PhoneServer.listen(context)) }
    finally { reservation?.close() }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class PhoneServerRecoveryTest {
    @Test fun aSingleBrowserSocketCanFetchMultipleRequests() {
        val app = RuntimeEnvironment.getApplication()
        val server = startPhoneTestServer(app)
        try {
            val token = PhoneAccess.token(app)
            Socket("127.0.0.1", server.listeningPort).use { socket ->
                socket.soTimeout = 3_000
                val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                repeat(3) {
                    socket.getOutputStream().apply {
                        write("GET /$token/ HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: keep-alive\r\n\r\n".toByteArray(Charsets.US_ASCII))
                        flush()
                    }
                    assertTrue(reader.readLine().startsWith("HTTP/1.1 200"))
                    val headers = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val length = headers.first { it.startsWith("Content-Length:", true) }.substringAfter(':').trim().toInt()
                    val html = buildString(length) { repeat(length) { append(reader.read().toChar()) } }
                    assertTrue(html.contains("haloInitialTab"))
                }
            }
        } finally { server.stop() }
    }

    @Test fun wrongPathsDoNotRevealTheLinkOrBlockValidRequests() {
        val app = RuntimeEnvironment.getApplication()
        val server = startPhoneTestServer(app)
        try {
            val token = PhoneAccess.token(app)
            for (suffix in listOf("", "api/state", "halo.js", "parent-quiz.js")) {
                val url = URL("http://127.0.0.1:${server.listeningPort}/invalid-link/$suffix")
                val request = url.openConnection() as HttpURLConnection
                try {
                    assertEquals(404, request.responseCode)
                    assertEquals("Not found", request.errorStream.bufferedReader().use { it.readText() })
                } finally { request.disconnect() }
            }
            val page = URL("http://127.0.0.1:${server.listeningPort}/$token/").readText()
            assertTrue(page.contains("haloInitialTab"))
        } finally { server.stop() }
    }

    @Test fun thePhoneCanOpenItsPageWhileBrowserSocketsAreWaitingForARequest() {
        val app = RuntimeEnvironment.getApplication()
        val server = startPhoneTestServer(app)
        val sockets = mutableListOf<Socket>()
        try {
            val port = server.listeningPort
            val token = PhoneAccess.token(app)
            repeat(8) { sockets.add(Socket("127.0.0.1", port)) }
            for (path in listOf("", "halo.js", "parent-quiz.js")) {
                val connection = URL("http://127.0.0.1:$port/$token/$path").openConnection() as HttpURLConnection
                connection.connectTimeout = 2_000
                connection.readTimeout = 2_000
                try {
                    assertEquals(path, 200, connection.responseCode)
                    assertTrue(connection.inputStream.use { it.read() } != -1)
                } finally { connection.disconnect() }
            }
        } finally {
            sockets.forEach { it.close() }
            server.stop()
        }
    }

    @Test fun startsOnAnotherPortWhenDefaultIsOccupied() {
        ServerSocket(PhoneServer.PORT).use {
            val server = PhoneServer.listen(RuntimeEnvironment.getApplication())
            assertNotNull(server)
            try {
                assertEquals(PhoneServer.PORT + 1, server!!.listeningPort)
                assertTrue(server.isAlive)
            } finally {
                server?.stop()
            }
        }
    }

    @Test fun tokenAddressWithoutSlashRedirectsToCanonicalPage() {
        val server = startPhoneTestServer(RuntimeEnvironment.getApplication())
        try {
            val field = server.javaClass.getDeclaredField("token").apply { isAccessible = true }
            val token = field.get(server) as String
            val connection = java.net.URL("http://127.0.0.1:${server.listeningPort}/$token")
                .openConnection() as java.net.HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 3000
            connection.readTimeout = 3000
            try {
                assertEquals(301, connection.responseCode)
                assertEquals("/$token/", connection.getHeaderField("Location"))
            } finally { connection.disconnect() }
        } finally { server.stop() }
    }

    @Test fun allTvCodesUseOneHomepageWithDirectStateLoading() {
        val app = RuntimeEnvironment.getApplication()
        val server = startPhoneTestServer(app)
        try {
            val token = PhoneAccess.token(app)
            val root = "http://127.0.0.1:${server.listeningPort}/$token/"
            val html = URL(root).readText()
            assertTrue(html.contains("statePoll = readWithDeadline(signal => api('api/state', null, signal))"))
            assertTrue(html.contains("return pollState("))
            assertTrue(html.contains("previous === state"))
            assertTrue(html.contains("src=\"halo.js\""))
            val script = URL(root + "halo.js").readText()
            assertFalse(script.contains("api/connection"))
            assertTrue(script.contains("return pollState("))
            assertTrue(script.contains("writeTail.then("))
        } finally { server.stop() }
    }

    @Test fun standaloneGuideIsReadOnlyAndNeverDisclosesTheManagementLink() {
        val app = RuntimeEnvironment.getApplication()
        val server = startPhoneTestServer(app)
        try {
            val token = server.javaClass.getDeclaredField("token").apply { isAccessible = true }.get(server) as String
            fun request(path: String, method: String = "GET") =
                (URL("http://127.0.0.1:${server.listeningPort}$path").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3000
                    readTimeout = 3000
                    requestMethod = method
                }
            val page = request("/guard-guide")
            try {
                assertEquals(200, page.responseCode)
                val html = page.inputStream.bufferedReader().use { it.readText() }
                assertTrue(html.contains("id=\"copy\""))
                assertTrue(html.contains(TextUtils.htmlEncode(app.getString(R.string.guard_guide_copy_prompt))))
                assertTrue(html.contains(app.packageName))
                assertFalse(html.contains(token))
                assertFalse(html.contains("github.com"))
                assertEquals("no-store", page.getHeaderField("Cache-Control"))
            } finally { page.disconnect() }
            for ((path, method) in listOf("/guard-guide" to "POST", "/guard-guide/api/state" to "GET", "/api/state" to "GET")) {
                val other = request(path, method)
                try { assertEquals(404, other.responseCode) } finally { other.disconnect() }
            }
        } finally { server.stop() }
    }

    @Test fun videoPreflightAndUploadRespondWithoutBuildingPageState() {
        val server = startPhoneTestServer(RuntimeEnvironment.getApplication())
        try {
            val token = server.javaClass.getDeclaredField("token").apply { isAccessible = true }.get(server)
            fun post(path: String, data: ByteArray = byteArrayOf()): JSONObject {
                val connection = URL("http://127.0.0.1:${server.listeningPort}/$token/api/videos/$path")
                    .openConnection() as HttpURLConnection
                connection.connectTimeout = 3000
                connection.readTimeout = 3000
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/octet-stream")
                connection.setFixedLengthStreamingMode(data.size)
                return try {
                    connection.outputStream.use { it.write(data) }
                    assertEquals(200, connection.responseCode)
                    JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                } finally { connection.disconnect() }
            }
            assertEquals("unsupported_type", post("check?name=unknown.zip&size=20").getString("error"))
            assertTrue(post("check?name=phone.mp4&size=20").isNull("error"))
            val result = post("send?name=video%20clip.mp4", byteArrayOf(1, 2, 3))
            assertEquals("invalid_video", result.getString("error"))
            assertFalse(result.getBoolean("saved"))
            assertTrue(result.isNull("videoId"))
            assertFalse(result.has("apps"))
        } finally { server.stop() }
    }

    @Test fun fallbackOnlyAcceptsRecognizedPhysicalInterfaces() {
        listOf("eth0", "wlan0", "wifi0", "en0").forEach { assertTrue(it, PhoneServer.isPhysicalLanName(it)) }
        listOf("tun0", "ppp0", "lo", "ap0", "wifi-aware0").forEach { assertFalse(it, PhoneServer.isPhysicalLanName(it)) }
    }
}
