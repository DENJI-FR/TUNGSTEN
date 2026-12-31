package com.phonepulse.monitor.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.ui.CacheCleanerCard
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.SparklineChart
import com.phonepulse.monitor.ui.components.SpecRow
import com.phonepulse.monitor.ui.components.TelemetrySectionCard
import com.phonepulse.monitor.ui.components.UsageProgressBar
import com.phonepulse.monitor.ui.components.thresholdColor
import com.phonepulse.monitor.ui.theme.PulseColors

@Composable
fun HardwareScreen(
    uiState: TelemetryUiState,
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
    val cpu = snap.cpu
    val mem = snap.memory
    val storage = snap.storage
    val display = snap.displayGpu

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TelemetrySectionCard(
                title = "Processor & Architecture",
                icon = Icons.Rounded.DeveloperBoard,
                badgeText = if (cpu.is64Bit) "64-bit" else "32-bit"
            ) {
                SpecRow("SoC Model", cpu.socModel)
                SpecRow("Hardware / Board", "${cpu.hardware} / ${cpu.board}")
                SpecRow("CPU Cores", "${cpu.coreCount} logical cores")
                SpecRow("Supported ABIs", cpu.supportedAbis.joinToString(", ").ifEmpty { "Unknown" })
                if (!cpu.bogoMips.isNullOrBlank()) {
                    SpecRow("BogoMIPS", cpu.bogoMips)
                }
                SpecRow(
                    "System Load (${cpu.usageSourceLabel})",
                    TelemetryFormatters.formatPercent(cpu.systemCpuUsagePercent ?: cpu.appCpuUsagePercent)
                )
                SpecRow(
                    "Tungsten Process CPU",
                    TelemetryFormatters.formatPercent(cpu.appCpuUsagePercent),
                    showDivider = false
                )
                SparklineChart(
                    values = snap.history.cpuLoadPercent,
                    lineColor = MaterialTheme.colorScheme.primary,
                    minValue = 0f,
                    maxValue = 100f
                )
            }
        }

        item {
            TelemetrySectionCard(
                title = "Per-Core Frequencies",
                icon = Icons.Rounded.DeveloperBoard,
                badgeText = "${cpu.cores.count { it.currentFreqKhz != null }}/${cpu.coreCount} readable"
            ) {
                val anyReadable = cpu.cores.any { it.currentFreqKhz != null || it.maxFreqKhz != null }
                if (!anyReadable) {
                    Text(
                        text = "Per-core sysfs frequency nodes (/sys/devices/system/cpu/cpu*/cpufreq) are restricted by SELinux on this Android build.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    cpu.cores.forEach { core ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Core ${core.coreIndex}" + (core.governor?.let { " ($it)" } ?: ""),
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "${TelemetryFormatters.formatFrequencyKhz(core.currentFreqKhz)} / ${TelemetryFormatters.formatFrequencyKhz(core.maxFreqKhz)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            UsageProgressBar(
                                ratio = core.utilizationRatio ?: 0f,
                                color = PulseColors.CyanPrimary
                            )
                        }
                    }
                }
            }
        }

        item {
            TelemetrySectionCard(
                title = "Memory & Heap",
                icon = Icons.Rounded.Memory,
                badgeText = TelemetryFormatters.formatPercent(mem.ramUsagePercent),
                badgeColor = thresholdColor(mem.ramUsagePercent)
            ) {
                UsageProgressBar(
                    ratio = mem.ramUsagePercent / 100f,
                    color = thresholdColor(mem.ramUsagePercent)
                )
                SparklineChart(
                    values = snap.history.ramUsagePercent,
                    lineColor = thresholdColor(mem.ramUsagePercent),
                    minValue = 0f,
                    maxValue = 100f
                )
                SpecRow("Total Physical RAM", TelemetryFormatters.formatBytes(mem.totalRamBytes))
                SpecRow("Used RAM", TelemetryFormatters.formatBytes(mem.usedRamBytes))
                SpecRow("Available RAM", TelemetryFormatters.formatBytes(mem.availableRamBytes))
                SpecRow("Low Memory State", if (mem.isLowMemory) "LOW MEMORY" else "Normal")
                SpecRow("Low RAM Threshold", TelemetryFormatters.formatBytes(mem.lowMemoryThresholdBytes))
                SpecRow("App Memory Class", "${mem.memoryClassMb} MB (Large: ${mem.largeMemoryClassMb} MB)")
                SpecRow(
                    "App JVM Heap",
                    "${TelemetryFormatters.formatBytes(mem.jvmUsedBytes)} / ${TelemetryFormatters.formatBytes(mem.jvmMaxBytes)}"
                )
                SpecRow(
                    "App Native Heap",
                    "${TelemetryFormatters.formatBytes(mem.nativeHeapAllocatedBytes)} / ${TelemetryFormatters.formatBytes(mem.nativeHeapSizeBytes)}",
                    showDivider = mem.cachedBytes != null || mem.swapTotalBytes != null
                )
                mem.cachedBytes?.let {
                    SpecRow("Kernel Page Cache", TelemetryFormatters.formatBytes(it), showDivider = mem.swapTotalBytes != null)
                }
                if (mem.swapTotalBytes != null && mem.swapFreeBytes != null) {
                    SpecRow(
                        "Swap / ZRAM",
                        "${TelemetryFormatters.formatBytes(mem.swapTotalBytes - mem.swapFreeBytes)} / ${TelemetryFormatters.formatBytes(mem.swapTotalBytes)}",
                        showDivider = false
                    )
                }
            }
        }

        item {
            TelemetrySectionCard(
                title = "Storage Partitions",
                icon = Icons.Rounded.Storage,
                badgeText = "${storage.partitions.size} mounted"
            ) {
                storage.partitions.forEachIndexed { idx, part ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${part.name} (${part.path})",
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = TelemetryFormatters.formatPercent(part.usagePercent),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        UsageProgressBar(
                            ratio = part.usagePercent / 100f,
                            color = thresholdColor(part.usagePercent)
                        )
                        SpecRow(
                            label = "Used / Total",
                            value = "${TelemetryFormatters.formatBytes(part.usedBytes)} / ${TelemetryFormatters.formatBytes(part.totalBytes)} (${TelemetryFormatters.formatBytes(part.availableBytes)} free)",
                            showDivider = idx != storage.partitions.lastIndex
                        )
                    }
                }
            }
        }

        item {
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
                compact = false
            )
        }

        item {
            TelemetrySectionCard(
                title = "Display & GPU",
                icon = Icons.Rounded.Smartphone,
                badgeText = "${display.refreshRateHz.toInt()} Hz"
            ) {
                SpecRow("GPU Renderer", display.gpuRenderer)
                SpecRow("GPU Vendor", display.gpuVendor)
                SpecRow("OpenGL ES", display.gpuVersion)
                SpecRow("Resolution (px)", "${display.widthPx} × ${display.heightPx}")
                SpecRow("Logical Size (dp)", "${display.widthDp} × ${display.heightDp}")
                SpecRow("Density", "${display.densityDpi} dpi (${display.densityScale}x)")
                SpecRow(
                    "Supported Refresh Rates",
                    display.supportedRefreshRatesHz.joinToString(", ") { "${it.toInt()} Hz" }
                )
                SpecRow(
                    "HDR Support",
                    if (display.isHdrSupported) display.hdrTypes.joinToString(", ") else "SDR"
                )
                SpecRow("Wide Color Gamut", if (display.isWideColorGamut) "Supported" else "Standard")
                SpecRow(
                    "Screen Brightness",
                    display.brightnessPercent?.let { "$it%" } ?: "Auto / Restricted",
                    showDivider = false
                )
            }
        }
    }
}
