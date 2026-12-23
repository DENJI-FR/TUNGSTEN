package com.phonepulse.monitor.data.collector

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.phonepulse.monitor.data.model.HardwareSensorMetadata
import com.phonepulse.monitor.data.model.LiveSensorValues
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class SensorCollector(context: Context) {

    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager

    fun getAllSensors(): List<HardwareSensorMetadata> {
        return sensorManager.getSensorList(Sensor.TYPE_ALL)
            .map { s ->
                HardwareSensorMetadata(
                    name = s.name,
                    vendor = s.vendor,
                    type = s.type,
                    typeName = sensorTypeLabel(s.type),
                    maxRange = s.maximumRange,
                    resolution = s.resolution,
                    powerMa = s.power,
                    minDelayUs = s.minDelay,
                    isWakeUpSensor = s.isWakeUpSensor
                )
            }
            .sortedBy { it.typeName }
    }

    fun observeLiveSensors(): Flow<LiveSensorValues> = callbackFlow {
        var current = LiveSensorValues(
            proximityMaxRange = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.maximumRange
        )
        trySend(current)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                current = when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> current.copy(
                        accelerometer = Triple(event.values[0], event.values[1], event.values[2])
                    )
                    Sensor.TYPE_GYROSCOPE -> current.copy(
                        gyroscope = Triple(event.values[0], event.values[1], event.values[2])
                    )
                    Sensor.TYPE_MAGNETIC_FIELD -> current.copy(
                        magnetometer = Triple(event.values[0], event.values[1], event.values[2])
                    )
                    Sensor.TYPE_LIGHT -> current.copy(lightLux = event.values[0])
                    Sensor.TYPE_PRESSURE -> current.copy(pressureHpa = event.values[0])
                    Sensor.TYPE_PROXIMITY -> current.copy(
                        proximityCm = event.values[0],
                        proximityMaxRange = event.sensor.maximumRange
                    )
                    else -> current
                }
                trySend(current)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val targetTypes = listOf(
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_MAGNETIC_FIELD,
            Sensor.TYPE_LIGHT,
            Sensor.TYPE_PRESSURE,
            Sensor.TYPE_PROXIMITY
        )

        targetTypes.forEach { type ->
            sensorManager.getDefaultSensor(type)?.let { sensor ->
                sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
            }
        }

        awaitClose {
            sensorManager.unregisterListener(listener)
        }
    }

    private fun sensorTypeLabel(type: Int): String = when (type) {
        Sensor.TYPE_ACCELEROMETER -> "Accelerometer"
        Sensor.TYPE_MAGNETIC_FIELD -> "Magnetometer"
        Sensor.TYPE_GYROSCOPE -> "Gyroscope"
        Sensor.TYPE_LIGHT -> "Ambient Light"
        Sensor.TYPE_PRESSURE -> "Barometer"
        Sensor.TYPE_PROXIMITY -> "Proximity"
        Sensor.TYPE_GRAVITY -> "Gravity"
        Sensor.TYPE_LINEAR_ACCELERATION -> "Linear Acceleration"
        Sensor.TYPE_ROTATION_VECTOR -> "Rotation Vector"
        Sensor.TYPE_RELATIVE_HUMIDITY -> "Humidity"
        Sensor.TYPE_AMBIENT_TEMPERATURE -> "Ambient Temp"
        Sensor.TYPE_STEP_COUNTER -> "Step Counter"
        Sensor.TYPE_STEP_DETECTOR -> "Step Detector"
        Sensor.TYPE_HEART_RATE -> "Heart Rate"
        Sensor.TYPE_HINGE_ANGLE -> "Hinge Angle"
        else -> "Sensor #$type"
    }
}
