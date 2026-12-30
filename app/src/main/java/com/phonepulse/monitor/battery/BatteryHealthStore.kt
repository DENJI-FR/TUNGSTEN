package com.phonepulse.monitor.battery

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

private val Context.batteryHealthDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "tungsten_battery_health"
)

interface BatteryHealthPersistence {
    val dataFlow: Flow<StoredBatteryHealthData>
    suspend fun readSnapshot(): StoredBatteryHealthData
    suspend fun setManualDesignCapacity(mah: Int?)
    suspend fun recordFullChargeCapacity(mah: Int, isExact: Boolean, timestampMillis: Long)
    suspend fun appendSession(sample: CalibrationSessionSample, maxSessions: Int = 10)
    suspend fun resetCalibration()
}

class DataStoreBatteryHealthPersistence(
    context: Context
) : BatteryHealthPersistence {

    private val dataStore = context.applicationContext.batteryHealthDataStore

    override val dataFlow: Flow<StoredBatteryHealthData> = dataStore.data.map { prefs ->
        StoredBatteryHealthData(
            manualDesignCapacityMah = prefs[KEY_MANUAL_DESIGN_MAH]?.takeIf { it in 500..30_000 },
            lastFullChargeMah = prefs[KEY_FULL_CHARGE_MAH]?.takeIf { it in 500..30_000 },
            lastFullChargeIsExact = prefs[KEY_FULL_CHARGE_EXACT] ?: false,
            lastFullChargeTimestampMillis = prefs[KEY_FULL_CHARGE_TS],
            sessions = BatteryHealthSessionCodec.decode(prefs[KEY_SESSIONS_RAW])
        )
    }

    override suspend fun readSnapshot(): StoredBatteryHealthData = dataFlow.first()

    override suspend fun setManualDesignCapacity(mah: Int?) {
        dataStore.edit { prefs ->
            if (mah != null && mah in 500..30_000) {
                prefs[KEY_MANUAL_DESIGN_MAH] = mah
            } else {
                prefs.remove(KEY_MANUAL_DESIGN_MAH)
            }
        }
    }

    override suspend fun recordFullChargeCapacity(
        mah: Int,
        isExact: Boolean,
        timestampMillis: Long
    ) {
        if (mah !in 500..30_000) return
        dataStore.edit { prefs ->
            val prevExact = prefs[KEY_FULL_CHARGE_EXACT] ?: false
            // Never overwrite an exact FULL-state snapshot with a 99% near-full estimate
            if (!isExact && prevExact) return@edit
            prefs[KEY_FULL_CHARGE_MAH] = mah
            prefs[KEY_FULL_CHARGE_EXACT] = isExact
            prefs[KEY_FULL_CHARGE_TS] = timestampMillis
        }
    }

    override suspend fun appendSession(sample: CalibrationSessionSample, maxSessions: Int) {
        if (sample.estimatedCapacityMah !in 500..30_000 || sample.deltaPercent < 25) return
        dataStore.edit { prefs ->
            val current = BatteryHealthSessionCodec.decode(prefs[KEY_SESSIONS_RAW])
            val updated = (current + sample).takeLast(maxSessions.coerceIn(1, 10))
            prefs[KEY_SESSIONS_RAW] = BatteryHealthSessionCodec.encode(updated)
        }
    }

    override suspend fun resetCalibration() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_FULL_CHARGE_MAH)
            prefs.remove(KEY_FULL_CHARGE_EXACT)
            prefs.remove(KEY_FULL_CHARGE_TS)
            prefs.remove(KEY_SESSIONS_RAW)
        }
    }

    companion object {
        private val KEY_MANUAL_DESIGN_MAH = intPreferencesKey("manual_design_mah")
        private val KEY_FULL_CHARGE_MAH = intPreferencesKey("full_charge_mah")
        private val KEY_FULL_CHARGE_EXACT = booleanPreferencesKey("full_charge_exact")
        private val KEY_FULL_CHARGE_TS = longPreferencesKey("full_charge_ts")
        private val KEY_SESSIONS_RAW = stringPreferencesKey("calibration_sessions")
    }
}

object BatteryHealthSessionCodec {

    fun encode(sessions: List<CalibrationSessionSample>): String {
        return sessions.joinToString("\n") { s ->
            val tempTenths = (s.averageTempC * 10f).roundToInt()
            val screenOffPct = (s.screenOffRatio.coerceIn(0f, 1f) * 100f).roundToInt()
            val cleanMethod = s.method.replace('|', '_').replace('\n', '_')
            "${s.timestampMillis}|${s.estimatedCapacityMah}|${s.deltaPercent}|$tempTenths|$screenOffPct|$cleanMethod"
        }
    }

    fun decode(raw: String?): List<CalibrationSessionSample> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lineSequence()
            .mapNotNull { line ->
                val parts = line.trim().split('|')
                if (parts.size < 6) return@mapNotNull null
                val ts = parts[0].toLongOrNull() ?: return@mapNotNull null
                val mah = parts[1].toIntOrNull()?.takeIf { it in 500..30_000 } ?: return@mapNotNull null
                val delta = parts[2].toIntOrNull()?.takeIf { it in 1..100 } ?: return@mapNotNull null
                val tempTenths = parts[3].toIntOrNull() ?: return@mapNotNull null
                val screenOffPct = parts[4].toIntOrNull() ?: return@mapNotNull null
                val method = parts[5].ifBlank { "charge_counter" }
                CalibrationSessionSample(
                    estimatedCapacityMah = mah,
                    deltaPercent = delta,
                    timestampMillis = ts,
                    averageTempC = tempTenths / 10f,
                    screenOffRatio = (screenOffPct / 100f).coerceIn(0f, 1f),
                    method = method
                )
            }
            .toList()
    }
}
