package com.phonepulse.monitor.data.collector

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Environment
import android.os.StatFs
import com.phonepulse.monitor.data.model.MemoryStats
import com.phonepulse.monitor.data.model.StoragePartition
import com.phonepulse.monitor.data.model.StorageStats
import java.io.File

class MemoryStorageCollector(context: Context) {

    private val activityManager =
        context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

    fun collectMemory(): MemoryStats {
        val memInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memInfo)

        val total = memInfo.totalMem.coerceAtLeast(1L)
        val avail = memInfo.availMem.coerceIn(0L, total)
        val used = (total - avail).coerceAtLeast(0L)
        val usagePercent = ((used.toDouble() / total.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f)

        val runtime = Runtime.getRuntime()
        val jvmUsed = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
        val jvmMax = runtime.maxMemory().coerceAtLeast(0L)

        val procMem = readProcMemInfo()

        return MemoryStats(
            totalRamBytes = total,
            availableRamBytes = avail,
            usedRamBytes = used,
            ramUsagePercent = usagePercent,
            lowMemoryThresholdBytes = memInfo.threshold,
            isLowMemory = memInfo.lowMemory,
            memoryClassMb = activityManager.memoryClass,
            largeMemoryClassMb = activityManager.largeMemoryClass,
            jvmUsedBytes = jvmUsed,
            jvmMaxBytes = jvmMax,
            nativeHeapAllocatedBytes = Debug.getNativeHeapAllocatedSize(),
            nativeHeapSizeBytes = Debug.getNativeHeapSize(),
            cachedBytes = procMem["Cached"],
            swapTotalBytes = procMem["SwapTotal"],
            swapFreeBytes = procMem["SwapFree"]
        )
    }

    fun collectStorage(): StorageStats {
        val partitions = mutableListOf<StoragePartition>()

        val dataDir = Environment.getDataDirectory()
        val internal = statPartition("Internal Data", dataDir)
        if (internal != null) {
            partitions += internal
        }

        val rootDir = Environment.getRootDirectory()
        statPartition("System Root", rootDir)?.let { partitions += it }

        if (Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED) {
            val extDir = Environment.getExternalStorageDirectory()
            if (extDir != null && extDir.absolutePath != dataDir.absolutePath) {
                statPartition("Shared Storage", extDir)?.let { ext ->
                    // Avoid showing identical underlying size if desired, or keep labeled
                    if (internal == null || ext.totalBytes != internal.totalBytes || ext.availableBytes != internal.availableBytes) {
                        partitions += ext
                    }
                }
            }
        }

        return StorageStats(
            partitions = partitions,
            totalInternalBytes = internal?.totalBytes ?: 0L,
            availableInternalBytes = internal?.availableBytes ?: 0L,
            usedInternalBytes = internal?.usedBytes ?: 0L,
            internalUsagePercent = internal?.usagePercent ?: 0f
        )
    }

    private fun statPartition(label: String, dir: File): StoragePartition? {
        return try {
            val stat = StatFs(dir.absolutePath)
            val total = stat.totalBytes.coerceAtLeast(1L)
            val avail = stat.availableBytes.coerceIn(0L, total)
            val used = (total - avail).coerceAtLeast(0L)
            val pct = ((used.toDouble() / total.toDouble()) * 100.0).toFloat().coerceIn(0f, 100f)
            StoragePartition(
                name = label,
                path = dir.absolutePath,
                totalBytes = total,
                availableBytes = avail,
                usedBytes = used,
                usagePercent = pct
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun readProcMemInfo(): Map<String, Long> {
        return try {
            val lines = File("/proc/meminfo").readLines()
            parseProcMemInfoLines(lines)
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    companion object {
        fun parseProcMemInfoLines(lines: List<String>): Map<String, Long> {
            val result = mutableMapOf<String, Long>()
            for (line in lines) {
                val colonIdx = line.indexOf(':')
                if (colonIdx <= 0) continue
                val key = line.substring(0, colonIdx).trim()
                val rest = line.substring(colonIdx + 1).trim()
                val kb = rest.split(Regex("\\s+")).firstOrNull()?.toLongOrNull() ?: continue
                result[key] = kb * 1024L
            }
            return result
        }
    }
}
