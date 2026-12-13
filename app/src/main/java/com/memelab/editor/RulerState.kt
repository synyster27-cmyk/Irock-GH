package com.memelab.editor

import android.graphics.PointF
import kotlin.math.*

/** One ruler. Zero centre/radii mean "not laid out yet"; [RulerState.ensureLayout] fills them from the document size. */
data class RulerTransform(var centerX: Float = 0f, var centerY: Float = 0f, var radiusX: Float = 0f, var radiusY: Float = 0f, var rotation: Float = 0f)

/**
 * Shared ruler configuration. Coordinates in each RulerTransform are document pixels.
 * Like ibis, the Ruler row (guide lines) and the Symmetry Ruler row (copy engines) are independent:
 * [activeRuler] is OFF or a line ruler, [activeSymmetry] is OFF or a symmetry ruler.
 */
class RulerState {
    companion object {
        val LINE_TYPES = listOf("Straight", "Circular", "Elliptical", "Radial")
        val SYMMETRY_TYPES = listOf("Mirror", "Kaleidoscope", "Rotation", "Array", "Perspective")
        val TYPES = listOf("OFF") + LINE_TYPES + SYMMETRY_TYPES
        const val RADIAL_LINES = 32
        fun displayName(type: String) = if (type == "Perspective") "Perspective Array" else type
    }

    private val lists = HashMap<String, MutableList<RulerTransform>>()
    private val selected = HashMap<String, Int>()
    private val fallback = RulerTransform()
    private val phases = HashMap<String, Float>()
    private var docW = 0
    private var docH = 0

    /** OFF or one of [LINE_TYPES]. */
    var activeRuler: String = "OFF"
        set(value) {
            field = value.takeIf { it in LINE_TYPES } ?: "OFF"
            if (field != "OFF") ensureRuler(field)
        }

    /** OFF or one of [SYMMETRY_TYPES]. */
    var activeSymmetry: String = "OFF"
        set(value) {
            field = value.takeIf { it in SYMMETRY_TYPES } ?: "OFF"
            if (field != "OFF") ensureRuler(field)
        }

    /** The selected line ruler (a shared fallback while OFF). */
    val rulerTransform: RulerTransform get() = current(activeRuler) ?: fallback
    /** The transform of the active symmetry ruler (a shared fallback while OFF). */
    val symmetryTransform: RulerTransform get() = current(activeSymmetry) ?: fallback

    var kaleidoscopeDivisions: Int = 36; set(value) { field = value.coerceIn(2, 80) }
    var rotationDivisions: Int = 36; set(value) { field = value.coerceIn(2, 80) }
    /** Array Division X / Y. */
    var arrayDivisions: Int = 3; set(value) { field = value.coerceIn(1, 10) }
    var arrayRows: Int = 3; set(value) { field = value.coerceIn(1, 10) }
    /** Array "Initial Position": the cell you draw in (0-based, clamped to the grid when used). */
    var arrayOriginX: Int = 0; set(value) { field = value.coerceAtLeast(0) }
    var arrayOriginY: Int = 0; set(value) { field = value.coerceAtLeast(0) }
    var divisionX: Int = 3; set(value) { field = value.coerceIn(1, 10) }
    var divisionY: Int = 3; set(value) { field = value.coerceIn(1, 10) }
    var divisionZ: Int = 3; set(value) { field = value.coerceIn(1, 10) }
    /** Row shift for the Perspective Array, percent of one cell. */
    var phase: Float = 0f; set(value) { field = value.coerceIn(-100f, 300f) }
    /** 0 = 1-point, 1 = 2-point, 2 = 3-point perspective. */
    var perspectiveMode: Int = 0; set(value) { field = value.coerceIn(0, 2) }
    /** Where the current stroke started (document pixels); picks the source cell of Array / Perspective Array. */
    var symmetryAnchor: PointF? = null
    var rulerColor: Int = 0xFFFF0000.toInt()
    var symmetryRulerColor: Int = 0xFF0099FF.toInt()
    var isGuideLocked: Boolean = false
    var isGuideVisible: Boolean = true
    var isPopoverOpen: Boolean = false; internal set

    val anyActive: Boolean get() = activeRuler != "OFF" || activeSymmetry != "OFF"

    /** Phase slider value (percent) of Mirror, Kaleidoscope or Rotation. */
    fun phaseOf(type: String): Float = if (type == "Perspective") phase else phases[type] ?: 0f
    fun setPhase(type: String, percent: Float) {
        if (type == "Perspective") phase = percent else phases[type] = percent.coerceIn(-100f, 300f)
    }

    /** Number of guide lines (divisions) of a rotational symmetry ruler. */
    fun divisionsOf(type: String): Int = when (type) {
        "Mirror" -> 2; "Kaleidoscope" -> kaleidoscopeDivisions; "Rotation" -> rotationDivisions; else -> 1
    }

