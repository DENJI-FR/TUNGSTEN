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
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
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
import com.phonepulse.monitor.vpn.QuickSettingsHelper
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
    onRunSelfCheck: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cfg = uiState.firewallConfig
    val live = uiState.firewallLiveStatus
    var showConfigSheet by remember { mutableStateOf(false) }
    var newDomainInput by remember { mutableStateOf("") }
    var qsPinFeedback by remember { mutableStateOf<String?>(null) }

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
                    title = "Tungsten VPN Firewall",
                    icon = Icons.Rounded.Security,
                    badgeText = if (live.isRunning) "SHIELDED" else "STANDBY",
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
                                text = if (live.isRunning) "Active • ${cfg.mode.title}" else "Firewall Disconnected",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (live.isRunning) {
                                    live.activeFilterSummary
                                } else {
                                    "On-device zero-root VpnService firewall with IPv6 & DoH leak protection."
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
                                text = if (live.isRunning) "Disconnect VPN" else "Activate Shield",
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
                    title = "Nothing OS / Quick Settings Tiles",
                    icon = Icons.Rounded.PushPin,
                    badgeText = if (QuickSettingsHelper.isPinSupported()) "ONE-TAP PIN" else "MANUAL PIN",
                    badgeColor = PulseColors.CyanPrimary
                ) {
                    Text(
                        text = "Pin Tungsten VPN & Live Stats directly into your Nothing Phone Quick Settings shade or lock-screen widgets.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                QuickSettingsHelper.requestPinFirewallTile(context) { msg ->
                                    qsPinFeedback = msg
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pin VPN Tile")
                        }
                        OutlinedButton(
                            onClick = {
                                QuickSettingsHelper.requestPinStatsTile(context) { msg ->
                                    qsPinFeedback = msg
                                }
                            },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Pin Stats Tile")
                        }
                    }
                    qsPinFeedback?.let { feedback ->
                        Text(
                            text = feedback,
                            style = MaterialTheme.typography.labelSmall,
                            color = PulseColors.CyanPrimary
                        )
                    }
                }
            }
        }

        item {
            FluidEntrance(index = 2) {
                TelemetrySectionCard(
                    title = "Leak Shield & Connection Check",
                    icon = Icons.Rounded.VerifiedUser,
                    badgeText = if (!cfg.allowSystemBypass && cfg.blockDohBypass) "HARDENED" else "CUSTOM",
                    badgeColor = if (!cfg.allowSystemBypass && cfg.blockDohBypass) PulseColors.EmeraldOk else PulseColors.AmberWarn
                ) {
                    SpecRow(
                        "DNS Resolver Region",
                        "${cfg.dnsPreset.label} (${cfg.dnsPreset.region})"
                    )
                    SpecRow(
                        "Active Transport",
                        if (live.isRunning) live.activeTransportLabel else "Standby"
                    )
                    SpecRow(
                        "Encrypted DoH + Failover",
                        "${if (cfg.useEncryptedDoh) "DoH ON" else "UDP/53"} • ${if (cfg.autoFailoverDns) "Failover ON" else "Strict"}",
                        valueColor = PulseColors.EmeraldOk
                    )
                    SpecRow(
                        "5G+ Dual-Stack & Private DNS",
                        "IPv4 + IPv6 UDP/53 • Fast TCP/853 Reset",
                        valueColor = PulseColors.EmeraldOk
                    )
                    SpecRow(
                        "Socket Bypass (allowBypass)",
                        if (!cfg.allowSystemBypass) "Disabled (Anti-Leak)" else "Allowed",
                        valueColor = if (!cfg.allowSystemBypass) PulseColors.EmeraldOk else PulseColors.AmberWarn,
                        showDivider = false
                    )
                    Text(
                        text = "How it works: Tungsten protects your phone locally with zero root. DNS lookups use Encrypted DoH across your chosen regional resolver (${cfg.dnsPreset.region}) with automatic failover if a carrier blocks port 53. Allowed web traffic uses your carrier/Wi-Fi IP; masking your public IP across international exit servers requires an external VPN server.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onRunSelfCheck,
                        enabled = !uiState.isFirewallSelfCheckRunning,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (uiState.isFirewallSelfCheckRunning) {
                                "Testing Internet, DoH & Private DNS..."
                            } else {
                                "Test Connectivity, DoH & DNS"
                            }
                        )
                    }
                    uiState.firewallSelfCheckReport?.let { report ->
                        Text(
                            text = report,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item {
            FluidEntrance(index = 3) {
                TelemetrySectionCard(
                    title = "Firewall Mode & Live Counters",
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
                    SpecRow("IPv6 Filtered (Blocklist/Lockdown)", "${live.ipv6PacketsDropped}")
                    SpecRow("Blocked Data", TelemetryFormatters.formatBytes(live.blockedBytes))
                    SpecRow("DNS Cache Hits (<1ms)", "${live.dnsCacheHits}")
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
                FluidEntrance(index = 4) {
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
                FluidEntrance(index = 4) {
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
                            TrafficAction.BLOCKED, TrafficAction.BLOCKED_IPV6, TrafficAction.FILTERED_DNS -> PulseColors.CoralCrit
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
                        text = "Tungsten Shield Settings",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }

                item {
                    Text("Upstream DNS Resolver (Region)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DnsProviderPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = cfg.dnsPreset == preset,
                                onClick = { onUpdateConfig { it.copy(dnsPreset = preset) } },
                                label = { Text("${preset.label} • ${preset.region}") }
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
                        title = "Encrypted DoH Upstream (Port 443)",
                        subtitle = "Encrypt DNS over HTTPS to bypass carrier port-53 blocks on Jio/5G+",
                        checked = cfg.useEncryptedDoh,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(useEncryptedDoh = v) } }
                    )
                }

                item {
                    SettingSwitchRow(
                        title = "Automatic DNS Failover",
                        subtitle = "Auto-switch to healthy DoH if chosen resolver is unreachable",
                        checked = cfg.autoFailoverDns,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(autoFailoverDns = v) } }
                    )
                }

                item {
                    SettingSwitchRow(
                        title = "Block IPv6 on App Blocklist/Lockdown",
                        subtitle = "Prevent IPv6 bypass when blocking specific apps or in Lockdown",
                        checked = cfg.blockIpv6,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(blockIpv6 = v) } }
                    )
                }

                item {
                    SettingSwitchRow(
                        title = "Block Browser DoH Bypass",
                        subtitle = "Block public DNS-over-HTTPS endpoints so browsers use NetShield",
                        checked = cfg.blockDohBypass,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(blockDohBypass = v) } }
                    )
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
                        title = "Auto-Exempt Tungsten",
                        subtitle = "Keep built-in Speedtest & diagnostics unblocked",
                        checked = cfg.autoProtectTungsten,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(autoProtectTungsten = v) } }
                    )
                }

                item {
                    SettingSwitchRow(
                        title = "Exclude Private LAN Subnets",
                        subtitle = "Keep 192.168/10/172.16 local Wi-Fi devices reachable (Android 13+)",
                        checked = cfg.allowLanTraffic,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(allowLanTraffic = v) } }
                    )
                }

                item {
                    SettingSwitchRow(
                        title = "Allow Socket Bypass (allowBypass)",
                        subtitle = "Keep OFF for strict anti-leak; only enable if an app needs direct socket bind",
                        checked = cfg.allowSystemBypass,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(allowSystemBypass = v) } }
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
