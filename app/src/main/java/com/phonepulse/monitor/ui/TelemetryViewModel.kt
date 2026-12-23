package com.phonepulse.monitor.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.phonepulse.monitor.data.collector.SnapshotExporter
import com.phonepulse.monitor.data.collector.TelemetryRepository
import com.phonepulse.monitor.data.model.DeviceTelemetrySnapshot
import com.phonepulse.monitor.data.model.LiveSensorValues
import com.phonepulse.monitor.data.model.SamplingInterval
import com.phonepulse.monitor.data.model.TelemetryHistory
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
    HARDWARE("Hardware"),
    POWER("Power"),
    SYSTEM("System"),
    SENSORS("Sensors")
}

data class TelemetryUiState(
    val snapshot: DeviceTelemetrySnapshot = DeviceTelemetrySnapshot(),
    val samplingInterval: SamplingInterval = SamplingInterval.NORMAL,
    val selectedTab: MonitorTab = MonitorTab.OVERVIEW,
    val sensorSearchQuery: String = "",
    val isLiveSensorsStreaming: Boolean = false,
    val isCpuPulseRunning: Boolean = false,
    val lastCpuPulseOpsPerSec: Long? = null
)

class TelemetryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TelemetryRepository(application)

    private val _uiState = MutableStateFlow(TelemetryUiState())
    val uiState: StateFlow<TelemetryUiState> = _uiState.asStateFlow()

    private var currentHistory = TelemetryHistory()
    private var latestLiveSensors = LiveSensorValues()
    private var pollingJob: Job? = null
    private var sensorJob: Job? = null
    private var cpuPulseJob: Job? = null

    init {
        restartPolling(SamplingInterval.NORMAL)
    }

    fun selectTab(tab: MonitorTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        setLiveSensorsEnabled(tab == MonitorTab.SENSORS)
    }

    fun setSamplingInterval(interval: SamplingInterval) {
        _uiState.update { it.copy(samplingInterval = interval) }
        restartPolling(interval)
    }

    fun setSensorSearchQuery(query: String) {
        _uiState.update { it.copy(sensorSearchQuery = query) }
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
    }
}
