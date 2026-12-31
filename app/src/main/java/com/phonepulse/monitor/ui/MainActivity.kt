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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Devices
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.phonepulse.monitor.ui.components.DotMatrixText
import com.phonepulse.monitor.ui.components.FloatingPillBottomBar
import com.phonepulse.monitor.ui.components.StatusBadge
import com.phonepulse.monitor.ui.components.TungstenElementLabDialog
import com.phonepulse.monitor.ui.screens.DeviceHubScreen
import com.phonepulse.monitor.ui.screens.OverviewScreen
import com.phonepulse.monitor.ui.screens.SettingsScreen
import com.phonepulse.monitor.ui.screens.SpeedTestScreen
import com.phonepulse.monitor.ui.theme.AppAccentColor
import com.phonepulse.monitor.ui.theme.AppDesignStyle
import com.phonepulse.monitor.ui.theme.FluidMotion
import com.phonepulse.monitor.ui.theme.MotionSpeed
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

    override fun onResume() {
        super.onResume()
        telemetryViewModel.refreshCacheOnResumeOrStart()
    }

    private fun handleShortcutIntent(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_SPEEDTEST) {
            telemetryViewModel.selectTab(MonitorTab.SPEEDTEST)
        }
    }

    companion object {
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

    var secretTapCount by remember { mutableIntStateOf(0) }
    var showWolframLab by remember { mutableStateOf(false) }
    var showCacheSheet by remember { mutableStateOf(false) }

    fun handleSecretTap() {
        secretTapCount++
        if (secretTapCount >= 5) {
            secretTapCount = 0
            showWolframLab = true
        }
    }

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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = ::handleSecretTap
                            )
                        ) {
                            if (appearance.designStyle == AppDesignStyle.NOTHING_STYLE) {
                                DotMatrixText(
                                    text = "TUNGSTEN",
                                    color = MaterialTheme.colorScheme.onBackground,
                                    dotSize = 2.4.dp,
                                    dotGap = 1.0.dp
                                )
                            } else {
                                Text(
                                    text = "Tungsten",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            if (secretTapCount in 2..4) {
                                Spacer(modifier = Modifier.width(4.dp))
                                StatusBadge(
                                    text = "${5 - secretTapCount} to 74W",
                                    color = Color(0xFFFFB454)
                                )
                            }
                        }
                    },
                    actions = {
                        StatusBadge(
                            text = if (uiState.samplingInterval.millis > 0L) {
                                "LIVE • ${uiState.samplingInterval.label}"
                            } else {
                                "PAUSED"
                            },
                            color = if (uiState.samplingInterval.millis > 0L) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                PulseColors.AmberWarn
                            },
                            modifier = Modifier.padding(end = 14.dp)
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
                if (appearance.designStyle == AppDesignStyle.LIQUID_GLASS && appearance.translucencyPercent > 15) {
                    val primaryGlow = MaterialTheme.colorScheme.primary
                    val secondaryGlow = MaterialTheme.colorScheme.secondary
                    val strength = (appearance.translucencyPercent / 100f) * 0.16f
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
                        if (appearance.motionSpeed == MotionSpeed.REDUCED) {
                            fadeIn() togetherWith fadeOut()
                        } else {
                            val forward = targetState.ordinal >= initialState.ordinal
                            val slideIn = slideInHorizontally(
                                animationSpec = FluidMotion.smoothSpring()
                            ) { width -> if (forward) width / 6 else -width / 6 }
                            val slideOut = slideOutHorizontally(
                                animationSpec = FluidMotion.smoothSpring()
                            ) { width -> if (forward) -width / 6 else width / 6 }
                            (slideIn + fadeIn()) togetherWith (slideOut + fadeOut())
                        }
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
                            onExportReport = ::shareTelemetryReport,
                            onEmblemSecretTap = ::handleSecretTap,
                            onSetManualDesignCapacity = viewModel::setManualDesignCapacity,
                            onResetBatteryCalibration = viewModel::resetBatteryCalibration,
                            onOpenBatteryHealth = viewModel::openDevicePowerTab,
                            onGrantUsageAccess = viewModel::grantUsageAccess,
                            onRescanCaches = viewModel::scanAppCaches,
                            onClearAllCachesShizuku = viewModel::clearAllCachesWithShizuku,
                            onStartGuidedClear = viewModel::startGuidedSequentialClear,
                            onAdvanceGuidedClear = viewModel::advanceGuidedClear,
                            onFinishGuidedClear = viewModel::finishGuidedClear,
                            onCancelGuidedClear = viewModel::cancelGuidedClear,
                            onRequestShizukuPermission = viewModel::requestShizukuPermission,
                            onOpenShizukuApp = viewModel::openShizukuApp,
                            onOpenCacheSheet = { showCacheSheet = true }
                        )
                        MonitorTab.DEVICE -> DeviceHubScreen(
                            uiState = uiState,
                            onSelectSubTab = viewModel::selectDeviceSubTab,
                            onPermissionUpdated = viewModel::refreshNow,
                            onToggleLiveSensors = viewModel::setLiveSensorsEnabled,
                            onSensorSearchChange = viewModel::setSensorSearchQuery,
                            onSetManualDesignCapacity = viewModel::setManualDesignCapacity,
                            onResetBatteryCalibration = viewModel::resetBatteryCalibration,
                            onGrantUsageAccess = viewModel::grantUsageAccess,
                            onRescanCaches = viewModel::scanAppCaches,
                            onClearAllCachesShizuku = viewModel::clearAllCachesWithShizuku,
                            onStartGuidedClear = viewModel::startGuidedSequentialClear,
                            onAdvanceGuidedClear = viewModel::advanceGuidedClear,
                            onFinishGuidedClear = viewModel::finishGuidedClear,
                            onCancelGuidedClear = viewModel::cancelGuidedClear,
                            onRequestShizukuPermission = viewModel::requestShizukuPermission,
                            onOpenShizukuApp = viewModel::openShizukuApp,
                            onOpenCacheSheet = { showCacheSheet = true }
                        )
                        MonitorTab.SPEEDTEST -> SpeedTestScreen(
                            uiState = uiState,
                            onUpdateConfig = viewModel::updateSpeedTestConfig,
                            onStartTest = viewModel::startSpeedTest,
                            onStopTest = viewModel::stopSpeedTest,
                            onClearHistory = viewModel::clearSpeedTestHistory
                        )
                        MonitorTab.SETTINGS -> SettingsScreen(
                            uiState = uiState,
                            onUpdateAppearance = viewModel::updateAppearance,
                            onResetAppearance = viewModel::resetAppearance,
                            onSelectSamplingInterval = viewModel::setSamplingInterval,
                            onJumpToTab = viewModel::selectTab,
                            onRunCpuPulse = viewModel::runCpuPulseProbe,
                            onExportReport = ::shareTelemetryReport,
                            onOpenTungstenLab = { showWolframLab = true }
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

        if (showCacheSheet) {
            CacheListSheet(
                state = uiState.cacheState,
                onDismiss = { showCacheSheet = false },
                onSearchQueryChange = viewModel::setCacheSearchQuery,
                onSortOrderChange = viewModel::setCacheSortOrder,
                onToggleIncludeSystemApps = viewModel::setCacheIncludeSystemApps,
                onRescan = viewModel::scanAppCaches,
                onOpenAppInfo = viewModel::openAppInfoForCacheClear
            )
        }

        if (showWolframLab) {
            TungstenElementLabDialog(
                onDismiss = { showWolframLab = false },
                onApplyFilamentGlow = {
                    viewModel.updateAppearance {
                        it.copy(
                            accentColor = AppAccentColor.TUNGSTEN_GLOW,
                            customAccentArgb = null,
                            useDynamicColor = false
                        )
                    }
                }
            )
        }
    }
}

private fun tabIcon(tab: MonitorTab): ImageVector = when (tab) {
    MonitorTab.OVERVIEW -> Icons.Rounded.Dashboard
    MonitorTab.DEVICE -> Icons.Rounded.Devices
    MonitorTab.SPEEDTEST -> Icons.Rounded.Speed
    MonitorTab.SETTINGS -> Icons.Rounded.Settings
}
