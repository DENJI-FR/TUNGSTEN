package com.phonepulse.monitor.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
            .setSession("PhonePulse Firewall")
            .setMtu(1500)
            .addAddress("10.10.250.2", 32)

        if (config.allowLanTraffic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { builder.allowBypass() }
        }

        when (config.mode) {
            FirewallMode.DNS_SHIELD -> {
                // Only intercept DNS traffic to 10.10.250.1/32; regular app traffic stays native!
                builder.addDnsServer("10.10.250.1")
                builder.addRoute("10.10.250.1", 32)
                if (config.autoProtectPhonePulse) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }
            }
            FirewallMode.PER_APP_BLOCKLIST -> {
                val targets = config.blockedPackages
                    .filter { !(config.autoProtectPhonePulse && it == packageName) }
                if (targets.isEmpty()) {
                    // Stand-by local interface without disrupting traffic when 0 apps are blocked
                    builder.addRoute("10.10.250.1", 32)
                    runCatching { builder.addAllowedApplication(packageName) }
                } else {
                    builder.addRoute("0.0.0.0", 0)
                    if (config.blockIpv6) {
                        builder.addAddress("fd00:10:10::2", 128)
                        builder.addRoute("::", 0)
                    }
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
                if (config.autoProtectPhonePulse) {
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
                    builder.addRoute("::", 0)
                }
                if (config.autoProtectPhonePulse) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }
                config.bypassPackages.forEach { pkg ->
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
        }

        return builder.establish()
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
                    recordLog = config.logBlockedTraffic
                )
            }
        } catch (_: Throwable) {
            // Normal on TUN fd close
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
        val isBlocked = PacketCodec.shouldBlockDomain(domain, config)
        FirewallRuntimeBus.recordDnsEvent(
            domain = domain,
            blocked = isBlocked,
            bytes = dnsPacket.dnsPayload.size,
            recordLog = config.logBlockedTraffic
        )

        val responseDns: ByteArray? = if (isBlocked) {
            PacketCodec.buildBlockedDnsPayload(dnsPacket.dnsPayload)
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
        FirewallMode.PER_APP_BLOCKLIST -> "${config.blockedPackages.size} apps blocked"
        FirewallMode.PER_APP_ALLOWLIST -> "${config.allowedPackages.size} apps allowed"
        FirewallMode.DNS_SHIELD -> "DNS ${config.resolvedDnsIp()} • ${if (config.blockAdsAndTrackers) "NetShield On" else "Custom"}"
        FirewallMode.STRICT_LOCKDOWN -> "Strict Lockdown (${config.bypassPackages.size} bypassed)"
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "PhonePulse Firewall",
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
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("PhonePulse Firewall Active")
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
        private const val CHANNEL_ID = "phonepulse_firewall_channel"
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
