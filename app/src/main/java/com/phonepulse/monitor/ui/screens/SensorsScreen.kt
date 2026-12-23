package com.phonepulse.monitor.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.phonepulse.monitor.data.model.TungstenFacts
import com.phonepulse.monitor.ui.TelemetryUiState
import com.phonepulse.monitor.ui.components.SpecRow
import com.phonepulse.monitor.ui.components.TelemetrySectionCard
import com.phonepulse.monitor.ui.theme.PulseColors
import java.util.Locale
import kotlin.math.sqrt

@Composable
fun SensorsScreen(
    uiState: TelemetryUiState,
    onToggleLiveSensors: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val snap = uiState.snapshot
    val live = snap.liveSensors
    val query = uiState.sensorSearchQuery.trim()
    val filteredSensors = remember(snap.sensors, query) {
        if (query.isEmpty()) {
            snap.sensors
        } else {
            snap.sensors.filter {
                it.name.contains(query, ignoreCase = true) ||
                    it.vendor.contains(query, ignoreCase = true) ||
                    it.typeName.contains(query, ignoreCase = true)
            }
        }
    }
    val showEasterEgg = remember(query) { TungstenFacts.matchesEasterEggQuery(query) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            TelemetrySectionCard(
                title = "Live Sensor Stream",
                icon = Icons.Rounded.Sensors,
                badgeText = if (uiState.isLiveSensorsStreaming) "STREAMING" else "IDLE",
                badgeColor = if (uiState.isLiveSensorsStreaming) PulseColors.EmeraldOk else PulseColors.AmberWarn
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Hardware Event Listeners",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(
                        checked = uiState.isLiveSensorsStreaming,
                        onCheckedChange = onToggleLiveSensors
                    )
                }

                SpecRow("Accelerometer (m/s²)", formatTriple(live.accelerometer, withMagnitude = true))
                SpecRow("Gyroscope (rad/s)", formatTriple(live.gyroscope, withMagnitude = false))
                SpecRow("Magnetometer (µT)", formatTriple(live.magnetometer, withMagnitude = true))
                SpecRow(
                    "Ambient Light",
                    live.lightLux?.let { String.format(Locale.US, "%.1f lx", it) } ?: "Waiting / Unavailable"
                )
                SpecRow(
                    "Barometer Pressure",
                    live.pressureHpa?.let { String.format(Locale.US, "%.2f hPa", it) } ?: "Unavailable"
                )
                SpecRow(
                    "Proximity",
                    live.proximityCm?.let { cm ->
                        val max = live.proximityMaxRange
                        if (max != null) {
                            String.format(Locale.US, "%.1f / %.1f cm", cm, max)
                        } else {
                            String.format(Locale.US, "%.1f cm", cm)
                        }
                    } ?: "Waiting / Unavailable",
                    showDivider = false
                )
            }
        }

        item {
            OutlinedTextField(
                value = uiState.sensorSearchQuery,
                onValueChange = onSearchQueryChange,
                leadingIcon = {
                    Icon(imageVector = Icons.Rounded.Search, contentDescription = null)
                },
                label = { Text("Search ${snap.sensors.size} sensors (try '74' or 'wolfram')") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (showEasterEgg) {
            item {
                val fact = remember(query) { TungstenFacts.all[(query.length) % TungstenFacts.all.size] }
                TelemetrySectionCard(
                    title = "Secret Element 74 • ${fact.title}",
                    icon = Icons.Rounded.Science,
                    badgeText = fact.metricBadge,
                    badgeColor = Color(0xFFFFB454)
                ) {
                    Text(
                        text = fact.detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        itemsIndexed(
            filteredSensors,
            key = { index, sensor -> "${index}_${sensor.type}_${sensor.name}" }
        ) { _, sensor ->
            TelemetrySectionCard(
                title = sensor.typeName,
                badgeText = String.format(Locale.US, "%.2f mA", sensor.powerMa),
                badgeColor = MaterialTheme.colorScheme.secondary
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SpecRow("Name", sensor.name)
                    SpecRow("Vendor", sensor.vendor)
                    SpecRow("Max Range / Resolution", "${sensor.maxRange} / ${sensor.resolution}")
                    SpecRow(
                        "Wake-Up / Min Delay",
                        "${if (sensor.isWakeUpSensor) "Wake-Up" else "Non-Wakeup"} • ${sensor.minDelayUs} µs",
                        showDivider = false
                    )
                }
            }
        }
    }
}

private fun formatTriple(values: Triple<Float, Float, Float>?, withMagnitude: Boolean): String {
    if (values == null) return "Waiting / Unavailable"
    val (x, y, z) = values
    return if (withMagnitude) {
        val mag = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
        String.format(Locale.US, "X:%.2f  Y:%.2f  Z:%.2f  (|%.2f|)", x, y, z, mag)
    } else {
        String.format(Locale.US, "X:%.2f  Y:%.2f  Z:%.2f", x, y, z)
    }
}
