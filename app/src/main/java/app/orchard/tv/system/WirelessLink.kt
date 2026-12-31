package app.orchard.tv.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.IBinder
import android.os.Parcel
import app.orchard.tv.R
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

/** No dex/native library is loaded by Home. Only bind to a separately installed release signer. */
internal object PairingPackage {
    const val URL_TEXT = "https://halo-tv.pages.dev/updates/halotv-pairing-1.apk"
    const val HASH = "267bec104cc22609bcd8978cee51a6ff2e34a64f934981e78fcb2e71817ae6db"
    @android.annotation.TargetApi(30)
    fun trusted(c: Context): Boolean = runCatching {
        val pm = c.packageManager
        pm.checkSignatures(c.packageName, WirelessProtocol.PACKAGE) == PackageManager.SIGNATURE_MATCH &&
            pm.getPackageInfo(WirelessProtocol.PACKAGE, 0).longVersionCode >= 1
    }.getOrDefault(false)

    @Synchronized
    fun download(c: Context): Intent {
        val dir = File(c.cacheDir, "updates").apply { mkdirs() }
        val file = File(dir, "pairing.apk")
        val tmp = File.createTempFile("pairing", ".part", dir)
        val connection = URL(URL_TEXT).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 8000
            connection.readTimeout = 15000
            connection.instanceFollowRedirects = false
            check(connection.responseCode == 200)
            val sha = MessageDigest.getInstance("SHA-256")
            var total = 0
            connection.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(32768)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        check(total <= 12 * 1024 * 1024 && !Thread.currentThread().isInterrupted)
                        sha.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                }
            }
            check(sha.digest().joinToString("") { "%02x".format(it) } == HASH)
            check(tmp.renameTo(file))
        } finally {
            tmp.delete()
            connection.disconnect()
        }
        val uri = if (c.packageName == WirelessProtocol.LITE)
            Uri.parse("content://" + c.packageName + ".updates/pairing.apk")
        else Uri.parse("content://" + c.packageName + ".files/updates/pairing.apk")
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

internal class WirelessRequest(val pairingPort: Int?, var code: String, val port: Int?)

internal class WirelessLink(private val app: Context) : LocalGrantSession, ServiceConnection {
    private val ready = CountDownLatch(1)
    @Volatile private var closed = false
    @Volatile private var binder: IBinder? = null
    private var bound = false

    override fun onServiceConnected(name: ComponentName, service: IBinder) {
        if (!closed && name.packageName == WirelessProtocol.PACKAGE && PairingPackage.trusted(app)) binder = service
        ready.countDown()
    }
    override fun onServiceDisconnected(name: ComponentName) { binder = null; ready.countDown() }
    override fun onNullBinding(name: ComponentName) = onServiceDisconnected(name)
    override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)

    private fun exchange(op: Int, write: (Parcel) -> Unit) {
        val target = checkNotNull(binder)
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(WirelessProtocol.SERVICE)
            write(data)
            check(!closed && target.transact(op, data, reply, 0))
            reply.readException()
            check(reply.readInt() == 1)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun connect(request: WirelessRequest) {
        try {
            val intent = Intent().setClassName(WirelessProtocol.PACKAGE, WirelessProtocol.SERVICE)
            synchronized(this) {
                check(!closed && PairingPackage.trusted(app))
                bound = app.bindService(intent, this, Context.BIND_AUTO_CREATE)
                check(bound)
            }
            check(ready.await(5, TimeUnit.SECONDS) && !closed)
            val pair = if (request.code.isNotEmpty()) {
                check(WirelessProtocol.validCode(request.code))
                val found = request.pairingPort ?: LocalAdbEndpoints.discover(app, "_adb-tls-pairing._tcp.")?.port
                    ?: throw LocalAdbFailure(R.string.wifi_pair_failed)
                exchange(WirelessProtocol.PAIR) { it.writeInt(found); it.writeString(request.code) }
                request.code = ""
                found
            } else null
            val port = request.port ?: LocalAdbEndpoints.discover(app, "_adb-tls-connect._tcp.")?.port
                ?: throw LocalAdbFailure(R.string.wifi_connect_failed)
            check(pair != port)
            try { exchange(WirelessProtocol.CONNECT) { it.writeInt(port) } }
            catch (_: Exception) { throw LocalAdbFailure(R.string.wifi_connect_failed) }
        } finally {
            request.code = ""
        }
    }

    override fun apply(context: Context, permission: LocalAccess, enable: Boolean): Boolean? {
        check(LocalAccess.mayRequest(context, permission, enable))
        // The firmware-specific read/compare/write procedure stays on the existing transport.
        if (permission != LocalAccess.CoocaaAutoStart) exchange(WirelessProtocol.APPLY) {
            it.writeString(permission.name)
            it.writeInt(if (enable) 1 else 0)
        }
        return null
    }

    @Synchronized override fun close() {
        closed = true
        binder = null
        ready.countDown()
        if (bound) {
            bound = false
            app.unbindService(this)
        }
    }
}
