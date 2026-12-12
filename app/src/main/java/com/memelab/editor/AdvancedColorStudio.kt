package com.memelab.editor

import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.content.Context
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Color-space, harmony and palette helpers shared by AVA's advanced color picker. */
object AdvancedColorStudio {
    enum class Harmony { COMPLEMENTARY, SPLIT_COMPLEMENTARY, ANALOGOUS, TRIADIC, TETRADIC, MONOCHROMATIC }

    data class Hsv(val hue: Float, val saturation: Float, val value: Float)
    data class Hsl(val hue: Float, val saturation: Float, val lightness: Float)
    data class Palette(val name: String, val colors: List<Int>)

    fun hsv(color: Int): Hsv = FloatArray(3).also { Color.colorToHSV(color, it) }.let {
        Hsv(it[0], it[1], it[2])
    }

    fun fromHsv(hue: Float, saturation: Float, value: Float, alpha: Int = 255): Int =
        Color.HSVToColor(alpha.coerceIn(0, 255), floatArrayOf(((hue % 360f) + 360f) % 360f, saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f)))

    fun hsl(color: Int): Hsl {
        val r = Color.red(color) / 255f; val g = Color.green(color) / 255f; val b = Color.blue(color) / 255f
        val high = max(r, max(g, b)); val low = min(r, min(g, b)); val delta = high - low
        val l = (high + low) / 2f
        val s = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-6f)
        val h = when {
            delta == 0f -> 0f
            high == r -> 60f * (((g - b) / delta) % 6f)
            high == g -> 60f * ((b - r) / delta + 2f)
            else -> 60f * ((r - g) / delta + 4f)
        }
        return Hsl((h + 360f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    fun fromHsl(hue: Float, saturation: Float, lightness: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f); val l = lightness.coerceIn(0f, 1f)
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f)); val m = l - c / 2f
        val (r, g, b) = when (h.toInt() / 60) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        return Color.rgb(((r + m) * 255f).toInt().coerceIn(0,255), ((g + m) * 255f).toInt().coerceIn(0,255), ((b + m) * 255f).toInt().coerceIn(0,255))
    }

    fun harmony(base: Int, type: Harmony): List<Int> {
        val c = hsv(base); val h = c.hue
        val hues = when (type) {
            Harmony.COMPLEMENTARY -> listOf(h, h + 180f)
            Harmony.SPLIT_COMPLEMENTARY -> listOf(h, h + 150f, h + 210f)
            Harmony.ANALOGOUS -> listOf(h - 30f, h - 15f, h, h + 15f, h + 30f)
            Harmony.TRIADIC -> listOf(h, h + 120f, h + 240f)
            Harmony.TETRADIC -> listOf(h, h + 90f, h + 180f, h + 270f)
            Harmony.MONOCHROMATIC -> listOf(h, h, h, h, h)
        }
        return hues.mapIndexed { index, hue ->
            if (type == Harmony.MONOCHROMATIC) fromHsv(h, (c.saturation * (0.45f + index * 0.12f)).coerceIn(0f,1f), (0.22f + index * 0.17f).coerceIn(0f,1f))
            else fromHsv(hue, c.saturation, c.value)
        }.distinct()
    }

    fun shades(base: Int, count: Int = 7): List<Int> {
        val c = hsl(base); val n = count.coerceIn(2, 12)
        return (0 until n).map { i -> fromHsl(c.hue, c.saturation, 0.08f + 0.84f * i / (n - 1f)) }
    }

    fun parseHex(input: String): Int? = try {
        val value = input.trim().removePrefix("#")
        when (value.length) {
            3 -> Color.parseColor("#" + value.map { "$it$it" }.joinToString(""))
            6 -> Color.parseColor("#$value")
            8 -> Color.parseColor("#$value")
            else -> null
        }
    } catch (_: IllegalArgumentException) { null }

    fun hex(color: Int, includeAlpha: Boolean = false): String =
        if (includeAlpha) String.format("#%08X", color) else String.format("#%06X", 0xFFFFFF and color)

    fun contrastText(color: Int): Int {
        val luminance = (0.2126 * linear(Color.red(color)) + 0.7152 * linear(Color.green(color)) + 0.0722 * linear(Color.blue(color)))
        return if (luminance > 0.42) Color.BLACK else Color.WHITE
    }
    private fun linear(v: Int): Double { val x = v / 255.0; return if (x <= 0.04045) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4) }
}
