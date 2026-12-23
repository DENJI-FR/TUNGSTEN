package com.phonepulse.monitor.data.firewall

enum class FirewallMode(
    val title: String,
    val subtitle: String
) {
    PER_APP_BLOCKLIST(
        title = "Per-App Blocklist",
        subtitle = "Drop all IPv4/IPv6 traffic only for selected apps; allowed apps run at full native speed"
    ),
    PER_APP_ALLOWLIST(
        title = "Per-App Allowlist",
        subtitle = "Block every internet app except the ones you explicitly trust"
    ),
    DNS_SHIELD(
        title = "NetShield Encrypted DNS",
        subtitle = "Filter ads & trackers via Encrypted DoH (with IPv4/IPv6 failover) without breaking 5G+"
    ),
    STRICT_LOCKDOWN(
        title = "Kill-Switch Lockdown",
        subtitle = "Zero-leak blackhole: cut all IPv4/IPv6 traffic on device (except bypassed apps)"
    )
}

enum class DnsProviderPreset(
    val label: String,
    val region: String,
    val ip: String,
    val ipv6: String?,
    val dohUrl: String?,
    val description: String
) {
    ADGUARD_DNS(
        label = "AdGuard DNS",
        region = "Cyprus / Global",
        ip = "94.140.14.14",
        ipv6 = "2a10:50c0::ad1:ff",
        dohUrl = "https://94.140.14.14/dns-query",
        description = "Blocks ads, trackers & analytics over DoH + UDP"
    ),
    CLOUDFLARE_MALWARE(
        label = "Cloudflare Security",
        region = "Global Anycast",
        ip = "1.1.1.2",
        ipv6 = "2606:4700:4700::1112",
        dohUrl = "https://1.1.1.2/dns-query",
        description = "Blocks malware & phishing over encrypted DoH"
    ),
    CLOUDFLARE_FAST(
        label = "Cloudflare 1.1.1.1",
        region = "Global Anycast",
        ip = "1.1.1.1",
        ipv6 = "2606:4700:4700::1111",
        dohUrl = "https://1.1.1.1/dns-query",
        description = "Ultra-fast encrypted DoH resolver"
    ),
    DNSSB_DE(
        label = "DNS.SB",
        region = "Frankfurt, Germany",
        ip = "185.222.222.222",
        ipv6 = "2a09::",
        dohUrl = "https://185.222.222.222/dns-query",
        description = "German privacy-first resolver (DoH + IPv6)"
    ),
    QUAD9_CH(
        label = "Quad9",
        region = "Zurich, Switzerland",
        ip = "9.9.9.9",
        ipv6 = "2620:fe::fe",
        dohUrl = null, // Quad9 requires HTTP/2; UDP/53 + IPv6 UDP/53 work reliably
        description = "Swiss privacy & threat-intelligence DNS"
    ),
    MULLVAD_SE(
        label = "Mullvad Adblock",
        region = "Gothenburg, Sweden",
        ip = "194.242.2.3",
        ipv6 = "2a07:e340::3",
        dohUrl = "https://adblock.dns.mullvad.net/dns-query",
        description = "Swedish no-logs adblocker (uses DoH; fails over if ISP blocks)"
    ),
    GOOGLE(
        label = "Google Public DNS",
        region = "United States / Global",
        ip = "8.8.8.8",
        ipv6 = "2001:4860:4860::8888",
        dohUrl = "https://8.8.8.8/dns-query",
        description = "Standard encrypted DoH + UDP resolver"
    ),
    CUSTOM(
        label = "Custom DNS IP",
        region = "Custom",
        ip = "",
        ipv6 = null,
        dohUrl = null,
        description = "Enter any custom IPv4 DNS server address"
    )
}

data class FirewallConfig(
    val mode: FirewallMode = FirewallMode.DNS_SHIELD,
    val blockedPackages: Set<String> = emptySet(),
    val allowedPackages: Set<String> = emptySet(),
    val bypassPackages: Set<String> = emptySet(),
    val dnsPreset: DnsProviderPreset = DnsProviderPreset.ADGUARD_DNS,
    val customDnsIp: String = "1.1.1.1",
    val useEncryptedDoh: Boolean = true,
    val autoFailoverDns: Boolean = true,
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
    val activeTransportLabel: String = "Idle",
    val blockedPacketCount: Long = 0L,
    val blockedBytes: Long = 0L,
    val ipv6PacketsDropped: Long = 0L,
    val dnsQueriesTotal: Long = 0L,
    val dnsQueriesBlocked: Long = 0L,
    val dnsCacheHits: Long = 0L,
    val startedAtMillis: Long? = null,
    val recentLogs: List<FirewallLogEntry> = emptyList(),
    val lastError: String? = null
)
