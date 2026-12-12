package com.memelab.editor.tools

import kotlin.math.hypot
import kotlin.math.pow

/**
 * ibis Paint style "string" stabilizer (a.k.a. lazy brush).
 *
 * The pen is attached to the finger by an imaginary string of fixed length. The pen only moves when the finger pulls the
 * string tight, and it always moves straight toward the finger. Shaky finger movement smaller than the string never reaches
 * the pen, and turns become smooth, rounded curves instead of zigzags. Because it is purely geometric it feels the same on
 * every phone, whatever the touch sampling rate is.
 *
 * Level 0..100 maps to a string length measured in screen dp, so the feel does not change with zoom.
 */
class BrushStabilizationEngine {
    data class Result(val x: Float, val y: Float)
    private var penX = 0f
    private var penY = 0f
    private var initialized = false

    fun reset(x: Float, y: Float) {
        penX = x; penY = y; initialized = true
    }

    /** String length in screen dp for a 0..100 smoothing amount. Gentle at low levels, long at the top. */
    fun stringLengthDp(smoothing: Int, prediction: Int = 0): Float {
        val amount = smoothing.coerceIn(0, 100) / 100f
        val base = amount.pow(1.5f) * MAX_STRING_DP
        // "Fast strokes" shortens the string a little so quick, deliberate strokes keep up with the finger.
        return base * (1f - 0.5f * prediction.coerceIn(0, 100) / 100f)
    }

    /**
     * @param docPerScreenPx document units per screen pixel (1 / zoom) so the string has a constant on-screen length.
     * @param density screen density (px per dp).
     */
    @Suppress("UNUSED_PARAMETER")
    fun update(
        x: Float, y: Float, dtMs: Float, smoothing: Int, prediction: Int, brushSize: Float,
        docPerScreenPx: Float = 1f, density: Float = 2.75f
    ): Result {
        if (!initialized) reset(x, y)
        if (smoothing <= 0) { penX = x; penY = y; return Result(x, y) }
        val length = stringLengthDp(smoothing, prediction) * density * docPerScreenPx
        val dx = x - penX; val dy = y - penY
        val distance = hypot(dx, dy)
        if (distance > length && distance > 0.0001f) {
            val pull = (distance - length) / distance
            penX += dx * pull; penY += dy * pull
        }
        return Result(penX, penY)
    }

    /**
     * Called when the finger lifts: the pen is still up to one string-length behind the finger. Returns a few eased points
     * that carry the stroke the rest of the way to the lift position so the line ends where the finger did.
     */
    fun flushTo(x: Float, y: Float, steps: Int = 6): List<Result> {
        if (!initialized) return emptyList()
        val startX = penX; val startY = penY
        if (hypot(x - startX, y - startY) < 0.5f) return emptyList()
        val out = ArrayList<Result>(steps)
        for (i in 1..steps) {
            val t = i / steps.toFloat()
            val eased = t * (2f - t) // ease-out: fast catch-up, soft landing
            out.add(Result(startX + (x - startX) * eased, startY + (y - startY) * eased))
        }
        penX = x; penY = y
        return out
    }

    private companion object { const val MAX_STRING_DP = 64f }
}
