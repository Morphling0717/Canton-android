package io.github.morphling0717.canto.remote.core.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import io.github.morphling0717.canto.remote.core.model.CantoJson
import io.github.morphling0717.canto.remote.core.model.RemoteDiscoverInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

data class DiscoveredCantoHost(
    val host: String,
    val port: Int,
    val app: String,
    val version: String,
    val mdnsHost: String,
    val lanIps: List<String>,
    val sourceTag: String,
) {
    val key: String get() = "$host:$port"
}

/**
 * Dual-Radar Zero-Failure LAN Host Discovery:
 * 1. UDP `:29581` broadcast (`CANTO_DISCOVER_V1`) -> works even when router blocks mDNS multicast
 * 2. Android `NsdManager` (`_canto-remote._tcp.`) + direct `canto.local:29580` HTTP probe
 * 3. Direct parallel probe of known historical LAN IPs for instant DHCP-resilient reconnect
 */
class LanDiscoveryEngine(
    private val context: Context,
    baseHttpClient: OkHttpClient,
) {
    private val probeClient = baseHttpClient.newBuilder()
        .connectTimeout(1400, TimeUnit.MILLISECONDS)
        .readTimeout(1600, TimeUnit.MILLISECONDS)
        .build()

    private val _discoveredHosts = MutableStateFlow<List<DiscoveredCantoHost>>(emptyList())
    val discoveredHosts: StateFlow<List<DiscoveredCantoHost>> = _discoveredHosts.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    suspend fun scanOnce(extraCandidateHosts: List<String> = emptyList(), port: Int = 29580): List<DiscoveredCantoHost> {
        _scanning.value = true
        return try {
            val found = LinkedHashMap<String, DiscoveredCantoHost>()
            coroutineScope {
                val udpJob = async(Dispatchers.IO) { probeUdpBroadcast() }
                val mdnsJob = async(Dispatchers.IO) { probeHttpHost("canto.local", port, "mDNS") }
                val nsdJob = async(Dispatchers.IO) { probeNsdService() }
                val extraJobs = extraCandidateHosts
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && it != "canto.local" }
                    .distinct()
                    .map { ip -> async(Dispatchers.IO) { probeHttpHost(ip, port, "直连") } }

                for (h in udpJob.await()) {
                    found.putIfAbsent(h.key, h)
                }
                mdnsJob.await()?.let { mdns ->
                    // Deduplicate if UDP already found the same host IP/port
                    val existingKey = found.entries.firstOrNull { (_, v) ->
                        v.port == mdns.port && (v.mdnsHost.equals(mdns.mdnsHost, ignoreCase = true) || v.lanIps.intersect(mdns.lanIps.toSet()).isNotEmpty())
                    }?.key
                    if (existingKey != null) {
                        val prev = found[existingKey]!!
                        if (!prev.sourceTag.contains("mDNS")) {
                            found[existingKey] = prev.copy(sourceTag = "${prev.sourceTag} · mDNS")
                        }
                    } else {
                        found.putIfAbsent(mdns.key, mdns)
                    }
                }
                for (h in nsdJob.await()) {
                    val already = found.values.any { it.port == h.port && it.mdnsHost.equals(h.mdnsHost, ignoreCase = true) }
                    if (!already) found.putIfAbsent(h.key, h)
                }
                for (job in extraJobs) {
                    job.await()?.let { found.putIfAbsent(it.key, it) }
                }
            }
            val list = found.values.toList()
            _discoveredHosts.value = list
            list
        } finally {
            _scanning.value = false
        }
    }

    suspend fun probeHttpHost(host: String, port: Int = 29580, sourceTag: String = "HTTP"): DiscoveredCantoHost? =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("http://$host:$port/api/remote/discover")
                    .get()
                    .build()
                probeClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string() ?: return@use null
                    val info = CantoJson.decodeFromString<RemoteDiscoverInfo>(body)
                    if (info.app.isBlank()) return@use null
                    val resolvedHost = if (host == "canto.local") {
                        host
                    } else {
                        info.preferredIp.ifBlank { host }
                    }
                    DiscoveredCantoHost(
                        host = resolvedHost,
                        port = info.port,
                        app = info.app,
                        version = info.version,
                        mdnsHost = info.mdnsHost,
                        lanIps = info.lanIps,
                        sourceTag = sourceTag,
                    )
                }
            }.getOrNull()
        }

    private fun probeUdpBroadcast(): List<DiscoveredCantoHost> {
        val results = LinkedHashMap<String, DiscoveredCantoHost>()
        val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = runCatching {
            wifiMgr?.createMulticastLock("canto_udp_discover")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 350

                val payload = UDP_DISCOVER_MAGIC.toByteArray(Charsets.UTF_8)
                val targets = collectBroadcastAddresses()
                for (addr in targets) {
                    runCatching {
                        socket.send(DatagramPacket(payload, payload.size, addr, UDP_DISCOVER_PORT))
                    }
                }

                val deadline = System.currentTimeMillis() + 1100L
                val buf = ByteArray(2048)
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val pkt = DatagramPacket(buf, buf.size)
                        socket.receive(pkt)
                        val text = String(pkt.data, pkt.offset, pkt.length, Charsets.UTF_8).trim()
                        val info = runCatching {
                            CantoJson.decodeFromString<RemoteDiscoverInfo>(text)
                        }.getOrNull() ?: continue
                        val peerIp = pkt.address?.hostAddress?.takeIf { it.isNotBlank() }
                        val host = info.preferredIp.ifBlank { peerIp ?: continue }
                        val entry = DiscoveredCantoHost(
                            host = host,
                            port = info.port,
                            app = info.app,
                            version = info.version,
                            mdnsHost = info.mdnsHost,
                            lanIps = info.lanIps,
                            sourceTag = "UDP 雷达",
                        )
                        results.putIfAbsent(entry.key, entry)
                    } catch (_: SocketTimeoutException) {
                        // continue until deadline
                    }
                }
            }
        } catch (_: Exception) {
            // ignore network permission/socket errors
        } finally {
            runCatching { lock?.release() }
        }
        return results.values.toList()
    }

    private fun collectBroadcastAddresses(): List<InetAddress> {
        val out = LinkedHashSet<InetAddress>()
        runCatching { out.add(InetAddress.getByName("255.255.255.255")) }
        runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (ni in ifaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    if (ia.address is Inet4Address) {
                        ia.broadcast?.let { out.add(it) }
                    }
                }
            }
        }
        return out.toList()
    }

    @Suppress("DEPRECATION")
    private suspend fun probeNsdService(): List<DiscoveredCantoHost> {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return emptyList()
        val found = ArrayList<DiscoveredCantoHost>()
        withTimeoutOrNull(1400L) {
            kotlinx.coroutines.suspendCancellableCoroutine<Unit> { cont ->
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) {
                        runCatching { nsd.stopServiceDiscovery(this) }
                    }
                    override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) {}
                    override fun onDiscoveryStarted(serviceType: String?) {}
                    override fun onDiscoveryStopped(serviceType: String?) {}
                    override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                        runCatching {
                            nsd.resolveService(
                                serviceInfo,
                                object : NsdManager.ResolveListener {
                                    override fun onResolveFailed(info: NsdServiceInfo?, err: Int) {}
                                    override fun onServiceResolved(info: NsdServiceInfo) {
                                        val ip = info.host?.hostAddress ?: return
                                        val p = if (info.port > 0) info.port else 29580
                                        synchronized(found) {
                                            found.add(
                                                DiscoveredCantoHost(
                                                    host = ip,
                                                    port = p,
                                                    app = "Canto",
                                                    version = "",
                                                    mdnsHost = "canto.local",
                                                    lanIps = listOf(ip),
                                                    sourceTag = "NSD mDNS",
                                                ),
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                    override fun onServiceLost(serviceInfo: NsdServiceInfo?) {}
                }
                runCatching {
                    nsd.discoverServices(MDNS_SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
                }
                cont.invokeOnCancellation {
                    runCatching { nsd.stopServiceDiscovery(listener) }
                }
            }
        }
        return synchronized(found) { found.toList() }
    }

    companion object {
        const val UDP_DISCOVER_PORT = 29581
        const val UDP_DISCOVER_MAGIC = "CANTO_DISCOVER_V1"
        const val MDNS_SERVICE_TYPE = "_canto-remote._tcp."
    }
}
