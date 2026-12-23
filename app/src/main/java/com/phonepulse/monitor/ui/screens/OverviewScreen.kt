package com.phonepulse.monitor.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phonepulse.monitor.data.model.SamplingInterval
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.HealthStatusBanner
import com.phonepulse.monitor.ui.components.SparklineMetricCard
import com.phonepulse.monitor.ui.components.SpecRow
import com.phonepulse.monitor.ui.components.TelemetrySectionCard
import com.phonepulse.monitor.ui.components.UsageProgressBar
import com.phonepulse.monitor.ui.components.thresholdColor
import com.phonepulse.monitor.ui.theme.PulseColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OverviewScreen(
    uiState: TelemetryUiState,
    onSelectInterval: (SamplingInterval) -> Unit,
    onRefreshNow: () -> Unit,
    onRunCpuPulse: () -> Unit,
    onExportReport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snap = uiState.snapshot
    val cpuPercent = snap.cpu.systemCpuUsagePercent ?: snap.cpu.appCpuUsagePercent
    val timeText = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(snap.timestampMillis))

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            HealthStatusBanner(
                severity = snap.overallHealth,
                summary = snap.healthSummary
            )
        }

        item {
            TelemetrySectionCard(
                title = "${snap.software.deviceBrand} ${snap.software.model}".trim(),
                icon = Icons.Rounded.PhoneAndroid,
                badgeText = "Android ${snap.software.androidVersion} (API ${snap.software.apiLevel})",
                badgeColor = MaterialTheme.colorScheme.primary
            ) {
                SpecRow("SoC / Chipset", snap.cpu.socModel)
                SpecRow("GPU Renderer", snap.displayGpu.gpuRenderer)
                SpecRow(
                    "Display",
                    "${snap.displayGpu.widthPx}×${snap.displayGpu.heightPx} • ${snap.displayGpu.refreshRateHz.toInt()} Hz"
                )
                SpecRow("Last Sampled", timeText, showDivider = false)
            }
        }

        item {
            TelemetrySectionCard(
                title = "Live Sampling & Diagnostics",
                icon = Icons.Rounded.Speed,
                badgeText = if (uiState.samplingInterval == SamplingInterval.PAUSED) "PAUSED" else "LIVE",
                badgeColor = if (uiState.samplingInterval == SamplingInterval.PAUSED) {
                    PulseColors.AmberWarn
                } else {
                    PulseColors.EmeraldOk
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SamplingInterval.entries.forEach { interval ->
                        FilterChip(
                            selected = uiState.samplingInterval == interval,
                            onClick = { onSelectInterval(interval) },
                            label = { Text(interval.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRefreshNow,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text("Sample")
                    }
                    OutlinedButton(
                        onClick = onExportReport,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                        Text("Export JSON")
                    }
                }

                Button(
                    onClick = onRunCpuPulse,
                    enabled = !uiState.isCpuPulseRunning,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                    Text(
                        text = if (uiState.isCpuPulseRunning) {
                            "Running 2.5s CPU Load Probe..."
                        } else {
                            val lastScore = uiState.lastCpuPulseOpsPerSec
                            if (lastScore != null) {
                                "Run CPU Burst Check (Last: ${lastScore / 1_000_000}M ops/s)"
                            } else {
                                "Run 2.5s CPU Burst Check"
                            }
                        },
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SparklineMetricCard(
                    title = "CPU LOAD (${snap.cpu.usageSourceLabel})",
                    primaryValue = TelemetryFormatters.formatPercent(cpuPercent),
                    subtitle = "${snap.cpu.coreCount} cores • App ${TelemetryFormatters.formatPercent(snap.cpu.appCpuUsagePercent)}",
                    values = snap.history.cpuLoadPercent,
                    accentColor = PulseColors.CyanPrimary,
                    minValue = 0f,
                    maxValue = 100f,
                    modifier = Modifier.weight(1f)
                )
                SparklineMetricCard(
                    title = "RAM USAGE",
                    primaryValue = TelemetryFormatters.formatPercent(snap.memory.ramUsagePercent),
                    subtitle = "${TelemetryFormatters.formatBytes(snap.memory.usedRamBytes)} / ${TelemetryFormatters.formatBytes(snap.memory.totalRamBytes)}",
                    values = snap.history.ramUsagePercent,
                    accentColor = thresholdColor(snap.memory.ramUsagePercent),
                    minValue = 0f,
                    maxValue = 100f,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SparklineMetricCard(
                    title = "BATTERY & TEMP",
                    primaryValue = "${snap.battery.levelPercent}% • ${TelemetryFormatters.formatTemperature(snap.battery.temperatureCelsius)}",
                    subtitle = "${snap.battery.statusLabel} (${snap.battery.plugTypeLabel})",
                    values = snap.history.batteryTempCelsius,
                    accentColor = if (snap.battery.temperatureCelsius >= 40f) PulseColors.AmberWarn else PulseColors.EmeraldOk,
                    minValue = 15f,
                    maxValue = 55f,
                    modifier = Modifier.weight(1f)
                )
                SparklineMetricCard(
                    title = "NETWORK THROUGHPUT",
                    primaryValue = TelemetryFormatters.formatBytesPerSec(snap.network.rxBytesPerSec),
                    subtitle = "${snap.network.transportType} • TX ${TelemetryFormatters.formatBytesPerSec(snap.network.txBytesPerSec)}",
                    values = snap.history.networkRxKbps,
                    accentColor = PulseColors.TealAccent,
                    minValue = 0f,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            TelemetrySectionCard(
                title = "Storage & Uptime Snapshot",
                icon = Icons.Rounded.Storage
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Internal Storage Used",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${TelemetryFormatters.formatBytes(snap.storage.usedInternalBytes)} / ${TelemetryFormatters.formatBytes(snap.storage.totalInternalBytes)}",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                UsageProgressBar(
                    ratio = snap.storage.internalUsagePercent / 100f,
                    color = thresholdColor(snap.storage.internalUsagePercent)
                )
                SpecRow("System Uptime", TelemetryFormatters.formatDuration(snap.software.elapsedRealtimeMillis))
                SpecRow("Deep Sleep", TelemetryFormatters.formatDuration(snap.software.deepSleepMillis))
                SpecRow("Thermal Status", snap.thermal.androidThermalStatusLabel)
                SpecRow("Hardware Sensors", "${snap.sensors.size} detected", showDivider = false)
            }
        }
    }
}
