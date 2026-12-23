package com.phonepulse.monitor.data.firewall

import java.net.InetAddress

object PacketCodec {

    data class InspectedPacket(
        val version: Int,
        val protocol: String,
        val destinationIp: String,
        val destinationPort: Int?
    )

    data class DnsPacket(
        val ipVersion: Int,
        val srcIp: ByteArray,
        val dstIp: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val dnsPayload: ByteArray,
        val queryDomain: String?,
        val queryType: Int?
    )

    private val AD_TRACKER_PATTERNS = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "app-measurement.com",
        "adservice.google.com",
        "ads.facebook.com",
        "an.facebook.com",
        "pixel.facebook.com",
        "graph.instagram.com",
        "ads.mopub.com",
        "applovin.com",
        "unityads.unity3d.com",
        "vungle.com",
        "inmobi.com",
        "adcolony.com",
        "chartboost.com",
        "ironsrc.com",
        "appsflyer.com",
        "adjust.com",
        "branch.io",
        "kochava.com",
        "mixpanel.com",
        "amplitude.com",
        "segment.io",
        "flurry.com",
        "scorecardresearch.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "crashlytics.com",
        "bugsnag.com",
        "sentry.io",
        "ads.twitter.com",
        "ads-api.twitter.com",
        "analytics.tiktok.com",
        "ads.tiktok.com"
    )

    private val TELEMETRY_PATTERNS = listOf(
        "telemetry.",
        "metrics.",
        "logging.",
        "log-ingestion.",
        "data.mistat.xiaomi.com",
        "tracking.miui.com",
        "sdkconfig.ad.xiaomi.com",
        "samsungcloudsolution.com",
        "diagmon.samsung.com",
        "metrics.icloud.com",
        "vortex.data.microsoft.com"
    )

    // Only block browser DoH canary domains; NEVER block Android Private DNS hostnames like dns.adguard.com / dns.google!
    private val DOH_CANARY_DOMAINS = listOf(
        "use-application-dns.net",
        "mask.icloud.com",
        "mask-h2.icloud.com"
    )

    fun shouldBlockDomain(domain: String?, config: FirewallConfig): Boolean {
        val clean = domain?.trim()?.lowercase()?.trimEnd('.') ?: return false
        if (clean.isEmpty()) return false

        for (custom in config.customBlockedDomains) {
            val rule = custom.trim().lowercase().trimStart('.').trimEnd('.')
            if (rule.isNotEmpty() && (clean == rule || clean.endsWith(".$rule"))) {
                return true
            }
        }
        if (config.blockDohBypass) {
            for (canary in DOH_CANARY_DOMAINS) {
                if (clean == canary || clean.endsWith(".$canary")) return true
            }
        }
        if (config.blockAdsAndTrackers) {
            for (pattern in AD_TRACKER_PATTERNS) {
                if (clean == pattern || clean.endsWith(".$pattern")) return true
            }
        }
        if (config.blockTelemetryDomains) {
            for (pattern in TELEMETRY_PATTERNS) {
                if (clean.contains(pattern)) return true
            }
        }
        return false
    }

    fun inspectPacket(packet: ByteArray, length: Int): InspectedPacket? {
        if (length < 1) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        return when (version) {
            4 -> inspectIpv4(packet, length)
            6 -> inspectIpv6(packet, length)
            else -> null
        }
    }

    private fun inspectIpv4(packet: ByteArray, length: Int): InspectedPacket? {
        if (length < 20) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl) return null

        val protoNum = packet[9].toInt() and 0xFF
        val dstIp = formatIpv4(packet, 16)
        val dstPort = if ((protoNum == 6 || protoNum == 17) && length >= ihl + 4) {
            ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
        } else null

        val protoLabel = when (protoNum) {
            6 -> "TCP"
            17 -> "UDP"
            1 -> "ICMP"
            else -> "IP#$protoNum"
        }
        return InspectedPacket(4, protoLabel, dstIp, dstPort)
    }

    private fun inspectIpv6(packet: ByteArray, length: Int): InspectedPacket? {
        if (length < 40) return null
        val nextHeader = packet[6].toInt() and 0xFF
        val dstBytes = packet.copyOfRange(24, 40)
        val dstIp = runCatching { InetAddress.getByAddress(dstBytes).hostAddress ?: "IPv6" }.getOrDefault("IPv6")
        val dstPort = if ((nextHeader == 6 || nextHeader == 17) && length >= 44) {
            ((packet[42].toInt() and 0xFF) shl 8) or (packet[43].toInt() and 0xFF)
        } else null

        val protoLabel = when (nextHeader) {
            6 -> "TCP"
            17 -> "UDP"
            58 -> "ICMPv6"
            else -> "IP6#$nextHeader"
        }
        return InspectedPacket(6, protoLabel, dstIp, dstPort)
    }

    fun parseUdpDnsQuery(packet: ByteArray, length: Int): DnsPacket? {
        if (length < 28) return null
        return when ((packet[0].toInt() ushr 4) and 0x0F) {
            4 -> parseIpv4UdpDnsQuery(packet, length)
            6 -> parseIpv6UdpDnsQuery(packet, length)
            else -> null
        }
    }

    fun parseIpv4UdpDnsQuery(packet: ByteArray, length: Int): DnsPacket? {
        if (length < 28) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl + 8) return null
        val proto = packet[9].toInt() and 0xFF
        if (proto != 17) return null

        val srcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)
        val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)
        if (dstPort != 53) return null

        val udpLen = ((packet[ihl + 4].toInt() and 0xFF) shl 8) or (packet[ihl + 5].toInt() and 0xFF)
        val dnsStart = ihl + 8
        val dnsLen = minOf(length - dnsStart, udpLen - 8)
        if (dnsLen < 12) return null

        val dnsPayload = packet.copyOfRange(dnsStart, dnsStart + dnsLen)
        val (domain, qtype) = extractDnsQuestion(dnsPayload)
        return DnsPacket(
            ipVersion = 4,
            srcIp = packet.copyOfRange(12, 16),
            dstIp = packet.copyOfRange(16, 20),
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayload = dnsPayload,
            queryDomain = domain,
            queryType = qtype
        )
    }

    fun parseIpv6UdpDnsQuery(packet: ByteArray, length: Int): DnsPacket? {
        if (length < 48) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 6) return null
        val nextHeader = packet[6].toInt() and 0xFF
        if (nextHeader != 17) return null // Direct UDP

        val udpStart = 40
        val srcPort = ((packet[udpStart].toInt() and 0xFF) shl 8) or (packet[udpStart + 1].toInt() and 0xFF)
        val dstPort = ((packet[udpStart + 2].toInt() and 0xFF) shl 8) or (packet[udpStart + 3].toInt() and 0xFF)
        if (dstPort != 53) return null

        val udpLen = ((packet[udpStart + 4].toInt() and 0xFF) shl 8) or (packet[udpStart + 5].toInt() and 0xFF)
        val dnsStart = udpStart + 8
        val dnsLen = minOf(length - dnsStart, udpLen - 8)
        if (dnsLen < 12) return null

        val dnsPayload = packet.copyOfRange(dnsStart, dnsStart + dnsLen)
        val (domain, qtype) = extractDnsQuestion(dnsPayload)
        return DnsPacket(
            ipVersion = 6,
            srcIp = packet.copyOfRange(8, 24),
            dstIp = packet.copyOfRange(24, 40),
            srcPort = srcPort,
            dstPort = dstPort,
            dnsPayload = dnsPayload,
            queryDomain = domain,
            queryType = qtype
        )
    }

    fun extractDnsQueryName(dnsPayload: ByteArray): String? = extractDnsQuestion(dnsPayload).first

    fun extractDnsQuestion(dnsPayload: ByteArray): Pair<String?, Int?> {
        if (dnsPayload.size < 13) return null to null
        var idx = 12
        val labels = mutableListOf<String>()
        while (idx < dnsPayload.size) {
            val len = dnsPayload[idx].toInt() and 0xFF
            if (len == 0) {
                idx++
                break
            }
            if ((len and 0xC0) != 0) return null to null
            idx++
            if (idx + len > dnsPayload.size) return null to null
            labels += String(dnsPayload, idx, len, Charsets.US_ASCII)
            idx += len
        }
        val qtype = if (idx + 2 <= dnsPayload.size) {
            ((dnsPayload[idx].toInt() and 0xFF) shl 8) or (dnsPayload[idx + 1].toInt() and 0xFF)
        } else null
        return labels.takeIf { it.isNotEmpty() }?.joinToString(".") to qtype
    }

    fun buildBlockedDnsPayload(queryPayload: ByteArray, rcode: Int = 3): ByteArray? {
        if (queryPayload.size < 12) return null
        var idx = 12
        while (idx < queryPayload.size) {
            val len = queryPayload[idx].toInt() and 0xFF
            idx++
            if (len == 0) break
            if ((len and 0xC0) != 0 || idx + len > queryPayload.size) return null
            idx += len
        }
        val questionEnd = idx + 4
        if (questionEnd > queryPayload.size) return null

        val response = ByteArray(questionEnd)
        System.arraycopy(queryPayload, 0, response, 0, questionEnd)
        val rd = queryPayload[2].toInt() and 0x01
        response[2] = (0x80 or rd).toByte()
        response[3] = (0x80 or (rcode and 0x0F)).toByte()
        response[4] = 0
        response[5] = 1
        response[6] = 0
        response[7] = 0
        response[8] = 0
        response[9] = 0
        response[10] = 0
        response[11] = 0
        return response
    }

    fun buildUdpResponsePacket(
        request: DnsPacket,
        dnsResponsePayload: ByteArray
    ): ByteArray {
        return if (request.ipVersion == 6) {
            buildIpv6UdpResponsePacket(request, dnsResponsePayload)
        } else {
            buildIpv4UdpResponsePacket(request, dnsResponsePayload)
        }
    }

    fun buildIpv4UdpResponsePacket(
        request: DnsPacket,
        dnsResponsePayload: ByteArray
    ): ByteArray {
        val ipHeaderLen = 20
        val udpLen = 8 + dnsResponsePayload.size
        val totalLen = ipHeaderLen + udpLen
        val packet = ByteArray(totalLen)

        packet[0] = 0x45.toByte()
        packet[1] = 0x00
        packet[2] = ((totalLen ushr 8) and 0xFF).toByte()
        packet[3] = (totalLen and 0xFF).toByte()
        packet[4] = 0
        packet[5] = 0
        packet[6] = 0x40.toByte()
        packet[7] = 0
        packet[8] = 64.toByte()
        packet[9] = 17.toByte()
        System.arraycopy(request.dstIp, 0, packet, 12, 4)
        System.arraycopy(request.srcIp, 0, packet, 16, 4)

        val ipChecksum = computeChecksum(packet, 0, ipHeaderLen)
        packet[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
        packet[11] = (ipChecksum and 0xFF).toByte()

        packet[20] = ((request.dstPort ushr 8) and 0xFF).toByte()
        packet[21] = (request.dstPort and 0xFF).toByte()
        packet[22] = ((request.srcPort ushr 8) and 0xFF).toByte()
        packet[23] = (request.srcPort and 0xFF).toByte()
        packet[24] = ((udpLen ushr 8) and 0xFF).toByte()
        packet[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(dnsResponsePayload, 0, packet, 28, dnsResponsePayload.size)

        val udpChecksum = computeUdpIpv4Checksum(packet, ipHeaderLen, udpLen)
        packet[26] = ((udpChecksum ushr 8) and 0xFF).toByte()
        packet[27] = (udpChecksum and 0xFF).toByte()

        return packet
    }

    fun buildIpv6UdpResponsePacket(
        request: DnsPacket,
        dnsResponsePayload: ByteArray
    ): ByteArray {
        val ipHeaderLen = 40
        val udpLen = 8 + dnsResponsePayload.size
        val totalLen = ipHeaderLen + udpLen
        val packet = ByteArray(totalLen)

        packet[0] = 0x60.toByte() // Version 6
        packet[1] = 0x00
        packet[2] = 0x00
        packet[3] = 0x00
        packet[4] = ((udpLen ushr 8) and 0xFF).toByte()
        packet[5] = (udpLen and 0xFF).toByte()
        packet[6] = 17.toByte() // Next Header = UDP
        packet[7] = 64.toByte() // Hop Limit
        System.arraycopy(request.dstIp, 0, packet, 8, 16)
        System.arraycopy(request.srcIp, 0, packet, 24, 16)

        packet[40] = ((request.dstPort ushr 8) and 0xFF).toByte()
        packet[41] = (request.dstPort and 0xFF).toByte()
        packet[42] = ((request.srcPort ushr 8) and 0xFF).toByte()
        packet[43] = (request.srcPort and 0xFF).toByte()
        packet[44] = ((udpLen ushr 8) and 0xFF).toByte()
        packet[45] = (udpLen and 0xFF).toByte()
        System.arraycopy(dnsResponsePayload, 0, packet, 48, dnsResponsePayload.size)

        val udpChecksum = computeUdpIpv6Checksum(packet, ipHeaderLen, udpLen)
        packet[46] = ((udpChecksum ushr 8) and 0xFF).toByte()
        packet[47] = (udpChecksum and 0xFF).toByte()

        return packet
    }

    private fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (data[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFFL).toInt()
    }

    private fun computeUdpIpv4Checksum(packet: ByteArray, udpOffset: Int, udpLen: Int): Int {
        var sum = 0L
        for (i in 12 until 20 step 2) {
            sum += ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
        }
        sum += 17L
        sum += udpLen.toLong()
        return finalizeUdpChecksum(sum, packet, udpOffset, udpLen)
    }

    private fun computeUdpIpv6Checksum(packet: ByteArray, udpOffset: Int, udpLen: Int): Int {
        var sum = 0L
        for (i in 8 until 40 step 2) {
            sum += ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
        }
        sum += 17L
        sum += udpLen.toLong()
        return finalizeUdpChecksum(sum, packet, udpOffset, udpLen)
    }

    private fun finalizeUdpChecksum(initialSum: Long, packet: ByteArray, udpOffset: Int, udpLen: Int): Int {
        var sum = initialSum
        var i = udpOffset
        val end = udpOffset + udpLen
        while (i + 1 < end) {
            val word = ((packet[i].toInt() and 0xFF) shl 8) or (packet[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (packet[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        val res = (sum.inv() and 0xFFFFL).toInt()
        return if (res == 0) 0xFFFF else res
    }

    private fun formatIpv4(packet: ByteArray, offset: Int): String {
        return "${packet[offset].toInt() and 0xFF}." +
            "${packet[offset + 1].toInt() and 0xFF}." +
            "${packet[offset + 2].toInt() and 0xFF}." +
            "${packet[offset + 3].toInt() and 0xFF}"
    }
}
