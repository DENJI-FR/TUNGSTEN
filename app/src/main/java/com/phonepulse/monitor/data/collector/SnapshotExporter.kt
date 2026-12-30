package com.phonepulse.monitor.data.collector

import com.phonepulse.monitor.battery.BatteryHealthState
import com.phonepulse.monitor.data.model.DeviceTelemetrySnapshot

object SnapshotExporter {

    fun toPrettyJson(
        snapshot: DeviceTelemetrySnapshot,
        batteryHealth: BatteryHealthState? = null
    ): String {
        val sb = StringBuilder()
        sb.append("{\n")
        field(sb, 1, "timestampMillis", snapshot.timestampMillis, trailingComma = true)
        field(sb, 1, "overallHealth", snapshot.overallHealth.name, trailingComma = true)
        field(sb, 1, "healthSummary", snapshot.healthSummary, trailingComma = true)

        obj(sb, 1, "software", trailingComma = true) {
            field(sb, 2, "brand", snapshot.software.deviceBrand, true)
            field(sb, 2, "manufacturer", snapshot.software.manufacturer, true)
            field(sb, 2, "model", snapshot.software.model, true)
            field(sb, 2, "device", snapshot.software.deviceCodeName, true)
            field(sb, 2, "androidVersion", snapshot.software.androidVersion, true)
            field(sb, 2, "apiLevel", snapshot.software.apiLevel, true)
            field(sb, 2, "securityPatch", snapshot.software.securityPatch, true)
            field(sb, 2, "buildDisplay", snapshot.software.buildDisplay, true)
            field(sb, 2, "kernelVersion", snapshot.software.kernelVersion, true)
            field(sb, 2, "bootloader", snapshot.software.bootloader, true)
            field(sb, 2, "radioVersion", snapshot.software.radioVersion, true)
            field(sb, 2, "uptimeMillis", snapshot.software.uptimeMillis, true)
            field(sb, 2, "elapsedRealtimeMillis", snapshot.software.elapsedRealtimeMillis, true)
            field(sb, 2, "deepSleepMillis", snapshot.software.deepSleepMillis, true)
            field(sb, 2, "adbEnabled", snapshot.software.isAdbEnabled, true)
            field(sb, 2, "developerOptionsEnabled", snapshot.software.isDeveloperOptionsEnabled, true)
            field(sb, 2, "locale", snapshot.software.locale, true)
            field(sb, 2, "timeZone", snapshot.software.timeZone, true)
            field(sb, 2, "launchableApps", snapshot.software.launchableAppCount, false)
        }

        obj(sb, 1, "cpu", trailingComma = true) {
            field(sb, 2, "socModel", snapshot.cpu.socModel, true)
            field(sb, 2, "hardware", snapshot.cpu.hardware, true)
            field(sb, 2, "coreCount", snapshot.cpu.coreCount, true)
            field(sb, 2, "is64Bit", snapshot.cpu.is64Bit, true)
            stringList(sb, 2, "abis", snapshot.cpu.supportedAbis, true)
            field(sb, 2, "systemCpuUsagePercent", snapshot.cpu.systemCpuUsagePercent, true)
            field(sb, 2, "appCpuUsagePercent", snapshot.cpu.appCpuUsagePercent, true)
            field(sb, 2, "usageSource", snapshot.cpu.usageSourceLabel, false)
        }

        obj(sb, 1, "memory", trailingComma = true) {
            field(sb, 2, "totalRamBytes", snapshot.memory.totalRamBytes, true)
            field(sb, 2, "availableRamBytes", snapshot.memory.availableRamBytes, true)
            field(sb, 2, "usedRamBytes", snapshot.memory.usedRamBytes, true)
            field(sb, 2, "ramUsagePercent", snapshot.memory.ramUsagePercent, true)
            field(sb, 2, "isLowMemory", snapshot.memory.isLowMemory, false)
        }

        obj(sb, 1, "storage", trailingComma = true) {
            field(sb, 2, "totalInternalBytes", snapshot.storage.totalInternalBytes, true)
            field(sb, 2, "availableInternalBytes", snapshot.storage.availableInternalBytes, true)
            field(sb, 2, "usedInternalBytes", snapshot.storage.usedInternalBytes, true)
            field(sb, 2, "internalUsagePercent", snapshot.storage.internalUsagePercent, false)
        }

        obj(sb, 1, "battery", trailingComma = true) {
            field(sb, 2, "levelPercent", snapshot.battery.levelPercent, true)
            field(sb, 2, "status", snapshot.battery.statusLabel, true)
            field(sb, 2, "plugType", snapshot.battery.plugTypeLabel, true)
            field(sb, 2, "health", snapshot.battery.healthLabel, true)
            field(sb, 2, "temperatureCelsius", snapshot.battery.temperatureCelsius, true)
            field(sb, 2, "voltageMillivolts", snapshot.battery.voltageMillivolts, true)
            field(sb, 2, "currentNowMicroAmps", snapshot.battery.currentNowMicroAmps, true)
            field(sb, 2, "estimatedPowerWatts", snapshot.battery.estimatedPowerWatts, true)
            field(sb, 2, "cycleCount", batteryHealth?.cycleCount ?: snapshot.battery.cycleCount, batteryHealth != null)
            if (batteryHealth != null) {
                field(sb, 2, "estimatedHealthPercent", batteryHealth.healthPercent, true)
                field(sb, 2, "measuredCapacityMah", batteryHealth.measuredCapacityMah, true)
                field(sb, 2, "designCapacityMah", batteryHealth.designCapacityMah, true)
                field(sb, 2, "healthConfidence", batteryHealth.confidenceLabel, true)
                field(sb, 2, "healthStatusTier", batteryHealth.statusTierLabel, false)
            }
        }

        obj(sb, 1, "thermal", trailingComma = true) {
            field(sb, 2, "status", snapshot.thermal.androidThermalStatusLabel, true)
            field(sb, 2, "headroom", snapshot.thermal.thermalHeadroom, true)
            field(sb, 2, "peakZoneCelsius", snapshot.thermal.peakZoneCelsius, true)
            field(sb, 2, "zoneCount", snapshot.thermal.thermalZones.size, false)
        }

        obj(sb, 1, "network", trailingComma = true) {
            field(sb, 2, "isConnected", snapshot.network.isConnected, true)
            field(sb, 2, "transportType", snapshot.network.transportType, true)
            field(sb, 2, "isMetered", snapshot.network.isMetered, true)
            field(sb, 2, "isValidated", snapshot.network.isValidated, true)
            field(sb, 2, "isVpnActive", snapshot.network.isVpnActive, true)
            field(sb, 2, "rxBytesPerSec", snapshot.network.rxBytesPerSec, true)
            field(sb, 2, "txBytesPerSec", snapshot.network.txBytesPerSec, true)
            field(sb, 2, "wifiRssiDbm", snapshot.network.wifiRssiDbm, true)
            field(sb, 2, "wifiLinkSpeedMbps", snapshot.network.wifiLinkSpeedMbps, true)
            field(sb, 2, "cellularCarrier", snapshot.network.cellularCarrier, true)
            field(sb, 2, "cellularNetworkType", snapshot.network.cellularNetworkType, false)
        }

        obj(sb, 1, "displayGpu", trailingComma = true) {
            field(sb, 2, "resolutionPx", "${snapshot.displayGpu.widthPx}x${snapshot.displayGpu.heightPx}", true)
            field(sb, 2, "densityDpi", snapshot.displayGpu.densityDpi, true)
            field(sb, 2, "refreshRateHz", snapshot.displayGpu.refreshRateHz, true)
            field(sb, 2, "hdrSupported", snapshot.displayGpu.isHdrSupported, true)
            field(sb, 2, "gpuRenderer", snapshot.displayGpu.gpuRenderer, true)
            field(sb, 2, "gpuVendor", snapshot.displayGpu.gpuVendor, false)
        }

        field(sb, 1, "sensorCount", snapshot.sensors.size, trailingComma = false)
        sb.append("}")
        return sb.toString()
    }

