package com.phonepulse.monitor.storage

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import com.phonepulse.monitor.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

enum class ShizukuStatus(val badgeLabel: String) {
    READY("Instant Mode (Shizuku)"),
    PERMISSION_REQUIRED("Shizuku Auth Needed"),
    NOT_RUNNING("Guided Mode"),
    NOT_INSTALLED("Guided Mode")
}

sealed interface CacheClearOutcome {
    data class ShizukuCleared(
        val beforeBytes: Long,
        val afterBytes: Long,
        val freedBytes: Long,
        val commandOutput: String
    ) : CacheClearOutcome

    data class ShizukuFailed(val message: String) : CacheClearOutcome
}

data class GuidedClearSession(
    val queue: List<AppCacheEntry>,
    val currentIndex: Int,
    val startedTotalBytes: Long,
    val openedPackages: Set<String> = emptySet()
) {
    val currentApp: AppCacheEntry?
        get() = queue.getOrNull(currentIndex)

    val nextApp: AppCacheEntry?
        get() = queue.getOrNull(currentIndex + 1)

    val hasNext: Boolean
        get() = currentIndex + 1 < queue.size
}

data class CacheUiState(
    val hasUsageAccess: Boolean = false,
    val isScanning: Boolean = false,
    val isClearing: Boolean = false,
    val hasScannedOnce: Boolean = false,
    val rawEntries: List<AppCacheEntry> = emptyList(),
    val filteredEntries: List<AppCacheEntry> = emptyList(),
    val totalCacheBytes: Long = 0L,
    val internalStorageTotalBytes: Long = 1L,
    val scannedAppCount: Int = 0,
    val appsWithCacheCount: Int = 0,
    val skippedPackageCount: Int = 0,
    val includeSystemApps: Boolean = false,
    val searchQuery: String = "",
    val sortOrder: CacheSortOrder = CacheSortOrder.LARGEST_CACHE,
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val guidedSession: GuidedClearSession? = null,
    val lastFreedBytes: Long? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val lastScannedAtMs: Long? = null
)

object GuidedSessionController {
    fun start(entries: List<AppCacheEntry>, totalCacheBytes: Long): GuidedClearSession? {
        val queue = CacheAggregation.buildGuidedQueue(entries)
        if (queue.isEmpty()) return null
        return GuidedClearSession(
            queue = queue,
            currentIndex = 0,
            startedTotalBytes = totalCacheBytes,
            openedPackages = setOf(queue.first().packageName)
        )
    }

    fun advance(session: GuidedClearSession): GuidedClearSession? {
        val nextIndex = session.currentIndex + 1
        if (nextIndex >= session.queue.size) return null
        val nextPkg = session.queue[nextIndex].packageName
        return session.copy(
            currentIndex = nextIndex,
            openedPackages = session.openedPackages + nextPkg
        )
    }
}

/**
 * Coordinates two-tier honest cache clearing:
 * Tier 1: Shizuku UserService `pm trim-caches` + immediate StorageStatsManager rescan diff.
 * Tier 2: Non-root Android App Info navigation & sequential guided flow.
 */
