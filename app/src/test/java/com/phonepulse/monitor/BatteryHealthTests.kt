package com.phonepulse.monitor

import android.os.BatteryManager
import com.phonepulse.monitor.battery.BatteryBroadcastSample
import com.phonepulse.monitor.battery.BatteryHealthEstimator
import com.phonepulse.monitor.battery.BatteryHealthSessionCodec
import com.phonepulse.monitor.battery.BatteryHealthTier
import com.phonepulse.monitor.battery.CalibrationSessionSample
import com.phonepulse.monitor.battery.ChargingSessionTracker
import com.phonepulse.monitor.battery.MeasurementSourceTier
import com.phonepulse.monitor.battery.StoredBatteryHealthData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryHealthTests {

    @Test
    fun normalizeSysfsCapacityMah_convertsMicroAmpHoursAndRejectsOutliers() {
        assertEquals(4820, BatteryHealthEstimator.normalizeSysfsCapacityMah(4_820_000L))
        assertEquals(5000, BatteryHealthEstimator.normalizeSysfsCapacityMah(5000L))
        assertNull(BatteryHealthEstimator.normalizeSysfsCapacityMah(0L))
        assertNull(BatteryHealthEstimator.normalizeSysfsCapacityMah(-500_000L))
        assertNull(BatteryHealthEstimator.normalizeSysfsCapacityMah(200L))
    }

    @Test
    fun evaluateState_respectsStrictPriorityAndStatusTiers() {
        // 1. Tier 1 Sysfs wins over everything
        val sysfsState = BatteryHealthEstimator.evaluateState(
            levelPercent = 64,
            status = BatteryManager.BATTERY_STATUS_DISCHARGING,
            isCharging = false,
            chargeCounterUah = 3_000_000L,
            energyCounterNwh = null,
            cycleCount = 128,
            sysfsFullMah = 4710 to "Sysfs (charge_full)",
            systemDesign = 5000 to "PowerProfile (OS)",
            stored = StoredBatteryHealthData(
                sessions = listOf(
                    CalibrationSessionSample(4500, 60, 1L, 33f, 0.9f, "charge_counter")
                )
            ),
            activeSessionDeltaPercent = null
        )
        assertEquals(94.2f, sysfsState.healthPercent!!, 0.05f)
        assertEquals(4710, sysfsState.measuredCapacityMah)
        assertEquals(5000, sysfsState.designCapacityMah)
        assertEquals(128, sysfsState.cycleCount)
        assertEquals("Exact (System)", sysfsState.confidenceLabel)
        assertEquals(BatteryHealthTier.EXCELLENT, sysfsState.statusTier)
        assertEquals(MeasurementSourceTier.EXACT_SYSTEM, sysfsState.sourceTier)
        assertFalse(sysfsState.needsMoreCalibration)

        // 2. Tier 1 ChargeCounter at 100% FULL with Manual Design Override & Over-Provisioned cell
        val fullOverProvisioned = BatteryHealthEstimator.evaluateState(
            levelPercent = 100,
            status = BatteryManager.BATTERY_STATUS_FULL,
            isCharging = true,
            chargeCounterUah = 4_920_000L,
            energyCounterNwh = null,
            cycleCount = 14,
            sysfsFullMah = null,
            systemDesign = 4500 to "PowerProfile (OS)",
            stored = StoredBatteryHealthData(manualDesignCapacityMah = 4800),
            activeSessionDeltaPercent = null
        )
        assertEquals(4800, fullOverProvisioned.designCapacityMah)
        assertTrue(fullOverProvisioned.isDesignCapacityManual)
        assertEquals("Manual Override", fullOverProvisioned.designCapacitySource)
        assertEquals(100.0f, fullOverProvisioned.healthPercent!!, 0.01f)
        assertTrue(fullOverProvisioned.isOverProvisioned)
        assertTrue(fullOverProvisioned.rawHealthPercent!! > 102f)

        // 3. Tier 2 Calibrating (1-2 sessions) -> Replace Soon (<70%) tier
        val wornCalibrating = BatteryHealthEstimator.evaluateState(
            levelPercent = 45,
            status = BatteryManager.BATTERY_STATUS_DISCHARGING,
            isCharging = false,
            chargeCounterUah = null,
            energyCounterNwh = null,
            cycleCount = null,
            sysfsFullMah = null,
            systemDesign = 5000 to "PowerProfile (OS)",
            stored = StoredBatteryHealthData(
                sessions = listOf(
                    CalibrationSessionSample(3350, 50, 100L, 32f, 0.9f, "charge_counter"),
                    CalibrationSessionSample(3400, 45, 200L, 31f, 0.85f, "charge_counter")
                )
            ),
            activeSessionDeltaPercent = null
        )
        assertEquals("Calibrating (2/3 sessions)", wornCalibrating.confidenceLabel)
        assertEquals(BatteryHealthTier.REPLACE_SOON, wornCalibrating.statusTier)
        assertTrue(wornCalibrating.needsMoreCalibration)

        // 4. Zero data -> awaiting first calibration session
        val awaiting = BatteryHealthEstimator.evaluateState(
            levelPercent = 50,
            status = BatteryManager.BATTERY_STATUS_DISCHARGING,
            isCharging = false,
            chargeCounterUah = 2_300_000L,
            energyCounterNwh = null,
            cycleCount = null,
            sysfsFullMah = null,
            systemDesign = 5000 to "PowerProfile (OS)",
            stored = StoredBatteryHealthData(),
            activeSessionDeltaPercent = null
        )
        assertNull(awaiting.healthPercent)
        assertEquals("Calibrating (0/3 sessions)", awaiting.confidenceLabel)
        assertTrue(awaiting.needsMoreCalibration)
    }

    @Test
    fun aggregateSessionsMah_filtersOutliersAndWeightsDeltaAndRecency() {
        val sessions = listOf(
            CalibrationSessionSample(4650, 40, 100L, 31f, 0.9f, "charge_counter"),
            CalibrationSessionSample(9800, 35, 200L, 33f, 0.8f, "charge_counter"), // crazy outlier
            CalibrationSessionSample(4700, 65, 300L, 32f, 0.95f, "charge_counter"),
            CalibrationSessionSample(4680, 55, 400L, 30f, 0.92f, "charge_counter"),
            CalibrationSessionSample(4720, 70, 500L, 31f, 0.98f, "charge_counter")
        )
        val aggregated = BatteryHealthEstimator.aggregateSessionsMah(sessions)
        assertNotNull(aggregated)
        // Must ignore 9800 outlier and stay tightly around 4680..4715 mAh
        assertTrue("Expected ~4700, got $aggregated", aggregated in 4660..4730)

        val encoded = BatteryHealthSessionCodec.encode(sessions)
        val decoded = BatteryHealthSessionCodec.decode(encoded)
        assertEquals(sessions.size, decoded.size)
        assertEquals(sessions[2].estimatedCapacityMah, decoded[2].estimatedCapacityMah)
        assertEquals(sessions[2].deltaPercent, decoded[2].deltaPercent)
        assertEquals(sessions[2].method, decoded[2].method)
    }

    @Test
    fun chargingSessionTracker_acceptsCleanSessionAndRejectsNoisyHotOrShort() {
        val tracker = ChargingSessionTracker()

        // Clean session: plug at 20%, edge tick at 21% (1,000,000 uAh), unplug at 81% (3,820,000 uAh)
        // delta = 60%, counterDelta = 2,820,000 uAh -> est = 4,700 mAh
        assertNull(tracker.onBatteryEvent(sample(20, BatteryManager.BATTERY_STATUS_CHARGING, 1, 31f, 955_000L, false, 0L), 5000))
        assertNull(tracker.onBatteryEvent(sample(21, BatteryManager.BATTERY_STATUS_CHARGING, 1, 32f, 1_000_000L, false, 60_000L), 5000))
        assertNull(tracker.onBatteryEvent(sample(81, BatteryManager.BATTERY_STATUS_CHARGING, 1, 34f, 3_820_000L, false, 2_400_000L), 5000))
        val cleanResult = tracker.onBatteryEvent(sample(81, BatteryManager.BATTERY_STATUS_DISCHARGING, 0, 34f, 3_820_000L, true, 2_410_000L), 5000)
        assertNotNull(cleanResult)
        assertEquals(4700, cleanResult!!.estimatedCapacityMah)
        assertEquals(60, cleanResult.deltaPercent)
        assertEquals("charge_counter", cleanResult.method)

        // Too short session (10% gain) -> must be rejected
        assertNull(tracker.onBatteryEvent(sample(40, BatteryManager.BATTERY_STATUS_CHARGING, 1, 30f, 1_800_000L, false, 3_000_000L), 5000))
        assertNull(tracker.onBatteryEvent(sample(50, BatteryManager.BATTERY_STATUS_CHARGING, 1, 31f, 2_270_000L, false, 3_400_000L), 5000))
        val shortResult = tracker.onBatteryEvent(sample(50, BatteryManager.BATTERY_STATUS_DISCHARGING, 0, 31f, 2_270_000L, false, 3_410_000L), 5000)
        assertNull(shortResult)

        // Too hot session (43.5°C) -> must be rejected
        assertNull(tracker.onBatteryEvent(sample(20, BatteryManager.BATTERY_STATUS_CHARGING, 1, 33f, 950_000L, false, 4_000_000L), 5000))
        assertNull(tracker.onBatteryEvent(sample(21, BatteryManager.BATTERY_STATUS_CHARGING, 1, 34f, 1_000_000L, false, 4_060_000L), 5000))
        assertNull(tracker.onBatteryEvent(sample(75, BatteryManager.BATTERY_STATUS_CHARGING, 1, 43.5f, 3_538_000L, false, 5_500_000L), 5000))
        val hotResult = tracker.onBatteryEvent(sample(75, BatteryManager.BATTERY_STATUS_DISCHARGING, 0, 42.8f, 3_538_000L, false, 5_510_000L), 5000)
        assertNull(hotResult)

        // Screen ON heavy usage -> must be rejected
        assertNull(tracker.onBatteryEvent(sample(20, BatteryManager.BATTERY_STATUS_CHARGING, 1, 31f, 950_000L, true, 6_000_000L), 5000))
        assertNull(tracker.onBatteryEvent(sample(21, BatteryManager.BATTERY_STATUS_CHARGING, 1, 32f, 1_000_000L, true, 6_060_000L), 5000))
        assertNull(tracker.onBatteryEvent(sample(71, BatteryManager.BATTERY_STATUS_CHARGING, 1, 33f, 3_350_000L, true, 7_500_000L), 5000))
        val screenOnResult = tracker.onBatteryEvent(sample(71, BatteryManager.BATTERY_STATUS_DISCHARGING, 0, 33f, 3_350_000L, true, 7_510_000L), 5000)
        assertNull(screenOnResult)
    }

    @Test
    fun chargingSessionTracker_fallsBackToCurrentIntegrationWhenChargeCounterUnavailable() {
        val tracker = ChargingSessionTracker()
        // 20% -> 21% -> 71% (delta 50%), 3,000,000 uA (3A) for 0.8 hours (2,880,000 ms) = 2,400,000 uAh -> 4,800 mAh
        assertNull(tracker.onBatteryEvent(sample(20, BatteryManager.BATTERY_STATUS_CHARGING, 1, 30f, null, false, 0L, 3_000_000L), 5000))
        assertNull(tracker.onBatteryEvent(sample(21, BatteryManager.BATTERY_STATUS_CHARGING, 1, 30f, null, false, 60_000L, 3_000_000L), 5000))
        // Step every 5 minutes (300_000ms) for 48 minutes (2,880,000ms) to accumulate clean current integral
        var elapsed = 60_000L
        for (pct in 26..71 step 5) {
            elapsed += 288_000L
            assertNull(tracker.onBatteryEvent(sample(pct, BatteryManager.BATTERY_STATUS_CHARGING, 1, 31f, null, false, elapsed, 3_000_000L), 5000))
        }
        val finalized = tracker.onBatteryEvent(sample(71, BatteryManager.BATTERY_STATUS_DISCHARGING, 0, 31f, null, false, elapsed + 1_000L, 0L), 5000)
        assertNotNull(finalized)
        assertEquals("current_integration", finalized!!.method)
        assertTrue("Expected ~4800 mAh, got ${finalized.estimatedCapacityMah}", finalized.estimatedCapacityMah in 4750..4850)
    }

    private fun sample(
        level: Int,
        status: Int,
        plugged: Int,
        tempC: Float,
        chargeCounterUah: Long?,
        screenOn: Boolean,
        elapsedMs: Long,
        currentNowUa: Long? = 2_000_000L
    ): BatteryBroadcastSample = BatteryBroadcastSample(
        levelPercent = level,
        status = status,
        plugged = plugged,
        temperatureCelsius = tempC,
        chargeCounterUah = chargeCounterUah,
        currentNowUa = currentNowUa,
        energyCounterNwh = null,
        cycleCount = null,
        isScreenOn = screenOn,
        elapsedRealtimeMs = elapsedMs,
        timestampMillis = 1_700_000_000_000L + elapsedMs
    )
}
