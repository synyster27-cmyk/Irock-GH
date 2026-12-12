package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/**
 * Transparent ruler overlay drawn over the whole workspace (canvas and the grey area around it), ibis style:
 *  - Straight: a field of parallel red lines, the selected one thicker, with centre + two rotate handles
 *  - Circular / Elliptical: a single outline with centre, radius and rotate handles
 *  - Radial: 32 rays through the centre with centre + rotate handles
 *  - Rulers of other types that exist are shown faint grey; unselected rulers of the active type show a faint centre
 * Symmetry rulers keep their document-space guide (mirror axis, wedges, grid).
 * RulerTransform is stored in document pixels; the view maps them through the canvas viewport.
 */
class RulerGuideOverlay(
    context: Context,
    private val state: RulerState,
    private val canvasView: MemeCanvasView
) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private enum class Drag { NONE, CENTER, ROTATE, ROTATE_FLIP, RADIUS_X, RADIUS_Y, SIZE }
    private var dragging = Drag.NONE
    private var grabDx = 0f
    private var grabDy = 0f

    private fun scale() = canvasView.viewportScale().coerceAtLeast(0.0001f)
    private fun offsetX() = canvasView.viewportOffsetX()
    private fun offsetY() = canvasView.viewportOffsetY()
    private fun docWidth() = canvasView.documentWidth().coerceAtLeast(1)
    private fun docHeight() = canvasView.documentHeight().coerceAtLeast(1)
    private fun screenX(docX: Float) = offsetX() + docX * scale()
    private fun screenY(docY: Float) = offsetY() + docY * scale()

    private fun isSymmetry(type: String) = type in setOf("Mirror", "Quad", "Kaleidoscope", "Array", "Perspective")
    private fun phase(type: String) = when (type) {
        "Mirror", "Quad" -> state.mirrorPhase
        "Kaleidoscope" -> state.kaleidoscopePhase
        else -> 0f
    }
    private fun mainColor(type: String) = if (isSymmetry(type)) state.symmetryRulerColor else state.rulerColor
    private fun darker(c: Int, f: Float = 0.62f) = Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        state.ensureLayout(docWidth(), docHeight())
        val active = state.activeRuler
        if (active == "Perspective") drawPerspectiveButtons(canvas)
        if (active == "OFF" || !state.isGuideVisible) return

        // Faint grey copies of rulers from other types, so everything you placed stays visible.
        for (type in RulerState.LINE_TYPES) {
            if (type == active) continue
            state.rulersOf(type).forEach { drawLineRuler(canvas, type, it, 0x99A0A0A0.toInt(), false, false) }
        }
        if (active in RulerState.LINE_TYPES) {
            val list = state.rulersOf(active)
            val sel = state.selectedIndex(active)
            list.forEachIndexed { i, t -> if (i != sel) drawLineRuler(canvas, active, t, state.rulerColor, false, true) }
            list.getOrNull(sel)?.let { drawLineRuler(canvas, active, it, state.rulerColor, true, true) }
        } else if (active == "Perspective") {
            drawPerspective(canvas)
        } else {
            drawSymmetryGuide(canvas, active)
        }
    }

    // ---- Perspective Array ----

    private fun lockButtonCenter() = Pair(34f * density, height - 56f * density)
    private fun visibleButtonCenter() = Pair(84f * density, height - 56f * density)

    private fun drawPerspective(canvas: Canvas) {
        val t = state.rulerTransform
        val box = PerspectiveBox(t, state)
        val color = state.symmetryRulerColor
        val path = android.graphics.Path()
        fun quad(q: FloatArray) {
            path.moveTo(screenX(q[0]), screenY(q[1]))
            for (k in 1..3) path.lineTo(screenX(q[k * 2]), screenY(q[k * 2 + 1]))
            path.close()
        }
        val faces = box.visibleFaces()
        stroke(color, 1f, 150)
        path.rewind()
        faces.forEach { f -> for (j in 0 until f.nv) for (i in 0 until f.nu) quad(box.cellQuad(f, i, j)) }
        canvas.drawPath(path, paint)
        stroke(color, 2f, 235)
        path.rewind()
        faces.forEach { f -> quad(box.faceOutline(f)) }
        canvas.drawPath(path, paint)

        val handleColor = darker(color, 0.8f)
        val c = perspectiveHandles(box, t)
        stroke(handleColor, 1.6f, 235)
        canvas.drawCircle(c[0].first, c[0].second, 11f * density, paint)
        canvas.drawLine(c[0].first - 6f * density, c[0].second, c[0].first + 6f * density, c[0].second, paint)
        canvas.drawLine(c[0].first, c[0].second - 6f * density, c[0].first, c[0].second + 6f * density, paint)
        canvas.drawLine(c[0].first, c[0].second, c[2].first, c[2].second, paint)
        canvas.drawCircle(c[1].first, c[1].second, 8f * density, paint)
        canvas.drawCircle(c[2].first, c[2].second, 8f * density, paint)
    }

    /** Screen positions: [0] centre, [1] size handle, [2] rotate handle. */
    private fun perspectiveHandles(box: PerspectiveBox, t: RulerTransform): List<Pair<Float, Float>> {
        val cx = screenX(t.centerX); val cy = screenY(t.centerY)
        val sz = box.sizeHandle()
        val a = Math.toRadians(t.rotation.toDouble() + 90.0)
        return listOf(
            Pair(cx, cy),
            Pair(screenX(sz.x), screenY(sz.y)),
            Pair(cx + cos(a).toFloat() * 110f * density, cy + sin(a).toFloat() * 110f * density)
        )
    }

    private fun drawPerspectiveButtons(canvas: Canvas) {
        val r = 18f * density
        val (lx, ly) = lockButtonCenter()
        val (vx, vy) = visibleButtonCenter()
        paint.style = Paint.Style.FILL
        paint.color = 0xB0808080.toInt()
        canvas.drawCircle(lx, ly, r, paint); canvas.drawCircle(vx, vy, r, paint)
        stroke(Color.WHITE, 1.8f)
        // padlock
        val body = android.graphics.RectF(lx - 7f * density, ly - 1f * density, lx + 7f * density, ly + 9f * density)
        canvas.drawRoundRect(body, 2f * density, 2f * density, paint)
        val sh = android.graphics.RectF(lx - 5f * density, ly - 10f * density, lx + 5f * density, ly + 2f * density)
        if (state.isGuideLocked) canvas.drawArc(sh, 180f, 180f, false, paint)
        else { canvas.drawArc(sh, 180f, 180f, false, paint); canvas.drawLine(lx + 5f * density, ly - 4f * density, lx + 5f * density, ly - 1f * density, paint) }
        // guide visibility: box in a box
        paint.alpha = if (state.isGuideVisible) 255 else 110
        canvas.drawRect(vx - 10f * density, vy - 10f * density, vx + 10f * density, vy + 10f * density, paint)
        canvas.drawRect(vx - 4f * density, vy - 4f * density, vx + 4f * density, vy + 4f * density, paint)
        canvas.drawLine(vx - 10f * density, vy - 10f * density, vx - 4f * density, vy - 4f * density, paint)
        canvas.drawLine(vx + 10f * density, vy - 10f * density, vx + 4f * density, vy - 4f * density, paint)
        canvas.drawLine(vx - 10f * density, vy + 10f * density, vx - 4f * density, vy + 4f * density, paint)
        canvas.drawLine(vx + 10f * density, vy + 10f * density, vx + 4f * density, vy + 4f * density, paint)
    }

    private fun stroke(color: Int, widthDp: Float, alpha: Int = 255) {
        paint.style = Paint.Style.STROKE
        paint.color = color
        paint.alpha = alpha
        paint.strokeWidth = widthDp * density
    }

    private fun drawLineRuler(canvas: Canvas, type: String, t: RulerTransform, color: Int, isSelected: Boolean, showCenter: Boolean) {
        val cx = screenX(t.centerX); val cy = screenY(t.centerY)
        val a = Math.toRadians(t.rotation.toDouble())
        val dx = cos(a).toFloat(); val dy = sin(a).toFloat()   // direction
        val nx = -dy; val ny = dx                               // normal
        val reach = hypot(width.toFloat(), height.toFloat()) * 2f
        val s = scale()
        val faint = color == 0x99A0A0A0.toInt()
        when (type) {
            "Straight" -> {
                val spacing = 23.5f * density
                val n = ceil(reach / spacing).toInt()
                stroke(color, 1f, if (faint) 110 else if (isSelected) 210 else 150)
                for (k in -n..n) {
                    if (k == 0) continue
                    val ox = nx * spacing * k; val oy = ny * spacing * k
                    canvas.drawLine(cx + ox - dx * reach, cy + oy - dy * reach, cx + ox + dx * reach, cy + oy + dy * reach, paint)
                }
                stroke(if (faint) color else darker(color, if (isSelected) 0.72f else 0.9f), if (isSelected) 2f else 1.4f, if (faint) 140 else 255)
                canvas.drawLine(cx - dx * reach, cy - dy * reach, cx + dx * reach, cy + dy * reach, paint)
            }
            "Circular" -> {
                stroke(if (faint) color else darker(color, if (isSelected) 0.72f else 0.9f), if (isSelected) 2f else 1.4f, if (faint) 140 else 255)
                canvas.drawCircle(cx, cy, t.radiusX * s, paint)
            }
            "Elliptical" -> {
                stroke(if (faint) color else darker(color, if (isSelected) 0.72f else 0.9f), if (isSelected) 2f else 1.4f, if (faint) 140 else 255)
                val save = canvas.save()
                canvas.translate(cx, cy); canvas.rotate(t.rotation)
                canvas.drawOval(-t.radiusX * s, -t.radiusY * s, t.radiusX * s, t.radiusY * s, paint)
                canvas.restoreToCount(save)
            }
            "Radial" -> {
                stroke(color, if (isSelected) 1.2f else 1f, if (faint) 110 else if (isSelected) 220 else 150)
                for (i in 0 until state.radialDivision) {
                    val ang = a + Math.toRadians(state.radialPhase.toDouble()) + 2.0 * PI * i / state.radialDivision
                    canvas.drawLine(cx, cy, cx + cos(ang).toFloat() * reach, cy + sin(ang).toFloat() * reach, paint)
                }
            }
        }
        if (faint) return
        val handleColor = darker(color, 0.7f)
        if (!isSelected) {
            if (showCenter) { stroke(0xFF8A8A8A.toInt(), 1.4f, 190); canvas.drawCircle(cx, cy, 9f * density, paint) }
            return
        }
        // Handles of the selected ruler.
        val h = handles(type, t)
        stroke(handleColor, 1.6f, 235)
        h.forEach { (kind, p) ->
            if (kind == Drag.CENTER) {
                canvas.drawCircle(p.first, p.second, 11f * density, paint)
                canvas.drawLine(p.first - 6f * density, p.second, p.first + 6f * density, p.second, paint)
                canvas.drawLine(p.first, p.second - 6f * density, p.first, p.second + 6f * density, paint)
            } else {
                canvas.drawCircle(p.first, p.second, 8f * density, paint)
            }
        }
        // Stem from the last ellipse/radial handle to the rotate handle, like ibis.
        if (type == "Elliptical" || type == "Radial") {
            val from = if (type == "Elliptical") h.first { it.first == Drag.RADIUS_Y }.second else Pair(cx, cy)
            val to = h.first { it.first == Drag.ROTATE }.second
            canvas.drawLine(from.first, from.second, to.first, to.second, paint)
        }
    }

    /** Screen-space handle positions for the selected line ruler. */
    private fun handles(type: String, t: RulerTransform): List<Pair<Drag, Pair<Float, Float>>> {
        val cx = screenX(t.centerX); val cy = screenY(t.centerY)
        val a = Math.toRadians(t.rotation.toDouble())
        val dx = cos(a).toFloat(); val dy = sin(a).toFloat()
        val nx = -dy; val ny = dx
        val s = scale()
        val out = ArrayList<Pair<Drag, Pair<Float, Float>>>()
        out += Drag.CENTER to Pair(cx, cy)
        when (type) {
            "Straight" -> {
                val r = 70f * density
                out += Drag.ROTATE to Pair(cx + dx * r, cy + dy * r)
                out += Drag.ROTATE_FLIP to Pair(cx - dx * r, cy - dy * r)
            }
            "Circular" -> out += Drag.RADIUS_X to Pair(cx + dx * t.radiusX * s, cy + dy * t.radiusX * s)
            "Elliptical" -> {
                out += Drag.RADIUS_X to Pair(cx + dx * t.radiusX * s, cy + dy * t.radiusX * s)
                out += Drag.RADIUS_Y to Pair(cx + nx * t.radiusY * s, cy + ny * t.radiusY * s)
                val r = t.radiusY * s + 48f * density
                out += Drag.ROTATE to Pair(cx + nx * r, cy + ny * r)
            }
            "Radial" -> {
                val r = 97f * density
                out += Drag.ROTATE to Pair(cx + nx * r, cy + ny * r)
            }
        }
        return out
    }

    private fun drawSymmetryGuide(canvas: Canvas, type: String) {
        val t = state.rulerTransform
        val cx = t.centerX; val cy = t.centerY
        val s = scale()
        val guideRotation = t.rotation + phase(type)
        val save = canvas.save()
        canvas.translate(offsetX(), offsetY())
        canvas.scale(s, s)
        canvas.rotate(guideRotation, cx, cy)
        paint.color = state.symmetryRulerColor
        paint.alpha = 190
        paint.strokeWidth = (1.3f * density / s).coerceAtLeast(0.2f)
        paint.style = Paint.Style.STROKE
        val reach = max(docWidth(), docHeight()).toFloat() * 1.5f
        when (type) {
            "Mirror" -> canvas.drawLine(cx - reach, cy, cx + reach, cy, paint)
            "Quad" -> {
                canvas.drawLine(cx - reach, cy, cx + reach, cy, paint)
                canvas.drawLine(cx, cy - reach, cx, cy + reach, paint)
            }
            "Kaleidoscope" -> for (i in 0 until state.kaleidoscopeDivisions) {
                val a = Math.toRadians(state.kaleidoscopePhase.toDouble()) + i * 2.0 * PI / state.kaleidoscopeDivisions
                canvas.drawLine(cx, cy, cx + cos(a).toFloat() * reach, cy + sin(a).toFloat() * reach, paint)
            }
            "Array", "Perspective" -> {
                for (i in 0..state.arrayDivisions) {
                    val x = docWidth() * i.toFloat() / state.arrayDivisions
                    canvas.drawLine(x, 0f, x, docHeight().toFloat(), paint)
                }
                for (i in 0..state.arrayRows) {
                    val y = docHeight() * i.toFloat() / state.arrayRows
                    canvas.drawLine(0f, y, docWidth().toFloat(), y, paint)
                }
            }
        }
        canvas.restoreToCount(save)

        val handleColor = darker(state.symmetryRulerColor, 0.8f)
        val cxs = screenX(cx); val cys = screenY(cy)
        val a = Math.toRadians(guideRotation.toDouble())
        val hx = cxs + cos(a).toFloat() * 110f * density
        val hy = cys + sin(a).toFloat() * 110f * density
        stroke(handleColor, 1.6f, 235)
        canvas.drawCircle(cxs, cys, 11f * density, paint)
        canvas.drawLine(cxs - 6f * density, cys, cxs + 6f * density, cys, paint)
        canvas.drawLine(cxs, cys - 6f * density, cxs, cys + 6f * density, paint)
        canvas.drawLine(cxs, cys, hx, hy, paint)
        canvas.drawCircle(hx, hy, 8f * density, paint)
    }

    // ---------------------------------------------------------------- touch

    private fun hit(x: Float, y: Float, p: Pair<Float, Float>, radiusDp: Float = 22f) =
        hypot(x - p.first, y - p.second) < radiusDp * density

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val type = state.activeRuler
        if (type == "Perspective" && event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (hit(event.x, event.y, lockButtonCenter(), 22f)) { state.isGuideLocked = !state.isGuideLocked; invalidate(); return true }
            if (hit(event.x, event.y, visibleButtonCenter(), 22f)) { state.isGuideVisible = !state.isGuideVisible; invalidate(); canvasView.invalidate(); return true }
        }
        if (type == "OFF" || !state.isGuideVisible || state.isGuideLocked) return false
        state.ensureLayout(docWidth(), docHeight())
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = Drag.NONE
                val x = event.x; val y = event.y
                if (type in RulerState.LINE_TYPES) {
                    val t = state.current(type) ?: return false
                    val h = handles(type, t)
                    // Specific handles win over the centre when they overlap.
                    val found = h.filter { it.first != Drag.CENTER }.firstOrNull { hit(x, y, it.second) }
                        ?: h.firstOrNull { it.first == Drag.CENTER && hit(x, y, it.second) }
                    if (found != null) {
                        dragging = found.first
                    } else {
                        // Tap another ruler's centre to select it (and start moving it).
                        val idx = state.rulersOf(type).indexOfFirst { hit(x, y, Pair(screenX(it.centerX), screenY(it.centerY))) }
                        if (idx >= 0) { state.selectRuler(type, idx); dragging = Drag.CENTER; invalidate() }
                    }
                    state.current(type)?.let { cur ->
                        grabDx = screenX(cur.centerX) - x; grabDy = screenY(cur.centerY) - y
                    }
                } else if (type == "Perspective") {
                    val t = state.rulerTransform
                    val c = perspectiveHandles(PerspectiveBox(t, state), t)
                    dragging = when {
                        hit(x, y, c[2]) -> Drag.ROTATE
                        hit(x, y, c[1]) -> Drag.SIZE
                        hit(x, y, c[0]) -> Drag.CENTER
                        else -> Drag.NONE
                    }
                    grabDx = c[0].first - x; grabDy = c[0].second - y
                } else {
                    val t = state.rulerTransform
                    val cxs = screenX(t.centerX); val cys = screenY(t.centerY)
                    val a = Math.toRadians((t.rotation + phase(type)).toDouble())
                    val handle = Pair(cxs + cos(a).toFloat() * 110f * density, cys + sin(a).toFloat() * 110f * density)
                    dragging = when {
                        hit(x, y, handle) -> Drag.ROTATE
                        hit(x, y, Pair(cxs, cys)) -> Drag.CENTER
                        else -> Drag.NONE
                    }
                    grabDx = cxs - x; grabDy = cys - y
                }
                if (dragging != Drag.NONE) parent?.requestDisallowInterceptTouchEvent(true)
                return dragging != Drag.NONE
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging == Drag.NONE) return false
                val t = state.rulerTransform
                val cxs = screenX(t.centerX); val cys = screenY(t.centerY)
                val angle = Math.toDegrees(atan2((event.y - cys).toDouble(), (event.x - cxs).toDouble())).toFloat()
                val a = Math.toRadians(t.rotation.toDouble())
                val vx = (event.x - cxs) / scale(); val vy = (event.y - cys) / scale()
                when (dragging) {
                    Drag.CENTER -> {
                        t.centerX = (event.x + grabDx - offsetX()) / scale()
                        t.centerY = (event.y + grabDy - offsetY()) / scale()
                    }
                    Drag.ROTATE -> t.rotation = when (type) {
                        "Elliptical", "Radial", "Perspective" -> angle - 90f
                        else -> angle - phase(type)
                    }
                    Drag.ROTATE_FLIP -> t.rotation = angle + 180f
                    Drag.RADIUS_X -> t.radiusX = (if (type == "Circular") hypot(vx, vy)
                        else abs(vx * cos(a).toFloat() + vy * sin(a).toFloat())).coerceAtLeast(10f)
                    Drag.RADIUS_Y -> t.radiusY = abs(-vx * sin(a).toFloat() + vy * cos(a).toFloat()).coerceAtLeast(10f)
                    Drag.SIZE -> t.radiusX = (hypot(vx, vy) / 1.4142f).coerceAtLeast(20f)
                    Drag.NONE -> return false
                }
                invalidate()
                canvasView.invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val was = dragging != Drag.NONE
                dragging = Drag.NONE
                if (was) performClick()
                return was
            }
        }
        return dragging != Drag.NONE
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
