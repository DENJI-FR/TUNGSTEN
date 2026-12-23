package com.phonepulse.monitor.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
import com.phonepulse.monitor.ui.screens.SettingsScreen
import com.phonepulse.monitor.ui.screens.SpeedTestScreen
import com.phonepulse.monitor.ui.theme.AppDesignStyle
import com.phonepulse.monitor.ui.theme.FluidMotion
import com.phonepulse.monitor.ui.theme.PhonePulseTheme
import com.phonepulse.monitor.ui.theme.PulseColors

class MainActivity : ComponentActivity() {

    private val telemetryViewModel: TelemetryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShortcutIntent(intent)
        setContent {
            val uiState by telemetryViewModel.uiState.collectAsStateWithLifecycle()
            PhonePulseTheme(appearance = uiState.appearance) {
                TungstenApp(viewModel = telemetryViewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShortcutIntent(intent)
    }

    private fun handleShortcutIntent(intent: Intent?) {
        when (intent?.action) {
            ACTION_OPEN_FIREWALL -> telemetryViewModel.selectTab(MonitorTab.FIREWALL)
            ACTION_OPEN_SPEEDTEST -> telemetryViewModel.selectTab(MonitorTab.SPEEDTEST)
        }
    }

    companion object {
        const val ACTION_OPEN_FIREWALL = "com.phonepulse.monitor.ACTION_OPEN_FIREWALL"
        const val ACTION_OPEN_SPEEDTEST = "com.phonepulse.monitor.ACTION_OPEN_SPEEDTEST"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TungstenApp(
    viewModel: TelemetryViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val appearance = uiState.appearance

    fun shareTelemetryReport() {
        val json = viewModel.exportSnapshotJson()
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_SUBJECT, "Tungsten Diagnostics Report")
            putExtra(Intent.EXTRA_TEXT, json)
        }
        context.startActivity(
            Intent.createChooser(sendIntent, "Export Tungsten Telemetry JSON")
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = if (appearance.designStyle == AppDesignStyle.NOTHING_STYLE) "TUNGSTEN" else "Tungsten",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        if (uiState.firewallLiveStatus.isRunning) {
                            StatusBadge(
                                text = "SHIELD ON",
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
                // Soft ambient backdrop glow in Liquid Glass mode so translucency reveals rich depth
                if (appearance.designStyle == AppDesignStyle.LIQUID_GLASS && appearance.translucencyPercent > 15) {
                    val primaryGlow = MaterialTheme.colorScheme.primary
                    val secondaryGlow = MaterialTheme.colorScheme.secondary
                    val strength = (appearance.translucencyPercent / 100f) * 0.18f
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(primaryGlow.copy(alpha = strength), Color.Transparent),
                                center = Offset(size.width * 0.18f, size.height * 0.18f),
                                radius = size.width * 0.65f
                            ),
                            radius = size.width * 0.65f,
                            center = Offset(size.width * 0.18f, size.height * 0.18f)
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(secondaryGlow.copy(alpha = strength * 0.85f), Color.Transparent),
                                center = Offset(size.width * 0.85f, size.height * 0.72f),
                                radius = size.width * 0.60f
                            ),
                            radius = size.width * 0.60f,
                            center = Offset(size.width * 0.85f, size.height * 0.72f)
                        )
                    }
                }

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
                            onExportReport = ::shareTelemetryReport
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
                            onClearLogs = viewModel::clearFirewallLogs,
                            onRunSelfCheck = viewModel::runFirewallSelfCheck
                        )
                        MonitorTab.SETTINGS -> SettingsScreen(
                            uiState = uiState,
                            onUpdateAppearance = viewModel::updateAppearance,
                            onResetAppearance = viewModel::resetAppearance,
                            onSelectSamplingInterval = viewModel::setSamplingInterval,
                            onJumpToTab = viewModel::selectTab,
                            onRunCpuPulse = viewModel::runCpuPulseProbe,
                            onExportReport = ::shareTelemetryReport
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
}

private fun tabIcon(tab: MonitorTab): ImageVector = when (tab) {
    MonitorTab.OVERVIEW -> Icons.Rounded.Dashboard
    MonitorTab.DEVICE -> Icons.Rounded.Devices
    MonitorTab.SPEEDTEST -> Icons.Rounded.Speed
    MonitorTab.FIREWALL -> Icons.Rounded.Security
    MonitorTab.SETTINGS -> Icons.Rounded.Settings
}
