package com.phonepulse.monitor.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phonepulse.monitor.data.firewall.DnsProviderPreset
import com.phonepulse.monitor.data.firewall.FirewallConfig
import com.phonepulse.monitor.data.firewall.FirewallMode
import com.phonepulse.monitor.data.firewall.TrafficAction
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.data.vpn.AppFirewallAction
import com.phonepulse.monitor.data.vpn.FirewallRuleClassifier
import com.phonepulse.monitor.data.vpn.MtuPreset
import com.phonepulse.monitor.data.vpn.TungstenVpnProfile
import com.phonepulse.monitor.data.vpn.UnifiedVpnMode
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.StatusBadge
import com.phonepulse.monitor.ui.theme.PulseColors
import com.phonepulse.monitor.vpn.QuickSettingsHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilesModalSheet(
    profiles: List<TungstenVpnProfile>,
    activeProfileId: String?,
    importFeedback: String?,
    onDismiss: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onToggleFailover: (String) -> Unit,
    onSaveFailover: (String, String?) -> Unit,
    onPickFile: () -> Unit,
    onScanQr: () -> Unit,
    onImportConfText: (String, String?) -> Unit,
    onShowFreeGuide: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    var showManualPaste by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var aliasText by remember { mutableStateOf("") }
    var editingFailoverFor by remember { mutableStateOf<TungstenVpnProfile?>(null) }
    var failoverInput by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "WireGuard Profiles",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Keys encrypted at rest with Android Keystore AES-256-GCM",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onShowFreeGuide) {
                        Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("Free Servers")
                    }
                }
            }

            if (!importFeedback.isNullOrBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = importFeedback,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPickFile,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(5.dp))
                        Text(".conf / .zip", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onScanQr,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(5.dp))
                        Text("Scan QR", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            if (!showManualPaste) {
                                val clip = clipboard.getText()?.text.orEmpty()
                                if (clip.contains("[Interface]") && pasteText.isBlank()) {
                                    pasteText = clip
                                }
                            }
                            showManualPaste = !showManualPaste
                        },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(5.dp))
                        Text("Paste", maxLines = 1)
                    }
                }
            }

            if (showManualPaste) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = aliasText,
                                onValueChange = { aliasText = it },
                                label = { Text("Profile Alias (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = pasteText,
                                onValueChange = { pasteText = it },
                                label = { Text("Paste [Interface] / [Peer] WireGuard config") },
                                minLines = 5,
                                maxLines = 10,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { showManualPaste = false }) {
                                    Text("Cancel")
                                }
                                Button(
                                    onClick = {
                                        onImportConfText(pasteText, aliasText.takeIf { it.isNotBlank() })
                                        pasteText = ""
                                        aliasText = ""
                                        showManualPaste = false
                                    },
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text("Validate & Save")
                                }
                            }
                        }
                    }
                }
            }

            if (profiles.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "No WireGuard profiles yet",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Tungsten never uses fake server locations. Import a real .conf file or QR code from Proton VPN Free, Mullvad, or your own WireGuard server.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(profiles, key = { it.id }) { profile ->
                    val isSelected = profile.id == activeProfileId
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        border = BorderStroke(
                            width = if (isSelected) 1.4.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectProfile(profile.id) }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSelectProfile(profile.id) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = profile.activeEndpoint(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!profile.failoverEndpoint.isNullOrBlank()) {
                                    IconButton(onClick = { onToggleFailover(profile.id) }) {
                                        Icon(
                                            Icons.Rounded.SwapHoriz,
                                            contentDescription = "Switch failover endpoint",
                                            tint = if (profile.usingFailover) PulseColors.AmberWarn else MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                IconButton(onClick = { onDeleteProfile(profile.id) }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete profile",
                                        tint = PulseColors.CoralCrit
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val stackTag = if (profile.hasIpv6Address()) "IPv4+IPv6" else "IPv4 (IPv6 Trapped)"
                                val dnsTag = profile.dnsServers.firstOrNull() ?: "NetShield DNS"
                                Text(
                                    text = "$stackTag • DNS: $dnsTag",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = {
                                        editingFailoverFor = profile
                                        failoverInput = profile.failoverEndpoint.orEmpty()
                                    }
                                ) {
                                    Text(
                                        text = if (profile.failoverEndpoint.isNullOrBlank()) "+ Backup" else "Backup set",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                            if (profile.hasAmneziaParams()) {
                                Text(
                                    text = "Note: AmneziaWG obfuscation keys detected (stored; standard wg-go core uses standard WireGuard framing).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PulseColors.AmberWarn,
                                    modifier = Modifier.padding(start = 12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingFailoverFor?.let { target ->
        AlertDialog(
            onDismissRequest = { editingFailoverFor = null },
            title = { Text("Backup Failover Endpoint") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Optional secondary endpoint (host:port) if ${target.name} stops handshaking after 12s.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = failoverInput,
                        onValueChange = { failoverInput = it },
                        label = { Text("e.g. 198.51.100.2:51820") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveFailover(target.id, failoverInput)
                    editingFailoverFor = null
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingFailoverFor = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun FreeServersGuideDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("How to Add Free WireGuard Servers") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Tungsten never fakes server locations. Import real WireGuard configs in seconds:",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "1. Proton VPN Free Tier: Sign into account.protonvpn.com → Downloads → WireGuard configuration → Choose Free server (e.g. Netherlands, US, Japan) + NetShield Ad-block → Download .conf or scan the QR code.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "2. Self-Hosted WireGuard VPS: Run PiVPN or wg-easy on any Oracle Cloud / Hetzner / AWS VPS and import the peer .conf or QR.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "3. Jio 5G+ Tip: Keep MTU at 1280 (default) to prevent 464XLAT packet stalls.",
                    style = MaterialTheme.typography.labelSmall,
                    color = PulseColors.CyanPrimary
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Got it") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppRulesModalSheet(
    uiState: TelemetryUiState,
    onDismiss: () -> Unit,
    onSearchChange: (String) -> Unit,
    onShowSystemAppsChange: (Boolean) -> Unit,
    onShowSelectedOnlyChange: (Boolean) -> Unit,
    onSetPerAppRule: (String, AppFirewallAction) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cfg = uiState.firewallConfig
    val query = uiState.firewallAppSearch.trim()
    val filteredApps = remember(
        uiState.firewallApps,
        query,
        uiState.firewallShowSystemApps,
        uiState.firewallShowSelectedOnly,
        cfg
    ) {
        uiState.firewallApps.filter { app ->
            val matchesSys = uiState.firewallShowSystemApps || !app.isSystemApp
            val matchesQuery = query.isEmpty() ||
                app.appName.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            val rule = cfg.perAppRules[app.packageName]
            val matchesSelected = !uiState.firewallShowSelectedOnly ||
                rule != null ||
                cfg.blockedPackages.contains(app.packageName) ||
                cfg.bypassPackages.contains(app.packageName)
            matchesSys && matchesQuery && matchesSelected
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    text = "Per-App Firewall Rules",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (cfg.unifiedMode == UnifiedVpnMode.SHIELD_ONLY) {
                        "Tunnel + Shield filters DNS; Blocked drops packets inside TUN (choose Blocklist/Lockdown mode in Settings for full app blocking); Bypass goes direct."
                    } else {
                        "Bypass apps exit directly via carrier/Wi-Fi. Blocked apps are never placed in addDisallowedApplication() so they cannot leak over 5G+; full packet dropping runs in Shield Only / Lockdown."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                OutlinedTextField(
                    value = uiState.firewallAppSearch,
                    onValueChange = onSearchChange,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    label = { Text("Search installed apps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = uiState.firewallShowSystemApps,
                        onClick = { onShowSystemAppsChange(!uiState.firewallShowSystemApps) },
                        label = { Text("System Apps") }
                    )
                    FilterChip(
                        selected = uiState.firewallShowSelectedOnly,
                        onClick = { onShowSelectedOnlyChange(!uiState.firewallShowSelectedOnly) },
                        label = { Text("Custom Rules Only") }
                    )
                }
            }

            itemsIndexed(
                filteredApps,
                key = { idx, app -> "${idx}_${app.packageName}" }
            ) { _, app ->
                val currentAction = cfg.perAppRules[app.packageName]
                    ?: when {
                        cfg.blockedPackages.contains(app.packageName) -> AppFirewallAction.BLOCKED_DROP
                        cfg.bypassPackages.contains(app.packageName) -> AppFirewallAction.BYPASS_VPN
                        else -> AppFirewallAction.TUNNEL_SHIELD
                    }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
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
                            if (app.isSystemApp) {
                                StatusBadge(text = "SYS", color = PulseColors.AmberWarn)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AppFirewallAction.entries.forEach { action ->
                                val selected = currentAction == action
                                val label = when (action) {
                                    AppFirewallAction.TUNNEL_SHIELD -> "Tunnel"
                                    AppFirewallAction.BLOCKED_DROP -> "Blocked"
                                    AppFirewallAction.BYPASS_VPN -> "Bypass"
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSetPerAppRule(app.packageName, action) },
                                    label = { Text(label, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ShieldSettingsModalSheet(
    uiState: TelemetryUiState,
    onDismiss: () -> Unit,
    onUpdateConfig: ((FirewallConfig) -> FirewallConfig) -> Unit,
    onAddCustomDomain: (String) -> Unit,
    onRemoveCustomDomain: (String) -> Unit,
    onRunSelfCheck: () -> Unit,
    onClearLogs: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cfg = uiState.firewallConfig
    var newDomainInput by remember { mutableStateOf("") }
    var qsFeedback by remember { mutableStateOf<String?>(null) }
    var showBypassWarning by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = "Tungsten Shield & VPN Settings",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            // Section 1: VPN Tunnel & Profiles
            item { SectionHeader("1. VPN Tunnel & Transport") }

            item {
                Text("MTU Tuning (5G+ / 464XLAT)", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MtuPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = cfg.mtuPreset == preset,
                            onClick = { onUpdateConfig { it.copy(mtuPreset = preset) } },
                            label = { Text(preset.label) }
                        )
                    }
                }
            }

            item {
                SettingToggleRow(
                    title = "Prefer Profile DNS Inside Tunnel",
                    subtitle = "Use [Interface] DNS from .conf (e.g. Proton 10.2.0.1) over NetShield preset",
                    checked = cfg.preferProfileDns,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(preferProfileDns = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Randomize MTU & Keepalive",
                    subtitle = "Slightly jitter WireGuard MTU & keepalive in High Anonymity mode",
                    checked = cfg.randomizeKeepaliveAndMtu,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(randomizeKeepaliveAndMtu = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Orbot Tor Chaining Exclusion",
                    subtitle = if (uiState.isOrbotInstalled) {
                        "Exempt Orbot (${FirewallRuleClassifier.ORBOT_PACKAGE}) so Tor socks5://127.0.0.1:9050 never loops"
                    } else {
                        "Install Orbot (Tor) to chain SOCKS5 proxy traffic cleanly without TUN loops"
                    },
                    checked = cfg.chainViaOrbot,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(chainViaOrbot = v) } }
                )
            }

            item { HorizontalDivider() }

            // Section 2: Firewall & Kill Switch
            item { SectionHeader("2. Firewall & Kill Switch") }

            item {
                SettingToggleRow(
                    title = "Kill-Switch Blackhole on Drop",
                    subtitle = "Hold routes inside a zero-leak drop TUN if WireGuard disconnects unexpectedly",
                    checked = cfg.killSwitchHoldOnDrop,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(killSwitchHoldOnDrop = v) } }
                )
            }

            item {
                OutlinedButton(
                    onClick = {
                        val intent = Intent("android.net.vpn.SETTINGS").apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(intent) }.onFailure {
                            context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                        }
                    },
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Open Android Always-On VPN & Block Connections")
                }
            }

            if (cfg.unifiedMode == UnifiedVpnMode.SHIELD_ONLY) {
                item {
                    Text("Shield-Only Firewall Sub-Mode", style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.height(6.dp))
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
                }
            }

            item {
                SettingToggleRow(
                    title = "IPv6 Leak Protection",
                    subtitle = "Trap/drop IPv6 inside TUN when profile has no IPv6 address or in Lockdown",
                    checked = cfg.blockIpv6,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(blockIpv6 = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Exclude Private LAN Subnets",
                    subtitle = "Keep 192.168/10/172.16 local devices reachable (Android 13+)",
                    checked = cfg.allowLanTraffic,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(allowLanTraffic = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Auto-Exempt Tungsten",
                    subtitle = "Keep Speedtest & exit check sockets exempt from self-filtering",
                    checked = cfg.autoProtectTungsten,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(autoProtectTungsten = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Allow Socket Bypass (allowBypass)",
                    subtitle = "Default OFF for anti-leak. Warning: lets system apps bypass VPN.",
                    checked = cfg.allowSystemBypass,
                    onCheckedChange = { v ->
                        if (v) showBypassWarning = true else onUpdateConfig { it.copy(allowSystemBypass = false) }
                    }
                )
            }

            item { HorizontalDivider() }

            // Section 3: DNS & Privacy
            item { SectionHeader("3. DNS & Privacy") }

            item {
                Text("NetShield DNS Preset", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DnsProviderPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = cfg.dnsPreset == preset,
                            onClick = { onUpdateConfig { it.copy(dnsPreset = preset) } },
                            label = { Text(preset.label) }
                        )
                    }
                }
            }

            if (cfg.dnsPreset == DnsProviderPreset.CUSTOM) {
                item {
                    OutlinedTextField(
                        value = cfg.customDnsIp,
                        onValueChange = { ip -> onUpdateConfig { it.copy(customDnsIp = ip) } },
                        label = { Text("Custom DNS IPv4") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item {
                SettingToggleRow(
                    title = "Encrypted DNS-over-HTTPS (DoH)",
                    subtitle = "Shield-Only uses HTTPS/443 to bypass ISP UDP/53 blocks",
                    checked = cfg.useEncryptedDoh,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(useEncryptedDoh = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Auto DNS Failover",
                    subtitle = "Fail over cleanly if selected DoH/UDP resolver is unreachable",
                    checked = cfg.autoFailoverDns,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(autoFailoverDns = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "NetShield Ad & Tracker Filter",
                    subtitle = "Block known ad networks and mobile analytics domains",
                    checked = cfg.blockAdsAndTrackers,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(blockAdsAndTrackers = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Block OEM & App Telemetry",
                    subtitle = "Filter manufacturer metrics & crash-telemetry domains",
                    checked = cfg.blockTelemetryDomains,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(blockTelemetryDomains = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Block Browser DoH Bypass",
                    subtitle = "Filter public DoH domains so browsers respect Shield DNS",
                    checked = cfg.blockDohBypass,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(blockDohBypass = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "Strict No-Logs in High Anonymity",
                    subtitle = "Disable in-memory packet/DNS logging automatically in High Anonymity mode",
                    checked = cfg.strictNoLogsInAnonymity,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(strictNoLogsInAnonymity = v) } }
                )
            }

            item {
                SettingToggleRow(
                    title = "In-Memory Packet & DNS Ring Buffer",
                    subtitle = "Wiped automatically on disconnect; zero disk or Logcat logging",
                    checked = cfg.logBlockedTraffic,
                    onCheckedChange = { v -> onUpdateConfig { it.copy(logBlockedTraffic = v) } }
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newDomainInput,
                        onValueChange = { newDomainInput = it },
                        label = { Text("Block custom domain") },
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
                    Spacer(modifier = Modifier.height(6.dp))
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
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }
            }

            item { HorizontalDivider() }

            // Section 4: Diagnostics & Quick Settings
            item { SectionHeader("4. Diagnostics & Nothing Quick Settings") }

            item {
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
                        Text("Pin VPN Tile", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            QuickSettingsHelper.requestPinStatsTile(context) { qsFeedback = it }
                        },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Pin Stats Tile", maxLines = 1)
                    }
                }
                qsFeedback?.let { msg ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(msg, style = MaterialTheme.typography.labelSmall, color = PulseColors.CyanPrimary)
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRunSelfCheck,
                        enabled = !uiState.isFirewallSelfCheckRunning,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (uiState.isFirewallSelfCheckRunning) "Checking..." else "Run Self-Check")
                    }
                    OutlinedButton(
                        onClick = onClearLogs,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Wipe Logs")
                    }
                }
                uiState.firewallSelfCheckReport?.let { report ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = report,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }
        }
    }

    if (showBypassWarning) {
        AlertDialog(
            onDismissRequest = { showBypassWarning = false },
            icon = { Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = PulseColors.AmberWarn) },
            title = { Text("Enable allowBypass?") },
            text = {
                Text(
                    "Allowing system socket bypass lets apps explicitly request direct carrier/Wi-Fi sockets outside the VPN tunnel. Keep this OFF unless debugging a specific casting/banking issue.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateConfig { it.copy(allowSystemBypass = true) }
                    showBypassWarning = false
                }) { Text("Enable Anyway") }
            },
            dismissButton = {
                TextButton(onClick = { showBypassWarning = false }) { Text("Keep Safe (OFF)") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirewallLogsModalSheet(
    uiState: TelemetryUiState,
    onDismiss: () -> Unit,
    onClearLogs: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val live = uiState.firewallLiveStatus
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("In-Memory Activity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "RAM ring buffer only — wiped automatically on disconnect",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onClearLogs) { Text("Wipe") }
            }

            if (live.recentLogs.isEmpty()) {
                Text(
                    text = if (uiState.firewallConfig.effectiveLoggingEnabled()) {
                        "No entries recorded in the current session."
                    } else {
                        "Strict No-Logs active — packet & DNS events are not stored."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(live.recentLogs, key = { it.id }) { entry ->
                        val color = when (entry.action) {
                            TrafficAction.BLOCKED, TrafficAction.BLOCKED_IPV6, TrafficAction.FILTERED_DNS -> PulseColors.CoralCrit
                            TrafficAction.ALLOWED_DNS -> PulseColors.EmeraldOk
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = entry.destination,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${formatter.format(Date(entry.timestampMillis))} • ${entry.protocol} • ${TelemetryFormatters.formatBytes(entry.bytes.toLong())}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StatusBadge(text = entry.action.label, color = color)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun SettingToggleRow(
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
