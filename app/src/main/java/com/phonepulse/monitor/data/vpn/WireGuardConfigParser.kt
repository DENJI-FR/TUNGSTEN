package com.phonepulse.monitor.data.vpn

import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.UUID
import java.util.zip.ZipInputStream

sealed class ConfigParseResult {
    data class Success(val profile: TungstenVpnProfile) : ConfigParseResult()
    data class Error(val message: String) : ConfigParseResult()
}

/**
 * Pure Kotlin WireGuard `.conf` parser & validator supporting standard [Interface]/[Peer] keys,
 * IPv4/IPv6 dual-stack CIDRs, bracketed IPv6 endpoints, and optional AmneziaWG metadata.
 */
object WireGuardConfigParser {

    fun parse(
        rawConfig: String,
        aliasOverride: String? = null,
        existingId: String? = null
    ): ConfigParseResult {
        if (rawConfig.isBlank()) {
            return ConfigParseResult.Error("Configuration text is empty.")
        }

        var section = ""
        val interfaceMap = linkedMapOf<String, String>()
        val peerMap = linkedMapOf<String, String>()
        var peerCount = 0

        rawConfig.lineSequence().forEach { rawLine ->
            val line = stripComment(rawLine).trim()
            if (line.isEmpty()) return@forEach

            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase()
                if (section == "peer") {
                    peerCount += 1
                }
                return@forEach
            }

            val eqIdx = line.indexOf('=')
            if (eqIdx <= 0) return@forEach
            val key = line.substring(0, eqIdx).trim().lowercase()
            val value = line.substring(eqIdx + 1).trim()
            when (section) {
                "interface" -> interfaceMap[key] = value
                "peer" -> if (peerCount == 1) peerMap[key] = value
            }
        }

        val privateKey = interfaceMap["privatekey"].orEmpty()
        if (!isValidWireGuardKey(privateKey)) {
            return ConfigParseResult.Error("Invalid or missing [Interface] PrivateKey (must be 32-byte Base64).")
        }

        val addresses = splitCsv(interfaceMap["address"])
        if (addresses.isEmpty() || addresses.any { !isValidCidr(it) }) {
            return ConfigParseResult.Error("Invalid or missing [Interface] Address (expected CIDR e.g. 10.2.0.2/32).")
        }

        val dnsServers = splitCsv(interfaceMap["dns"]).filter { isValidIp(it) }
        val mtu = interfaceMap["mtu"]?.toIntOrNull()?.takeIf { it in 576..65535 }

        val publicKey = peerMap["publickey"].orEmpty()
        if (!isValidWireGuardKey(publicKey)) {
            return ConfigParseResult.Error("Invalid or missing [Peer] PublicKey (must be 32-byte Base64).")
        }

        val psk = peerMap["presharedkey"]?.takeIf { it.isNotBlank() }
        if (psk != null && !isValidWireGuardKey(psk)) {
            return ConfigParseResult.Error("Invalid [Peer] PresharedKey (must be 32-byte Base64).")
        }

        val endpoint = peerMap["endpoint"].orEmpty()
        if (!isValidEndpoint(endpoint)) {
            return ConfigParseResult.Error("Invalid or missing [Peer] Endpoint (expected host:port or [ipv6]:port).")
        }

        val allowedIps = splitCsv(peerMap["allowedips"]).ifEmpty { listOf("0.0.0.0/0", "::/0") }
        if (allowedIps.any { !isValidCidr(it) }) {
            return ConfigParseResult.Error("Invalid [Peer] AllowedIPs CIDR entry.")
        }

        val keepalive = peerMap["persistentkeepalive"]?.toIntOrNull()?.takeIf { it in 0..65535 }

        val derivedName = aliasOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: endpoint.substringBeforeLast(":").removePrefix("[").removeSuffix("]")

