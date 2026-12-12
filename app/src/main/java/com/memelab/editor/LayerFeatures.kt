package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.Paint
import android.os.Build
import android.graphics.ColorMatrixColorFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode

/**
 * Layer compositing modes. The eight advanced modes use android.graphics.BlendMode
 * (API 29+); older Android versions intentionally render them as Normal.
 */
enum class LayerBlendMode(
    val porterDuff: PorterDuff.Mode?,
    private val platformBlendName: String? = null
) {
    NORMAL(null),
    MULTIPLY(PorterDuff.Mode.MULTIPLY),
    SCREEN(PorterDuff.Mode.SCREEN),
    ADD(PorterDuff.Mode.ADD),
    DARKEN(PorterDuff.Mode.DARKEN),
    LIGHTEN(PorterDuff.Mode.LIGHTEN),
    OVERLAY(PorterDuff.Mode.OVERLAY),

    COLOR_DODGE(null, "COLOR_DODGE"),
    COLOR_BURN(null, "COLOR_BURN"),
    SOFT_LIGHT(null, "SOFT_LIGHT"),
    HARD_LIGHT(null, "HARD_LIGHT"),
    DIFFERENCE(null, "DIFFERENCE"),
    HUE(null, "HUE"),
    COLOR(null, "COLOR"),
    LUMINOSITY(null, "LUMINOSITY");

    val requiresAndroid10: Boolean get() = platformBlendName != null

    fun isAvailableOnDevice(): Boolean =
        !requiresAndroid10 || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** Apply without linking API-29 functionality on Android 6–9. */
    fun applyTo(paint: Paint) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (requiresAndroid10) Api29Blend.apply(paint, platformBlendName)
            else {
                Api29Blend.clear(paint)
                paint.xfermode = porterDuff?.let(::PorterDuffXfermode)
            }
        } else {
            paint.xfermode = if (requiresAndroid10) null else porterDuff?.let(::PorterDuffXfermode)
        }
    }

    companion object {
        fun clearFrom(paint: Paint) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Api29Blend.clear(paint)
            paint.xfermode = null
        }
        fun availableModes(): List<LayerBlendMode> = values().filter { it.isAvailableOnDevice() }
    }
}

enum class LayerFx { NONE, GRAYSCALE, SEPIA, INVERT, BRIGHTEN, HIGH_CONTRAST }

internal fun layerFxFilter(fx: LayerFx): ColorMatrixColorFilter? {
    val m = ColorMatrix()
    when (fx) {
        LayerFx.NONE -> return null
        LayerFx.GRAYSCALE -> m.setSaturation(0f)
        LayerFx.SEPIA -> m.set(floatArrayOf(
            .393f,.769f,.189f,0f,0f, .349f,.686f,.168f,0f,0f,
            .272f,.534f,.131f,0f,0f, 0f,0f,0f,1f,0f))
        LayerFx.INVERT -> m.set(floatArrayOf(
            -1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f, 0f,0f,-1f,0f,255f,
            0f,0f,0f,1f,0f))
        LayerFx.BRIGHTEN -> m.set(floatArrayOf(
            1f,0f,0f,0f,35f, 0f,1f,0f,0f,35f, 0f,0f,1f,0f,35f,
            0f,0f,0f,1f,0f))
        LayerFx.HIGH_CONTRAST -> m.set(floatArrayOf(
            1.35f,0f,0f,0f,-35f, 0f,1.35f,0f,0f,-35f, 0f,0f,1.35f,0f,-35f,
            0f,0f,0f,1f,0f))
    }
    return ColorMatrixColorFilter(m)
}


/** Isolated API-29 calls so Android 6–9 never resolve BlendMode during normal rendering. */
@androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
private object Api29Blend {
    fun apply(paint: Paint, modeName: String?) {
        paint.blendMode = modeName?.let { android.graphics.BlendMode.valueOf(it) }
    }
    fun clear(paint: Paint) { paint.blendMode = null }
}


