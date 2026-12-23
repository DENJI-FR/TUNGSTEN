package com.phonepulse.monitor.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonepulse.monitor.ui.components.StatusBadge
import com.phonepulse.monitor.ui.screens.HardwareScreen
import com.phonepulse.monitor.ui.screens.OverviewScreen
import com.phonepulse.monitor.ui.screens.PowerScreen
import com.phonepulse.monitor.ui.screens.SensorsScreen
import com.phonepulse.monitor.ui.screens.SystemNetworkScreen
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
                    StatusBadge(
                        text = uiState.samplingInterval.label,
                        color = if (uiState.samplingInterval.millis > 0L) {
                            PulseColors.EmeraldOk
                        } else {
                            PulseColors.AmberWarn
                        },
                        modifier = Modifier.padding(end = 12.dp)
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                MonitorTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = uiState.selectedTab == tab,
                        onClick = { viewModel.selectTab(tab) },
                        icon = {
                            Icon(
                                imageVector = tabIcon(tab),
                                contentDescription = tab.title
                            )
                        },
                        label = { Text(tab.title) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (uiState.selectedTab) {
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
                MonitorTab.HARDWARE -> HardwareScreen(uiState = uiState)
                MonitorTab.POWER -> PowerScreen(uiState = uiState)
                MonitorTab.SYSTEM -> SystemNetworkScreen(
                    uiState = uiState,
                    onPermissionUpdated = viewModel::refreshNow
                )
                MonitorTab.SENSORS -> SensorsScreen(
                    uiState = uiState,
                    onToggleLiveSensors = viewModel::setLiveSensorsEnabled,
                    onSearchQueryChange = viewModel::setSensorSearchQuery
                )
            }
        }
    }
}

private fun tabIcon(tab: MonitorTab): ImageVector = when (tab) {
    MonitorTab.OVERVIEW -> Icons.Rounded.Dashboard
    MonitorTab.HARDWARE -> Icons.Rounded.Memory
    MonitorTab.POWER -> Icons.Rounded.BatteryChargingFull
    MonitorTab.SYSTEM -> Icons.Rounded.SettingsApplications
    MonitorTab.SENSORS -> Icons.Rounded.Sensors
}
