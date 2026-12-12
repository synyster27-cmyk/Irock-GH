package com.memelab.editor.tools

/**
 * Stage 16B: material-specific response curves for finger-speed dynamics.
 * Input/output are normalized [0,1]. Stylus pressure is deliberately not routed here.
 * Curves are stateless and allocation-free so they are safe in per-sample raster loops.
 */
object BrushResponseCurves {
    enum class Material { GRAPHITE, PIGMENT, INK, MARKER, AIRBRUSH, PAINT, WATERCOLOR }

    fun speed(material: Material, raw: Float): Float {
        val x = raw.coerceIn(0f, 1f)
        // Smoothstep variants preserve both endpoints while changing where response builds.
        val shaped = when (material) {
            Material.GRAPHITE -> x * x * (3f - 2f * x)              // restrained at low speed
            Material.PIGMENT -> x * (0.72f + 0.28f * x)             // near-linear deposition
            Material.INK -> x * x * (0.78f + 0.22f * x)             // deliberate pressure-like taper
            Material.MARKER -> x * (0.55f + 0.45f * x)              // early felt response
            Material.AIRBRUSH -> x * x                              // gradual spray modulation
            Material.PAINT -> x * (0.65f + 0.35f * x)               // broad, stable paint response
            Material.WATERCOLOR -> x * x * (2f - x)                 // softer low-speed pigment response
        }
        return shaped.coerceIn(0f, 1f)
    }

    /** Material-specific grain visibility as finger speed changes (1 = unchanged). */
    fun textureStrength(material: Material, normalizedSpeed: Float): Float {
        val s = speed(material, normalizedSpeed)
        val response = when (material) {
            Material.GRAPHITE -> 0.30f  // faster strokes expose more paper tooth
            Material.PIGMENT -> 0.22f
            Material.INK -> -0.08f      // keep ink texture restrained at high speed
            Material.MARKER -> -0.04f
            Material.AIRBRUSH -> -0.12f // avoid harsh grain in soft spray
            Material.PAINT -> 0.16f
            Material.WATERCOLOR -> 0.26f // faster passes leave more paper showing
        }
        return (1f + response * s).coerceIn(0.80f, 1.35f)
    }

    /** Material-specific width multiplier: fast finger movement narrows each medium differently. */
    fun thickness(material: Material, normalizedSpeed: Float): Float {
        val s = speed(material, normalizedSpeed)
        val reduction = when (material) {
            Material.GRAPHITE -> 0.34f
            Material.PIGMENT -> 0.22f
            Material.INK -> 0.38f
            Material.MARKER -> 0.12f
            Material.AIRBRUSH -> 0.10f
            Material.PAINT -> 0.18f
            Material.WATERCOLOR -> 0.09f
        }
        return (1f - reduction * s).coerceIn(0.58f, 1f)
    }

    /** Material-specific deposition/opacity multiplier, separate from width response. */
    fun opacity(material: Material, normalizedSpeed: Float): Float =
        opacityFromShapedSpeed(material, speed(material, normalizedSpeed))

    /** Use when a renderer has already stored the shaped speed value in its stamp. */
    fun opacityFromShapedSpeed(material: Material, shapedSpeed: Float): Float {
        val s = shapedSpeed.coerceIn(0f, 1f)
        val reduction = when (material) {
            Material.GRAPHITE -> 0.30f
            Material.PIGMENT -> 0.24f
            Material.INK -> 0.10f
            Material.MARKER -> 0.07f
            Material.AIRBRUSH -> 0.42f
            Material.PAINT -> 0.14f
            Material.WATERCOLOR -> 0.36f
        }
        return (1f - reduction * s).coerceIn(0.50f, 1f)
    }
}
