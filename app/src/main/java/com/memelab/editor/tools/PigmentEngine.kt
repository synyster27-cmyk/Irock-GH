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
 * Stage 3 natural-media deposition for colored pencil and charcoal.
 *
 * The renderer accumulates pigment along a resampled finger/stylus path, then applies a
 * document-anchored paper-tooth field. Work is clipped to 192px tiles so temporary coverage
 * storage stays bounded on large canvases.
 */
object PigmentEngine {
    enum class Kind { COLORED_PENCIL, CHARCOAL }

    private const val TILE = 192
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private data class Stamp(val x: Float, val y: Float, val radius: Float, val pressure: Float, val speed: Float)

    private fun hash(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1442695041.toInt()
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0xFFFFFF) / 16777215f
    }

    private fun smooth(v: Float): Float {
        val t = v.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun draw(
        canvas: Canvas,
        points: List<PointF>,
        pressures: List<Float>,
        speeds: List<Float>,
        size: Float,
        color: Int,
        alpha: Int,
        kind: Kind,
        fingerDynamics: Boolean,
        pressureSensitivity: Int = 45
    ) {
        if (points.isEmpty() || size < 1f || alpha <= 0) return
        val spacing = max(0.8f, size * if (kind == Kind.COLORED_PENCIL) 0.13f else 0.16f)
        val stamps = ArrayList<Stamp>()
        fun addStamp(x: Float, y: Float, pressure: Float, speed: Float) {
            val p = pressure.coerceIn(0.35f, 1f)
            val s = if (fingerDynamics) BrushResponseCurves.speed(BrushResponseCurves.Material.PIGMENT, speed) else 0f
            val materialWidth = if (fingerDynamics) BrushResponseCurves.thickness(BrushResponseCurves.Material.PIGMENT, speed) else 1f
            val speedFactor = (if (kind == Kind.COLORED_PENCIL) 1f - s * 0.24f else 1f - s * 0.18f) * materialWidth
            val pressureFactor = 1f - (pressureSensitivity.coerceIn(0, 100) / 100f) * (1f - p)
            val radiusFactor = if (kind == Kind.COLORED_PENCIL) 0.76f else 1.08f
            stamps.add(Stamp(x, y, (size * 0.5f * radiusFactor * pressureFactor * speedFactor).coerceAtLeast(0.45f), p, s))
        }
        addStamp(points[0].x, points[0].y, pressures.getOrElse(0) { 1f }, speeds.getOrElse(0) { 0f })
        var carry = 0f
        for (i in 1 until points.size) {
            val a = points[i - 1]; val b = points[i]
            val length = hypot(b.x - a.x, b.y - a.y)
            if (length < 0.001f) continue
            var travelled = 0f
            while (travelled + (spacing - carry) <= length) {
                travelled += spacing - carry
                val t = (travelled / length).coerceIn(0f, 1f)
                addStamp(
                    a.x + (b.x - a.x) * t,
                    a.y + (b.y - a.y) * t,
                    pressures.getOrElse(i - 1) { 1f } * (1f - t) + pressures.getOrElse(i) { 1f } * t,
                    speeds.getOrElse(i - 1) { 0f } * (1f - t) + speeds.getOrElse(i) { 0f } * t
                )
                carry = 0f
            }
            carry += length - travelled
        }
        val last = points.last()
        val previous = stamps.lastOrNull()
        if (previous == null || hypot(last.x - previous.x, last.y - previous.y) > 0.5f) {
            addStamp(last.x, last.y, pressures.getOrElse(pressures.lastIndex) { 1f }, speeds.getOrElse(speeds.lastIndex) { 0f })
        }

        val maxRadius = stamps.maxOfOrNull { it.radius } ?: return
        val left = max(0, floor(stamps.minOf { it.x } - maxRadius * 1.5f - 2f).toInt())
        val top = max(0, floor(stamps.minOf { it.y } - maxRadius * 1.5f - 2f).toInt())
        val right = min(canvas.width, (stamps.maxOf { it.x } + maxRadius * 1.5f + 3f).toInt())
        val bottom = min(canvas.height, (stamps.maxOf { it.y } + maxRadius * 1.5f + 3f).toInt())
        if (right <= left || bottom <= top) return

        val red = Color.red(color); val green = Color.green(color); val blue = Color.blue(color)
        val colored = kind == Kind.COLORED_PENCIL
        var tileTop = top
        while (tileTop < bottom) {
            val tileBottom = min(bottom, tileTop + TILE)
            var tileLeft = left
            while (tileLeft < right) {
                val tileRight = min(right, tileLeft + TILE)
                val tw = tileRight - tileLeft; val th = tileBottom - tileTop
                val coverage = FloatArray(tw * th)
                for (stamp in stamps) {
                    val radius = stamp.radius
                    val reach = radius * if (colored) 1.18f else 1.48f
                    if (stamp.x + reach < tileLeft || stamp.x - reach >= tileRight || stamp.y + reach < tileTop || stamp.y - reach >= tileBottom) continue
                    val x0 = max(tileLeft, (stamp.x - reach - 1f).toInt())
                    val x1 = min(tileRight - 1, (stamp.x + reach + 1f).toInt())
                    val y0 = max(tileTop, (stamp.y - reach - 1f).toInt())
                    val y1 = min(tileBottom - 1, (stamp.y + reach + 1f).toInt())
                    for (y in y0..y1) {
                        val dy = y + 0.5f - stamp.y
                        val row = (y - tileTop) * tw
                        for (x in x0..x1) {
                            val dx = x + 0.5f - stamp.x
                            val distance = sqrt(dx * dx + dy * dy)
                            if (distance >= reach) continue
                            val edge = if (colored) smooth((reach - distance) / max(0.8f, radius * 0.30f)) else smooth((reach - distance) / max(1f, radius * 0.58f))
                            val toothVariation = if (colored) (0.72f + 0.28f * hash(x / 2, y / 2, 51)) else (0.58f + 0.42f * hash(x / 3, y / 3, 91))
                            val materialOpacity = if (fingerDynamics) BrushResponseCurves.opacityFromShapedSpeed(BrushResponseCurves.Material.PIGMENT, stamp.speed) else 1f
                            val deposit = edge * toothVariation * (if (colored) 0.115f else 0.17f) * (0.82f + stamp.pressure * 0.18f) * (1f - stamp.speed * if (colored) 0.16f else 0.12f) * materialOpacity
                            val index = row + x - tileLeft
                            // Repeated stamps build pigment instead of replacing earlier deposits.
                            coverage[index] = 1f - (1f - coverage[index]) * (1f - deposit.coerceIn(0f, 0.8f))
                        }
                    }
                }
                val pixels = IntArray(tw * th)
                for (y in 0 until th) {
                    val gy = tileTop + y
                    for (x in 0 until tw) {
                        val i = y * tw + x
                        val c = coverage[i]
                        if (c <= 0.002f) continue
                        val gx = tileLeft + x
                        val broad = hash(gx / if (colored) 5 else 7, gy / if (colored) 5 else 7, if (colored) 73 else 119)
                        val fine = hash(gx, gy, if (colored) 131 else 157)
                        val tooth = if (colored) {
                            // Colored pencil leaves tiny paper gaps and directional, layered pigment.
                            (0.48f + 0.34f * broad + 0.18f * fine).coerceIn(0.12f, 1f)
                        } else {
                            // Charcoal has clumpy powder islands and softer, irregular falloff.
                            val clump = smooth((0.18f + 0.82f * broad - 0.20f) / 0.80f)
                            (0.30f + 0.70f * clump) * (0.72f + 0.28f * fine)
                        }
                        val buildup = if (colored) 0.36f + c * 0.88f else 0.48f + c * 0.92f
                        val a = (alpha.coerceIn(0, 255) * (c * tooth * buildup).coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
                        if (a > 0) pixels[i] = Color.argb(a, red, green, blue)
                    }
                }
                val tile = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
                tile.setPixels(pixels, 0, tw, 0, 0, tw, th)
                canvas.drawBitmap(tile, tileLeft.toFloat(), tileTop.toFloat(), bitmapPaint)
                tile.recycle()
                tileLeft = tileRight
            }
            tileTop = tileBottom
        }
    }
}
