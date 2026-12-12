package com.memelab.editor.tools

import kotlin.math.hypot

/** A sampled brush point. Pressure is also used as a normalized width/opacity multiplier. */
data class StabilizerStrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 1f,
    val timeMs: Long = 0L
)

data class StabilizerStrokeConfig(
    val level: Int = 5,                 // 0..10
    val method: String = "realtime",   // realtime | after
    val forceFade: Boolean = false,
    val startLength: Int = 0,           // percentage of total stroke length
    val endLength: Int = 0,             // percentage of total stroke length
    val prediction: Int = 0,            // 0..100
    val brushSize: Float = 16f,
    /** After mode: smoothing length in document units (arc-length Gaussian). 0 = use the legacy moving average. */
    val smoothingLength: Float = 0f
)

/**
 * Processing hooks for the brush engine.
 * Realtime mode filters each arriving point. After mode should store raw points and call
 * finalizeStrokeSmoothing() from the brush engine's pointer-up/commit path.
 */
class StabilizerStrokeProcessor {
    private val realtimeFilter = BrushStabilizationEngine()

    fun reset(firstPoint: StabilizerStrokePoint) {
        realtimeFilter.reset(firstPoint.x, firstPoint.y)
    }

    /** Smooth one incoming point when Method=Realtime; otherwise return the raw point. */
    fun processRealtimePoint(
        point: StabilizerStrokePoint,
        elapsedMs: Float,
        config: StabilizerStrokeConfig
    ): StabilizerStrokePoint {
        if (config.method.lowercase() != "realtime" || config.level <= 0) return point
        val filtered = realtimeFilter.update(
            point.x, point.y, elapsedMs.coerceAtLeast(1f),
            config.level.coerceIn(0, 10) * 10,
            config.prediction.coerceIn(0, 100),
            config.brushSize.coerceAtLeast(2f)
        )
        return point.copy(x = filtered.x, y = filtered.y)
    }

    /** Apply a light, distance-aware moving average after a stroke has finished. */
    fun finalizeStrokeSmoothing(
        points: List<StabilizerStrokePoint>,
        config: StabilizerStrokeConfig
    ): List<StabilizerStrokePoint> {
        if (points.size < 3 || config.level <= 0) return points.toList()
        if (config.smoothingLength > 0f) return gaussianSmooth(points, config.smoothingLength)
        val strength = config.level.coerceIn(0, 10) / 10f
        val radius = (1 + (strength * 3f).toInt()).coerceAtMost(4)
        return points.indices.map { index ->
            if (index == 0 || index == points.lastIndex) return@map points[index]
            var sumX = 0f; var sumY = 0f; var total = 0f
            val from = (index - radius).coerceAtLeast(0)
            val to = (index + radius).coerceAtMost(points.lastIndex)
            for (i in from..to) {
                // Give nearby samples more weight while preserving endpoints exactly.
                val weight = (radius + 1 - kotlin.math.abs(i - index)).toFloat()
                sumX += points[i].x * weight; sumY += points[i].y * weight; total += weight
            }
            val averageX = sumX / total; val averageY = sumY / total
            points[index].copy(
                x = points[index].x + (averageX - points[index].x) * strength * .85f,
                y = points[index].y + (averageY - points[index].y) * strength * .85f
            )
        }
    }

    /**
     * Arc-length weighted Gaussian: every point is averaged with neighbours that lie within a few [sigma] of path
     * distance, so zigzags shorter than that disappear and the stroke becomes one smooth curve. Point count, pressures
     * and endpoints are unchanged.
     */
    private fun gaussianSmooth(points: List<StabilizerStrokePoint>, sigma: Float): List<StabilizerStrokePoint> {
        val n = points.size
        val s = FloatArray(n)
        for (i in 1 until n) s[i] = s[i - 1] + hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        val reach = sigma * 2.5f
        val denom = 2f * sigma * sigma
        return List(n) { i ->
            if (i == 0 || i == n - 1) return@List points[i]
            var sx = 0f; var sy = 0f; var total = 0f
            var j = i
            while (j >= 0 && s[i] - s[j] <= reach) { val d = s[i] - s[j]; val w = kotlin.math.exp(-(d * d) / denom); sx += points[j].x * w; sy += points[j].y * w; total += w; j-- }
            j = i + 1
            while (j < n && s[j] - s[i] <= reach) { val d = s[j] - s[i]; val w = kotlin.math.exp(-(d * d) / denom); sx += points[j].x * w; sy += points[j].y * w; total += w; j++ }
            points[i].copy(x = sx / total, y = sy / total)
        }
    }

    /** Apply start/end taper by reducing the normalized pressure multiplier along path distance. */
    fun applyStrokeFade(
        points: List<StabilizerStrokePoint>,
        config: StabilizerStrokeConfig
    ): List<StabilizerStrokePoint> {
        if (!config.forceFade || points.size < 2) return points.toList()
        val lengths = FloatArray(points.size)
        for (i in 1 until points.size) {
            lengths[i] = lengths[i - 1] + hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        val total = lengths.last().coerceAtLeast(.001f)
        val startDistance = total * config.startLength.coerceIn(0, 100) / 100f
        val endDistance = total * config.endLength.coerceIn(0, 100) / 100f
        return points.mapIndexed { index, point ->
            val startFactor = if (startDistance > 0f) (lengths[index] / startDistance).coerceIn(0f, 1f) else 1f
            val remaining = total - lengths[index]
            val endFactor = if (endDistance > 0f) (remaining / endDistance).coerceIn(0f, 1f) else 1f
            point.copy(pressure = point.pressure * minOf(startFactor, endFactor))
        }
    }
}
