package app.orchard.tv.system

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import android.os.PowerManager
import android.os.UserManager
import android.provider.Settings
import android.util.Base64
import app.orchard.tv.R
import com.tananaev.adblib.AdbCrypto
import com.tananaev.adblib.AdbProtocol
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale

/** The only operations the on-TV client can request, explicitly selected by the viewer. */
internal enum class LocalAccess(
    val label: Int,
    private val tclOp: String? = null,
    val startupPage: VendorStartupPage? = null,
) {
    HomeGuard(R.string.local_guard_access),
    Brightness(R.string.local_permissions_brightness),
    Battery(R.string.local_setup_battery),
    Usage(R.string.local_permissions_usage),
    Overlay(R.string.halo_setup_overlay),
    Notifications(R.string.cc_setup_revival_where),
    AutoStart(R.string.local_tcl_start, "android:auto_start", VendorStartupPage.Tcl),
    AssociatedStart(R.string.local_tcl_associated, "android:assoc_start", VendorStartupPage.Tcl),
    CoocaaAutoStart(R.string.local_coocaa_start, startupPage = VendorStartupPage.Coocaa);

    fun allowed(context: Context): Boolean? = runCatching {
        // Older TVs use the system setup guide only. Never infer granted access there.
        if (Build.VERSION.SDK_INT < 23) return null
        when (this) {
            HomeGuard -> LocalSetupServices.guardEnabled(context)
            Brightness -> Settings.System.canWrite(context)
            Overlay -> Settings.canDrawOverlays(context)
            Notifications -> LocalSetupServices.listenerEnabled(context)
            Battery -> (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .isIgnoringBatteryOptimizations(context.packageName)
            Usage -> (context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager)
                .checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
            AutoStart, AssociatedStart -> (context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager)
                .checkOpNoThrow(requireNotNull(tclOp), Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
            CoocaaAutoStart -> null // Read through the confirmed local ADB session only.
        }
    }.getOrNull()

    fun inEdition(pkg: String): Boolean = when (pkg) {
        "app.halotv.launcher" -> true
        "app.halotv.launcher.lite" -> this !in setOf(Usage, Overlay, Notifications)
        else -> false
    }

    fun applies(context: Context): Boolean = inEdition(context.packageName) && when {
        this == CoocaaAutoStart -> CoocaaStartup.matchesFirmware(Build.MODEL, Build.VERSION.SDK_INT, Build.VERSION.INCREMENTAL)
        tclOp != null -> hasTclSettings(context) && allowed(context) != null
        else -> true
    }

    fun needsChange(context: Context, enable: Boolean): Boolean = when {
        this == CoocaaAutoStart -> applies(context)
        this == HomeGuard && !enable -> LocalSetupServices.guardListed(context) == true
        else -> allowed(context) == !enable
    }

    fun service(pkg: String, uid: Int, enable: Boolean = true, guardList: String? = null): String? {
        require(inEdition(pkg) && uid >= 0)
        if (this == CoocaaAutoStart) {
            require(uid / 100000 == 0)
            return CoocaaStartup.writeService(pkg, enable)
        }
        return WirelessProtocol.operation(name, pkg, uid, enable, guardList)
    }

    companion object {
        private fun hasTclSettings(context: Context): Boolean = runCatching {
            val app = context.packageManager.getApplicationInfo("com.tcl.settings", 0)
            app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        }.getOrDefault(false)

        fun systemOnly(context: Context): Boolean = runCatching {
            if (Build.VERSION.SDK_INT < 23) return true
            val users = context.getSystemService(Context.USER_SERVICE) as UserManager
            val policy = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            users.hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES) ||
                users.hasUserRestriction(UserManager.DISALLOW_APPS_CONTROL) ||
                // isManagedProfile is public only from API 30. On older TVs where we
                // cannot identify the profile reliably, require a single owner user.
                (if (Build.VERSION.SDK_INT >= 30) users.isManagedProfile
                 else Process.myUid() / 100000 != 0 || users.userProfiles.size != 1) ||
                policy.activeAdmins.orEmpty().any { policy.isDeviceOwnerApp(it.packageName) || policy.isProfileOwnerApp(it.packageName) }
        }.getOrDefault(true)

        fun mayRequest(context: Context, access: LocalAccess, enable: Boolean = true): Boolean =
            Build.VERSION.SDK_INT >= 23 && access.applies(context) && !systemOnly(context) &&
                (!enable || access.startupPage == null || access.startupPage.resolve(context) != null) &&
                (access != HomeGuard || canChangeGuard(context, enable)) &&
                (access != Battery || (Process.myUid() / 100000 == 0 && runCatching {
                    (context.getSystemService(Context.USER_SERVICE) as UserManager).userProfiles.size == 1
                }.getOrDefault(false))) &&
                (access != CoocaaAutoStart || Process.myUid() / 100000 == 0) &&
                (access != Notifications || (Build.VERSION.SDK_INT >= 27 && LocalSetupServices.listener(context)?.className == "app.orchard.tv.guard.RevivalListener" &&
                    (!enable || Build.VERSION.SDK_INT > 29 || (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice == false))) &&
                (!enable || (access != Usage && access != Notifications && access != Overlay) || Build.VERSION.SDK_INT < 33 ||
                    GuardSetupHelp.restrictedSettingsBlocked(context) == false)

        private fun canChangeGuard(context: Context, enable: Boolean): Boolean = runCatching {
            val guard = LocalGuardRegistration.component(context.packageName)
            val declared = context.packageManager.getServiceInfo(guard, 0)
            guard == LocalSetupServices.guardComponent(context) &&
                declared.enabled && declared.applicationInfo.enabled &&
                declared.permission == android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE &&
                (!enable || (Build.VERSION.SDK_INT < 35 && GuardSetupHelp.restrictedSettingsBlocked(context) == false))
            // Newer enhanced-confirmation decisions are only readable by system Settings.
        }.getOrDefault(false)
    }
}

/** The per-app startup switch reported on Coocaa K3 in aerial-tv issue #864.
 * Vendor transaction numbers are specific to this firmware. */
internal object CoocaaStartup {
    private val reply = Regex("""Result:\s*Parcel\(\s*(?:0x0+:\s*)?00000000\s+(0000000[01])(?:\s+'[^'\r\n]*')?\s*\)""")

    fun matchesFirmware(model: String, sdk: Int, incremental: String): Boolean =
        model == "7T634_P3H" && sdk == 33 && incremental == "eng.www-da.20260902.162554"

    fun readService(pkg: String): String {
        require(LocalAccess.CoocaaAutoStart.inEdition(pkg))
        return "shell:service call skyresource 4 s16 $pkg i32 0"
    }

    fun writeService(pkg: String, enable: Boolean): String {
        require(LocalAccess.CoocaaAutoStart.inEdition(pkg))
        val value = if (enable) 1 else 0
        return "shell:service call skyresource 5 s16 $pkg i32 0 i32 $value"
    }

    fun granted(output: String): Boolean? =
        reply.matchEntire(output.trim())?.groupValues?.get(1)?.let { it == "00000001" }
}

internal class LocalAdbFailure(val messageId: Int) : IOException()

internal data class LocalAdbFrame(val command: Int, val a: Int, val b: Int, val body: ByteArray)

/** Consume a single shell stream. A short-lived command can close while its last ACK is in flight. */
internal object LocalAdbReply {
    fun drain(id: Int, next: () -> LocalAdbFrame, receive: ((ByteArray) -> Unit)? = null, acknowledgeData: (Int) -> Unit) {
        var peer = 0
        var received = 0
        while (true) {
            val frame = next() // all reads share the caller's deadline and checksum validation
            if (frame.command != AdbProtocol.CMD_OKAY && frame.command != AdbProtocol.CMD_WRTE &&
                frame.command != AdbProtocol.CMD_CLSE) invalid()
            if (frame.b in 1 until id) continue // response for a stream that already completed
            if (frame.b != id) invalid()
            if (frame.command == AdbProtocol.CMD_CLSE) {
                if (frame.body.isNotEmpty() || (peer != 0 && frame.a != 0 && frame.a != peer)) invalid()
                return // Includes a refused OPEN. Never reply to a peer CLOSE. Readback decides the result.
            }
            if (peer == 0) {
                if (frame.command != AdbProtocol.CMD_OKAY || frame.a == 0) invalid()
                peer = frame.a
                continue
            }
            if (frame.command != AdbProtocol.CMD_WRTE || frame.a != peer) invalid()
            received += frame.body.size
            if (received > 16_384) invalid()
            receive?.invoke(frame.body)
            acknowledgeData(peer)
        }
    }

    private fun invalid(): Nothing = throw LocalAdbFailure(R.string.local_permissions_refused)
}

/** Generated on the permission page so the viewer can read the fingerprint before connecting. */
internal class LocalAdbIdentity private constructor(val crypto: AdbCrypto, val publicKey: ByteArray, val fingerprint: String) {
    companion object {
        fun create(): LocalAdbIdentity {
            val crypto = AdbCrypto.generateAdbKeyPair { Base64.encodeToString(it, Base64.NO_WRAP) }
            val key = String(crypto.adbPublicKeyPayload, Charsets.US_ASCII).substringBefore(' ')
            val fingerprint = MessageDigest.getInstance("MD5").digest(Base64.decode(key, Base64.DEFAULT))
                .joinToString(":") { "%02X".format(Locale.US, it.toInt() and 255) }
            return LocalAdbIdentity(crypto, "$key HaloTV@this-TV\u0000".toByteArray(Charsets.US_ASCII), fingerprint)
        }
    }
}

/** One short foreground transaction, with an ephemeral RSA identity and no arbitrary shell API. */
internal interface LocalGrantSession : Closeable {
    fun apply(context: Context, permission: LocalAccess, enable: Boolean): Boolean?
}

internal class LocalPermissionLink : LocalGrantSession {
    private val connection = LocalAdbSocket()
    private lateinit var socket: Socket
    private var authorized = false
    private var stream = 0
    private lateinit var input: DataInputStream

    override fun close() = connection.close()

    fun connect(identity: LocalAdbIdentity, endpoints: List<InetSocketAddress>) {
        socket = connection.open(endpoints)
        input = DataInputStream(socket.getInputStream())
        val deadline = deadline(48_000)
        write(AdbProtocol.generateConnect())
        var tokens = 0
        while (true) {
            val frame = read(deadline)
            when (frame.command) {
                AdbProtocol.CMD_AUTH -> {
                    if (frame.a != AdbProtocol.AUTH_TYPE_TOKEN || frame.body.size != 20 || ++tokens > 2) invalid()
                    val answer = if (tokens == 1) {
                        AdbProtocol.generateAuth(AdbProtocol.AUTH_TYPE_SIGNATURE, identity.crypto.signAdbTokenPayload(frame.body))
                    } else {
                        AdbProtocol.generateAuth(AdbProtocol.AUTH_TYPE_RSA_PUBLIC, identity.publicKey)
                    }
                    write(answer)
                }
                AdbProtocol.CMD_CNXN -> {
                    // A fresh key must have been shown to the owner. Refuse insecure, unauthenticated daemons.
                    if (tokens != 2) throw LocalAdbFailure(R.string.local_permissions_no_rsa)
                    authorized = true
                    return
                }
                0x534c5453 -> throw LocalAdbFailure(R.string.local_permissions_tls)
                else -> invalid()
            }
        }
    }

    override fun apply(context: Context, permission: LocalAccess, enable: Boolean): Boolean? {
        check(authorized && !socket.isClosed)
        check(LocalAccess.mayRequest(context, permission, enable))
        val coocaa = permission == LocalAccess.CoocaaAutoStart
        if (coocaa) {
            val before = readCoocaaStartup(context.packageName) ?: return null
            if (before == enable) return before
        }
        val guardList = if (permission == LocalAccess.HomeGuard) {
            runCatching { Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) }
                .getOrElse { return null }
        } else null
        val service = permission.service(context.packageName, Process.myUid(), enable, guardList) ?: return null
        execute(service)
        return if (coocaa) readCoocaaStartup(context.packageName) else null
    }

    private fun readCoocaaStartup(pkg: String): Boolean? {
        val output = ByteArrayOutputStream()
        execute(CoocaaStartup.readService(pkg)) { output.write(it) }
        return CoocaaStartup.granted(output.toString(Charsets.UTF_8.name()))
    }

    private fun execute(service: String, receive: ((ByteArray) -> Unit)? = null) {
        val id = ++stream
        val end = deadline(6_000)
        write(AdbProtocol.generateOpen(id, service))
        LocalAdbReply.drain(id, { read(end) }, receive) { peer -> write(AdbProtocol.generateReady(id, peer)) }
    }

    private fun invalid(): Nothing = throw LocalAdbFailure(R.string.local_permissions_refused)
    private fun deadline(ms: Long) = System.nanoTime() + ms * 1_000_000
    private fun write(packet: ByteArray) { socket.getOutputStream().write(packet) }

    private fun bytes(size: Int, end: Long): ByteArray {
        val result = ByteArray(size)
        var offset = 0
        while (offset < size) {
            val remaining = (end - System.nanoTime()) / 1_000_000
            if (remaining <= 0) throw SocketTimeoutException()
            socket.soTimeout = remaining.toInt()
            val count = input.read(result, offset, size - offset)
            if (count <= 0) invalid()
            offset += count
        }
        return result
    }

    private fun read(end: Long): LocalAdbFrame {
        val header = ByteBuffer.wrap(bytes(24, end)).order(ByteOrder.LITTLE_ENDIAN)
        val command = header.int
        val a = header.int
        val b = header.int
        val size = header.int
        val checksum = header.int
        if (header.int != command.inv() || size !in 0..AdbProtocol.CONNECT_MAXDATA) invalid()
        val body = bytes(size, end)
        if (body.sumOf { it.toInt() and 255 } != checksum) invalid()
        return LocalAdbFrame(command, a, b, body)
    }
}
