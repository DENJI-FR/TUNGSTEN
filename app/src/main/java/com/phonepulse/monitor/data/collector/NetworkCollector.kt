package com.phonepulse.monitor.data.collector

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.phonepulse.monitor.data.model.NetworkStats

class NetworkCollector(context: Context) {

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val telephonyManager =
        appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    private val initialRxBytes = TrafficStats.getTotalRxBytes().takeIf { it >= 0L } ?: 0L
    private val initialTxBytes = TrafficStats.getTotalTxBytes().takeIf { it >= 0L } ?: 0L
    private var prevRxBytes: Long? = null
    private var prevTxBytes: Long? = null
    private var prevSampleTimeMs: Long? = null

    fun collect(): NetworkStats {
        val nowMs = SystemClock.elapsedRealtime()
        val curRx = TrafficStats.getTotalRxBytes().takeIf { it >= 0L }
        val curTx = TrafficStats.getTotalTxBytes().takeIf { it >= 0L }

        var rxPerSec = 0L
        var txPerSec = 0L
        val lastMs = prevSampleTimeMs
        if (lastMs != null && nowMs > lastMs) {
            val dtSec = (nowMs - lastMs) / 1000.0
            if (curRx != null && prevRxBytes != null) {
                val deltaRx = (curRx - prevRxBytes!!).coerceAtLeast(0L)
                rxPerSec = (deltaRx / dtSec).toLong()
            }
            if (curTx != null && prevTxBytes != null) {
                val deltaTx = (curTx - prevTxBytes!!).coerceAtLeast(0L)
                txPerSec = (deltaTx / dtSec).toLong()
            }
        }
        prevRxBytes = curRx
        prevTxBytes = curTx
        prevSampleTimeMs = nowMs

        val sessionRx = if (curRx != null) (curRx - initialRxBytes).coerceAtLeast(0L) else 0L
        val sessionTx = if (curTx != null) (curTx - initialTxBytes).coerceAtLeast(0L) else 0L

        val activeNetwork = connectivityManager.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }

        val isConnected = caps != null &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val isMetered = caps?.let {
            !it.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        } ?: false
        val isVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

        val transportLabel = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
            else -> "Other"
        }

        val wifiInfo = extractWifiInfo(caps)
        val rawSsid = wifiInfo?.ssid?.takeIf { it != "<unknown ssid>" && it.isNotBlank() }
            ?.trim('"')
        val rssi = wifiInfo?.rssi?.takeIf { it > -127 && it < 0 }
        val linkSpeed = wifiInfo?.linkSpeed?.takeIf { it > 0 }
        val frequency = wifiInfo?.frequency?.takeIf { it > 0 }
        val wifiStd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null) {
            when (wifiInfo.wifiStandard) {
                4 -> "Wi-Fi 4 (802.11n)"
                5 -> "Wi-Fi 5 (802.11ac)"
                6 -> "Wi-Fi 6 (802.11ax)"
                8 -> "Wi-Fi 7 (802.11be)"
                else -> null
            }
        } else null

        val carrier = telephonyManager?.networkOperatorName?.takeIf { it.isNotBlank() }
        val simState = telephonyManager?.simState?.let { state ->
            when (state) {
                TelephonyManager.SIM_STATE_READY -> "Ready"
                TelephonyManager.SIM_STATE_ABSENT -> "Absent"
                TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN Locked"
                TelephonyManager.SIM_STATE_PUK_REQUIRED -> "PUK Locked"
                TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "Network Locked"
                else -> "Unknown"
            }
        }

        val cellularType = readCellularType()
        val signalLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                telephonyManager?.signalStrength?.level
            } catch (_: Throwable) {
                null
            }
        } else null

        return NetworkStats(
            isConnected = isConnected,
            transportType = transportLabel,
            isMetered = isMetered,
            isValidated = isValidated,
            isVpnActive = isVpn,
            downstreamBandwidthKbps = caps?.linkDownstreamBandwidthKbps ?: 0,
            upstreamBandwidthKbps = caps?.linkUpstreamBandwidthKbps ?: 0,
            rxBytesPerSec = rxPerSec,
            txBytesPerSec = txPerSec,
            totalSessionRxBytes = sessionRx,
            totalSessionTxBytes = sessionTx,
            wifiSsid = rawSsid,
            wifiRssiDbm = rssi,
            wifiLinkSpeedMbps = linkSpeed,
            wifiFrequencyMhz = frequency,
            wifiStandardLabel = wifiStd,
            cellularCarrier = carrier,
            cellularNetworkType = cellularType,
            simStateLabel = simState,
            cellularSignalLevel = signalLevel
        )
    }

    @Suppress("DEPRECATION")
    private fun extractWifiInfo(caps: NetworkCapabilities?): WifiInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                (caps?.transportInfo as? WifiInfo) ?: wifiManager?.connectionInfo
            } else {
                wifiManager?.connectionInfo
            }
        } catch (_: Throwable) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private fun readCellularType(): String? {
        val tm = telephonyManager ?: return null
        val hasPhonePerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPhonePerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return "Permission required"
        }

        return try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                tm.dataNetworkType
            } else {
                tm.networkType
            }
            when (type) {
                TelephonyManager.NETWORK_TYPE_NR -> "5G NR"
                TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
                TelephonyManager.NETWORK_TYPE_HSPAP -> "3G HSPA+"
                TelephonyManager.NETWORK_TYPE_HSPA,
                TelephonyManager.NETWORK_TYPE_HSDPA,
                TelephonyManager.NETWORK_TYPE_HSUPA -> "3G HSPA"
                TelephonyManager.NETWORK_TYPE_UMTS -> "3G UMTS"
                TelephonyManager.NETWORK_TYPE_EDGE -> "2G EDGE"
                TelephonyManager.NETWORK_TYPE_GPRS -> "2G GPRS"
                TelephonyManager.NETWORK_TYPE_UNKNOWN -> "Unknown"
                else -> "Mobile ($type)"
            }
        } catch (_: SecurityException) {
            "Permission required"
        } catch (_: Throwable) {
            null
        }
    }
}
