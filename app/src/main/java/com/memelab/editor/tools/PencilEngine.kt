package com.memelab.editor.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Stage 2 graphite deposition engine.
 *
 * Unlike a normal stroked path, this rasterizes a tapered graphite footprint and lets a
 * canvas-anchored, multi-scale paper-tooth field control where pigment is deposited. Finger
 * strokes use movement speed as a pressure surrogate: slow movement deposits more graphite,
 * while fast movement leaves a lighter, slightly narrower mark. Stylus strokes keep their
 * calibrated pressure response and do not receive the finger-only speed simulation.
 *
 * Rasterization is tiled so a long stroke across a 3000x3000 canvas never needs one full-size
 * FloatArray + IntArray + temporary bitmap. Peak temporary pixel storage is bounded by TILE².
 */
object PencilEngine {
    enum class Kind { PENCIL, SOFT_PENCIL, SKETCH, COARSE }

    private data class Look(
        val width: Float, val feather: Float, val reach: Float,
        val bias: Float, val gain: Float, val lo: Float, val hi: Float,
        val maxAlpha: Float, val edgeJitter: Float,
        val grainContrast: Float, val speedDensity: Float
    )

    private val PENCIL = Look(1.00f, 0.72f, 1.10f, 0.25f, 0.95f, 0.18f, 0.82f, 0.72f, 0.025f, 1.55f, 0.42f)
    private val SOFT = Look(1.16f, 1.15f, 1.30f, 0.34f, 0.70f, 0.10f, 0.92f, 0.56f, 0f, 1.15f, 0.30f)
    private val SKETCH = Look(0.92f, 0.90f, 1.20f, 0.20f, 1.05f, 0.14f, 0.84f, 0.52f, 0.015f, 1.75f, 0.48f)
    private val COARSE = Look(1.12f, 0.96f, 1.30f, 0.28f, 1.05f, 0.28f, 0.74f, 0.96f, 0.20f, 2.10f, 0.52f)

    private const val TILE = 192
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private fun look(kind: Kind) = when (kind) {
        Kind.PENCIL -> PENCIL
        Kind.SOFT_PENCIL -> SOFT
        Kind.SKETCH -> SKETCH
        Kind.COARSE -> COARSE
    }

    private fun smooth01(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }
    private fun smoothstep(e0: Float, e1: Float, v: Float): Float = smooth01((v - e0) / (e1 - e0))

    private fun hash(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1442695041.toInt()
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777215f
    }

    private fun valueNoise(x: Float, y: Float, scale: Float, seed: Int): Float {
        val fx = x / scale; val fy = y / scale
        val x0 = floor(fx).toInt(); val y0 = floor(fy).toInt()
        var tx = fx - x0; var ty = fy - y0
        tx = tx * tx * (3f - 2f * tx); ty = ty * ty * (3f - 2f * ty)
        val a = hash(x0, y0, seed); val b = hash(x0 + 1, y0, seed)
        val c = hash(x0, y0 + 1, seed); val d = hash(x0 + 1, y0 + 1, seed)
        return (a * (1f - tx) + b * tx) * (1f - ty) + (c * (1f - tx) + d * tx) * ty
    }

