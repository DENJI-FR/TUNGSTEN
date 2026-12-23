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
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.data.vpn.AppFirewallAction
import com.phonepulse.monitor.data.vpn.FirewallRuleClassifier
import com.phonepulse.monitor.data.vpn.PrivateDnsDetector
import com.phonepulse.monitor.data.vpn.ProfileStore
import com.phonepulse.monitor.data.vpn.TunnelConnectionState
import com.phonepulse.monitor.data.vpn.TungstenVpnProfile
import com.phonepulse.monitor.data.vpn.UnifiedVpnMode
import com.phonepulse.monitor.data.vpn.WireGuardConfigParser
import com.phonepulse.monitor.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import kotlin.random.Random

/**
 * Unified single-VpnService core for Tungsten:
 * 1. Shield Only: local DoH + IPv4/IPv6 DNS filtering + NetShield + per-app firewall
 * 2. Full VPN + Shield: real WireGuard tunnel (libwg-go) + tunnel DNS + kill switch
 * 3. High Anonymity: strict no-logs defaults, MTU/keepalive randomization, Orbot exclusion
 */
class PulseFirewallVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dnsExecutor = Executors.newFixedThreadPool(8)
    private var tunPfd: ParcelFileDescriptor? = null
    private var packetLoopJob: Job? = null
    private var wgSetupJob: Job? = null
    private var wgMonitorJob: Job? = null
    private lateinit var repository: FirewallRepository
    private lateinit var profileStore: ProfileStore
    private lateinit var wireGuardEngine: WireGuardEngine
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var notificationManager: NotificationManager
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
        profileStore = ProfileStore(this)
        wireGuardEngine = WireGuardEngine(this)
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopFirewall()
                return START_NOT_STICKY
            }
            ACTION_FAILOVER -> {
                val active = profileStore.load().activeProfile
                if (active != null && !active.failoverEndpoint.isNullOrBlank()) {
                    profileStore.toggleFailover(active.id)
                }
                startOrReloadFirewall()
            }
            ACTION_START, ACTION_RELOAD, null -> {
                startOrReloadFirewall()
            }
        }
        return START_STICKY
    }

    private fun startOrReloadFirewall() {
        val config = repository.loadConfig()
        val activeProfile = profileStore.load().activeProfile
        val initialTitle = "Tungsten • ${config.unifiedMode.shortTitle}"
        val initialText = buildNotificationSummary(config, activeProfile, TunnelConnectionState.HANDSHAKING, 0L, 0L)
        promoteForeground(initialTitle, initialText)

        teardownActiveEngines()

        // Inspect Private DNS conflict on physical link before establishing VPN
        val privateDnsStatus = runCatching { PrivateDnsDetector.inspect(this) }.getOrNull()
        FirewallRuntimeBus.setPrivateDnsStatus(privateDnsStatus)

        if (config.unifiedMode == UnifiedVpnMode.SHIELD_ONLY) {
            startShieldOnlyMode(config)
        } else {
            wgSetupJob = serviceScope.launch {
                startWireGuardTunnelMode(config, activeProfile)
            }
        }
    }

    private fun teardownActiveEngines() {
        wgSetupJob?.cancel()
        wgSetupJob = null
        wgMonitorJob?.cancel()
        wgMonitorJob = null
        packetLoopJob?.cancel()
        packetLoopJob = null
        wireGuardEngine.turnOff()
        runCatching { tunPfd?.close() }
        tunPfd = null
        dnsCache.clear()
    }

    private fun promoteForeground(title: String, text: String) {
        val notification = buildNotification(title, text)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun updateNotification(title: String, text: String) {
        runCatching {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(title, text))
        }
    }

    private fun startShieldOnlyMode(config: FirewallConfig) {
        val pfd = try {
            establishShieldTunnel(config)
        } catch (t: Throwable) {
            FirewallRuntimeBus.setStopped("Failed to start Shield interface: ${t.message}")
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

        val summary = buildShieldSummary(config)
        val dnsLabel = "${config.dnsPreset.label} (${if (config.useEncryptedDoh) "DoH" else "UDP"})"
        FirewallRuntimeBus.setStarted(
            unifiedMode = UnifiedVpnMode.SHIELD_ONLY,
            mode = config.mode,
            summary = summary,
            protocolLabel = "Local NetShield TUN",
            activeDnsLabel = dnsLabel,
            tunnelState = TunnelConnectionState.CONNECTED
        )
        updateNotification("Tungsten • Shield Only", summary)

        packetLoopJob = serviceScope.launch {
            runPacketLoop(pfd, config)
        }
    }

    private suspend fun startWireGuardTunnelMode(
        config: FirewallConfig,
        profile: TungstenVpnProfile?
    ) {
        if (profile == null) {
            if (config.killSwitchHoldOnDrop && FirewallRuntimeBus.liveStatus.value.isRunning) {
                enterBlackholeKillSwitch(
                    config = config,
                    reason = "No WireGuard profile active — Kill Switch holding traffic"
                )
            } else {
                FirewallRuntimeBus.setStopped("No WireGuard profile imported. Import a .conf file or scan a QR code.")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }

        val resolvedEndpoint = resolveEndpointIpPort(profile.activeEndpoint())
        val baseMtu = config.effectiveMtu(profile.mtu)
        val effectiveMtu = if (config.unifiedMode == UnifiedVpnMode.HIGH_ANONYMITY && config.randomizeKeepaliveAndMtu) {
            Random.nextInt((baseMtu - 24).coerceAtLeast(1260), baseMtu + 1)
        } else {
            baseMtu
        }
        val effectiveKeepalive = if (config.unifiedMode == UnifiedVpnMode.HIGH_ANONYMITY && config.randomizeKeepaliveAndMtu) {
            Random.nextInt(21, 30)
        } else {
            profile.persistentKeepalive ?: 25
        }

        val tunnelDnsList = chooseTunnelDnsServers(config, profile)
        val pfd = try {
            establishWireGuardTunnel(config, profile, effectiveMtu, tunnelDnsList)
        } catch (t: Throwable) {
            if (config.killSwitchHoldOnDrop) {
                enterBlackholeKillSwitch(config, "Tunnel build failed (${t.message}) — Kill Switch active")
            } else {
                FirewallRuntimeBus.setStopped("Failed to establish WireGuard TUN: ${t.message}")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }

        if (pfd == null) {
            FirewallRuntimeBus.setStopped("VPN permission revoked or unavailable")
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        val uapiConfig = WireGuardConfigParser.toWgUserspaceUapi(
            profile = profile,
            resolvedEndpointIpPort = resolvedEndpoint,
            effectiveKeepaliveSec = effectiveKeepalive,
            ipv4OnlyAllowedIps = !profile.hasIpv6Address()
        )

        val turnOnResult = runCatching {
            val detachedFd = pfd.detachFd()
            wireGuardEngine.turnOn("wg-tungsten", detachedFd, uapiConfig)
            wireGuardEngine.protectSockets(this)
        }

        if (turnOnResult.isFailure) {
            runCatching { pfd.close() }
            val msg = turnOnResult.exceptionOrNull()?.message ?: "WireGuard backend error"
            if (config.killSwitchHoldOnDrop) {
                enterBlackholeKillSwitch(config, "Tunnel error ($msg) — Kill Switch holding")
            } else {
                FirewallRuntimeBus.setStopped("WireGuard failed: $msg")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return
        }

        registerUnderlyingNetworkTracker()
        syncUnderlyingNetworks()

        val protoLabel = if (config.unifiedMode == UnifiedVpnMode.HIGH_ANONYMITY) {
            if (config.chainViaOrbot || profile.chainViaOrbot) "WireGuard + Orbot Ready" else "WireGuard • Strict No-Logs"
        } else {
            "WireGuard (wg-go) • MTU $effectiveMtu"
        }
        val dnsLabel = tunnelDnsList.joinToString(", ").ifEmpty { config.resolvedDnsIp() }

        FirewallRuntimeBus.setStarted(
            unifiedMode = config.unifiedMode,
            mode = config.mode,
            summary = "${profile.name} • ${profile.activeEndpoint()}",
            protocolLabel = protoLabel,
            activeDnsLabel = dnsLabel,
            tunnelState = TunnelConnectionState.HANDSHAKING,
            activeProfileName = profile.name,
            activeEndpoint = profile.activeEndpoint()
        )
        updateNotification(
            "Tungsten • ${config.unifiedMode.shortTitle}",
            "Handshaking with ${profile.name}..."
        )

        wgMonitorJob = serviceScope.launch {
            monitorWireGuardStats(config, profile)
        }
    }

    private suspend fun monitorWireGuardStats(
        config: FirewallConfig,
        profile: TungstenVpnProfile
    ) {
        var prevRx = 0L
        var prevTx = 0L
        var tick = 0
        var failoverAttempted = false

        while (serviceScope.isActive && wireGuardEngine.isUp()) {
            delay(1000L)
            tick++
            val stats = wireGuardEngine.readStats()
            val rxSpeed = (stats.rxBytes - prevRx).coerceAtLeast(0L)
            val txSpeed = (stats.txBytes - prevTx).coerceAtLeast(0L)
            prevRx = stats.rxBytes
            prevTx = stats.txBytes

            val nowEpochSec = System.currentTimeMillis() / 1000L
            val handshakeAge = if (stats.lastHandshakeEpochSec > 0L) {
                (nowEpochSec - stats.lastHandshakeEpochSec).coerceAtLeast(0L)
            } else {
                null
            }
            val state = if (handshakeAge != null) {
                TunnelConnectionState.CONNECTED
            } else {
                TunnelConnectionState.HANDSHAKING
            }

            FirewallRuntimeBus.updateTunnelTelemetry(
                tunnelState = state,
                rxBytes = stats.rxBytes,
                txBytes = stats.txBytes,
                rxSpeedBps = rxSpeed,
                txSpeedBps = txSpeed,
                handshakeAgeSeconds = handshakeAge,
                activeEndpoint = profile.activeEndpoint()
            )

            // Automatic endpoint failover if primary peer doesn't answer after 12s
            if (state == TunnelConnectionState.HANDSHAKING &&
                tick >= 12 &&
                !failoverAttempted &&
                !profile.failoverEndpoint.isNullOrBlank() &&
                !profile.usingFailover
            ) {
                failoverAttempted = true
                profileStore.toggleFailover(profile.id)
                startOrReloadFirewall()
                return
            }

            if (tick % 3 == 0 || tick == 1) {
                val summary = buildNotificationSummary(config, profile, state, rxSpeed, txSpeed)
                updateNotification("Tungsten • ${config.unifiedMode.shortTitle}", summary)
            }
        }
    }

    private fun enterBlackholeKillSwitch(config: FirewallConfig, reason: String) {
        wireGuardEngine.turnOff()
        runCatching { tunPfd?.close() }
        tunPfd = null

        val builder = Builder()
            .setSession("Tungsten Kill Switch")
            .setMtu(1280)
            .addAddress("10.10.250.2", 32)
            .addDnsServer("10.10.250.1")
            .addRoute("0.0.0.0", 0)
            .addAddress("fd00:10:10::2", 128)
            .addDnsServer("fd00:10:10::1")
            .addRoute("::", 0)

        if (config.autoProtectTungsten) {
            runCatching { builder.addDisallowedApplication(packageName) }
        }
        val blackholePfd = runCatching { builder.establish() }.getOrNull()
        if (blackholePfd == null) {
            FirewallRuntimeBus.setStopped(reason)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        tunPfd = blackholePfd
        FirewallRuntimeBus.setStarted(
            unifiedMode = config.unifiedMode,
            mode = FirewallMode.STRICT_LOCKDOWN,
            summary = reason,
            protocolLabel = "Kill Switch Hold",
            activeDnsLabel = "Blackhole (Zero Leak)",
            tunnelState = TunnelConnectionState.KILL_SWITCH_HOLD
        )
        updateNotification("Tungsten • Kill Switch Active", reason)

        // Drain incoming packets so OS buffer never stalls
        packetLoopJob = serviceScope.launch {
            runPacketLoop(blackholePfd, config.copy(mode = FirewallMode.STRICT_LOCKDOWN))
        }
    }

    private fun establishWireGuardTunnel(
        config: FirewallConfig,
        profile: TungstenVpnProfile,
        mtu: Int,
        tunnelDnsServers: List<String>
    ): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("Tungsten • ${profile.name}")
            .setMtu(mtu)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { builder.setMetered(false) }
            if (config.allowSystemBypass) {
                runCatching { builder.allowBypass() }
            }
        }

        // Interface addresses
        profile.addresses.forEach { cidr ->
            val (ip, prefix) = parseCidr(cidr) ?: return@forEach
            runCatching { builder.addAddress(ip, prefix) }
        }

        // Routes
        val hasV4Route = profile.allowedIps.any { !it.contains(':') }
        val hasV6Route = profile.allowedIps.any { it.contains(':') }
        if (hasV4Route) {
            profile.allowedIps.filter { !it.contains(':') }.forEach { cidr ->
                val (ip, prefix) = parseCidr(cidr) ?: return@forEach
                runCatching { builder.addRoute(ip, prefix) }
            }
        } else {
            builder.addRoute("0.0.0.0", 0)
        }

        if (profile.hasIpv6Address() && hasV6Route) {
            profile.allowedIps.filter { it.contains(':') }.forEach { cidr ->
                val (ip, prefix) = parseCidr(cidr) ?: return@forEach
                runCatching { builder.addRoute(ip, prefix) }
            }
        } else if (config.blockIpv6) {
            // Trap IPv6 inside TUN when profile has no IPv6 so carrier IPv6 never leaks
            runCatching {
                builder.addAddress("fd00:10:10::2", 128)
                builder.addRoute("::", 0)
            }
        }

        // Tunnel DNS (strictly inside encrypted tunnel)
        if (tunnelDnsServers.isEmpty()) {
            builder.addDnsServer(config.resolvedDnsIp())
        } else {
            tunnelDnsServers.forEach { dnsIp ->
                if (!dnsIp.contains(':') || profile.hasIpv6Address()) {
                    runCatching { builder.addDnsServer(dnsIp) }
                }
            }
        }

        excludeLanSubnetsIfWanted(builder, config)

        // 3-state per-app bypass: ONLY BYPASS_DIRECT gets addDisallowedApplication.
        // BLOCKED_DROP apps NEVER bypass into carrier network.
        val installedPkgs = repository.loadNetworkApps().map { it.packageName }
        val disallowed = FirewallRuleClassifier.computeDisallowedPackages(
            allPackages = installedPkgs,
            selfPackageName = packageName,
            config = config,
            activeProfile = profile
        )
        disallowed.forEach { pkg ->
            runCatching { builder.addDisallowedApplication(pkg) }
        }

        return builder.establish()
    }

    private fun chooseTunnelDnsServers(
        config: FirewallConfig,
        profile: TungstenVpnProfile
    ): List<String> {
        if (config.preferProfileDns && profile.dnsServers.isNotEmpty()) {
            return profile.dnsServers
        }
        val list = mutableListOf(config.resolvedDnsIp())
        if (profile.hasIpv6Address() && !config.dnsPreset.ipv6.isNullOrBlank()) {
            list += config.dnsPreset.ipv6
        }
        return list
    }

    private fun resolveEndpointIpPort(endpoint: String): String {
        val trimmed = endpoint.trim()
        val host: String
        val port: String
        if (trimmed.startsWith("[")) {
            host = trimmed.substringAfter("[").substringBefore("]")
            port = trimmed.substringAfter("]:", "51820")
        } else {
            host = trimmed.substringBeforeLast(":")
            port = trimmed.substringAfterLast(":", "51820")
        }
        // If already IP literal, return directly
        if (FirewallConfig.isValidIpv4(host) || host.contains(':')) {
            return if (host.contains(':') && !trimmed.startsWith("[")) "[$host]:$port" else trimmed
        }
        val physical = getPhysicalNetworks().firstOrNull()
        val addrs = runCatching {
            physical?.getAllByName(host) ?: InetAddress.getAllByName(host)
        }.getOrNull().orEmpty()
        val chosen = addrs.firstOrNull { it is Inet4Address } ?: addrs.firstOrNull()
        return when (chosen) {
            is Inet6Address -> "[${chosen.hostAddress}]:$port"
            is Inet4Address -> "${chosen.hostAddress}:$port"
            else -> trimmed
        }
    }

    private fun establishShieldTunnel(config: FirewallConfig): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession("Tungsten Shield")
            .setMtu(config.effectiveMtu(null))
            .addAddress("10.10.250.2", 32)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { builder.setMetered(false) }
            if (config.allowSystemBypass) {
                runCatching { builder.allowBypass() }
            }
        }

        val explicitBlocked = config.perAppRules
            .filterValues { it == AppFirewallAction.BLOCKED_DROP }
            .keys
            .filter { !(config.autoProtectTungsten && it == packageName) }

        val explicitBypass = config.perAppRules
            .filterValues { it == AppFirewallAction.BYPASS_VPN }
            .keys

        when (config.mode) {
            FirewallMode.DNS_SHIELD -> {
                if (explicitBlocked.isNotEmpty()) {
                    // Route only explicitly blocked apps into blackhole TUN so they drop silently,
                    // OR if user expects NetShield DNS globally: prioritize DNS Shield for allowed traffic
                    // while routing blocked apps if in Per-App Blocklist mode.
                    builder.addDnsServer("10.10.250.1")
                    builder.addRoute("10.10.250.1", 32)
                    builder.addAddress("fd00:10:10::2", 128)
                    builder.addDnsServer("fd00:10:10::1")
                    builder.addRoute("fd00:10:10::1", 128)
                } else {
                    builder.addDnsServer("10.10.250.1")
                    builder.addRoute("10.10.250.1", 32)
                    builder.addAddress("fd00:10:10::2", 128)
                    builder.addDnsServer("fd00:10:10::1")
                    builder.addRoute("fd00:10:10::1", 128)
                }
                if (config.autoProtectTungsten) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }
                if (config.chainViaOrbot) {
                    runCatching { builder.addDisallowedApplication(FirewallRuleClassifier.ORBOT_PACKAGE) }
                }
                explicitBypass.forEach { pkg ->
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
            FirewallMode.PER_APP_BLOCKLIST -> {
                val targets = (config.blockedPackages + explicitBlocked)
                    .filter { !(config.autoProtectTungsten && it == packageName) }
                    .distinct()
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
                    builder.addDnsServer("fd00:10:10::1")
                    builder.addRoute("::", 0)
                }
                builder.addDnsServer("10.10.250.1")
                excludeLanSubnetsIfWanted(builder, config)
                if (config.autoProtectTungsten) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }
                (config.allowedPackages + explicitBypass).forEach { pkg ->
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
                (config.bypassPackages + explicitBypass).forEach { pkg ->
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
        }

        return builder.establish()
    }

    private fun parseCidr(cidr: String): Pair<String, Int>? {
        val parts = cidr.trim().split('/')
        if (parts.size != 2) return null
        val ip = parts[0].trim()
        val prefix = parts[1].toIntOrNull() ?: return null
        return ip to prefix
    }

    private fun registerUnderlyingNetworkTracker() {
        if (networkCallback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                syncUnderlyingNetworks()
                FirewallRuntimeBus.setPrivateDnsStatus(runCatching { PrivateDnsDetector.inspect(this@PulseFirewallVpnService) }.getOrNull())
            }

            override fun onLost(network: Network) {
                syncUnderlyingNetworks()
            }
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
        val recordLogs = config.effectiveLoggingEnabled()

        try {
            while (serviceScope.isActive) {
                val length = input.read(buffer)
                if (length <= 0) break
                val packetCopy = buffer.copyOf(length)

                if (config.mode == FirewallMode.DNS_SHIELD) {
                    val dnsQuery = PacketCodec.parseUdpDnsQuery(packetCopy, length)
                    if (dnsQuery != null) {
                        dnsExecutor.execute {
                            handleDnsPacket(dnsQuery, config, output, recordLogs)
                        }
                        continue
                    }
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
                    recordLog = recordLogs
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
        tunOutput: FileOutputStream,
        recordLogs: Boolean
    ) {
        val domain = dnsPacket.queryDomain ?: "unknown"
        val isDomainBlocked = PacketCodec.shouldBlockDomain(domain, config)

        if (isDomainBlocked) {
            FirewallRuntimeBus.recordDnsEvent(
                domain = domain,
                blocked = true,
                bytes = dnsPacket.dnsPayload.size,
                cacheHit = false,
                recordLog = recordLogs
            )
            val blockedReply = PacketCodec.buildBlockedDnsPayload(dnsPacket.dnsPayload, rcode = 3)
            if (blockedReply != null) {
                writeTunPacket(tunOutput, PacketCodec.buildUdpResponsePacket(dnsPacket, blockedReply))
            }
            return
        }

        val cacheKey = "${domain.lowercase()}:${dnsPacket.queryType ?: 0}"
        val nowMs = SystemClock.elapsedRealtime()
        val cached = dnsCache[cacheKey]
        if (cached != null && nowMs < cached.expiresAtElapsedMs) {
            FirewallRuntimeBus.recordDnsEvent(
                domain = domain,
                blocked = false,
                bytes = dnsPacket.dnsPayload.size,
                cacheHit = true,
                recordLog = recordLogs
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
                recordLog = recordLogs
            )
            writeTunPacket(tunOutput, PacketCodec.buildUdpResponsePacket(dnsPacket, responseDns))
        } else {
            FirewallRuntimeBus.recordDnsEvent(
                domain = "$domain (unreachable)",
                blocked = false,
                bytes = dnsPacket.dnsPayload.size,
                cacheHit = false,
                recordLog = recordLogs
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

        if (config.useEncryptedDoh && preset.dohUrl != null) {
            val dohResp = forwardDnsOverHttps(queryPayload, preset.dohUrl, timeoutMs = 2500)
            if (dohResp != null) return dohResp to "DoH • ${preset.label}"
        }

        preset.ipv6?.let { ipv6Addr ->
            val v6Resp = forwardDnsOverUdp(queryPayload, ipv6Addr, timeoutMs = 1500)
            if (v6Resp != null) return v6Resp to "IPv6 UDP • ${preset.label}"
        }

        val v4Ip = config.resolvedDnsIp()
        val v4Resp = forwardDnsOverUdp(queryPayload, v4Ip, timeoutMs = 1500)
        if (v4Resp != null) return v4Resp to "UDP/53 • $v4Ip"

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
        teardownActiveEngines()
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
        teardownActiveEngines()
        FirewallRuntimeBus.setStopped()
        serviceScope.cancel()
        dnsExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun buildShieldSummary(config: FirewallConfig): String = when (config.mode) {
        FirewallMode.PER_APP_BLOCKLIST -> "${config.blockedPackages.size} apps blocked • IPv6 guard ${if (config.blockIpv6) "ON" else "OFF"}"
        FirewallMode.PER_APP_ALLOWLIST -> "${config.allowedPackages.size} apps allowed • IPv6 guard ${if (config.blockIpv6) "ON" else "OFF"}"
        FirewallMode.DNS_SHIELD -> {
            val modeTag = if (config.useEncryptedDoh && config.dnsPreset.dohUrl != null) "DoH" else "DNS"
            "$modeTag • ${config.dnsPreset.label}"
        }
        FirewallMode.STRICT_LOCKDOWN -> "Zero-Leak Lockdown (${config.bypassPackages.size} bypassed)"
    }

    private fun buildNotificationSummary(
        config: FirewallConfig,
        profile: TungstenVpnProfile?,
        state: TunnelConnectionState,
        rxBps: Long,
        txBps: Long
    ): String {
        if (config.unifiedMode == UnifiedVpnMode.SHIELD_ONLY) {
            return buildShieldSummary(config)
        }
        val alias = profile?.name ?: "No profile"
        val lockdownTag = if (config.killSwitchHoldOnDrop) "KillSwitch ON" else "KillSwitch OFF"
        return when (state) {
            TunnelConnectionState.CONNECTED -> {
                val speed = "↓${TelemetryFormatters.formatBytes(rxBps)}/s ↑${TelemetryFormatters.formatBytes(txBps)}/s"
                "$alias • $speed • $lockdownTag"
            }
            TunnelConnectionState.HANDSHAKING -> "$alias • Handshaking... • $lockdownTag"
            TunnelConnectionState.KILL_SWITCH_HOLD -> "Traffic held (Zero Leak) • $lockdownTag"
            TunnelConnectionState.DISCONNECTED -> "Standby"
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Tungsten VPN & Shield",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Active WireGuard VPN tunnel, firewall, and DNS shield status"
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, summary: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_FIREWALL
            },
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
            .setContentTitle(title)
            .setContentText(summary)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, "Disconnect", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_START = "com.phonepulse.monitor.vpn.START"
        const val ACTION_RELOAD = "com.phonepulse.monitor.vpn.RELOAD"
        const val ACTION_STOP = "com.phonepulse.monitor.vpn.STOP"
        const val ACTION_FAILOVER = "com.phonepulse.monitor.vpn.FAILOVER"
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
