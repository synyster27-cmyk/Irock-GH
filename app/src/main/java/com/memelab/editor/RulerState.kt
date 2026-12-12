package com.memelab.editor

import android.graphics.PointF
import kotlin.math.*

/** One ruler. Zero centre/radii mean "not laid out yet"; [RulerState.ensureLayout] fills them from the document size. */
data class RulerTransform(var centerX: Float = 0f, var centerY: Float = 0f, var radiusX: Float = 0f, var radiusY: Float = 0f, var rotation: Float = 0f)

/** Shared ruler configuration. Coordinates in rulerTransform are document pixels. */
class RulerState {
    companion object {
        val TYPES = listOf("OFF", "Straight", "Circular", "Elliptical", "Radial", "Mirror", "Quad", "Kaleidoscope", "Array", "Perspective")
        /** Guide rulers that can exist several times (Add / Select / Delete menu). */
        val LINE_TYPES = listOf("Straight", "Circular", "Elliptical", "Radial")
        const val RADIAL_LINES = 32
        fun displayName(type: String) = when (type) {
            "Quad" -> "Quad Mirror"; "Perspective" -> "Perspective Array"; else -> type
        }
    }

    private val lists = HashMap<String, MutableList<RulerTransform>>()
    private val selected = HashMap<String, Int>()
    private val fallback = RulerTransform()
    private var docW = 0
    private var docH = 0

    var activeRuler: String = "OFF"
        set(value) {
            field = value.takeIf { it in TYPES } ?: "OFF"
            if (field != "OFF") ensureRuler(field)
        }

    /** The selected ruler of the active type (a shared fallback while OFF). */
    val rulerTransform: RulerTransform get() = current(activeRuler) ?: fallback

    var kaleidoscopeDivisions: Int = 36; set(value) { field = value.coerceIn(2, 120) }
    var kaleidoscopePhase: Float = 0f; set(value) { field = value.coerceIn(-180f, 180f) }
    var radialDivision: Int = 36; set(value) { field = value.coerceIn(2, 120) }
    var radialPhase: Float = 0f; set(value) { field = value.coerceIn(-100f, 300f) }
    var arrayDivisions: Int = 3; set(value) { field = value.coerceIn(1, 24) }
    var arrayRows: Int = 3; set(value) { field = value.coerceIn(1, 24) }
    var arrayOriginX: Int = 1; set(value) { field = value.coerceIn(0, 2) }
    var arrayOriginY: Int = 1; set(value) { field = value.coerceIn(0, 2) }
    var mirrorPhase: Float = 0f; set(value) { field = value.coerceIn(-180f, 180f) }
    var divisionX: Int = 3; set(value) { field = value.coerceIn(1, 10) }
    var divisionY: Int = 3; set(value) { field = value.coerceIn(1, 10) }
    var divisionZ: Int = 3; set(value) { field = value.coerceIn(1, 10) }
    /** Row shift for the Perspective Array, percent of one cell. */
    var phase: Float = 0f; set(value) { field = value.coerceIn(-100f, 300f) }
    /** 0 = 1-point, 1 = 2-point, 2 = 3-point perspective. */
    var perspectiveMode: Int = 0; set(value) { field = value.coerceIn(0, 2) }
    /** Where the current stroke started (document pixels); picks the source cell of the Perspective Array. */
    var perspectiveAnchor: PointF? = null
    var rulerColor: Int = 0xFFFF0000.toInt()
    var symmetryRulerColor: Int = 0xFF0099FF.toInt()
    var isGuideLocked: Boolean = false
    var isGuideVisible: Boolean = true
    var isPopoverOpen: Boolean = false; internal set

    fun docWidthForArray(): Int = docW.coerceAtLeast(1)
    fun docHeightForArray(): Int = docH.coerceAtLeast(1)

    fun rulersOf(type: String): MutableList<RulerTransform> = lists.getOrPut(type) { mutableListOf() }
    fun selectedIndex(type: String): Int = (selected[type] ?: 0).coerceIn(0, (rulersOf(type).size - 1).coerceAtLeast(0))
    fun current(type: String): RulerTransform? = rulersOf(type).getOrNull(selectedIndex(type))
    fun selectRuler(type: String, index: Int) { if (index in rulersOf(type).indices) selected[type] = index }

