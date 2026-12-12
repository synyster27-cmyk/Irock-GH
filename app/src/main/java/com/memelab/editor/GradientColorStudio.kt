package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min

/** Pixel-based gradient map, spatial gradient overlay and channel-curve finishing engine. */
object GradientColorStudio {
    enum class Mode { GRADIENT_MAP, LINEAR_OVERLAY, RADIAL_OVERLAY, CONICAL_OVERLAY }

    data class Settings(
        val stops: List<Int> = listOf(Color.BLACK, Color.WHITE),
        val mode: Mode = Mode.GRADIENT_MAP,
        val opacity: Int = 100,
        val masterCurve: Int = 0,
        val redCurve: Int = 0,
        val greenCurve: Int = 0,
        val blueCurve: Int = 0,
        val reverse: Boolean = false,
        /** Normalized canvas coordinates (0..1), editable with the preview handles. */
        val startX: Float = 0f,
        val startY: Float = 0.5f,
        val endX: Float = 1f,
        val endY: Float = 0.5f,
        val centerX: Float = 0.5f,
        val centerY: Float = 0.5f,
        val radialRadius: Float = 0.5f,
        /** Rotation of the conical sweep, in degrees. */
        val conicalAngleDegrees: Float = 0f,
        /** Optional normalized stop locations; empty means evenly spaced. */
        val stopPositions: List<Float> = emptyList()
    )

    fun parseStops(input: String): List<Int> = input.split(',', ';', ' ', '\n', '\t')
        .mapNotNull { token -> token.trim().takeIf { it.isNotEmpty() }?.let {
            try { Color.parseColor(if (it.startsWith("#")) it else "#$it") } catch (_: IllegalArgumentException) { null }
        } }.take(8).let { if (it.size >= 2) it else listOf(Color.BLACK, Color.WHITE) }

    fun apply(source: Bitmap, settings: Settings): Bitmap {
        val width = source.width
        val height = source.height
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, 0, 0, width, height)
        val stops = settings.stops.ifEmpty { listOf(Color.BLACK, Color.WHITE) }
        val opacity = settings.opacity.coerceIn(0, 100) / 100f
        val master = curveLut(settings.masterCurve)
        val red = curveLut(settings.redCurve)
        val green = curveLut(settings.greenCurve)
        val blue = curveLut(settings.blueCurve)
        val maxDimension = max(1, max(width, height))
        for (y in 0 until height) for (x in 0 until width) {
            val index = y * width + x
            val original = pixels[index]
            val a = Color.alpha(original)
            if (a == 0) continue
            var r = master[Color.red(original)]
            var g = master[Color.green(original)]
            var b = master[Color.blue(original)]
            r = red[r]; g = green[g]; b = blue[b]
            val luminance = ((r * 0.2126f + g * 0.7152f + b * 0.0722f) / 255f).coerceIn(0f, 1f)
            val position = when (settings.mode) {
                Mode.GRADIENT_MAP -> luminance
                Mode.LINEAR_OVERLAY -> {
                    val sx = settings.startX.coerceIn(0f, 1f) * (width - 1)
                    val sy = settings.startY.coerceIn(0f, 1f) * (height - 1)
                    val ex = settings.endX.coerceIn(0f, 1f) * (width - 1)
                    val ey = settings.endY.coerceIn(0f, 1f) * (height - 1)
                    val vx = ex - sx; val vy = ey - sy
                    val denominator = (vx * vx + vy * vy).coerceAtLeast(1f)
                    (((x - sx) * vx + (y - sy) * vy) / denominator).coerceIn(0f, 1f)
                }
                Mode.RADIAL_OVERLAY -> {
                    val dx = (x - settings.centerX.coerceIn(0f, 1f) * (width - 1)) / maxDimension
                    val dy = (y - settings.centerY.coerceIn(0f, 1f) * (height - 1)) / maxDimension
                    (kotlin.math.sqrt(dx * dx + dy * dy) / settings.radialRadius.coerceIn(0.02f, 1f)).coerceIn(0f, 1f)
                }
                Mode.CONICAL_OVERLAY -> {
                    val dx = x - settings.centerX.coerceIn(0f, 1f) * (width - 1)
                    val dy = y - settings.centerY.coerceIn(0f, 1f) * (height - 1)
                    val degrees = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
                    (((degrees - settings.conicalAngleDegrees + 360f) % 360f) / 360f).coerceIn(0f, 1f)
                }
            }.let { if (settings.reverse) 1f - it else it }
            val mapped = sampleStops(stops, position, settings.stopPositions)
            val blend = if (settings.mode == Mode.GRADIENT_MAP) 1f else opacity
            val effectiveBlend = if (settings.mode == Mode.GRADIENT_MAP) opacity else blend
            val outR = mix(r, Color.red(mapped), effectiveBlend)
            val outG = mix(g, Color.green(mapped), effectiveBlend)
            val outB = mix(b, Color.blue(mapped), effectiveBlend)
            pixels[index] = Color.argb(a, outR, outG, outB)
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    private fun curveLut(amount: Int): IntArray {
        val shift = amount.coerceIn(-100, 100) / 100f
        return IntArray(256) { value ->
            val normalized = value / 255f
            // Smooth S-curve strength with a small midpoint lift/drop, preserving endpoints.
            val shaped = normalized + shift * (normalized - 0.5f) * (1f - kotlin.math.abs(2f * normalized - 1f)) * 1.8f
            (shaped.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        }
    }

    private fun sampleStops(stops: List<Int>, position: Float, positions: List<Float>): Int {
        if (stops.size == 1) return stops[0]
        val locations = if (positions.size == stops.size) positions.map { it.coerceIn(0f, 1f) }.let { raw ->
            if (raw.zipWithNext().all { it.first <= it.second }) raw else stops.indices.map { it.toFloat() / (stops.size - 1) }
        } else stops.indices.map { it.toFloat() / (stops.size - 1) }
        val p = position.coerceIn(0f, 1f)
        var index = 0
        while (index < stops.size - 2 && p > locations[index + 1]) index++
        val span = (locations[index + 1] - locations[index]).coerceAtLeast(0.0001f)
        val t = ((p - locations[index]) / span).coerceIn(0f, 1f)
        val left = stops[index]; val right = stops[index + 1]
        return Color.argb(mix(Color.alpha(left), Color.alpha(right), t),
            mix(Color.red(left), Color.red(right), t), mix(Color.green(left), Color.green(right), t),
            mix(Color.blue(left), Color.blue(right), t))
    }

    private fun mix(a: Int, b: Int, t: Float): Int = (a + (b - a) * t).toInt().coerceIn(0, 255)
}
