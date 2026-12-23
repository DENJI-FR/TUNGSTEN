package com.phonepulse.monitor.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.phonepulse.monitor.data.model.TelemetryFormatters
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.SparklineChart
import com.phonepulse.monitor.ui.components.SpecRow
import com.phonepulse.monitor.ui.components.TelemetrySectionCard
import com.phonepulse.monitor.ui.theme.PulseColors

@Composable
fun SystemNetworkScreen(
    uiState: TelemetryUiState,
    onPermissionUpdated: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val snap = uiState.snapshot
    val net = snap.network
    val sw = snap.software

    val hasPhonePerm = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_PHONE_STATE
    ) == PackageManager.PERMISSION_GRANTED
    val hasLocPerm = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        onPermissionUpdated()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TelemetrySectionCard(
                title = "Live Network & Throughput",
                icon = Icons.Rounded.Wifi,
                badgeText = if (net.isConnected) net.transportType else "Offline",
                badgeColor = if (net.isConnected) PulseColors.EmeraldOk else PulseColors.CoralCrit
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SparklineChart(
                        values = snap.history.networkRxKbps,
                        lineColor = PulseColors.TealAccent,
                        minValue = 0f,
                        modifier = Modifier.weight(1f)
                    )
                    SparklineChart(
                        values = snap.history.networkTxKbps,
                        lineColor = PulseColors.CyanPrimary,
                        minValue = 0f,
                        modifier = Modifier.weight(1f)
                    )
                }
                SpecRow("Download Speed (RX)", TelemetryFormatters.formatBytesPerSec(net.rxBytesPerSec))
                SpecRow("Upload Speed (TX)", TelemetryFormatters.formatBytesPerSec(net.txBytesPerSec))
                SpecRow(
                    "Session Traffic",
                    "↓ ${TelemetryFormatters.formatBytes(net.totalSessionRxBytes)} / ↑ ${TelemetryFormatters.formatBytes(net.totalSessionTxBytes)}"
                )
                SpecRow("Internet Validated", if (net.isValidated) "Yes" else "No")
                SpecRow("Metered / VPN", "${if (net.isMetered) "Metered" else "Unmetered"} • ${if (net.isVpnActive) "VPN On" else "No VPN"}")
                if (net.downstreamBandwidthKbps > 0 || net.upstreamBandwidthKbps > 0) {
                    SpecRow(
                        "Reported Link Capacity",
                        "↓ ${net.downstreamBandwidthKbps / 1000} Mbps / ↑ ${net.upstreamBandwidthKbps / 1000} Mbps"
                    )
                }
                net.wifiStandardLabel?.let { SpecRow("Wi-Fi Standard", it) }
                net.wifiSsid?.let { SpecRow("Wi-Fi SSID", it) }
                net.wifiRssiDbm?.let { SpecRow("Wi-Fi Signal (RSSI)", "$it dBm") }
                net.wifiLinkSpeedMbps?.let { SpecRow("Wi-Fi Link Speed", "$it Mbps") }
                net.wifiFrequencyMhz?.let { SpecRow("Wi-Fi Frequency", "$it MHz") }
                net.cellularCarrier?.let { SpecRow("Cellular Carrier", it) }
                net.cellularNetworkType?.let { SpecRow("Cellular Type", it) }
                net.simStateLabel?.let {
                    SpecRow(
                        "SIM State",
                        it,
                        showDivider = !hasPhonePerm || !hasLocPerm
                    )
                }

                if (!hasPhonePerm || !hasLocPerm) {
                    OutlinedButton(
                        onClick = {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.READ_PHONE_STATE,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = null
                        )
                        Text(
                            text = " Grant Optional Radio / Wi-Fi SSID Permission",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        item {
            TelemetrySectionCard(
                title = "Android OS & Firmware",
                icon = Icons.Rounded.Android,
                badgeText = "API ${sw.apiLevel}"
            ) {
                SpecRow("Manufacturer / Brand", "${sw.manufacturer} (${sw.deviceBrand})")
                SpecRow("Model / Code Name", "${sw.model} (${sw.deviceCodeName})")
                SpecRow("Android Release", sw.androidVersion)
                SpecRow("Security Patch", sw.securityPatch)
                SpecRow("Build Display", sw.buildDisplay)
                SpecRow("Build Type / Tags", "${sw.buildType} / ${sw.buildTags}")
                SpecRow("Kernel Version", sw.kernelVersion)
                SpecRow("ART VM Version", sw.vmVersion)
                SpecRow("Bootloader", sw.bootloader)
                SpecRow("Radio / Baseband", sw.radioVersion)
                SpecRow("Fingerprint", sw.fingerprint, showDivider = false)
            }
        }

        item {
            TelemetrySectionCard(
                title = "Runtime & Software Environment",
                icon = Icons.Rounded.Schedule
            ) {
                val deepSleepPct = if (sw.elapsedRealtimeMillis > 0L) {
                    (sw.deepSleepMillis.toFloat() / sw.elapsedRealtimeMillis.toFloat()) * 100f
                } else 0f

                SpecRow("Time Since Boot", TelemetryFormatters.formatDuration(sw.elapsedRealtimeMillis))
                SpecRow("Active Awake Uptime", TelemetryFormatters.formatDuration(sw.uptimeMillis))
                SpecRow(
                    "Deep Sleep",
                    "${TelemetryFormatters.formatDuration(sw.deepSleepMillis)} (${TelemetryFormatters.formatPercent(deepSleepPct)})"
                )
                SpecRow("USB Debugging (ADB)", if (sw.isAdbEnabled) "Enabled" else "Disabled")
                SpecRow("Developer Options", if (sw.isDeveloperOptionsEnabled) "Enabled" else "Disabled")
                SpecRow("Locale / Time Zone", "${sw.locale} • ${sw.timeZone}")
                SpecRow("Launchable Apps", "${sw.launchableAppCount}")
                SpecRow(
                    "Installed Packages",
                    "${sw.totalInstalledCount} (${sw.userAppCount} user, ${sw.systemAppCount} system)",
                    showDivider = false
                )
            }
        }
    }
}