        val profile = TungstenVpnProfile(
            id = existingId ?: UUID.randomUUID().toString(),
            name = derivedName,
            privateKey = privateKey,
            addresses = addresses,
            dnsServers = dnsServers,
            mtu = mtu,
            peerPublicKey = publicKey,
            presharedKey = psk,
            endpoint = endpoint,
            allowedIps = allowedIps,
            persistentKeepalive = keepalive ?: 25,
            amneziaJc = interfaceMap["jc"]?.toIntOrNull(),
            amneziaJmin = interfaceMap["jmin"]?.toIntOrNull(),
            amneziaJmax = interfaceMap["jmax"]?.toIntOrNull(),
            amneziaS1 = interfaceMap["s1"]?.toIntOrNull(),
            amneziaS2 = interfaceMap["s2"]?.toIntOrNull(),
            amneziaH1 = interfaceMap["h1"]?.toLongOrNull(),
            amneziaH2 = interfaceMap["h2"]?.toLongOrNull(),
            amneziaH3 = interfaceMap["h3"]?.toLongOrNull(),
            amneziaH4 = interfaceMap["h4"]?.toLongOrNull()
        )
        return ConfigParseResult.Success(profile)
    }

    fun extractConfsFromZip(zipBytes: ByteArray): List<Pair<String, ConfigParseResult>> {
        val results = mutableListOf<Pair<String, ConfigParseResult>>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.endsWith(".conf", ignoreCase = true)) {
                    val content = zis.readBytes().toString(Charsets.UTF_8)
                    val baseName = entry.name.substringAfterLast('/').removeSuffix(".conf")
                    results += baseName to parse(content, aliasOverride = baseName)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return results
    }

    /**
     * Converts [profile] to WireGuard UAPI userspace configuration lines (`wgTurnOn` format).
     * Never logged.
     */
    fun toWgUserspaceUapi(
        profile: TungstenVpnProfile,
        resolvedEndpointIpPort: String? = null,
        effectiveKeepaliveSec: Int? = null,
        ipv4OnlyAllowedIps: Boolean = false
    ): String = buildString {
        append("private_key=").append(base64KeyToHex(profile.privateKey)).append('\n')
        append("replace_peers=true\n")
        append("public_key=").append(base64KeyToHex(profile.peerPublicKey)).append('\n')
        if (!profile.presharedKey.isNullOrBlank()) {
            append("preshared_key=").append(base64KeyToHex(profile.presharedKey)).append('\n')
        }
        append("endpoint=").append(resolvedEndpointIpPort ?: profile.activeEndpoint()).append('\n')
        val keepalive = effectiveKeepaliveSec ?: profile.persistentKeepalive ?: 25
        if (keepalive > 0) {
            append("persistent_keepalive_interval=").append(keepalive).append('\n')
        }
        val cidrs = if (ipv4OnlyAllowedIps) {
            profile.allowedIps.filter { !it.contains(':') }.ifEmpty { listOf("0.0.0.0/0") }
        } else {
            profile.allowedIps
        }
        cidrs.forEach { cidr ->
            append("allowed_ip=").append(cidr).append('\n')
        }
    }

    fun base64KeyToHex(base64Key: String): String {
        val bytes = Base64.getDecoder().decode(base64Key.trim())
        require(bytes.size == 32) { "WireGuard key must decode to 32 bytes" }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun isValidWireGuardKey(key: String): Boolean {
        val trimmed = key.trim()
        if (trimmed.length != 44 || !trimmed.endsWith("=")) return false
        return runCatching {
            val decoded = Base64.getDecoder().decode(trimmed)
            decoded.size == 32
        }.getOrDefault(false)
    }

    fun isValidEndpoint(endpoint: String): Boolean {
        val trimmed = endpoint.trim()
        if (trimmed.isEmpty()) return false
        val host: String
        val portStr: String
        if (trimmed.startsWith("[")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx <= 1) return false
            host = trimmed.substring(1, closeIdx)
            if (closeIdx + 1 >= trimmed.length || trimmed[closeIdx + 1] != ':') return false
            portStr = trimmed.substring(closeIdx + 2)
            if (!host.contains(':')) return false
        } else {
            val colonIdx = trimmed.lastIndexOf(':')
            if (colonIdx <= 0 || colonIdx == trimmed.lastIndex) return false
            host = trimmed.substring(0, colonIdx)
            if (host.contains(':')) return false
            portStr = trimmed.substring(colonIdx + 1)
        }
        val port = portStr.toIntOrNull() ?: return false
        if (port !in 1..65535) return false
        return host.isNotBlank() && !host.any { it.isWhitespace() }
    }

    fun isValidCidr(cidr: String): Boolean {
        val parts = cidr.trim().split('/')
        if (parts.size != 2) return false
        val ip = parts[0]
        val prefix = parts[1].toIntOrNull() ?: return false
        return if (ip.contains(':')) {
            prefix in 0..128 && isLikelyIpv6(ip)
        } else {
            prefix in 0..32 && isValidIpv4(ip)
        }
    }

    fun isValidIp(ip: String): Boolean {
        val trimmed = ip.trim()
        return isValidIpv4(trimmed) || isLikelyIpv6(trimmed)
    }

    private fun isValidIpv4(ip: String): Boolean = IPV4_REGEX.matches(ip)

    private fun isLikelyIpv6(ip: String): Boolean {
        if (!ip.contains(':')) return false
        if (ip.any { !it.isDigit() && it !in 'a'..'f' && it !in 'A'..'F' && it != ':' && it != '.' }) {
            return false
        }
        val doubleColons = Regex("::").findAll(ip).count()
        if (doubleColons > 1) return false
        val groups = ip.split(':')
        return groups.size in 3..8
    }

    private fun stripComment(line: String): String {
        val hashIdx = line.indexOf('#')
        val semiIdx = line.indexOf(';')
        val cut = listOf(hashIdx, semiIdx).filter { it >= 0 }.minOrNull()
        return if (cut != null) line.substring(0, cut) else line
    }

    private fun splitCsv(raw: String?): List<String> =
        raw?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()

    private val IPV4_REGEX =
        Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
}