    fun ensureRuler(type: String) { if (rulersOf(type).isEmpty()) addRuler(type) }

    /** Adds a ruler of [type], selects it and returns its index. */
    fun addRuler(type: String): Int {
        val list = rulersOf(type)
        list.add(RulerTransform())
        selected[type] = list.lastIndex
        ensureLayout(docW, docH)
        return list.lastIndex
    }

    /** Selects the next ruler of [type] (wraps around). Returns the new index. */
    fun selectNext(type: String): Int {
        val n = rulersOf(type).size
        if (n == 0) return -1
        val next = (selectedIndex(type) + 1) % n
        selected[type] = next
        return next
    }

    /** Deletes the selected ruler of [type]. Returns how many remain. */
    fun deleteSelected(type: String): Int {
        val list = rulersOf(type)
        if (list.isEmpty()) return 0
        list.removeAt(selectedIndex(type))
        selected[type] = (selected[type] ?: 0).coerceIn(0, (list.size - 1).coerceAtLeast(0))
        return list.size
    }

    /** Gives every ruler a centre and a document-relative size. Cheap; call whenever the document size is known. */
    fun ensureLayout(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        docW = w; docH = h
        val m = minOf(w, h).toFloat()
        (lists.values.flatten() + fallback).forEach { t ->
            if (t.centerX == 0f) t.centerX = w / 2f
            if (t.centerY == 0f) t.centerY = h / 2f
        }
        lists.forEach { (type, list) ->
            list.forEachIndexed { index, t ->
                if (t.radiusX == 0f) {
                    // Large by default: a circle spans ~70% of the short side, an ellipse ~80% x 50% of the canvas.
                    when (type) {
                        "Elliptical" -> { t.radiusX = w * 0.40f; t.radiusY = h * 0.25f }
                        else -> { t.radiusX = m * 0.35f; t.radiusY = m * 0.35f }
                    }
                    if (index > 0) { // keep extra rulers distinguishable
                        t.centerX = (w / 2f + index * m * 0.08f).coerceIn(0f, w.toFloat())
                        t.centerY = (h / 2f + index * m * 0.08f).coerceIn(0f, h.toFloat())
                        if (type == "Straight") t.centerX = w / 2f
                    }
                }
                if (t.radiusY == 0f) t.radiusY = t.radiusX
            }
        }
        if (fallback.radiusX == 0f) { fallback.radiusX = m * 0.35f; fallback.radiusY = m * 0.35f }
    }
}

