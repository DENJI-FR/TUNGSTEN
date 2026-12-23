package com.phonepulse.monitor.vpn

import android.content.Context
import android.net.VpnService
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.util.SharedLibraryLoader
import java.lang.reflect.Method

data class WireGuardLiveStats(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val lastHandshakeEpochSec: Long = 0L
)

/**
 * Single-VpnService wrapper around wireguard-android's `libwg-go.so` JNI symbols on GoBackend.
 * Avoids registering a second VpnService in AndroidManifest so Shield Only, Full VPN + Shield,
 * High Anonymity, and Kill-Switch Blackhole all operate inside PulseFirewallVpnService.
 */
class WireGuardEngine(context: Context) {

    @Volatile
    private var activeHandle: Int = -1

    init {
        SharedLibraryLoader.loadSharedLibrary(context.applicationContext, "wg-go")
    }

    @Synchronized
    fun turnOn(ifName: String, detachedTunFd: Int, uapiConfig: String): Int {
        turnOff()
        val handle = wgTurnOnMethod.invoke(null, ifName, detachedTunFd, uapiConfig) as Int
        if (handle < 0) {
            error("WireGuard Go backend returned activation code $handle")
        }
        activeHandle = handle
        return handle
    }

    fun protectSockets(vpnService: VpnService) {
        val handle = activeHandle
        if (handle < 0) return
        val v4 = runCatching { wgGetSocketV4Method.invoke(null, handle) as Int }.getOrDefault(-1)
        if (v4 >= 0) {
            vpnService.protect(v4)
        }
        val v6 = runCatching { wgGetSocketV6Method.invoke(null, handle) as Int }.getOrDefault(-1)
        if (v6 >= 0) {
            vpnService.protect(v6)
        }
    }

    fun readStats(): WireGuardLiveStats {
        val handle = activeHandle
        if (handle < 0) return WireGuardLiveStats()
        val raw = runCatching { wgGetConfigMethod.invoke(null, handle) as? String }.getOrNull()
            ?: return WireGuardLiveStats()
        return parseUapiStats(raw)
    }

    fun version(): String =
        runCatching { wgVersionMethod.invoke(null) as? String }.getOrNull().orEmpty()

    @Synchronized
    fun turnOff() {
        val handle = activeHandle
        activeHandle = -1
        if (handle >= 0) {
            runCatching { wgTurnOffMethod.invoke(null, handle) }
        }
    }

    fun isUp(): Boolean = activeHandle >= 0

    companion object {
        private val wgTurnOnMethod: Method by lazy {
            GoBackend::class.java.getDeclaredMethod(
                "wgTurnOn",
                String::class.java,
                Int::class.javaPrimitiveType,
                String::class.java
            ).apply { isAccessible = true }
        }

        private val wgTurnOffMethod: Method by lazy {
            GoBackend::class.java.getDeclaredMethod(
                "wgTurnOff",
                Int::class.javaPrimitiveType
            ).apply { isAccessible = true }
        }

        private val wgGetSocketV4Method: Method by lazy {
            GoBackend::class.java.getDeclaredMethod(
                "wgGetSocketV4",
                Int::class.javaPrimitiveType
            ).apply { isAccessible = true }
        }

        private val wgGetSocketV6Method: Method by lazy {
            GoBackend::class.java.getDeclaredMethod(
                "wgGetSocketV6",
                Int::class.javaPrimitiveType
            ).apply { isAccessible = true }
        }

        private val wgGetConfigMethod: Method by lazy {
            GoBackend::class.java.getDeclaredMethod(
                "wgGetConfig",
                Int::class.javaPrimitiveType
            ).apply { isAccessible = true }
        }

        private val wgVersionMethod: Method by lazy {
            GoBackend::class.java.getDeclaredMethod("wgVersion").apply { isAccessible = true }
        }

        internal fun parseUapiStats(raw: String): WireGuardLiveStats {
            var rx = 0L
            var tx = 0L
            var handshake = 0L
            raw.lineSequence().forEach { line ->
                when {
                    line.startsWith("rx_bytes=") -> rx += line.substring(9).toLongOrNull() ?: 0L
                    line.startsWith("tx_bytes=") -> tx += line.substring(9).toLongOrNull() ?: 0L
                    line.startsWith("last_handshake_time_sec=") -> {
                        val sec = line.substring(24).toLongOrNull() ?: 0L
                        if (sec > handshake) handshake = sec
                    }
                }
            }
            return WireGuardLiveStats(rxBytes = rx, txBytes = tx, lastHandshakeEpochSec = handshake)
        }
    }
}
