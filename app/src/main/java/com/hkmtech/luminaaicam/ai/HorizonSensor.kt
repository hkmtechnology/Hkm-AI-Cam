package com.hkmtech.luminaaicam.ai

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.hkmtech.luminaaicam.model.HorizonMath
import com.hkmtech.luminaaicam.model.HorizonState
import kotlin.math.sqrt

/**
 * Provides unwrapped, orientation-aware horizon roll state (Portrait 0°, Landscape ±90°,
 * Upside-Down 180°, and Flat overhead bubble) plus 3D gravity-projected gyroscope yaw
 * for Panorama sweeps.
 */
class HorizonSensor(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gravitySensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroSensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    val hasGyroscope: Boolean
        get() = gyroSensor != null

    private var hasGravityReading = false
    private var lastGx = 0f
    private var lastGy = 9.81f
    private var lastGz = 0f
    private var currentHorizon = HorizonState()
    private var accumulatedYawDeg = 0f
    private var lastGyroTimestampNs = 0L

    private var onHorizonChanged: ((HorizonState) -> Unit)? = null
    private var onPanYawChanged: ((yawDeg: Float) -> Unit)? = null

    fun start(
        onHorizon: (HorizonState) -> Unit,
        onPanYaw: ((yawDeg: Float) -> Unit)? = null
    ) {
        onHorizonChanged = onHorizon
        onPanYawChanged = onPanYaw
        hasGravityReading = false
        gravitySensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
        gyroSensor?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun resetPanYaw() {
        accumulatedYawDeg = 0f
        lastGyroTimestampNs = 0L
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        onHorizonChanged = null
        onPanYawChanged = null
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                val x = event.values[0]
                val y = event.values[1]
                val z = event.values[2]
                lastGx = x
                lastGy = y
                lastGz = z
                val alpha = if (!hasGravityReading) 1f else 0.24f
                hasGravityReading = true
                currentHorizon = HorizonMath.computeReading(
                    x = x,
                    y = y,
                    z = z,
                    prevUnwrappedDeg = currentHorizon.canvasHorizonDeg,
                    prevCardinalDeg = currentHorizon.cardinalDeg,
                    wasFlatMode = currentHorizon.isFlatMode,
                    smoothingAlpha = alpha
                )
                onHorizonChanged?.invoke(currentHorizon)
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (lastGyroTimestampNs != 0L) {
                    val dt = (event.timestamp - lastGyroTimestampNs) * 1e-9f
                    if (dt in 0f..0.25f) {
                        val gMag = sqrt(lastGx * lastGx + lastGy * lastGy + lastGz * lastGz).coerceAtLeast(0.5f)
                        val wx = event.values[0]
                        val wy = event.values[1]
                        val wz = event.values[2]
                        val yawRadPerSec = -(wx * (lastGx / gMag) + wy * (lastGy / gMag) + wz * (lastGz / gMag))
                        val degDelta = Math.toDegrees((yawRadPerSec * dt).toDouble()).toFloat()
                        accumulatedYawDeg += degDelta
                        onPanYawChanged?.invoke(accumulatedYawDeg)
                    }
                }
                lastGyroTimestampNs = event.timestamp
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
