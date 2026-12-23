package com.phonepulse.monitor.ui.screens

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.phonepulse.monitor.data.firewall.DnsProviderPreset
import com.phonepulse.monitor.data.firewall.FirewallConfig
import com.phonepulse.monitor.data.firewall.FirewallMode
import com.phonepulse.monitor.data.firewall.TrafficAction
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.FluidEntrance
import com.phonepulse.monitor.ui.components.SpecRow
import com.phonepulse.monitor.ui.components.StatusBadge
import com.phonepulse.monitor.ui.components.TelemetrySectionCard
import com.phonepulse.monitor.ui.theme.PulseColors
import com.phonepulse.monitor.vpn.PulseFirewallVpnService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FirewallScreen(
    uiState: TelemetryUiState,
    onUpdateConfig: ((FirewallConfig) -> FirewallConfig) -> Unit,
    onToggleBlockedPkg: (String) -> Unit,
    onToggleAllowedPkg: (String) -> Unit,
    onToggleBypassedPkg: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onShowSystemAppsChange: (Boolean) -> Unit,
    onShowSelectedOnlyChange: (Boolean) -> Unit,
    onAddCustomDomain: (String) -> Unit,
    onRemoveCustomDomain: (String) -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cfg = uiState.firewallConfig
    val live = uiState.firewallLiveStatus
    var showConfigSheet by remember { mutableStateOf(false) }
    var newDomainInput by remember { mutableStateOf("") }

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

    fun startOrStopFirewall() {
        if (live.isRunning) {
            PulseFirewallVpnService.stop(context)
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

    val shieldColor by animateColorAsState(
        targetValue = if (live.isRunning) PulseColors.EmeraldOk else PulseColors.CyanPrimary,
        animationSpec = tween(350),
        label = "shield_color"
    )

    val pulse = rememberInfiniteTransition(label = "shield_pulse")
    val haloScale by pulse.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shield_halo"
    )

    val query = uiState.firewallAppSearch.trim()
    val filteredApps = remember(
        uiState.firewallApps,
        query,
        uiState.firewallShowSystemApps,
        uiState.firewallShowSelectedOnly,
        cfg
    ) {
        uiState.firewallApps.filter { app ->
            val matchesSystem = uiState.firewallShowSystemApps || !app.isSystemApp
            val matchesQuery = query.isEmpty() ||
                app.appName.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            val isSelected = when (cfg.mode) {
                FirewallMode.PER_APP_BLOCKLIST -> cfg.blockedPackages.contains(app.packageName)
                FirewallMode.PER_APP_ALLOWLIST -> cfg.allowedPackages.contains(app.packageName)
                FirewallMode.STRICT_LOCKDOWN -> cfg.bypassPackages.contains(app.packageName)
                FirewallMode.DNS_SHIELD -> false
            }
            val matchesSelected = !uiState.firewallShowSelectedOnly || isSelected
            matchesSystem && matchesQuery && matchesSelected
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FluidEntrance(index = 0) {
                TelemetrySectionCard(
                    title = "On-Device VPN Firewall",
                    icon = Icons.Rounded.Security,
                    badgeText = if (live.isRunning) "PROTECTED" else "STANDBY",
                    badgeColor = if (live.isRunning) PulseColors.EmeraldOk else PulseColors.AmberWarn
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(64.dp)
                        ) {
                            if (live.isRunning) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .graphicsLayer {
                                            scaleX = haloScale
                                            scaleY = haloScale
                                        }
                                        .clip(CircleShape)
                                        .background(shieldColor.copy(alpha = 0.22f))
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = shieldColor.copy(alpha = 0.16f),
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = shieldColor,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (live.isRunning) "Firewall Active • ${cfg.mode.title}" else "Firewall Disconnected",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (live.isRunning) {
                                    live.activeFilterSummary
                                } else {
                                    "Uses Android VpnService locally on-device with zero root required."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!live.lastError.isNullOrBlank()) {
                        Text(
                            text = live.lastError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = PulseColors.CoralCrit
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = ::startOrStopFirewall,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1.3f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (live.isRunning) PulseColors.CoralCrit else PulseColors.EmeraldOk.copy(alpha = 0.22f),
                                contentColor = if (live.isRunning) Color.White else PulseColors.EmeraldOk
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PowerSettingsNew,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text(
                                text = if (live.isRunning) "Disconnect VPN" else "Activate Firewall",
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        OutlinedButton(
                            onClick = { showConfigSheet = true },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text("Settings")
                        }
                    }
                }
            }
        }

        item {
            FluidEntrance(index = 1) {
                TelemetrySectionCard(
                    title = "Firewall Mode & Rules",
                    badgeText = cfg.mode.title
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FirewallMode.entries.forEach { mode ->
                            FilterChip(
                                selected = cfg.mode == mode,
                                onClick = { onUpdateConfig { it.copy(mode = mode) } },
                                label = { Text(mode.title) }
                            )
                        }
                    }
                    Text(
                        text = cfg.mode.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SpecRow("Blocked Packets", "${live.blockedPacketCount}")
                    SpecRow("Blocked Data", TelemetryFormatters.formatBytes(live.blockedBytes))
                    SpecRow(
                        "DNS Queries (Blocked / Total)",
                        "${live.dnsQueriesBlocked} / ${live.dnsQueriesTotal}",
                        showDivider = false
                    )
                }
            }
        }

        if (cfg.mode == FirewallMode.DNS_SHIELD) {
            item {
                FluidEntrance(index = 2) {
                    TelemetrySectionCard(
                        title = "NetShield & DNS Rules",
                        icon = Icons.Rounded.Dns,
                        badgeText = cfg.resolvedDnsIp()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newDomainInput,
                                onValueChange = { newDomainInput = it },
                                label = { Text("Block domain (e.g. ads.example.com)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    onAddCustomDomain(newDomainInput)
                                    newDomainInput = ""
                                },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add domain")
                            }
                        }

                        if (cfg.customBlockedDomains.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                cfg.customBlockedDomains.sorted().forEach { domain ->
                                    InputChip(
                                        selected = true,
                                        onClick = { onRemoveCustomDomain(domain) },
                                        label = { Text(domain) },
                                        trailingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Remove",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item {
                FluidEntrance(index = 2) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = uiState.firewallAppSearch,
                            onValueChange = onSearchChange,
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            label = {
                                val ruleHint = when (cfg.mode) {
                                    FirewallMode.PER_APP_BLOCKLIST -> "Search apps to block (${cfg.blockedPackages.size} blocked)"
                                    FirewallMode.PER_APP_ALLOWLIST -> "Search apps to allow (${cfg.allowedPackages.size} allowed)"
                                    FirewallMode.STRICT_LOCKDOWN -> "Search apps to bypass (${cfg.bypassPackages.size} bypassed)"
                                    FirewallMode.DNS_SHIELD -> ""
                                }
                                Text(ruleHint)
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = uiState.firewallShowSystemApps,
                                onClick = { onShowSystemAppsChange(!uiState.firewallShowSystemApps) },
                                label = { Text("Show System Apps") }
                            )
                            FilterChip(
                                selected = uiState.firewallShowSelectedOnly,
                                onClick = { onShowSelectedOnlyChange(!uiState.firewallShowSelectedOnly) },
                                label = { Text("Selected Only") }
                            )
                        }
                    }
                }
            }

            itemsIndexed(
                filteredApps,
                key = { idx, app -> "${idx}_${app.packageName}" }
            ) { _, app ->
                val isChecked = when (cfg.mode) {
                    FirewallMode.PER_APP_BLOCKLIST -> cfg.blockedPackages.contains(app.packageName)
                    FirewallMode.PER_APP_ALLOWLIST -> cfg.allowedPackages.contains(app.packageName)
                    FirewallMode.STRICT_LOCKDOWN -> cfg.bypassPackages.contains(app.packageName)
                    FirewallMode.DNS_SHIELD -> false
                }
                val actionLabel = when (cfg.mode) {
                    FirewallMode.PER_APP_BLOCKLIST -> if (isChecked) "BLOCKED" else "ALLOWED"
                    FirewallMode.PER_APP_ALLOWLIST -> if (isChecked) "ALLOWED" else "BLOCKED"
                    FirewallMode.STRICT_LOCKDOWN -> if (isChecked) "BYPASS" else "LOCKED"
                    FirewallMode.DNS_SHIELD -> "DNS"
                }
                val actionColor = when (actionLabel) {
                    "BLOCKED", "LOCKED" -> PulseColors.CoralCrit
                    "ALLOWED", "BYPASS" -> PulseColors.EmeraldOk
                    else -> PulseColors.CyanPrimary
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            when (cfg.mode) {
                                FirewallMode.PER_APP_BLOCKLIST -> onToggleBlockedPkg(app.packageName)
                                FirewallMode.PER_APP_ALLOWLIST -> onToggleAllowedPkg(app.packageName)
                                FirewallMode.STRICT_LOCKDOWN -> onToggleBypassedPkg(app.packageName)
                                FirewallMode.DNS_SHIELD -> Unit
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.appName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = app.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.size(8.dp))
                        StatusBadge(text = actionLabel, color = actionColor)
                        Spacer(modifier = Modifier.size(8.dp))
                        Switch(
                            checked = isChecked,
                            onCheckedChange = {
                                when (cfg.mode) {
                                    FirewallMode.PER_APP_BLOCKLIST -> onToggleBlockedPkg(app.packageName)
                                    FirewallMode.PER_APP_ALLOWLIST -> onToggleAllowedPkg(app.packageName)
                                    FirewallMode.STRICT_LOCKDOWN -> onToggleBypassedPkg(app.packageName)
                                    FirewallMode.DNS_SHIELD -> Unit
                                }
                            }
                        )
                    }
                }
            }
        }

        if (live.recentLogs.isNotEmpty()) {
            item {
                TelemetrySectionCard(
                    title = "Live Traffic Log (${live.recentLogs.size})",
                    badgeText = if (cfg.logBlockedTraffic) "LOGGING" else "OFF"
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(onClick = onClearLogs) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Clear logs",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                    live.recentLogs.take(20).forEachIndexed { idx, log ->
                        val tagColor = when (log.action) {
                            TrafficAction.BLOCKED, TrafficAction.FILTERED_DNS -> PulseColors.CoralCrit
                            TrafficAction.ALLOWED_DNS -> PulseColors.EmeraldOk
                        }
                        SpecRow(
                            label = "${fmt.format(Date(log.timestampMillis))} • ${log.protocol} (${log.action.label})",
                            value = log.destination,
                            valueColor = tagColor,
                            showDivider = idx != live.recentLogs.take(20).lastIndex
                        )
                    }
                }
            }
        }
    }

    if (showConfigSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showConfigSheet = false },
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
                        text = "Firewall & NetShield Settings",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }

                item {
                    Text("Upstream DNS Resolver", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DnsProviderPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = cfg.dnsPreset == preset,
                                onClick = { onUpdateConfig { it.copy(dnsPreset = preset) } },
                                label = { Text(preset.label) }
                            )
                        }
                    }
                    if (cfg.dnsPreset == DnsProviderPreset.CUSTOM) {
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = cfg.customDnsIp,
                            onValueChange = { ip -> onUpdateConfig { it.copy(customDnsIp = ip) } },
                            label = { Text("Custom IPv4 DNS Server") },
                            isError = !FirewallConfig.isValidIpv4(cfg.customDnsIp),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                item {
                    SettingSwitchRow(
                        title = "NetShield Ad & Tracker Filter",
                        subtitle = "Block known ad networks and mobile analytics trackers",
                        checked = cfg.blockAdsAndTrackers,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(blockAdsAndTrackers = v) } }
                    )
                }

                item {
                    SettingSwitchRow(
                        title = "Block OEM & App Telemetry",
                        subtitle = "Filter common metrics and telemetry logging endpoints",
                        checked = cfg.blockTelemetryDomains,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(blockTelemetryDomains = v) } }
                    )
                }

                item {
                    SettingSwitchRow(
                        title = "Block IPv6 on Filtered Apps",
                        subtitle = "Prevent IPv6 leaks when blocking apps via VPN",
                        checked = cfg.blockIpv6,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(blockIpv6 = v) } }
                    )
                }

                item {
                    SettingSwitchRow(
                        title = "Auto-Exempt PhonePulse",
                        subtitle = "Keep built-in Speedtest & diagnostics unblocked",
                        checked = cfg.autoProtectPhonePulse,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(autoProtectPhonePulse = v) } }
                    )
                }

                item {
                    SettingSwitchRow(
                        title = "Allow LAN / Bypass",
                        subtitle = "Permit local subnet devices & system bypass",
                        checked = cfg.allowLanTraffic,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(allowLanTraffic = v) } }
                    )
                }

                item {
                    SettingSwitchRow(
                        title = "Live Packet & DNS Logging",
                        subtitle = "Record blocked connections and DNS queries in real time",
                        checked = cfg.logBlockedTraffic,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(logBlockedTraffic = v) } }
                    )
                }

                item {
                    Button(
                        onClick = { showConfigSheet = false },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
