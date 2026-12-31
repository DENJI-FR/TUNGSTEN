package com.phonepulse.monitor.storage

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.UserHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

enum class CacheSortOrder(val label: String) {
    LARGEST_CACHE("Largest Cache"),
    NAME("Name")
}

data class AppCacheEntry(
    val appName: String,
    val packageName: String,
    val appIcon: Drawable?,
    val cacheBytes: Long,
    val dataBytes: Long,
    val appBytes: Long,
    val isSystemApp: Boolean
)

data class CacheScanResult(
    val hasUsageAccess: Boolean,
    val entries: List<AppCacheEntry>,
    val totalCacheBytes: Long,
    val internalStorageTotalBytes: Long,
    val scannedAppCount: Int,
    val appsWithCacheCount: Int,
    val includeSystemApps: Boolean,
    val scannedAtMs: Long,
    val skippedPackageCount: Int = 0
)

/**
 * Pure Kotlin helpers for filtering, sorting, and computing real cache reclaim diffs.
 */
object CacheAggregation {

    fun filterAndSort(
        entries: List<AppCacheEntry>,
        includeSystemApps: Boolean,
        searchQuery: String,
        sortOrder: CacheSortOrder
    ): List<AppCacheEntry> {
        val query = searchQuery.trim()
        val filtered = entries.filter { entry ->
            val systemMatch = includeSystemApps || !entry.isSystemApp
            val queryMatch = query.isEmpty() ||
                entry.appName.contains(query, ignoreCase = true) ||
                entry.packageName.contains(query, ignoreCase = true)
            systemMatch && queryMatch
        }
        return when (sortOrder) {
            CacheSortOrder.LARGEST_CACHE -> filtered.sortedWith(
                compareByDescending<AppCacheEntry> { it.cacheBytes }
                    .thenBy { it.appName.lowercase() }
            )
            CacheSortOrder.NAME -> filtered.sortedWith(
                compareBy<AppCacheEntry> { it.appName.lowercase() }
                    .thenByDescending { it.cacheBytes }
            )
        }
    }

    fun totalReclaimableBytes(entries: List<AppCacheEntry>): Long =
        entries.sumOf { it.cacheBytes.coerceAtLeast(0L) }

    fun computeActualFreedBytes(beforeBytes: Long, afterBytes: Long): Long =
        (beforeBytes - afterBytes).coerceAtLeast(0L)

    fun buildGuidedQueue(entries: List<AppCacheEntry>): List<AppCacheEntry> =
        entries.filter { it.cacheBytes > 0L }
            .sortedWith(
                compareByDescending<AppCacheEntry> { it.cacheBytes }
                    .thenBy { it.appName.lowercase() }
            )
}

/**
 * Scans per-app cache, data, and APK sizes using Android's real StorageStatsManager API.
 */
class CacheScanner(private val context: Context) {

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    suspend fun scanAppCaches(includeSystemApps: Boolean): CacheScanResult =
        withContext(Dispatchers.IO) {
            val internalTotalBytes = readInternalStorageTotalBytes()
            val nowMs = System.currentTimeMillis()
            if (!hasUsageAccess()) {
                return@withContext CacheScanResult(
                    hasUsageAccess = false,
                    entries = emptyList(),
                    totalCacheBytes = 0L,
                    internalStorageTotalBytes = internalTotalBytes,
                    scannedAppCount = 0,
                    appsWithCacheCount = 0,
                    includeSystemApps = includeSystemApps,
                    scannedAtMs = nowMs,
                    skippedPackageCount = 0
                )
            }

            val storageStatsManager = context.getSystemService(StorageStatsManager::class.java)
            if (storageStatsManager == null) {
                return@withContext CacheScanResult(
                    hasUsageAccess = true,
                    entries = emptyList(),
                    totalCacheBytes = 0L,
                    internalStorageTotalBytes = internalTotalBytes,
                    scannedAppCount = 0,
                    appsWithCacheCount = 0,
                    includeSystemApps = includeSystemApps,
                    scannedAtMs = nowMs,
                    skippedPackageCount = 0
                )
            }

            val pm = context.packageManager
            val launcherPackages = queryLauncherPackages(pm)
            val installedApps = queryInstalledApplications(pm)

            val collected = ArrayList<AppCacheEntry>(installedApps.size.coerceAtMost(256))
            var skipped = 0

            for (appInfo in installedApps) {
                val hasSystemFlag = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isLaunchable = launcherPackages.contains(appInfo.packageName)
                val isSystemApp = hasSystemFlag && !isLaunchable

                if (!includeSystemApps && isSystemApp) {
                    continue
                }

                try {
                    val userHandle = UserHandle.getUserHandleForUid(appInfo.uid)
                    val stats = storageStatsManager.queryStatsForPackage(
                        appInfo.storageUuid,
                        appInfo.packageName,
                        userHandle
                    )
                    val cacheBytes = stats.cacheBytes.coerceAtLeast(0L)
                    val dataBytes = stats.dataBytes.coerceAtLeast(0L)
                    val appBytes = stats.appBytes.coerceAtLeast(0L)

                    val label = runCatching {
                        appInfo.loadLabel(pm).toString().trim().ifEmpty { appInfo.packageName }
                    }.getOrElse { appInfo.packageName }

                    // Avoid inflating memory with icons for zero-cache background system components
                    val shouldLoadIcon = !isSystemApp || cacheBytes > 0L
                    val icon = if (shouldLoadIcon) {
                        runCatching { appInfo.loadIcon(pm) }.getOrNull()
                    } else {
                        null
                    }

                    collected.add(
                        AppCacheEntry(
                            appName = label,
                            packageName = appInfo.packageName,
                            appIcon = icon,
                            cacheBytes = cacheBytes,
                            dataBytes = dataBytes,
                            appBytes = appBytes,
                            isSystemApp = isSystemApp
                        )
                    )
                } catch (_: SecurityException) {
                    skipped++
                } catch (_: PackageManager.NameNotFoundException) {
                    skipped++
                } catch (_: IOException) {
                    skipped++
                } catch (_: Exception) {
                    skipped++
                }
            }

            val sorted = CacheAggregation.filterAndSort(
                entries = collected,
                includeSystemApps = includeSystemApps,
                searchQuery = "",
                sortOrder = CacheSortOrder.LARGEST_CACHE
            )
            val totalCacheBytes = CacheAggregation.totalReclaimableBytes(sorted)

            CacheScanResult(
                hasUsageAccess = true,
                entries = sorted,
                totalCacheBytes = totalCacheBytes,
                internalStorageTotalBytes = internalTotalBytes,
                scannedAppCount = sorted.size,
                appsWithCacheCount = sorted.count { it.cacheBytes > 0L },
                includeSystemApps = includeSystemApps,
                scannedAtMs = nowMs,
                skippedPackageCount = skipped
            )
        }

    private fun queryInstalledApplications(pm: PackageManager): List<ApplicationInfo> =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledApplications(0)
            }
        }.getOrElse { emptyList() }

    private fun queryLauncherPackages(pm: PackageManager): Set<String> =
        runCatching {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            resolveInfos.mapNotNullTo(HashSet()) { it.activityInfo?.packageName }
        }.getOrElse { emptySet() }

    private fun readInternalStorageTotalBytes(): Long =
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.totalBytes.coerceAtLeast(1L)
        }.getOrElse { 1L }
}
