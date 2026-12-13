package com.memelab.editor

/** Shared, stateless angle normalization used by viewport and layer-transform gestures. */
internal object CanvasAngleMath {
    /** Keeps the existing inclusive range convention: [-180, 180]. */
    fun normalizeDegrees(value: Float): Float {
        var angle = value % 360f
        if (angle > 180f) angle -= 360f
        if (angle < -180f) angle += 360f
        return angle
    }
}
