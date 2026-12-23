package com.phonepulse.monitor

import com.phonepulse.monitor.data.firewall.FirewallConfig
import com.phonepulse.monitor.data.firewall.FirewallMode
import com.phonepulse.monitor.data.vpn.AppFirewallAction
import com.phonepulse.monitor.data.vpn.AppRoutingDecision
import com.phonepulse.monitor.data.vpn.ConfigParseResult
import com.phonepulse.monitor.data.vpn.FirewallRuleClassifier
import com.phonepulse.monitor.data.vpn.PrivateDnsDetector
import com.phonepulse.monitor.data.vpn.ProfileStore
import com.phonepulse.monitor.data.vpn.TextEncryptor
import com.phonepulse.monitor.data.vpn.UnifiedVpnMode
import com.phonepulse.monitor.data.vpn.WireGuardConfigParser
import com.phonepulse.monitor.vpn.WireGuardEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class UnifiedVpnTests {

    private val validKey1 = Base64.getEncoder().encodeToString(ByteArray(32) { 1 })
    private val validKey2 = Base64.getEncoder().encodeToString(ByteArray(32) { 2 })
    private val validPsk = Base64.getEncoder().encodeToString(ByteArray(32) { 3 })

    @Test
    fun parseDualStackWireGuardConf_succeeds() {
        val conf = """
            # Proton-style WireGuard profile
            [Interface]
            PrivateKey = $validKey1
            Address = 10.2.0.2/32, fd00:2::2/128
            DNS = 10.2.0.1, fd00:2::1
            MTU = 1280

            [Peer]
            PublicKey = $validKey2
            PresharedKey = $validPsk
            Endpoint = 185.159.157.10:51820
            AllowedIPs = 0.0.0.0/0, ::/0
            PersistentKeepalive = 25
        """.trimIndent()

        val result = WireGuardConfigParser.parse(conf, aliasOverride = "NL-Test")
        assertTrue(result is ConfigParseResult.Success)
        val profile = (result as ConfigParseResult.Success).profile
        assertEquals("NL-Test", profile.name)
        assertTrue(profile.hasIpv6Address())
        assertTrue(profile.hasIpv6Route())
        assertEquals(1280, profile.mtu)
        assertEquals(listOf("10.2.0.1", "fd00:2::1"), profile.dnsServers)
        assertEquals("185.159.157.10:51820", profile.activeEndpoint())

        val uapi = WireGuardConfigParser.toWgUserspaceUapi(profile)
        assertTrue(uapi.contains("private_key="))
        assertTrue(uapi.contains("preshared_key="))
        assertTrue(uapi.contains("endpoint=185.159.157.10:51820"))
        assertTrue(uapi.contains("allowed_ip=::/0"))
    }

    @Test
    fun parseIpv4OnlyAndBracketedIpv6Endpoint_behavesCorrectly() {
        val ipv4Conf = """
            [Interface]
            PrivateKey = $validKey1
            Address = 10.66.66.2/32
            DNS = 94.140.14.14

            [Peer]
            PublicKey = $validKey2
            Endpoint = [2001:db8::42]:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()

        val res = WireGuardConfigParser.parse(ipv4Conf)
        assertTrue(res is ConfigParseResult.Success)
        val profile = (res as ConfigParseResult.Success).profile
        assertFalse(profile.hasIpv6Address())
        assertFalse(profile.hasIpv6Route())
        assertEquals("2001:db8::42", profile.endpointHostOnly())
        assertEquals(51820, profile.endpointPortOnly())

        val uapiV4Only = WireGuardConfigParser.toWgUserspaceUapi(profile, ipv4OnlyAllowedIps = true)
        assertFalse(uapiV4Only.contains("::/0"))
    }

    @Test
    fun parseInvalidConfigs_returnsDescriptiveError() {
        val missingKey = """
            [Interface]
            PrivateKey = not-a-base64-key
            Address = 10.0.0.2/32
            [Peer]
            PublicKey = $validKey2
            Endpoint = 1.2.3.4:51820
        """.trimIndent()
        assertTrue(WireGuardConfigParser.parse(missingKey) is ConfigParseResult.Error)

        val badEndpoint = """
            [Interface]
            PrivateKey = $validKey1
            Address = 10.0.0.2/32
            [Peer]
            PublicKey = $validKey2
            Endpoint = 1.2.3.4:99999
        """.trimIndent()
        assertTrue(WireGuardConfigParser.parse(badEndpoint) is ConfigParseResult.Error)

        val badCidr = """
            [Interface]
            PrivateKey = $validKey1
            Address = 999.0.0.1/32
            [Peer]
            PublicKey = $validKey2
            Endpoint = vpn.example.com:51820
        """.trimIndent()
        assertTrue(WireGuardConfigParser.parse(badCidr) is ConfigParseResult.Error)
    }

    @Test
    fun extractZipArchiveAndAmneziaMetadata_succeeds() {
        val awgConf = """
            [Interface]
            PrivateKey = $validKey1
            Address = 10.8.0.2/32
            Jc = 4
            Jmin = 40
            Jmax = 70
            S1 = 22
            S2 = 44
            H1 = 1001
            H2 = 1002
            H3 = 1003
            H4 = 1004
            [Peer]
            PublicKey = $validKey2
            Endpoint = wg.example.org:51820
            AllowedIPs = 0.0.0.0/0
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("folder/ch-01.conf"))
            zos.write(awgConf.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val entries = WireGuardConfigParser.extractConfsFromZip(baos.toByteArray())
        assertEquals(1, entries.size)
        val parsed = (entries[0].second as ConfigParseResult.Success).profile
        assertEquals("ch-01", parsed.name)
        assertTrue(parsed.hasAmneziaParams())
        assertEquals(4, parsed.amneziaJc)
    }

    @Test
    fun firewallClassifier_neverPutsBlockedAppsInDisallowedList() {
        val config = FirewallConfig(
            unifiedMode = UnifiedVpnMode.FULL_VPN_SHIELD,
            mode = FirewallMode.STRICT_LOCKDOWN,
            perAppRules = mapOf(
                "com.blocked.app" to AppFirewallAction.BLOCKED_DROP,
                "com.bypass.app" to AppFirewallAction.BYPASS_VPN,
                "com.normal.app" to AppFirewallAction.TUNNEL_SHIELD
            ),
            autoProtectTungsten = true,
            chainViaOrbot = true
        )

        assertEquals(
            AppRoutingDecision.BLOCK_IN_TUN_DROP,
            FirewallRuleClassifier.classifyApp("com.blocked.app", "com.phonepulse.monitor", config)
        )
        assertEquals(
            AppRoutingDecision.BYPASS_DIRECT,
            FirewallRuleClassifier.classifyApp("com.bypass.app", "com.phonepulse.monitor", config)
        )
        assertEquals(
            AppRoutingDecision.TUNNEL_AND_SHIELD,
            FirewallRuleClassifier.classifyApp("com.normal.app", "com.phonepulse.monitor", config)
        )

        val disallowed = FirewallRuleClassifier.computeDisallowedPackages(
            allPackages = listOf("com.blocked.app", "com.bypass.app", "com.normal.app"),
            selfPackageName = "com.phonepulse.monitor",
            config = config
        )
        assertFalse(disallowed.contains("com.blocked.app"))
        assertFalse(disallowed.contains("com.normal.app"))
        assertTrue(disallowed.contains("com.bypass.app"))
        assertTrue(disallowed.contains("com.phonepulse.monitor"))
        assertTrue(disallowed.contains(FirewallRuleClassifier.ORBOT_PACKAGE))
    }

    @Test
    fun privateDnsConflictDetector_detectsCustomHostnameClash() {
        val clash = PrivateDnsDetector.classify(
            isPrivateDnsActive = true,
            privateDnsServerName = "dns.adguard-dns.com",
            globalMode = "hostname",
            globalSpecifier = "dns.adguard-dns.com"
        )
        assertTrue(clash.isConflict)
        assertEquals("dns.adguard-dns.com", clash.serverName)
        assertNotNull(clash.explanation)

        val linkOnlyClash = PrivateDnsDetector.classify(
            isPrivateDnsActive = true,
            privateDnsServerName = "one.one.one.one",
            globalMode = null,
            globalSpecifier = null
        )
        assertTrue(linkOnlyClash.isConflict)

        val safeAuto = PrivateDnsDetector.classify(
            isPrivateDnsActive = false,
            privateDnsServerName = null,
            globalMode = "opportunistic",
            globalSpecifier = null
        )
        assertFalse(safeAuto.isConflict)
        assertNull(safeAuto.explanation)

        val safeOff = PrivateDnsDetector.classify(
            isPrivateDnsActive = false,
            privateDnsServerName = null,
            globalMode = "off",
            globalSpecifier = null
        )
        assertFalse(safeOff.isConflict)
    }

    @Test
    fun profileStoreAndStatsParser_roundTripCorrectly() {
        val tempFile = Files.createTempFile("wg_profiles_test", ".enc").toFile()
        val reverseCrypto = object : TextEncryptor {
            override fun encrypt(plainText: String): String =
                Base64.getEncoder().encodeToString(plainText.toByteArray(Charsets.UTF_8))

            override fun decrypt(cipherText: String): String =
                String(Base64.getDecoder().decode(cipherText), Charsets.UTF_8)
        }
        val store = ProfileStore(tempFile, reverseCrypto)
        assertTrue(store.load().profiles.isEmpty())

        val parsed = (WireGuardConfigParser.parse(
            "[Interface]\nPrivateKey = $validKey1\nAddress = 10.2.0.2/32\n[Peer]\nPublicKey = $validKey2\nEndpoint = 198.51.100.1:51820\nAllowedIPs = 0.0.0.0/0",
            aliasOverride = "Server-A"
        ) as ConfigParseResult.Success).profile.copy(failoverEndpoint = "198.51.100.2:51820")

        store.upsertProfile(parsed)
        val loaded = store.load()
        assertEquals(1, loaded.profiles.size)
        assertEquals("Server-A", loaded.activeProfile?.name)

        val failoverSnap = store.toggleFailover(parsed.id)
        assertEquals("198.51.100.2:51820", failoverSnap.activeProfile?.activeEndpoint())

        store.deleteProfile(parsed.id)
        assertTrue(store.load().profiles.isEmpty())
        tempFile.delete()

        val uapiDump = """
            public_key=abcd
            rx_bytes=123456
            tx_bytes=654321
            last_handshake_time_sec=1700000123
        """.trimIndent()
        val stats = WireGuardEngine.parseUapiStats(uapiDump)
        assertEquals(123456L, stats.rxBytes)
        assertEquals(654321L, stats.txBytes)
        assertEquals(1700000123L, stats.lastHandshakeEpochSec)
    }
}
