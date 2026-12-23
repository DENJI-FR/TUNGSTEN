package com.phonepulse.monitor.data.collector

import android.os.Build
import android.os.Process
import android.os.SystemClock
import com.phonepulse.monitor.data.model.CpuCoreInfo
import com.phonepulse.monitor.data.model.CpuStats
import java.io.File

class CpuCollector {

    data class ProcStatTimes(val total: Long, val idle: Long)

    private var prevProcStat: ProcStatTimes? = null
    private var prevProcessCpuMs: Long = Process.getElapsedCpuTime()
    private var prevWallTimeMs: Long = SystemClock.elapsedRealtime()
    private var cachedSocModel: String? = null
    private var cachedBogoMips: String? = null

    fun collect(): CpuStats {
        val coreCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()
        val is64Bit = Build.SUPPORTED_64_BIT_ABIS?.isNotEmpty() == true

        if (cachedSocModel == null) {
            cachedSocModel = resolveSocModel()
        }
        if (cachedBogoMips == null) {
            cachedBogoMips = readBogoMips()
        }

        val cores = (0 until coreCount).map { idx ->
            CpuCoreInfo(
                coreIndex = idx,
                currentFreqKhz = readSysLong("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_cur_freq"),
                minFreqKhz = readSysLong("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_min_freq"),
                maxFreqKhz = readSysLong("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq"),
                governor = readSysString("/sys/devices/system/cpu/cpu$idx/cpufreq/scaling_governor")
            )
        }

        val systemUsage = computeSystemCpuUsage()
        val appUsage = computeProcessCpuUsage(coreCount)

        // If /proc/stat is blocked by SELinux (Android 8+), also estimate activity from core frequencies if available
        val freqDerivedUsage = if (systemUsage == null) {
            val ratios = cores.mapNotNull { it.utilizationRatio }
            if (ratios.isNotEmpty()) (ratios.average().toFloat() * 100f).coerceIn(0f, 100f) else null
        } else null

        val effectiveSystemUsage = systemUsage ?: freqDerivedUsage
        val usageLabel = when {
            systemUsage != null -> "/proc/stat"
            freqDerivedUsage != null -> "CPU Freq Scaling"
            else -> "App Process CPU"
        }

        return CpuStats(
            socModel = cachedSocModel ?: Build.HARDWARE,
            hardware = Build.HARDWARE ?: "Unknown",
            board = Build.BOARD ?: "Unknown",
            coreCount = coreCount,
            supportedAbis = abis,
            is64Bit = is64Bit,
            systemCpuUsagePercent = effectiveSystemUsage,
            appCpuUsagePercent = appUsage,
            usageSourceLabel = usageLabel,
            cores = cores,
            bogoMips = cachedBogoMips
        )
    }

    private fun resolveSocModel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val soc = Build.SOC_MODEL
            if (!soc.isNullOrBlank() && soc != Build.UNKNOWN) {
                val mfg = Build.SOC_MANUFACTURER
                return if (!mfg.isNullOrBlank() && mfg != Build.UNKNOWN) "$mfg $soc" else soc
            }
        }
        val cpuInfoHardware = readCpuInfoField("Hardware")
        return cpuInfoHardware ?: Build.HARDWARE ?: "Unknown SoC"
    }

    private fun readBogoMips(): String? = readCpuInfoField("BogoMIPS")

    private fun readCpuInfoField(key: String): String? {
        return try {
            File("/proc/cpuinfo").useLines { lines ->
                lines.firstOrNull { it.startsWith(key, ignoreCase = true) }
                    ?.substringAfter(":")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun computeSystemCpuUsage(): Float? {
        val current = try {
            val firstLine = File("/proc/stat").bufferedReader().use { it.readLine() }
            parseProcStatLine(firstLine)
        } catch (_: Throwable) {
            null
        } ?: return null

        val previous = prevProcStat
        prevProcStat = current
        if (previous == null) return null

        return calculateCpuUsagePercent(previous, current)
    }

    private fun computeProcessCpuUsage(coreCount: Int): Float {
        val nowWall = SystemClock.elapsedRealtime()
        val nowCpu = Process.getElapsedCpuTime()
        val wallDelta = (nowWall - prevWallTimeMs).coerceAtLeast(1L)
        val cpuDelta = (nowCpu - prevProcessCpuMs).coerceAtLeast(0L)
        prevWallTimeMs = nowWall
        prevProcessCpuMs = nowCpu
        val raw = (cpuDelta.toFloat() / (wallDelta.toFloat() * coreCount)) * 100f
        return raw.coerceIn(0f, 100f)
    }

    private fun readSysLong(path: String): Long? {
        return try {
            File(path).readText().trim().toLongOrNull()
        } catch (_: Throwable) {
            null
        }
    }

    private fun readSysString(path: String): String? {
        return try {
            File(path).readText().trim().takeIf { it.isNotEmpty() }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        fun parseProcStatLine(line: String?): ProcStatTimes? {
            if (line.isNullOrBlank() || !line.startsWith("cpu ")) return null
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 5) return null
            val values = parts.drop(1).mapNotNull { it.toLongOrNull() }
            if (values.size < 4) return null
            val idle = values[3] + (values.getOrNull(4) ?: 0L)
            val total = values.sum()
            return ProcStatTimes(total = total, idle = idle)
        }

        fun calculateCpuUsagePercent(prev: ProcStatTimes, curr: ProcStatTimes): Float? {
            val totalDelta = curr.total - prev.total
            val idleDelta = curr.idle - prev.idle
            if (totalDelta <= 0L) return null
            val activeDelta = (totalDelta - idleDelta).coerceAtLeast(0L)
            return ((activeDelta.toDouble() / totalDelta.toDouble()) * 100.0)
                .toFloat()
                .coerceIn(0f, 100f)
        }
    }
}
