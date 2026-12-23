package com.phonepulse.monitor.data.speedtest

import java.util.Locale

enum class SpeedTestMode(val label: String) {
    FULL("Full Suite"),
    PING_ONLY("Ping & Jitter"),
    DOWNLOAD_ONLY("Download Only"),
    UPLOAD_ONLY("Upload Only")
}

enum class SpeedUnit(val label: String) {
    MBPS("Mbps"),
    MB_PER_SEC("MB/s"),
    KBPS("Kbps")
}

enum class SpeedTestServerPreset(
    val displayName: String,
    val description: String,
    val pingUrl: String,
    val downloadUrlTemplate: String,
    val uploadUrl: String,
    val supportsUpload: Boolean = true
) {
    CLOUDFLARE(
        displayName = "Cloudflare Global Edge",
        description = "Anycast low-latency CDN (Ping + Download + Upload)",
        pingUrl = "https://speed.cloudflare.com/__down?bytes=0",
        downloadUrlTemplate = "https://speed.cloudflare.com/__down?bytes=%d",
        uploadUrl = "https://speed.cloudflare.com/__up",
        supportsUpload = true
    ),
    CLOUDFLARE_DNS(
        displayName = "Cloudflare 1.1.1.1 + Edge",
        description = "1.1.1.1 trace latency + Cloudflare throughput",
        pingUrl = "https://1.1.1.1/cdn-cgi/trace",
        downloadUrlTemplate = "https://speed.cloudflare.com/__down?bytes=%d",
        uploadUrl = "https://speed.cloudflare.com/__up",
        supportsUpload = true
    ),
    CUSTOM(
        displayName = "Custom Endpoint",
        description = "Supply your own Ping, Download & Upload URLs",
        pingUrl = "",
        downloadUrlTemplate = "",
        uploadUrl = "",
        supportsUpload = true
    )
}

data class SpeedTestConfig(
    val mode: SpeedTestMode = SpeedTestMode.FULL,
    val serverPreset: SpeedTestServerPreset = SpeedTestServerPreset.CLOUDFLARE,
    val customPingUrl: String = "https://speed.cloudflare.com/__down?bytes=0",
    val customDownloadUrl: String = "https://speed.cloudflare.com/__down?bytes=26214400",
    val customUploadUrl: String = "https://speed.cloudflare.com/__up",
    val parallelThreads: Int = 4,
    val downloadSizeMb: Int = 25,
    val uploadSizeMb: Int = 10,
    val durationLimitSec: Int = 12,
    val pingSamples: Int = 10,
    val unit: SpeedUnit = SpeedUnit.MBPS,
    val connectTimeoutMs: Int = 6000,
    val useWarmupDiscard: Boolean = true
) {
    fun resolvedPingUrl(): String = when (serverPreset) {
        SpeedTestServerPreset.CUSTOM -> customPingUrl.trim().ifEmpty { SpeedTestServerPreset.CLOUDFLARE.pingUrl }
        else -> serverPreset.pingUrl
    }

    fun resolvedDownloadUrl(): String {
        val bytes = downloadSizeMb.coerceIn(1, 200) * 1024L * 1024L
        return when (serverPreset) {
            SpeedTestServerPreset.CUSTOM -> customDownloadUrl.trim().ifEmpty {
                String.format(Locale.US, SpeedTestServerPreset.CLOUDFLARE.downloadUrlTemplate, bytes)
            }
            else -> String.format(Locale.US, serverPreset.downloadUrlTemplate, bytes)
        }
    }

    fun resolvedUploadUrl(): String = when (serverPreset) {
        SpeedTestServerPreset.CUSTOM -> customUploadUrl.trim().ifEmpty { SpeedTestServerPreset.CLOUDFLARE.uploadUrl }
        else -> serverPreset.uploadUrl
    }
}

enum class SpeedTestPhase(val label: String) {
    IDLE("Ready"),
    PING("Measuring Ping & Jitter"),
    DOWNLOAD("Testing Download"),
    UPLOAD("Testing Upload"),
    COMPLETE("Completed"),
    ERROR("Failed")
}

data class SpeedTestLiveState(
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val progress: Float = 0f,
    val currentSpeedMbps: Float = 0f,
    val pingMs: Float? = null,
    val minPingMs: Float? = null,
    val maxPingMs: Float? = null,
    val jitterMs: Float? = null,
    val packetLossPercent: Float = 0f,
    val downloadMbps: Float? = null,
    val peakDownloadMbps: Float? = null,
    val uploadMbps: Float? = null,
    val peakUploadMbps: Float? = null,
    val bytesTransferred: Long = 0L,
    val liveSamplesMbps: List<Float> = emptyList(),
    val networkLabel: String = "Checking...",
    val errorMessage: String? = null
) {
    val isRunning: Boolean
        get() = phase == SpeedTestPhase.PING ||
            phase == SpeedTestPhase.DOWNLOAD ||
            phase == SpeedTestPhase.UPLOAD
}

data class SpeedTestHistoryEntry(
    val id: Long,
    val timestampMillis: Long,
    val serverName: String,
    val networkLabel: String,
    val modeLabel: String,
    val threads: Int,
    val pingMs: Float?,
    val jitterMs: Float?,
    val downloadMbps: Float?,
    val uploadMbps: Float?
)
