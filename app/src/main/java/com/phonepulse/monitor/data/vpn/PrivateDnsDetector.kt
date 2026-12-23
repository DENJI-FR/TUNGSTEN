package com.phonepulse.monitor.data.vpn

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings

/**
 * Detects Android system Private DNS (DoT port 853) configurations that clash with
 * Tungsten's encrypted VPN/DoH DNS and cause "Private DNS server cannot be accessed".
 */
object PrivateDnsDetector {

    fun inspect(context: Context): PrivateDnsStatus {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        @Suppress("DEPRECATION")
        val targetNetwork = runCatching {
            cm.allNetworks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } ?: cm.activeNetwork
        }.getOrNull()

        val linkProps = targetNetwork?.let { runCatching { cm.getLinkProperties(it) }.getOrNull() }
        val isActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && linkProps != null) {
            runCatching { linkProps.isPrivateDnsActive }.getOrDefault(false)
        } else {
            false
        }
        val linkServer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && linkProps != null) {
            runCatching { linkProps.privateDnsServerName }.getOrNull()
        } else {
            null
        }

        val globalMode = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_mode")
        }.getOrNull()
        val globalSpec = runCatching {
            Settings.Global.getString(context.contentResolver, "private_dns_specifier")
        }.getOrNull()

        return classify(
            isPrivateDnsActive = isActive,
            privateDnsServerName = linkServer,
            globalMode = globalMode,
            globalSpecifier = globalSpec
        )
    }

    /**
     * Pure classifier for unit tests and runtime checks.
     * Custom hostname DoT ("hostname") directly conflicts when VPN blocks port 853 or forces tunnel DNS.
     */
    fun classify(
        isPrivateDnsActive: Boolean,
        privateDnsServerName: String?,
        globalMode: String?,
        globalSpecifier: String?
    ): PrivateDnsStatus {
        val normalizedMode = globalMode?.trim()?.lowercase().orEmpty()
        val specifier = (privateDnsServerName?.takeIf { it.isNotBlank() } ?: globalSpecifier?.takeIf { it.isNotBlank() })

        val strictHostnameClash = normalizedMode == "hostname" ||
            (isPrivateDnsActive && !specifier.isNullOrBlank())

        if (strictHostnameClash) {
            val hostLabel = specifier ?: "custom DoT host"
            return PrivateDnsStatus(
                isConflict = true,
                mode = "hostname",
                serverName = hostLabel,
                explanation = "Android Private DNS is pinned to \"$hostLabel\" (DoT port 853). While Tungsten handles DNS inside the tunnel, custom Private DNS can cause \"Private DNS server cannot be accessed\" on 5G+/Wi-Fi. Set Private DNS to Off or Automatic."
            )
        }

        val resolvedMode = when {
            normalizedMode.isNotEmpty() -> normalizedMode
            isPrivateDnsActive -> "opportunistic"
            else -> "off"
        }

        return PrivateDnsStatus(
            isConflict = false,
            mode = resolvedMode,
            serverName = specifier,
            explanation = null
        )
    }
}
