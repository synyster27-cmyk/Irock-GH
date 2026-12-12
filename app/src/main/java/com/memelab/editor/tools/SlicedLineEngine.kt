package com.memelab.editor.tools

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * "Sliced Line" (ibis Paint X style): a stroke that tapers to a point at both ends and is built from many
 * thin bristle streaks running along the stroke. Streaks start/stop at different places and have small dry
 * breaks, which gives the frayed, sliced look. Rendered once when the stroke is committed.
 */
object SlicedLineEngine {
    private fun smooth(t: Float): Float { val c = t.coerceIn(0f, 1f); return c * c * (3f - 2f * c) }

    fun draw(
        canvas: Canvas, input: List<PointF>, pressures: List<Float>,
        size: Float, color: Int, alpha: Int, pressureThicknessPct: Int
    ) {
        if (input.size < 2 || size < 1f) return
        val step = max(1f, size * 0.12f)

        // 1) Resample the raw touch points at an even arc-length step.
        val px = ArrayList<Float>(); val py = ArrayList<Float>(); val pr = ArrayList<Float>()
        px.add(input[0].x); py.add(input[0].y); pr.add(pressures.getOrElse(0) { 1f })
        var acc = 0f
        for (i in 1 until input.size) {
            var ax = input[i - 1].x; var ay = input[i - 1].y
            val bx = input[i].x; val by = input[i].y
            val prs = pressures.getOrElse(i) { 1f }
            var d = hypot(bx - ax, by - ay)
            while (acc + d >= step && d > 0f) {
                val t = (step - acc) / d
                ax += (bx - ax) * t; ay += (by - ay) * t
                px.add(ax); py.add(ay); pr.add(prs)
                d = hypot(bx - ax, by - ay); acc = 0f
            }
            acc += d
        }
        px.add(input.last().x); py.add(input.last().y); pr.add(pressures.getOrElse(input.size - 1) { 1f })
        val n = px.size
        if (n < 2) return
        val len = step * (n - 1)

        // 2) Smooth the centre line (moving average) and compute normals.
        val win = max(1, (size * 0.5f / step).toInt())
        val sx = FloatArray(n); val sy = FloatArray(n)
        for (i in 0 until n) {
            val lo = max(0, i - win); val hi = min(n - 1, i + win)
            var tx = 0f; var ty = 0f
            for (k in lo..hi) { tx += px[k]; ty += py[k] }
            sx[i] = tx / (hi - lo + 1); sy[i] = ty / (hi - lo + 1)
        }
        sx[0] = px[0]; sy[0] = py[0]; sx[n - 1] = px[n - 1]; sy[n - 1] = py[n - 1]
        val nx = FloatArray(n); val ny = FloatArray(n)
        for (i in 0 until n) {
            val a = max(0, i - 2); val b = min(n - 1, i + 2)
            val dx = sx[b] - sx[a]; val dy = sy[b] - sy[a]
            val l = hypot(dx, dy).let { if (it < 1e-4f) 1f else it }
            nx[i] = -dy / l; ny[i] = dx / l
        }

        // 3) Width envelope: pointed start, full body, longer taper at the end; pressure scales it.
        val tl = min(len * 0.5f, size * 7f)
        val sens = pressureThicknessPct / 100f
        fun width(i: Int): Float {
            val s = i * step
            val head = if (tl > 0f) 0.12f + 0.88f * smooth(s / tl) else 1f
            val tail = if (tl > 0f) 0.12f + 0.88f * smooth((len - s) / (tl * 1.3f)) else 1f
            val press = 1f - sens * (1f - pr[i].coerceIn(0f, 1f))
            return size * head * tail * press
        }

        // 4) Bristle streaks. Seed from the stroke start so a stroke always renders identically.
        val rnd = Random((input[0].x * 31f + input[0].y * 17f).toInt())
        val k = min(48, max(10, (size * 1.3f).toInt()))
        val spacing = size / k
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = color
        }
        val path = Path()
        for (s in 0 until k) {
            val u = ((s + rnd.nextFloat() * 0.8f) / k) * 2f - 1f
            val sw = spacing * (1.7f + rnd.nextFloat() * 1.5f)
            val al = 0.5f + 0.5f * sqrt(rnd.nextFloat())
            val r0 = rnd.nextFloat(); val r1 = rnd.nextFloat()
            val a0 = (n * 0.18f * r0 * r0).toInt()
            val b0 = n - 1 - (n * 0.30f * r1 * r1).toInt()
            val ph = rnd.nextFloat() * 6.28f; val fr = 0.02f + rnd.nextFloat() * 0.05f
            var i = a0
            while (i < b0) {
                val run = rnd.nextInt((8f / step).toInt() + 2, (70f / step).toInt() + 3)
                val gap = rnd.nextFloat() < 0.12f * (0.4f + abs(u))
                val j = min(b0, i + run)
                if (!gap && j > i) {
                    val ra = al * (0.75f + 0.25f * rnd.nextFloat())
                    path.rewind()
                    for (q in i..j) {
                        val uu = u + 0.06f * sin(q * step * fr + ph)
                        val w = width(q) * 0.5f
                        val x = sx[q] + nx[q] * uu * w; val y = sy[q] + ny[q] * uu * w
                        if (q == i) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    paint.strokeWidth = max(0.8f, sw * (0.5f + 0.5f * sqrt(width((i + j) / 2) / size)))
                    paint.alpha = (alpha * ra).toInt().coerceIn(0, 255)
                    canvas.drawPath(path, paint)
                }
                i = j
            }
        }
    }
}
