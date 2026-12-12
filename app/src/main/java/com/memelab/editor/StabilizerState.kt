package com.memelab.editor

/** UI-facing settings for stroke stabilization and automatic stroke tapering. */
class StabilizerState {
    /** "Constant" stabilization, 0..100 like ibis Paint (0 = OFF). */
    var level: Int = 50
        set(value) { field = value.coerceIn(0, 100) }
    var method: String = "realtime"
        set(value) { field = value.lowercase().takeIf { it == "realtime" || it == "after" } ?: "realtime" }
    var fastStrokes: Int = 25
        set(value) { field = value.coerceIn(0, 100) }
    var stabilizerForCurrentBrush: Boolean = false
    var useLegacyStabilization: Boolean = false
    var fadeForCurrentBrush: Boolean = false
    /** "smooth" = eased (S-curve) taper, ibis' first icon; "linear" = straight-line taper, ibis' second icon. */
    var fadeShape: String = "smooth"
        set(value) { field = when (value.lowercase()) { "linear", "flat" -> "linear"; else -> "smooth" } }
    var forceFade: Boolean = false
    var startLength: Int = 40
        set(value) { field = value.coerceIn(0, 100) }
    var endLength: Int = 40
        set(value) { field = value.coerceIn(0, 100) }
    var isPopoverOpen: Boolean = false
        internal set

    /** Apply settings supported by the current canvas brush pipeline. */
    fun syncToCanvas(canvas: MemeCanvasView) {
        // The current live brush engine accepts a 0..100 smoothing amount.
        canvas.stabilizer = level
        canvas.stabilizerMethod = method
        canvas.brushPrediction = fastStrokes
        // MemeCanvasView: 0 = linear ramp, 1 = smoothstep (eased) ramp.
        canvas.brushFadeShape = if (fadeShape == "smooth") 1 else 0
        // Fade lengths reuse the canvas's existing stroke taper renderer.
        canvas.brushStartFadePct = if (forceFade) startLength else 0
        canvas.brushEndFadePct = if (forceFade) endLength else 0
    }
}
