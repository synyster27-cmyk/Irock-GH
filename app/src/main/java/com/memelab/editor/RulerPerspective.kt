package com.memelab.editor

import android.graphics.Matrix
import android.graphics.PointF
import kotlin.math.*

/**
 * Geometry of the Perspective Array ruler: an open box ("room") seen in real perspective.
 *
 * The box spans [-1,1]^3 scaled by the ruler's radius. The camera looks along +z from in front of the opening;
 * the front wall is left open, so the five inner faces (back wall, floor, ceiling, left, right) show their grids.
 * Division X/Y/Z subdivide the box along each axis. Phase shifts every second row of cells sideways by a
 * percentage of one cell (brick pattern). The "initial position" picks 1-, 2- or 3-point perspective by turning
 * the box (yaw / pitch) before projecting; the ruler's rotation is a screen-space roll.
 */
class PerspectiveBox(private val t: RulerTransform, private val state: RulerState) {
    class Face(val axis: Int, val sign: Int, val nu: Int, val nv: Int)

    private val yaw = Math.toRadians(if (state.perspectiveMode >= 1) 36.0 else 0.0)
    private val pitch = Math.toRadians(if (state.perspectiveMode >= 2) 28.0 else 0.0)
    private val roll = Math.toRadians(t.rotation.toDouble())
    private val camDist = 2.7f
    private val half = t.radiusX.coerceAtLeast(10f)

    private fun rotate(x: Float, y: Float, z: Float): FloatArray {
        val cy = cos(yaw).toFloat(); val sy = sin(yaw).toFloat()
        val cp = cos(pitch).toFloat(); val sp = sin(pitch).toFloat()
        val x1 = x * cy + z * sy; val z1 = -x * sy + z * cy
        val y2 = y * cp - z1 * sp; val z2 = y * sp + z1 * cp
        return floatArrayOf(x1, y2, z2)
    }

    /** Box coordinates -> document pixels. */
    fun project(x: Float, y: Float, z: Float): PointF {
        val r = rotate(x, y, z)
        val depth = (r[2] + camDist).coerceAtLeast(0.05f)
        val k = (camDist - 1f) / depth * half
        val px = r[0] * k; val py = r[1] * k
        val c = cos(roll).toFloat(); val s = sin(roll).toFloat()
        return PointF(t.centerX + px * c - py * s, t.centerY + px * s + py * c)
    }

    private fun facePoint(face: Face, u: Float, v: Float): PointF = when (face.axis) {
        0 -> project(face.sign.toFloat(), u, v)
        1 -> project(u, face.sign.toFloat(), v)
        else -> project(u, v, face.sign.toFloat())
    }

    /** Inner faces that face the camera (the open front wall and the faces looking away are skipped). */
    fun visibleFaces(): List<Face> {
        val dx = state.divisionX; val dy = state.divisionY; val dz = state.divisionZ
        val all = listOf(
            Face(0, -1, dy, dz), Face(0, 1, dy, dz),
            Face(1, -1, dx, dz), Face(1, 1, dx, dz),
            Face(2, 1, dx, dy)
        )
        return all.filter { f ->
            val n = FloatArray(3).also { it[f.axis] = f.sign.toFloat() }
            val nr = rotate(n[0], n[1], n[2])
            val cr = rotate(n[0], n[1], n[2]) // face centre equals its normal for a [-1,1] box
            val toCam = floatArrayOf(0f - cr[0], 0f - cr[1], -camDist - cr[2])
            nr[0] * toCam[0] + nr[1] * toCam[1] + nr[2] * toCam[2] < 0f
        }
    }

    private fun shift(face: Face, j: Int) = if (j % 2 == 1) state.phase / 100f * 2f / face.nu else 0f

    /** Eight floats: the four corners of cell (i, j) in document pixels. */
    fun cellQuad(face: Face, i: Int, j: Int): FloatArray {
        val u0 = -1f + 2f * i / face.nu + shift(face, j); val u1 = u0 + 2f / face.nu
        val v0 = -1f + 2f * j / face.nv; val v1 = -1f + 2f * (j + 1) / face.nv
        val p = listOf(facePoint(face, u0, v0), facePoint(face, u1, v0), facePoint(face, u1, v1), facePoint(face, u0, v1))
        return floatArrayOf(p[0].x, p[0].y, p[1].x, p[1].y, p[2].x, p[2].y, p[3].x, p[3].y)
    }

    fun faceOutline(face: Face): FloatArray {
        val p = listOf(facePoint(face, -1f, -1f), facePoint(face, 1f, -1f), facePoint(face, 1f, 1f), facePoint(face, -1f, 1f))
        return floatArrayOf(p[0].x, p[0].y, p[1].x, p[1].y, p[2].x, p[2].y, p[3].x, p[3].y)
    }

    /** Front-wall corner used as the size handle (top right of the opening). */
    fun sizeHandle(): PointF = project(1f, -1f, -1f)

    private fun inQuad(q: FloatArray, px: Float, py: Float): Boolean {
        var pos = false; var neg = false
        for (k in 0 until 4) {
            val ax = q[k * 2]; val ay = q[k * 2 + 1]
            val bx = q[((k + 1) % 4) * 2]; val by = q[((k + 1) % 4) * 2 + 1]
            val cross = (bx - ax) * (py - ay) - (by - ay) * (px - ax)
            if (cross > 0f) pos = true else if (cross < 0f) neg = true
        }
        return !(pos && neg)
    }

    /** Face and cell that contain [p], or null when it lies outside every grid. */
    fun cellAt(p: PointF): Triple<Face, Int, Int>? {
        for (face in visibleFaces()) {
            for (j in 0 until face.nv) for (i in 0 until face.nu) {
                if (inQuad(cellQuad(face, i, j), p.x, p.y)) return Triple(face, i, j)
            }
        }
        return null
    }
}

/** Identity first, then one projective copy per other cell of the face the stroke started on (nearest 64 cells). */
fun perspectiveTransforms(state: RulerState): List<RulerSymmetryTransform> {
    val identity = RulerSymmetryTransform(1f, 0f, 0f, 1f, 0f, 0f)
    val anchor = state.symmetryAnchor ?: return listOf(identity)
    val box = PerspectiveBox(state.symmetryTransform, state)
    val (face, i0, j0) = box.cellAt(anchor) ?: return listOf(identity)
    val src = box.cellQuad(face, i0, j0)
    val cells = ArrayList<Triple<Int, Int, Float>>()
    for (j in 0 until face.nv) for (i in 0 until face.nu) {
        if (i == i0 && j == j0) continue
        val q = box.cellQuad(face, i, j)
        val d = hypot((q[0] + q[4]) / 2f - (src[0] + src[4]) / 2f, (q[1] + q[5]) / 2f - (src[1] + src[5]) / 2f)
        cells += Triple(i, j, d)
    }
    val out = ArrayList<RulerSymmetryTransform>()
    out += identity
    val m = Matrix(); val v = FloatArray(9)
    cells.sortedBy { it.third }.take(64).forEach { (i, j, _) ->
        if (m.setPolyToPoly(src, 0, box.cellQuad(face, i, j), 0, 4)) {
            m.getValues(v)
            out += RulerSymmetryTransform(v[0], v[3], v[1], v[4], v[2], v[5], v.copyOf())
        }
    }
    return out
}
