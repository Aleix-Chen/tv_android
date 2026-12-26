package com.aleix.tvfornas.data.nas

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

@Immutable
data class DiscoveredNasHost(
    val ip: String,
    val hostName: String,
    val vendorLabel: String,
    val smbPort: Int = 445,
    val supportsSmb: Boolean = true,
    val httpEndpoint: String? = null,
    val discoveryMethod: String = "SMB 扫描"
) {
    val displayTitle: String
        get() = if (hostName.isNotBlank() && hostName != ip) "$hostName ($ip)" else ip
}

/**
 * High-speed, zero-lag LAN NAS & shared drive auto-discovery engine designed for 32-bit Android TV:
 * 1. mDNS / Bonjour (`NsdManager` `_smb._tcp.` & `_webdav._tcp.`) — instant zero-config discovery for
 *    Synology, fnOS (飞牛), QNAP, ZSpace (极空间), UGREEN (绿联), TrueNAS, macOS, and OpenWrt/Avahi.
 * 2. WS-Discovery (`239.255.255.250:3702` UDP Probe) — discovers modern Windows 10/11 & Linux `wsdd` shares.
 * 3. Bounded-concurrency `/24` LAN IPv4 TCP port sweep (`445`, `139`, `5244` Alist, `5005` WebDAV) +
 *    NetBIOS Node Status (`UDP 137 NBSTAT`) machine name resolution.
 */
