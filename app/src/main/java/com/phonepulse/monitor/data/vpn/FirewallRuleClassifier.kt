package com.phonepulse.monitor.data.vpn

import com.phonepulse.monitor.data.firewall.FirewallConfig
import com.phonepulse.monitor.data.firewall.FirewallMode

enum class AppRoutingDecision {
    TUNNEL_AND_SHIELD,
    BLOCK_IN_TUN_DROP,
    BYPASS_DIRECT
}

/**
 * Pure 3-state per-app routing classifier.
 *
 * CRITICAL anti-leak invariant:
 * Blocked apps are NEVER assigned to `BYPASS_DIRECT` (`addDisallowedApplication`),
 * because doing so would let them leak unencrypted straight out over carrier 5G+/Wi-Fi.
 */
object FirewallRuleClassifier {

    const val ORBOT_PACKAGE = "org.torproject.android"

    fun classifyApp(
        packageName: String,
        selfPackageName: String,
        config: FirewallConfig,
        activeProfile: TungstenVpnProfile? = null
    ): AppRoutingDecision {
        // Never allow Tungsten's own outbound tunnel / DoH / speedtest sockets to get trapped in TUN loop
        if (config.autoProtectTungsten && packageName == selfPackageName) {
            return AppRoutingDecision.BYPASS_DIRECT
        }

        // Exempt Orbot Tor daemon if user opted into Orbot upstream chaining
        if (packageName == ORBOT_PACKAGE &&
            (config.chainViaOrbot || activeProfile?.chainViaOrbot == true)
        ) {
            return AppRoutingDecision.BYPASS_DIRECT
        }

        // Unified per-app 3-state map takes precedence when explicitly assigned
        config.perAppRules[packageName]?.let { explicit ->
            return when (explicit) {
                AppFirewallAction.BYPASS_VPN -> AppRoutingDecision.BYPASS_DIRECT
                AppFirewallAction.BLOCKED_DROP -> AppRoutingDecision.BLOCK_IN_TUN_DROP
                AppFirewallAction.TUNNEL_SHIELD -> AppRoutingDecision.TUNNEL_AND_SHIELD
            }
        }

        // Legacy mode compatibility for Shield-Only presets
        if (config.unifiedMode == UnifiedVpnMode.SHIELD_ONLY) {
            return when (config.mode) {
                FirewallMode.PER_APP_BLOCKLIST ->
                    if (config.blockedPackages.contains(packageName)) {
                        AppRoutingDecision.BLOCK_IN_TUN_DROP
                    } else {
                        AppRoutingDecision.TUNNEL_AND_SHIELD
                    }
                FirewallMode.PER_APP_ALLOWLIST ->
                    if (config.allowedPackages.contains(packageName)) {
                        AppRoutingDecision.BYPASS_DIRECT
                    } else {
                        AppRoutingDecision.BLOCK_IN_TUN_DROP
                    }
                FirewallMode.STRICT_LOCKDOWN ->
                    if (config.bypassPackages.contains(packageName)) {
                        AppRoutingDecision.BYPASS_DIRECT
                    } else {
                        AppRoutingDecision.BLOCK_IN_TUN_DROP
                    }
                FirewallMode.DNS_SHIELD -> AppRoutingDecision.TUNNEL_AND_SHIELD
            }
        }

        // Full VPN + Shield / High Anonymity default: route through tunnel unless in bypassPackages
        return if (config.bypassPackages.contains(packageName)) {
            AppRoutingDecision.BYPASS_DIRECT
        } else {
            AppRoutingDecision.TUNNEL_AND_SHIELD
        }
    }

    /**
     * Returns packages that must bypass the VPN TUN via VpnService.Builder.addDisallowedApplication.
     * Blocked packages are strictly excluded from this list so they are trapped inside TUN.
     */
    fun computeDisallowedPackages(
        allPackages: Collection<String>,
        selfPackageName: String,
        config: FirewallConfig,
        activeProfile: TungstenVpnProfile? = null
    ): Set<String> {
        val result = linkedSetOf<String>()
        if (config.autoProtectTungsten) {
            result += selfPackageName
        }
        if (config.chainViaOrbot || activeProfile?.chainViaOrbot == true) {
            result += ORBOT_PACKAGE
        }
        allPackages.forEach { pkg ->
            if (classifyApp(pkg, selfPackageName, config, activeProfile) == AppRoutingDecision.BYPASS_DIRECT) {
                result += pkg
            }
        }
        return result
    }
}