    fun draw(
        canvas: Canvas,
        input: List<PointF>,
        pressures: List<Float>,
        speeds: List<Float>,
        size: Float,
        color: Int,
        alpha: Int,
        pressureThicknessPct: Int,
        kind: Kind,
        fingerDynamics: Boolean
    ) {
        if (input.isEmpty() || size < 1f || alpha <= 0) return
        val l = look(kind)
        val step = max(0.65f, size * 0.075f)

        // Resample position, pressure and speed at consistent document-space intervals.
        val px = ArrayList<Float>(); val py = ArrayList<Float>()
        val pr = ArrayList<Float>(); val sp = ArrayList<Float>()
        px.add(input[0].x); py.add(input[0].y)
        pr.add(pressures.getOrElse(0) { 1f }.coerceIn(0f, 1f))
        sp.add(speeds.getOrElse(0) { 0f }.coerceIn(0f, 1f))
        var carry = 0f
        for (i in 1 until input.size) {
            val startX = input[i - 1].x; val startY = input[i - 1].y
            val endX = input[i].x; val endY = input[i].y
            val distance = hypot(endX - startX, endY - startY)
            if (distance <= 0.0001f) continue
            var travelled = 0f
            while (carry + (distance - travelled) >= step) {
                val advance = step - carry
                travelled = (travelled + advance).coerceAtMost(distance)
                val t = (travelled / distance).coerceIn(0f, 1f)
                px.add(startX + (endX - startX) * t)
                py.add(startY + (endY - startY) * t)
                pr.add((pressures.getOrElse(i - 1) { 1f } * (1f - t) + pressures.getOrElse(i) { 1f } * t).coerceIn(0f, 1f))
                sp.add((speeds.getOrElse(i - 1) { 0f } * (1f - t) + speeds.getOrElse(i) { 0f } * t).coerceIn(0f, 1f))
                carry = 0f
            }
            carry += distance - travelled
        }
        if (hypot(px.last() - input.last().x, py.last() - input.last().y) > 0.01f) {
            px.add(input.last().x); py.add(input.last().y)
            pr.add(pressures.getOrElse(input.lastIndex) { 1f }.coerceIn(0f, 1f))
            sp.add(speeds.getOrElse(input.lastIndex) { 0f }.coerceIn(0f, 1f))
        }
        if (px.size == 1) {
            px.add(px[0] + 0.01f); py.add(py[0] + 0.01f); pr.add(pr[0]); sp.add(sp[0])
        }

        val n = px.size
        val sx = FloatArray(n); val sy = FloatArray(n)
        val radius = FloatArray(n); val speedAt = FloatArray(n)
        val totalLength = run {
            var total = 0f
            for (i in 1 until n) total += hypot(px[i] - px[i - 1], py[i] - py[i - 1])
            total
        }.coerceAtLeast(step)
        val taperLength = min(totalLength * 0.5f, size * 4f)
        val pressureSensitivity = pressureThicknessPct.coerceIn(0, 100) / 100f
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var maxRadius = 0f
        var travelled = 0f
        for (i in 0 until n) {
            // A light three-sample smoothing removes input jitter without washing out corners.
            val lo = max(0, i - 1); val hi = min(n - 1, i + 1)
            sx[i] = (px[lo] + px[i] * 2f + px[hi]) * 0.25f
            sy[i] = (py[lo] + py[i] * 2f + py[hi]) * 0.25f
            if (i == 0 || i == n - 1) { sx[i] = px[i]; sy[i] = py[i] }
            val head = if (taperLength > 0f) 0.28f + 0.72f * smooth01(travelled / taperLength) else 1f
            val tail = if (taperLength > 0f) 0.22f + 0.78f * smooth01((totalLength - travelled) / (taperLength * 1.15f)) else 1f
            val fingerSpeed = if (fingerDynamics) BrushResponseCurves.speed(BrushResponseCurves.Material.GRAPHITE, sp[i]) else 0f
            val simulatedPressure = (1f - fingerSpeed * l.speedDensity).coerceIn(0.42f, 1f)
            val realPressure = 1f - pressureSensitivity * (1f - pr[i])
            val jitter = if (l.edgeJitter > 0f) 1f - l.edgeJitter + 2f * l.edgeJitter * valueNoise(travelled, 0f, size * 0.85f + 3f, 17) else 1f
            val materialWidth = if (fingerDynamics) BrushResponseCurves.thickness(BrushResponseCurves.Material.GRAPHITE, sp[i]) else 1f
            radius[i] = size * 0.5f * l.width * head * tail * realPressure * simulatedPressure * materialWidth * jitter
            speedAt[i] = fingerSpeed
            maxRadius = max(maxRadius, radius[i])
            minX = min(minX, sx[i]); minY = min(minY, sy[i])
            maxX = max(maxX, sx[i]); maxY = max(maxY, sy[i])
            if (i > 0) travelled += hypot(px[i] - px[i - 1], py[i] - py[i - 1])
        }

        val pad = maxRadius * l.reach + 2f
        val left = max(0, (minX - pad).toInt()); val top = max(0, (minY - pad).toInt())
        val right = min(canvas.width, (maxX + pad).toInt() + 1)
        val bottom = min(canvas.height, (maxY + pad).toInt() + 1)
        if (right <= left || bottom <= top) return

        val red = Color.red(color); val green = Color.green(color); val blue = Color.blue(color)
        val maxAlpha = alpha.coerceIn(0, 255) * l.maxAlpha
        val densityScale = max(12f, size * 1.6f)
        val tileBitmapPaint = bitmapPaint

        var tileTop = top
        while (tileTop < bottom) {
            val tileBottom = min(bottom, tileTop + TILE)
            var tileLeft = left
            while (tileLeft < right) {
                val tileRight = min(right, tileLeft + TILE)
                val tw = tileRight - tileLeft; val th = tileBottom - tileTop
                val coverage = FloatArray(tw * th)
                val coverageSpeed = FloatArray(tw * th)

                // Build the soft stroke tube only inside this small tile.
                for (i in 0 until n) {
                    val r = radius[i]
                    if (r <= 0.05f) continue
                    val reach = r * l.reach
                    val feather = max(0.55f, r * l.feather)
                    val x0 = max(tileLeft, (sx[i] - reach - 1f).toInt())
                    val x1 = min(tileRight - 1, (sx[i] + reach + 1f).toInt())
                    val y0 = max(tileTop, (sy[i] - reach - 1f).toInt())
                    val y1 = min(tileBottom - 1, (sy[i] + reach + 1f).toInt())
                    if (x1 < x0 || y1 < y0) continue
                    for (y in y0..y1) {
                        val dy = y + 0.5f - sy[i]
                        val row = (y - tileTop) * tw
                        for (x in x0..x1) {
                            val dx = x + 0.5f - sx[i]
                            val c = ((reach - sqrt(dx * dx + dy * dy)) / feather).coerceIn(0f, 1f)
                            val index = row + (x - tileLeft)
                            if (c > coverage[index]) {
                                coverage[index] = c
                                coverageSpeed[index] = speedAt[i]
                            }
                        }
                    }
                }

                val pixels = IntArray(tw * th)
                for (y in 0 until th) {
                    val gy = tileTop + y
                    for (x in 0 until tw) {
                        val index = y * tw + x
                        val c = coverage[index]
                        if (c <= 0f) continue
                        val gx = tileLeft + x
                        // Stable canvas-anchored paper tooth: crossings share the same grain.
                        var grain = 0.45f * hash(gx, gy, 1) +
                            0.35f * valueNoise(gx.toFloat(), gy.toFloat(), 1.7f, 2) +
                            0.20f * valueNoise(gx.toFloat(), gy.toFloat(), 5.5f, 3)
                        grain = ((grain - 0.5f) * l.grainContrast + 0.5f).coerceIn(0f, 1f)
                        val speed = coverageSpeed[index]
                        val speedDensity = if (fingerDynamics) 1f - speed * l.speedDensity else 1f
                        val localDensity = 0.82f + 0.36f * valueNoise(gx.toFloat(), gy.toFloat(), densityScale, 9)
                        val materialOpacity = if (fingerDynamics) BrushResponseCurves.opacityFromShapedSpeed(BrushResponseCurves.Material.GRAPHITE, speed) else 1f
                        val deposited = c * (l.bias + l.gain * grain) * localDensity * speedDensity * materialOpacity
                        val a = (smoothstep(l.lo, l.hi, deposited) * maxAlpha).toInt().coerceIn(0, 255)
                        if (a > 0) pixels[index] = Color.argb(a, red, green, blue)
                    }
                }
                val tile = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                tile.setPixels(pixels, 0, tw, 0, 0, tw, th)
                canvas.drawBitmap(tile, tileLeft.toFloat(), tileTop.toFloat(), tileBitmapPaint)
                tile.recycle()
                tileLeft = tileRight
            }
            tileTop = tileBottom
        }
    }
}