/** Distance from [p] to the guide of [t] (document pixels); used to pick the ruler a stroke belongs to. */
private fun rulerDistance(type: String, t: RulerTransform, p: PointF): Float {
    val dx = p.x - t.centerX; val dy = p.y - t.centerY
    val a = Math.toRadians(t.rotation.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
    val lx = dx * c + dy * s; val ly = -dx * s + dy * c
    return when (type) {
        "Straight" -> abs(ly)
        "Circular" -> abs(hypot(lx, ly) - t.radiusX)
        "Elliptical" -> abs(hypot(lx / t.radiusX.coerceAtLeast(1f), ly / t.radiusY.coerceAtLeast(1f)) - 1f) * minOf(t.radiusX, t.radiusY)
        else -> hypot(dx, dy)
    }
}

/**
 * Snap a document-space point to the active guide. [anchor] is where the stroke started: Straight strokes run
 * parallel to the ruler through the anchor, Radial strokes run along the ray from the centre through the anchor,
 * Circular/Elliptical strokes follow the ruler nearest the anchor. Returns the input unchanged for OFF.
 */
fun snapPointToRuler(point: PointF, state: RulerState, anchor: PointF? = null): PointF {
    val type = state.activeRuler
    if (type !in RulerState.LINE_TYPES) return PointF(point.x, point.y)
    val start = anchor ?: point
    val t = state.rulersOf(type).minByOrNull { rulerDistance(type, it, start) } ?: return PointF(point.x, point.y)
    val a = Math.toRadians(t.rotation.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
    return when (type) {
        "Straight" -> {
            val along = (point.x - start.x) * c + (point.y - start.y) * s
            PointF(start.x + c * along, start.y + s * along)
        }
        "Radial" -> {
            var angle = atan2(start.y - t.centerY, start.x - t.centerX).toDouble()
            val phase = Math.toRadians(state.radialPhase.toDouble())
            val step = 2.0 * PI / state.radialDivision.coerceAtLeast(2)
            angle = phase + kotlin.math.round((angle - phase) / step) * step
            val rx = cos(angle).toFloat(); val ry = sin(angle).toFloat()
            val along = (point.x - t.centerX) * rx + (point.y - t.centerY) * ry
            PointF(t.centerX + rx * along, t.centerY + ry * along)
        }
        else -> {
            val dx = point.x - t.centerX; val dy = point.y - t.centerY
            val lx = dx * c + dy * s; val ly = -dx * s + dy * c
            val (sx, sy) = if (type == "Circular") {
                val angle = atan2(ly, lx); Pair(cos(angle) * t.radiusX, sin(angle) * t.radiusX)
            } else {
                val angle = atan2(ly / t.radiusY.coerceAtLeast(1f), lx / t.radiusX.coerceAtLeast(1f)); Pair(cos(angle) * t.radiusX, sin(angle) * t.radiusY)
            }
            PointF(t.centerX + sx * c - sy * s, t.centerY + sx * s + sy * c)
        }
    }
}

/** Affine document-space transform around rulerTransform.centerX/centerY.
 * x' = a*x + c*y + tx; y' = b*x + d*y + ty.
 */
data class RulerSymmetryTransform(
    val a: Float, val b: Float, val c: Float, val d: Float,
    val translateX: Float, val translateY: Float,
    /** Full 3x3 matrix values (Android Matrix order) for projective copies; null = plain affine. */
    val full: FloatArray? = null
) {
    /** Values for android.graphics.Matrix.setValues. */
    fun values(): FloatArray = full ?: floatArrayOf(a, c, translateX, b, d, translateY, 0f, 0f, 1f)

    fun map(point: PointF): PointF {
        val f = full ?: return PointF(
            a * point.x + c * point.y + translateX,
            b * point.x + d * point.y + translateY
        )
        val w = f[6] * point.x + f[7] * point.y + f[8]
        val k = if (abs(w) < 1e-6f) 1f else 1f / w
        return PointF((f[0] * point.x + f[1] * point.y + f[2]) * k, (f[3] * point.x + f[4] * point.y + f[5]) * k)
    }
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
        "Perspective" -> perspectiveTransforms(state)
        "Array" -> {
            val columns = state.arrayDivisions.coerceIn(1, 24)
            val rows = state.arrayRows.coerceIn(1, 24)
            val cellW = (state.docWidthForArray()).toDouble() / columns
            val cellH = (state.docHeightForArray()).toDouble() / rows
            val result = ArrayList<RulerSymmetryTransform>(columns * rows)
            for (y in 0 until rows) for (x in 0 until columns) {
                val dx = (x - state.arrayOriginX) * cellW
                val dy = (y - state.arrayOriginY) * cellH
                result += RulerSymmetryTransform(1f, 0f, 0f, 1f, dx.toFloat(), dy.toFloat())
            }
            result
        }
        "Mirror" -> {
            val angle = Math.toRadians((state.rulerTransform.rotation + state.mirrorPhase).toDouble())
            val cos2 = cos(2.0 * angle)
            val sin2 = sin(2.0 * angle)
            listOf(identity, aroundCenter(cos2, sin2, sin2, -cos2))
        }
        "Quad" -> {
            val angle = Math.toRadians((state.rulerTransform.rotation + state.mirrorPhase).toDouble())
            val c2 = cos(2.0 * angle); val s2 = sin(2.0 * angle)
            listOf(
                identity,
                aroundCenter(c2, s2, s2, -c2),      // reflect across the guide axis
                aroundCenter(-c2, -s2, -s2, c2),    // reflect across the perpendicular axis
                aroundCenter(-1.0, 0.0, 0.0, -1.0)  // point reflection through the centre
            )
        }
        "Kaleidoscope" -> {
            val baseAngle = Math.toRadians((state.rulerTransform.rotation + state.kaleidoscopePhase).toDouble())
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
