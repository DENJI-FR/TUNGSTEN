package com.phonepulse.monitor.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.phonepulse.monitor.ui.DeviceSubTab
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.theme.FluidMotion

@Composable
fun DeviceHubScreen(
    uiState: TelemetryUiState,
    onSelectSubTab: (DeviceSubTab) -> Unit,
    onPermissionUpdated: () -> Unit,
    onToggleLiveSensors: (Boolean) -> Unit,
    onSensorSearchChange: (String) -> Unit,
    onSetManualDesignCapacity: (Int?) -> Unit,
    onResetBatteryCalibration: () -> Unit,
    onGrantUsageAccess: () -> Unit = {},
    onRescanCaches: () -> Unit = {},
    onClearAllCachesShizuku: () -> Unit = {},
    onStartGuidedClear: () -> Unit = {},
    onAdvanceGuidedClear: () -> Unit = {},
    onFinishGuidedClear: () -> Unit = {},
    onCancelGuidedClear: () -> Unit = {},
    onRequestShizukuPermission: () -> Unit = {},
    onOpenShizukuApp: () -> Unit = {},
    onOpenCacheSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tabs = DeviceSubTab.entries
    val selectedIndex = tabs.indexOf(uiState.selectedDeviceSubTab).coerceAtLeast(0)

    val isNothing = com.phonepulse.monitor.ui.theme.LocalAppearance.current.designStyle ==
        com.phonepulse.monitor.ui.theme.AppDesignStyle.NOTHING_STYLE

    Column(modifier = modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (isNothing) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
            )
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .padding(4.dp)
            ) {
                val pillWidth = maxWidth / tabs.size.coerceAtLeast(1)
                val indicatorOffset by animateDpAsState(
                    targetValue = pillWidth * selectedIndex,
                    animationSpec = FluidMotion.bouncySpring(),
                    label = "subtab_slide"
                )

                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(pillWidth)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (isNothing) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
                        )
                )

                Row(modifier = Modifier.fillMaxSize()) {
                    tabs.forEach { tab ->
                        val isSelected = tab == uiState.selectedDeviceSubTab
                        val textColor by animateColorAsState(
                            targetValue = if (isSelected) {
                                if (isNothing) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = tween(200),
                            label = "subtab_text"
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onSelectSubTab(tab) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        AnimatedContent(
            targetState = uiState.selectedDeviceSubTab,
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                val slideIn = slideInHorizontally(FluidMotion.smoothSpring()) { if (forward) it / 5 else -it / 5 }
                val slideOut = slideOutHorizontally(FluidMotion.smoothSpring()) { if (forward) -it / 5 else it / 5 }
                (slideIn + fadeIn()) togetherWith (slideOut + fadeOut())
            },
            label = "device_subtab",
            modifier = Modifier.weight(1f)
        ) { subTab ->
            when (subTab) {
                DeviceSubTab.HARDWARE -> HardwareScreen(
                    uiState = uiState,
                    onGrantUsageAccess = onGrantUsageAccess,
                    onRescanCaches = onRescanCaches,
                    onClearAllCachesShizuku = onClearAllCachesShizuku,
                    onStartGuidedClear = onStartGuidedClear,
                    onAdvanceGuidedClear = onAdvanceGuidedClear,
                    onFinishGuidedClear = onFinishGuidedClear,
                    onCancelGuidedClear = onCancelGuidedClear,
                    onRequestShizukuPermission = onRequestShizukuPermission,
                    onOpenShizukuApp = onOpenShizukuApp,
                    onOpenCacheSheet = onOpenCacheSheet
                )
                DeviceSubTab.POWER -> PowerScreen(
                    uiState = uiState,
                    onSetManualDesignCapacity = onSetManualDesignCapacity,
                    onResetCalibration = onResetBatteryCalibration
                )
                DeviceSubTab.SYSTEM -> SystemNetworkScreen(
                    uiState = uiState,
                    onPermissionUpdated = onPermissionUpdated
                )
                DeviceSubTab.SENSORS -> SensorsScreen(
                    uiState = uiState,
                    onToggleLiveSensors = onToggleLiveSensors,
                    onSearchQueryChange = onSensorSearchChange
                )
            }
        }
    }
}
