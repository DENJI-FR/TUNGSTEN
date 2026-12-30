package com.phonepulse.monitor.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.BatteryHealthCard
import com.phonepulse.monitor.ui.components.SparklineChart
import com.phonepulse.monitor.ui.components.SpecRow
import com.phonepulse.monitor.ui.components.TelemetrySectionCard
import com.phonepulse.monitor.ui.components.UsageProgressBar
import com.phonepulse.monitor.ui.theme.PulseColors
import java.util.Locale

@Composable
fun PowerScreen(
    uiState: TelemetryUiState,
    onSetManualDesignCapacity: (Int?) -> Unit,
    onResetCalibration: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snap = uiState.snapshot
    val bat = snap.battery
    val thermal = snap.thermal

    val batteryColor = when {
        bat.levelPercent <= 15 && !bat.isCharging -> PulseColors.CoralCrit
        bat.levelPercent <= 30 && !bat.isCharging -> PulseColors.AmberWarn
        else -> PulseColors.EmeraldOk
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            BatteryHealthCard(
                state = uiState.batteryHealth,
                onSetManualDesignCapacity = onSetManualDesignCapacity,
                onResetCalibration = onResetCalibration,
                compact = false
            )
        }

        item {
            TelemetrySectionCard(
                title = "Battery Telemetry",
                icon = Icons.Rounded.BatteryChargingFull,
                badgeText = "${bat.levelPercent}% • ${bat.statusLabel}",
                badgeColor = batteryColor
            ) {
                UsageProgressBar(
                    ratio = bat.levelPercent / 100f,
                    color = batteryColor
                )
                SpecRow("Power Source", bat.plugTypeLabel)
                SpecRow("Battery Health", bat.healthLabel)
                SpecRow("Temperature", TelemetryFormatters.formatTemperature(bat.temperatureCelsius))
                SpecRow("Voltage", "${bat.voltageMillivolts} mV")
                SpecRow("Instant Current", TelemetryFormatters.formatCurrentMa(bat.currentNowMicroAmps))
                SpecRow("Average Current", TelemetryFormatters.formatCurrentMa(bat.currentAverageMicroAmps))
                SpecRow("Estimated Power Draw", TelemetryFormatters.formatPowerWatts(bat.estimatedPowerWatts))
                SpecRow(
                    "Charge Counter",
                    bat.chargeCounterMicroAmpHours?.let { "${it / 1000L} mAh" } ?: "N/A"
                )
                SpecRow(
                    "Energy Counter",
                    bat.energyCounterNanoWattHours?.let {
                        String.format(Locale.US, "%.2f Wh", it / 1_000_000_000.0)
                    } ?: "N/A"
                )
                SpecRow("Chemistry", bat.technology, showDivider = bat.cycleCount != null)
                bat.cycleCount?.let {
                    SpecRow("Cycle Count", "$it cycles", showDivider = false)
                }
            }
        }

        item {
            TelemetrySectionCard(
                title = "Thermal & Temperature Trend",
                icon = Icons.Rounded.Thermostat,
                badgeText = thermal.androidThermalStatusLabel,
                badgeColor = if (thermal.androidThermalStatusCode >= 2) {
                    PulseColors.AmberWarn
                } else {
                    PulseColors.EmeraldOk
                }
            ) {
                SparklineChart(
                    values = snap.history.batteryTempCelsius,
                    lineColor = if (bat.temperatureCelsius >= 40f) PulseColors.AmberWarn else PulseColors.CyanPrimary,
                    minValue = 15f,
                    maxValue = 55f
                )
                SpecRow("Android Thermal Status", thermal.androidThermalStatusLabel)
                SpecRow(
                    "Thermal Headroom (10s)",
                    thermal.thermalHeadroom?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A"
                )
                SpecRow(
                    "Battery Sensor Temp",
                    TelemetryFormatters.formatTemperature(bat.temperatureCelsius),
                    showDivider = thermal.thermalZones.isNotEmpty()
                )
                if (thermal.thermalZones.isEmpty()) {
                    Text(
                        text = "Kernel thermal zone files (/sys/class/thermal) are restricted on this device; using Battery & PowerManager thermal APIs.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    thermal.thermalZones.take(15).forEachIndexed { idx, zone ->
                        SpecRow(
                            label = "${zone.type} (${zone.name})",
                            value = TelemetryFormatters.formatTemperature(zone.temperatureCelsius),
                            showDivider = idx != thermal.thermalZones.take(15).lastIndex
                        )
                    }
                }
            }
        }
    }
}
