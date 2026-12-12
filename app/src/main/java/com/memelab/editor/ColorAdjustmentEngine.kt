package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.pow

/** Stage 22 color adjustment parameters. Values are intentionally immutable so previews are repeatable. */
data class ColorAdjustmentValues(
    val brightness: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
    val hue: Int = 0,
    val exposure: Int = 0,
    val temperature: Int = 0,
    val tint: Int = 0,
    val vibrance: Int = 0,
    val blackPoint: Int = 0,
    val whitePoint: Int = 0,
    val shadows: Int = 0,
    val midtones: Int = 0,
    val highlights: Int = 0,
    val redBalance: Int = 0,
    val greenBalance: Int = 0,
    val blueBalance: Int = 0
)

/** CPU bitmap adjustment engine. Alpha is preserved exactly; source bitmaps are never modified. */
object BitmapColorAdjustments {
    fun apply(source: Bitmap, values: ColorAdjustmentValues): Bitmap {
        val width = source.width
        val height = source.height
        val input = IntArray(width * height)
        source.getPixels(input, 0, width, 0, 0, width, height)
        val output = IntArray(input.size)
        val black = (values.blackPoint.coerceIn(0, 95) / 100f)
        val white = (1f - values.whitePoint.coerceIn(0, 95) / 100f).coerceAtLeast(black + 0.02f)
        val contrast = (1f + values.contrast.coerceIn(-100, 100) / 100f).coerceAtLeast(0.02f)
        val exposure = 2.0.pow(values.exposure.coerceIn(-100, 100) / 50.0).toFloat()
        val brightness = values.brightness.coerceIn(-100, 100) / 100f
        val sat = 1f + values.saturation.coerceIn(-100, 100) / 100f
        val vibrance = values.vibrance.coerceIn(-100, 100) / 100f
        val hueShift = values.hue.coerceIn(-180, 180).toFloat()
        val temp = values.temperature.coerceIn(-100, 100) / 100f
        val tint = values.tint.coerceIn(-100, 100) / 100f
        val red = values.redBalance.coerceIn(-100, 100) / 100f
        val green = values.greenBalance.coerceIn(-100, 100) / 100f
        val blue = values.blueBalance.coerceIn(-100, 100) / 100f
        val shadow = values.shadows.coerceIn(-100, 100) / 100f
        val mid = values.midtones.coerceIn(-100, 100) / 100f
        val highlight = values.highlights.coerceIn(-100, 100) / 100f

        for (i in input.indices) {
            val pixel = input[i]
            val alpha = Color.alpha(pixel)
            if (alpha == 0) { output[i] = pixel; continue }
            var r = Color.red(pixel) / 255f
            var g = Color.green(pixel) / 255f
            var b = Color.blue(pixel) / 255f

            // Input levels, exposure, brightness and contrast.
            fun level(v: Float): Float = ((v - black) / (white - black)).coerceIn(0f, 1f)
            r = level(r); g = level(g); b = level(b)
            r = ((r - 0.5f) * contrast + 0.5f + brightness) * exposure
            g = ((g - 0.5f) * contrast + 0.5f + brightness) * exposure
            b = ((b - 0.5f) * contrast + 0.5f + brightness) * exposure

            // Smooth tonal-range controls, applied independently of global brightness.
            fun tonal(v: Float): Float {
                val s = (1f - v).coerceIn(0f, 1f)
                val h = v.coerceIn(0f, 1f)
                val m = (1f - kotlin.math.abs(v - 0.5f) * 2f).coerceIn(0f, 1f)
                return (v + shadow * s * 0.35f + mid * m * 0.25f + highlight * h * 0.35f).coerceIn(0f, 1f)
            }
            r = tonal(r); g = tonal(g); b = tonal(b)

            // Temperature/tint and three-channel color balance.
            r += temp * 0.12f + tint * 0.025f + red * 0.12f
            g += tint * 0.10f + green * 0.12f
            b -= temp * 0.12f + tint * 0.025f - blue * 0.12f
            r = r.coerceIn(0f, 1f); g = g.coerceIn(0f, 1f); b = b.coerceIn(0f, 1f)

            val hsv = FloatArray(3)
            Color.RGBToHSV((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt(), hsv)
            hsv[0] = (hsv[0] + hueShift + 360f) % 360f
            val currentSat = hsv[1]
            val vibranceFactor = 1f + vibrance * (1f - currentSat)
            hsv[1] = (currentSat * sat * vibranceFactor).coerceIn(0f, 1f)
            val rgb = Color.HSVToColor(alpha, hsv)
            output[i] = rgb
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.setPixels(output, 0, width, 0, 0, width, height)
        }
    }
}
