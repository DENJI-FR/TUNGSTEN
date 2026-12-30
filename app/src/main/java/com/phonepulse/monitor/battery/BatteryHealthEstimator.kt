package com.phonepulse.monitor.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Resources
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.xmlpull.v1.XmlPullParser
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

data class BatteryBroadcastSample(
    val levelPercent: Int,
    val status: Int,
    val plugged: Int,
    val temperatureCelsius: Float,
    val chargeCounterUah: Long?,
    val currentNowUa: Long?,
    val energyCounterNwh: Long?,
    val cycleCount: Int?,
    val isScreenOn: Boolean,
    val elapsedRealtimeMs: Long,
    val timestampMillis: Long
)

/**
 * Pure event-driven state machine for Tier 2 charging-session capacity estimation.
 * Avoids polling and wake locks by consuming OS battery & screen transition events only.
 */
class ChargingSessionTracker(
    private val minDeltaPercent: Int = 25,
    private val maxTempCelsius: Float = 42.0f,
    private val minScreenOffRatio: Float = 0.55f
) {
    private var active = false
    private var sessionSavedForCurrentPlug = false
    private var initialLevel = 0
    private var initialCounterUah: Long? = null
    private var anchorLevel: Int? = null
    private var anchorCounterUah: Long? = null
    private var latestLevel = 0
    private var latestCounterUah: Long? = null
    private var latestTransitionLevel: Int? = null
    private var latestTransitionCounterUah: Long? = null

    private var lastSampleElapsedMs = 0L
    private var lastSampleScreenOn = false
    private var lastCurrentAbsUa = 0L
    private var integratedUah = 0.0
    private var screenOffDurationMs = 0L
    private var screenOnDurationMs = 0L
    private var screenOffSamples = 0
    private var totalSamples = 0
    private var maxTempC = 0f
    private var tempSum = 0f
    private var lastObservedLevel = -1

    fun currentActiveDelta(): Int? {
        if (!active || sessionSavedForCurrentPlug) return null
        val startLvl = anchorLevel ?: initialLevel
        return (latestLevel - startLvl).coerceAtLeast(0)
    }

    fun onScreenStateChanged(isScreenOn: Boolean, elapsedRealtimeMs: Long) {
        if (!active || lastSampleElapsedMs <= 0L) return
        val dt = (elapsedRealtimeMs - lastSampleElapsedMs).coerceAtLeast(0L)
        if (lastSampleScreenOn) {
            screenOnDurationMs += dt
        } else {
            screenOffDurationMs += dt
        }
        lastSampleElapsedMs = elapsedRealtimeMs
        lastSampleScreenOn = isScreenOn
    }

    fun onBatteryEvent(
        sample: BatteryBroadcastSample,
        designCapacityMah: Int?
    ): CalibrationSessionSample? {
        val isPlugged = sample.plugged != 0 ||
            sample.status == BatteryManager.BATTERY_STATUS_CHARGING ||
            sample.status == BatteryManager.BATTERY_STATUS_FULL

        if (!isPlugged || sample.status == BatteryManager.BATTERY_STATUS_DISCHARGING) {
            val completed = if (active && !sessionSavedForCurrentPlug) {
                finalizeSession(sample.timestampMillis, designCapacityMah)
            } else null
            resetInternal()
            return completed
        }

        if (!active) {
            startNewSession(sample)
            return null
        }

        if (sessionSavedForCurrentPlug) {
            return null
        }

        // Accumulate screen-off duration and current integral over event delta
        val dtMs = (sample.elapsedRealtimeMs - lastSampleElapsedMs).coerceAtLeast(0L)
        if (lastSampleScreenOn) {
            screenOnDurationMs += dtMs
        } else {
            screenOffDurationMs += dtMs
        }

        val curAbsUa = normalizeCurrentToMicroAmps(sample.currentNowUa)
        if (sample.status == BatteryManager.BATTERY_STATUS_CHARGING &&
            dtMs in 1L..MAX_INTEGRATION_GAP_MS &&
            curAbsUa > 0L
        ) {
            val avgUa = if (lastCurrentAbsUa > 0L) (lastCurrentAbsUa + curAbsUa) / 2.0 else curAbsUa.toDouble()
            integratedUah += avgUa * (dtMs / 3_600_000.0)
        }

        lastSampleElapsedMs = sample.elapsedRealtimeMs
        lastSampleScreenOn = sample.isScreenOn
        if (curAbsUa > 0L) lastCurrentAbsUa = curAbsUa

        totalSamples++
        if (!sample.isScreenOn) screenOffSamples++
        if (sample.temperatureCelsius > maxTempC) maxTempC = sample.temperatureCelsius
        tempSum += sample.temperatureCelsius

        // Edge-anchor small initial % transition (1-3%) to remove sub-1% truncation noise;
        // if OS jumped >3% due to Doze, keep initial baseline and record transition as latest.
        if (sample.levelPercent > lastObservedLevel) {
            val jumpFromInitial = sample.levelPercent - initialLevel
            if (anchorLevel == null && jumpFromInitial in 1..3) {
                anchorLevel = sample.levelPercent
                anchorCounterUah = sample.chargeCounterUah?.takeIf { it > 0L }
                integratedUah = 0.0
            } else if (sample.levelPercent > (latestTransitionLevel ?: -1)) {
                latestTransitionLevel = sample.levelPercent
                latestTransitionCounterUah = sample.chargeCounterUah?.takeIf { it > 0L }
            }
            lastObservedLevel = sample.levelPercent
        }
        latestLevel = sample.levelPercent
        if (sample.chargeCounterUah != null && sample.chargeCounterUah > 0L) {
            latestCounterUah = sample.chargeCounterUah
        }

        // If battery reached full or >= 95% with >= minDeltaPercent, finalize once for this plug cycle
        val startLvl = anchorLevel ?: initialLevel
        val gained = latestLevel - startLvl
        if ((sample.status == BatteryManager.BATTERY_STATUS_FULL || sample.levelPercent >= 95) &&
            gained >= minDeltaPercent
        ) {
            val finalized = finalizeSession(sample.timestampMillis, designCapacityMah)
            sessionSavedForCurrentPlug = true
            return finalized
        }

        return null
    }

    private fun startNewSession(sample: BatteryBroadcastSample) {
        active = true
        sessionSavedForCurrentPlug = false
        initialLevel = sample.levelPercent
        initialCounterUah = sample.chargeCounterUah?.takeIf { it > 0L }
        anchorLevel = null
        anchorCounterUah = null
        latestLevel = sample.levelPercent
        latestCounterUah = sample.chargeCounterUah?.takeIf { it > 0L }
        latestTransitionLevel = null
        latestTransitionCounterUah = null
        lastObservedLevel = sample.levelPercent

        lastSampleElapsedMs = sample.elapsedRealtimeMs
        lastSampleScreenOn = sample.isScreenOn
        lastCurrentAbsUa = normalizeCurrentToMicroAmps(sample.currentNowUa)
        integratedUah = 0.0
        screenOffDurationMs = 0L
        screenOnDurationMs = 0L
        totalSamples = 1
        screenOffSamples = if (sample.isScreenOn) 0 else 1
        maxTempC = sample.temperatureCelsius
        tempSum = sample.temperatureCelsius
    }

    private fun finalizeSession(
        timestampMillis: Long,
        designCapacityMah: Int?
    ): CalibrationSessionSample? {
        val startLvl = anchorLevel ?: initialLevel
        val endLvl = latestTransitionLevel ?: latestLevel
        val deltaPercent = endLvl - startLvl
        if (deltaPercent < minDeltaPercent) return null
        if (maxTempC >= maxTempCelsius) return null

        val totalElapsed = screenOffDurationMs + screenOnDurationMs
        val screenOffRatio = if (totalElapsed > 0L) {
            screenOffDurationMs.toFloat() / totalElapsed.toFloat()
        } else {
            screenOffSamples.toFloat() / totalSamples.coerceAtLeast(1).toFloat()
        }
        if (screenOffRatio < minScreenOffRatio) return null

        val startCounter = anchorCounterUah ?: initialCounterUah
        val endCounter = latestTransitionCounterUah ?: latestCounterUah
        val counterDeltaUah = if (startCounter != null && endCounter != null && endCounter > startCounter) {
            (endCounter - startCounter).toDouble()
        } else null

        val estimatedPair: Pair<Int, String>? = when {
            counterDeltaUah != null -> {
                val estMah = ((counterDeltaUah / (deltaPercent / 100.0)) / 1000.0).roundToInt()
                estMah to "charge_counter"
            }
            integratedUah > 10_000.0 -> {
                val estMah = ((integratedUah / (deltaPercent / 100.0)) / 1000.0).roundToInt()
                estMah to "current_integration"
            }
            else -> null
        }

        val (estMah, method) = estimatedPair ?: return null
        if (estMah !in 500..30_000) return null
        if (designCapacityMah != null && designCapacityMah in 500..30_000) {
            val minAllowed = (designCapacityMah * 0.45f).roundToInt()
            val maxAllowed = (designCapacityMah * 1.35f).roundToInt()
            if (estMah !in minAllowed..maxAllowed) return null
        }

        val avgTemp = if (totalSamples > 0) tempSum / totalSamples else maxTempC
        return CalibrationSessionSample(
            estimatedCapacityMah = estMah,
            deltaPercent = deltaPercent,
            timestampMillis = timestampMillis,
            averageTempC = avgTemp,
            screenOffRatio = screenOffRatio.coerceIn(0f, 1f),
            method = method
        )
    }

    private fun resetInternal() {
        active = false
        sessionSavedForCurrentPlug = false
        anchorLevel = null
        anchorCounterUah = null
        latestTransitionLevel = null
        latestTransitionCounterUah = null
        integratedUah = 0.0
        screenOffDurationMs = 0L
        screenOnDurationMs = 0L
        totalSamples = 0
        screenOffSamples = 0
    }

    companion object {
        private const val MAX_INTEGRATION_GAP_MS = 10 * 60 * 1000L

        internal fun normalizeCurrentToMicroAmps(raw: Long?): Long {
            if (raw == null || raw == Long.MIN_VALUE || raw == Long.MAX_VALUE) return 0L
            return abs(raw)
        }
    }
}

