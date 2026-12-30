package com.phonepulse.monitor.battery

enum class BatteryHealthTier(val label: String) {
    EXCELLENT("Excellent (≥90%)"),
    GOOD("Good (80–89%)"),
    FAIR("Fair (70–79%)"),
    REPLACE_SOON("Replace Soon (<70%)");

    companion object {
        fun fromPercent(percent: Float): BatteryHealthTier = when {
            percent >= 90f -> EXCELLENT
            percent >= 80f -> GOOD
            percent >= 70f -> FAIR
            else -> REPLACE_SOON
        }
    }
}

enum class MeasurementSourceTier {
    EXACT_SYSTEM,
    ESTIMATED_SYSTEM,
    EMPIRICAL_SESSIONS,
    UNAVAILABLE
}

data class CalibrationSessionSample(
    val estimatedCapacityMah: Int,
    val deltaPercent: Int,
    val timestampMillis: Long,
    val averageTempC: Float,
    val screenOffRatio: Float,
    val method: String
)

data class StoredBatteryHealthData(
    val manualDesignCapacityMah: Int? = null,
    val lastFullChargeMah: Int? = null,
    val lastFullChargeIsExact: Boolean = false,
    val lastFullChargeTimestampMillis: Long? = null,
    val sessions: List<CalibrationSessionSample> = emptyList()
)

data class BatteryHealthState(
    val healthPercent: Float? = null,
    val rawHealthPercent: Float? = null,
    val isOverProvisioned: Boolean = false,
    val measuredCapacityMah: Int? = null,
    val designCapacityMah: Int? = null,
    val systemDesignCapacityMah: Int? = null,
    val designCapacitySource: String = "Unavailable",
    val isDesignCapacityManual: Boolean = false,
    val cycleCount: Int? = null,
    val energyCounterNwh: Long? = null,
    val confidenceLabel: String = "Calibrating (0/3 sessions)",
    val sourceLabel: String = "Awaiting Charge Data",
    val sourceTier: MeasurementSourceTier = MeasurementSourceTier.UNAVAILABLE,
    val statusTier: BatteryHealthTier? = null,
    val validSessionCount: Int = 0,
    val isCharging: Boolean = false,
    val activeSessionDeltaPercent: Int? = null,
    val needsMoreCalibration: Boolean = true
) {
    val statusTierLabel: String?
        get() = statusTier?.label
}
