package com.phonepulse.monitor

import com.phonepulse.monitor.data.firewall.DnsProviderPreset
import com.phonepulse.monitor.data.firewall.FirewallConfig
import com.phonepulse.monitor.data.firewall.PacketCodec
import com.phonepulse.monitor.data.model.TungstenFacts
import com.phonepulse.monitor.data.speedtest.SpeedTestConfig
import com.phonepulse.monitor.data.speedtest.SpeedTestEngine
import com.phonepulse.monitor.data.speedtest.SpeedTestServerPreset
import com.phonepulse.monitor.data.speedtest.SpeedUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedTestAndFirewallTests {

    @Test
    fun speedTestEngine_computesMbpsAndUnitsCorrectly() {
        val mbps = SpeedTestEngine.bytesPerSecToMbps(12_500_000.0)
        assertEquals(100f, mbps, 0.01f)
        assertEquals("100 Mbps", SpeedTestEngine.formatSpeed(mbps, SpeedUnit.MBPS))
        assertEquals("12.50 MB/s", SpeedTestEngine.formatSpeed(mbps, SpeedUnit.MB_PER_SEC))
        assertEquals("100000 Kbps", SpeedTestEngine.formatSpeed(mbps, SpeedUnit.KBPS))
    }

    @Test
    fun speedTestEngine_computesJitterCorrectly() {
        val jitter = SpeedTestEngine.computeJitterMs(listOf(20f, 24f, 18f, 22f))
        assertNotNull(jitter)
        assertEquals(4.67f, jitter!!, 0.05f)
    }

    @Test
    fun speedTestConfig_resolvesCustomAndPresetUrls() {
        val presetCfg = SpeedTestConfig(
            serverPreset = SpeedTestServerPreset.CLOUDFLARE,
            downloadSizeMb = 50
        )
        assertTrue(presetCfg.resolvedDownloadUrl().contains("bytes=52428800"))

        val customCfg = SpeedTestConfig(
            serverPreset = SpeedTestServerPreset.CUSTOM,
            customPingUrl = "https://example.com/ping",
            customDownloadUrl = "https://example.com/dl.bin",
            customUploadUrl = "https://example.com/ul"
        )
        assertEquals("https://example.com/ping", customCfg.resolvedPingUrl())
        assertEquals("https://example.com/dl.bin", customCfg.resolvedDownloadUrl())
        assertEquals("https://example.com/ul", customCfg.resolvedUploadUrl())
    }

    @Test
    fun firewallConfig_validatesIpv4Dns() {
        assertTrue(FirewallConfig.isValidIpv4("94.140.14.14"))
        assertTrue(FirewallConfig.isValidIpv4("1.1.1.1"))
        assertFalse(FirewallConfig.isValidIpv4("999.1.1.1"))
        assertFalse(FirewallConfig.isValidIpv4("not-an-ip"))

        val fallbackCfg = FirewallConfig(
            dnsPreset = DnsProviderPreset.CUSTOM,
            customDnsIp = "invalid"
        )
        assertEquals("1.1.1.1", fallbackCfg.resolvedDnsIp())
    }

    @Test
    fun packetCodec_blocksAdsTrackersCanariesWithoutBreakingPrivateDns() {
        val cfg = FirewallConfig(
            blockAdsAndTrackers = true,
            blockTelemetryDomains = true,
            blockDohBypass = true,
            customBlockedDomains = setOf("exampleads.org")
        )
        assertTrue(PacketCodec.shouldBlockDomain("pagead2.googlesyndication.com", cfg))
        assertTrue(PacketCodec.shouldBlockDomain("sub.exampleads.org", cfg))
        assertTrue(PacketCodec.shouldBlockDomain("telemetry.vendor.net", cfg))
        assertTrue(PacketCodec.shouldBlockDomain("use-application-dns.net", cfg))
        // Must NOT block Android Private DNS hostnames
        assertFalse(PacketCodec.shouldBlockDomain("dns.google", cfg))
        assertFalse(PacketCodec.shouldBlockDomain("dns.adguard.com", cfg))
        assertFalse(PacketCodec.shouldBlockDomain("wikipedia.org", cfg))
    }

    @Test
    fun packetCodec_parsesIpv4UdpDnsQueryAndCraftsResponse() {
        val dns = buildSampleDnsQuery()
        val udpLen = 8 + dns.size
        val totalLen = 20 + udpLen
        val pkt = ByteArray(totalLen)
        pkt[0] = 0x45.toByte()
        pkt[2] = ((totalLen ushr 8) and 0xFF).toByte()
        pkt[3] = (totalLen and 0xFF).toByte()
        pkt[9] = 17
        pkt[12] = 10; pkt[13] = 10; pkt[14] = 250.toByte(); pkt[15] = 2
        pkt[16] = 10; pkt[17] = 10; pkt[18] = 250.toByte(); pkt[19] = 1
        pkt[20] = 0xD0.toByte(); pkt[21] = 0x01
        pkt[22] = 0; pkt[23] = 53
        pkt[24] = ((udpLen ushr 8) and 0xFF).toByte()
        pkt[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(dns, 0, pkt, 28, dns.size)

        val parsedDns = PacketCodec.parseUdpDnsQuery(pkt, pkt.size)
        assertNotNull(parsedDns)
        assertEquals(4, parsedDns!!.ipVersion)
        assertEquals("ads.doubleclick.net", parsedDns.queryDomain)

        val blockedPayload = PacketCodec.buildBlockedDnsPayload(parsedDns.dnsPayload, rcode = 3)!!
        val replyIp = PacketCodec.buildUdpResponsePacket(parsedDns, blockedPayload)
        assertEquals(20 + 8 + blockedPayload.size, replyIp.size)
        assertEquals(53, ((replyIp[20].toInt() and 0xFF) shl 8) or (replyIp[21].toInt() and 0xFF))
    }

    @Test
    fun packetCodec_parsesIpv6UdpDnsQueryAndCraftsIpv6Response() {
        val dns = buildSampleDnsQuery()
        val udpLen = 8 + dns.size
        val totalLen = 40 + udpLen
        val pkt = ByteArray(totalLen)
        pkt[0] = 0x60.toByte() // IPv6
        pkt[4] = ((udpLen ushr 8) and 0xFF).toByte()
        pkt[5] = (udpLen and 0xFF).toByte()
        pkt[6] = 17 // UDP
        pkt[7] = 64
        pkt[8] = 0xFD.toByte(); pkt[23] = 2 // src fd00::2
        pkt[24] = 0xFD.toByte(); pkt[39] = 1 // dst fd00::1
        pkt[40] = 0xD0.toByte(); pkt[41] = 0x02 // srcPort
        pkt[42] = 0; pkt[43] = 53 // dstPort 53
        pkt[44] = ((udpLen ushr 8) and 0xFF).toByte()
        pkt[45] = (udpLen and 0xFF).toByte()
        System.arraycopy(dns, 0, pkt, 48, dns.size)

        val parsed = PacketCodec.parseUdpDnsQuery(pkt, pkt.size)
        assertNotNull(parsed)
        assertEquals(6, parsed!!.ipVersion)
        assertEquals("ads.doubleclick.net", parsed.queryDomain)

        val blockedPayload = PacketCodec.buildBlockedDnsPayload(parsed.dnsPayload, rcode = 3)!!
        val reply = PacketCodec.buildUdpResponsePacket(parsed, blockedPayload)
        assertEquals(40 + 8 + blockedPayload.size, reply.size)
        assertEquals(6, (reply[0].toInt() ushr 4) and 0x0F)
        assertEquals(53, ((reply[40].toInt() and 0xFF) shl 8) or (reply[41].toInt() and 0xFF))
    }

    @Test
    fun packetCodec_buildsTcpResetForIpv4AndIpv6Syn() {
        // IPv4 TCP SYN to port 853 (Private DNS probe)
        val v4Syn = ByteArray(40)
        v4Syn[0] = 0x45.toByte()
        v4Syn[3] = 40
        v4Syn[9] = 6 // TCP
        v4Syn[12] = 10; v4Syn[13] = 10; v4Syn[14] = 250.toByte(); v4Syn[15] = 2
        v4Syn[16] = 10; v4Syn[17] = 10; v4Syn[18] = 250.toByte(); v4Syn[19] = 1
        v4Syn[20] = 0xD0.toByte(); v4Syn[21] = 0x01 // srcPort
        v4Syn[22] = 0x03; v4Syn[23] = 0x55 // dstPort 853
        v4Syn[27] = 10 // SEQ=10
        v4Syn[32] = 0x50.toByte()
        v4Syn[33] = 0x02 // SYN

        val v4Rst = PacketCodec.buildTcpResetIfSyn(v4Syn, v4Syn.size)
        assertNotNull(v4Rst)
        assertEquals(0x14, v4Rst!![33].toInt() and 0xFF) // RST + ACK
        assertEquals(853, ((v4Rst[20].toInt() and 0xFF) shl 8) or (v4Rst[21].toInt() and 0xFF))
        assertEquals(11, v4Rst[31].toInt() and 0xFF) // ACK = SEQ + 1

        // IPv6 TCP SYN to port 853
        val v6Syn = ByteArray(60)
        v6Syn[0] = 0x60.toByte()
        v6Syn[5] = 20
        v6Syn[6] = 6
        v6Syn[8] = 0xFD.toByte(); v6Syn[23] = 2
        v6Syn[24] = 0xFD.toByte(); v6Syn[39] = 1
        v6Syn[42] = 0x03; v6Syn[43] = 0x55 // dstPort 853
        v6Syn[47] = 20 // SEQ=20
        v6Syn[52] = 0x50.toByte()
        v6Syn[53] = 0x02 // SYN

        val v6Rst = PacketCodec.buildTcpResetIfSyn(v6Syn, v6Syn.size)
        assertNotNull(v6Rst)
        assertEquals(0x14, v6Rst!![53].toInt() and 0xFF)
        assertEquals(21, v6Rst[51].toInt() and 0xFF)
    }

    @Test
    fun packetCodec_rewritesDnsTxIdForCacheHits() {
        val cached = byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte())
        val query = byteArrayOf(0xAB.toByte(), 0xCD.toByte(), 0x01, 0x00)
        val rewritten = PacketCodec.rewriteDnsTxId(cached, query)
        assertEquals(0xAB, rewritten[0].toInt() and 0xFF)
        assertEquals(0xCD, rewritten[1].toInt() and 0xFF)
        assertEquals(0x12, cached[0].toInt() and 0xFF) // original cached array stays untouched
    }

    @Test
    fun tungstenFacts_containsFactsAndMatchesSecretQueries() {
        assertTrue(TungstenFacts.all.size >= 10)
        assertTrue(TungstenFacts.matchesEasterEggQuery("74"))
        assertTrue(TungstenFacts.matchesEasterEggQuery("Wolfram"))
        assertTrue(TungstenFacts.matchesEasterEggQuery("tungsten"))
        assertFalse(TungstenFacts.matchesEasterEggQuery("accelerometer"))
    }

    private fun buildSampleDnsQuery(): ByteArray {
        val qname = byteArrayOf(
            3, 'a'.code.toByte(), 'd'.code.toByte(), 's'.code.toByte(),
            11, 'd'.code.toByte(), 'o'.code.toByte(), 'u'.code.toByte(), 'b'.code.toByte(),
            'l'.code.toByte(), 'e'.code.toByte(), 'c'.code.toByte(), 'l'.code.toByte(),
            'i'.code.toByte(), 'c'.code.toByte(), 'k'.code.toByte(),
            3, 'n'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(),
            0
        )
        val dns = ByteArray(12 + qname.size + 4)
        dns[0] = 0x12; dns[1] = 0x34
        dns[2] = 0x01; dns[3] = 0x00
        dns[5] = 0x01
        System.arraycopy(qname, 0, dns, 12, qname.size)
        dns[12 + qname.size + 1] = 28
        dns[12 + qname.size + 3] = 1
        return dns
    }
}
