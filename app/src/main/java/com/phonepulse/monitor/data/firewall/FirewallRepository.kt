package com.phonepulse.monitor.data.firewall

import android.Manifest
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

object FirewallRuntimeBus {
    private val logIdSeq = AtomicLong(1L)
    private val blockedPackets = AtomicLong(0L)
    private val blockedBytes = AtomicLong(0L)
    private val ipv6Dropped = AtomicLong(0L)
    private val dnsTotal = AtomicLong(0L)
    private val dnsBlocked = AtomicLong(0L)
    private val dnsCacheHits = AtomicLong(0L)

    private val logBuffer = ArrayDeque<FirewallLogEntry>(60)
    @Volatile
    private var lastTransport: String = "Idle"
    @Volatile
    private var lastEmitElapsedMs: Long = 0L

    private val _liveStatus = MutableStateFlow(FirewallLiveStatus())
    val liveStatus: StateFlow<FirewallLiveStatus> = _liveStatus.asStateFlow()

    fun setStarted(mode: FirewallMode, summary: String) {
        lastTransport = "Starting..."
        _liveStatus.update {
            it.copy(
                isRunning = true,
                activeMode = mode,
                activeFilterSummary = summary,
                activeTransportLabel = lastTransport,
                startedAtMillis = it.startedAtMillis ?: System.currentTimeMillis(),
                lastError = null
            )
        }
    }

    fun setTransportLabel(label: String) {
        if (lastTransport == label) return
        lastTransport = label
        publishIfThrottled(force = true)
    }

    fun setStopped(error: String? = null) {
        lastTransport = "Idle"
        _liveStatus.update {
            it.copy(
                isRunning = false,
                activeFilterSummary = if (error != null) "Error" else "Inactive",
                activeTransportLabel = "Idle",
                startedAtMillis = null,
                lastError = error
            )
        }
    }

    fun recordBlockedPacket(
        protocol: String,
        destination: String,
        bytes: Int,
        isIpv6: Boolean,
        recordLog: Boolean
    ) {
        blockedPackets.incrementAndGet()
        blockedBytes.addAndGet(bytes.coerceAtLeast(0).toLong())
        if (isIpv6) ipv6Dropped.incrementAndGet()

        if (recordLog) {
            appendLog(
                FirewallLogEntry(
                    id = logIdSeq.getAndIncrement(),
                    timestampMillis = System.currentTimeMillis(),
                    protocol = protocol,
                    destination = destination,
                    action = if (isIpv6) TrafficAction.BLOCKED_IPV6 else TrafficAction.BLOCKED,
                    bytes = bytes
                )
            )
        }
        publishIfThrottled(force = false)
    }

    fun recordDnsEvent(
        domain: String,
        blocked: Boolean,
        bytes: Int,
        cacheHit: Boolean,
        recordLog: Boolean
    ) {
        dnsTotal.incrementAndGet()
        if (blocked) {
            dnsBlocked.incrementAndGet()
            blockedPackets.incrementAndGet()
            blockedBytes.addAndGet(bytes.coerceAtLeast(0).toLong())
        }
        if (cacheHit) {
            dnsCacheHits.incrementAndGet()
        }

        if (recordLog) {
            appendLog(
                FirewallLogEntry(
                    id = logIdSeq.getAndIncrement(),
                    timestampMillis = System.currentTimeMillis(),
                    protocol = if (cacheHit) "DNS⚡" else "DNS",
                    destination = domain,
                    action = if (blocked) TrafficAction.FILTERED_DNS else TrafficAction.ALLOWED_DNS,
                    bytes = bytes
                )
            )
        }
        publishIfThrottled(force = false)
    }

    private fun appendLog(entry: FirewallLogEntry) {
        synchronized(logBuffer) {
            if (logBuffer.size >= 50) {
                logBuffer.removeLast()
            }
            logBuffer.addFirst(entry)
        }
    }

    private fun publishIfThrottled(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastEmitElapsedMs < 280L) return
        lastEmitElapsedMs = now

        val logsSnapshot = synchronized(logBuffer) { logBuffer.toList() }
        _liveStatus.update {
            it.copy(
                activeTransportLabel = lastTransport,
                blockedPacketCount = blockedPackets.get(),
                blockedBytes = blockedBytes.get(),
                ipv6PacketsDropped = ipv6Dropped.get(),
                dnsQueriesTotal = dnsTotal.get(),
                dnsQueriesBlocked = dnsBlocked.get(),
                dnsCacheHits = dnsCacheHits.get(),
                recentLogs = logsSnapshot
            )
        }
    }

    fun clearLogsAndCounters() {
        blockedPackets.set(0L)
        blockedBytes.set(0L)
        ipv6Dropped.set(0L)
        dnsTotal.set(0L)
        dnsBlocked.set(0L)
        dnsCacheHits.set(0L)
        synchronized(logBuffer) { logBuffer.clear() }
        _liveStatus.update {
            it.copy(
                blockedPacketCount = 0L,
                blockedBytes = 0L,
                ipv6PacketsDropped = 0L,
                dnsQueriesTotal = 0L,
                dnsQueriesBlocked = 0L,
                dnsCacheHits = 0L,
                recentLogs = emptyList()
            )
        }
    }
}

class FirewallRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val packageManager = appContext.packageManager

    fun loadConfig(): FirewallConfig {
        val modeName = prefs.getString(KEY_MODE, FirewallMode.DNS_SHIELD.name)
        val mode = runCatching { FirewallMode.valueOf(modeName ?: "") }
            .getOrDefault(FirewallMode.DNS_SHIELD)

        val dnsName = prefs.getString(KEY_DNS_PRESET, DnsProviderPreset.ADGUARD_DNS.name)
        val dnsPreset = runCatching { DnsProviderPreset.valueOf(dnsName ?: "") }
            .getOrDefault(DnsProviderPreset.ADGUARD_DNS)

        return FirewallConfig(
            mode = mode,
            blockedPackages = prefs.getStringSet(KEY_BLOCKED_PKGS, emptySet())?.toSet() ?: emptySet(),
            allowedPackages = prefs.getStringSet(KEY_ALLOWED_PKGS, emptySet())?.toSet() ?: emptySet(),
            bypassPackages = prefs.getStringSet(KEY_BYPASS_PKGS, emptySet())?.toSet() ?: emptySet(),
            dnsPreset = dnsPreset,
            customDnsIp = prefs.getString(KEY_CUSTOM_DNS, "1.1.1.1") ?: "1.1.1.1",
            useEncryptedDoh = prefs.getBoolean(KEY_USE_DOH, true),
            autoFailoverDns = prefs.getBoolean(KEY_AUTO_FAILOVER, true),
            blockAdsAndTrackers = prefs.getBoolean(KEY_BLOCK_ADS, true),
            blockTelemetryDomains = prefs.getBoolean(KEY_BLOCK_TELEMETRY, true),
            blockDohBypass = prefs.getBoolean(KEY_BLOCK_DOH, true),
            customBlockedDomains = prefs.getStringSet(KEY_CUSTOM_DOMAINS, emptySet())?.toSet() ?: emptySet(),
            blockIpv6 = prefs.getBoolean(KEY_BLOCK_IPV6, true),
            autoProtectTungsten = prefs.getBoolean(KEY_PROTECT_SELF, true),
            allowLanTraffic = prefs.getBoolean(KEY_ALLOW_LAN, false),
            allowSystemBypass = prefs.getBoolean(KEY_ALLOW_BYPASS, false),
            logBlockedTraffic = prefs.getBoolean(KEY_LOG_TRAFFIC, true)
        )
    }

    fun saveConfig(config: FirewallConfig) {
        prefs.edit()
            .putString(KEY_MODE, config.mode.name)
            .putStringSet(KEY_BLOCKED_PKGS, config.blockedPackages)
            .putStringSet(KEY_ALLOWED_PKGS, config.allowedPackages)
            .putStringSet(KEY_BYPASS_PKGS, config.bypassPackages)
            .putString(KEY_DNS_PRESET, config.dnsPreset.name)
            .putString(KEY_CUSTOM_DNS, config.customDnsIp)
            .putBoolean(KEY_USE_DOH, config.useEncryptedDoh)
            .putBoolean(KEY_AUTO_FAILOVER, config.autoFailoverDns)
            .putBoolean(KEY_BLOCK_ADS, config.blockAdsAndTrackers)
            .putBoolean(KEY_BLOCK_TELEMETRY, config.blockTelemetryDomains)
            .putBoolean(KEY_BLOCK_DOH, config.blockDohBypass)
            .putStringSet(KEY_CUSTOM_DOMAINS, config.customBlockedDomains)
            .putBoolean(KEY_BLOCK_IPV6, config.blockIpv6)
            .putBoolean(KEY_PROTECT_SELF, config.autoProtectTungsten)
            .putBoolean(KEY_ALLOW_LAN, config.allowLanTraffic)
            .putBoolean(KEY_ALLOW_BYPASS, config.allowSystemBypass)
            .putBoolean(KEY_LOG_TRAFFIC, config.logBlockedTraffic)
            .apply()
    }

    @Suppress("DEPRECATION")
    fun loadNetworkApps(): List<FirewallAppEntry> {
        return runCatching {
            val flags = PackageManager.GET_PERMISSIONS
            val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                packageManager.getInstalledPackages(flags)
            }
            val selfPkg = appContext.packageName
            packages.mapNotNull { pkgInfo ->
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                if (pkgInfo.packageName == selfPkg) return@mapNotNull null
                val perms = pkgInfo.requestedPermissions ?: emptyArray()
                if (!perms.contains(Manifest.permission.INTERNET)) return@mapNotNull null
                val label = runCatching {
                    appInfo.loadLabel(packageManager).toString()
                }.getOrDefault(pkgInfo.packageName)
                val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                FirewallAppEntry(
                    packageName = pkgInfo.packageName,
                    appName = label,
                    isSystemApp = isSys
                )
            }.sortedWith(compareBy<FirewallAppEntry> { it.isSystemApp }.thenBy { it.appName.lowercase() })
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PREFS_NAME = "tungsten_firewall"
        private const val KEY_MODE = "mode"
        private const val KEY_BLOCKED_PKGS = "blocked_pkgs"
        private const val KEY_ALLOWED_PKGS = "allowed_pkgs"
        private const val KEY_BYPASS_PKGS = "bypass_pkgs"
        private const val KEY_DNS_PRESET = "dns_preset"
        private const val KEY_CUSTOM_DNS = "custom_dns"
        private const val KEY_USE_DOH = "use_doh"
        private const val KEY_AUTO_FAILOVER = "auto_failover"
        private const val KEY_BLOCK_ADS = "block_ads"
        private const val KEY_BLOCK_TELEMETRY = "block_telemetry"
        private const val KEY_BLOCK_DOH = "block_doh"
        private const val KEY_CUSTOM_DOMAINS = "custom_domains"
        private const val KEY_BLOCK_IPV6 = "block_ipv6"
        private const val KEY_PROTECT_SELF = "protect_self"
        private const val KEY_ALLOW_LAN = "allow_lan"
        private const val KEY_ALLOW_BYPASS = "allow_bypass"
        private const val KEY_LOG_TRAFFIC = "log_traffic"
    }
}
