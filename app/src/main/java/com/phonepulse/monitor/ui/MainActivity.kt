package com.phonepulse.monitor.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonepulse.monitor.ui.components.FloatingPillBottomBar
import com.phonepulse.monitor.ui.components.StatusBadge
import com.phonepulse.monitor.ui.screens.DeviceHubScreen
import com.phonepulse.monitor.ui.screens.FirewallScreen
import com.phonepulse.monitor.ui.screens.OverviewScreen
import com.phonepulse.monitor.ui.screens.SpeedTestScreen
import com.phonepulse.monitor.ui.theme.FluidMotion
import com.phonepulse.monitor.ui.theme.PhonePulseTheme
import com.phonepulse.monitor.ui.theme.PulseColors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PhonePulseTheme {
                PhonePulseApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhonePulseApp(
    viewModel: TelemetryViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "PhonePulse",
                        fontWeight = FontWeight.Bold
                    )
                },
                actions = {
                    if (uiState.firewallLiveStatus.isRunning) {
                        StatusBadge(
                            text = "VPN ON",
                            color = PulseColors.EmeraldOk,
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                    StatusBadge(
                        text = if (uiState.samplingInterval.millis > 0L) {
                            "LIVE • ${uiState.samplingInterval.label}"
                        } else {
                            "PAUSED"
                        },
                        color = if (uiState.samplingInterval.millis > 0L) {
                            PulseColors.EmeraldOk
                        } else {
                            PulseColors.AmberWarn
                        },
                        modifier = Modifier.padding(end = 12.dp)
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            AnimatedContent(
                targetState = uiState.selectedTab,
                transitionSpec = {
                    val forward = targetState.ordinal >= initialState.ordinal
                    val slideIn = slideInHorizontally(
                        animationSpec = FluidMotion.smoothSpring()
                    ) { width -> if (forward) width / 5 else -width / 5 }
                    val slideOut = slideOutHorizontally(
                        animationSpec = FluidMotion.smoothSpring()
                    ) { width -> if (forward) -width / 5 else width / 5 }

                    (slideIn + fadeIn() + scaleIn(initialScale = 0.97f)) togetherWith
                        (slideOut + fadeOut() + scaleOut(targetScale = 0.97f))
                },
                label = "tab_transition",
                modifier = Modifier.fillMaxSize()
            ) { tab ->
                when (tab) {
                    MonitorTab.OVERVIEW -> OverviewScreen(
                        uiState = uiState,
                        onSelectInterval = viewModel::setSamplingInterval,
                        onRefreshNow = viewModel::refreshNow,
                        onRunCpuPulse = viewModel::runCpuPulseProbe,
                        onExportReport = {
                            val json = viewModel.exportSnapshotJson()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_SUBJECT, "PhonePulse Diagnostics Report")
                                putExtra(Intent.EXTRA_TEXT, json)
                            }
                            context.startActivity(
                                Intent.createChooser(sendIntent, "Export Device Telemetry JSON")
                            )
                        }
                    )
                    MonitorTab.DEVICE -> DeviceHubScreen(
                        uiState = uiState,
                        onSelectSubTab = viewModel::selectDeviceSubTab,
                        onPermissionUpdated = viewModel::refreshNow,
                        onToggleLiveSensors = viewModel::setLiveSensorsEnabled,
                        onSensorSearchChange = viewModel::setSensorSearchQuery
                    )
                    MonitorTab.SPEEDTEST -> SpeedTestScreen(
                        uiState = uiState,
                        onUpdateConfig = viewModel::updateSpeedTestConfig,
                        onStartTest = viewModel::startSpeedTest,
                        onStopTest = viewModel::stopSpeedTest,
                        onClearHistory = viewModel::clearSpeedTestHistory
                    )
                    MonitorTab.FIREWALL -> FirewallScreen(
                        uiState = uiState,
                        onUpdateConfig = viewModel::updateFirewallConfig,
                        onToggleBlockedPkg = viewModel::togglePackageBlocked,
                        onToggleAllowedPkg = viewModel::togglePackageAllowed,
                        onToggleBypassedPkg = viewModel::togglePackageBypassed,
                        onSearchChange = viewModel::setFirewallAppSearch,
                        onShowSystemAppsChange = viewModel::setFirewallShowSystemApps,
                        onShowSelectedOnlyChange = viewModel::setFirewallShowSelectedOnly,
                        onAddCustomDomain = viewModel::addCustomBlockedDomain,
                        onRemoveCustomDomain = viewModel::removeCustomBlockedDomain,
                        onClearLogs = viewModel::clearFirewallLogs
                    )
                }
            }

            FloatingPillBottomBar(
                tabs = MonitorTab.entries,
                selectedTab = uiState.selectedTab,
                tabIcon = ::tabIcon,
                onSelectTab = viewModel::selectTab,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

private fun tabIcon(tab: MonitorTab): ImageVector = when (tab) {
    MonitorTab.OVERVIEW -> Icons.Rounded.Dashboard
    MonitorTab.DEVICE -> Icons.Rounded.Devices
    MonitorTab.SPEEDTEST -> Icons.Rounded.Speed
    MonitorTab.FIREWALL -> Icons.Rounded.Security
}
