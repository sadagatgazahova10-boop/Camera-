package com.lipsync.cam60.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager

/**
 * Lightweight gyroscope stabilizer feeding smooth, clamped pan/roll compensation
 * into the GL vertex matrix — avoids vendor zoomEisMode=1 30 fps penalty on TECNO-CLA6.
 */
class GyroEisSensor(
    context: Context,
    private val onTransform: (offsetX: Float, offsetY: Float, rollRad: Float) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyro: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private var active = false
    private var lastTimestampNs = 0L
    private var offsetX = 0f
    private var offsetY = 0f
    private var rollRad = 0f

    val isAvailable: Boolean get() = gyro != null

    fun start() {
        if (active || gyro == null) return
        active = true
        lastTimestampNs = 0L
        offsetX = 0f
        offsetY = 0f
        rollRad = 0f
        sensorManager.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stop() {
        if (!active) return
        active = false
        sensorManager.unregisterListener(this)
        offsetX = 0f
        offsetY = 0f
        rollRad = 0f
        onTransform(0f, 0f, 0f)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.values.size < 3) return
        if (lastTimestampNs == 0L) {
            lastTimestampNs = event.timestamp
            return
        }
        val dt = ((event.timestamp - lastTimestampNs) / 1_000_000_000.0f).coerceIn(0f, 0.05f)
        lastTimestampNs = event.timestamp

        // Angular velocity rad/s (portrait phone held upright)
        val wx = event.values[0]
        val wy = event.values[1]
        val wz = event.values[2]

        // High-pass leaky integration so horizon never drifts on slow pans
        val decay = (1f - dt * 5.2f).coerceIn(0.6f, 0.99f)
        offsetX = (offsetX * decay - wy * dt * 0.24f).coerceIn(-MAX_OFFSET, MAX_OFFSET)
        offsetY = (offsetY * decay + wx * dt * 0.24f).coerceIn(-MAX_OFFSET, MAX_OFFSET)
        rollRad = (rollRad * decay - wz * dt * 0.35f).coerceIn(-MAX_ROLL_RAD, MAX_ROLL_RAD)

        onTransform(offsetX, offsetY, rollRad)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val MAX_OFFSET = 0.036f
        private const val MAX_ROLL_RAD = 0.025f
    }
}
