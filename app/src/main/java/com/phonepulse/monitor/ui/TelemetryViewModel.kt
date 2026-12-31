package com.phonepulse.monitor.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.phonepulse.monitor.battery.BatteryHealthEstimator
import com.phonepulse.monitor.battery.BatteryHealthState
import com.phonepulse.monitor.data.collector.SnapshotExporter
import com.phonepulse.monitor.data.collector.TelemetryRepository
import com.phonepulse.monitor.data.model.DeviceTelemetrySnapshot
import com.phonepulse.monitor.data.model.LiveSensorValues
import com.phonepulse.monitor.data.model.SamplingInterval
import com.phonepulse.monitor.data.model.TelemetryHistory
import com.phonepulse.monitor.data.speedtest.SpeedTestConfig
import com.phonepulse.monitor.data.speedtest.SpeedTestEngine
import com.phonepulse.monitor.data.speedtest.SpeedTestHistoryEntry
import com.phonepulse.monitor.data.speedtest.SpeedTestLiveState
import com.phonepulse.monitor.data.speedtest.SpeedTestPhase
import com.phonepulse.monitor.storage.AppCacheEntry
import com.phonepulse.monitor.storage.CacheAggregation
import com.phonepulse.monitor.storage.CacheCleaner
import com.phonepulse.monitor.storage.CacheClearOutcome
import com.phonepulse.monitor.storage.CacheScanResult
import com.phonepulse.monitor.storage.CacheScanner
import com.phonepulse.monitor.storage.CacheSortOrder
import com.phonepulse.monitor.storage.CacheUiState
import com.phonepulse.monitor.storage.GuidedSessionController
import com.phonepulse.monitor.ui.theme.AppearanceConfig
import com.phonepulse.monitor.ui.theme.AppearanceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

enum class MonitorTab(val title: String) {
    OVERVIEW("Overview"),
    DEVICE("Device"),
    SPEEDTEST("Speed"),
    SETTINGS("Settings")
}

enum class DeviceSubTab(val title: String) {
    HARDWARE("Hardware"),
    POWER("Power"),
    SYSTEM("System"),
    SENSORS("Sensors")
}

data class TelemetryUiState(
    val snapshot: DeviceTelemetrySnapshot = DeviceTelemetrySnapshot(),
    val batteryHealth: BatteryHealthState = BatteryHealthState(),
    val samplingInterval: SamplingInterval = SamplingInterval.NORMAL,
    val selectedTab: MonitorTab = MonitorTab.OVERVIEW,
    val selectedDeviceSubTab: DeviceSubTab = DeviceSubTab.HARDWARE,
    val sensorSearchQuery: String = "",
    val isLiveSensorsStreaming: Boolean = false,
    val isCpuPulseRunning: Boolean = false,
    val lastCpuPulseOpsPerSec: Long? = null,
    // Appearance state
    val appearance: AppearanceConfig = AppearanceConfig(),
    // Speedtest state
    val speedTestConfig: SpeedTestConfig = SpeedTestConfig(),
    val speedTestLive: SpeedTestLiveState = SpeedTestLiveState(),
    val speedTestHistory: List<SpeedTestHistoryEntry> = emptyList(),
    // App cache scanner & cleaner state
    val cacheState: CacheUiState = CacheUiState()
)

class TelemetryViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = TelemetryRepository(appContext)
    private val speedTestEngine = SpeedTestEngine(appContext)
    private val appearanceRepository = AppearanceRepository(appContext)
    private val batteryHealthEstimator = BatteryHealthEstimator(appContext)
    private val cacheScanner = CacheScanner(appContext)
    private val cacheCleaner = CacheCleaner(appContext, cacheScanner)

    private val _uiState = MutableStateFlow(
        TelemetryUiState(
            appearance = appearanceRepository.load(),
            speedTestHistory = speedTestEngine.loadHistory()
        )
    )
    val uiState: StateFlow<TelemetryUiState> = _uiState.asStateFlow()

    private var currentHistory = TelemetryHistory()
    private var latestLiveSensors = LiveSensorValues()
    private var pollingJob: Job? = null
    private var sensorJob: Job? = null
    private var cpuPulseJob: Job? = null
    private var speedTestJob: Job? = null
    private var cacheScanJob: Job? = null
    private var cacheClearJob: Job? = null
    private var pendingAppInfoBaselineBytes: Long? = null

    init {
        restartPolling(SamplingInterval.NORMAL)
        batteryHealthEstimator.start()
        cacheCleaner.startListening()
        viewModelScope.launch {
            batteryHealthEstimator.healthState.collect { health ->
                _uiState.update { it.copy(batteryHealth = health) }
            }
        }
        viewModelScope.launch {
            cacheCleaner.shizukuStatus.collect { status ->
                _uiState.update { current ->
                    current.copy(cacheState = current.cacheState.copy(shizukuStatus = status))
                }
            }
        }
        refreshCacheOnResumeOrStart()
    }

    fun selectTab(tab: MonitorTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        val shouldStreamSensors = tab == MonitorTab.DEVICE &&
            _uiState.value.selectedDeviceSubTab == DeviceSubTab.SENSORS
        setLiveSensorsEnabled(shouldStreamSensors)
    }

    fun selectDeviceSubTab(subTab: DeviceSubTab) {
        _uiState.update { it.copy(selectedDeviceSubTab = subTab) }
        val shouldStreamSensors = _uiState.value.selectedTab == MonitorTab.DEVICE &&
            subTab == DeviceSubTab.SENSORS
        setLiveSensorsEnabled(shouldStreamSensors)
    }

    fun setSamplingInterval(interval: SamplingInterval) {
        _uiState.update { it.copy(samplingInterval = interval) }
        restartPolling(interval)
    }

    fun setSensorSearchQuery(query: String) {
        _uiState.update { it.copy(sensorSearchQuery = query) }
    }

    fun updateAppearance(transform: (AppearanceConfig) -> AppearanceConfig) {
        val updated = transform(_uiState.value.appearance)
        appearanceRepository.save(updated)
        _uiState.update { it.copy(appearance = updated) }
    }

    fun resetAppearance() {
        val defaults = AppearanceConfig()
        appearanceRepository.save(defaults)
        _uiState.update { it.copy(appearance = defaults) }
    }

    fun setLiveSensorsEnabled(enabled: Boolean) {
        if (enabled && sensorJob?.isActive == true) return
        if (!enabled) {
            sensorJob?.cancel()
            sensorJob = null
            _uiState.update { it.copy(isLiveSensorsStreaming = false) }
            return
        }

        _uiState.update { it.copy(isLiveSensorsStreaming = true) }
        sensorJob = viewModelScope.launch {
            runCatching {
                repository.observeLiveSensors().collect { values ->
                    latestLiveSensors = values
                    _uiState.update { state ->
                        state.copy(
                            snapshot = state.snapshot.copy(liveSensors = values)
                        )
                    }
                }
            }
        }
    }

    fun refreshNow() {
        viewModelScope.launch {
            val snapshot = runCatching {
                withContext(Dispatchers.IO) {
                    repository.captureSnapshot(currentHistory, latestLiveSensors)
                }
            }.getOrNull() ?: return@launch
            currentHistory = snapshot.history
            _uiState.update { it.copy(snapshot = snapshot) }
        }
    }

    fun runCpuPulseProbe() {
        if (cpuPulseJob?.isActive == true) return
        _uiState.update { it.copy(isCpuPulseRunning = true) }
        cpuPulseJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
                val durationMs = 2500L
                val endAt = System.currentTimeMillis() + durationMs
                var totalOps = 0L
                val jobs = List(workers) {
                    launch {
                        var localOps = 0L
                        var x = 1.0001
                        while (isActive && System.currentTimeMillis() < endAt) {
                            x = sqrt(x * 1.00003 + 0.5)
                            if (x > 1000.0) x = 1.0001
                            localOps++
                        }
                        synchronized(this@TelemetryViewModel) {
                            totalOps += localOps
                        }
                    }
                }
                jobs.forEach { it.join() }
                val opsPerSec = (totalOps * 1000L) / durationMs
                _uiState.update {
                    it.copy(
                        isCpuPulseRunning = false,
                        lastCpuPulseOpsPerSec = opsPerSec
                    )
                }
            } catch (_: Throwable) {
                _uiState.update { it.copy(isCpuPulseRunning = false) }
            }
        }
    }

    fun setManualDesignCapacity(mah: Int?) {
        batteryHealthEstimator.setManualDesignCapacity(mah)
    }

    fun resetBatteryCalibration() {
        batteryHealthEstimator.resetCalibration()
    }

    fun openDevicePowerTab() {
        selectTab(MonitorTab.DEVICE)
        selectDeviceSubTab(DeviceSubTab.POWER)
    }

    fun exportSnapshotJson(): String {
        return SnapshotExporter.toPrettyJson(_uiState.value.snapshot, _uiState.value.batteryHealth)
    }

    // --- App Cache Scanner & Cleaner actions ---

    fun refreshCacheOnResumeOrStart() {
        val hasAccess = cacheScanner.hasUsageAccess()
        val shizukuStatus = cacheCleaner.refreshShizukuStatus()
        _uiState.update { current ->
            current.copy(
                cacheState = current.cacheState.copy(
                    hasUsageAccess = hasAccess,
                    shizukuStatus = shizukuStatus,
                    rawEntries = if (hasAccess) current.cacheState.rawEntries else emptyList(),
                    filteredEntries = if (hasAccess) current.cacheState.filteredEntries else emptyList(),
                    totalCacheBytes = if (hasAccess) current.cacheState.totalCacheBytes else 0L,
                    scannedAppCount = if (hasAccess) current.cacheState.scannedAppCount else 0,
                    appsWithCacheCount = if (hasAccess) current.cacheState.appsWithCacheCount else 0,
                    hasScannedOnce = if (hasAccess) current.cacheState.hasScannedOnce else false
                )
            )
        }
        if (hasAccess && cacheClearJob?.isActive != true) {
            scanAppCaches()
        }
    }

    fun scanAppCaches() {
        cacheScanJob?.cancel()
        cacheScanJob = viewModelScope.launch {
            val includeSystem = _uiState.value.cacheState.includeSystemApps
            val shizukuStatus = cacheCleaner.refreshShizukuStatus()
            _uiState.update { current ->
                current.copy(
                    cacheState = current.cacheState.copy(
                        isScanning = true,
                        errorMessage = null,
                        shizukuStatus = shizukuStatus
                    )
                )
            }
            val result = runCatching {
                cacheScanner.scanAppCaches(includeSystemApps = includeSystem)
            }.getOrNull()

            if (result == null) {
                _uiState.update { current ->
                    current.copy(
                        cacheState = current.cacheState.copy(
                            isScanning = false,
                            errorMessage = "Unable to query StorageStatsManager on this device."
                        )
                    )
                }
                return@launch
            }

            applyCacheScanResult(result, overrideFreedBytes = null)
        }
    }

    fun setCacheIncludeSystemApps(includeSystem: Boolean) {
        if (_uiState.value.cacheState.includeSystemApps == includeSystem) return
        _uiState.update { current ->
            current.copy(
                cacheState = current.cacheState.copy(
                    includeSystemApps = includeSystem
                )
            )
        }
        if (cacheScanner.hasUsageAccess()) {
            scanAppCaches()
        }
    }

    fun setCacheSearchQuery(query: String) {
        _uiState.update { current ->
            val cache = current.cacheState
            val filtered = CacheAggregation.filterAndSort(
                entries = cache.rawEntries,
                includeSystemApps = cache.includeSystemApps,
                searchQuery = query,
                sortOrder = cache.sortOrder
            )
            current.copy(
                cacheState = cache.copy(
                    searchQuery = query,
                    filteredEntries = filtered
                )
            )
        }
    }

    fun setCacheSortOrder(sortOrder: CacheSortOrder) {
        _uiState.update { current ->
            val cache = current.cacheState
            val filtered = CacheAggregation.filterAndSort(
                entries = cache.rawEntries,
                includeSystemApps = cache.includeSystemApps,
                searchQuery = cache.searchQuery,
                sortOrder = sortOrder
            )
            current.copy(
                cacheState = cache.copy(
                    sortOrder = sortOrder,
                    filteredEntries = filtered
                )
            )
        }
    }

    fun grantUsageAccess() {
        cacheCleaner.openUsageAccessSettings()
    }

    fun openAppInfoForCacheClear(entry: AppCacheEntry) {
        pendingAppInfoBaselineBytes = _uiState.value.cacheState.totalCacheBytes
        _uiState.update { current ->
            current.copy(
                cacheState = current.cacheState.copy(
                    errorMessage = null,
                    statusMessage = "Opened ${entry.appName} App Info — tap Storage → Clear cache."
                )
            )
        }
        cacheCleaner.openAppDetailsSettings(entry.packageName)
    }

    fun clearAllCachesWithShizuku() {
        if (cacheClearJob?.isActive == true) return
        val beforeBytes = _uiState.value.cacheState.totalCacheBytes
        val includeSystem = _uiState.value.cacheState.includeSystemApps
        cacheScanJob?.cancel()
        cacheClearJob = viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    cacheState = current.cacheState.copy(
                        isClearing = true,
                        errorMessage = null,
                        statusMessage = null,
                        lastFreedBytes = null
                    )
                )
            }
            val (outcome, postScan) = cacheCleaner.clearAllWithShizuku(
                beforeBytes = beforeBytes,
                includeSystemApps = includeSystem
            )
            when (outcome) {
                is CacheClearOutcome.ShizukuCleared -> {
                    if (postScan != null) {
                        applyCacheScanResult(postScan, overrideFreedBytes = outcome.freedBytes)
                    } else {
                        _uiState.update { current ->
                            current.copy(
                                cacheState = current.cacheState.copy(
                                    isClearing = false,
                                    lastFreedBytes = outcome.freedBytes
                                )
                            )
                        }
                    }
                    _uiState.update { current ->
                        current.copy(
                            cacheState = current.cacheState.copy(
                                isClearing = false,
                                guidedSession = null,
                                statusMessage = "Shizuku `pm trim-caches` completed."
                            )
                        )
                    }
                }
                is CacheClearOutcome.ShizukuFailed -> {
                    _uiState.update { current ->
                        current.copy(
                            cacheState = current.cacheState.copy(
                                isClearing = false,
                                errorMessage = outcome.message
                            )
                        )
                    }
                }
            }
        }
    }

    fun requestShizukuPermission() {
        cacheCleaner.requestShizukuPermission()
    }

    fun openShizukuApp() {
        cacheCleaner.openShizukuApp()
    }

    fun startGuidedSequentialClear() {
        val cache = _uiState.value.cacheState
        val session = GuidedSessionController.start(cache.rawEntries, cache.totalCacheBytes)
        if (session == null) {
            _uiState.update { current ->
                current.copy(
                    cacheState = current.cacheState.copy(
                        statusMessage = "All scanned apps report 0 B cache."
                    )
                )
            }
            return
        }
        pendingAppInfoBaselineBytes = cache.totalCacheBytes
        _uiState.update { current ->
            current.copy(
                cacheState = current.cacheState.copy(
                    guidedSession = session,
                    lastFreedBytes = null,
                    errorMessage = null,
                    statusMessage = null
                )
            )
        }
        session.currentApp?.let { first ->
            cacheCleaner.openAppDetailsSettings(first.packageName)
        }
    }

    fun advanceGuidedClear() {
        val currentSession = _uiState.value.cacheState.guidedSession ?: return
        val nextSession = GuidedSessionController.advance(currentSession)
        if (nextSession == null) {
            finishGuidedClear()
            return
        }
        _uiState.update { current ->
            current.copy(
                cacheState = current.cacheState.copy(guidedSession = nextSession)
            )
        }
        nextSession.currentApp?.let { app ->
            cacheCleaner.openAppDetailsSettings(app.packageName)
        }
    }

    fun finishGuidedClear() {
        val session = _uiState.value.cacheState.guidedSession
        if (session != null) {
            pendingAppInfoBaselineBytes = session.startedTotalBytes
        }
        _uiState.update { current ->
            current.copy(
                cacheState = current.cacheState.copy(
                    guidedSession = null,
                    statusMessage = "Guided session finished — verified via fresh rescan."
                )
            )
        }
        if (cacheScanner.hasUsageAccess()) {
            scanAppCaches()
        }
    }

    fun cancelGuidedClear() {
        pendingAppInfoBaselineBytes = null
        _uiState.update { current ->
            current.copy(
                cacheState = current.cacheState.copy(
                    guidedSession = null,
                    statusMessage = "Guided sequential clear stopped."
                )
            )
        }
    }

    private fun applyCacheScanResult(
        result: CacheScanResult,
        overrideFreedBytes: Long?
    ) {
        val baseline = pendingAppInfoBaselineBytes
        val computedFreed = when {
            overrideFreedBytes != null -> overrideFreedBytes
            baseline != null -> CacheAggregation.computeActualFreedBytes(baseline, result.totalCacheBytes)
            else -> null
        }
        if (baseline != null && _uiState.value.cacheState.guidedSession == null) {
            pendingAppInfoBaselineBytes = null
        }

        _uiState.update { current ->
            val cache = current.cacheState
            val filtered = CacheAggregation.filterAndSort(
                entries = result.entries,
                includeSystemApps = result.includeSystemApps,
                searchQuery = cache.searchQuery,
                sortOrder = cache.sortOrder
            )
            current.copy(
                cacheState = cache.copy(
                    hasUsageAccess = result.hasUsageAccess,
                    isScanning = false,
                    isClearing = false,
                    hasScannedOnce = result.hasUsageAccess,
                    rawEntries = result.entries,
                    filteredEntries = filtered,
                    totalCacheBytes = result.totalCacheBytes,
                    internalStorageTotalBytes = result.internalStorageTotalBytes,
                    scannedAppCount = result.scannedAppCount,
                    appsWithCacheCount = result.appsWithCacheCount,
                    skippedPackageCount = result.skippedPackageCount,
                    includeSystemApps = result.includeSystemApps,
                    lastScannedAtMs = result.scannedAtMs,
                    lastFreedBytes = computedFreed ?: cache.lastFreedBytes
                )
            )
        }
    }

    // --- Speedtest actions ---

    fun updateSpeedTestConfig(transform: (SpeedTestConfig) -> SpeedTestConfig) {
        _uiState.update { it.copy(speedTestConfig = transform(it.speedTestConfig)) }
    }

    fun startSpeedTest() {
        if (speedTestJob?.isActive == true) return
        val config = _uiState.value.speedTestConfig
        val net = _uiState.value.snapshot.network
        val networkLabel = buildString {
            append(net.transportType)
            net.wifiSsid?.let { append(" ($it)") }
            net.cellularCarrier?.takeIf { net.transportType == "Cellular" }?.let { append(" ($it)") }
        }

        speedTestJob = viewModelScope.launch {
            runCatching {
                speedTestEngine.runTest(config, networkLabel).collect { live ->
                    _uiState.update { it.copy(speedTestLive = live) }
                    if (live.phase == SpeedTestPhase.COMPLETE) {
                        val entry = SpeedTestHistoryEntry(
                            id = System.currentTimeMillis(),
                            timestampMillis = System.currentTimeMillis(),
                            serverName = config.serverPreset.displayName,
                            networkLabel = networkLabel,
                            modeLabel = config.mode.label,
                            threads = config.parallelThreads,
                            pingMs = live.pingMs,
                            jitterMs = live.jitterMs,
                            downloadMbps = live.downloadMbps,
                            uploadMbps = live.uploadMbps
                        )
                        val updatedHistory = speedTestEngine.saveHistoryEntry(entry)
                        _uiState.update { it.copy(speedTestHistory = updatedHistory) }
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        speedTestLive = it.speedTestLive.copy(
                            phase = SpeedTestPhase.ERROR,
                            errorMessage = err.message ?: "Speedtest failed"
                        )
                    )
                }
            }
        }
    }

    fun stopSpeedTest() {
        speedTestJob?.cancel()
        speedTestJob = null
        _uiState.update {
            it.copy(
                speedTestLive = it.speedTestLive.copy(
                    phase = SpeedTestPhase.IDLE,
                    progress = 0f,
                    currentSpeedMbps = 0f
                )
            )
        }
    }

    fun clearSpeedTestHistory() {
        speedTestEngine.clearHistory()
        _uiState.update { it.copy(speedTestHistory = emptyList()) }
    }

    private fun restartPolling(interval: SamplingInterval) {
        pollingJob?.cancel()
        if (interval == SamplingInterval.PAUSED || interval.millis <= 0L) {
            pollingJob = null
            return
        }
        pollingJob = viewModelScope.launch {
            while (isActive) {
                val snapshot = runCatching {
                    withContext(Dispatchers.IO) {
                        repository.captureSnapshot(currentHistory, latestLiveSensors)
                    }
                }.getOrNull()
                if (snapshot != null) {
                    currentHistory = snapshot.history
                    _uiState.update { it.copy(snapshot = snapshot) }
                }
                delay(interval.millis)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        batteryHealthEstimator.stop()
        cacheCleaner.stopListening()
        pollingJob?.cancel()
        sensorJob?.cancel()
        cpuPulseJob?.cancel()
        speedTestJob?.cancel()
        cacheScanJob?.cancel()
        cacheClearJob?.cancel()
    }
}
