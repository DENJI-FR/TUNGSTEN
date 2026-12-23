package com.phonepulse.monitor.data.speedtest

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

class SpeedTestEngine(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun runTest(
        config: SpeedTestConfig,
        networkLabel: String
    ): Flow<SpeedTestLiveState> = flow {
        var state = SpeedTestLiveState(
            phase = SpeedTestPhase.PING,
            networkLabel = networkLabel
        )
        emit(state)

        // 1. Ping & Jitter phase
        val pingUrl = config.resolvedPingUrl()
        val rtts = mutableListOf<Float>()
        var failures = 0
        val totalProbes = config.pingSamples.coerceIn(3, 30)

        // Warm-up probe to prime DNS + TLS session
        runCatching { measureSinglePingMs(pingUrl, config.connectTimeoutMs) }

        for (i in 0 until totalProbes) {
            val rtt = runCatching { measureSinglePingMs(pingUrl, config.connectTimeoutMs) }.getOrNull()
            if (rtt != null) {
                rtts += rtt
            } else {
                failures++
            }
            val avgPing = if (rtts.isNotEmpty()) rtts.average().toFloat() else null
            val jitter = computeJitterMs(rtts)
            val loss = (failures.toFloat() / (i + 1).toFloat()) * 100f
            state = state.copy(
                phase = SpeedTestPhase.PING,
                progress = (i + 1).toFloat() / totalProbes.toFloat(),
                pingMs = avgPing,
                minPingMs = rtts.minOrNull(),
                maxPingMs = rtts.maxOrNull(),
                jitterMs = jitter,
                packetLossPercent = loss
            )
            emit(state)
            delay(80L)
        }

        if (rtts.isEmpty() && config.mode == SpeedTestMode.PING_ONLY) {
            emit(
                state.copy(
                    phase = SpeedTestPhase.ERROR,
                    errorMessage = "Unable to reach ping endpoint ($pingUrl). Check internet or firewall rules."
                )
            )
            return@flow
        }

        if (config.mode == SpeedTestMode.PING_ONLY) {
            emit(state.copy(phase = SpeedTestPhase.COMPLETE, progress = 1f))
            return@flow
        }

        // 2. Download phase
        if (config.mode == SpeedTestMode.FULL || config.mode == SpeedTestMode.DOWNLOAD_ONLY) {
            state = state.copy(
                phase = SpeedTestPhase.DOWNLOAD,
                progress = 0f,
                currentSpeedMbps = 0f,
                liveSamplesMbps = emptyList()
            )
            emit(state)

            val dlResult = runThroughputPhase(
                isUpload = false,
                url = config.resolvedDownloadUrl(),
                config = config,
                onTick = { tick ->
                    state = state.copy(
                        phase = SpeedTestPhase.DOWNLOAD,
                        progress = tick.progress,
                        currentSpeedMbps = tick.instantMbps,
                        downloadMbps = tick.averageMbps,
                        peakDownloadMbps = maxOf(state.peakDownloadMbps ?: 0f, tick.instantMbps),
                        bytesTransferred = tick.totalBytes,
                        liveSamplesMbps = (state.liveSamplesMbps + tick.instantMbps).takeLast(45)
                    )
                    emit(state)
                }
            )
            if (dlResult.totalBytes == 0L && dlResult.error != null) {
                emit(state.copy(phase = SpeedTestPhase.ERROR, errorMessage = dlResult.error))
                return@flow
            }
        }

        // 3. Upload phase
        if (config.mode == SpeedTestMode.FULL || config.mode == SpeedTestMode.UPLOAD_ONLY) {
            state = state.copy(
                phase = SpeedTestPhase.UPLOAD,
                progress = 0f,
                currentSpeedMbps = 0f,
                liveSamplesMbps = emptyList()
            )
            emit(state)

            val ulResult = runThroughputPhase(
                isUpload = true,
                url = config.resolvedUploadUrl(),
                config = config,
                onTick = { tick ->
                    state = state.copy(
                        phase = SpeedTestPhase.UPLOAD,
                        progress = tick.progress,
                        currentSpeedMbps = tick.instantMbps,
                        uploadMbps = tick.averageMbps,
                        peakUploadMbps = maxOf(state.peakUploadMbps ?: 0f, tick.instantMbps),
                        bytesTransferred = tick.totalBytes,
                        liveSamplesMbps = (state.liveSamplesMbps + tick.instantMbps).takeLast(45)
                    )
                    emit(state)
                }
            )
            if (ulResult.totalBytes == 0L && ulResult.error != null) {
                emit(state.copy(phase = SpeedTestPhase.ERROR, errorMessage = ulResult.error))
                return@flow
            }
        }

        emit(state.copy(phase = SpeedTestPhase.COMPLETE, progress = 1f, currentSpeedMbps = 0f))
    }.flowOn(Dispatchers.IO)

    private data class PhaseTick(
        val progress: Float,
        val instantMbps: Float,
        val averageMbps: Float,
        val totalBytes: Long
    )

    private data class PhaseOutcome(
        val totalBytes: Long,
        val error: String?
    )

    private suspend fun runThroughputPhase(
        isUpload: Boolean,
        url: String,
        config: SpeedTestConfig,
        onTick: suspend (PhaseTick) -> Unit
    ): PhaseOutcome = coroutineScope {
        val totalBytes = AtomicLong(0L)
        val warmupBytes = AtomicLong(0L)
        val active = AtomicBoolean(true)
        val lastError = java.util.concurrent.atomic.AtomicReference<String?>(null)

        val threads = config.parallelThreads.coerceIn(1, 8)
        val durationMs = config.durationLimitSec.coerceIn(3, 60) * 1000L
        val uploadBytesPerWorker = config.uploadSizeMb.coerceIn(1, 100) * 1024L * 1024L
        val payloadChunk = if (isUpload) ByteArray(64 * 1024) { (it % 251).toByte() } else ByteArray(0)

        val workers = List(threads) {
            launch(Dispatchers.IO) {
                while (active.get() && isActive) {
                    var conn: HttpURLConnection? = null
                    try {
                        conn = (URL(url).openConnection() as HttpURLConnection).apply {
                            connectTimeout = config.connectTimeoutMs
                            readTimeout = config.connectTimeoutMs
                            useCaches = false
                            setRequestProperty("Cache-Control", "no-store")
                            if (isUpload) {
                                requestMethod = "POST"
                                doOutput = true
                                setChunkedStreamingMode(64 * 1024)
                            } else {
                                requestMethod = "GET"
                            }
                        }

                        if (isUpload) {
                            conn.outputStream.use { out ->
                                var remaining = uploadBytesPerWorker
                                while (remaining > 0 && active.get() && isActive) {
                                    val toWrite = minOf(payloadChunk.size.toLong(), remaining).toInt()
                                    out.write(payloadChunk, 0, toWrite)
                                    totalBytes.addAndGet(toWrite.toLong())
                                    remaining -= toWrite
                                }
                                out.flush()
                            }
                            runCatching { conn.responseCode }
                            runCatching { conn.inputStream?.close() }
                        } else {
                            val stream: InputStream = conn.inputStream
                            val buffer = ByteArray(32 * 1024)
                            stream.use { input ->
                                while (active.get() && isActive) {
                                    val read = input.read(buffer)
                                    if (read <= 0) break
                                    totalBytes.addAndGet(read.toLong())
                                }
                            }
                        }
                    } catch (t: Throwable) {
                        if (lastError.get() == null) {
                            lastError.set(t.message ?: t::class.java.simpleName)
                        }
                        break
                    } finally {
                        runCatching { conn?.disconnect() }
                    }
                }
            }
        }

        val startTimeNs = System.nanoTime()
        var measureStartNs = startTimeNs
        var warmupDone = !config.useWarmupDiscard
        var prevTickNs = startTimeNs
        var prevTickBytes = 0L
        var emaMbps = 0f

        while (isActive) {
            delay(160L)
            val nowNs = System.nanoTime()
            val elapsedMs = (nowNs - startTimeNs) / 1_000_000L

            if (!warmupDone && elapsedMs >= 500L) {
                warmupDone = true
                measureStartNs = nowNs
                warmupBytes.set(totalBytes.get())
            }

            val curBytes = totalBytes.get()
            val dtSec = ((nowNs - prevTickNs) / 1_000_000_000.0).coerceAtLeast(0.05)
            val deltaBytes = (curBytes - prevTickBytes).coerceAtLeast(0L)
            val rawInstantMbps = bytesPerSecToMbps(deltaBytes / dtSec)
            emaMbps = if (emaMbps == 0f) rawInstantMbps else (emaMbps * 0.55f + rawInstantMbps * 0.45f)

            val effectiveElapsedSec = ((nowNs - measureStartNs) / 1_000_000_000.0).coerceAtLeast(0.1)
            val effectiveBytes = (curBytes - warmupBytes.get()).coerceAtLeast(0L)
            val avgMbps = bytesPerSecToMbps(effectiveBytes / effectiveElapsedSec)

            prevTickNs = nowNs
            prevTickBytes = curBytes

            val progress = (elapsedMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            onTick(
                PhaseTick(
                    progress = progress,
                    instantMbps = emaMbps,
                    averageMbps = avgMbps,
                    totalBytes = curBytes
                )
            )

            val allWorkersDone = workers.all { it.isCompleted }
            if (elapsedMs >= durationMs || allWorkersDone) {
                break
            }
        }

        active.set(false)
        workers.forEach { it.cancel() }

        return@coroutineScope PhaseOutcome(
            totalBytes = totalBytes.get(),
            error = lastError.get()
        )
    }

    private fun measureSinglePingMs(url: String, timeoutMs: Int): Float {
        val startNs = System.nanoTime()
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                setRequestProperty("Cache-Control", "no-store")
            }
            conn.connect()
            conn.inputStream.use { it.read() }
            val endNs = System.nanoTime()
            return ((endNs - startNs) / 1_000_000.0).toFloat()
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    fun loadHistory(): List<SpeedTestHistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SpeedTestHistoryEntry(
                    id = o.optLong("id", i.toLong()),
                    timestampMillis = o.optLong("timestampMillis", 0L),
                    serverName = o.optString("serverName", "Cloudflare"),
                    networkLabel = o.optString("networkLabel", "Unknown"),
                    modeLabel = o.optString("modeLabel", "Full Suite"),
                    threads = o.optInt("threads", 4),
                    pingMs = if (o.has("pingMs") && !o.isNull("pingMs")) o.getDouble("pingMs").toFloat() else null,
                    jitterMs = if (o.has("jitterMs") && !o.isNull("jitterMs")) o.getDouble("jitterMs").toFloat() else null,
                    downloadMbps = if (o.has("downloadMbps") && !o.isNull("downloadMbps")) o.getDouble("downloadMbps").toFloat() else null,
                    uploadMbps = if (o.has("uploadMbps") && !o.isNull("uploadMbps")) o.getDouble("uploadMbps").toFloat() else null
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveHistoryEntry(entry: SpeedTestHistoryEntry): List<SpeedTestHistoryEntry> {
        val updated = (listOf(entry) + loadHistory()).take(25)
        val arr = JSONArray()
        updated.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("timestampMillis", e.timestampMillis)
                put("serverName", e.serverName)
                put("networkLabel", e.networkLabel)
                put("modeLabel", e.modeLabel)
                put("threads", e.threads)
                put("pingMs", e.pingMs?.toDouble())
                put("jitterMs", e.jitterMs?.toDouble())
                put("downloadMbps", e.downloadMbps?.toDouble())
                put("uploadMbps", e.uploadMbps?.toDouble())
            })
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
        return updated
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    companion object {
        private const val PREFS_NAME = "phonepulse_speedtest"
        private const val KEY_HISTORY = "history_json"

        fun bytesPerSecToMbps(bytesPerSec: Double): Float {
            if (bytesPerSec <= 0.0 || !bytesPerSec.isFinite()) return 0f
            return ((bytesPerSec * 8.0) / 1_000_000.0).toFloat()
        }

        fun computeJitterMs(rtts: List<Float>): Float? {
            if (rtts.size < 2) return null
            var sumDiff = 0f
            for (i in 1 until rtts.size) {
                sumDiff += abs(rtts[i] - rtts[i - 1])
            }
            return sumDiff / (rtts.size - 1).toFloat()
        }

        fun formatSpeed(mbps: Float?, unit: SpeedUnit): String {
            if (mbps == null) return "—"
            return when (unit) {
                SpeedUnit.MBPS -> if (mbps >= 100f) {
                    String.format(Locale.US, "%.0f Mbps", mbps)
                } else {
                    String.format(Locale.US, "%.1f Mbps", mbps)
                }
                SpeedUnit.MB_PER_SEC -> {
                    val mbs = mbps / 8f
                    String.format(Locale.US, "%.2f MB/s", mbs)
                }
                SpeedUnit.KBPS -> {
                    val kbps = mbps * 1000f
                    String.format(Locale.US, "%.0f Kbps", kbps)
                }
            }
        }

        fun convertSpeedValue(mbps: Float, unit: SpeedUnit): Float = when (unit) {
            SpeedUnit.MBPS -> mbps
            SpeedUnit.MB_PER_SEC -> mbps / 8f
            SpeedUnit.KBPS -> mbps * 1000f
        }
    }
}