/**
 * Multi-source Battery Health & Real Capacity estimator combining:
 * 1) Design Capacity: User Override -> OS PowerProfile reflection -> sysfs charge_full_design -> framework XML
 * 2) Actual Capacity: Tier 1 (sysfs charge_full / FULL-charge ChargeCounter / EnergyCounter)
 *                     -> Tier 2 (Empirical clean charging-session weighted rolling median)
 * 3) Strict event-driven BroadcastReceiver lifecycle (zero polling loops, zero wake locks).
 */
class BatteryHealthEstimator(
    context: Context,
    private val persistence: BatteryHealthPersistence = DataStoreBatteryHealthPersistence(context)
) {
    private val appContext = context.applicationContext
    private val batteryManager = appContext.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
    private val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionTracker = ChargingSessionTracker()

    private val cachedSystemDesign: Pair<Int, String>? by lazy {
        readSystemDesignCapacity(appContext)
    }

    @Volatile
    private var latestStored: StoredBatteryHealthData = StoredBatteryHealthData()

    @Volatile
    private var lastSample: BatteryBroadcastSample? = null

    private val _healthState = MutableStateFlow(BatteryHealthState())
    val healthState: StateFlow<BatteryHealthState> = _healthState.asStateFlow()

    @Volatile
    private var receiverRegistered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> handleBatteryIntent(intent)
                Intent.ACTION_SCREEN_ON -> {
                    sessionTracker.onScreenStateChanged(true, SystemClock.elapsedRealtime())
                }
                Intent.ACTION_SCREEN_OFF -> {
                    sessionTracker.onScreenStateChanged(false, SystemClock.elapsedRealtime())
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    val sticky = runCatching {
                        appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                    }.getOrNull()
                    if (sticky != null) handleBatteryIntent(sticky)
                }
            }
        }
    }

    fun start() {
        scope.launch {
            persistence.dataFlow.collect { stored ->
                latestStored = stored
                recomputeState(lastSample, stored)
            }
        }

        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_POWER_DISCONNECTED)
            }
            val sticky = runCatching {
                ContextCompat.registerReceiver(
                    appContext,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED
                ) ?: appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }.getOrNull()
            receiverRegistered = true
            if (sticky != null) {
                handleBatteryIntent(sticky)
            }
        }
    }

    fun refreshFromSticky() {
        val sticky = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        if (sticky != null) {
            handleBatteryIntent(sticky)
        } else {
            recomputeState(lastSample, latestStored)
        }
    }

    fun stop() {
        if (receiverRegistered) {
            runCatching { appContext.unregisterReceiver(receiver) }
            receiverRegistered = false
        }
        scope.cancel()
    }

    fun setManualDesignCapacity(mah: Int?) {
        scope.launch {
            persistence.setManualDesignCapacity(mah)
        }
    }

    fun resetCalibration() {
        scope.launch {
            persistence.resetCalibration()
        }
    }

    private fun handleBatteryIntent(intent: Intent) {
        val sample = extractSample(intent)
        lastSample = sample

        val effectiveDesign = latestStored.manualDesignCapacityMah ?: cachedSystemDesign?.first

        // Tier 1B capture: record CHARGE_COUNTER when battery reaches 100% / FULL or <= 1% from full
        val counterMah = normalizeSysfsCapacityMah(sample.chargeCounterUah)
        val isChargingOrFull = sample.status == BatteryManager.BATTERY_STATUS_CHARGING ||
            sample.status == BatteryManager.BATTERY_STATUS_FULL
        if (counterMah != null && sample.levelPercent >= 99 && isChargingOrFull) {
            val isExactFull = sample.levelPercent == 100 && sample.status == BatteryManager.BATTERY_STATUS_FULL
            val fullMah = if (sample.levelPercent == 100) {
                counterMah
            } else {
                ((counterMah * 100f) / 99f).roundToInt()
            }
            scope.launch {
                persistence.recordFullChargeCapacity(fullMah, isExactFull, sample.timestampMillis)
            }
        }

        // Tier 2: event-driven clean charging session tracker
        val completedSession = sessionTracker.onBatteryEvent(sample, effectiveDesign)
        if (completedSession != null) {
            scope.launch {
                persistence.appendSession(completedSession)
            }
        }

        recomputeState(sample, latestStored)
    }

    private fun recomputeState(
        sample: BatteryBroadcastSample?,
        stored: StoredBatteryHealthData
    ) {
        val sysfsFull = readSysfsFullCapacity()
        val computed = evaluateState(
            levelPercent = sample?.levelPercent ?: 0,
            status = sample?.status ?: BatteryManager.BATTERY_STATUS_UNKNOWN,
            isCharging = sample != null && (
                sample.status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    sample.status == BatteryManager.BATTERY_STATUS_FULL ||
                    sample.plugged != 0
                ),
            chargeCounterUah = sample?.chargeCounterUah,
            energyCounterNwh = sample?.energyCounterNwh,
            cycleCount = sample?.cycleCount ?: readSysfsCycleCount(),
            sysfsFullMah = sysfsFull,
            systemDesign = cachedSystemDesign,
            stored = stored,
            activeSessionDeltaPercent = sessionTracker.currentActiveDelta()
        )
        _healthState.update { computed }
    }

    private fun extractSample(intent: Intent): BatteryBroadcastSample {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) {
            ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
        } else {
            runCatching {
                batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
            }.getOrDefault(0)
        }

        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val tempC = (intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f)

        val chargeCounterUah = readLongProp(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            ?: readIntProp(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.toLong()
        val currentNowUa = readLongProp(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        val energyCounterNwh = readLongProp(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER)

        val cycleCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            intent.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1).takeIf { it >= 0 }
        } else null

        val isScreenOn = runCatching { powerManager.isInteractive }.getOrDefault(true)

        return BatteryBroadcastSample(
            levelPercent = pct,
            status = status,
            plugged = plugged,
            temperatureCelsius = tempC,
            chargeCounterUah = chargeCounterUah,
            currentNowUa = currentNowUa,
            energyCounterNwh = energyCounterNwh,
            cycleCount = cycleCount,
            isScreenOn = isScreenOn,
            elapsedRealtimeMs = SystemClock.elapsedRealtime(),
            timestampMillis = System.currentTimeMillis()
        )
    }

    private fun readIntProp(id: Int): Int? = runCatching {
        val v = batteryManager.getIntProperty(id)
        if (v == Int.MIN_VALUE || v == Int.MAX_VALUE) null else v
    }.getOrNull()

    private fun readLongProp(id: Int): Long? = runCatching {
        val v = batteryManager.getLongProperty(id)
        if (v == Long.MIN_VALUE || v == Long.MAX_VALUE) null else v
    }.getOrNull()

    companion object {

        fun normalizeSysfsCapacityMah(raw: Long?): Int? {
            if (raw == null || raw <= 0L) return null
            val mah = if (raw > 100_000L) (raw / 1000L) else raw
            return mah.toInt().takeIf { it in 500..30_000 }
        }

        /**
         * Computes outlier-filtered weighted average across valid Tier 2 charging sessions.
         */
        fun aggregateSessionsMah(sessions: List<CalibrationSessionSample>): Int? {
            val valid = sessions.filter { it.estimatedCapacityMah in 500..30_000 && it.deltaPercent >= 25 }
            if (valid.isEmpty()) return null
            if (valid.size == 1) return valid[0].estimatedCapacityMah
            if (valid.size == 2) {
                val w0 = valid[0].deltaPercent.toDouble()
                val w1 = valid[1].deltaPercent.toDouble()
                return ((valid[0].estimatedCapacityMah * w0 + valid[1].estimatedCapacityMah * w1) / (w0 + w1))
                    .roundToInt()
            }

            val sorted = valid.map { it.estimatedCapacityMah }.sorted()
            val median = sorted[sorted.size / 2].toDouble()
            val inliers = valid.filter {
                abs(it.estimatedCapacityMah - median) <= median * 0.15
            }.ifEmpty { valid }

            var weightedSum = 0.0
            var totalWeight = 0.0
            inliers.forEachIndexed { idx, s ->
                val recencyBoost = 1.0 + (idx.toDouble() / inliers.size.coerceAtLeast(1)) * 0.5
                val deltaWeight = (s.deltaPercent / 100.0).coerceIn(0.25, 1.0)
                val screenWeight = 0.7 + 0.3 * s.screenOffRatio.toDouble().coerceIn(0.0, 1.0)
                val w = deltaWeight * recencyBoost * screenWeight
                weightedSum += s.estimatedCapacityMah * w
                totalWeight += w
            }
            return if (totalWeight > 0.0) (weightedSum / totalWeight).roundToInt() else median.roundToInt()
        }

        fun evaluateState(
            levelPercent: Int,
            status: Int,
            isCharging: Boolean,
            chargeCounterUah: Long?,
            energyCounterNwh: Long?,
            cycleCount: Int?,
            sysfsFullMah: Pair<Int, String>?,
            systemDesign: Pair<Int, String>?,
            stored: StoredBatteryHealthData,
            activeSessionDeltaPercent: Int?
        ): BatteryHealthState {
            val designMah = stored.manualDesignCapacityMah ?: systemDesign?.first
            val isManual = stored.manualDesignCapacityMah != null
            val designSource = when {
                isManual -> "Manual Override"
                systemDesign != null -> systemDesign.second
                else -> "Unavailable"
            }

            val liveCounterMah = normalizeSysfsCapacityMah(chargeCounterUah)
            val isLiveExactFull = liveCounterMah != null &&
                levelPercent == 100 &&
                status == BatteryManager.BATTERY_STATUS_FULL

            val sessionCount = stored.sessions.size
            val tier2Mah = aggregateSessionsMah(stored.sessions)

            val measuredMah: Int?
            val confidenceLabel: String
            val sourceLabel: String
            val sourceTier: MeasurementSourceTier
            val needsMoreCal: Boolean

            when {
                // Tier 1A: Kernel sysfs charge_full / batt_full_charge
                sysfsFullMah != null -> {
                    measuredMah = sysfsFullMah.first
                    confidenceLabel = "Exact (System)"
                    sourceLabel = sysfsFullMah.second
                    sourceTier = MeasurementSourceTier.EXACT_SYSTEM
                    needsMoreCal = false
                }
                // Tier 1B (Live 100% Full ChargeCounter)
                isLiveExactFull -> {
                    measuredMah = liveCounterMah
                    confidenceLabel = "Exact (System)"
                    sourceLabel = "Full-Charge Counter"
                    sourceTier = MeasurementSourceTier.EXACT_SYSTEM
                    needsMoreCal = false
                }
                // Tier 1B (Stored Exact Full-Charge snapshot)
                stored.lastFullChargeMah != null && stored.lastFullChargeIsExact -> {
                    measuredMah = stored.lastFullChargeMah
                    confidenceLabel = "Exact (System)"
                    sourceLabel = "Captured Full Charge"
                    sourceTier = MeasurementSourceTier.EXACT_SYSTEM
                    needsMoreCal = false
                }
                // Tier 1B (Live <= 1% away from full)
                liveCounterMah != null &&
                    levelPercent >= 99 &&
                    (status == BatteryManager.BATTERY_STATUS_FULL || status == BatteryManager.BATTERY_STATUS_CHARGING) -> {
                    measuredMah = if (levelPercent == 100) {
                        liveCounterMah
                    } else {
                        ((liveCounterMah * 100f) / 99f).roundToInt()
                    }
                    confidenceLabel = if (status == BatteryManager.BATTERY_STATUS_FULL) {
                        "Exact (System)"
                    } else {
                        "Estimated"
                    }
                    sourceLabel = if (levelPercent == 100) "Charge Counter (100%)" else "Charge Counter (99%)"
                    sourceTier = if (status == BatteryManager.BATTERY_STATUS_FULL) {
                        MeasurementSourceTier.EXACT_SYSTEM
                    } else {
                        MeasurementSourceTier.ESTIMATED_SYSTEM
                    }
                    needsMoreCal = status != BatteryManager.BATTERY_STATUS_FULL && sessionCount < 3
                }
                // Tier 2: High-confidence session average (3+ sessions)
                tier2Mah != null && sessionCount >= 3 -> {
                    measuredMah = tier2Mah
                    confidenceLabel = "High Confidence (Avg of $sessionCount sessions)"
                    sourceLabel = "Charging Session Avg"
                    sourceTier = MeasurementSourceTier.EMPIRICAL_SESSIONS
                    needsMoreCal = false
                }
                // Tier 2: Calibrating (1-2 sessions)
                tier2Mah != null && sessionCount in 1..2 -> {
                    measuredMah = tier2Mah
                    confidenceLabel = "Calibrating ($sessionCount/3 sessions)"
                    sourceLabel = "Charging Session Avg"
                    sourceTier = MeasurementSourceTier.EMPIRICAL_SESSIONS
                    needsMoreCal = true
                }
                // Tier 1B (Non-exact ~99% stored full snapshot)
                stored.lastFullChargeMah != null -> {
                    measuredMah = stored.lastFullChargeMah
                    confidenceLabel = "Estimated"
                    sourceLabel = "Charge Counter (~99%)"
                    sourceTier = MeasurementSourceTier.ESTIMATED_SYSTEM
                    needsMoreCal = true
                }
                // Tier 1C: Energy Counter fallback at 100%/full
                energyCounterNwh != null && energyCounterNwh > 0L && levelPercent >= 99 && isCharging -> {
                    val estEnergyMah = ((energyCounterNwh / 3_850_000.0) * (100.0 / levelPercent.coerceAtLeast(99)))
                        .roundToInt()
                        .takeIf { it in 500..30_000 }
                    measuredMah = estEnergyMah
                    confidenceLabel = if (estEnergyMah != null) "Estimated" else "Calibrating (0/3 sessions)"
                    sourceLabel = if (estEnergyMah != null) "Energy Counter" else "Awaiting Charge Session"
                    sourceTier = if (estEnergyMah != null) {
                        MeasurementSourceTier.ESTIMATED_SYSTEM
                    } else {
                        MeasurementSourceTier.UNAVAILABLE
                    }
                    needsMoreCal = true
                }
                else -> {
                    measuredMah = null
                    confidenceLabel = "Calibrating (0/3 sessions)"
                    sourceLabel = if (isCharging) "Tracking Charge Session" else "Awaiting Charge Session"
                    sourceTier = MeasurementSourceTier.UNAVAILABLE
                    needsMoreCal = true
                }
            }

            val rawPct = if (measuredMah != null && designMah != null && designMah > 0) {
                (measuredMah.toFloat() / designMah.toFloat()) * 100f
            } else null
            val clampedPct = rawPct?.coerceIn(0f, 100f)
            val isOverProvisioned = rawPct != null && rawPct > 100.5f
            val statusTier = clampedPct?.let { BatteryHealthTier.fromPercent(it) }

            return BatteryHealthState(
                healthPercent = clampedPct,
                rawHealthPercent = rawPct,
                isOverProvisioned = isOverProvisioned,
                measuredCapacityMah = measuredMah,
                designCapacityMah = designMah,
                systemDesignCapacityMah = systemDesign?.first,
                designCapacitySource = designSource,
                isDesignCapacityManual = isManual,
                cycleCount = cycleCount,
                energyCounterNwh = energyCounterNwh?.takeIf { it > 0L },
                confidenceLabel = confidenceLabel,
                sourceLabel = sourceLabel,
                sourceTier = sourceTier,
                statusTier = statusTier,
                validSessionCount = sessionCount,
                isCharging = isCharging,
                activeSessionDeltaPercent = activeSessionDeltaPercent,
                needsMoreCalibration = needsMoreCal
            )
        }

        private fun readSystemDesignCapacity(context: Context): Pair<Int, String>? {
            val powerProfileVal = readPowerProfileCapacity(context)
            // Ignore AOSP 1000 mAh dummy placeholder if sysfs kernel design value is readable
            val sysfsDesignVal = readSysfsFirstValid(
                listOf(
                    "/sys/class/power_supply/battery/charge_full_design",
                    "/sys/class/power_supply/bms/charge_full_design",
                    "/sys/class/power_supply/maxfg/charge_full_design"
                )
            )
            if (powerProfileVal != null && powerProfileVal >= 1200) {
                return powerProfileVal to "PowerProfile (OS)"
            }
            if (sysfsDesignVal != null) {
                return sysfsDesignVal to "Sysfs Design"
            }
            val xmlFallback = readFrameworkPowerProfileXml()
            if (xmlFallback != null && xmlFallback >= 1200) {
                return xmlFallback to "PowerProfile XML"
            }
            if (powerProfileVal != null) {
                return powerProfileVal to "PowerProfile (OS)"
            }
            return xmlFallback?.let { it to "PowerProfile XML" }
        }

        private fun readPowerProfileCapacity(context: Context): Int? {
            return runCatching {
                val clazz = Class.forName("com.android.internal.os.PowerProfile")
                val ctor = clazz.getConstructor(Context::class.java)
                val instance = ctor.newInstance(context)
                val directMethod = runCatching { clazz.getMethod("getBatteryCapacity") }.getOrNull()
                val raw = if (directMethod != null) {
                    (directMethod.invoke(instance) as? Number)?.toDouble()
                } else {
                    val avgMethod = clazz.getMethod("getAveragePower", String::class.java)
                    (avgMethod.invoke(instance, "battery.capacity") as? Number)?.toDouble()
                }
                raw?.roundToInt()?.takeIf { it in 500..30_000 }
            }.getOrNull()
        }

        private fun readFrameworkPowerProfileXml(): Int? {
            return runCatching {
                val res = Resources.getSystem()
                val xmlId = res.getIdentifier("power_profile", "xml", "android")
                if (xmlId == 0) return@runCatching null
                val parser = res.getXml(xmlId)
                var result: Int? = null
                while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType == XmlPullParser.START_TAG && parser.name == "item") {
                        val nameAttr = parser.getAttributeValue(null, "name")
                        if (nameAttr == "battery.capacity") {
                            val textVal = parser.nextText().trim().toDoubleOrNull()
                            result = textVal?.roundToInt()?.takeIf { it in 500..30_000 }
                            break
                        }
                    }
                    parser.next()
                }
                parser.close()
                result
            }.getOrNull()
        }

        private fun readSysfsFullCapacity(): Pair<Int, String>? {
            val candidates = listOf(
                "/sys/class/power_supply/battery/charge_full" to "Sysfs (charge_full)",
                "/sys/class/power_supply/battery/batt_full_charge" to "Sysfs (batt_full_charge)",
                "/sys/class/power_supply/bms/charge_full" to "Sysfs (bms/charge_full)",
                "/sys/class/power_supply/maxfg/charge_full" to "Sysfs (maxfg/charge_full)"
            )
            for ((path, label) in candidates) {
                val raw = readLongFile(path) ?: continue
                val mah = normalizeSysfsCapacityMah(raw) ?: continue
                return mah to label
            }
            return null
        }

        private fun readSysfsFirstValid(paths: List<String>): Int? {
            for (path in paths) {
                val raw = readLongFile(path) ?: continue
                val mah = normalizeSysfsCapacityMah(raw) ?: continue
                return mah
            }
            return null
        }

        private fun readSysfsCycleCount(): Int? {
            val paths = listOf(
                "/sys/class/power_supply/battery/cycle_count",
                "/sys/class/power_supply/bms/cycle_count"
            )
            for (p in paths) {
                val v = readLongFile(p)?.toInt()?.takeIf { it >= 0 }
                if (v != null) return v
            }
            return null
        }

        private fun readLongFile(path: String): Long? {
            return runCatching {
                val f = File(path)
                if (!f.exists() || !f.canRead()) return@runCatching null
                f.readText().trim().toLongOrNull()
            }.getOrNull()
        }
    }
}
