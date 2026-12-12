package com.memelab.editor

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.pow

/** Converts raw Android stylus axes into stable, configurable brush dynamics. */
object StylusInputEngine {
    data class Sample(val pressure: Float, val tilt: Float, val azimuthRadians: Float, val rotationRadians: Float)

    fun calibratePressure(raw: Float, minimum: Float, maximum: Float, curve: Float): Float {
        val low = minimum.coerceIn(0f, .95f)
        val high = maximum.coerceIn(low + .01f, 1f)
        val normalized = ((raw.coerceIn(0f, 1f) - low) / (high - low)).coerceIn(0f, 1f)
        return normalized.toDouble().let { it.pow(curve.coerceIn(.35f, 2.5f).toDouble()).toFloat() }
    }

    fun sample(rawPressure: Float, rawTilt: Float, rawOrientation: Float,
               minPressure: Float, maxPressure: Float, pressureCurve: Float): Sample {
        val tilt = (rawTilt / (PI.toFloat() / 2f)).coerceIn(0f, 1f)
        val orientation = normalizeAngle(rawOrientation)
        return Sample(calibratePressure(rawPressure, minPressure, maxPressure, pressureCurve), tilt, orientation, orientation)
    }

    fun normalizeAngle(angle: Float): Float {
        val full = (2f * PI.toFloat())
        return ((angle % full) + full) % full
    }

    /** A tilt of zero stays circular; increasing tilt narrows the nib along its minor axis. */
    fun tiltAspect(tilt: Float, response: Int): Float {
        val amount = (tilt.coerceIn(0f, 1f) * response.coerceIn(0, 100) / 100f)
        return (1f - amount * .82f).coerceIn(.18f, 1f)
    }
}
