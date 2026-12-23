package com.phonepulse.monitor.data.model

enum class SamplingInterval(val label: String, val millis: Long) {
    FAST("0.5s", 500L),
    NORMAL("1s", 1000L),
    RELAXED("2s", 2000L),
    PAUSED("Paused", 0L)
}

enum class HealthSeverity {
    OPTIMAL,
    ELEVATED,
    WARNING,
    CRITICAL
}

data class CpuCoreInfo(
    val coreIndex: Int,
    val currentFreqKhz: Long?,
    val minFreqKhz: Long?,
    val maxFreqKhz: Long?,
    val governor: String?
) {
    val utilizationRatio: Float?
        get() {
            val cur = currentFreqKhz ?: return null
            val max = maxFreqKhz ?: return null
            val min = minFreqKhz ?: 0L
            if (max <= min) return null
            return ((cur - min).toFloat() / (max - min).toFloat()).coerceIn(0f, 1f)
        }
}

data class CpuStats(
    val socModel: String = "Unknown",
    val hardware: String = "Unknown",
    val board: String = "Unknown",
    val coreCount: Int = 0,
    val supportedAbis: List<String> = emptyList(),
    val is64Bit: Boolean = false,
    val systemCpuUsagePercent: Float? = null,
    val appCpuUsagePercent: Float = 0f,
    val usageSourceLabel: String = "Process CPU",
    val cores: List<CpuCoreInfo> = emptyList(),
    val bogoMips: String? = null
)

data class MemoryStats(
    val totalRamBytes: Long = 0L,
    val availableRamBytes: Long = 0L,
    val usedRamBytes: Long = 0L,
    val ramUsagePercent: Float = 0f,
    val lowMemoryThresholdBytes: Long = 0L,
    val isLowMemory: Boolean = false,
    val memoryClassMb: Int = 0,
    val largeMemoryClassMb: Int = 0,
    val jvmUsedBytes: Long = 0L,
    val jvmMaxBytes: Long = 0L,
    val nativeHeapAllocatedBytes: Long = 0L,
    val nativeHeapSizeBytes: Long = 0L,
    val cachedBytes: Long? = null,
    val swapTotalBytes: Long? = null,
    val swapFreeBytes: Long? = null
)

data class StoragePartition(
    val name: String,
    val path: String,
    val totalBytes: Long,
    val availableBytes: Long,
    val usedBytes: Long,
    val usagePercent: Float
)

data class StorageStats(
    val partitions: List<StoragePartition> = emptyList(),
    val totalInternalBytes: Long = 0L,
    val availableInternalBytes: Long = 0L,
    val usedInternalBytes: Long = 0L,
    val internalUsagePercent: Float = 0f
)

data class BatteryStats(
    val levelPercent: Int = 0,
    val statusLabel: String = "Unknown",
    val isCharging: Boolean = false,
    val plugTypeLabel: String = "Battery",
    val healthLabel: String = "Unknown",
    val temperatureCelsius: Float = 0f,
    val voltageMillivolts: Int = 0,
    val technology: String = "Unknown",
    val currentNowMicroAmps: Long? = null,
    val currentAverageMicroAmps: Long? = null,
    val chargeCounterMicroAmpHours: Long? = null,
    val energyCounterNanoWattHours: Long? = null,
    val estimatedPowerWatts: Float? = null,
    val cycleCount: Int? = null
)

data class ThermalZoneInfo(
    val name: String,
    val type: String,
    val temperatureCelsius: Float
)

data class ThermalStats(
    val androidThermalStatusCode: Int = -1,
    val androidThermalStatusLabel: String = "Unavailable",
    val thermalHeadroom: Float? = null,
    val thermalZones: List<ThermalZoneInfo> = emptyList(),
    val peakZoneCelsius: Float? = null
)

