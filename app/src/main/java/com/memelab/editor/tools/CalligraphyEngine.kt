package com.memelab.editor.tools

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Broad-edge (chisel) calligraphy nib.
 *
 * A real calligraphy pen is a flat nib held at a fixed angle. The line it leaves is thick when the hand moves
 * across the nib's width and falls to a hairline when the hand moves along it. That thick/thin contrast comes
 * from the nib's shape and the direction of travel, not from pressure, which is why a round or constant-width
 * brush can never look like calligraphy.
 *
 * The nib is a thin rectangle (length = nib width, thickness = hairline) that keeps one fixed angle. The shape it
 * sweeps between two samples is the convex hull of the nib at both positions; the hulls are unioned into one path
 * and filled once, so translucent strokes do not darken where segments overlap.
 */
object CalligraphyEngine {
    /** Classic italic-hand nib angle, in degrees, measured counter-clockwise from horizontal. */
    const val DEFAULT_NIB_ANGLE_DEG = 40f

    fun draw(
        canvas: Canvas,
        points: List<PointF>,
        pressures: List<Float>,
        speeds: List<Float>,
        size: Float,
        color: Int,
        alpha: Int,
        pressureSensitivity: Int,
        fingerDynamics: Boolean,
        nibAngleDeg: Float = DEFAULT_NIB_ANGLE_DEG
    ) {
        if (points.isEmpty() || size <= 0f || alpha <= 0) return

        val nibLength = size * 1.5f
        val nibThickness = max(1.0f, nibLength * 0.075f)          // the hairline: width of the nib's thin edge
        val rad = nibAngleDeg.toDouble() * PI / 180.0
        val ux = cos(rad).toFloat(); val uy = -sin(rad).toFloat() // along the nib's broad edge (screen y points down)
        val vx = -uy; val vy = ux                                  // across the nib (its thickness)
        val sens = pressureSensitivity.coerceIn(0, 100) / 100f

        // Width of the nib at a sample: only a gentle response, as a real broad nib hardly changes with pressure.
        fun nibWidthAt(index: Float): Float {
            val i0 = index.toInt().coerceIn(0, points.lastIndex)
            val i1 = (i0 + 1).coerceAtMost(points.lastIndex)
            val t = index - i0
            val p = (pressures.getOrElse(i0) { 1f } * (1f - t) + pressures.getOrElse(i1) { 1f } * t).coerceIn(0f, 1f)
            val s = (speeds.getOrElse(i0) { 0f } * (1f - t) + speeds.getOrElse(i1) { 0f } * t).coerceIn(0f, 1f)
            val factor = if (fingerDynamics) 1f - 0.22f * s else 1f - 0.35f * sens * (1f - p)
            return nibLength * factor.coerceIn(0.55f, 1f)
        }

        // Dense, smooth samples (Catmull-Rom through the input) so curves are round, not faceted.
        val step = max(0.7f, size * 0.06f)
        val xs = ArrayList<Float>(); val ys = ArrayList<Float>(); val ws = ArrayList<Float>()
        fun add(x: Float, y: Float, idx: Float) { xs.add(x); ys.add(y); ws.add(nibWidthAt(idx)) }
        if (points.size == 1) {
            add(points[0].x, points[0].y, 0f)
        } else {
            fun pt(i: Int) = points[i.coerceIn(0, points.lastIndex)]
            for (i in 0 until points.lastIndex) {
                val p0 = pt(i - 1); val p1 = pt(i); val p2 = pt(i + 1); val p3 = pt(i + 2)
                val segLen = hypot(p2.x - p1.x, p2.y - p1.y)
                val n = (segLen / step).toInt().coerceIn(1, 64)
                for (k in 0 until n) {
                    val t = k / n.toFloat(); val t2 = t * t; val t3 = t2 * t
                    val x = 0.5f * ((2f * p1.x) + (-p0.x + p2.x) * t + (2f * p0.x - 5f * p1.x + 4f * p2.x - p3.x) * t2 + (-p0.x + 3f * p1.x - 3f * p2.x + p3.x) * t3)
                    val y = 0.5f * ((2f * p1.y) + (-p0.y + p2.y) * t + (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * t2 + (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * t3)
                    add(x, y, i + t)
                }
            }
            add(points.last().x, points.last().y, points.lastIndex.toFloat())
        }

        // Nib corners at sample i: 4 points (two ends of the broad edge, each offset by half the thickness).
        fun corners(i: Int, out: FloatArray, offset: Int) {
            val hl = ws[i] / 2f; val ht = nibThickness / 2f
            var o = offset
            for (sl in intArrayOf(-1, 1)) for (st in intArrayOf(-1, 1)) {
                out[o++] = xs[i] + ux * hl * sl + vx * ht * st
                out[o++] = ys[i] + uy * hl * sl + vy * ht * st
            }
        }

        val path = Path().apply { fillType = Path.FillType.WINDING }
        val buf = FloatArray(16)
        fun addHull(count: Int) {
            // Monotone-chain convex hull of `count` points in buf (x,y pairs); appended as one closed, consistently wound contour.
            val idx = (0 until count).sortedWith(compareBy({ buf[it * 2] }, { buf[it * 2 + 1] }))
            fun cross(o: Int, a: Int, b: Int) = (buf[a * 2] - buf[o * 2]) * (buf[b * 2 + 1] - buf[o * 2 + 1]) - (buf[a * 2 + 1] - buf[o * 2 + 1]) * (buf[b * 2] - buf[o * 2])
            val hull = ArrayList<Int>()
            for (i in idx) { while (hull.size >= 2 && cross(hull[hull.size - 2], hull[hull.size - 1], i) <= 0f) hull.removeAt(hull.lastIndex); hull.add(i) }
            val lower = hull.size + 1
            for (i in idx.reversed().drop(1)) { while (hull.size >= lower && cross(hull[hull.size - 2], hull[hull.size - 1], i) <= 0f) hull.removeAt(hull.lastIndex); hull.add(i) }
            if (hull.size > 1) hull.removeAt(hull.lastIndex)
            if (hull.size < 3) return
            path.moveTo(buf[hull[0] * 2], buf[hull[0] * 2 + 1])
            for (k in 1 until hull.size) path.lineTo(buf[hull[k] * 2], buf[hull[k] * 2 + 1])
            path.close()
        }

        if (xs.size == 1) {
            corners(0, buf, 0); addHull(4)
        } else {
            for (i in 1 until xs.size) {
                corners(i - 1, buf, 0); corners(i, buf, 8)
                addHull(8)
            }
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
            this.alpha = alpha.coerceIn(0, 255)
        }
        canvas.drawPath(path, paint)
    }
}
