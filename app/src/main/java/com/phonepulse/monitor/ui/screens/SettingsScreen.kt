package com.phonepulse.monitor.ui.screens

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.phonepulse.monitor.data.model.SamplingInterval
import com.phonepulse.monitor.ui.MonitorTab
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.ColorCirclePicker
import com.phonepulse.monitor.ui.components.FluidEntrance
import com.phonepulse.monitor.ui.components.SpecRow
import com.phonepulse.monitor.ui.components.TelemetrySectionCard
import com.phonepulse.monitor.ui.theme.AppAccentColor
import com.phonepulse.monitor.ui.theme.AppDesignStyle
import com.phonepulse.monitor.ui.theme.AppearanceConfig
import com.phonepulse.monitor.ui.theme.CornerStyle
import com.phonepulse.monitor.ui.theme.MotionSpeed
import com.phonepulse.monitor.ui.theme.TileSizePreset
import com.phonepulse.monitor.vpn.QuickSettingsHelper
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: TelemetryUiState,
    onUpdateAppearance: ((AppearanceConfig) -> AppearanceConfig) -> Unit,
    onResetAppearance: () -> Unit,
    onSelectSamplingInterval: (SamplingInterval) -> Unit,
    onJumpToTab: (MonitorTab) -> Unit,
    onRunCpuPulse: () -> Unit,
    onExportReport: () -> Unit,
    onOpenTungstenLab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cfg = uiState.appearance
    var qsFeedback by remember { mutableStateOf<String?>(null) }
    var buildTapCount by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(cfg.tileSize.spacingDp.dp)
    ) {
        item {
            FluidEntrance(index = 0) {
                TelemetrySectionCard(
                    title = "Visual Theme & Style",
                    icon = Icons.Rounded.AutoAwesome,
                    badgeText = cfg.designStyle.title
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AppDesignStyle.entries.forEach { style ->
                            FilterChip(
                                selected = cfg.designStyle == style,
                                onClick = {
                                    onUpdateAppearance {
                                        val autoMono = style == AppDesignStyle.NOTHING_STYLE
                                        val autoCorner = when (style) {
                                            AppDesignStyle.NOTHING_STYLE -> CornerStyle.SHARP
                                            AppDesignStyle.LIQUID_GLASS -> CornerStyle.PILL
                                            AppDesignStyle.MATERIAL_3 -> CornerStyle.BALANCED
                                        }
                                        it.copy(
                                            designStyle = style,
                                            useMonospaceTitles = autoMono,
                                            cornerStyle = autoCorner
                                        )
                                    }
                                },
                                label = { Text(style.title) }
                            )
                        }
                    }
                    Text(
                        text = cfg.designStyle.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (cfg.designStyle == AppDesignStyle.MATERIAL_3 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Material You Dynamic Color", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Match wallpaper palette (Android 12+)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = cfg.useDynamicColor,
                                onCheckedChange = { checked ->
                                    onUpdateAppearance { it.copy(useDynamicColor = checked) }
                                }
                            )
                        }
                    }
                }
            }
        }

        item {
            FluidEntrance(index = 1) {
                TelemetrySectionCard(
                    title = "Color Circle & Any Shade",
                    icon = Icons.Rounded.Palette,
                    badgeText = cfg.resolvedAccentHex()
                ) {
                    Text(
                        text = "Drag anywhere on the color wheel and adjust the shade slider to apply any custom hue across Tungsten.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    ColorCirclePicker(
                        selectedColor = cfg.resolvedPrimaryColor(),
                        onColorSelected = { argb ->
                            onUpdateAppearance {
                                it.copy(
                                    customAccentArgb = argb,
                                    useDynamicColor = false
                                )
                            }
                        }
                    )

                    Text(
                        text = "Quick Presets",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppAccentColor.entries.forEach { swatch ->
                            val selected = cfg.customAccentArgb == null && cfg.accentColor == swatch
                            val ringColor by animateColorAsState(
                                targetValue = if (selected) Color.White else Color.Transparent,
                                animationSpec = tween(180),
                                label = "swatch_ring"
                            )
                            Surface(
                                shape = CircleShape,
                                color = swatch.primaryColor,
                                border = BorderStroke(2.5.dp, ringColor),
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        onUpdateAppearance {
                                            it.copy(
                                                accentColor = swatch,
                                                customAccentArgb = null,
                                                useDynamicColor = false
                                            )
                                        }
                                    }
                            ) {
                                if (selected) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = swatch.label,
                                            tint = if (swatch == AppAccentColor.TUNGSTEN_SILVER || swatch == AppAccentColor.TUNGSTEN_GLOW) {
                                                Color.Black
                                            } else Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            FluidEntrance(index = 2) {
                TelemetrySectionCard(
                    title = "Tiles, Translucency & Motion",
                    icon = Icons.Rounded.Tune,
                    badgeText = "${cfg.tileSize.label} • ${cfg.translucencyPercent}% Glass"
                ) {
                    Text(
                        text = "Tile Size",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TileSizePreset.entries.forEach { size ->
                            FilterChip(
                                selected = cfg.tileSize == size,
                                onClick = { onUpdateAppearance { it.copy(tileSize = size) } },
                                label = { Text(size.label) }
                            )
                        }
                    }

                    Text(
                        text = "Corner Geometry",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CornerStyle.entries.forEach { corner ->
                            FilterChip(
                                selected = cfg.cornerStyle == corner,
                                onClick = { onUpdateAppearance { it.copy(cornerStyle = corner) } },
                                label = { Text("${corner.label} (${corner.radiusDp}dp)") }
                            )
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Glass & Card Translucency", style = MaterialTheme.typography.bodyMedium)
                            Text("${cfg.translucencyPercent}%", style = MaterialTheme.typography.labelMedium)
                        }
                        Slider(
                            value = cfg.translucencyPercent.toFloat(),
                            onValueChange = { v ->
                                onUpdateAppearance { it.copy(translucencyPercent = v.roundToInt().coerceIn(0, 100)) }
                            },
                            valueRange = 0f..100f
                        )
                    }

                    Text(
                        text = "Animation Speed",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MotionSpeed.entries.forEach { speed ->
                            FilterChip(
                                selected = cfg.motionSpeed == speed,
                                onClick = { onUpdateAppearance { it.copy(motionSpeed = speed) } },
                                label = { Text(speed.label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Monospace Technical Headings", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Nothing-inspired technical typography on card headers",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = cfg.useMonospaceTitles,
                            onCheckedChange = { checked ->
                                onUpdateAppearance { it.copy(useMonospaceTitles = checked) }
                            }
                        )
                    }

                    OutlinedButton(
                        onClick = onResetAppearance,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                        Text("Reset Appearance Defaults")
                    }
                }
            }
        }

        item {
            FluidEntrance(index = 3) {
                TelemetrySectionCard(
                    title = "All Features Hub",
                    icon = Icons.Rounded.Devices,
                    badgeText = "ALL-IN-ONE"
                ) {
                    Text(
                        text = "Telemetry Sampling Rate",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SamplingInterval.entries.forEach { interval ->
                            FilterChip(
                                selected = uiState.samplingInterval == interval,
                                onClick = { onSelectSamplingInterval(interval) },
                                label = { Text(interval.label) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onJumpToTab(MonitorTab.SPEEDTEST) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                            Text("Speedtest")
                        }
                        OutlinedButton(
                            onClick = { onJumpToTab(MonitorTab.FIREWALL) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                            Text("Shield")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRunCpuPulse,
                            enabled = !uiState.isCpuPulseRunning,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                            Text(if (uiState.isCpuPulseRunning) "Testing..." else "CPU Burst")
                        }
                        OutlinedButton(
                            onClick = onExportReport,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                            Text("Export JSON")
                        }
                    }
                }
            }
        }

        item {
            FluidEntrance(index = 4) {
                TelemetrySectionCard(
                    title = "Nothing OS Quick Settings & Element 74",
                    icon = Icons.Rounded.PushPin,
                    badgeText = "74 • W"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                QuickSettingsHelper.requestPinFirewallTile(context) { qsFeedback = it }
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pin VPN Tile")
                        }
                        OutlinedButton(
                            onClick = {
                                QuickSettingsHelper.requestPinStatsTile(context) { qsFeedback = it }
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pin Stats Tile")
                        }
                    }
                    qsFeedback?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    SpecRow("App Package", context.packageName)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                buildTapCount++
                                if (buildTapCount >= 3) {
                                    buildTapCount = 0
                                    onOpenTungstenLab()
                                }
                            }
                    ) {
                        SpecRow(
                            "Build (tap 3× for Wolfram Lab)",
                            "Tungsten v1.4.0 • 3,422 °C",
                            showDivider = false
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenTungstenLab,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                        Text("Open Periodic Element 74 Lab")
                    }
                }
            }
        }
    }
}
