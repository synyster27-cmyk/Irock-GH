package com.memelab.editor.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Stage 4 marker-ink deposition. Broad nib stamps overlap into a continuous translucent
 * stroke; repeated passes build ink density. Work is clipped to small tiles to bound scratch
 * memory on large documents.
 */
object MarkerEngine {
    enum class Kind { FELT_MARKER, BLURRING_MARKER }

    private const val TILE = 192
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private data class Stamp(
        val x: Float, val y: Float, val halfWidth: Float, val halfHeight: Float,
        val angle: Float, val pressure: Float, val speed: Float
    )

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
        pressureSensitivity: Int = 35
    ) {
        if (points.isEmpty() || size < 1f || alpha <= 0) return
        val spacing = max(1f, size * 0.18f)
        val stamps = ArrayList<Stamp>()

        fun addStamp(x: Float, y: Float, angle: Float, pressure: Float, speed: Float) {
            val p = pressure.coerceIn(0.35f, 1f)
            val s = if (fingerDynamics) BrushResponseCurves.speed(BrushResponseCurves.Material.MARKER, speed) else 0f
            val pressureFactor = 1f - pressureSensitivity.coerceIn(0, 100) / 100f * (1f - p)
            val materialWidth = if (fingerDynamics) BrushResponseCurves.thickness(BrushResponseCurves.Material.MARKER, speed) else 1f
            val widthFactor = (0.94f + p * 0.12f) * (1f - s * 0.10f) * materialWidth
            val width = size * 0.53f * widthFactor * pressureFactor
            val height = size * if (kind == Kind.FELT_MARKER) 0.31f else 0.39f
            stamps.add(Stamp(x, y, max(0.5f, width), max(0.5f, height), angle, p, s))
        }

        if (points.size == 1) {
            addStamp(points[0].x, points[0].y, 0f, pressures.getOrElse(0) { 1f }, speeds.getOrElse(0) { 0f })
        } else {
            var carry = 0f
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val length = kotlin.math.hypot(dx, dy)
                if (length < 0.001f) continue
                val angle = atan2(dy, dx)
                var travelled = 0f
                var remaining = spacing - carry
                while (travelled + remaining <= length) {
                    travelled += remaining
                    val t = (travelled / length).coerceIn(0f, 1f)
                    addStamp(
                        a.x + dx * t, a.y + dy * t, angle,
                        pressures.getOrElse(i - 1) { 1f } * (1f - t) + pressures.getOrElse(i) { 1f } * t,
                        speeds.getOrElse(i - 1) { 0f } * (1f - t) + speeds.getOrElse(i) { 0f } * t
                    )
                    carry = 0f
                    remaining = spacing
                }
                carry += length - travelled
            }
            val last = points.last()
            val prev = points[points.lastIndex - 1]
            val angle = atan2(last.y - prev.y, last.x - prev.x)
            val lastStamp = stamps.lastOrNull()
            if (lastStamp == null || kotlin.math.hypot(last.x - lastStamp.x, last.y - lastStamp.y) > 0.5f) {
                addStamp(last.x, last.y, angle, pressures.getOrElse(pressures.lastIndex) { 1f }, speeds.getOrElse(speeds.lastIndex) { 0f })
            }
        }
        if (stamps.isEmpty()) return

        val extent = stamps.maxOf { max(it.halfWidth, it.halfHeight) } * 1.12f + 2f
        val left = max(0, floor(stamps.minOf { it.x } - extent).toInt())
        val top = max(0, floor(stamps.minOf { it.y } - extent).toInt())
        val right = min(canvas.width, (stamps.maxOf { it.x } + extent + 1f).toInt())
        val bottom = min(canvas.height, (stamps.maxOf { it.y } + extent + 1f).toInt())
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
                val ink = FloatArray(tw * th)

                for (stamp in stamps) {
                    val reach = max(stamp.halfWidth, stamp.halfHeight) * 1.12f
                    if (stamp.x + reach < tileLeft || stamp.x - reach >= tileRight ||
                        stamp.y + reach < tileTop || stamp.y - reach >= tileBottom) continue
                    val x0 = max(tileLeft, floor(stamp.x - reach).toInt())
                    val x1 = min(tileRight - 1, (stamp.x + reach).toInt())
                    val y0 = max(tileTop, floor(stamp.y - reach).toInt())
                    val y1 = min(tileBottom - 1, (stamp.y + reach).toInt())
                    val ca = cos(stamp.angle)
                    val sa = sin(stamp.angle)
                    for (y in y0..y1) {
                        val row = (y - tileTop) * tw
                        val dy = y + 0.5f - stamp.y
                        for (x in x0..x1) {
                            val dx = x + 0.5f - stamp.x
                            // The broad nib is an elongated capsule-like ellipse aligned to movement.
                            val along = dx * ca + dy * sa
                            val across = -dx * sa + dy * ca
                            val nx = along / stamp.halfWidth
                            val ny = across / stamp.halfHeight
                            val r = sqrt(nx * nx + ny * ny)
                            if (r >= 1.12f) continue
                            val edge = if (kind == Kind.FELT_MARKER) {
                                1f - smooth((r - 0.82f) / 0.30f)
                            } else {
                                1f - smooth((r - 0.62f) / 0.50f)
                            }
                            val grain = 0.94f + 0.06f * hash(x / 3, y / 3, if (kind == Kind.FELT_MARKER) 211 else 223)
                            val materialOpacity = if (fingerDynamics) BrushResponseCurves.opacityFromShapedSpeed(BrushResponseCurves.Material.MARKER, stamp.speed) else 1f
                            val deposit = (edge * grain * (if (kind == Kind.FELT_MARKER) 0.20f else 0.15f) *
                                (0.88f + stamp.pressure * 0.12f) * (1f - stamp.speed * 0.08f) * materialOpacity).coerceIn(0f, 0.7f)
                            val index = row + x - tileLeft
                            ink[index] = 1f - (1f - ink[index]) * (1f - deposit)
                        }
                    }
                }

                val pixels = IntArray(tw * th)
                for (i in ink.indices) {
                    val coverage = ink[i]
                    if (coverage <= 0.002f) continue
                    // Marker ink stays translucent on the first pass, then darkens naturally
                    // where the user retraces or crosses an existing segment.
                    val buildup = if (kind == Kind.FELT_MARKER) 0.62f + coverage * 0.72f else 0.48f + coverage * 0.82f
                    val a = (alpha.coerceIn(0, 255) * coverage * buildup).toInt().coerceIn(0, 255)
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
