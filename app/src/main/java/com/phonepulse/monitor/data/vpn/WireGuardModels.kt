package com.phonepulse.monitor.data.vpn

enum class UnifiedVpnMode(
    val title: String,
    val shortTitle: String,
    val subtitle: String
) {
    SHIELD_ONLY(
        title = "Shield Only",
        shortTitle = "Shield Only",
        subtitle = "Local encrypted DoH, NetShield ad/tracker blocking, and per-app firewall"
    ),
    FULL_VPN_SHIELD(
        title = "Full VPN + Shield",
        shortTitle = "Full VPN + Shield",
        subtitle = "Encrypted WireGuard remote tunnel + NetShield DNS + kill switch"
    ),
    HIGH_ANONYMITY(
        title = "High Anonymity",
        shortTitle = "High Anonymity",
        subtitle = "Strict no-logs WireGuard + MTU/keepalive randomization & Orbot/obfuscation hooks"
    )
}

enum class TunnelConnectionState(val label: String) {
    DISCONNECTED("Disconnected"),
    HANDSHAKING("Handshaking"),
    CONNECTED("Connected"),
    KILL_SWITCH_HOLD("Kill Switch Hold")
}

enum class AppFirewallAction(val label: String) {
    TUNNEL_SHIELD("Tunnel + Shield"),
    BLOCKED_DROP("Blocked (Drop)"),
    BYPASS_VPN("Bypass VPN")
}

enum class MtuPreset(val label: String, val mtuValue: Int?) {
    AUTO_5G_SAFE("1280 (Jio 5G+ / 464XLAT Safe)", 1280),
    STANDARD_WG("1420 (WireGuard Standard)", 1420),
    PROFILE_DEFAULT("Profile Default", null)
}

data class TungstenVpnProfile(
    val id: String,
    val name: String,
    val privateKey: String,
    val addresses: List<String>,
    val dnsServers: List<String> = emptyList(),
    val mtu: Int? = null,
    val peerPublicKey: String,
    val presharedKey: String? = null,
    val endpoint: String,
    val failoverEndpoint: String? = null,
    val usingFailover: Boolean = false,
    val allowedIps: List<String> = listOf("0.0.0.0/0", "::/0"),
    val persistentKeepalive: Int? = 25,
    // Optional AmneziaWG / obfuscation metadata
    val amneziaJc: Int? = null,
    val amneziaJmin: Int? = null,
    val amneziaJmax: Int? = null,
    val amneziaS1: Int? = null,
    val amneziaS2: Int? = null,
    val amneziaH1: Long? = null,
    val amneziaH2: Long? = null,
    val amneziaH3: Long? = null,
    val amneziaH4: Long? = null,
    // Optional SOCKS5 / Orbot upstream chaining config
    val socks5Host: String? = null,
    val socks5Port: Int? = null,
    val chainViaOrbot: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    fun activeEndpoint(): String =
        if (usingFailover && !failoverEndpoint.isNullOrBlank()) failoverEndpoint else endpoint

    fun hasIpv6Address(): Boolean = addresses.any { it.contains(':') }

    fun hasIpv6Route(): Boolean = allowedIps.any { it.contains(':') }

    fun hasAmneziaParams(): Boolean =
        listOf(amneziaJc, amneziaJmin, amneziaJmax, amneziaS1, amneziaS2).any { it != null } ||
            listOf(amneziaH1, amneziaH2, amneziaH3, amneziaH4).any { it != null }

    fun endpointHostOnly(): String {
        val ep = activeEndpoint().trim()
        return if (ep.startsWith("[")) {
            ep.substringAfter("[").substringBefore("]")
        } else {
            ep.substringBeforeLast(":")
        }
    }

    fun endpointPortOnly(): Int {
        val ep = activeEndpoint().trim()
        return ep.substringAfterLast(":").toIntOrNull() ?: 51820
    }
}

data class VerifiedExitInfo(
    val publicIp: String,
    val countryCode: String,
    val colo: String,
    val checkedAtMillis: Long
)

data class PrivateDnsStatus(
    val isConflict: Boolean,
    val mode: String,
    val serverName: String? = null,
    val explanation: String? = null
)
