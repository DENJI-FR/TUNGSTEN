package com.phonepulse.monitor.data.firewall

enum class FirewallMode(
    val title: String,
    val subtitle: String
) {
    PER_APP_BLOCKLIST(
        title = "Per-App Blocklist",
        subtitle = "Drop all IPv4/IPv6 traffic only for blocked apps; allowed apps bypass cleanly"
    ),
    PER_APP_ALLOWLIST(
        title = "Per-App Allowlist",
        subtitle = "Block all internet apps except the ones you explicitly allow"
    ),
    DNS_SHIELD(
        title = "NetShield DNS + IPv6 Guard",
        subtitle = "Filter ads, trackers, DoH bypasses & IPv6 leaks while keeping IPv4 web traffic fast"
    ),
    STRICT_LOCKDOWN(
        title = "Kill-Switch Lockdown",
        subtitle = "Zero-leak blackhole: drop all IPv4/IPv6 traffic on device (except bypassed apps)"
    )
}

enum class DnsProviderPreset(
    val label: String,
    val ip: String,
    val description: String
) {
    ADGUARD_DNS("AdGuard DNS", "94.140.14.14", "Blocks ads, trackers & analytics"),
    CLOUDFLARE_MALWARE("Cloudflare Security", "1.1.1.2", "Blocks malware & phishing"),
    CLOUDFLARE_FAMILY("Cloudflare Family", "1.1.1.3", "Blocks malware & adult content"),
    CLOUDFLARE_FAST("Cloudflare 1.1.1.1", "1.1.1.1", "Fast privacy-focused DNS"),
    QUAD9("Quad9 Security", "9.9.9.9", "Threat-intelligence DNS filtering"),
    GOOGLE("Google Public DNS", "8.8.8.8", "Standard public resolver"),
    CUSTOM("Custom DNS IP", "", "Use your own IPv4 DNS server")
}

data class FirewallConfig(
    val mode: FirewallMode = FirewallMode.DNS_SHIELD,
    val blockedPackages: Set<String> = emptySet(),
    val allowedPackages: Set<String> = emptySet(),
    val bypassPackages: Set<String> = emptySet(),
    val dnsPreset: DnsProviderPreset = DnsProviderPreset.ADGUARD_DNS,
    val customDnsIp: String = "1.1.1.1",
    val blockAdsAndTrackers: Boolean = true,
    val blockTelemetryDomains: Boolean = true,
    val blockDohBypass: Boolean = true,
    val customBlockedDomains: Set<String> = emptySet(),
    val blockIpv6: Boolean = true,
    val autoProtectTungsten: Boolean = true,
    val allowLanTraffic: Boolean = false,
    val allowSystemBypass: Boolean = false,
    val logBlockedTraffic: Boolean = true
) {
    fun resolvedDnsIp(): String {
        val raw = if (dnsPreset == DnsProviderPreset.CUSTOM) customDnsIp.trim() else dnsPreset.ip
        return raw.takeIf { isValidIpv4(it) } ?: "1.1.1.1"
    }

    companion object {
        private val IPV4_REGEX = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
        fun isValidIpv4(ip: String): Boolean = IPV4_REGEX.matches(ip.trim())
    }
}

data class FirewallAppEntry(
    val packageName: String,
    val appName: String,
    val isSystemApp: Boolean
)

enum class TrafficAction(val label: String) {
    BLOCKED("BLOCKED"),
    BLOCKED_IPV6("IPv6 DROP"),
    FILTERED_DNS("DNS BLOCKED"),
    ALLOWED_DNS("DNS ALLOWED")
}

data class FirewallLogEntry(
    val id: Long,
    val timestampMillis: Long,
    val protocol: String,
    val destination: String,
    val action: TrafficAction,
    val bytes: Int
)

data class FirewallLiveStatus(
    val isRunning: Boolean = false,
    val activeMode: FirewallMode = FirewallMode.DNS_SHIELD,
    val activeFilterSummary: String = "Inactive",
    val blockedPacketCount: Long = 0L,
    val blockedBytes: Long = 0L,
    val ipv6PacketsDropped: Long = 0L,
    val dnsQueriesTotal: Long = 0L,
    val dnsQueriesBlocked: Long = 0L,
    val startedAtMillis: Long? = null,
    val recentLogs: List<FirewallLogEntry> = emptyList(),
    val lastError: String? = null
)
