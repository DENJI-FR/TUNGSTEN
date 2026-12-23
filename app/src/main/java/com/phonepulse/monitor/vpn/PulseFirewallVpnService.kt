package com.phonepulse.monitor.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.phonepulse.monitor.R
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

class PulseFirewallVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunPfd: ParcelFileDescriptor? = null
    private var packetLoopJob: Job? = null
    private lateinit var repository: FirewallRepository
    private val writeLock = Any()

    override fun onCreate() {
        super.onCreate()
        repository = FirewallRepository(this)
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

        // Never call allowBypass() unless user explicitly opts in — prevents apps from leaking around VPN!
        if (config.allowSystemBypass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { builder.allowBypass() }
        }

        when (config.mode) {
            FirewallMode.DNS_SHIELD -> {
                // Route all DNS to local TUN resolver; sinkhole IPv6 ::/0 if blockIpv6 is enabled to stop 5G+ IPv6/ISP-DNS leaks!
                builder.addDnsServer("10.10.250.1")
                builder.addRoute("10.10.250.1", 32)
                if (config.blockIpv6) {
                    builder.addAddress("fd00:10:10::2", 128)
                    builder.addDnsServer("fd00:10:10::1")
                    builder.addRoute("::", 0)
                }
                if (config.autoProtectTungsten) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }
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
        val upstreamIp = config.resolvedDnsIp()

        try {
            while (serviceScope.isActive) {
                val length = input.read(buffer)
                if (length <= 0) break
                val packetCopy = buffer.copyOf(length)

                if (config.mode == FirewallMode.DNS_SHIELD) {
                    val dnsQuery = PacketCodec.parseIpv4UdpDnsQuery(packetCopy, length)
                    if (dnsQuery != null) {
                        serviceScope.launch {
                            handleDnsPacket(dnsQuery, upstreamIp, config, output)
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
        upstreamIp: String,
        config: FirewallConfig,
        tunOutput: FileOutputStream
    ) {
        val domain = dnsPacket.queryDomain ?: "unknown"
        val isAaaaBlocked = config.blockIpv6 && dnsPacket.queryType == 28 // QTYPE AAAA
        val isDomainBlocked = PacketCodec.shouldBlockDomain(domain, config)
        val isBlocked = isDomainBlocked || isAaaaBlocked

        FirewallRuntimeBus.recordDnsEvent(
            domain = if (isAaaaBlocked && !isDomainBlocked) "$domain (AAAA)" else domain,
            blocked = isBlocked,
            bytes = dnsPacket.dnsPayload.size,
            recordLog = config.logBlockedTraffic
        )

        val responseDns: ByteArray? = if (isDomainBlocked) {
            PacketCodec.buildBlockedDnsPayload(dnsPacket.dnsPayload, rcode = 3)
        } else if (isAaaaBlocked) {
            // Return clean NOERROR (0 answers) for AAAA so clients connect cleanly over IPv4 without IPv6 leak
            PacketCodec.buildBlockedDnsPayload(dnsPacket.dnsPayload, rcode = 0)
        } else {
            forwardDnsToUpstream(dnsPacket.dnsPayload, upstreamIp)
        }

        if (responseDns != null) {
            val replyIpPacket = PacketCodec.buildIpv4UdpResponsePacket(dnsPacket, responseDns)
            synchronized(writeLock) {
                runCatching {
                    tunOutput.write(replyIpPacket)
                    tunOutput.flush()
                }
            }
        }
    }

    private fun forwardDnsToUpstream(queryPayload: ByteArray, upstreamIp: String): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = 3500
            val address = InetAddress.getByName(upstreamIp)
            val request = DatagramPacket(queryPayload, queryPayload.size, address, 53)
            socket.send(request)

            val respBuffer = ByteArray(4096)
            val respPacket = DatagramPacket(respBuffer, respBuffer.size)
            socket.receive(respPacket)
            respBuffer.copyOf(respPacket.length)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun stopFirewall() {
        packetLoopJob?.cancel()
        packetLoopJob = null
        runCatching { tunPfd?.close() }
        tunPfd = null
        FirewallRuntimeBus.setStopped()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopFirewall()
        super.onRevoke()
    }

    override fun onDestroy() {
        packetLoopJob?.cancel()
        runCatching { tunPfd?.close() }
        tunPfd = null
        FirewallRuntimeBus.setStopped()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun buildSummary(config: FirewallConfig): String = when (config.mode) {
        FirewallMode.PER_APP_BLOCKLIST -> "${config.blockedPackages.size} apps blocked • IPv6 guard ${if (config.blockIpv6) "ON" else "OFF"}"
        FirewallMode.PER_APP_ALLOWLIST -> "${config.allowedPackages.size} apps allowed • IPv6 guard ${if (config.blockIpv6) "ON" else "OFF"}"
        FirewallMode.DNS_SHIELD -> "DNS ${config.resolvedDnsIp()} • ${if (config.blockIpv6) "IPv6 Sinkhole ON" else "IPv4 DNS"}"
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