class CacheCleaner(
    private val context: Context,
    private val scanner: CacheScanner
) {
    companion object {
        const val SHIZUKU_MANAGER_PACKAGE = "moe.shizuku.privileged.api"
        private const val SHIZUKU_PERMISSION_REQUEST_CODE = 2304
        private const val TARGET_FREE_BYTES = 999_999_999_999_999_999L
        private const val TRIM_TIMEOUT_MS = 15_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _shizukuStatus = MutableStateFlow(detectShizukuStatus())
    val shizukuStatus: StateFlow<ShizukuStatus> = _shizukuStatus.asStateFlow()

    private var listening = false
    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshShizukuStatus()
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        refreshShizukuStatus()
    }
    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == SHIZUKU_PERMISSION_REQUEST_CODE) {
                refreshShizukuStatus()
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    _shizukuStatus.value = ShizukuStatus.READY
                }
            }
        }

    fun startListening() {
        if (listening) return
        listening = true
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        }
        refreshShizukuStatus()
    }

    fun stopListening() {
        if (!listening) return
        listening = false
        runCatching {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        }
    }

    fun refreshShizukuStatus(): ShizukuStatus {
        val status = detectShizukuStatus()
        _shizukuStatus.value = status
        return status
    }

    fun requestShizukuPermission(): ShizukuStatus {
        val current = refreshShizukuStatus()
        if (current == ShizukuStatus.PERMISSION_REQUIRED) {
            runCatching {
                Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE)
            }
        }
        return refreshShizukuStatus()
    }

    suspend fun clearAllWithShizuku(
        beforeBytes: Long,
        includeSystemApps: Boolean
    ): Pair<CacheClearOutcome, CacheScanResult?> {
        val status = refreshShizukuStatus()
        if (status != ShizukuStatus.READY) {
            val reason = when (status) {
                ShizukuStatus.PERMISSION_REQUIRED -> "Shizuku permission is required before trimming caches."
                ShizukuStatus.NOT_RUNNING -> "Shizuku service is not running on this device."
                ShizukuStatus.NOT_INSTALLED -> "Shizuku is not installed."
                ShizukuStatus.READY -> ""
            }
            return CacheClearOutcome.ShizukuFailed(reason) to null
        }

        val commandResult = runCatching {
            withTimeout(TRIM_TIMEOUT_MS) {
                invokeShizukuTrimService()
            }
        }.getOrElse { err ->
            return CacheClearOutcome.ShizukuFailed(
                err.message ?: "Timed out waiting for Shizuku cache trim service"
            ) to null
        }

        if (commandResult.startsWith("ERROR")) {
            return CacheClearOutcome.ShizukuFailed(commandResult) to null
        }

        val postScan = scanner.scanAppCaches(includeSystemApps = includeSystemApps)
        val freed = CacheAggregation.computeActualFreedBytes(
            beforeBytes = beforeBytes,
            afterBytes = postScan.totalCacheBytes
        )
        return CacheClearOutcome.ShizukuCleared(
            beforeBytes = beforeBytes,
            afterBytes = postScan.totalCacheBytes,
            freedBytes = freed,
            commandOutput = commandResult
        ) to postScan
    }

    private suspend fun invokeShizukuTrimService(): String =
        suspendCancellableCoroutine { continuation ->
            val args = Shizuku.UserServiceArgs(
                ComponentName(context.packageName, ShizukuCacheTrimService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("cache_trim")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)

            val finished = AtomicBoolean(false)
            lateinit var conn: ServiceConnection

            fun finishWith(value: String) {
                if (finished.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(value)
                }
            }

            conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    val service = ICacheTrimService.Stub.asInterface(binder)
                    if (service == null) {
                        runCatching { Shizuku.unbindUserService(args, this, true) }
                        finishWith("ERROR: Failed to bind ICacheTrimService interface")
                        return
                    }
                    scope.launch {
                        val output = try {
                            service.trimAllCaches(TARGET_FREE_BYTES)
                        } catch (t: Throwable) {
                            "ERROR: ${t.message ?: t.javaClass.simpleName}"
                        } finally {
                            runCatching { Shizuku.unbindUserService(args, conn, true) }
                        }
                        finishWith(output)
                    }
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    finishWith("ERROR: Shizuku UserService disconnected before completing")
                }
            }

            continuation.invokeOnCancellation {
                if (finished.compareAndSet(false, true)) {
                    runCatching { Shizuku.unbindUserService(args, conn, true) }
                }
            }

            try {
                Shizuku.bindUserService(args, conn)
            } catch (t: Throwable) {
                finishWith("ERROR: ${t.message ?: "Unable to bind Shizuku UserService"}")
            }
        }

    fun openUsageAccessSettings(): Boolean {
        val packageSpecificIntent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchWithFallback(
            primary = packageSpecificIntent,
            fallback = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    fun openAppDetailsSettings(packageName: String): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchSafe(intent)
    }

    fun openShizukuApp(): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_MANAGER_PACKAGE)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (launchIntent != null && launchSafe(launchIntent)) {
            return true
        }
        val playIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://shizuku.rikka.app/")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchSafe(playIntent)
    }

    private fun launchWithFallback(primary: Intent, fallback: Intent): Boolean =
        try {
            context.startActivity(primary)
            true
        } catch (_: ActivityNotFoundException) {
            launchSafe(fallback)
        } catch (_: Exception) {
            launchSafe(fallback)
        }

    private fun launchSafe(intent: Intent): Boolean =
        runCatching {
            context.startActivity(intent)
            true
        }.getOrElse { false }

    private fun detectShizukuStatus(): ShizukuStatus {
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrElse { false }
        if (binderAlive) {
            val permissionGranted = runCatching {
                !Shizuku.isPreV11() &&
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }.getOrElse { false }
            return if (permissionGranted) {
                ShizukuStatus.READY
            } else {
                ShizukuStatus.PERMISSION_REQUIRED
            }
        }
        return if (isShizukuInstalled()) {
            ShizukuStatus.NOT_RUNNING
        } else {
            ShizukuStatus.NOT_INSTALLED
        }
    }

    private fun isShizukuInstalled(): Boolean =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    SHIZUKU_MANAGER_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(SHIZUKU_MANAGER_PACKAGE, 0)
            }
            true
        }.getOrElse { false }
}