    private inline fun obj(
        sb: StringBuilder,
        indent: Int,
        key: String,
        trailingComma: Boolean,
        block: () -> Unit
    ) {
        sb.append("  ".repeat(indent)).append(quote(key)).append(": {\n")
        block()
        sb.append("  ".repeat(indent)).append("}")
        if (trailingComma) sb.append(",")
        sb.append("\n")
    }

    private fun stringList(
        sb: StringBuilder,
        indent: Int,
        key: String,
        items: List<String>,
        trailingComma: Boolean
    ) {
        val joined = items.joinToString(", ") { quote(it) }
        sb.append("  ".repeat(indent)).append(quote(key)).append(": [").append(joined).append("]")
        if (trailingComma) sb.append(",")
        sb.append("\n")
    }

    private fun field(
        sb: StringBuilder,
        indent: Int,
        key: String,
        value: Any?,
        trailingComma: Boolean
    ) {
        val serialized = when (value) {
            null -> "null"
            is Boolean, is Int, is Long -> value.toString()
            is Float -> if (value.isNaN() || value.isInfinite()) "null" else value.toString()
            is Double -> if (value.isNaN() || value.isInfinite()) "null" else value.toString()
            else -> quote(value.toString())
        }
        sb.append("  ".repeat(indent)).append(quote(key)).append(": ").append(serialized)
        if (trailingComma) sb.append(",")
        sb.append("\n")
    }

    private fun quote(text: String): String {
        val out = StringBuilder(text.length + 2)
        out.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20) {
                    out.append(String.format("\\u%04x", ch.code))
                } else {
                    out.append(ch)
                }
            }
        }
        out.append('"')
        return out.toString()
    }
}
