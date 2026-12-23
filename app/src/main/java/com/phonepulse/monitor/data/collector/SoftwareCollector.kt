package com.phonepulse.monitor.data.collector

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import com.phonepulse.monitor.data.model.SoftwareStats
import java.io.File
import java.util.Locale
import java.util.TimeZone

class SoftwareCollector(context: Context) {

    private val appContext = context.applicationContext
    private val packageManager = appContext.packageManager
    private var cachedKernelVersion: String? = null
    private var cachedAppCounts: AppCounts? = null

    private data class AppCounts(
        val launchable: Int,
        val system: Int,
        val user: Int,
        val total: Int
    )

    fun collect(): SoftwareStats {
        if (cachedKernelVersion == null) {
            cachedKernelVersion = readKernelVersion()
        }
        if (cachedAppCounts == null) {
            cachedAppCounts = readAppCounts()
        }

        val uptime = SystemClock.uptimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val deepSleep = (elapsed - uptime).coerceAtLeast(0L)

        val adbEnabled = try {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        } catch (_: Throwable) {
            false
        }

        val devEnabled = try {
            Settings.Global.getInt(
                appContext.contentResolver,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
                0
            ) == 1
        } catch (_: Throwable) {
            false
        }

        val counts = cachedAppCounts!!
        return SoftwareStats(
            deviceBrand = Build.BRAND.replaceFirstChar { it.uppercase() },
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            deviceCodeName = Build.DEVICE,
            product = Build.PRODUCT,
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            apiLevel = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH ?: "Unknown",
            buildDisplay = Build.DISPLAY ?: "Unknown",
            buildType = Build.TYPE ?: "Unknown",
            buildTags = Build.TAGS ?: "Unknown",
            fingerprint = Build.FINGERPRINT ?: "Unknown",
            bootloader = Build.BOOTLOADER ?: "Unknown",
            radioVersion = Build.getRadioVersion() ?: "Unknown",
            kernelVersion = cachedKernelVersion ?: (System.getProperty("os.version") ?: "Unknown"),
            vmVersion = System.getProperty("java.vm.version") ?: "ART",
            uptimeMillis = uptime,
            elapsedRealtimeMillis = elapsed,
            deepSleepMillis = deepSleep,
            isAdbEnabled = adbEnabled,
            isDeveloperOptionsEnabled = devEnabled,
            locale = Locale.getDefault().toLanguageTag(),
            timeZone = TimeZone.getDefault().id,
            launchableAppCount = counts.launchable,
            systemAppCount = counts.system,
            userAppCount = counts.user,
            totalInstalledCount = counts.total
        )
    }

    private fun readKernelVersion(): String {
        return try {
            val raw = File("/proc/version").takeIf { it.canRead() }?.readText()?.trim()
            if (!raw.isNullOrBlank()) {
                raw.substringBefore(" (").take(80)
            } else {
                System.getProperty("os.version") ?: "Linux"
            }
        } catch (_: Throwable) {
            System.getProperty("os.version") ?: "Linux"
        }
    }

    @Suppress("DEPRECATION")
    private fun readAppCounts(): AppCounts {
        return try {
            val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val launchable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    launchIntent,
                    PackageManager.ResolveInfoFlags.of(0L)
                ).size
            } else {
                packageManager.queryIntentActivities(launchIntent, 0).size
            }

            val installed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                packageManager.getInstalledApplications(0)
            }

            var sys = 0
            var usr = 0
            for (app in installed) {
                val isSys = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (isSys) sys++ else usr++
            }
            AppCounts(
                launchable = launchable,
                system = sys,
                user = usr,
                total = installed.size
            )
        } catch (_: Throwable) {
            AppCounts(0, 0, 0, 0)
        }
    }
}
