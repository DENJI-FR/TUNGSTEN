package com.phonepulse.monitor.vpn

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import com.phonepulse.monitor.R

object QuickSettingsHelper {

    fun isPinSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun requestPinFirewallTile(context: Context, onResult: (String) -> Unit) {
        requestPinTile(
            context = context,
            serviceClass = TungstenFirewallTileService::class.java,
            label = context.getString(R.string.qs_firewall_label),
            iconRes = R.drawable.ic_qs_shield,
            onResult = onResult
        )
    }

    fun requestPinStatsTile(context: Context, onResult: (String) -> Unit) {
        requestPinTile(
            context = context,
            serviceClass = TungstenStatsTileService::class.java,
            label = context.getString(R.string.qs_stats_label),
            iconRes = R.drawable.ic_qs_pulse,
            onResult = onResult
        )
    }

    private fun requestPinTile(
        context: Context,
        serviceClass: Class<*>,
        label: String,
        iconRes: Int,
        onResult: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onResult("Pull down Quick Settings → tap Edit (pencil) → drag \"$label\" into your tiles.")
            return
        }
        try {
            val sbm = context.getSystemService(StatusBarManager::class.java)
            if (sbm == null) {
                onResult("Open Quick Settings → Edit → drag \"$label\" into your active tiles.")
                return
            }
            sbm.requestAddTileService(
                ComponentName(context, serviceClass),
                label,
                Icon.createWithResource(context, iconRes),
                context.mainExecutor
            ) { resultCode ->
                val msg = when (resultCode) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                        "Added \"$label\" to Quick Settings!"
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                        "\"$label\" is already in Quick Settings."
                    else ->
                        "Dismissed. You can still add \"$label\" from Quick Settings → Edit."
                }
                onResult(msg)
            }
        } catch (_: Throwable) {
            onResult("Open Quick Settings → Edit → drag \"$label\" into your tiles.")
        }
    }
}
