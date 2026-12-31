package app.halotv.pairing

import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.provider.Settings
import app.orchard.tv.system.WirelessProtocol as Wire
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Explicit, short-lived binding. No network listener, shell input, host argument or boot receiver. */
class PairingService : Service() {
    private val clock = Executors.newSingleThreadScheduledExecutor()
    private var session: Session? = null

    override fun onBind(intent: Intent): IBinder = Session().also { session = it }
    override fun onUnbind(intent: Intent): Boolean {
        session?.stop()
        session = null
        return false
    }
    override fun onDestroy() {
        session?.stop()
        clock.shutdownNow()
        super.onDestroy()
    }

    private inner class Session : Binder() {
        @Volatile private var closed = false
        @Volatile private var client: AbsAdbConnectionManager? = null
        private var owner: Int? = null
        private var connected = false
        private var paired = false
        private val lock = Any()
        private val expiry = clock.schedule({ stop() }, 60, TimeUnit.SECONDS)

        fun stop() {
            closed = true
            expiry.cancel(false)
            client?.let { manager ->
                Thread({ runCatching { manager.disconnect() } }, "PairingClose").start()
                client = null
            }
        }

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in Wire.PAIR..Wire.CLOSE || reply == null) return super.onTransact(code, data, reply, flags)
            val uid = getCallingUid()
            val pm = packageManager
            val pkg = pm.getPackagesForUid(uid)?.singleOrNull()
            if ((pkg != Wire.STANDARD && pkg != Wire.LITE) ||
                pm.checkSignatures(uid, Process.myUid()) != PackageManager.SIGNATURE_MATCH) throw SecurityException()
            data.enforceInterface(Wire.SERVICE)
            val result = synchronized(lock) {
                if (closed || (owner != null && uid != owner)) return@synchronized false
                owner = uid
                val token = clearCallingIdentity()
                try {
                    if (code == Wire.CLOSE) { stop(); return@synchronized true }
                    val link = client ?: createClient().also { client = it }
                    check(!closed)
                    when (code) {
                        Wire.PAIR -> {
                            val port = data.readInt()
                            val pin = data.readString().orEmpty()
                            require(!connected && !paired && port in 1..65535 && Wire.validCode(pin))
                            paired = link.pair("127.0.0.1", port, pin)
                            paired
                        }
                        Wire.CONNECT -> {
                            val port = data.readInt()
                            require(!connected && port in 1..65535)
                            connected = link.connect("127.0.0.1", port)
                            connected
                        }
                        Wire.APPLY -> {
                            check(connected && !closed)
                            val name = data.readString().orEmpty()
                            val enable = data.readInt() == 1
                            val snapshot = if (name == "HomeGuard")
                                Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) else null
                            val operation = Wire.operation(name, pkg, uid, enable, snapshot) ?: return@synchronized false
                            check(!closed)
                            link.openStream(operation).use { stream ->
                                val buf = ByteArray(1024)
                                var total = 0
                                while (!closed) {
                                    val n = try { stream.read(buf, 0, buf.size) } catch (e: IOException) {
                                        if (e.message == "Stream closed.") break else throw e
                                    }
                                    if (n < 0) break
                                    total += n
                                    check(total <= 65536)
                                }
                            }
                            !closed // The foreground launcher reads back the actual system state.
                        }
                        else -> false
                    }
                } catch (_: Exception) {
                    stop()
                    false
                } catch (_: LinkageError) {
                    stop()
                    false
                } finally {
                    restoreCallingIdentity(token)
                }
            }
            reply.writeNoException()
            reply.writeInt(if (result) 1 else 0)
            return true
        }
    }

    private fun createClient(): AbsAdbConnectionManager {
        val identity = HostIdentity.load(applicationContext)
        return object : AbsAdbConnectionManager() {
            override fun getPrivateKey() = identity.first
            override fun getCertificate() = identity.second
            override fun getDeviceName() = "HaloTV-Local"
        }.apply { setApi(30); setTimeout(12, TimeUnit.SECONDS); setThrowOnUnauthorised(true) }
    }
}
