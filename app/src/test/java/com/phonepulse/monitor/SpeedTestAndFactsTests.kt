package com.phonepulse.monitor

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

class SpeedTestAndFactsTests {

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
    fun tungstenFacts_containsFactsAndMatchesSecretQueries() {
        assertTrue(TungstenFacts.all.size >= 10)
        assertTrue(TungstenFacts.matchesEasterEggQuery("74"))
        assertTrue(TungstenFacts.matchesEasterEggQuery("Wolfram"))
        assertTrue(TungstenFacts.matchesEasterEggQuery("tungsten"))
        assertFalse(TungstenFacts.matchesEasterEggQuery("accelerometer"))
    }
}