    /** Angle of the guide in degrees: its rotation plus the Phase slider (a share of one division). */
    fun guideAngle(type: String): Float {
        val t = current(type) ?: return 0f
        val offset = when (type) {
            "Mirror", "Kaleidoscope", "Rotation" -> phaseOf(type) / 100f * 360f / divisionsOf(type)
            else -> 0f
        }
        return t.rotation + offset
    }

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

    /** Puts the selected ruler of [type] back to its default position, size and angle. */
    fun resetRuler(type: String) {
        val t = current(type) ?: return
        t.centerX = 0f; t.centerY = 0f; t.radiusX = 0f; t.radiusY = 0f; t.rotation = 0f
        ensureLayout(docW, docH)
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
                    when (type) {
                        "Elliptical" -> { t.radiusX = w * 0.40f; t.radiusY = h * 0.25f }
                        "Array" -> { t.radiusX = m * 0.30f; t.radiusY = m * 0.30f }
                        else -> { t.radiusX = m * 0.35f; t.radiusY = m * 0.35f }
                    }
                    if (index > 0 && type in LINE_TYPES) { // keep extra rulers distinguishable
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
            var rx = start.x - t.centerX; var ry = start.y - t.centerY
            if (hypot(rx, ry) < 2f) { rx = c; ry = s }
            val len = hypot(rx, ry); rx /= len; ry /= len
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
 * Returns every symmetry copy of the active symmetry ruler, including the identity transform.
 *  - Mirror: the original plus its reflection across the guide.
 *  - Kaleidoscope: [divisions] sectors around the centre, every second one mirrored.
 *  - Rotation: [divisions] plain rotated copies.
 *  - Array: translated copies in every other cell of the grid (source cell = where the stroke started).
 *  - Perspective: projective copies, see [perspectiveTransforms].
 */
fun getRulerSymmetryTransforms(state: RulerState): List<RulerSymmetryTransform> {
    val type = state.activeSymmetry
    val t = state.symmetryTransform
    val centerX = t.centerX
    val centerY = t.centerY

    fun aroundCenter(a: Double, b: Double, c: Double, d: Double) = RulerSymmetryTransform(
        a.toFloat(), b.toFloat(), c.toFloat(), d.toFloat(),
        (centerX - a * centerX - c * centerY).toFloat(),
        (centerY - b * centerX - d * centerY).toFloat()
    )
    fun rotation(angle: Double) = aroundCenter(cos(angle), sin(angle), -sin(angle), cos(angle))
    /** Reflection across the line through the centre at [angle]. */
    fun reflection(angle: Double) = aroundCenter(cos(2 * angle), sin(2 * angle), sin(2 * angle), -cos(2 * angle))

    val identity = aroundCenter(1.0, 0.0, 0.0, 1.0)
    return when (type) {
        "Perspective" -> perspectiveTransforms(state)
        "Array" -> arrayTransforms(state)
        "Mirror" -> listOf(identity, reflection(Math.toRadians(state.guideAngle("Mirror").toDouble())))
        "Rotation" -> {
            val n = state.rotationDivisions
            (0 until n).map { rotation(2.0 * PI * it / n) }
        }
        "Kaleidoscope" -> {
            val n = state.kaleidoscopeDivisions
            val step = 2.0 * PI / n
            val beta = Math.toRadians(state.guideAngle("Kaleidoscope").toDouble())
            (0 until n).map { k ->
                if (k % 2 == 0) rotation(k * step)
                else reflection(beta + (k + 1) * step / 2.0) // R((k+1)step + 2beta) after F0
            }
        }
        else -> listOf(identity)
    }
}

/** Translated copies of the stroke into every other cell of the Array grid, relative to the initial-position cell (nearest 64). */
fun arrayTransforms(state: RulerState): List<RulerSymmetryTransform> {
    val identity = RulerSymmetryTransform(1f, 0f, 0f, 1f, 0f, 0f)
    val t = state.symmetryTransform
    val nu = state.arrayDivisions; val nv = state.arrayRows
    val cw = 2f * t.radiusX / nu; val ch = 2f * t.radiusY / nv
    if (cw < 1f || ch < 1f) return listOf(identity)
    val a = Math.toRadians(t.rotation.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
    val i0 = state.arrayOriginX.coerceIn(0, nu - 1); val j0 = state.arrayOriginY.coerceIn(0, nv - 1)
    val out = ArrayList<Pair<Float, RulerSymmetryTransform>>()
    for (j in 0 until nv) for (i in 0 until nu) {
        if (i == i0 && j == j0) continue
        val ox = (i - i0) * cw; val oy = (j - j0) * ch
        val tx = ox * c - oy * s; val ty = ox * s + oy * c
        out += hypot(ox, oy) to RulerSymmetryTransform(1f, 0f, 0f, 1f, tx, ty)
    }
    return listOf(identity) + out.sortedBy { it.first }.take(64).map { it.second }
}

/** Returns the original point plus all symmetry copies. */
fun getMirroredPoints(point: PointF, state: RulerState): List<PointF> =
    getRulerSymmetryTransforms(state).map { it.map(point) }
