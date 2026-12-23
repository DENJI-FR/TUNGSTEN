package com.phonepulse.monitor

import com.phonepulse.monitor.data.collector.BatteryThermalCollector
import com.phonepulse.monitor.data.collector.CpuCollector
import com.phonepulse.monitor.data.collector.MemoryStorageCollector
import com.phonepulse.monitor.data.collector.SnapshotExporter
import com.phonepulse.monitor.data.collector.TelemetryRepository
import com.phonepulse.monitor.data.model.BatteryStats
import com.phonepulse.monitor.data.model.CpuCoreInfo
import com.phonepulse.monitor.data.model.CpuStats
import com.phonepulse.monitor.data.model.DeviceTelemetrySnapshot
import com.phonepulse.monitor.data.model.HealthSeverity
import com.phonepulse.monitor.data.model.MemoryStats
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.data.model.TelemetryHistory
import com.phonepulse.monitor.data.model.ThermalStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryUnitTests {

    @Test
    fun parseProcStatLine_parsesTotalAndIdleIncludingIowait() {
        val line = "cpu  1000 50 250 8000 200 10 40 0 0 0"
        val parsed = CpuCollector.parseProcStatLine(line)
        assertNotNull(parsed)
        assertEquals(9550L, parsed!!.total)
        assertEquals(8200L, parsed.idle)
    }

    @Test
    fun calculateCpuUsagePercent_computesDeltaCorrectly() {
        val prev = CpuCollector.ProcStatTimes(total = 1000L, idle = 800L)
        val curr = CpuCollector.ProcStatTimes(total = 1500L, idle = 1050L)
        // delta total = 500, delta idle = 250 -> active = 250 -> 50%
        val usage = CpuCollector.calculateCpuUsagePercent(prev, curr)
        assertNotNull(usage)
        assertEquals(50f, usage!!, 0.01f)
    }

    @Test
    fun calculateCpuUsagePercent_returnsNullForNonPositiveDelta() {
        val same = CpuCollector.ProcStatTimes(total = 1000L, idle = 800L)
        assertNull(CpuCollector.calculateCpuUsagePercent(same, same))
    }

    @Test
    fun parseProcMemInfoLines_convertsKilobytesToBytes() {
        val parsed = MemoryStorageCollector.parseProcMemInfoLines(
            listOf(
                "MemTotal:        8000000 kB",
                "Cached:          1234567 kB",
                "SwapTotal:       2097152 kB",
                "SwapFree:        1048576 kB"
            )
        )
        assertEquals(8000000L * 1024L, parsed["MemTotal"])
        assertEquals(1234567L * 1024L, parsed["Cached"])
        assertEquals(2097152L * 1024L, parsed["SwapTotal"])
        assertEquals(1048576L * 1024L, parsed["SwapFree"])
    }

    @Test
    fun normalizeThermalZoneTemp_handlesMillidegreesTenthsAndDirectCelsius() {
        assertEquals(42.5f, BatteryThermalCollector.normalizeThermalZoneTemp(42500f)!!, 0.01f)
        assertEquals(36.8f, BatteryThermalCollector.normalizeThermalZoneTemp(368f)!!, 0.01f)
        assertEquals(31.2f, BatteryThermalCollector.normalizeThermalZoneTemp(31.2f)!!, 0.01f)
        assertNull(BatteryThermalCollector.normalizeThermalZoneTemp(999999f))
    }

    @Test
    fun cpuCoreInfo_computesUtilizationRatioWithinBounds() {
        val core = CpuCoreInfo(
            coreIndex = 0,
            currentFreqKhz = 1_500_000L,
            minFreqKhz = 500_000L,
            maxFreqKhz = 2_500_000L,
            governor = "schedutil"
        )
        assertEquals(0.5f, core.utilizationRatio!!, 0.001f)
    }

    @Test
    fun telemetryFormatters_formatsUnitsCleanly() {
        assertEquals("512 B", TelemetryFormatters.formatBytes(512))
        assertEquals("1.50 KB", TelemetryFormatters.formatBytes(1536))
        assertEquals("2.40 GHz", TelemetryFormatters.formatFrequencyKhz(2_400_000L))
        assertEquals("800 MHz", TelemetryFormatters.formatFrequencyKhz(800_000L))
        assertEquals("1h 2m 5s", TelemetryFormatters.formatDuration((3600 + 120 + 5) * 1000L))
        assertEquals("+450 mA", TelemetryFormatters.formatCurrentMa(450_000L))
    }

    @Test
    fun computeHealthAssessment_detectsWarningsAndOptimal() {
        val optimal = TelemetryFormatters.computeHealthAssessment(
            battery = BatteryStats(levelPercent = 75, temperatureCelsius = 31f),
            memory = MemoryStats(ramUsagePercent = 55f, isLowMemory = false),
            thermal = ThermalStats(androidThermalStatusCode = 0, androidThermalStatusLabel = "Nominal")
        )
        assertEquals(HealthSeverity.OPTIMAL, optimal.first)

        val critical = TelemetryFormatters.computeHealthAssessment(
            battery = BatteryStats(levelPercent = 10, isCharging = false, temperatureCelsius = 46f),
            memory = MemoryStats(ramUsagePercent = 95f, isLowMemory = true),
            thermal = ThermalStats(androidThermalStatusCode = 4, androidThermalStatusLabel = "Critical")
        )
        assertEquals(HealthSeverity.CRITICAL, critical.first)
        assertTrue(critical.second.contains("Thermal Critical"))
    }

    @Test
    fun appendHistory_capsAtMaxPoints() {
        var history = TelemetryHistory()
        repeat(75) { idx ->
            history = TelemetryRepository.appendHistory(
                history = history,
                cpuPercent = idx.toFloat(),
                ramPercent = 50f,
                batteryTempC = 32f,
                rxBytesPerSec = 2048L,
                txBytesPerSec = 1024L,
                maxPoints = 60
            )
        }
        assertEquals(60, history.cpuLoadPercent.size)
        assertEquals(15f, history.cpuLoadPercent.first(), 0.01f)
        assertEquals(74f, history.cpuLoadPercent.last(), 0.01f)
        assertEquals(2.0f, history.networkRxKbps.last(), 0.01f)
    }

    @Test
    fun snapshotExporter_producesValidStructuredJson() {
        val snapshot = DeviceTelemetrySnapshot(
            cpu = CpuStats(socModel = "Snapdragon 8 Gen 3", coreCount = 8, is64Bit = true),
            memory = MemoryStats(totalRamBytes = 12L * 1024 * 1024 * 1024),
            battery = BatteryStats(levelPercent = 88, statusLabel = "Discharging"),
            healthSummary = "All subsystems operating normally"
        )
        val json = SnapshotExporter.toPrettyJson(snapshot)
        assertTrue(json.contains("\"socModel\": \"Snapdragon 8 Gen 3\""))
        assertTrue(json.contains("\"levelPercent\": 88"))
        assertTrue(json.contains("\"overallHealth\": \"OPTIMAL\""))
    }
}