/** ibis-style screen tones: the layer is re-drawn as a black dot / line / noise pattern whose density follows the layer's darkness. */
enum class ScreenTone(val label: String, val kind: Int, val size: Int) {
    NONE("None", 0, 0),
    DOT_L4("Dot L4", 1, 4), DOT_L6("Dot L6", 1, 6), DOT_L8("Dot L8", 1, 8), DOT_L12("Dot L12", 1, 12), DOT_L16("Dot L16", 1, 16),
    NOISE("Noise", 2, 0),
    HORIZONTAL_L4("Horizontal L4", 3, 4), HORIZONTAL_L6("Horizontal L6", 3, 6), HORIZONTAL_L8("Horizontal L8", 3, 8),
    HORIZONTAL_L12("Horizontal L12", 3, 12), HORIZONTAL_L16("Horizontal L16", 3, 16),
    VERTICAL_L4("Vertical L4", 4, 4), VERTICAL_L6("Vertical L6", 4, 6), VERTICAL_L8("Vertical L8", 4, 8),
    VERTICAL_L12("Vertical L12", 4, 12), VERTICAL_L16("Vertical L16", 4, 16);

    companion object {
        fun fromLabel(text: String): ScreenTone? = values().firstOrNull { it != NONE && it.label.equals(text, ignoreCase = true) }
    }
}

/** Name shown in the layer panel: the tone's name when one is set, otherwise the blend mode. */
fun CanvasElement.uiBlendName(): String =
    if (screenTone != ScreenTone.NONE) screenTone.label else blendMode.name.lowercase().replaceFirstChar { it.uppercase() }

internal object ScreenToneRenderer {
    /** Returns the tone version of [src], cached on the layer until its pixels or tone change. */
    fun bake(layer: CanvasElement, src: Bitmap): Bitmap {
        val tone = layer.screenTone
        val stamp = "${src.generationId}:${src.width}x${src.height}:${tone.name}"
        val cached = layer.toneCache
        if (cached != null && !cached.isRecycled && layer.toneCacheStamp == stamp) return cached
        val out = render(src, tone)
        if (cached != null && !cached.isRecycled) cached.recycle()
        layer.toneCache = out; layer.toneCacheStamp = stamp
        return out
    }

    private fun hash(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFF) / 65535f
    }

    private fun render(src: Bitmap, tone: ScreenTone): Bitmap {
        val w = src.width; val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cell = (tone.size * 2).coerceAtLeast(1).toFloat()
        val rowsPerChunk = (1_000_000 / w.coerceAtLeast(1)).coerceAtLeast(1)
        val px = IntArray(w * rowsPerChunk)
        var y0 = 0
        while (y0 < h) {
            val rows = minOf(rowsPerChunk, h - y0)
            src.getPixels(px, 0, w, 0, y0, w, rows)
            for (ry in 0 until rows) {
                val y = y0 + ry
                for (x in 0 until w) {
                    val i = ry * w + x
                    val c = px[i]
                    val a = c ushr 24
                    if (a == 0) { px[i] = 0; continue }
                    val lum = (0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255)) / 255f
                    val d = (a / 255f) * (1f - lum)
                    if (d <= 0.004f) { px[i] = 0; continue }
                    val cover: Float = if (d >= 0.98f) 1f else when (tone.kind) {
                        1 -> {
                            // dots on a 45° lattice
                            val xr = (x + y) * 0.70710678f; val yr = (y - x) * 0.70710678f
                            val u = ((((xr / cell * 1000f).toInt() % 1000) + 1000) % 1000) / 1000f - 0.5f
                            val v = ((((yr / cell * 1000f).toInt() % 1000) + 1000) % 1000) / 1000f - 0.5f
                            val dist = kotlin.math.sqrt(u * u + v * v)
                            ((0.70710678f * kotlin.math.sqrt(d) - dist) * cell + 0.5f).coerceIn(0f, 1f)
                        }
                        2 -> if (hash(x, y) < d) 1f else 0f
                        3 -> { val t = ((y + 0.5f) % cell) / cell; ((d * 0.5f - kotlin.math.abs(t - 0.5f)) * cell + 0.5f).coerceIn(0f, 1f) }
                        else -> { val t = ((x + 0.5f) % cell) / cell; ((d * 0.5f - kotlin.math.abs(t - 0.5f)) * cell + 0.5f).coerceIn(0f, 1f) }
                    }
                    px[i] = (cover * 255f + 0.5f).toInt() shl 24
                }
            }
            out.setPixels(px, 0, w, 0, y0, w, rows)
            y0 += rows
        }
        return out
    }
}
