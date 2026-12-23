package com.phonepulse.monitor.ui

import android.app.Application
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.phonepulse.monitor.data.collector.SnapshotExporter
import com.phonepulse.monitor.data.collector.TelemetryRepository
import com.phonepulse.monitor.data.firewall.FirewallAppEntry
import com.phonepulse.monitor.data.firewall.FirewallConfig
import com.phonepulse.monitor.data.firewall.FirewallLiveStatus
import com.phonepulse.monitor.data.firewall.FirewallRepository
import com.phonepulse.monitor.data.firewall.FirewallRuntimeBus
import com.phonepulse.monitor.data.model.DeviceTelemetrySnapshot
import com.phonepulse.monitor.data.model.LiveSensorValues
import com.phonepulse.monitor.data.model.SamplingInterval
import com.phonepulse.monitor.data.model.TelemetryHistory
import com.phonepulse.monitor.data.speedtest.SpeedTestConfig
import com.phonepulse.monitor.data.speedtest.SpeedTestEngine
import com.phonepulse.monitor.data.speedtest.SpeedTestHistoryEntry
import com.phonepulse.monitor.data.speedtest.SpeedTestLiveState
import com.phonepulse.monitor.data.speedtest.SpeedTestPhase
import com.phonepulse.monitor.ui.theme.AppearanceConfig
import com.phonepulse.monitor.ui.theme.AppearanceRepository
import com.phonepulse.monitor.vpn.PulseFirewallVpnService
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
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import kotlin.math.sqrt

enum class MonitorTab(val title: String) {
    OVERVIEW("Overview"),
    DEVICE("Device"),
    SPEEDTEST("Speed"),
    FIREWALL("Shield"),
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
    // Firewall state
    val firewallConfig: FirewallConfig = FirewallConfig(),
    val firewallLiveStatus: FirewallLiveStatus = FirewallLiveStatus(),
    val firewallApps: List<FirewallAppEntry> = emptyList(),
    val firewallAppSearch: String = "",
    val firewallShowSystemApps: Boolean = false,
    val firewallShowSelectedOnly: Boolean = false,
    val isFirewallSelfCheckRunning: Boolean = false,
    val firewallSelfCheckReport: String? = null
)

class TelemetryViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = TelemetryRepository(appContext)
    private val speedTestEngine = SpeedTestEngine(appContext)
    private val firewallRepository = FirewallRepository(appContext)
    private val appearanceRepository = AppearanceRepository(appContext)

    private val _uiState = MutableStateFlow(
        TelemetryUiState(
            appearance = appearanceRepository.load(),
            speedTestHistory = speedTestEngine.loadHistory(),
            firewallConfig = firewallRepository.loadConfig()
        )
    )
    val uiState: StateFlow<TelemetryUiState> = _uiState.asStateFlow()

    private var currentHistory = TelemetryHistory()
    private var latestLiveSensors = LiveSensorValues()
    private var pollingJob: Job? = null
    private var sensorJob: Job? = null
    private var cpuPulseJob: Job? = null
    private var speedTestJob: Job? = null

    init {
        restartPolling(SamplingInterval.NORMAL)
        observeFirewallBus()
        loadFirewallApps()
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

    fun exportSnapshotJson(): String {
        return SnapshotExporter.toPrettyJson(_uiState.value.snapshot)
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
                            errorMessage = err.message ?: "Speedtest interrupted"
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

    // --- Firewall actions ---

    private fun observeFirewallBus() {
        viewModelScope.launch {
            FirewallRuntimeBus.liveStatus.collect { status ->
                _uiState.update { it.copy(firewallLiveStatus = status) }
            }
        }
    }

    fun loadFirewallApps() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) {
                firewallRepository.loadNetworkApps()
            }
            _uiState.update { it.copy(firewallApps = apps) }
        }
    }

    fun updateFirewallConfig(transform: (FirewallConfig) -> FirewallConfig) {
        val updated = transform(_uiState.value.firewallConfig)
        firewallRepository.saveConfig(updated)
        _uiState.update { it.copy(firewallConfig = updated) }
        PulseFirewallVpnService.reloadIfRunning(appContext)
    }

    fun setFirewallAppSearch(query: String) {
        _uiState.update { it.copy(firewallAppSearch = query) }
    }

    fun setFirewallShowSystemApps(show: Boolean) {
        _uiState.update { it.copy(firewallShowSystemApps = show) }
    }

    fun setFirewallShowSelectedOnly(selectedOnly: Boolean) {
        _uiState.update { it.copy(firewallShowSelectedOnly = selectedOnly) }
    }

    fun togglePackageBlocked(packageName: String) {
        updateFirewallConfig { cfg ->
            val next = cfg.blockedPackages.toMutableSet()
            if (!next.add(packageName)) next.remove(packageName)
            cfg.copy(blockedPackages = next)
        }
    }

    fun togglePackageAllowed(packageName: String) {
        updateFirewallConfig { cfg ->
            val next = cfg.allowedPackages.toMutableSet()
            if (!next.add(packageName)) next.remove(packageName)
            cfg.copy(allowedPackages = next)
        }
    }

    fun togglePackageBypassed(packageName: String) {
        updateFirewallConfig { cfg ->
            val next = cfg.bypassPackages.toMutableSet()
            if (!next.add(packageName)) next.remove(packageName)
            cfg.copy(bypassPackages = next)
        }
    }

    fun addCustomBlockedDomain(domain: String) {
        val clean = domain.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore("/")
        if (clean.isBlank() || !clean.contains(".")) return
        updateFirewallConfig { cfg ->
            cfg.copy(customBlockedDomains = cfg.customBlockedDomains + clean)
        }
    }

    fun removeCustomBlockedDomain(domain: String) {
        updateFirewallConfig { cfg ->
            cfg.copy(customBlockedDomains = cfg.customBlockedDomains - domain)
        }
    }

    fun clearFirewallLogs() {
        FirewallRuntimeBus.clearLogsAndCounters()
    }

    fun runFirewallSelfCheck() {
        if (_uiState.value.isFirewallSelfCheckRunning) return
        _uiState.update { it.copy(isFirewallSelfCheckRunning = true, firewallSelfCheckReport = null) }
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                val privateDnsMode = runCatching {
                    Settings.Global.getString(appContext.contentResolver, "private_dns_mode")
                }.getOrNull() ?: "unknown"
                val privateDnsSpec = runCatching {
                    Settings.Global.getString(appContext.contentResolver, "private_dns_specifier")
                }.getOrNull()

                val dnsCheck = runCatching {
                    InetAddress.getByName("example.com").hostAddress
                }.getOrNull()

                val traceLines = runCatching {
                    val conn = (URL("https://1.1.1.1/cdn-cgi/trace").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                    }
                    conn.inputStream.bufferedReader().use { it.readLines() }
                }.getOrNull()

                val publicIp = traceLines?.firstOrNull { it.startsWith("ip=") }?.removePrefix("ip=")
                val colo = traceLines?.firstOrNull { it.startsWith("colo=") }?.removePrefix("colo=")
                val loc = traceLines?.firstOrNull { it.startsWith("loc=") }?.removePrefix("loc=")

                val dohReachable = runCatching {
                    val q = byteArrayOf(
                        0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                        7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
                        3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0,
                        0, 1, 0, 1
                    )
                    val conn = (URL("https://94.140.14.14/dns-query").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 3500
                        readTimeout = 3500
                        doOutput = true
                        setRequestProperty("Content-Type", "application/dns-message")
                        setRequestProperty("Accept", "application/dns-message")
                    }
                    conn.outputStream.use { it.write(q); it.flush() }
                    val code = conn.responseCode
                    conn.disconnect()
                    code in 200..299
                }.getOrDefault(false)

                buildString {
                    appendLine("Internet Reachability: ${if (publicIp != null) "Online ($publicIp • $loc/$colo)" else "Offline / Blocked"}")
                    appendLine("DNS Lookup (example.com): ${dnsCheck ?: "Failed"}")
                    appendLine("Encrypted DoH Tunnel (HTTPS/443): ${if (dohReachable) "Healthy (HTTP 200)" else "Unavailable"}")
                    append("Android Private DNS: $privateDnsMode")
                    if (!privateDnsSpec.isNullOrBlank()) append(" ($privateDnsSpec)")
                    if (privateDnsMode == "hostname") {
                        append("\nTip: System Private DNS is forced to a custom hostname, which may bypass local NetShield unless set to Automatic or Off.")
                    }
                }
            }
            _uiState.update {
                it.copy(
                    isFirewallSelfCheckRunning = false,
                    firewallSelfCheckReport = report
                )
            }
        }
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
        pollingJob?.cancel()
        sensorJob?.cancel()
        cpuPulseJob?.cancel()
        speedTestJob?.cancel()
    }
}
