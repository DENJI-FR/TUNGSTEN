package com.phonepulse.monitor.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.storage.CacheUiState
import com.phonepulse.monitor.storage.ShizukuStatus
import com.phonepulse.monitor.ui.components.TelemetrySectionCard
import com.phonepulse.monitor.ui.components.UsageProgressBar
import com.phonepulse.monitor.ui.theme.AppDesignStyle
import com.phonepulse.monitor.ui.theme.LocalAppearance
import com.phonepulse.monitor.ui.theme.PulseColors
import com.phonepulse.monitor.ui.theme.TabularNumberStyle
import java.util.Locale

@Composable
fun CacheCleanerCard(
    state: CacheUiState,
    onGrantUsageAccess: () -> Unit,
    onRescan: () -> Unit,
    onClearAllShizuku: () -> Unit,
    onStartGuidedSequential: () -> Unit,
    onAdvanceGuidedClear: () -> Unit,
    onFinishGuidedClear: () -> Unit,
    onCancelGuidedClear: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onOpenSheet: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    var showNonRootClearDialog by remember { mutableStateOf(false) }

    val appearance = LocalAppearance.current
    val isNothing = appearance.designStyle == AppDesignStyle.NOTHING_STYLE

    val badgeText = when {
        !state.hasUsageAccess -> "Access Needed"
        else -> state.shizukuStatus.badgeLabel
    }
    val badgeColor = when {
        !state.hasUsageAccess -> PulseColors.AmberWarn
        state.shizukuStatus == ShizukuStatus.READY -> PulseColors.EmeraldOk
        state.shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED -> PulseColors.AmberWarn
        else -> MaterialTheme.colorScheme.primary
    }

    val totalFootprintBytes = remember(state.rawEntries, state.totalCacheBytes) {
        val sum = state.rawEntries.sumOf { (it.appBytes + it.dataBytes).coerceAtLeast(0L) }
        sum.coerceAtLeast(state.totalCacheBytes).coerceAtLeast(1L)
    }
    val cacheRatio = if (state.totalCacheBytes <= 0L) {
        0f
    } else {
        (state.totalCacheBytes.toFloat() / totalFootprintBytes.toFloat()).coerceIn(0.02f, 1f)
    }

    TelemetrySectionCard(
        title = "App Cache Cleaner",
        icon = Icons.Rounded.CleaningServices,
        badgeText = badgeText,
        badgeColor = badgeColor,
        onClick = if (state.hasUsageAccess) onOpenSheet else null,
        modifier = modifier
    ) {
        AnimatedVisibility(
            visible = state.isScanning || state.isClearing,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
                Text(
                    text = if (state.isClearing) {
                        "Trimming app caches via Shizuku and verifying..."
                    } else {
                        "Scanning StorageStatsManager across installed apps..."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!state.hasUsageAccess) {
            Text(
                text = "Usage Access is required so Android can report real per-app cache sizes via StorageStatsManager. No values are ever estimated or faked.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onGrantUsageAccess,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(appearance.cornerStyle.radiusDp.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LockOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Grant Usage Access")
            }
            return@TelemetrySectionCard
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (state.hasScannedOnce) {
                        TelemetryFormatters.formatBytes(state.totalCacheBytes)
                    } else {
                        "—"
                    },
                    style = TabularNumberStyle.copy(
                        fontSize = if (compact) 26.sp else 30.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = if (state.totalCacheBytes > 0L) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                val countLabel = if (state.hasScannedOnce) {
                    "across ${state.appsWithCacheCount} apps (${state.scannedAppCount} scanned)"
                } else {
                    "Tap rescan to inspect app cache"
                }
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onRescan,
                enabled = !state.isScanning && !state.isClearing
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Rescan app caches",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        UsageProgressBar(
            ratio = cacheRatio,
            color = when {
                state.totalCacheBytes >= 2L * 1024L * 1024L * 1024L -> PulseColors.AmberWarn
                state.totalCacheBytes > 0L -> MaterialTheme.colorScheme.primary
                else -> PulseColors.EmeraldOk
            }
        )

        if (state.hasScannedOnce && !compact) {
            val pctOfFootprint = (state.totalCacheBytes.toDouble() / totalFootprintBytes.toDouble()) * 100.0
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = String.format(Locale.US, "%.1f%% of installed app footprint", pctOfFootprint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Storage ${TelemetryFormatters.formatBytes(state.internalStorageTotalBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (!compact && state.filteredEntries.isNotEmpty()) {
            val topPreview = state.filteredEntries.filter { it.cacheBytes > 0L }.take(3)
            if (topPreview.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(
                        alpha = if (isNothing) 0.55f else 0.45f
                    ),
                    border = if (isNothing) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    } else null
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        topPreview.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = entry.appName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = TelemetryFormatters.formatBytes(entry.cacheBytes),
                                    style = TabularNumberStyle.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        state.guidedSession?.let { session ->
            val current = session.currentApp
            if (current != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "GUIDED CLEAR ${session.currentIndex + 1}/${session.queue.size}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = TelemetryFormatters.formatBytes(current.cacheBytes),
                                style = TabularNumberStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Tap Storage → Clear cache in ${current.appName}'s App Info, then return here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val nextApp = session.nextApp
                            Button(
                                onClick = {
                                    if (nextApp != null) onAdvanceGuidedClear() else onFinishGuidedClear()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (nextApp != null) {
                                        Icons.Rounded.SkipNext
                                    } else {
                                        Icons.Rounded.Refresh
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (nextApp != null) "Next: ${nextApp.appName}" else "Finish & Rescan",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = onCancelGuidedClear,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Stop")
                            }
                        }
                    }
                }
            }
        }

        state.lastFreedBytes?.let { freed ->
            val msg = if (freed > 0L) {
                "Verified freed: ${TelemetryFormatters.formatBytes(freed)}"
            } else {
                "Rescanned — 0 B freed (system retained cache)"
            }
            Text(
                text = msg,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (freed > 0L) PulseColors.EmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        state.statusMessage?.let { info ->
            Text(
                text = info,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        state.errorMessage?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.labelSmall,
                color = PulseColors.CoralCrit
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = {
                    if (state.shizukuStatus == ShizukuStatus.READY) {
                        onClearAllShizuku()
                    } else {
                        showNonRootClearDialog = true
                    }
                },
                enabled = !state.isScanning && !state.isClearing && state.totalCacheBytes > 0L,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(appearance.cornerStyle.radiusDp.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (state.totalCacheBytes > 0L) "Clear All Cache" else "Cache Clean",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            OutlinedButton(
                onClick = onOpenSheet,
                shape = RoundedCornerShape(appearance.cornerStyle.radiusDp.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Storage,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Apps")
                Spacer(modifier = Modifier.width(2.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }

    if (showNonRootClearDialog) {
        val shizukuAuthNeeded = state.shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED
        val shizukuInstalledNotRunning = state.shizukuStatus == ShizukuStatus.NOT_RUNNING
        AlertDialog(
            onDismissRequest = { showNonRootClearDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text("Standard Non-Root Cache Clear")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Modern Android blocks apps from silently wiping other apps' cache without privileged permission. Tungsten never fakes freed storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = when {
                            shizukuAuthNeeded -> "Shizuku is running! Grant permission to enable instant 1-click clearing via `pm trim-caches`."
                            shizukuInstalledNotRunning -> "Shizuku is installed but not running. Start Shizuku for instant 1-click clearing, or step through top apps via App Info."
                            else -> "Choose Guided Sequential Clear to open the heaviest apps one by one, or install/enable Shizuku for true 1-click trimming."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNonRootClearDialog = false
                        onStartGuidedSequential()
                    },
                    enabled = state.rawEntries.any { it.cacheBytes > 0L }
                ) {
                    Text("Open Apps Sequentially")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            showNonRootClearDialog = false
                            if (shizukuAuthNeeded) {
                                onRequestShizukuPermission()
                            } else {
                                onOpenShizukuApp()
                            }
                        }
                    ) {
                        Text(
                            when {
                                shizukuAuthNeeded -> "Authorize Shizuku"
                                else -> "Enable Shizuku Mode"
                            }
                        )
                    }
                    TextButton(onClick = { showNonRootClearDialog = false }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}
