package com.memelab.editor.tools

/**
 * Time-aware low-pass filter for finger movement speed.
 *
 * Android may deliver touch samples in uneven batches. Filtering by elapsed sample time
 * rather than a fixed per-event coefficient keeps the response similar across devices
 * and event rates. This only conditions the input signal; each brush engine retains its
 * own material-specific interpretation of the resulting 0..1 speed value.
 */
internal class FingerSpeedFilter(
    private val timeConstantMs: Float = 32f
) {
    var value: Float = 0f
        private set

    fun update(rawSpeed: Float, deltaTimeMs: Float): Float {
        val target = rawSpeed.coerceIn(0f, 1f)
        val dt = deltaTimeMs.coerceAtLeast(1f)
        val tau = timeConstantMs.coerceAtLeast(1f)
        val alpha = (dt / (tau + dt)).coerceIn(0f, 1f)
        value += (target - value) * alpha
        value = value.coerceIn(0f, 1f)
        return value
    }

    fun reset() {
        value = 0f
    }
}
