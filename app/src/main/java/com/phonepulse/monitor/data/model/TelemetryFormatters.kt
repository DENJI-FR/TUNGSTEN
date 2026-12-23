package com.phonepulse.monitor.data.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object TelemetryFormatters {

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "N/A"
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unitIndex = -1
        while (value >= 1024.0 && unitIndex < units.lastIndex) {
            value /= 1024.0
            unitIndex++
        }
        return if (value >= 100.0) {
            String.format(Locale.US, "%.0f %s", value, units[unitIndex])
        } else if (value >= 10.0) {
            String.format(Locale.US, "%.1f %s", value, units[unitIndex])
        } else {
            String.format(Locale.US, "%.2f %s", value, units[unitIndex])
        }
    }

    fun formatBytesPerSec(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatDuration(millis: Long): String {
        if (millis <= 0L) return "0m"
        val totalSeconds = millis / 1000L
        val days = totalSeconds / 86400L
        val hours = (totalSeconds % 86400L) / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return buildString {
            if (days > 0) append("${days}d ")
            if (hours > 0 || days > 0) append("${hours}h ")
            append("${minutes}m ")
            append("${seconds}s")
        }.trim()
    }

    fun formatFrequencyKhz(khz: Long?): String {
        if (khz == null || khz <= 0L) return "—"
        return if (khz >= 1_000_000L) {
            String.format(Locale.US, "%.2f GHz", khz / 1_000_000.0)
        } else {
            String.format(Locale.US, "%d MHz", khz / 1000L)
        }
    }

    fun formatTemperature(celsius: Float): String {
        return String.format(Locale.US, "%.1f°C", celsius)
    }

    fun formatCurrentMa(microAmps: Long?): String {
        if (microAmps == null) return "N/A"
        val ma = microAmps / 1000.0
        // Some OEMs report positive for charging and negative for discharging, or vice versa.
        return if (abs(ma) >= 1000.0) {
            String.format(Locale.US, "%+.2f A", ma / 1000.0)
        } else {
            String.format(Locale.US, "%+.0f mA", ma)
        }
    }

    fun formatPowerWatts(watts: Float?): String {
        if (watts == null) return "N/A"
        return String.format(Locale.US, "%.2f W", watts)
    }

    fun formatPercent(value: Float?): String {
        if (value == null) return "N/A"
        return "${value.coerceIn(0f, 100f).roundToInt()}%"
    }

    fun computeHealthAssessment(
        battery: BatteryStats,
        memory: MemoryStats,
        thermal: ThermalStats
    ): Pair<HealthSeverity, String> {
        val issues = mutableListOf<String>()
        var severity = HealthSeverity.OPTIMAL

        if (thermal.androidThermalStatusCode >= 4) {
            severity = HealthSeverity.CRITICAL
            issues += "Thermal ${thermal.androidThermalStatusLabel}"
        } else if (thermal.androidThermalStatusCode >= 2 || battery.temperatureCelsius >= 43f) {
            severity = maxSeverity(severity, HealthSeverity.WARNING)
            issues += "Elevated temperature (${formatTemperature(battery.temperatureCelsius)})"
        } else if (thermal.androidThermalStatusCode == 1 || battery.temperatureCelsius >= 38f) {
            severity = maxSeverity(severity, HealthSeverity.ELEVATED)
            issues += "Warm (${formatTemperature(battery.temperatureCelsius)})"
        }

        if (memory.isLowMemory || memory.ramUsagePercent >= 92f) {
            severity = maxSeverity(severity, HealthSeverity.WARNING)
            issues += "High RAM pressure (${formatPercent(memory.ramUsagePercent)})"
        } else if (memory.ramUsagePercent >= 82f) {
            severity = maxSeverity(severity, HealthSeverity.ELEVATED)
            issues += "RAM usage ${formatPercent(memory.ramUsagePercent)}"
        }

        if (battery.levelPercent in 1..15 && !battery.isCharging) {
            severity = maxSeverity(severity, HealthSeverity.WARNING)
            issues += "Low battery (${battery.levelPercent}%)"
        }

        val summary = if (issues.isEmpty()) {
            "All subsystems operating normally"
        } else {
            issues.joinToString(" • ")
        }
        return severity to summary
    }

    private fun maxSeverity(a: HealthSeverity, b: HealthSeverity): HealthSeverity {
        return if (a.ordinal >= b.ordinal) a else b
    }
}
