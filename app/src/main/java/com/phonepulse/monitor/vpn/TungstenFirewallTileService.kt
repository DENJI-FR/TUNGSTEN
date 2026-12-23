package com.phonepulse.monitor.vpn

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.phonepulse.monitor.R
import com.phonepulse.monitor.data.firewall.FirewallRepository
import com.phonepulse.monitor.data.firewall.FirewallRuntimeBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class TungstenFirewallTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var listenJob: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        listenJob?.cancel()
        listenJob = tileScope.launch {
            FirewallRuntimeBus.liveStatus.collect { status ->
                updateTileUi(status.isRunning, status.blockedPacketCount)
            }
        }
    }

    override fun onStopListening() {
        listenJob?.cancel()
        listenJob = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val isRunning = FirewallRuntimeBus.liveStatus.value.isRunning
        if (isRunning) {
            PulseFirewallVpnService.stop(this)
            updateTileUi(isRunning = false, blockedCount = FirewallRuntimeBus.liveStatus.value.blockedPacketCount)
            return
        }

        val prepareIntent = runCatching { VpnService.prepare(this) }.getOrNull()
        if (prepareIntent == null) {
            PulseFirewallVpnService.start(this)
            updateTileUi(isRunning = true, blockedCount = FirewallRuntimeBus.liveStatus.value.blockedPacketCount)
        } else {
            val consentIntent = Intent(this, VpnPermissionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pending = PendingIntent.getActivity(
                    this,
                    201,
                    consentIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                startActivityAndCollapse(pending)
            } else {
                launchLegacyActivityAndCollapse(consentIntent)
            }
        }
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun launchLegacyActivityAndCollapse(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    private fun updateTileUi(isRunning: Boolean, blockedCount: Long) {
        val tile = qsTile ?: return
        val status = FirewallRuntimeBus.liveStatus.value
        val cfg = runCatching { FirewallRepository(this).loadConfig() }.getOrNull()
        tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_shield)
        tile.label = getString(R.string.qs_firewall_label)
        tile.state = if (isRunning) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (isRunning) {
                val alias = status.activeProfileName
                val modeName = alias ?: cfg?.unifiedMode?.shortTitle ?: "Active"
                if (blockedCount > 0L) "$modeName • $blockedCount blk" else modeName
            } else {
                "Off • Tap to shield"
            }
        }
        tile.updateTile()
    }

    override fun onDestroy() {
        listenJob?.cancel()
        tileScope.cancel()
        super.onDestroy()
    }
}
