package app.orchard.tv.system

import android.content.Context
import androidx.annotation.RequiresApi
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.io.Closeable
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** The app can connect only to addresses assigned to this device. */
internal object LocalAdbEndpoints {
    private val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    private val loopbackV6 = InetAddress.getByAddress(ByteArray(16).apply { this[15] = 1 })

    fun port(text: String): Int? = text.trim().takeIf { it.length in 1..5 && it.all { c -> c in '0'..'9' } }
        ?.toIntOrNull()?.takeIf { it in 1..65535 }

    fun isLocal(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isMulticastAddress) return false
        return address.isLoopbackAddress || runCatching {
            NetworkInterface.getByInetAddress(address)?.isUp == true
        }.getOrDefault(false)
    }

    fun manual(port: Int): List<InetSocketAddress> {
        require(port in 1..65535)
        val addresses = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterNot { it.isLinkLocalAddress }
        }.getOrDefault(emptyList())
        return (listOf(loopback, loopbackV6) + addresses).filter(::isLocal).distinct().map { InetSocketAddress(it, port) }
    }

    fun forService(context: Context, port: Int?): List<InetSocketAddress> {
        if (port != null) return manual(port)
        if (android.os.Build.VERSION.SDK_INT < 16) return manual(5555)
        val found = runCatching { discover(context) }.getOrNull() ?: return manual(5555)
        return listOf(found) + manual(found.port).filterNot { it == found }
    }

    @RequiresApi(16)
    @Suppress("DEPRECATION")
    internal fun discover(context: Context, serviceType: String = "_adb._tcp."): InetSocketAddress? {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return null
        val candidates = ArrayBlockingQueue<NsdServiceInfo>(16)
        val discovery = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onServiceLost(info: NsdServiceInfo) { candidates.remove(info) }
            override fun onServiceFound(info: NsdServiceInfo) { candidates.offer(info) }
        }
        if (runCatching { nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, discovery) }.isFailure) return null
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(3)
        try {
            val seen = mutableSetOf<String>()
            while (System.nanoTime() < end) {
                val info = candidates.poll((end - System.nanoTime()).coerceAtLeast(1L), TimeUnit.NANOSECONDS) ?: return null
                if (!seen.add(info.serviceName)) continue
                val resolved = AtomicReference<InetSocketAddress?>()
                val done = CountDownLatch(1)
                val resolver = object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done.countDown()
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val host = info.host
                        if (host != null && isLocal(host) && info.port in 1..65535) {
                            resolved.set(InetSocketAddress(host, info.port))
                        }
                        done.countDown()
                    }
                }
                if (runCatching { nsd.resolveService(info, resolver) }.isFailure) continue
                if (!done.await((end - System.nanoTime()).coerceAtLeast(1L), TimeUnit.NANOSECONDS)) return null
                resolved.get()?.let { return it }
            }
            return null
        } finally {
            runCatching { nsd.stopServiceDiscovery(discovery) }
        }
    }
}

/** Closing the session also cancels an in-flight connect or handshake. */
internal class LocalAdbSocket : Closeable {
    private var closed = false
    private var current: Socket? = null

    fun open(endpoints: List<InetSocketAddress>): Socket {
        var failure: IOException? = null
        for (endpoint in endpoints) {
            val address = endpoint.address ?: continue
            if (!LocalAdbEndpoints.isLocal(address) || endpoint.port !in 1..65535) continue
            val socket = synchronized(this) {
                if (closed) throw IOException("Local ADB session closed")
                Socket().also { current = it }
            }
            try {
                socket.connect(endpoint, 1200)
                socket.tcpNoDelay = true
                return socket
            } catch (error: IOException) {
                failure = error
                runCatching { socket.close() }
            }
        }
        throw failure ?: ConnectException("No local ADB endpoint")
    }

    @Synchronized
    override fun close() {
        closed = true
        current?.close()
        current = null
    }
}
