package com.phonepulse.monitor.data.collector

import android.content.Context
import com.phonepulse.monitor.data.model.DeviceTelemetrySnapshot
import com.phonepulse.monitor.data.model.HardwareSensorMetadata
import com.phonepulse.monitor.data.model.LiveSensorValues
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.data.model.TelemetryHistory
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
        sensorCollector.getAllSensors()
    }

    fun captureSnapshot(
        previousHistory: TelemetryHistory,
        liveSensors: LiveSensorValues
    ): DeviceTelemetrySnapshot {
        val cpu = cpuCollector.collect()
        val memory = memoryStorageCollector.collectMemory()
        val storage = memoryStorageCollector.collectStorage()
        val battery = batteryThermalCollector.collectBattery()
        val thermal = batteryThermalCollector.collectThermal()
        val network = networkCollector.collect()
        val displayGpu = displayGpuCollector.collect()
        val software = softwareCollector.collect()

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
            return TelemetryHistory(
                cpuLoadPercent = (history.cpuLoadPercent + cpuPercent).takeLast(maxPoints),
                ramUsagePercent = (history.ramUsagePercent + ramPercent).takeLast(maxPoints),
                batteryTempCelsius = (history.batteryTempCelsius + batteryTempC).takeLast(maxPoints),
                networkRxKbps = (history.networkRxKbps + (rxBytesPerSec / 1024f)).takeLast(maxPoints),
                networkTxKbps = (history.networkTxKbps + (txBytesPerSec / 1024f)).takeLast(maxPoints)
            )
        }
    }
}
