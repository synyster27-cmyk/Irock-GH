package com.memelab.editor.tools

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Spray-paint airbrush.
 *
 * A real spray can makes a soft cloud: dense in the middle, thinning out smoothly, with loose droplets that land
 * beyond the nominal edge, and the paint builds up where the nozzle passes slowly or repeatedly. This engine layers
 * two things along the stroke:
 *  1. a soft radial "mist" (gradient) that overlaps itself so paint builds up and spreads past the brush size, and
 *  2. fine droplets scattered with a Gaussian (Rayleigh) radius, so there is a dense core and a speckled halo.
 * Everything is deterministic (hash based), so the live preview and the committed stroke look identical.
 * No bitmaps are allocated and no particle list is retained.
 */
object AirbrushEngine {
    /** The cloud reaches this many times the nominal brush radius (the faint outer fringe). */
    private const val REACH = 1.35f
    private val MIST_STOPS = floatArrayOf(0f, 0.35f, 0.7f, 1f)

    private fun hash(a: Int, b: Int, c: Int): Float {
        var n = a * 374761393 + b * 668265263 + c * 1442695041.toInt()
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0x00ffffff) / 16777215f
    }

    fun draw(
        canvas: Canvas,
        points: List<PointF>,
        pressures: List<Float>,
        speeds: List<Float>,
        size: Float,
        color: Int,
        alpha: Int,
        fingerDynamics: Boolean,
        pressureSensitivity: Int = 35
    ) {
        if (points.isEmpty() || size < 1f || alpha <= 0) return
        val red = Color.red(color); val green = Color.green(color); val blue = Color.blue(color)
        fun tint(a: Int) = Color.argb(a, red, green, blue)

        // Unit-radius gradient; each stamp scales the canvas so the cloud size follows pressure/speed.
        val mistPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(0f, 0f, 1f, intArrayOf(tint(255), tint(140), tint(45), tint(0)), MIST_STOPS, Shader.TileMode.CLAMP)
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }

        val sensitivity = pressureSensitivity.coerceIn(0, 100) / 100f
        val spacing = max(2f, size * 0.16f)
        // Droplets per stamp: bounded so big brushes and tiny brushes both stay cheap.
        val dropletCount = (size * 0.55f).toInt().coerceIn(10, 90)
        var stampId = 0

        fun spray(x: Float, y: Float, pressureRaw: Float, speedRaw: Float) {
            val pressure = pressureRaw.coerceIn(0.2f, 1f)
            val speed = if (fingerDynamics) BrushResponseCurves.speed(BrushResponseCurves.Material.AIRBRUSH, speedRaw) else speedRaw.coerceIn(0f, 1f)
            // Slow finger movement = more paint and a slightly wider cloud, like lingering with a spray can.
            val dynamics = if (fingerDynamics) 0.80f + (1f - speed) * 0.30f
                else 1f - sensitivity * (1f - pressure) * 0.30f
            val widthResponse = if (fingerDynamics) BrushResponseCurves.thickness(BrushResponseCurves.Material.AIRBRUSH, speedRaw) else 1f
            val opacityResponse = if (fingerDynamics) BrushResponseCurves.opacity(BrushResponseCurves.Material.AIRBRUSH, speedRaw) else 1f
            val radius = max(1f, size * 0.5f * dynamics * widthResponse)
            val strength = dynamics * opacityResponse

            // 1) Soft mist. Overlapping stamps build up toward the centre of the stroke and fade smoothly outward.
            mistPaint.alpha = (alpha * 0.24f * strength).toInt().coerceIn(1, 255)
            val cloud = radius * REACH
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(cloud, cloud)
            canvas.drawCircle(0f, 0f, 1f, mistPaint)
            canvas.restore()

            // 2) Droplets: Gaussian radius = dense core, thin speckled halo that can land past the brush edge.
            val sigma = radius * 0.42f
            val limit = cloud * 1.1f
            for (i in 0 until dropletCount) {
                val u = max(hash(stampId, i, 17), 1e-4f)
                val radial = sigma * sqrt(-2f * ln(u))
                if (radial > limit) continue
                val angle = hash(stampId, i, 43) * 6.2831853f
                val px = x + kotlin.math.cos(angle) * radial
                val py = y + kotlin.math.sin(angle) * radial
                val falloff = 1f - (radial / limit).coerceIn(0f, 1f)
                val grain = 0.30f + hash(i, stampId, 29) * 0.50f
                dotPaint.alpha = (alpha * grain * (0.35f + 0.65f * falloff) * strength).toInt().coerceIn(1, 255)
                val dot = max(0.55f, size * (0.004f + hash(i, stampId, 71) * 0.010f))
                canvas.drawCircle(px, py, dot, dotPaint)
            }
            stampId++
        }

        if (points.size == 1) {
            // A tap is a short burst from the can: a few passes build a dense puff.
            val p = pressures.getOrElse(0) { 1f }; val s = speeds.getOrElse(0) { 0f }
            repeat(3) { spray(points[0].x, points[0].y, p, s) }
            return
        }
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val length = hypot(dx, dy)
            if (length < 0.001f) continue
            val steps = max(1, ceil(length / spacing).toInt())
            for (step in 0..steps) {
                if (i > 1 && step == 0) continue
                val t = step.toFloat() / steps
                spray(
                    a.x + dx * t, a.y + dy * t,
                    pressures.getOrElse(i - 1) { 1f } * (1f - t) + pressures.getOrElse(i) { 1f } * t,
                    speeds.getOrElse(i - 1) { 0f } * (1f - t) + speeds.getOrElse(i) { 0f } * t
                )
            }
        }
    }
}
