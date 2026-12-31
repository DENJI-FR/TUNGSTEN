package com.phonepulse.monitor.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.phonepulse.monitor.data.model.SamplingInterval
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.ui.CacheCleanerCard
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.BatteryHealthCard
import com.phonepulse.monitor.ui.components.FluidEntrance
import com.phonepulse.monitor.ui.components.FluidPulseEmblem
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OverviewScreen(
    uiState: TelemetryUiState,
    onSelectInterval: (SamplingInterval) -> Unit,
    onRefreshNow: () -> Unit,
    onRunCpuPulse: () -> Unit,
    onExportReport: () -> Unit,
    onEmblemSecretTap: () -> Unit = {},
    onSetManualDesignCapacity: (Int?) -> Unit = {},
    onResetBatteryCalibration: () -> Unit = {},
    onOpenBatteryHealth: () -> Unit = {},
    onGrantUsageAccess: () -> Unit = {},
    onRescanCaches: () -> Unit = {},
    onClearAllCachesShizuku: () -> Unit = {},
    onStartGuidedClear: () -> Unit = {},
    onAdvanceGuidedClear: () -> Unit = {},
    onFinishGuidedClear: () -> Unit = {},
    onCancelGuidedClear: () -> Unit = {},
    onRequestShizukuPermission: () -> Unit = {},
    onOpenShizukuApp: () -> Unit = {},
    onOpenCacheSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val snap = uiState.snapshot
    val cpuPercent = snap.cpu.systemCpuUsagePercent ?: snap.cpu.appCpuUsagePercent
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val timeText = timeFormatter.format(Date(snap.timestampMillis))
    var showSamplingSheet by remember { mutableStateOf(false) }

    val deviceTitle = "${snap.software.deviceBrand} ${snap.software.model}".trim()
        .ifEmpty { "Inspecting Device" }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(uiState.appearance.tileSize.spacingDp.dp)
    ) {
        item {
            FluidEntrance(index = 0) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FluidPulseEmblem(
                        loadRatio = (cpuPercent / 100f).coerceIn(0.15f, 1f),
                        isActive = uiState.samplingInterval != SamplingInterval.PAUSED,
                        isBurstRunning = uiState.isCpuPulseRunning,
                        onTap = onEmblemSecretTap
                    )
                    Text(
                        text = deviceTitle.uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (snap.software.apiLevel > 0) {
                            "ANDROID ${snap.software.androidVersion} (API ${snap.software.apiLevel}) • ${snap.cpu.socModel}"
                        } else {
                            "GATHERING LIVE TELEMETRY..."
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        item {
            FluidEntrance(index = 1) {
                HealthStatusBanner(
                    severity = snap.overallHealth,
                    summary = snap.healthSummary
                )
            }
        }

        item {
            FluidEntrance(index = 2) {
                val isNothing = uiState.appearance.designStyle == com.phonepulse.monitor.ui.theme.AppDesignStyle.NOTHING_STYLE
                val primaryAccent = MaterialTheme.colorScheme.primary
                val neutralLine = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SparklineMetricCard(
                        title = "CPU LOAD (${snap.cpu.usageSourceLabel})",
                        primaryValue = TelemetryFormatters.formatPercent(cpuPercent),
                        subtitle = "${snap.cpu.coreCount} cores • App ${TelemetryFormatters.formatPercent(snap.cpu.appCpuUsagePercent)}",
                        values = snap.history.cpuLoadPercent,
                        accentColor = if (isNothing) primaryAccent else PulseColors.CyanPrimary,
                        minValue = 0f,
                        maxValue = 100f,
                        animatedNumericPercent = cpuPercent,
                        modifier = Modifier.weight(1f)
                    )
                    SparklineMetricCard(
                        title = "RAM USAGE",
                        primaryValue = TelemetryFormatters.formatPercent(snap.memory.ramUsagePercent),
                        subtitle = "${TelemetryFormatters.formatBytes(snap.memory.usedRamBytes)} / ${TelemetryFormatters.formatBytes(snap.memory.totalRamBytes)}",
                        values = snap.history.ramUsagePercent,
                        accentColor = if (isNothing && snap.memory.ramUsagePercent < 75f) neutralLine else thresholdColor(snap.memory.ramUsagePercent),
                        minValue = 0f,
                        maxValue = 100f,
                        animatedNumericPercent = snap.memory.ramUsagePercent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            FluidEntrance(index = 3) {
                val isNothing = uiState.appearance.designStyle == com.phonepulse.monitor.ui.theme.AppDesignStyle.NOTHING_STYLE
                val neutralLine = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SparklineMetricCard(
                        title = "BATTERY & TEMP",
                        primaryValue = "${snap.battery.levelPercent}% • ${TelemetryFormatters.formatTemperature(snap.battery.temperatureCelsius)}",
                        subtitle = "${snap.battery.statusLabel} (${snap.battery.plugTypeLabel})",
                        values = snap.history.batteryTempCelsius,
                        accentColor = when {
                            snap.battery.temperatureCelsius >= 40f -> PulseColors.AmberWarn
                            isNothing -> MaterialTheme.colorScheme.primary
                            else -> PulseColors.EmeraldOk
                        },
                        minValue = 15f,
                        maxValue = 55f,
                        modifier = Modifier.weight(1f)
                    )
                    SparklineMetricCard(
                        title = "NETWORK THROUGHPUT",
                        primaryValue = TelemetryFormatters.formatBytesPerSec(snap.network.rxBytesPerSec),
                        subtitle = "${snap.network.transportType} • TX ${TelemetryFormatters.formatBytesPerSec(snap.network.txBytesPerSec)}",
                        values = snap.history.networkRxKbps,
                        accentColor = if (isNothing) neutralLine else PulseColors.TealAccent,
                        minValue = 0f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            FluidEntrance(index = 4) {
                BatteryHealthCard(
                    state = uiState.batteryHealth,
                    onSetManualDesignCapacity = onSetManualDesignCapacity,
                    onResetCalibration = onResetBatteryCalibration,
                    compact = true,
                    onCardClick = onOpenBatteryHealth
                )
            }
        }

        item {
            FluidEntrance(index = 5) {
                CacheCleanerCard(
                    state = uiState.cacheState,
                    onGrantUsageAccess = onGrantUsageAccess,
                    onRescan = onRescanCaches,
                    onClearAllShizuku = onClearAllCachesShizuku,
                    onStartGuidedSequential = onStartGuidedClear,
                    onAdvanceGuidedClear = onAdvanceGuidedClear,
                    onFinishGuidedClear = onFinishGuidedClear,
                    onCancelGuidedClear = onCancelGuidedClear,
                    onRequestShizukuPermission = onRequestShizukuPermission,
                    onOpenShizukuApp = onOpenShizukuApp,
                    onOpenSheet = onOpenCacheSheet,
                    compact = true
                )
            }
        }

        item {
            FluidEntrance(index = 5) {
                TelemetrySectionCard(
                    title = "Sampling & Diagnostics",
                    icon = Icons.Rounded.Speed,
                    badgeText = if (uiState.samplingInterval == SamplingInterval.PAUSED) "PAUSED" else uiState.samplingInterval.label,
                    badgeColor = if (uiState.samplingInterval == SamplingInterval.PAUSED) {
                        PulseColors.AmberWarn
                    } else {
                        PulseColors.EmeraldOk
                    },
                    onClick = { showSamplingSheet = true }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRefreshNow,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            Text("Sample", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onExportReport,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            Text("Export", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showSamplingSheet = true },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            Text("Rate", maxLines = 1)
                        }
                    }

                    Button(
                        onClick = onRunCpuPulse,
                        enabled = !uiState.isCpuPulseRunning,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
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
                                    "CPU Burst Check (${lastScore / 1_000_000}M ops/s)"
                                } else {
                                    "Run 2.5s CPU Burst Check"
                                }
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        item {
            FluidEntrance(index = 6) {
                TelemetrySectionCard(
                    title = "Device & Storage Snapshot",
                    icon = Icons.Rounded.Storage,
                    badgeText = timeText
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
                    SpecRow("GPU Renderer", snap.displayGpu.gpuRenderer)
                    SpecRow(
                        "Display",
                        "${snap.displayGpu.widthPx}×${snap.displayGpu.heightPx} • ${snap.displayGpu.refreshRateHz.toInt()} Hz"
                    )
                    SpecRow("System Uptime", TelemetryFormatters.formatDuration(snap.software.elapsedRealtimeMillis))
                    SpecRow("Deep Sleep", TelemetryFormatters.formatDuration(snap.software.deepSleepMillis))
                    SpecRow("Thermal Status", snap.thermal.androidThermalStatusLabel)
                    SpecRow("Hardware Sensors", "${snap.sensors.size} detected", showDivider = false)
                }
            }
        }
    }

    if (showSamplingSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSamplingSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        text = "Select sampling rate",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))

                SamplingInterval.entries.forEach { interval ->
                    val selected = uiState.samplingInterval == interval
                    val bgColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        animationSpec = tween(220),
                        label = "sheet_row_bg"
                    )
                    val subtitle = when (interval) {
                        SamplingInterval.FAST -> "High-frequency 500 ms telemetry"
                        SamplingInterval.NORMAL -> "Balanced 1 s live updates"
                        SamplingInterval.RELAXED -> "Battery-friendly 2 s updates"
                        SamplingInterval.PAUSED -> "Freeze graphs for inspection"
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectInterval(interval)
                                showSamplingSheet = false
                            },
                        shape = RoundedCornerShape(18.dp),
                        color = bgColor,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = if (selected) 0.8f else 0.35f)
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = interval.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
