package com.phonepulse.monitor.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.phonepulse.monitor.R
import com.phonepulse.monitor.data.firewall.DnsProviderPreset
import com.phonepulse.monitor.data.firewall.FirewallConfig
import com.phonepulse.monitor.data.firewall.FirewallMode
import com.phonepulse.monitor.data.firewall.FirewallRepository
import com.phonepulse.monitor.data.firewall.FirewallRuntimeBus
import com.phonepulse.monitor.data.firewall.PacketCodec
import com.phonepulse.monitor.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

class PulseFirewallVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dnsExecutor = Executors.newFixedThreadPool(8)
    private var tunPfd: ParcelFileDescriptor? = null
    private var packetLoopJob: Job? = null
    private lateinit var repository: FirewallRepository
    private lateinit var connectivityManager: ConnectivityManager
    private val writeLock = Any()

    private data class CachedDnsReply(
        val payload: ByteArray,
        val expiresAtElapsedMs: Long
    )

    private val dnsCache = ConcurrentHashMap<String, CachedDnsReply>()
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        repository = FirewallRepository(this)
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopFirewall()
                return START_NOT_STICKY
            }
            ACTION_START, ACTION_RELOAD, null -> {
                startOrReloadFirewall()
            }
        }
        return START_STICKY
    }

    private fun startOrReloadFirewall() {
        val config = repository.loadConfig()
        val summary = buildSummary(config)
        val notification = buildNotification(summary)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {
        }

        packetLoopJob?.cancel()
        runCatching { tunPfd?.close() }
        tunPfd = null
        dnsCache.clear()

        val pfd = try {
            establishTunnel(config)
        } catch (t: Throwable) {
            FirewallRuntimeBus.setStopped("Failed to start VPN interface: ${t.message}")
            stopSelf()
            return
        }

        if (pfd == null) {
            FirewallRuntimeBus.setStopped("VPN permission revoked or unavailable")
            stopSelf()
            return
        }

        tunPfd = pfd
        registerUnderlyingNetworkTracker()
        syncUnderlyingNetworks()
        FirewallRuntimeBus.setStarted(config.mode, summary)

        packetLoopJob = serviceScope.launch {
            runPacketLoop(pfd, config)
        }
    }

    private fun establishTunnel(config: FirewallConfig): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("Tungsten Firewall")
            .setMtu(1500)
            .addAddress("10.10.250.2", 32)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { builder.setMetered(false) }
        }

        // Only call allowBypass() if user explicitly opted in
        if (config.allowSystemBypass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { builder.allowBypass() }
        }

        when (config.mode) {
            FirewallMode.DNS_SHIELD -> {
                // Route ONLY virtual DNS IPs (IPv4 + IPv6) so 5G+/464XLAT data runs natively without breaking internet
                builder.addDnsServer("10.10.250.1")
                builder.addRoute("10.10.250.1", 32)
                builder.addAddress("fd00:10:10::2", 128)
                builder.addDnsServer("fd00:10:10::1")
                builder.addRoute("fd00:10:10::1", 128)
                // Always exclude Tungsten itself in DNS_SHIELD so its DoH/UDP forwarder sockets never loop!
                runCatching { builder.addDisallowedApplication(packageName) }
            }
            FirewallMode.PER_APP_BLOCKLIST -> {
                val targets = config.blockedPackages
                    .filter { !(config.autoProtectTungsten && it == packageName) }
                if (targets.isEmpty()) {
                    builder.addRoute("10.10.250.1", 32)
                    runCatching { builder.addAllowedApplication(packageName) }
                } else {
                    builder.addRoute("0.0.0.0", 0)
                    if (config.blockIpv6) {
                        builder.addAddress("fd00:10:10::2", 128)
                        builder.addRoute("::", 0)
                    }
                    excludeLanSubnetsIfWanted(builder, config)
                    targets.forEach { pkg ->
                        runCatching { builder.addAllowedApplication(pkg) }
                    }
                }
            }
            FirewallMode.PER_APP_ALLOWLIST -> {
                builder.addRoute("0.0.0.0", 0)
                if (config.blockIpv6) {
                    builder.addAddress("fd00:10:10::2", 128)
                    builder.addRoute("::", 0)
                }
                excludeLanSubnetsIfWanted(builder, config)
                if (config.autoProtectTungsten) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }
                config.allowedPackages.forEach { pkg ->
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
            FirewallMode.STRICT_LOCKDOWN -> {
                builder.addRoute("0.0.0.0", 0)
                if (config.blockIpv6) {
                    builder.addAddress("fd00:10:10::2", 128)
                    builder.addDnsServer("fd00:10:10::1")
                    builder.addRoute("::", 0)
                }
                builder.addDnsServer("10.10.250.1")
                excludeLanSubnetsIfWanted(builder, config)
                if (config.autoProtectTungsten) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }
                config.bypassPackages.forEach { pkg ->
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
        }

        return builder.establish()
    }

    private fun registerUnderlyingNetworkTracker() {
        if (networkCallback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = syncUnderlyingNetworks()
            override fun onLost(network: Network) = syncUnderlyingNetworks()
        }
        networkCallback = cb
        runCatching { connectivityManager.registerDefaultNetworkCallback(cb) }
    }

    private fun unregisterUnderlyingNetworkTracker() {
        val cb = networkCallback ?: return
        networkCallback = null
        runCatching { connectivityManager.unregisterNetworkCallback(cb) }
    }

    @Suppress("DEPRECATION")
    private fun getPhysicalNetworks(): Array<Network> {
        return runCatching {
            connectivityManager.allNetworks.filter { net ->
                val caps = connectivityManager.getNetworkCapabilities(net) ?: return@filter false
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            }.toTypedArray()
        }.getOrDefault(emptyArray())
    }

    private fun syncUnderlyingNetworks() {
        val physical = getPhysicalNetworks()
        runCatching {
            if (physical.isNotEmpty()) {
                setUnderlyingNetworks(physical)
            } else {
                setUnderlyingNetworks(null)
            }
        }
    }

    private fun excludeLanSubnetsIfWanted(builder: Builder, config: FirewallConfig) {
        if (!config.allowLanTraffic || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val lanCidrs = listOf(
            "10.0.0.0" to 8,
            "172.16.0.0" to 12,
            "192.168.0.0" to 16
        )
        lanCidrs.forEach { (addr, prefix) ->
            runCatching {
                builder.excludeRoute(IpPrefix(InetAddress.getByName(addr), prefix))
            }
        }
    }

    private suspend fun runPacketLoop(
        pfd: ParcelFileDescriptor,
        config: FirewallConfig
    ) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buffer = ByteArray(32767)

        try {
            while (serviceScope.isActive) {
                val length = input.read(buffer)
                if (length <= 0) break
                val packetCopy = buffer.copyOf(length)

                if (config.mode == FirewallMode.DNS_SHIELD) {
                    val dnsQuery = PacketCodec.parseUdpDnsQuery(packetCopy, length)
                    if (dnsQuery != null) {
                        dnsExecutor.execute {
                            handleDnsPacket(dnsQuery, config, output)
                        }
                        continue
                    }
                    // Fail fast on TCP SYN (e.g. Android Private DNS probe on port 853 or TCP/53)
                    val tcpRst = PacketCodec.buildTcpResetIfSyn(packetCopy, length)
                    if (tcpRst != null) {
                        synchronized(writeLock) {
                            runCatching {
                                output.write(tcpRst)
                                output.flush()
                            }
                        }
                        continue
                    }
                }

                val inspected = PacketCodec.inspectPacket(packetCopy, length)
                val dest = if (inspected != null) {
                    if (inspected.destinationPort != null) {
                        "${inspected.destinationIp}:${inspected.destinationPort}"
                    } else {
                        inspected.destinationIp
                    }
                } else {
                    "Unknown"
                }

                FirewallRuntimeBus.recordBlockedPacket(
                    protocol = inspected?.protocol ?: "IP",
                    destination = dest,
                    bytes = length,
                    isIpv6 = inspected?.version == 6,
                    recordLog = config.logBlockedTraffic
                )
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { input.close() }
            runCatching { output.close() }
        }
    }

    private fun handleDnsPacket(
        dnsPacket: PacketCodec.DnsPacket,
        config: FirewallConfig,
        tunOutput: FileOutputStream
    ) {
        val domain = dnsPacket.queryDomain ?: "unknown"
        val isDomainBlocked = PacketCodec.shouldBlockDomain(domain, config)

        if (isDomainBlocked) {
            FirewallRuntimeBus.recordDnsEvent(
                domain = domain,
                blocked = true,
                bytes = dnsPacket.dnsPayload.size,
                cacheHit = false,
                recordLog = config.logBlockedTraffic
            )
            val blockedReply = PacketCodec.buildBlockedDnsPayload(dnsPacket.dnsPayload, rcode = 3)
            if (blockedReply != null) {
                writeTunPacket(tunOutput, PacketCodec.buildUdpResponsePacket(dnsPacket, blockedReply))
            }
            return
        }

        // Check 60s in-memory cache first for sub-millisecond response
        val cacheKey = "${domain.lowercase()}:${dnsPacket.queryType ?: 0}"
        val nowMs = SystemClock.elapsedRealtime()
        val cached = dnsCache[cacheKey]
        if (cached != null && nowMs < cached.expiresAtElapsedMs) {
            FirewallRuntimeBus.recordDnsEvent(
                domain = domain,
                blocked = false,
                bytes = dnsPacket.dnsPayload.size,
                cacheHit = true,
                recordLog = config.logBlockedTraffic
            )
            val rewritten = PacketCodec.rewriteDnsTxId(cached.payload, dnsPacket.dnsPayload)
            writeTunPacket(tunOutput, PacketCodec.buildUdpResponsePacket(dnsPacket, rewritten))
            return
        }

        val (responseDns, transportUsed) = resolveUpstreamDns(dnsPacket.dnsPayload, config)
        if (transportUsed != null) {
            FirewallRuntimeBus.setTransportLabel(transportUsed)
        }

        if (responseDns != null) {
            if (dnsCache.size > 400) dnsCache.clear()
            dnsCache[cacheKey] = CachedDnsReply(
                payload = responseDns,
                expiresAtElapsedMs = nowMs + 60_000L
            )
            FirewallRuntimeBus.recordDnsEvent(
                domain = domain,
                blocked = false,
                bytes = dnsPacket.dnsPayload.size,
                cacheHit = false,
                recordLog = config.logBlockedTraffic
            )
            writeTunPacket(tunOutput, PacketCodec.buildUdpResponsePacket(dnsPacket, responseDns))
        } else {
            // Return SERVFAIL immediately so apps/OS don't hang waiting 10s
            FirewallRuntimeBus.recordDnsEvent(
                domain = "$domain (unreachable)",
                blocked = false,
                bytes = dnsPacket.dnsPayload.size,
                cacheHit = false,
                recordLog = config.logBlockedTraffic
            )
            val servfail = PacketCodec.buildBlockedDnsPayload(dnsPacket.dnsPayload, rcode = 2)
            if (servfail != null) {
                writeTunPacket(tunOutput, PacketCodec.buildUdpResponsePacket(dnsPacket, servfail))
            }
        }
    }

    private fun writeTunPacket(tunOutput: FileOutputStream, packet: ByteArray) {
        synchronized(writeLock) {
            runCatching {
                tunOutput.write(packet)
                tunOutput.flush()
            }
        }
    }

    private fun resolveUpstreamDns(
        queryPayload: ByteArray,
        config: FirewallConfig
    ): Pair<ByteArray?, String?> {
        val preset = config.dnsPreset

        // 1. Primary Encrypted DoH (port 443 — bypasses carrier UDP/53 blocks and works over IPv6/464XLAT)
        if (config.useEncryptedDoh && preset.dohUrl != null) {
            val dohResp = forwardDnsOverHttps(queryPayload, preset.dohUrl, timeoutMs = 2500)
            if (dohResp != null) return dohResp to "DoH • ${preset.label}"
        }

        // 2. Primary IPv6 UDP/53 (works natively on IPv6-only cellular networks like Jio True5G)
        preset.ipv6?.let { ipv6Addr ->
            val v6Resp = forwardDnsOverUdp(queryPayload, ipv6Addr, timeoutMs = 1500)
            if (v6Resp != null) return v6Resp to "IPv6 UDP • ${preset.label}"
        }

        // 3. Primary IPv4 UDP/53
        val v4Ip = config.resolvedDnsIp()
        val v4Resp = forwardDnsOverUdp(queryPayload, v4Ip, timeoutMs = 1500)
        if (v4Resp != null) return v4Resp to "UDP/53 • $v4Ip"

        // 4. Automatic Healthy Failover (prevents Mullvad/ISP-blocked resolvers from dropping internet)
        if (config.autoFailoverDns) {
            val failoverDohUrls = listOf(
                DnsProviderPreset.ADGUARD_DNS.dohUrl!! to "Failover DoH • AdGuard",
                DnsProviderPreset.CLOUDFLARE_FAST.dohUrl!! to "Failover DoH • 1.1.1.1",
                DnsProviderPreset.GOOGLE.dohUrl!! to "Failover DoH • 8.8.8.8"
            )
            for ((url, label) in failoverDohUrls) {
                if (url == preset.dohUrl) continue
                val resp = forwardDnsOverHttps(queryPayload, url, timeoutMs = 2500)
                if (resp != null) return resp to label
            }

            val failoverUdpIps = listOf(
                "2606:4700:4700::1111" to "Failover IPv6 • 1.1.1.1",
                "94.140.14.14" to "Failover UDP • AdGuard",
                "8.8.8.8" to "Failover UDP • 8.8.8.8"
            )
            for ((ip, label) in failoverUdpIps) {
                val resp = forwardDnsOverUdp(queryPayload, ip, timeoutMs = 1500)
                if (resp != null) return resp to label
            }
        }

        return null to null
    }

    private fun forwardDnsOverHttps(
        queryPayload: ByteArray,
        dohUrl: String,
        timeoutMs: Int
    ): ByteArray? {
        var conn: HttpsURLConnection? = null
        return try {
            conn = (URL(dohUrl).openConnection() as HttpsURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                doOutput = true
                useCaches = false
                setRequestProperty("Content-Type", "application/dns-message")
                setRequestProperty("Accept", "application/dns-message")
            }
            conn.outputStream.use { out ->
                out.write(queryPayload)
                out.flush()
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { it.readBytes() }.takeIf { it.size >= 12 }
            } else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun forwardDnsOverUdp(
        queryPayload: ByteArray,
        upstreamIp: String,
        timeoutMs: Int
    ): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            protect(socket)
            // Bind to active physical network when available for reliable 464XLAT/IPv6 routing
            val physical = getPhysicalNetworks().firstOrNull()
            if (physical != null) {
                runCatching { physical.bindSocket(socket) }
            }
            socket.soTimeout = timeoutMs
            val address = InetAddress.getByName(upstreamIp)
            val request = DatagramPacket(queryPayload, queryPayload.size, address, 53)
            socket.send(request)

            val respBuffer = ByteArray(4096)
            val respPacket = DatagramPacket(respBuffer, respBuffer.size)
            socket.receive(respPacket)
            respBuffer.copyOf(respPacket.length).takeIf { it.size >= 12 }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun stopFirewall() {
        unregisterUnderlyingNetworkTracker()
        packetLoopJob?.cancel()
        packetLoopJob = null
        runCatching { tunPfd?.close() }
        tunPfd = null
        dnsCache.clear()
        FirewallRuntimeBus.setStopped()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopFirewall()
        super.onRevoke()
    }

    override fun onDestroy() {
        unregisterUnderlyingNetworkTracker()
        packetLoopJob?.cancel()
        runCatching { tunPfd?.close() }
        tunPfd = null
        dnsCache.clear()
        FirewallRuntimeBus.setStopped()
        serviceScope.cancel()
        dnsExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun buildSummary(config: FirewallConfig): String = when (config.mode) {
        FirewallMode.PER_APP_BLOCKLIST -> "${config.blockedPackages.size} apps blocked • IPv6 guard ${if (config.blockIpv6) "ON" else "OFF"}"
        FirewallMode.PER_APP_ALLOWLIST -> "${config.allowedPackages.size} apps allowed • IPv6 guard ${if (config.blockIpv6) "ON" else "OFF"}"
        FirewallMode.DNS_SHIELD -> {
            val modeTag = if (config.useEncryptedDoh && config.dnsPreset.dohUrl != null) "DoH" else "DNS"
            "$modeTag • ${config.dnsPreset.label} (${config.dnsPreset.region})"
        }
        FirewallMode.STRICT_LOCKDOWN -> "Zero-Leak Lockdown (${config.bypassPackages.size} bypassed)"
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Tungsten Firewall",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active on-device VPN firewall and DNS filter status"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(summary: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, PulseFirewallVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_shield)
            .setContentTitle("Tungsten Firewall Active")
            .setContentText(summary)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Disconnect", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.phonepulse.monitor.vpn.START"
        const val ACTION_RELOAD = "com.phonepulse.monitor.vpn.RELOAD"
        const val ACTION_STOP = "com.phonepulse.monitor.vpn.STOP"
        private const val CHANNEL_ID = "tungsten_firewall_channel"
        private const val NOTIFICATION_ID = 4401

        fun start(context: Context) {
            val intent = Intent(context, PulseFirewallVpnService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun reloadIfRunning(context: Context) {
            if (!FirewallRuntimeBus.liveStatus.value.isRunning) return
            val intent = Intent(context, PulseFirewallVpnService::class.java).apply {
                action = ACTION_RELOAD
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, PulseFirewallVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
