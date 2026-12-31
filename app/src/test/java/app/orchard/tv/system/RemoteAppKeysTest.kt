package app.orchard.tv.system

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RemoteAppKeysTest {
    private val c get() = RuntimeEnvironment.getApplication()
    private val launches = mutableListOf<String>()
    private fun press(code: Int, repeat: Int = 0, action: Int = KeyEvent.ACTION_DOWN, meta: Int = 0) =
        RemoteAppKeys.handle(c, KeyEvent(100, 150, action, code, repeat, meta)) { launches.add(it) }

    @Test fun fiveKeysPreserveCustomLegacySlotsAndSwapOnce() {
        val old = intArrayOf(KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_PROG_RED)
        val keys = RemoteAppKeys.resolve(old)
        assertArrayEquals(old, keys.copyOf(3))
        assertEquals(5, keys.toSet().size)
        assertArrayEquals(keys, RemoteAppKeys.resolve(keys))
        for (slot in keys.indices) RemoteAppKeys.assign(c, slot, keys[slot], "pkg$slot")
        keys.forEach { assertTrue(press(it)); assertTrue(press(it, 1)) }
        assertEquals(List(5) { "pkg$it" }, launches)
        RemoteAppKeys.assign(c, 4, keys[0], "fifth")
        assertTrue(press(keys[0]))
        assertTrue(press(keys[4]))
        assertEquals(listOf("fifth", "pkg0"), launches.takeLast(2))
    }

    @Test fun joystickDoesNotLaunchRemoteShortcutsOrTriggerPowerHandling() {
        fun gameEvent(code: Int) = KeyEvent(100, 110, KeyEvent.ACTION_DOWN, code, 0, 0, 4, 102, 0,
            android.view.InputDevice.SOURCE_GAMEPAD)
        RemoteAppKeys.assign(c, 0, KeyEvent.KEYCODE_1, "music")
        assertFalse(RemoteAppKeys.handle(c, gameEvent(KeyEvent.KEYCODE_1)) { error("unexpected launch") })
        assertTrue(TvInputSafety.ignoreInHome(gameEvent(KeyEvent.KEYCODE_POWER)))
        assertTrue(TvInputSafety.ignoreInHome(gameEvent(KeyEvent.KEYCODE_UNKNOWN)))
        assertFalse(TvInputSafety.ignoreInHome(gameEvent(KeyEvent.KEYCODE_BUTTON_A)))
        assertFalse(TvInputSafety.ignoreInHome(gameEvent(KeyEvent.KEYCODE_DPAD_LEFT)))
        assertFalse(TvInputSafety.ignoreInHome(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_POWER)))
    }

    @Test fun receiverWindowIsNotTheManufacturersLauncherAndCleanerSkipsIt() {
        assertTrue(CastReceiver.window("tv.launcher", "tv.launcher.MiracastActivity"))
        assertFalse(CastReceiver.window("tv.launcher", "tv.launcher.HomeActivity"))
        assertFalse(CastReceiver.window("tv.launcher", "tv.launcher.BroadcastActivity"))
        val names = listOf("com.hpplay.happyplay.aw", "tv.podcast", "tv.miracast")
        assertEquals(listOf("tv.podcast"), BackgroundCleaner.select(
            names.map { BackgroundCleaner.Candidate(it, 2, false) }, "home", 1,
            emptySet(), emptySet()))
    }

    @Test fun unassignedRepeatUpAndClear() {
        assertFalse(press(KeyEvent.KEYCODE_1))
        RemoteAppKeys.assign(c, 0, KeyEvent.KEYCODE_1, "music")
        assertTrue(press(KeyEvent.KEYCODE_1))
        assertTrue(press(KeyEvent.KEYCODE_1, 1))
        assertTrue(press(KeyEvent.KEYCODE_1, action = KeyEvent.ACTION_UP))
        assertFalse(press(KeyEvent.KEYCODE_1, meta = KeyEvent.META_CTRL_ON))
        assertEquals(listOf("music"), launches)
        RemoteAppKeys.assign(c, 0, KeyEvent.KEYCODE_1, null)
        assertFalse(press(KeyEvent.KEYCODE_1))
    }

    @Test fun swapDigitsAndColorKeys() {
        RemoteAppKeys.assign(c, 0, KeyEvent.KEYCODE_1, "video")
        RemoteAppKeys.assign(c, 1, KeyEvent.KEYCODE_2, "music")
        RemoteAppKeys.assign(c, 2, KeyEvent.KEYCODE_PROG_RED, "photos")
        RemoteAppKeys.assign(c, 0, KeyEvent.KEYCODE_2, "video")
        assertTrue(press(KeyEvent.KEYCODE_NUMPAD_1))
        assertTrue(press(KeyEvent.KEYCODE_2))
        assertTrue(press(KeyEvent.KEYCODE_PROG_RED))
        assertFalse(press(KeyEvent.KEYCODE_3))
        assertEquals(listOf("music", "video", "photos"), launches)
        for (code in listOf(KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_POWER)) {
            assertNull(RemoteAppKeys.normalized(code))
            assertThrows(IllegalArgumentException::class.java) { RemoteAppKeys.assign(c, 0, code, "other") }
        }
        assertThrows(IllegalArgumentException::class.java) { RemoteAppKeys.assign(c, 5, KeyEvent.KEYCODE_4, "other") }
    }

    @Test fun sameWindowMenuBindsFromVisibleAppsClearsAndReturnsToTheSelectedRow() {
        lateinit var page: RemoteAppKeys.Menu.Page
        RemoteAppKeys.Menu(c, listOf("app" to "Video")) { page = it }.overview()
        assertEquals(5, page.rows.size)
        page.select(1)
        page.select(0)
        assertEquals(2, page.checked)
        page.back()
        assertEquals(0, page.initial)
        page.select(1)
        assertEquals(-1, page.checked)
        page.back()
        assertEquals(1, page.initial)
        page.back()
        assertEquals(1, page.initial)
        page.select(0)
        page.select(1)
        page.select(0)
        assertTrue(press(KeyEvent.KEYCODE_1))
        assertEquals(listOf("app"), launches)
        page.select(0)
        page.select(2)
        assertFalse(press(KeyEvent.KEYCODE_1))
    }

    @Test fun portDialogKeepsExistingValueUnlessConfirmed() {
        val controller = Robolectric.buildActivity(LocalPermissionActivity::class.java).setup()
        val activity = controller.get()
        fun <T> find(view: android.view.View, type: Class<T>, match: (T) -> Boolean): T? {
            if (type.isInstance(view) && match(type.cast(view)!!)) return type.cast(view)
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) find(view.getChildAt(i), type, match)?.let { return it }
            }
            return null
        }
        val button = find(activity.window.decorView, android.widget.Button::class.java) {
            it.text.startsWith(activity.getString(app.orchard.tv.R.string.local_port))
        }!!
        assertTrue(button.text.endsWith("5555"))
        fun open(): android.app.Dialog {
            button.performClick()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            return ShadowDialog.getLatestDialog()
        }
        fun android.app.Dialog.key(caption: String) =
            find(window!!.decorView, android.widget.TextView::class.java) { it.isClickable && it.text.toString() == caption }!!
        val confirm = activity.getString(app.orchard.tv.R.string.profile_save)
        val dialog = open()
        val field = find(dialog.window!!.decorView, android.widget.EditText::class.java) { true }!!
        assertTrue(field.text.isEmpty())
        dialog.key("9").performClick()
        assertEquals("9", field.text.toString())
        dialog.key(activity.getString(app.orchard.tv.R.string.sheet_port_clear)).performClick()
        assertTrue(field.text.isEmpty())
        field.setText("99999")
        dialog.key(confirm).performClick()
        assertTrue(dialog.isShowing)
        assertNotNull(field.error)
        field.setText("37123")
        dialog.key(confirm).performClick()
        assertTrue(button.text.endsWith("37123"))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        open().key(confirm).performClick()
        assertTrue(button.text.endsWith("37123"))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        open().key(activity.getString(app.orchard.tv.R.string.local_port_auto)).performClick()
        assertTrue(button.text.endsWith(activity.getString(app.orchard.tv.R.string.local_port_auto)))
        controller.pause().stop().destroy()
    }

    @Test fun portsAreBoundedAndLocal() {
        for (bad in listOf("0", "65536", "000001", "-1", "+1", "1.1", "host:5555", "", " ")) assertNull(LocalAdbEndpoints.port(bad))
        for (port in listOf(1, 5555, 65535)) {
            assertEquals(port, LocalAdbEndpoints.port(" $port "))
            val endpoints = LocalAdbEndpoints.forService(c, port)
            assertTrue(endpoints.isNotEmpty() && endpoints.all { it.port == port && LocalAdbEndpoints.isLocal(it.address) })
        }
        assertFalse(LocalAdbEndpoints.isLocal(InetAddress.getByName("0.0.0.0")))
        assertFalse(LocalAdbEndpoints.isLocal(InetAddress.getByName("224.0.0.1")))
        assertThrows(java.net.ConnectException::class.java) {
            LocalAdbSocket().use { it.open(listOf(InetSocketAddress("192.0.2.1", 5555))) }
        }
    }

    @Test fun changingPortCannotSkipAuthenticationOrEnablePairing() {
        val identity = LocalAdbIdentity.create()
        val cnxn = 0x4e584e43
        val stls = 0x534c5453
        for ((command, message) in listOf(cnxn to app.orchard.tv.R.string.local_permissions_no_rsa,
            stls to app.orchard.tv.R.string.local_permissions_tls)) {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 4000
                val peer = java.util.concurrent.FutureTask<Unit> {
                    server.accept().use { socket ->
                        socket.soTimeout = 4000
                        val input = java.io.DataInputStream(socket.getInputStream())
                        val header = ByteArray(24)
                        input.readFully(header)
                        val bytes = java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                        assertEquals(cnxn, bytes.int)
                        input.readFully(ByteArray(bytes.getInt(12)))
                        val reply = java.nio.ByteBuffer.allocate(24).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                            .putInt(command).putInt(0x01000000).putInt(4096).putInt(0).putInt(0).putInt(command.inv())
                        socket.getOutputStream().write(reply.array())
                    }
                }
                Thread(peer).start()
                LocalPermissionLink().use { link ->
                    val error = assertThrows(LocalAdbFailure::class.java) {
                        link.connect(identity, LocalAdbEndpoints.manual(server.localPort))
                    }
                    peer.get(5, java.util.concurrent.TimeUnit.SECONDS)
                    assertEquals(message, error.messageId)
                }
            }
        }
    }

    @Test fun localEphemeralPortAndCancellation() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            val endpoints = LocalAdbEndpoints.manual(server.localPort)
            val connection = LocalAdbSocket()
            val socket = connection.open(endpoints)
            assertEquals(server.localPort, socket.port)
            connection.close()
            assertTrue(socket.isClosed)
            assertThrows(java.io.IOException::class.java) { connection.open(endpoints) }
        }
    }
}
