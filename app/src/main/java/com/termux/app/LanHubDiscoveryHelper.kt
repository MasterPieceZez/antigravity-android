package com.termux.app

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList

data class DiscoveredLanHub(
    val name: String,
    val host: String,
    val port: Int,
    val url: String
)

/**
 * Discovers Antigravity Hub instances on the local Wi-Fi LAN using Android NSD (mDNS)
 * combined with a fast bounded subnet port-4400 sweep.
 */
object LanHubDiscoveryHelper {

    suspend fun discoverLanHubs(context: Context, timeoutMs: Long = 2_600L): List<DiscoveredLanHub> =
        withContext(Dispatchers.IO) {
            val found = CopyOnWriteArrayList<DiscoveredLanHub>()
            val seenUrls = Collections.synchronizedSet(HashSet<String>())

            fun record(name: String, host: String, port: Int) {
                val cleanHost = host.trim().trimStart('/')
                if (cleanHost.isEmpty() || cleanHost == "127.0.0.1") return
                val url = "http://$cleanHost:$port"
                if (seenUrls.add(url)) {
                    found.add(DiscoveredLanHub(name = name, host = cleanHost, port = port, url = url))
                }
            }

            // 1. NSD / mDNS discovery for _antigravity._tcp.
            val nsd = runCatching { context.getSystemService(Context.NSD_SERVICE) as? NsdManager }.getOrNull()
            var nsdListener: NsdManager.DiscoveryListener? = null
            if (nsd != null) {
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(regType: String?) = Unit
                    override fun onServiceFound(service: NsdServiceInfo?) {
                        if (service == null) return
                        @Suppress("DEPRECATION")
                        runCatching {
                            nsd.resolveService(service, object : NsdManager.ResolveListener {
                                override fun onResolveFailed(serviceInfo: NsdServiceInfo?, errorCode: Int) = Unit
                                override fun onServiceResolved(info: NsdServiceInfo?) {
                                    @Suppress("DEPRECATION")
                                    val host = info?.host?.hostAddress ?: return
                                    val port = info.port.takeIf { it in 1..65535 } ?: AntigravityEngine.HUB_PORT
                                    record(info.serviceName.ifBlank { "Antigravity LAN" }, host, port)
                                }
                            })
                        }
                    }
                    override fun onServiceLost(service: NsdServiceInfo?) = Unit
                    override fun onDiscoveryStopped(serviceType: String?) = Unit
                    override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
                    override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
                }
                nsdListener = listener
                runCatching {
                    nsd.discoverServices("_antigravity._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
                }
            }

            // 2. Fast bounded local /24 subnet scan on Hub port 4400
            val localIp = findLocalIpv4()
            val prefix = localIp?.substringBeforeLast('.')
            if (prefix != null) {
                val gate = Semaphore(32)
                coroutineScope {
                    (1..254).map { octet ->
                        async {
                            val ip = "$prefix.$octet"
                            if (ip == localIp) return@async
                            gate.withPermit {
                                val open = try {
                                    Socket().use { s ->
                                        s.connect(InetSocketAddress(ip, AntigravityEngine.HUB_PORT), 220)
                                        true
                                    }
                                } catch (_: Exception) {
                                    false
                                }
                                if (open) {
                                    record("LAN Hub ($ip)", ip, AntigravityEngine.HUB_PORT)
                                }
                            }
                        }
                    }.awaitAll()
                }
            } else {
                delay(timeoutMs.coerceAtMost(1500L))
            }

            if (nsd != null && nsdListener != null) {
                runCatching { nsd.stopServiceDiscovery(nsdListener) }
            }
            found.sortedBy { it.host }
        }

    fun findLocalIpv4(): String? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
            var fallback: String? = null
            while (ifaces.hasMoreElements()) {
                val nif = ifaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.")) return@runCatching ip
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback
        }.getOrNull()
    }
}
