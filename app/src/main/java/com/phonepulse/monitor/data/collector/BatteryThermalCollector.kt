package com.phonepulse.monitor.data.collector

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.phonepulse.monitor.data.model.BatteryStats
import com.phonepulse.monitor.data.model.ThermalStats
import com.phonepulse.monitor.data.model.ThermalZoneInfo
import java.io.File
import kotlin.math.abs

class BatteryThermalCollector(context: Context) {

    private val appContext = context.applicationContext
    private val batteryManager =
        appContext.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    private val powerManager =
        appContext.getSystemService(Context.POWER_SERVICE) as PowerManager

    fun collectBattery(): BatteryStats {
        val intent = try {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        }

        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) {
            ((level * 100f) / scale).toInt().coerceIn(0, 100)
        } else {
            try {
                batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
            } catch (_: Throwable) {
                0
            }
        }

        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val statusLabel = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "Unknown"
        }

        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val plugLabel = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC Adapter"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
            else -> "On Battery"
        }

        val health = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
            ?: BatteryManager.BATTERY_HEALTH_UNKNOWN
        val healthLabel = when (health) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
            else -> "Unknown"
        }

        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Unknown"

        val currentNowUa = readBatteryLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val currentAvgUa = readBatteryLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
        val chargeCounterUah = readBatteryLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
        val energyCounterNwh = readBatteryLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER)

        val watts = if (currentNowUa != null && voltageMv > 0) {
            (abs(currentNowUa / 1_000_000.0) * (voltageMv / 1000.0)).toFloat()
        } else null

        val cycleCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            intent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it >= 0 }
        } else null

        return BatteryStats(
            levelPercent = pct,
            statusLabel = statusLabel,
            isCharging = isCharging,
            plugTypeLabel = plugLabel,
            healthLabel = healthLabel,
            temperatureCelsius = tempC,
            voltageMillivolts = voltageMv,
            technology = tech,
            currentNowMicroAmps = currentNowUa,
            currentAverageMicroAmps = currentAvgUa,
            chargeCounterMicroAmpHours = chargeCounterUah,
            energyCounterNanoWattHours = energyCounterNwh,
            estimatedPowerWatts = watts,
            cycleCount = cycleCount
        )
    }

    fun collectThermal(): ThermalStats {
        val statusCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                powerManager.currentThermalStatus
            } catch (_: Throwable) {
                -1
            }
        } else -1

        val statusLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (statusCode) {
                PowerManager.THERMAL_STATUS_NONE -> "Nominal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "Severe"
                PowerManager.THERMAL_STATUS_CRITICAL -> "Critical"
                PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency"
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Shutdown"
                else -> "Unknown"
            }
        } else {
            "API 29+ Required"
        }

        val headroom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                powerManager.getThermalHeadroom(10).takeIf { !it.isNaN() && it >= 0f }
            } catch (_: Throwable) {
                null
            }
        } else null

        val zones = readThermalZones()
        val peak = zones.maxOfOrNull { it.temperatureCelsius }

        return ThermalStats(
            androidThermalStatusCode = statusCode,
            androidThermalStatusLabel = statusLabel,
            thermalHeadroom = headroom,
            thermalZones = zones,
            peakZoneCelsius = peak
        )
    }

    private fun readBatteryLongProperty(id: Int): Long? {
        return try {
            val v = batteryManager.getLongProperty(id)
            if (v == Long.MIN_VALUE || v == Long.MAX_VALUE) null else v
        } catch (_: Throwable) {
            null
        }
    }

    private fun readThermalZones(): List<ThermalZoneInfo> {
        return try {
            val base = File("/sys/class/thermal")
            val dirs = base.listFiles { f -> f.isDirectory && f.name.startsWith("thermal_zone") }
                ?: return emptyList()
            dirs.sortedBy { it.name.removePrefix("thermal_zone").toIntOrNull() ?: 999 }
                .mapNotNull { dir ->
                    val rawTemp = File(dir, "temp").takeIf { it.canRead() }?.readText()?.trim()?.toFloatOrNull()
                        ?: return@mapNotNull null
                    val tempC = normalizeThermalZoneTemp(rawTemp) ?: return@mapNotNull null
                    val type = File(dir, "type").takeIf { it.canRead() }?.readText()?.trim()
                        ?: dir.name
                    ThermalZoneInfo(
                        name = dir.name,
                        type = type,
                        temperatureCelsius = tempC
                    )
                }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    companion object {
        fun normalizeThermalZoneTemp(rawValue: Float): Float? {
            val tempC = when {
                rawValue > 1000f -> rawValue / 1000f
                rawValue > 200f -> rawValue / 10f
                else -> rawValue
            }
            return if (tempC in -30f..150f) tempC else null
        }
    }
}
