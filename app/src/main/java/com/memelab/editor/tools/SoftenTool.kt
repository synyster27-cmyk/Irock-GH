package com.memelab.editor.tools

import android.graphics.Bitmap
import kotlin.math.ceil
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/** Common surface of the pixel-editing strokers (Smudge and Soften). */
internal interface PixelStroker {
    fun begin(x: Float, y: Float)
    fun dragTo(x: Float, y: Float)
    fun begin(x: Float, y: Float, pressure: Float) = begin(x, y)
    fun dragTo(x: Float, y: Float, pressure: Float, speed: Float) = dragTo(x, y)
    fun hasChanged(): Boolean
    /** Release per-gesture pixel buffers once queued worker operations have drained. */
    fun dispose() {}
}

enum class SoftenBrushShape { ROUND, SQUARE }

data class SoftenSettings(
    val size: Float = 36f,
    val strength: Int = 60,
    val hardness: Int = 55,
    val brushOpacity: Int = 100,
    val shape: SoftenBrushShape = SoftenBrushShape.ROUND,
    val blurDegree: Int = 60,
    val startBlur: Int = 60,
    val middleBlur: Int = 60,
    val endBlur: Int = 60,
    val jitter: Int = 0,
    val texture: SmudgeTexture = SmudgeTexture.SOLID,
    val textureOpacity: Int = 100,
    val textureScale: Int = 100,
    val textureAngle: Int = 0,
    val textureMovement: Boolean = false,
    val textureAntialias: Boolean = true,
    val textureInverted: Boolean = false,
    val pressureSensitivity: Int = 0,
    val speedSensitivity: Int = 0
) {
    fun sanitized() = copy(
        size = size.coerceIn(2f, 200f), strength = strength.coerceIn(1, 100),
        hardness = hardness.coerceIn(0, 100), brushOpacity = brushOpacity.coerceIn(1, 100),
        blurDegree = blurDegree.coerceIn(1, 100), startBlur = startBlur.coerceIn(0, 100),
        middleBlur = middleBlur.coerceIn(0, 100), endBlur = endBlur.coerceIn(0, 100),
        jitter = jitter.coerceIn(0, 100),
        textureOpacity = textureOpacity.coerceIn(0, 100),
        textureScale = textureScale.coerceIn(10, 400),
        textureAngle = textureAngle.coerceIn(0, 359),
        pressureSensitivity = pressureSensitivity.coerceIn(0, 100),
        speedSensitivity = speedSensitivity.coerceIn(0, 100)
    )
}

