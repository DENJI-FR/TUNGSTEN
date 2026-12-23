package com.phonepulse.monitor.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.phonepulse.monitor.data.firewall.FirewallConfig
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.data.vpn.AppFirewallAction
import com.phonepulse.monitor.data.vpn.TunnelConnectionState
import com.phonepulse.monitor.data.vpn.UnifiedVpnMode
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.FluidEntrance
import com.phonepulse.monitor.ui.components.StatusBadge
import com.phonepulse.monitor.ui.theme.PulseColors
import com.phonepulse.monitor.vpn.PulseFirewallVpnService

/**
 * Clean, minimal Tungsten VPN & Shield hub using progressive disclosure sheets.
 */
@Composable
fun FirewallScreen(
    uiState: TelemetryUiState,
    onSetUnifiedMode: (UnifiedVpnMode) -> Unit,
    onSelectVpnProfile: (String) -> Unit,
    onDeleteVpnProfile: (String) -> Unit,
    onToggleFailover: (String) -> Unit,
    onSaveFailover: (String, String?) -> Unit,
    onImportConfText: (String, String?) -> Unit,
    onImportConfBytes: (String, ByteArray) -> Unit,
    onVerifyConnection: () -> Unit,
    onRefreshPrivateDns: () -> Unit,
    onUpdateConfig: ((FirewallConfig) -> FirewallConfig) -> Unit,
    onSetPerAppRule: (String, AppFirewallAction) -> Unit,
    onSearchChange: (String) -> Unit,
    onShowSystemAppsChange: (Boolean) -> Unit,
    onShowSelectedOnlyChange: (Boolean) -> Unit,
    onAddCustomDomain: (String) -> Unit,
    onRemoveCustomDomain: (String) -> Unit,
    onClearLogs: () -> Unit,
    onRunSelfCheck: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cfg = uiState.firewallConfig
    val live = uiState.firewallLiveStatus
    val activeProfile = remember(uiState.vpnProfiles, uiState.activeVpnProfileId) {
        uiState.vpnProfiles.firstOrNull { it.id == uiState.activeVpnProfileId }
            ?: uiState.vpnProfiles.firstOrNull()
    }
    val privateDns = live.privateDnsStatus ?: uiState.privateDnsStatus

    var showProfilesSheet by remember { mutableStateOf(false) }
    var showAppRulesSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showLogsSheet by remember { mutableStateOf(false) }
    var showFreeGuide by remember { mutableStateOf(false) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            PulseFirewallVpnService.start(context)
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            PulseFirewallVpnService.start(context)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = uri.lastPathSegment ?: "profile.conf"
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes != null) {
                onImportConfBytes(fileName, bytes)
            }
        }
    }

    val qrScannerLauncher = rememberLauncherForActivityResult(
        contract = ScanContract()
    ) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            onImportConfText(contents, null)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            qrScannerLauncher.launch(
                ScanOptions().apply {
                    setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    setPrompt("Scan WireGuard configuration QR")
                    setBeepEnabled(false)
                    setOrientationLocked(false)
                }
            )
        }
    }

    fun launchQrScan() {
        val hasCamera = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCamera) {
            qrScannerLauncher.launch(
                ScanOptions().apply {
                    setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    setPrompt("Scan WireGuard configuration QR")
                    setBeepEnabled(false)
                    setOrientationLocked(false)
                }
            )
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun startOrStopVpn() {
        if (live.isRunning) {
            PulseFirewallVpnService.stop(context)
            return
        }
        if (cfg.unifiedMode != UnifiedVpnMode.SHIELD_ONLY && activeProfile == null) {
            showProfilesSheet = true
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotif = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasNotif) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            PulseFirewallVpnService.start(context)
        }
    }

    val statusColor by animateColorAsState(
        targetValue = when (live.tunnelState) {
            TunnelConnectionState.CONNECTED -> PulseColors.EmeraldOk
            TunnelConnectionState.HANDSHAKING -> PulseColors.AmberWarn
            TunnelConnectionState.KILL_SWITCH_HOLD -> PulseColors.CoralCrit
            TunnelConnectionState.DISCONNECTED -> MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(320),
        label = "tunnel_status_color"
    )

    val pulse = rememberInfiniteTransition(label = "shield_pulse")
    val haloScale by pulse.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shield_halo"
    )

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Clean 3-Mode Pill Selector
        item {
            FluidEntrance(index = 0) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            UnifiedVpnMode.entries.forEach { mode ->
                                val selected = cfg.unifiedMode == mode
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { onSetUnifiedMode(mode) }
                                ) {
                                    Text(
                                        text = mode.shortTitle,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 6.dp, vertical = 9.dp)
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = cfg.unifiedMode.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }

        // 2. Non-intrusive Android Private DNS Conflict Banner (only when clashing)
        if (privateDns?.isConflict == true) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = PulseColors.AmberWarn.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, PulseColors.AmberWarn.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = PulseColors.AmberWarn,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Private DNS Clash Detected",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = PulseColors.AmberWarn,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = onRefreshPrivateDns, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Re-check Private DNS", modifier = Modifier.size(16.dp))
                            }
                        }
                        Text(
                            text = privateDns.explanation ?: "Set Android Private DNS to Off or Automatic so DoT port 853 doesn't clash with tunnel DNS.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                                }.onFailure {
                                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                }
                            },
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text("Open Network / Private DNS Settings")
                        }
                    }
                }
            }
        }

        // 3. Minimal Hero Status Card
        item {
            FluidEntrance(index = 1) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(60.dp)
                            ) {
                                if (live.isRunning) {
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .graphicsLayer {
                                                scaleX = haloScale
                                                scaleY = haloScale
                                            }
                                            .clip(CircleShape)
                                            .background(statusColor.copy(alpha = 0.22f))
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = statusColor.copy(alpha = 0.16f),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shield,
                                            contentDescription = null,
                                            tint = statusColor,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                            }

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = when {
                                            live.tunnelState == TunnelConnectionState.KILL_SWITCH_HOLD -> "Kill Switch Hold"
                                            live.isRunning && cfg.unifiedMode == UnifiedVpnMode.SHIELD_ONLY -> "Shield Active"
                                            live.tunnelState == TunnelConnectionState.HANDSHAKING -> "Handshaking..."
                                            live.isRunning -> live.activeProfileName ?: "Connected"
                                            else -> "Disconnected"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = if (live.isRunning) live.activeFilterSummary else "Tap Connect to start ${cfg.unifiedMode.shortTitle}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            StatusBadge(
                                text = live.tunnelState.label.uppercase(),
                                color = statusColor
                            )
                        }

                        if (!live.lastError.isNullOrBlank()) {
                            Text(
                                text = live.lastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = PulseColors.CoralCrit
                            )
                        }

                        // Compact 2x2 metrics strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MiniStatCell(
                                label = "Protocol",
                                value = if (live.isRunning) live.protocolLabel else cfg.unifiedMode.shortTitle,
                                modifier = Modifier.weight(1f)
                            )
                            MiniStatCell(
                                label = if (cfg.unifiedMode == UnifiedVpnMode.SHIELD_ONLY) "Filtered" else "Handshake",
                                value = if (cfg.unifiedMode == UnifiedVpnMode.SHIELD_ONLY) {
                                    "${live.dnsQueriesBlocked} DNS • ${live.blockedPacketCount} pkt"
                                } else {
                                    live.handshakeAgeSeconds?.let { "${it}s ago" }
                                        ?: if (live.isRunning) "Waiting..." else "—"
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MiniStatCell(
                                label = if (cfg.unifiedMode == UnifiedVpnMode.SHIELD_ONLY) "DNS Cache" else "RX / TX Speed",
                                value = if (cfg.unifiedMode == UnifiedVpnMode.SHIELD_ONLY) {
                                    "${live.dnsCacheHits} hits (<1ms)"
                                } else {
                                    "↓${TelemetryFormatters.formatBytes(live.rxSpeedBps)}/s  ↑${TelemetryFormatters.formatBytes(live.txSpeedBps)}/s"
                                },
                                modifier = Modifier.weight(1f)
                            )
                            MiniStatCell(
                                label = "Active DNS",
                                value = if (live.isRunning) live.activeDnsLabel else cfg.dnsPreset.label,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Explicit user-triggered Verified Exit pill (never spoofed)
                        live.verifiedExitInfo?.let { exit ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = PulseColors.EmeraldOk.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = PulseColors.EmeraldOk, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "Verified Exit: ${exit.publicIp} (${exit.countryCode} / ${exit.colo})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        color = PulseColors.EmeraldOk
                                    )
                                }
                            }
                        }

                        // Action Buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = ::startOrStopVpn,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.weight(1.4f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (live.isRunning) PulseColors.CoralCrit else MaterialTheme.colorScheme.primary,
                                    contentColor = if (live.isRunning) Color.White else MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = when {
                                        live.isRunning -> "Disconnect"
                                        cfg.unifiedMode != UnifiedVpnMode.SHIELD_ONLY && activeProfile == null -> "Import .conf"
                                        else -> "Connect"
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            OutlinedButton(
                                onClick = onVerifyConnection,
                                enabled = !uiState.isVerifyingExit,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (uiState.isVerifyingExit) "Checking..." else "Verify")
                            }
                        }
                    }
                }
            }
        }

        // 4. Compact Active Server Strip (when in Full VPN or High Anonymity)
        if (cfg.unifiedMode != UnifiedVpnMode.SHIELD_ONLY) {
            item {
                FluidEntrance(index = 2) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showProfilesSheet = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Rounded.VpnKey,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeProfile?.name ?: "No WireGuard Profile Selected",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = activeProfile?.activeEndpoint() ?: "Tap to import .conf, .zip, or scan QR",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (activeProfile != null && !activeProfile.failoverEndpoint.isNullOrBlank()) {
                                IconButton(onClick = { onToggleFailover(activeProfile.id) }) {
                                    Icon(Icons.Rounded.SwapHoriz, contentDescription = "Switch failover")
                                }
                            }
                            TextButton(onClick = { showProfilesSheet = true }) {
                                Text(if (activeProfile == null) "Import" else "Switch")
                            }
                        }
                    }
                }
            }
        }

        // 5. Three Clean Progressive-Disclosure Action Rows
        item {
            FluidEntrance(index = 3) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        ActionMenuRow(
                            icon = Icons.Rounded.VpnKey,
                            title = "Profiles & QR Import",
                            subtitle = "${uiState.vpnProfiles.size} saved • .conf, .zip, QR, Free Server Guide",
                            onClick = { showProfilesSheet = true }
                        )
                        ActionMenuRow(
                            icon = Icons.Rounded.Apps,
                            title = "App Firewall Rules",
                            subtitle = "${cfg.perAppRules.size + cfg.blockedPackages.size + cfg.bypassPackages.size} custom rules • Tunnel / Blocked / Bypass",
                            onClick = { showAppRulesSheet = true }
                        )
                        ActionMenuRow(
                            icon = Icons.Rounded.Tune,
                            title = "Shield & VPN Settings",
                            subtitle = "MTU, Kill Switch, Always-On VPN, NetShield, Quick Tiles",
                            onClick = { showSettingsSheet = true }
                        )
                        ActionMenuRow(
                            icon = Icons.Rounded.History,
                            title = "Session Activity Log",
                            subtitle = if (cfg.effectiveLoggingEnabled()) {
                                "${live.recentLogs.size} in-RAM events • wiped on disconnect"
                            } else {
                                "Strict No-Logs active (0 stored)"
                            },
                            onClick = { showLogsSheet = true },
                            showDivider = false
                        )
                    }
                }
            }
        }
    }

    if (showProfilesSheet) {
        ProfilesModalSheet(
            profiles = uiState.vpnProfiles,
            activeProfileId = activeProfile?.id,
            importFeedback = uiState.profileImportMessage,
            onDismiss = { showProfilesSheet = false },
            onSelectProfile = onSelectVpnProfile,
            onDeleteProfile = onDeleteVpnProfile,
            onToggleFailover = onToggleFailover,
            onSaveFailover = onSaveFailover,
            onPickFile = {
                filePickerLauncher.launch(arrayOf("*/*"))
            },
            onScanQr = ::launchQrScan,
            onImportConfText = onImportConfText,
            onShowFreeGuide = { showFreeGuide = true }
        )
    }

    if (showFreeGuide) {
        FreeServersGuideDialog(onDismiss = { showFreeGuide = false })
    }

    if (showAppRulesSheet) {
        AppRulesModalSheet(
            uiState = uiState,
            onDismiss = { showAppRulesSheet = false },
            onSearchChange = onSearchChange,
            onShowSystemAppsChange = onShowSystemAppsChange,
            onShowSelectedOnlyChange = onShowSelectedOnlyChange,
            onSetPerAppRule = onSetPerAppRule
        )
    }

    if (showSettingsSheet) {
        ShieldSettingsModalSheet(
            uiState = uiState,
            onDismiss = { showSettingsSheet = false },
            onUpdateConfig = onUpdateConfig,
            onAddCustomDomain = onAddCustomDomain,
            onRemoveCustomDomain = onRemoveCustomDomain,
            onRunSelfCheck = onRunSelfCheck,
            onClearLogs = onClearLogs
        )
    }

    if (showLogsSheet) {
        FirewallLogsModalSheet(
            uiState = uiState,
            onDismiss = { showLogsSheet = false },
            onClearLogs = onClearLogs
        )
    }
}

@Composable
private fun MiniStatCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ActionMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    showDivider: Boolean = true
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            )
        }
    }
}
