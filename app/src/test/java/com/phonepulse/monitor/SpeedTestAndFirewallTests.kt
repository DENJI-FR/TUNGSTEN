package com.phonepulse.monitor

import com.phonepulse.monitor.data.firewall.DnsProviderPreset
import com.phonepulse.monitor.data.firewall.FirewallConfig
import com.phonepulse.monitor.data.firewall.PacketCodec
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
        // 12,500,000 bytes/sec == 100 Mbps == 12.5 MB/s
        val mbps = SpeedTestEngine.bytesPerSecToMbps(12_500_000.0)
        assertEquals(100f, mbps, 0.01f)
        assertEquals("100 Mbps", SpeedTestEngine.formatSpeed(mbps, SpeedUnit.MBPS))
        assertEquals("12.50 MB/s", SpeedTestEngine.formatSpeed(mbps, SpeedUnit.MB_PER_SEC))
        assertEquals("100000 Kbps", SpeedTestEngine.formatSpeed(mbps, SpeedUnit.KBPS))
    }

    @Test
    fun speedTestEngine_computesJitterCorrectly() {
        val jitter = SpeedTestEngine.computeJitterMs(listOf(20f, 24f, 18f, 22f))
        // diffs: |24-20|=4, |18-24|=6, |22-18|=4 -> avg = 14/3 = 4.6667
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
    fun packetCodec_blocksAdsTrackersDohAndCustomDomains() {
        val cfg = FirewallConfig(
            blockAdsAndTrackers = true,
            blockTelemetryDomains = true,
            blockDohBypass = true,
            customBlockedDomains = setOf("exampleads.org")
        )
        assertTrue(PacketCodec.shouldBlockDomain("pagead2.googlesyndication.com", cfg))
        assertTrue(PacketCodec.shouldBlockDomain("sub.exampleads.org", cfg))
        assertTrue(PacketCodec.shouldBlockDomain("telemetry.vendor.net", cfg))
        assertTrue(PacketCodec.shouldBlockDomain("dns.google", cfg))
        assertTrue(PacketCodec.shouldBlockDomain("mozilla.cloudflare-dns.com", cfg))
        assertFalse(PacketCodec.shouldBlockDomain("wikipedia.org", cfg))
    }

    @Test
    fun packetCodec_parsesIpv4UdpDnsQueryAndCraftsNxdomainAndNoError() {
        // Minimal IPv4 (20B) + UDP (8B) + DNS query for "ads.doubleclick.net"
        val qname = byteArrayOf(
            3, 'a'.code.toByte(), 'd'.code.toByte(), 's'.code.toByte(),
            11, 'd'.code.toByte(), 'o'.code.toByte(), 'u'.code.toByte(), 'b'.code.toByte(),
            'l'.code.toByte(), 'e'.code.toByte(), 'c'.code.toByte(), 'l'.code.toByte(),
            'i'.code.toByte(), 'c'.code.toByte(), 'k'.code.toByte(),
            3, 'n'.code.toByte(), 'e'.code.toByte(), 't'.code.toByte(),
            0
        )
        val dns = ByteArray(12 + qname.size + 4)
        dns[0] = 0x12; dns[1] = 0x34 // TxID
        dns[2] = 0x01; dns[3] = 0x00 // RD=1
        dns[5] = 0x01 // QDCOUNT=1
        System.arraycopy(qname, 0, dns, 12, qname.size)
        dns[12 + qname.size + 1] = 28 // QTYPE AAAA
        dns[12 + qname.size + 3] = 1 // QCLASS IN

        val udpLen = 8 + dns.size
        val totalLen = 20 + udpLen
        val pkt = ByteArray(totalLen)
        pkt[0] = 0x45.toByte()
        pkt[2] = ((totalLen ushr 8) and 0xFF).toByte()
        pkt[3] = (totalLen and 0xFF).toByte()
        pkt[9] = 17 // UDP
        pkt[12] = 10; pkt[13] = 10; pkt[14] = 250.toByte(); pkt[15] = 2
        pkt[16] = 10; pkt[17] = 10; pkt[18] = 250.toByte(); pkt[19] = 1
        pkt[20] = 0xD0.toByte(); pkt[21] = 0x01 // srcPort 53249
        pkt[22] = 0; pkt[23] = 53 // dstPort 53
        pkt[24] = ((udpLen ushr 8) and 0xFF).toByte()
        pkt[25] = (udpLen and 0xFF).toByte()
        System.arraycopy(dns, 0, pkt, 28, dns.size)

        val inspected = PacketCodec.inspectPacket(pkt, pkt.size)
        assertNotNull(inspected)
        assertEquals("UDP", inspected!!.protocol)
        assertEquals(53, inspected.destinationPort)

        val parsedDns = PacketCodec.parseIpv4UdpDnsQuery(pkt, pkt.size)
        assertNotNull(parsedDns)
        assertEquals("ads.doubleclick.net", parsedDns!!.queryDomain)
        assertEquals(28, parsedDns.queryType)

        val blockedPayload = PacketCodec.buildBlockedDnsPayload(parsedDns.dnsPayload, rcode = 3)
        assertNotNull(blockedPayload)
        assertEquals(0x83, blockedPayload!![3].toInt() and 0xFF) // RA=1, RCODE=3 (NXDOMAIN)

        val noErrorPayload = PacketCodec.buildBlockedDnsPayload(parsedDns.dnsPayload, rcode = 0)
        assertNotNull(noErrorPayload)
        assertEquals(0x80, noErrorPayload!![3].toInt() and 0xFF) // RA=1, RCODE=0 (NOERROR empty AAAA)

        val replyIp = PacketCodec.buildIpv4UdpResponsePacket(parsedDns, blockedPayload)
        assertEquals(20 + 8 + blockedPayload.size, replyIp.size)
        assertEquals(53, ((replyIp[20].toInt() and 0xFF) shl 8) or (replyIp[21].toInt() and 0xFF))
    }
}