/** Localized blur brush with opacity, shape, degree, start/middle/end interpolation and jitter. */
internal class SoftenStroker(
    private val bitmap: Bitmap,
    rawSettings: SoftenSettings,
    scaleX: Float,
    scaleY: Float,
    private val selectionMask: ByteArray? = null
) : PixelStroker {
    private val settings = rawSettings.sanitized()
    private val bw = bitmap.width
    private val bh = bitmap.height
    private val rx = max(1.25f, settings.size.coerceIn(2f, 400f) / 2f * scaleX)
    private val ry = max(1.25f, settings.size.coerceIn(2f, 400f) / 2f * scaleY)
    private val strength = settings.strength / 100f
    private val hardness = settings.hardness / 100f
    private val opacity = settings.brushOpacity / 100f
    private val texture = settings.texture
    private val textureOpacity = settings.textureOpacity / 100f
    private val textureScale = settings.textureScale / 100f
    private val textureAngle = Math.toRadians(settings.textureAngle.toDouble())
    private val textureMovement = settings.textureMovement
    private val textureAntialias = settings.textureAntialias
    private val textureInverted = settings.textureInverted
    private val texCos = kotlin.math.cos(textureAngle).toFloat()
    private val texSin = kotlin.math.sin(textureAngle).toFloat()
    private val pressureSensitivity = settings.pressureSensitivity / 100f
    private val speedSensitivity = settings.speedSensitivity / 100f
    private var currentPressure = 1f
    private var currentSpeed = 0f
    private val maxKx = (rx * 0.30f * 2.8f).roundToInt().coerceIn(1, 40)
    private val maxKy = (ry * 0.30f * 2.8f).roundToInt().coerceIn(1, 40)
    private val marginX = 2 * maxKx + 1
    private val marginY = 2 * maxKy + 1
    private val maxW = ceil(2f * rx).toInt() + 2 * marginX + 4
    private val maxH = ceil(2f * ry).toInt() + 2 * marginY + 4
    private val cap = maxW * maxH
    private val px = IntArray(cap)
    private val src = Array(4) { FloatArray(cap) }
    private val dst = Array(4) { FloatArray(cap) }
    private val tmp = FloatArray(cap)
    private val lut = FloatArray(LUT_SIZE + 1)

    // Every blur stamp box-blurs the whole brush area (4 channels x 4 passes), so it is by far the most
    // expensive step. Big brushes are therefore stamped less densely (0.25 -> 0.40 radii) and with fewer
    // stamps per touch segment; spacingGain raises each stamp's weight to keep the blur strength the same.
    private val spacing: Float = SPACING + ((min(rx, ry) - 24f).coerceIn(0f, 96f) / 96f) * 0.15f
    private val spacingGain: Float = spacing / SPACING
    private val maxStamps: Float = when {
        min(rx, ry) > 80f -> 5f
        min(rx, ry) > 40f -> 9f
        min(rx, ry) > 20f -> 16f
        else -> MAX_STAMPS_PER_SEGMENT
    }
    private val random = Random(0x5A17)
    private var lastX = 0f
    private var lastY = 0f
    private var travelled = 0f
    private var started = false
    private var changed = false

    override fun hasChanged() = changed

    init {
        val minR = min(rx, ry)
        val hardEdge = min(hardness, 1f - 1.2f / minR).coerceIn(0f, 0.999f)
        for (i in 0..LUT_SIZE) {
            val d = sqrt(i / LUT_SIZE.toFloat())
            lut[i] = when { d <= hardEdge -> 1f; d >= 1f -> 0f; else -> {
                val t = 1f - (d - hardEdge) / (1f - hardEdge); t * t * (3f - 2f * t)
            } }
        }
    }

    override fun begin(x: Float, y: Float) = begin(x, y, 1f)

    override fun begin(x: Float, y: Float, pressure: Float) {
        lastX = x; lastY = y; travelled = 0f; started = true
        currentPressure = pressure.coerceIn(0f, 1f)
        currentSpeed = 0f
        stamp(x, y, 0f)
    }

    override fun dragTo(x: Float, y: Float) = dragTo(x, y, currentPressure, 0f)

    override fun dragTo(x: Float, y: Float, pressure: Float, speed: Float) {
        currentPressure = pressure.coerceIn(0f, 1f)
        currentSpeed = speed.coerceIn(0f, 1f)
        if (!started) { begin(x, y); return }
        val dx = x - lastX; val dy = y - lastY
        val dist = hypot(dx / rx, dy / ry)
        if (dist < 1e-4f) return
        val step = max(spacing, dist / maxStamps)
        val n = max(1, (dist / step).toInt())
        val segmentLength = hypot(dx, dy)
        for (i in 1..n) {
            val t = i / n.toFloat()
            val along = travelled + segmentLength * t
            val progress = (along / (settings.size * 3f)).coerceIn(0f, 1f)
            stamp(lastX + dx * t, lastY + dy * t, progress)
        }
        travelled += segmentLength
        lastX = x; lastY = y
    }

    private fun degreeAt(progress: Float): Float {
        val key = if (progress <= 0.5f) {
            val t = progress * 2f; settings.startBlur + (settings.middleBlur - settings.startBlur) * t
        } else {
            val t = (progress - 0.5f) * 2f; settings.middleBlur + (settings.endBlur - settings.middleBlur) * t
        }
        val pressureFactor = (1f - pressureSensitivity) + pressureSensitivity * (0.18f + 0.82f * currentPressure)
        val speedFactor = 1f + speedSensitivity * currentSpeed * 0.85f
        val base = key / 100f * (settings.blurDegree / 60f) * pressureFactor * speedFactor
        val variation = if (settings.jitter == 0) 0f else (random.nextFloat() * 2f - 1f) * settings.jitter / 100f
        return (base * (1f + variation)).coerceIn(0.02f, 2.8f)
    }

    private fun stamp(cx: Float, cy: Float, progress: Float) {
        val degree = degreeAt(progress)
        val kx = (rx * 0.30f * degree).roundToInt().coerceIn(1, maxKx)
        val ky = (ry * 0.30f * degree).roundToInt().coerceIn(1, maxKy)
        val ex0 = floor(cx - rx).toInt(); val ey0 = floor(cy - ry).toInt()
        val ex1 = ceil(cx + rx).toInt(); val ey1 = ceil(cy + ry).toInt()
        val x0 = (ex0 - marginX).coerceIn(0, bw); val y0 = (ey0 - marginY).coerceIn(0, bh)
        val x1 = (ex1 + marginX).coerceIn(0, bw); val y1 = (ey1 + marginY).coerceIn(0, bh)
        val w = x1 - x0; val h = y1 - y0
        if (w <= 0 || h <= 0 || w * h > cap) return
        bitmap.getPixels(px, 0, w, x0, y0, w, h)
        val count = w * h
        for (i in 0 until count) {
            val c = px[i]; val a = c ushr 24; val f = a / 255f
            src[0][i] = a.toFloat(); src[1][i] = ((c shr 16) and 255) * f
            src[2][i] = ((c shr 8) and 255) * f; src[3][i] = (c and 255) * f
        }
        for (ch in 0 until 4) {
            boxH(src[ch], tmp, w, h, kx); boxV(tmp, dst[ch], w, h, ky)
            boxH(dst[ch], tmp, w, h, kx); boxV(tmp, dst[ch], w, h, ky)
        }
        val lutMax = LUT_SIZE.toFloat()
        val stampPressureFactor = (1f - pressureSensitivity) + pressureSensitivity * (0.18f + 0.82f * currentPressure)
        val ax0 = max(ex0, x0); val ax1 = min(ex1, x1 - 1)
        val ay0 = max(ey0, y0); val ay1 = min(ey1, y1 - 1)
        for (y in ay0..ay1) for (x in ax0..ax1) {
            val nx = (x + 0.5f - cx) / rx; val ny = (y + 0.5f - cy) / ry
            val d2 = nx * nx + ny * ny
            val inside = if (settings.shape == SoftenBrushShape.SQUARE) max(kotlin.math.abs(nx), kotlin.math.abs(ny)) < 1f else d2 < 1f
            if (!inside) continue
            val selectionWeight = selectionMask?.get(y * bw + x)?.toInt()?.and(255)?.div(255f) ?: 1f
            if (selectionWeight <= 0f) continue
            val edgeIndex = if (settings.shape == SoftenBrushShape.SQUARE) (max(kotlin.math.abs(nx), kotlin.math.abs(ny)).let { it * it } * lutMax).toInt() else (d2 * lutMax).toInt()
            val textureWeight = textureWeightAt(x.toFloat() + 0.5f, y.toFloat() + 0.5f, cx, cy)
            val wgt = (lut[edgeIndex.coerceIn(0, LUT_SIZE)] * strength * opacity * selectionWeight * textureWeight * stampPressureFactor * spacingGain).coerceAtMost(1f)
            if (wgt <= 0.002f) continue
            val i = (y - y0) * w + (x - x0)
            val oa = src[0][i] + (dst[0][i] - src[0][i]) * wgt
            val or = src[1][i] + (dst[1][i] - src[1][i]) * wgt
            val og = src[2][i] + (dst[2][i] - src[2][i]) * wgt
            val ob = src[3][i] + (dst[3][i] - src[3][i]) * wgt
            val np = if (oa < 0.5f) 0 else {
                val inv = 255f / oa
                (oa.roundToInt().coerceIn(0, 255) shl 24) or
                    ((or * inv).roundToInt().coerceIn(0, 255) shl 16) or
                    ((og * inv).roundToInt().coerceIn(0, 255) shl 8) or (ob * inv).roundToInt().coerceIn(0, 255)
            }
            if (np != px[i]) { px[i] = np; changed = true }
        }
        bitmap.setPixels(px, 0, w, x0, y0, w, h)
    }


    /** Procedural texture mask. Texture opacity blends the pattern with a solid brush. */
    private fun textureWeightAt(x: Float, y: Float, cx: Float, cy: Float): Float {
        if (texture == SmudgeTexture.SOLID || textureOpacity <= 0f) return 1f
        val ox = if (textureMovement) cx else 0f
        val oy = if (textureMovement) cy else 0f
        val dx = (x - ox) / textureScale
        val dy = (y - oy) / textureScale
        val cs = texCos
        val sn = texSin
        val u = dx * cs - dy * sn
        val v = dx * sn + dy * cs
        val raw = when (texture) {
            SmudgeTexture.SOLID -> 1f
            SmudgeTexture.CANVAS -> {
                val n = noise(floor(u).toInt(), floor(v).toInt())
                if (textureAntialias) smooth(0.22f, 0.78f, n) else if (n > 0.5f) 1f else 0f
            }
            SmudgeTexture.DIAGONAL -> periodicLine(u + v, 7f, 0.22f)
            SmudgeTexture.CROSSHATCH -> min(periodicLine(u + v, 9f, 0.20f), periodicLine(u - v, 9f, 0.20f))
            SmudgeTexture.DOTS -> {
                val fx = fract(u / 8f) - 0.5f; val fy = fract(v / 8f) - 0.5f
                val d = sqrt(fx * fx + fy * fy)
                if (textureAntialias) 1f - smooth(0.22f, 0.34f, d) else if (d < 0.28f) 1f else 0f
            }
            SmudgeTexture.GRAIN -> {
                val n = noise(floor(u / 2f).toInt(), floor(v / 2f).toInt())
                if (textureAntialias) smooth(0.32f, 0.72f, n) else if (n > 0.52f) 1f else 0f
            }
        }.let { if (textureInverted) 1f - it else it }
        return (1f - textureOpacity) + textureOpacity * raw
    }

    private fun periodicLine(value: Float, period: Float, width: Float): Float {
        val f = abs(fract(value / period + 0.5f) - 0.5f)
        return if (textureAntialias) 1f - smooth(width * 0.5f, width, f) else if (f < width * 0.75f) 1f else 0f
    }
    private fun fract(v: Float) = v - floor(v)
    private fun smooth(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
    private fun noise(x: Int, y: Int): Float {
        var n = x * 0x1f1f1f1f + y * 0x5f356495
        n = (n xor (n ushr 13)) * 0x45d9f3b
        n = n xor (n ushr 16)
        return (n and 0x7fffffff) / 2147483647f
    }

    private fun boxH(s: FloatArray, d: FloatArray, w: Int, h: Int, k: Int) {
        val inv = 1f / (2 * k + 1)
        for (y in 0 until h) { val row = y * w; var sum = 0f
            for (i in -k..k) sum += s[row + i.coerceIn(0, w - 1)]
            d[row] = sum * inv
            for (x in 1 until w) { sum += s[row + min(x + k, w - 1)] - s[row + max(x - k - 1, 0)]; d[row + x] = sum * inv }
        }
    }
    private fun boxV(s: FloatArray, d: FloatArray, w: Int, h: Int, k: Int) {
        val inv = 1f / (2 * k + 1)
        for (x in 0 until w) { var sum = 0f
            for (i in -k..k) sum += s[i.coerceIn(0, h - 1) * w + x]
            d[x] = sum * inv
            for (y in 1 until h) { sum += s[min(y + k, h - 1) * w + x] - s[max(y - k - 1, 0) * w + x]; d[y * w + x] = sum * inv }
        }
    }
    private companion object { const val LUT_SIZE = 255; const val SPACING = 0.25f; const val MAX_STAMPS_PER_SEGMENT = 24f }
}
