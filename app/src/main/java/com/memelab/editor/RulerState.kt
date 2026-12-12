package com.memelab.editor

import android.graphics.PointF
import kotlin.math.*

data class RulerTransform(var centerX: Float = 0f, var centerY: Float = 0f, var radiusX: Float = 180f, var radiusY: Float = 120f, var rotation: Float = 0f)

/** Shared ruler configuration. Coordinates in rulerTransform are document pixels. */
class RulerState {
    companion object { val TYPES = listOf("OFF", "Straight", "Circular", "Elliptical", "Radial", "Mirror", "Kaleidoscope", "Array") }
    var activeRuler: String = "OFF"; set(value) { field = value.takeIf { it in TYPES } ?: "OFF" }
    val rulerTransform = RulerTransform()
    var kaleidoscopeDivisions: Int = 6; set(value) { field = value.coerceIn(2, 24) }
    var arrayDivisions: Int = 4; set(value) { field = value.coerceIn(2, 24) }
    var arrayRows: Int = 4; set(value) { field = value.coerceIn(2, 24) }
    var mirrorPhase: Float = 0f; set(value) { field = value.coerceIn(-180f, 180f) }
    var rulerColor: Int = 0xFFFF2020.toInt()
    var symmetryRulerColor: Int = 0xFF1599F5.toInt()
    var isGuideLocked: Boolean = false
    var isGuideVisible: Boolean = true
    var isPopoverOpen: Boolean = false; internal set
}

/** Snap a document-space point to the active guide. Returns the input unchanged for OFF. */
fun snapPointToRuler(point: PointF, state: RulerState): PointF {
    val t = state.rulerTransform
    val dx = point.x - t.centerX; val dy = point.y - t.centerY
    val a = Math.toRadians(t.rotation.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
    val lx = dx*c + dy*s; val ly = -dx*s + dy*c
    val snapped = when (state.activeRuler) {
        "Straight" -> PointF(lx, 0f)
        "Circular" -> { val angle = atan2(ly, lx); PointF(cos(angle)*t.radiusX, sin(angle)*t.radiusX) }
        "Elliptical" -> { val angle = atan2(ly/t.radiusY.coerceAtLeast(1f), lx/t.radiusX.coerceAtLeast(1f)); PointF(cos(angle)*t.radiusX, sin(angle)*t.radiusY) }
        "Radial" -> { val angle = atan2(ly, lx); val step = (2.0*PI/12.0); val snappedAngle = round(angle/step)*step; val r = hypot(lx,ly); PointF(cos(snappedAngle).toFloat()*r, sin(snappedAngle).toFloat()*r) }
        "Mirror" -> PointF(lx, 0f)
        else -> return PointF(point.x, point.y)
    }
    return PointF(t.centerX + snapped.x*c - snapped.y*s, t.centerY + snapped.x*s + snapped.y*c)
}

/** Affine document-space transform around rulerTransform.centerX/centerY.
 * x' = a*x + c*y + tx; y' = b*x + d*y + ty.
 */
data class RulerSymmetryTransform(
    val a: Float, val b: Float, val c: Float, val d: Float,
    val translateX: Float, val translateY: Float
) {
    fun map(point: PointF): PointF = PointF(
        a * point.x + c * point.y + translateX,
        b * point.x + d * point.y + translateY
    )
}

/**
 * Returns every symmetry copy, including the identity transform.
 * Kaleidoscope produces rotational copies AND a reflected copy in each sector,
 * which is the mirrored-wedge behavior expected from a kaleidoscope ruler.
 */
fun getRulerSymmetryTransforms(state: RulerState): List<RulerSymmetryTransform> {
    val centerX = state.rulerTransform.centerX
    val centerY = state.rulerTransform.centerY

    fun aroundCenter(a: Double, b: Double, c: Double, d: Double) = RulerSymmetryTransform(
        a.toFloat(), b.toFloat(), c.toFloat(), d.toFloat(),
        (centerX - a * centerX - c * centerY).toFloat(),
        (centerY - b * centerX - d * centerY).toFloat()
    )

    fun multiply(
        leftA: Double, leftB: Double, leftC: Double, leftD: Double,
        rightA: Double, rightB: Double, rightC: Double, rightD: Double
    ): DoubleArray = doubleArrayOf(
        leftA * rightA + leftC * rightB,
        leftB * rightA + leftD * rightB,
        leftA * rightC + leftC * rightD,
        leftB * rightC + leftD * rightD
    )

    val identity = aroundCenter(1.0, 0.0, 0.0, 1.0)
    return when (state.activeRuler) {
        "Mirror" -> {
            val angle = Math.toRadians((state.rulerTransform.rotation + state.mirrorPhase).toDouble())
            val cos2 = cos(2.0 * angle)
            val sin2 = sin(2.0 * angle)
            listOf(identity, aroundCenter(cos2, sin2, sin2, -cos2))
        }
        "Kaleidoscope" -> {
            val baseAngle = Math.toRadians(state.rulerTransform.rotation.toDouble())
            val fA = cos(2.0 * baseAngle)
            val fB = sin(2.0 * baseAngle)
            val fC = sin(2.0 * baseAngle)
            val fD = -cos(2.0 * baseAngle)
            val result = ArrayList<RulerSymmetryTransform>()
            val divisions = state.kaleidoscopeDivisions.coerceIn(2, 24)
            for (index in 0 until divisions) {
                val angle = 2.0 * PI * index / divisions
                val cosA = cos(angle)
                val sinA = sin(angle)
                // Rotated copy for this sector.
                val rotation = multiply(cosA, sinA, -sinA, cosA, 1.0, 0.0, 0.0, 1.0)
                result += aroundCenter(rotation[0], rotation[1], rotation[2], rotation[3])
                // Reflection across the sector's radial boundary, then rotate it
                // into this sector. This supplies the missing mirrored half-sector.
                val reflected = multiply(cosA, sinA, -sinA, cosA, fA, fB, fC, fD)
                result += aroundCenter(reflected[0], reflected[1], reflected[2], reflected[3])
            }
            result
        }
        else -> listOf(identity)
    }
}

/** Returns the original point plus all Mirror/Kaleidoscope symmetry copies. */
fun getMirroredPoints(point: PointF, state: RulerState): List<PointF> =
    getRulerSymmetryTransforms(state).map { it.map(point) }
