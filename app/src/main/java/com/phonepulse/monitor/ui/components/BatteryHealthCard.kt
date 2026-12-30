package com.phonepulse.monitor.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonepulse.monitor.battery.BatteryHealthState
import com.phonepulse.monitor.battery.BatteryHealthTier
import com.phonepulse.monitor.ui.theme.AppDesignStyle
import com.phonepulse.monitor.ui.theme.LocalAppearance
import com.phonepulse.monitor.ui.theme.PulseColors
import com.phonepulse.monitor.ui.theme.TabularNumberStyle
import java.text.NumberFormat
import java.util.Locale

@Composable
fun BatteryHealthCard(
    state: BatteryHealthState,
    onSetManualDesignCapacity: (Int?) -> Unit,
    onResetCalibration: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onCardClick: (() -> Unit)? = null
) {
    var showEditDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val tierColorTarget = when (state.statusTier) {
        BatteryHealthTier.EXCELLENT -> PulseColors.EmeraldOk
        BatteryHealthTier.GOOD -> MaterialTheme.colorScheme.primary
        BatteryHealthTier.FAIR -> PulseColors.AmberWarn
        BatteryHealthTier.REPLACE_SOON -> PulseColors.CoralCrit
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val tierColor by animateColorAsState(
        targetValue = tierColorTarget,
        animationSpec = tween(280),
        label = "battery_health_tier_color"
    )

    val intFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val measuredText = state.measuredCapacityMah?.let { intFmt.format(it) } ?: "—"
    val designText = state.designCapacityMah?.let { intFmt.format(it) } ?: "—"
    val healthText = state.healthPercent?.let {
        String.format(Locale.US, "%.1f%%", it)
    } ?: "—"

    val appearance = LocalAppearance.current
    val isNothing = appearance.designStyle == AppDesignStyle.NOTHING_STYLE

    TelemetrySectionCard(
        title = "Battery Health",
        icon = Icons.Rounded.BatteryChargingFull,
        badgeText = state.confidenceLabel,
        badgeColor = if (state.healthPercent != null) tierColor else MaterialTheme.colorScheme.onSurfaceVariant,
        onClick = onCardClick,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            HealthRingIndicator(
                percent = state.healthPercent,
                color = tierColor,
                modifier = Modifier.size(if (compact) 52.dp else 60.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = healthText,
                        style = TabularNumberStyle.copy(
                            fontSize = if (compact) 26.sp else 30.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp
                        ),
                        color = if (state.healthPercent != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    state.statusTierLabel?.let { tier ->
                        StatusBadge(text = tier, color = tierColor)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "$measuredText / $designText mAh",
                        style = TabularNumberStyle.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    IconButton(
                        onClick = { showEditDialog = true },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit Design Capacity",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                if (state.isOverProvisioned && state.rawHealthPercent != null) {
                    Text(
                        text = "Over-provisioned cell (${String.format(Locale.US, "%.1f%%", state.rawHealthPercent)} raw)",
                        style = MaterialTheme.typography.labelSmall,
                        color = PulseColors.EmeraldOk
                    )
                }
            }
        }

        UsageProgressBar(
            ratio = ((state.healthPercent ?: 0f) / 100f).coerceIn(0f, 1f),
            color = if (state.healthPercent != null) tierColor else MaterialTheme.colorScheme.outline
        )

        if (!compact) {
            SpecRow(
                label = "Measurement Source",
                value = state.sourceLabel
            )
            SpecRow(
                label = "Design Capacity Source",
                value = state.designCapacitySource,
                showDivider = state.cycleCount != null
            )
            state.cycleCount?.let { cycles ->
                SpecRow(
                    label = "Cycle Count",
                    value = "$cycles cycles",
                    showDivider = false
                )
            }
        } else if (state.cycleCount != null) {
            Text(
                text = "Cycles: ${state.cycleCount} • ${state.sourceLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (state.needsMoreCalibration) {
            val activeDeltaNote = state.activeSessionDeltaPercent?.takeIf { it > 0 }?.let {
                " • Session +$it%"
            }.orEmpty()
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isNothing) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Charge from ~20% to 85%+ to refine accuracy$activeDeltaNote",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                )
            }
        }

        if (!compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showEditDialog = true },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Design mAh", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { showResetConfirm = true },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset Calibration", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (showEditDialog) {
        DesignCapacityEditDialog(
            currentDesignMah = state.designCapacityMah,
            systemDetectedMah = state.systemDesignCapacityMah,
            isManual = state.isDesignCapacityManual,
            onDismiss = { showEditDialog = false },
            onSave = { newMah ->
                onSetManualDesignCapacity(newMah)
                showEditDialog = false
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Reset Calibration?") },
            text = {
                Text(
                    "Clears stored charging session samples and captured full-charge snapshots so Tungsten can recalibrate fresh.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(onClick = {
                    onResetCalibration()
                    showResetConfirm = false
                }) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun HealthRingIndicator(
    percent: Float?,
    color: Color,
    modifier: Modifier = Modifier
) {
    val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    val sweep = ((percent ?: 0f) / 100f).coerceIn(0f, 1f) * 360f

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = 4.5.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (percent != null && sweep > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        Text(
            text = percent?.let { "${it.toInt()}%" } ?: "—",
            style = TabularNumberStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
            color = if (percent != null) color else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun DesignCapacityEditDialog(
    currentDesignMah: Int?,
    systemDetectedMah: Int?,
    isManual: Boolean,
    onDismiss: () -> Unit,
    onSave: (Int?) -> Unit
) {
    var input by remember(currentDesignMah) {
        mutableStateOf(currentDesignMah?.toString().orEmpty())
    }
    val parsed = input.trim().toIntOrNull()
    val isValid = parsed != null && parsed in 500..30_000

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Rated Design Capacity") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = systemDetectedMah?.let {
                        "OS / kernel reported: $it mAh. Enter your phone's official rated battery capacity if the OEM value is inaccurate."
                    } ?: "Enter your phone's rated battery capacity in mAh (e.g. 5000).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { ch ->
                        if (ch.length <= 5 && ch.all { it.isDigit() }) {
                            input = ch
                        }
                    },
                    label = { Text("Design Capacity (mAh)") },
                    placeholder = { Text("5000") },
                    singleLine = true,
                    isError = input.isNotEmpty() && !isValid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (isValid) onSave(parsed) },
                enabled = isValid
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isManual) {
                    TextButton(onClick = { onSave(null) }) {
                        Text("Use Auto")
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}