data class NetworkStats(
    val isConnected: Boolean = false,
    val transportType: String = "Offline",
    val isMetered: Boolean = false,
    val isValidated: Boolean = false,
    val isVpnActive: Boolean = false,
    val downstreamBandwidthKbps: Int = 0,
    val upstreamBandwidthKbps: Int = 0,
    val rxBytesPerSec: Long = 0L,
    val txBytesPerSec: Long = 0L,
    val totalSessionRxBytes: Long = 0L,
    val totalSessionTxBytes: Long = 0L,
    val wifiSsid: String? = null,
    val wifiRssiDbm: Int? = null,
    val wifiLinkSpeedMbps: Int? = null,
    val wifiFrequencyMhz: Int? = null,
    val wifiStandardLabel: String? = null,
    val cellularCarrier: String? = null,
    val cellularNetworkType: String? = null,
    val simStateLabel: String? = null,
    val cellularSignalLevel: Int? = null
)

data class DisplayGpuStats(
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val widthDp: Int = 0,
    val heightDp: Int = 0,
    val densityDpi: Int = 0,
    val densityScale: Float = 1f,
    val refreshRateHz: Float = 60f,
    val supportedRefreshRatesHz: List<Float> = emptyList(),
    val isHdrSupported: Boolean = false,
    val hdrTypes: List<String> = emptyList(),
    val isWideColorGamut: Boolean = false,
    val brightnessPercent: Int? = null,
    val isScreenInteractive: Boolean = true,
    val gpuRenderer: String = "Detecting...",
    val gpuVendor: String = "Detecting...",
    val gpuVersion: String = "Detecting..."
)

data class SoftwareStats(
    val deviceBrand: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val deviceCodeName: String = "",
    val product: String = "",
    val androidVersion: String = "",
    val apiLevel: Int = 0,
    val securityPatch: String = "",
    val buildDisplay: String = "",
    val buildType: String = "",
    val buildTags: String = "",
    val fingerprint: String = "",
    val bootloader: String = "",
    val radioVersion: String = "",
    val kernelVersion: String = "",
    val vmVersion: String = "",
    val uptimeMillis: Long = 0L,
    val elapsedRealtimeMillis: Long = 0L,
    val deepSleepMillis: Long = 0L,
    val isAdbEnabled: Boolean = false,
    val isDeveloperOptionsEnabled: Boolean = false,
    val locale: String = "",
    val timeZone: String = "",
    val launchableAppCount: Int = 0,
    val systemAppCount: Int = 0,
    val userAppCount: Int = 0,
    val totalInstalledCount: Int = 0
)

data class HardwareSensorMetadata(
    val name: String,
    val vendor: String,
    val type: Int,
    val typeName: String,
    val maxRange: Float,
    val resolution: Float,
    val powerMa: Float,
    val minDelayUs: Int,
    val isWakeUpSensor: Boolean
)

data class LiveSensorValues(
    val accelerometer: Triple<Float, Float, Float>? = null,
    val gyroscope: Triple<Float, Float, Float>? = null,
    val magnetometer: Triple<Float, Float, Float>? = null,
    val lightLux: Float? = null,
    val pressureHpa: Float? = null,
    val proximityCm: Float? = null,
    val proximityMaxRange: Float? = null
)

data class TelemetryHistory(
    val cpuLoadPercent: List<Float> = emptyList(),
    val ramUsagePercent: List<Float> = emptyList(),
    val batteryTempCelsius: List<Float> = emptyList(),
    val networkRxKbps: List<Float> = emptyList(),
    val networkTxKbps: List<Float> = emptyList()
)

data class DeviceTelemetrySnapshot(
    val timestampMillis: Long = System.currentTimeMillis(),
    val cpu: CpuStats = CpuStats(),
    val memory: MemoryStats = MemoryStats(),
    val storage: StorageStats = StorageStats(),
    val battery: BatteryStats = BatteryStats(),
    val thermal: ThermalStats = ThermalStats(),
    val network: NetworkStats = NetworkStats(),
    val displayGpu: DisplayGpuStats = DisplayGpuStats(),
    val software: SoftwareStats = SoftwareStats(),
    val sensors: List<HardwareSensorMetadata> = emptyList(),
    val liveSensors: LiveSensorValues = LiveSensorValues(),
    val history: TelemetryHistory = TelemetryHistory(),
    val overallHealth: HealthSeverity = HealthSeverity.OPTIMAL,
    val healthSummary: String = "Initializing telemetry..."
)
