package com.lipsync.cam60.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.atan2

/**
 * Lightweight accelerometer-based horizontal level gauge.
 */
class LevelSensor(
    context: Context,
    private val onAngleChanged: (Float) -> Unit
) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private var smoothedAngle = 0f
    private var active = false

    fun start() {
        if (active || accelerometer == null) return
        active = true
        sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        if (!active) return
        active = false
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.values.size < 2) return
        val x = event.values[0]
        val y = event.values[1]
        val rawDeg = Math.toDegrees(atan2(x.toDouble(), y.toDouble())).toFloat()
        val clamped = rawDeg.coerceIn(-45f, 45f)
        smoothedAngle = smoothedAngle * 0.82f + clamped * 0.18f
        onAngleChanged(smoothedAngle)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
