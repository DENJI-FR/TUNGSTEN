package com.phonepulse.monitor.data.collector

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.wifi.ScanResult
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
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private val wifiManager =
        appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val telephonyManager =
        appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    private val initialRxBytes = safeTrafficBytes { TrafficStats.getTotalRxBytes() } ?: 0L
    private val initialTxBytes = safeTrafficBytes { TrafficStats.getTotalTxBytes() } ?: 0L
    private var prevRxBytes: Long? = null
    private var prevTxBytes: Long? = null
    private var prevSampleTimeMs: Long? = null

    fun collect(): NetworkStats {
        val nowMs = SystemClock.elapsedRealtime()
        val curRx = safeTrafficBytes { TrafficStats.getTotalRxBytes() }
        val curTx = safeTrafficBytes { TrafficStats.getTotalTxBytes() }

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

        val caps = try {
            val activeNetwork = connectivityManager?.activeNetwork
            activeNetwork?.let { connectivityManager?.getNetworkCapabilities(it) }
        } catch (_: Throwable) {
            null
        }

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
        val rawSsid = try {
            wifiInfo?.ssid?.takeIf { it != "<unknown ssid>" && it.isNotBlank() }?.trim('"')
        } catch (_: Throwable) {
            null
        }
        val rssi = wifiInfo?.rssi?.takeIf { it in -126..-1 }
        val linkSpeed = wifiInfo?.linkSpeed?.takeIf { it > 0 }
        val frequency = wifiInfo?.frequency?.takeIf { it > 0 }
        val wifiStd = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifiInfo != null) {
            try {
                when (wifiInfo.wifiStandard) {
                    ScanResult.WIFI_STANDARD_11N -> "Wi-Fi 4 (802.11n)"
                    ScanResult.WIFI_STANDARD_11AC -> "Wi-Fi 5 (802.11ac)"
                    ScanResult.WIFI_STANDARD_11AX -> "Wi-Fi 6 (802.11ax)"
                    ScanResult.WIFI_STANDARD_11BE -> "Wi-Fi 7 (802.11be)"
                    ScanResult.WIFI_STANDARD_LEGACY -> "Wi-Fi Legacy"
                    else -> null
                }
            } catch (_: Throwable) {
                null
            }
        } else null

        val carrier = try {
            telephonyManager?.networkOperatorName?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
        val simState = try {
            telephonyManager?.simState?.let { state ->
                when (state) {
                    TelephonyManager.SIM_STATE_READY -> "Ready"
                    TelephonyManager.SIM_STATE_ABSENT -> "Absent"
                    TelephonyManager.SIM_STATE_PIN_REQUIRED -> "PIN Locked"
                    TelephonyManager.SIM_STATE_PUK_REQUIRED -> "PUK Locked"
                    TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "Network Locked"
                    else -> "Unknown"
                }
            }
        } catch (_: Throwable) {
            null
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

    private inline fun safeTrafficBytes(read: () -> Long): Long? {
        return try {
            read().takeIf { it >= 0L }
        } catch (_: Throwable) {
            null
        }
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
        val hasPhonePerm = try {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.READ_PHONE_STATE
            ) == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }

        if (!hasPhonePerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return "Permission required"
        }

        return try {
            val type = tm.dataNetworkType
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
