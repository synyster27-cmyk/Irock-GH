package com.memelab.editor.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Stage 5 watercolor wash renderer.
 *
 * Builds a translucent wash from overlapping soft deposits, then accumulates pigment near
 * drying boundaries. A stable document-space paper grain breaks up the wash without relying
 * on per-frame random noise. All scratch buffers are bounded to 192px tiles.
 */
object WatercolorEngine {
    private const val TILE = 192
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private data class Dab(val x: Float, val y: Float, val radius: Float, val pressure: Float, val speed: Float)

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
        fingerDynamics: Boolean,
        pressureSensitivity: Int = 35
    ) {
        if (points.isEmpty() || size < 1f || alpha <= 0) return

        val spacing = max(1f, size * 0.16f)
        val dabs = ArrayList<Dab>()
        fun add(x: Float, y: Float, pressure: Float, speed: Float) {
            val p = pressure.coerceIn(0.35f, 1f)
            val s = if (fingerDynamics) BrushResponseCurves.speed(BrushResponseCurves.Material.WATERCOLOR, speed) else 0f
            val pressureScale = 1f - pressureSensitivity.coerceIn(0, 100) / 100f * (1f - p)
            val widthResponse = if (fingerDynamics) BrushResponseCurves.thickness(BrushResponseCurves.Material.WATERCOLOR, speed) else 1f
            val radius = size * (0.48f + p * 0.055f) * pressureScale * (1f - s * 0.07f) * widthResponse
            dabs.add(Dab(x, y, max(1f, radius), p, s))
        }

        add(points[0].x, points[0].y, pressures.getOrElse(0) { 1f }, speeds.getOrElse(0) { 0f })
        if (points.size > 1) {
            var carry = 0f
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val length = kotlin.math.hypot(dx, dy)
                if (length < 0.001f) continue
                var travelled = 0f
                var remaining = spacing - carry
                while (travelled + remaining <= length) {
                    travelled += remaining
                    val t = (travelled / length).coerceIn(0f, 1f)
                    add(
                        a.x + dx * t, a.y + dy * t,
                        pressures.getOrElse(i - 1) { 1f } * (1f - t) + pressures.getOrElse(i) { 1f } * t,
                        speeds.getOrElse(i - 1) { 0f } * (1f - t) + speeds.getOrElse(i) { 0f } * t
                    )
                    carry = 0f
                    remaining = spacing
                }
                carry += length - travelled
            }
            val last = points.last()
            val finalDab = dabs.lastOrNull()
            if (finalDab == null || kotlin.math.hypot(last.x - finalDab.x, last.y - finalDab.y) > 0.5f) {
                add(last.x, last.y, pressures.getOrElse(pressures.lastIndex) { 1f }, speeds.getOrElse(speeds.lastIndex) { 0f })
            }
        }
        if (dabs.isEmpty()) return

        val extent = dabs.maxOf { it.radius } * 1.08f + 2f
        val left = max(0, floor(dabs.minOf { it.x } - extent).toInt())
        val top = max(0, floor(dabs.minOf { it.y } - extent).toInt())
        val right = min(canvas.width, (dabs.maxOf { it.x } + extent + 1f).toInt())
        val bottom = min(canvas.height, (dabs.maxOf { it.y } + extent + 1f).toInt())
        if (right <= left || bottom <= top) return

        val red = Color.red(color)
        val green = Color.green(color)
        val blue = Color.blue(color)
        var tileTop = top
        while (tileTop < bottom) {
            val tileBottom = min(bottom, tileTop + TILE)
            var tileLeft = left
            while (tileLeft < right) {
                val tileRight = min(right, tileLeft + TILE)
                val tw = tileRight - tileLeft
                val th = tileBottom - tileTop
                val wash = FloatArray(tw * th)
                val pooled = FloatArray(tw * th)

                for (dab in dabs) {
                    val reach = dab.radius * 1.08f
                    if (dab.x + reach < tileLeft || dab.x - reach >= tileRight ||
                        dab.y + reach < tileTop || dab.y - reach >= tileBottom) continue
                    val x0 = max(tileLeft, floor(dab.x - reach).toInt())
                    val x1 = min(tileRight - 1, (dab.x + reach).toInt())
                    val y0 = max(tileTop, floor(dab.y - reach).toInt())
                    val y1 = min(tileBottom - 1, (dab.y + reach).toInt())
                    for (y in y0..y1) {
                        val row = (y - tileTop) * tw
                        val dy = y + 0.5f - dab.y
                        for (x in x0..x1) {
                            val dx = x + 0.5f - dab.x
                            val r = sqrt(dx * dx + dy * dy) / dab.radius
                            if (r >= 1.08f) continue

                            // Broad transparent body, with a soft tide-line near the perimeter.
                            val body = 1f - smooth((r - 0.18f) / 0.82f)
                            val tide = smooth((r - 0.66f) / 0.34f) * (1f - smooth((r - 0.96f) / 0.12f))
                            val paper = 0.84f + 0.16f * hash(x / 3, y / 3, 307)
                            val speedFactor = 1f - dab.speed * 0.18f
                            val materialOpacity = if (fingerDynamics) BrushResponseCurves.opacityFromShapedSpeed(BrushResponseCurves.Material.WATERCOLOR, dab.speed) else 1f
                            val deposit = (body * paper * speedFactor * (0.075f + dab.pressure * 0.035f) * materialOpacity).coerceIn(0f, 0.22f)
                            val edgeDeposit = (tide * paper * (0.035f + dab.pressure * 0.025f)).coerceIn(0f, 0.10f)
                            val index = row + x - tileLeft
                            wash[index] = 1f - (1f - wash[index]) * (1f - deposit)
                            pooled[index] = 1f - (1f - pooled[index]) * (1f - edgeDeposit)
                        }
                    }
                }

                val pixels = IntArray(tw * th)
                for (i in wash.indices) {
                    val body = wash[i]
                    val rim = pooled[i]
                    if (body + rim <= 0.002f) continue
                    // A watercolor edge is more saturated than its center, but remains translucent.
                    val pigment = (body * 0.72f + rim * 1.65f).coerceIn(0f, 0.88f)
                    val a = (alpha.coerceIn(0, 255) * pigment).toInt().coerceIn(0, 255)
                    if (a > 0) pixels[i] = Color.argb(a, red, green, blue)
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
