package com.phonepulse.monitor.data.collector

import android.content.Context
import com.phonepulse.monitor.data.model.BatteryStats
import com.phonepulse.monitor.data.model.CpuStats
import com.phonepulse.monitor.data.model.DeviceTelemetrySnapshot
import com.phonepulse.monitor.data.model.DisplayGpuStats
import com.phonepulse.monitor.data.model.HardwareSensorMetadata
import com.phonepulse.monitor.data.model.LiveSensorValues
import com.phonepulse.monitor.data.model.MemoryStats
import com.phonepulse.monitor.data.model.NetworkStats
import com.phonepulse.monitor.data.model.SoftwareStats
import com.phonepulse.monitor.data.model.StorageStats
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.data.model.TelemetryHistory
import com.phonepulse.monitor.data.model.ThermalStats
import kotlinx.coroutines.flow.Flow

class TelemetryRepository(context: Context) {

    private val cpuCollector = CpuCollector()
    private val memoryStorageCollector = MemoryStorageCollector(context)
    private val batteryThermalCollector = BatteryThermalCollector(context)
    private val networkCollector = NetworkCollector(context)
    private val displayGpuCollector = DisplayGpuCollector(context)
    private val softwareCollector = SoftwareCollector(context)
    private val sensorCollector = SensorCollector(context)

    private val cachedSensors: List<HardwareSensorMetadata> by lazy {
        runCatching { sensorCollector.getAllSensors() }.getOrDefault(emptyList())
    }

    @Synchronized
    fun captureSnapshot(
        previousHistory: TelemetryHistory,
        liveSensors: LiveSensorValues
    ): DeviceTelemetrySnapshot {
        val cpu = runCatching { cpuCollector.collect() }.getOrDefault(CpuStats())
        val memory = runCatching { memoryStorageCollector.collectMemory() }.getOrDefault(MemoryStats())
        val storage = runCatching { memoryStorageCollector.collectStorage() }.getOrDefault(StorageStats())
        val battery = runCatching { batteryThermalCollector.collectBattery() }.getOrDefault(BatteryStats())
        val thermal = runCatching { batteryThermalCollector.collectThermal() }.getOrDefault(ThermalStats())
        val network = runCatching { networkCollector.collect() }.getOrDefault(NetworkStats())
        val displayGpu = runCatching { displayGpuCollector.collect() }.getOrDefault(DisplayGpuStats())
        val software = runCatching { softwareCollector.collect() }.getOrDefault(SoftwareStats())

        val cpuMetric = cpu.systemCpuUsagePercent ?: cpu.appCpuUsagePercent
        val updatedHistory = appendHistory(
            history = previousHistory,
            cpuPercent = cpuMetric,
            ramPercent = memory.ramUsagePercent,
            batteryTempC = battery.temperatureCelsius,
            rxBytesPerSec = network.rxBytesPerSec,
            txBytesPerSec = network.txBytesPerSec
        )

        val (severity, summary) = TelemetryFormatters.computeHealthAssessment(
            battery = battery,
            memory = memory,
            thermal = thermal
        )

        return DeviceTelemetrySnapshot(
            timestampMillis = System.currentTimeMillis(),
            cpu = cpu,
            memory = memory,
            storage = storage,
            battery = battery,
            thermal = thermal,
            network = network,
            displayGpu = displayGpu,
            software = software,
            sensors = cachedSensors,
            liveSensors = liveSensors,
            history = updatedHistory,
            overallHealth = severity,
            healthSummary = summary
        )
    }

    fun observeLiveSensors(): Flow<LiveSensorValues> = sensorCollector.observeLiveSensors()

    companion object {
        const val MAX_HISTORY_POINTS = 60

        fun appendHistory(
            history: TelemetryHistory,
            cpuPercent: Float,
            ramPercent: Float,
            batteryTempC: Float,
            rxBytesPerSec: Long,
            txBytesPerSec: Long,
            maxPoints: Int = MAX_HISTORY_POINTS
        ): TelemetryHistory {
            val safeCpu = if (cpuPercent.isFinite()) cpuPercent else 0f
            val safeRam = if (ramPercent.isFinite()) ramPercent else 0f
            val safeTemp = if (batteryTempC.isFinite()) batteryTempC else 0f
            return TelemetryHistory(
                cpuLoadPercent = (history.cpuLoadPercent + safeCpu).takeLast(maxPoints),
                ramUsagePercent = (history.ramUsagePercent + safeRam).takeLast(maxPoints),
                batteryTempCelsius = (history.batteryTempCelsius + safeTemp).takeLast(maxPoints),
                networkRxKbps = (history.networkRxKbps + (rxBytesPerSec.coerceAtLeast(0L) / 1024f)).takeLast(maxPoints),
                networkTxKbps = (history.networkTxKbps + (txBytesPerSec.coerceAtLeast(0L) / 1024f)).takeLast(maxPoints)
            )
        }
    }
}
