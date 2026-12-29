package com.phonepulse.monitor.tiles

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.phonepulse.monitor.R
import com.phonepulse.monitor.data.collector.BatteryThermalCollector
import com.phonepulse.monitor.data.collector.MemoryStorageCollector
import com.phonepulse.monitor.ui.MainActivity
import java.util.Locale
import kotlin.math.roundToInt

class TungstenStatsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshStatsTile()
    }

    override fun onClick() {
        super.onClick()
        refreshStatsTile()
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this,
                202,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pending)
        } else {
            launchLegacyActivityAndCollapse(intent)
        }
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun launchLegacyActivityAndCollapse(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    private fun refreshStatsTile() {
        val tile = qsTile ?: return
        val bat = runCatching { BatteryThermalCollector(this).collectBattery() }.getOrNull()
        val mem = runCatching { MemoryStorageCollector(this).collectMemory() }.getOrNull()

        tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_pulse)
        tile.label = getString(R.string.qs_stats_label)
        tile.state = Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val batText = bat?.let {
                String.format(Locale.US, "%d%% • %.1f°C", it.levelPercent, it.temperatureCelsius)
            } ?: "Live"
            val ramText = mem?.let { "RAM ${it.ramUsagePercent.roundToInt()}%" } ?: ""
            tile.subtitle = listOf(batText, ramText).filter { it.isNotBlank() }.joinToString(" • ")
        }
        tile.updateTile()
    }
}
