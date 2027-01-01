package com.lipsync.cam60.camera

import com.lipsync.cam60.model.FpsMetrics
import java.util.ArrayDeque

/**
 * Measures honest camera frame rate directly from CaptureResult.SENSOR_TIMESTAMP.
 * Never reports requested FPS as live FPS.
 */
class FpsMeter(private val windowSize: Int = 45) {
    private val deltasNs = ArrayDeque<Long>(windowSize + 1)
    private var lastTimestampNs: Long = 0L
    private var minFps: Float = Float.MAX_VALUE
    private var maxFps: Float = 0f
    private var sumFps: Double = 0.0
    private var totalSamples: Int = 0
    private var reportedAeRange: String = "—"

    @Synchronized
    fun reset() {
        deltasNs.clear()
        lastTimestampNs = 0L
        minFps = Float.MAX_VALUE
        maxFps = 0f
        sumFps = 0.0
        totalSamples = 0
        reportedAeRange = "—"
    }

    @Synchronized
    fun onFrame(sensorTimestampNs: Long, aeRangeText: String? = null): FpsMetrics {
        if (aeRangeText != null) reportedAeRange = aeRangeText
        if (lastTimestampNs > 0L && sensorTimestampNs > lastTimestampNs) {
            val dt = sensorTimestampNs - lastTimestampNs
            // Ignore outlier pauses > 1s (e.g. session transition)
            if (dt in 2_000_000L..1_000_000_000L) {
                deltasNs.addLast(dt)
                while (deltasNs.size > windowSize) {
                    deltasNs.removeFirst()
                }
                val avgDtNs = deltasNs.average()
                val live = if (avgDtNs > 0.0) (1_000_000_000.0 / avgDtNs).toFloat() else 0f

                // Track min/avg/max after a brief warm-up of 8 frames
                if (deltasNs.size >= 8) {
                    val inst = (1_000_000_000.0 / dt).toFloat().coerceIn(0f, 240f)
                    if (inst < minFps) minFps = inst
                    if (inst > maxFps) maxFps = inst
                    sumFps += inst
                    totalSamples++
                }

                return FpsMetrics(
                    liveFps = live,
                    minFps = if (minFps == Float.MAX_VALUE) 0f else minFps,
                    avgFps = if (totalSamples > 0) (sumFps / totalSamples).toFloat() else live,
                    maxFps = maxFps,
                    sampleCount = totalSamples,
                    reportedAeRange = reportedAeRange
                )
            }
        }
        lastTimestampNs = sensorTimestampNs
        return snapshot()
    }

    @Synchronized
    fun onFrameAndUpdate(sensorTimestampNs: Long, aeRangeText: String? = null): FpsMetrics {
        if (aeRangeText != null) reportedAeRange = aeRangeText
        val prev = lastTimestampNs
        lastTimestampNs = sensorTimestampNs
        if (prev > 0L && sensorTimestampNs > prev) {
            val dt = sensorTimestampNs - prev
            if (dt in 2_000_000L..1_000_000_000L) {
                deltasNs.addLast(dt)
                while (deltasNs.size > windowSize) {
                    deltasNs.removeFirst()
                }
                val avgDtNs = deltasNs.average()
                val live = if (avgDtNs > 0.0) (1_000_000_000.0 / avgDtNs).toFloat() else 0f
                if (deltasNs.size >= 8) {
                    val inst = (1_000_000_000.0 / dt).toFloat().coerceIn(0f, 240f)
                    if (inst < minFps) minFps = inst
                    if (inst > maxFps) maxFps = inst
                    sumFps += inst
                    totalSamples++
                }
                return FpsMetrics(
                    liveFps = live,
                    minFps = if (minFps == Float.MAX_VALUE) 0f else minFps,
                    avgFps = if (totalSamples > 0) (sumFps / totalSamples).toFloat() else live,
                    maxFps = maxFps,
                    sampleCount = totalSamples,
                    reportedAeRange = reportedAeRange
                )
            }
        }
        return snapshot()
    }

    @Synchronized
    fun snapshot(): FpsMetrics {
        val live = if (deltasNs.isNotEmpty()) {
            val avgDt = deltasNs.average()
            if (avgDt > 0.0) (1_000_000_000.0 / avgDt).toFloat() else 0f
        } else 0f
        return FpsMetrics(
            liveFps = live,
            minFps = if (minFps == Float.MAX_VALUE) 0f else minFps,
            avgFps = if (totalSamples > 0) (sumFps / totalSamples).toFloat() else live,
            maxFps = maxFps,
            sampleCount = totalSamples,
            reportedAeRange = reportedAeRange
        )
    }
}