class LanNasDiscoveryScanner(
    private val context: Context
) {
    suspend fun scanLan(
        onProgress: (progressFraction: Float, statusText: String, currentResults: List<DiscoveredNasHost>) -> Unit
    ): List<DiscoveredNasHost> = withContext(Dispatchers.IO) {
        val discovered = ConcurrentHashMap<String, DiscoveredNasHost>()
        val localIpv4s = detectLocalLanIpv4Addresses()
        val subnetPrefixes = localIpv4s
            .map { ip -> ip.substringBeforeLast('.') }
            .distinct()
            .take(2)

        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = runCatching {
            wifiManager?.createMulticastLock("tv_for_nas_lan_discovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        fun snapshotSorted(): List<DiscoveredNasHost> {
            return discovered.values.sortedWith(
                compareByDescending<DiscoveredNasHost> { it.supportsSmb }
                    .thenByDescending { it.hostName.isNotBlank() && it.hostName != it.ip }
                    .thenBy { ipToSortableLong(it.ip) }
            )
        }

        fun mergeHost(candidate: DiscoveredNasHost) {
            if (candidate.ip in localIpv4s) return
            discovered.compute(candidate.ip) { _, existing ->
                if (existing == null) {
                    candidate
                } else {
                    val bestName = when {
                        existing.hostName.isNotBlank() && existing.hostName != existing.ip -> existing.hostName
                        candidate.hostName.isNotBlank() && candidate.hostName != candidate.ip -> candidate.hostName
                        else -> existing.ip
                    }
                    val mergedMethod = if (existing.discoveryMethod.contains(candidate.discoveryMethod)) {
                        existing.discoveryMethod
                    } else {
                        "${existing.discoveryMethod} + ${candidate.discoveryMethod}"
                    }
                    val bestVendor = if (existing.vendorLabel != GENERIC_SMB_VENDOR) {
                        existing.vendorLabel
                    } else {
                        candidate.vendorLabel
                    }
                    existing.copy(
                        hostName = bestName,
                        vendorLabel = bestVendor,
                        smbPort = if (existing.supportsSmb) existing.smbPort else candidate.smbPort,
                        supportsSmb = existing.supportsSmb || candidate.supportsSmb,
                        httpEndpoint = existing.httpEndpoint ?: candidate.httpEndpoint,
                        discoveryMethod = mergedMethod
                    )
                }
            }
        }

        try {
            val subnetDesc = subnetPrefixes.joinToString(", ") { "$it.x" }.ifBlank { "局域网" }
            onProgress(0.05f, "正在启动 mDNS / WSD 广播与网段 ($subnetDesc) 扫描...", emptyList())

            coroutineScope {
                // Engine 1: Android NsdManager mDNS (_smb._tcp. & _webdav._tcp.)
                val mdnsJob = launch {
                    runMdnsDiscovery(durationMs = 2_200L) { host ->
                        mergeHost(host)
                    }
                }

                // Engine 2: WS-Discovery UDP multicast probe (Windows 10/11 & wsdd NAS)
                val wsdJob = launch {
                    val wsdIps = sendWsDiscoveryProbe(timeoutMs = 750)
                    for (ip in wsdIps) {
                        if (ip in localIpv4s) continue
                        if (isTcpPortOpen(ip, 445, 280)) {
                            val nbName = queryNetBiosName(ip, 380).orEmpty()
                            mergeHost(
                                DiscoveredNasHost(
                                    ip = ip,
                                    hostName = nbName.ifBlank { ip },
                                    vendorLabel = inferVendorLabel(nbName, hasAlist = false, hasWebDav = false),
                                    smbPort = 445,
                                    supportsSmb = true,
                                    discoveryMethod = "WSD 发现"
                                )
                            )
                        }
                    }
                }

                // Engine 3: Fast bounded-concurrency /24 subnet sweep (36 coroutines, throttled UI updates)
                if (subnetPrefixes.isNotEmpty()) {
                    val candidates = buildList {
                        for (prefix in subnetPrefixes) {
                            for (hostOctet in 1..254) {
                                val ip = "$prefix.$hostOctet"
                                if (ip !in localIpv4s) add(ip)
                            }
                        }
                    }
                    val total = candidates.size.coerceAtLeast(1)
                    val completed = AtomicInteger(0)
                    val lastUiEmitMs = java.util.concurrent.atomic.AtomicLong(0L)
                    val emitLock = Any()
                    val semaphore = Semaphore(36)

                    candidates.map { ip ->
                        async {
                            semaphore.withPermit {
                                probeSingleIp(ip)?.let { found ->
                                    mergeHost(found)
                                }
                                val done = completed.incrementAndGet()
                                val now = System.currentTimeMillis()
                                val prev = lastUiEmitMs.get()
                                if (done == total || (now - prev >= 140L && lastUiEmitMs.compareAndSet(prev, now))) {
                                    val fraction = 0.08f + 0.87f * (done.toFloat() / total.toFloat())
                                    val snap = snapshotSorted()
                                    synchronized(emitLock) {
                                        onProgress(
                                            fraction,
                                            "正在扫描局域网共享设备 ($done/$total)，已发现 ${snap.size} 台服务器...",
                                            snap
                                        )
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                } else {
                    delay(2_200L)
                }

                mdnsJob.join()
                wsdJob.join()
            }

            val finalResults = snapshotSorted()
            val summary = if (finalResults.isEmpty()) {
                "扫描完成：当前网段未检测到开启 SMB(445) 或 Alist/WebDAV 的共享设备"
            } else {
                "扫描完成：共自动发现 ${finalResults.size} 台局域网共享存储服务器"
            }
            onProgress(1f, summary, finalResults)
            finalResults
        } finally {
            runCatching {
                if (multicastLock?.isHeld == true) {
                    multicastLock.release()
                }
            }
        }
    }

    private fun probeSingleIp(ip: String): DiscoveredNasHost? {
        val smb445 = isTcpPortOpen(ip, 445, timeoutMs = 250)
        val smb139 = if (!smb445) isTcpPortOpen(ip, 139, timeoutMs = 180) else false

        // Quick probe for Alist (5244) or Synology/NAS WebDAV (5005) only if SMB is open or common NAS host
        val alistOpen = isTcpPortOpen(ip, 5244, timeoutMs = 150)
        val webDavOpen = if (!smb445 && !alistOpen) isTcpPortOpen(ip, 5005, timeoutMs = 150) else false

        if (!smb445 && !smb139 && !alistOpen && !webDavOpen) {
            return null
        }

        val nbName = if (smb445 || smb139) {
            queryNetBiosName(ip, timeoutMs = 380).orEmpty()
        } else {
            ""
        }

        val httpUrl = when {
            alistOpen -> "http://$ip:5244"
            webDavOpen -> "http://$ip:5005"
            else -> null
        }

        return DiscoveredNasHost(
            ip = ip,
            hostName = nbName.ifBlank { ip },
            vendorLabel = inferVendorLabel(nbName, hasAlist = alistOpen, hasWebDav = webDavOpen),
            smbPort = if (smb445) 445 else 139,
            supportsSmb = smb445 || smb139,
            httpEndpoint = httpUrl,
            discoveryMethod = when {
                nbName.isNotBlank() -> "SMB / NetBIOS"
                smb445 || smb139 -> "SMB 端口发现"
                alistOpen -> "Alist 网盘服务"
                else -> "WebDAV 共享"
            }
        )
    }

    private suspend fun runMdnsDiscovery(
        durationMs: Long,
        onDiscovered: (DiscoveredNasHost) -> Unit
    ) {
        val nsdManager = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
            ?: return
        val serviceTypes = listOf("_smb._tcp.", "_webdav._tcp.")
        val activeListeners = mutableListOf<NsdManager.DiscoveryListener>()
        val scope = CoroutineScope(Dispatchers.IO)

        for (serviceType in serviceTypes) {
            val isSmbType = serviceType.startsWith("_smb")
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String?) = Unit
                override fun onServiceLost(service: NsdServiceInfo?) = Unit
                override fun onDiscoveryStopped(serviceType: String?) = Unit
                override fun onStartDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String?, errorCode: Int) = Unit

                override fun onServiceFound(serviceInfo: NsdServiceInfo?) {
                    val info = serviceInfo ?: return
                    runCatching {
                        @Suppress("DEPRECATION")
                        nsdManager.resolveService(info, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(si: NsdServiceInfo?, errorCode: Int) = Unit
                            override fun onServiceResolved(resolved: NsdServiceInfo?) {
                                val r = resolved ?: return
                                val hostAddr = r.host ?: return
                                if (hostAddr !is Inet4Address) return
                                val ip = hostAddr.hostAddress ?: return
                                val cleanName = r.serviceName?.trim().orEmpty()
                                val port = r.port.takeIf { it > 0 } ?: if (isSmbType) 445 else 5005
                                scope.launch {
                                    onDiscovered(
                                        DiscoveredNasHost(
                                            ip = ip,
                                            hostName = cleanName.ifBlank { ip },
                                            vendorLabel = inferVendorLabel(
                                                cleanName,
                                                hasAlist = false,
                                                hasWebDav = !isSmbType
                                            ),
                                            smbPort = if (isSmbType) port else 445,
                                            supportsSmb = isSmbType || isTcpPortOpen(ip, 445, 220),
                                            httpEndpoint = if (!isSmbType) "http://$ip:$port" else null,
                                            discoveryMethod = "mDNS 零配置"
                                        )
                                    )
                                }
                            }
                        })
                    }
                }
            }
            val started = runCatching {
                nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                true
            }.getOrDefault(false)
            if (started) {
                activeListeners += listener
            }
        }

        try {
            delay(durationMs)
        } finally {
            for (l in activeListeners) {
                runCatching { nsdManager.stopServiceDiscovery(l) }
            }
        }
    }

    private fun sendWsDiscoveryProbe(timeoutMs: Int): Set<String> {
        val ips = HashSet<String>()
        runCatching {
            val msgId = UUID.randomUUID().toString()
            val xml = """
                <?xml version="1.0" encoding="utf-8"?>
                <soap:Envelope xmlns:soap="http://www.w3.org/2003/05/soap-envelope"
                               xmlns:wsa="http://schemas.xmlsoap.org/ws/2004/08/addressing"
                               xmlns:wsd="http://schemas.xmlsoap.org/ws/2005/04/discovery">
                  <soap:Header>
                    <wsa:Action>http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</wsa:Action>
                    <wsa:MessageID>urn:uuid:$msgId</wsa:MessageID>
                    <wsa:To>urn:schemas-xmlsoap-org:ws:2005:04:discovery</wsa:To>
                  </soap:Header>
                  <soap:Body><wsd:Probe/></soap:Body>
                </soap:Envelope>
            """.trimIndent().toByteArray(StandardCharsets.UTF_8)

            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                val group = InetAddress.getByName("239.255.255.250")
                val packet = DatagramPacket(xml, xml.size, group, 3702)
                socket.send(packet)

                val recvBuf = ByteArray(4096)
                val deadline = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < deadline) {
                    val resp = DatagramPacket(recvBuf, recvBuf.size)
                    runCatching {
                        socket.receive(resp)
                        val addr = resp.address
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            addr.hostAddress?.let { ips += it }
                        }
                    }.onFailure {
                        return@use
                    }
                }
            }
        }
        return ips
    }

    companion object {
        private const val GENERIC_SMB_VENDOR = "SMB 共享服务器"

        internal fun detectLocalLanIpv4Addresses(): Set<String> {
            val result = LinkedHashSet<String>()
            runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptySet()
                while (interfaces.hasMoreElements()) {
                    val nif = interfaces.nextElement()
                    if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                    val nameLower = nif.name.lowercase(Locale.ROOT)
                    if (nameLower.startsWith("tun") || nameLower.startsWith("ppp") ||
                        nameLower.startsWith("rmnet") || nameLower.startsWith("dummy")
                    ) {
                        continue
                    }
                    val addrs = nif.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                            addr.hostAddress?.let { result += it }
                        }
                    }
                }
            }
            return result
        }

        internal fun isTcpPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
            return runCatching {
                Socket().use { sock ->
                    sock.connect(InetSocketAddress(ip, port), timeoutMs)
                    true
                }
            }.getOrDefault(false)
        }

        /**
         * Sends an RFC 1002 NetBIOS Node Status (`NBSTAT` `*<00>`) UDP query to port 137
         * and extracts the primary workstation/file-server NetBIOS machine name.
         */
        internal fun queryNetBiosName(ip: String, timeoutMs: Int = 380): String? {
            return runCatching {
                val request = buildNetBiosNodeStatusQueryPacket()
                DatagramSocket().use { socket ->
                    socket.soTimeout = timeoutMs
                    val target = InetAddress.getByName(ip)
                    socket.send(DatagramPacket(request, request.size, target, 137))
                    val buf = ByteArray(1024)
                    val resp = DatagramPacket(buf, buf.size)
                    socket.receive(resp)
                    parseNetBiosNodeStatusResponse(buf, resp.length)
                }
            }.getOrNull()
        }

        internal fun buildNetBiosNodeStatusQueryPacket(): ByteArray {
            val out = ByteBuffer.allocate(50)
            out.putShort(0x1337.toShort()) // Transaction ID
            out.putShort(0x0000.toShort()) // Flags: standard query
            out.putShort(1.toShort())      // QDCOUNT = 1
            out.putShort(0.toShort())      // ANCOUNT = 0
            out.putShort(0.toShort())      // NSCOUNT = 0
            out.putShort(0.toShort())      // ARCOUNT = 0
            // NetBIOS encoded wildcard name "*\0\0..." (32 bytes starting with length 0x20: "CKAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA")
            out.put(0x20.toByte())
            out.put("CKAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA".toByteArray(StandardCharsets.US_ASCII))
            out.put(0x00.toByte())
            out.putShort(0x0021.toShort()) // QTYPE = NBSTAT (0x0021)
            out.putShort(0x0001.toShort()) // QCLASS = IN (0x0001)
            return out.array()
        }

        internal fun parseNetBiosNodeStatusResponse(data: ByteArray, length: Int): String? {
            if (length < 57) return null
            // Header (12) + Question/Answer Name (34) + Type(2) + Class(2) + TTL(4) + RDLENGTH(2) = offset 56 is NUM_NAMES
            var numNamesOffset = 56
            // Handle DNS pointer compression (0xC0 0x0C) in answer RR if server compressed name to 2 bytes instead of 34 bytes
            if ((data[12].toInt() and 0xC0) == 0xC0) {
                numNamesOffset = 24
            }
            if (numNamesOffset >= length) return null
            val numNames = data[numNamesOffset].toInt() and 0xFF
            if (numNames <= 0 || numNames > 32) return null

            var cursor = numNamesOffset + 1
            var fallbackUniqueName: String? = null
            for (i in 0 until numNames) {
                if (cursor + 18 > length) break
                val rawName = String(data, cursor, 15, StandardCharsets.US_ASCII).trim()
                val suffixType = data[cursor + 15].toInt() and 0xFF
                val flags = ((data[cursor + 16].toInt() and 0xFF) shl 8) or (data[cursor + 17].toInt() and 0xFF)
                val isGroup = (flags and 0x8000) != 0
                cursor += 18

                if (!isGroup && rawName.isNotBlank() && !rawName.startsWith("__MSBROWSE__")) {
                    // 0x20 = File Server Service (exact SMB server name!)
                    if (suffixType == 0x20) {
                        return rawName
                    }
                    // 0x00 = Workstation Service
                    if (suffixType == 0x00 && fallbackUniqueName == null) {
                        fallbackUniqueName = rawName
                    }
                }
            }
            return fallbackUniqueName
        }

        internal fun inferVendorLabel(
            hostName: String,
            hasAlist: Boolean,
            hasWebDav: Boolean
        ): String {
            val lower = hostName.lowercase(Locale.ROOT)
            return when {
                lower.contains("synology") || lower.contains("diskstation") || lower.startsWith("ds") -> "群晖 Synology NAS"
                lower.contains("fnos") || lower.contains("feiniu") || lower.contains("trim") -> "飞牛 fnOS NAS"
                lower.contains("qnap") || lower.startsWith("ts-") -> "威联通 QNAP NAS"
                lower.contains("zspace") || lower.contains("z4") -> "极空间 NAS"
                lower.contains("ugreen") || lower.contains("dxp") || lower.contains("dh2") -> "绿联 UGREEN NAS"
                lower.contains("truenas") || lower.contains("freenas") -> "TrueNAS 存储"
                lower.contains("unraid") -> "Unraid NAS"
                lower.contains("openwrt") || lower.contains("immortalwrt") || lower.contains("xiaomi") -> "路由器局域网网盘"
                lower.contains("macbook") || lower.contains("imac") || lower.contains("mac-") -> "macOS 文件共享"
                lower.startsWith("desktop-") || lower.startsWith("laptop-") || lower.contains("win") -> "Windows 共享电脑"
                hasAlist -> "NAS / Alist 网盘"
                hasWebDav -> "WebDAV 网络共享"
                else -> GENERIC_SMB_VENDOR
            }
        }

        private fun ipToSortableLong(ip: String): Long {
            val parts = ip.split('.')
            if (parts.size != 4) return Long.MAX_VALUE
            var acc = 0L
            for (p in parts) {
                acc = (acc shl 8) or (p.toLongOrNull()?.coerceIn(0L, 255L) ?: 0L)
            }
            return acc
        }
    }
}
