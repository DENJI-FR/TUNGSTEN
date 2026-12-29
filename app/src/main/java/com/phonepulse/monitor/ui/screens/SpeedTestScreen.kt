package com.phonepulse.monitor.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.data.speedtest.SpeedTestConfig
import com.phonepulse.monitor.data.speedtest.SpeedTestEngine
import com.phonepulse.monitor.data.speedtest.SpeedTestMode
import com.phonepulse.monitor.data.speedtest.SpeedTestPhase
import com.phonepulse.monitor.data.speedtest.SpeedTestServerPreset
import com.phonepulse.monitor.data.speedtest.SpeedUnit
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.FluidEntrance
import com.phonepulse.monitor.ui.components.SparklineChart
import com.phonepulse.monitor.ui.components.SpecRow
import com.phonepulse.monitor.ui.components.StatusBadge
import com.phonepulse.monitor.ui.components.TelemetrySectionCard
import com.phonepulse.monitor.ui.theme.FluidMotion
import com.phonepulse.monitor.ui.theme.PulseColors
import com.phonepulse.monitor.ui.theme.TabularNumberStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeedTestScreen(
    uiState: TelemetryUiState,
    onUpdateConfig: ((SpeedTestConfig) -> SpeedTestConfig) -> Unit,
    onStartTest: () -> Unit,
    onStopTest: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val live = uiState.speedTestLive
    val cfg = uiState.speedTestConfig
    var showCustomizeSheet by remember { mutableStateOf(false) }

    val displayMbps = when (live.phase) {
        SpeedTestPhase.DOWNLOAD -> live.currentSpeedMbps
        SpeedTestPhase.UPLOAD -> live.currentSpeedMbps
        SpeedTestPhase.COMPLETE -> live.downloadMbps ?: live.uploadMbps ?: 0f
        else -> 0f
    }

    val gaugeAccent by animateColorAsState(
        targetValue = when (live.phase) {
            SpeedTestPhase.PING -> PulseColors.AmberWarn
            SpeedTestPhase.DOWNLOAD -> PulseColors.CyanPrimary
            SpeedTestPhase.UPLOAD -> PulseColors.TealAccent
            SpeedTestPhase.ERROR -> PulseColors.CoralCrit
            else -> PulseColors.EmeraldOk
        },
        animationSpec = tween(350),
        label = "gauge_accent"
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FluidEntrance(index = 0) {
                TelemetrySectionCard(
                    title = "Internet Speedtest",
                    icon = Icons.Rounded.Speed,
                    badgeText = live.phase.label,
                    badgeColor = gaugeAccent
                ) {
                    val appearance = com.phonepulse.monitor.ui.theme.LocalAppearance.current
                    val isNothing = appearance.designStyle == com.phonepulse.monitor.ui.theme.AppDesignStyle.NOTHING_STYLE
                    val primaryGaugeAccent = if (isNothing && live.phase == SpeedTestPhase.IDLE) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        gaugeAccent
                    }

                    if (isNothing) {
                        com.phonepulse.monitor.ui.components.NothingDotArcGauge(
                            speedMbps = displayMbps,
                            unit = cfg.unit,
                            accentColor = primaryGaugeAccent,
                            subtitle = "${cfg.serverPreset.displayName} • ${cfg.parallelThreads} streams"
                        )
                        if (live.isRunning) {
                            com.phonepulse.monitor.ui.components.NothingDotBar(
                                ratio = live.progress.coerceIn(0f, 1f),
                                activeColor = primaryGaugeAccent
                            )
                        }
                    } else {
                        SpeedometerArcGauge(
                            speedMbps = displayMbps,
                            unit = cfg.unit,
                            accentColor = gaugeAccent,
                            subtitle = "${cfg.serverPreset.displayName} • ${cfg.parallelThreads} streams"
                        )
                        if (live.isRunning) {
                            LinearProgressIndicator(
                                progress = { live.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = gaugeAccent,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }

                    if (!live.errorMessage.isNullOrBlank()) {
                        Text(
                            text = live.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = PulseColors.CoralCrit
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { if (live.isRunning) onStopTest() else onStartTest() },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1.3f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (live.isRunning) {
                                    PulseColors.CoralCrit
                                } else if (isNothing) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                                contentColor = if (live.isRunning) {
                                    Color.White
                                } else if (isNothing) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                }
                            )
                        ) {
                            Icon(
                                imageVector = if (live.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text(
                                text = if (live.isRunning) "Stop Test" else "Start Speedtest",
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        OutlinedButton(
                            onClick = { showCustomizeSheet = true },
                            enabled = !live.isRunning,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text("Customize")
                        }
                    }
                }
            }
        }

        item {
            FluidEntrance(index = 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TelemetrySectionCard(
                        title = "Download",
                        icon = Icons.Rounded.ArrowDownward,
                        badgeText = live.peakDownloadMbps?.let { "Peak ${SpeedTestEngine.formatSpeed(it, cfg.unit)}" },
                        badgeColor = PulseColors.CyanPrimary,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = SpeedTestEngine.formatSpeed(live.downloadMbps, cfg.unit),
                            style = TabularNumberStyle.copy(
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = PulseColors.CyanPrimary
                        )
                    }
                    TelemetrySectionCard(
                        title = "Upload",
                        icon = Icons.Rounded.ArrowUpward,
                        badgeText = live.peakUploadMbps?.let { "Peak ${SpeedTestEngine.formatSpeed(it, cfg.unit)}" },
                        badgeColor = PulseColors.TealAccent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = SpeedTestEngine.formatSpeed(live.uploadMbps, cfg.unit),
                            style = TabularNumberStyle.copy(
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = PulseColors.TealAccent
                        )
                    }
                }
            }
        }

        item {
            FluidEntrance(index = 2) {
                TelemetrySectionCard(
                    title = "Latency & Live Curve",
                    badgeText = live.networkLabel.ifEmpty { uiState.snapshot.network.transportType }
                ) {
                    if (live.liveSamplesMbps.isNotEmpty()) {
                        SparklineChart(
                            values = live.liveSamplesMbps,
                            lineColor = gaugeAccent,
                            minValue = 0f
                        )
                    }
                    SpecRow(
                        "Ping (Avg / Min / Max)",
                        if (live.pingMs != null) {
                            String.format(
                                Locale.US,
                                "%.1f / %.1f / %.1f ms",
                                live.pingMs,
                                live.minPingMs ?: live.pingMs,
                                live.maxPingMs ?: live.pingMs
                            )
                        } else "—"
                    )
                    SpecRow(
                        "Jitter",
                        live.jitterMs?.let { String.format(Locale.US, "%.2f ms", it) } ?: "—"
                    )
                    SpecRow(
                        "Packet Loss",
                        String.format(Locale.US, "%.1f%%", live.packetLossPercent)
                    )
                    SpecRow(
                        "Data Transferred",
                        TelemetryFormatters.formatBytes(live.bytesTransferred),
                        showDivider = false
                    )
                }
            }
        }

        item {
            FluidEntrance(index = 3) {
                TelemetrySectionCard(
                    title = "Active Test Profile",
                    badgeText = cfg.mode.label
                ) {
                    SpecRow("Server Endpoint", cfg.serverPreset.displayName)
                    SpecRow("Parallel Streams", "${cfg.parallelThreads} concurrent")
                    SpecRow("Duration / Payload", "${cfg.durationLimitSec}s • ↓ ${cfg.downloadSizeMb} MB / ↑ ${cfg.uploadSizeMb} MB")
                    SpecRow("Ping Probes / Unit", "${cfg.pingSamples} probes • ${cfg.unit.label}", showDivider = false)
                }
            }
        }

        if (uiState.speedTestHistory.isNotEmpty()) {
            item {
                FluidEntrance(index = 4) {
                    TelemetrySectionCard(
                        title = "Recent Speedtests (${uiState.speedTestHistory.size})",
                        icon = Icons.Rounded.History
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            IconButton(onClick = onClearHistory) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Clear history",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }
                        uiState.speedTestHistory.take(8).forEachIndexed { idx, entry ->
                            val dateStr = fmt.format(Date(entry.timestampMillis))
                            val dl = SpeedTestEngine.formatSpeed(entry.downloadMbps, cfg.unit)
                            val ul = SpeedTestEngine.formatSpeed(entry.uploadMbps, cfg.unit)
                            val ping = entry.pingMs?.let { String.format(Locale.US, "%.0f ms", it) } ?: "—"
                            SpecRow(
                                label = "$dateStr • ${entry.networkLabel}",
                                value = "↓ $dl  ↑ $ul  ($ping)",
                                showDivider = idx != uiState.speedTestHistory.take(8).lastIndex
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCustomizeSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCustomizeSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Text(
                        text = "Customize Speedtest",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }

                item {
                    Text("Test Mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpeedTestMode.entries.forEach { m ->
                            FilterChip(
                                selected = cfg.mode == m,
                                onClick = { onUpdateConfig { it.copy(mode = m) } },
                                label = { Text(m.label) }
                            )
                        }
                    }
                }

                item {
                    Text("Display Unit", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpeedUnit.entries.forEach { u ->
                            FilterChip(
                                selected = cfg.unit == u,
                                onClick = { onUpdateConfig { it.copy(unit = u) } },
                                label = { Text(u.label) }
                            )
                        }
                    }
                }

                item {
                    Text("Server Endpoint", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpeedTestServerPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = cfg.serverPreset == preset,
                                onClick = { onUpdateConfig { it.copy(serverPreset = preset) } },
                                label = { Text(preset.displayName) }
                            )
                        }
                    }
                    if (cfg.serverPreset == SpeedTestServerPreset.CUSTOM) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = cfg.customPingUrl,
                            onValueChange = { v -> onUpdateConfig { it.copy(customPingUrl = v) } },
                            label = { Text("Custom Ping URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = cfg.customDownloadUrl,
                            onValueChange = { v -> onUpdateConfig { it.copy(customDownloadUrl = v) } },
                            label = { Text("Custom Download URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = cfg.customUploadUrl,
                            onValueChange = { v -> onUpdateConfig { it.copy(customUploadUrl = v) } },
                            label = { Text("Custom Upload URL") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                item {
                    Text("Parallel Connections (Streams)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 2, 4, 8).forEach { count ->
                            FilterChip(
                                selected = cfg.parallelThreads == count,
                                onClick = { onUpdateConfig { it.copy(parallelThreads = count) } },
                                label = { Text("$count Threads") }
                            )
                        }
                    }
                }

                item {
                    Text("Phase Duration Limit", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 12, 20, 30).forEach { sec ->
                            FilterChip(
                                selected = cfg.durationLimitSec == sec,
                                onClick = { onUpdateConfig { it.copy(durationLimitSec = sec) } },
                                label = { Text("${sec}s") }
                            )
                        }
                    }
                }

                item {
                    Text("Download Payload / Upload Payload", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 25, 50, 100).forEach { mb ->
                            FilterChip(
                                selected = cfg.downloadSizeMb == mb,
                                onClick = { onUpdateConfig { it.copy(downloadSizeMb = mb) } },
                                label = { Text("↓ ${mb}MB") }
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 5, 10, 25).forEach { mb ->
                            FilterChip(
                                selected = cfg.uploadSizeMb == mb,
                                onClick = { onUpdateConfig { it.copy(uploadSizeMb = mb) } },
                                label = { Text("↑ ${mb}MB") }
                            )
                        }
                    }
                }

                item {
                    Text("Ping Probes", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 20).forEach { n ->
                            FilterChip(
                                selected = cfg.pingSamples == n,
                                onClick = { onUpdateConfig { it.copy(pingSamples = n) } },
                                label = { Text("$n Probes") }
                            )
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Discard TCP Slow-Start Warmup", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Ignore initial 500ms ramp-up for steadier average",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = cfg.useWarmupDiscard,
                            onCheckedChange = { checked -> onUpdateConfig { it.copy(useWarmupDiscard = checked) } }
                        )
                    }
                }

                item {
                    Button(
                        onClick = { showCustomizeSheet = false },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Apply Configuration")
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedometerArcGauge(
    speedMbps: Float,
    unit: SpeedUnit,
    accentColor: Color,
    subtitle: String
) {
    val maxScale = when {
        speedMbps > 500f -> 1000f
        speedMbps > 200f -> 500f
        speedMbps > 100f -> 250f
        else -> 100f
    }
    val targetFraction = (speedMbps / maxScale).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = FluidMotion.gentleSpring(),
        label = "gauge_sweep"
    )
    val animatedSpeed by animateFloatAsState(
        targetValue = SpeedTestEngine.convertSpeedValue(speedMbps.coerceAtLeast(0f), unit),
        animationSpec = FluidMotion.gentleSpring(),
        label = "gauge_num"
    )

    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(172.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(width = 230.dp, height = 154.dp)
        ) {
            val strokePx = 14.dp.toPx()
            val arcSize = Size(size.width - strokePx, (size.width - strokePx))
            val topLeft = Offset(strokePx / 2f, strokePx / 2f)

            // Background track arc (220 degrees)
            drawArc(
                color = trackColor,
                startAngle = 160f,
                sweepAngle = 220f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Active gradient arc
            if (animatedFraction > 0.005f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.65f),
                            accentColor,
                            PulseColors.TealAccent,
                            accentColor
                        )
                    ),
                    startAngle = 160f,
                    sweepAngle = 220f * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }

            // Tip indicator dot
            val angleDeg = 160f + 220f * animatedFraction
            val angleRad = Math.toRadians(angleDeg.toDouble())
            val radius = arcSize.width / 2f
            val center = Offset(size.width / 2f, topLeft.y + radius)
            val tipX = center.x + (radius * cos(angleRad)).toFloat()
            val tipY = center.y + (radius * sin(angleRad)).toFloat()
            drawCircle(
                color = accentColor.copy(alpha = 0.25f),
                radius = 12.dp.toPx(),
                center = Offset(tipX, tipY)
            )
            drawCircle(
                color = Color.White,
                radius = 5.dp.toPx(),
                center = Offset(tipX, tipY)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 26.dp)
        ) {
            Text(
                text = if (unit == SpeedUnit.KBPS || animatedSpeed >= 100f) {
                    String.format(Locale.US, "%.0f", animatedSpeed)
                } else {
                    String.format(Locale.US, "%.1f", animatedSpeed)
                },
                style = TabularNumberStyle.copy(
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = unit.label,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
