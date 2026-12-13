package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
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

    private enum class Drag { NONE, CENTER, ROTATE, ROTATE_FLIP, RADIUS_X, RADIUS_Y, SIZE, EDGE }
    private class Handle(val kind: Drag, val pos: Pair<Float, Float>, val ex: Int = 0, val ey: Int = 0)
    private var dragging = Drag.NONE
    private var dragSym = false
    private var edgeX = 0
    private var edgeY = 0
    private var grabDx = 0f
    private var grabDy = 0f

    private fun scale() = canvasView.viewportScale().coerceAtLeast(0.0001f)
    private fun offsetX() = canvasView.viewportOffsetX()
    private fun offsetY() = canvasView.viewportOffsetY()
    private fun docWidth() = canvasView.documentWidth().coerceAtLeast(1)
    private fun docHeight() = canvasView.documentHeight().coerceAtLeast(1)
    private fun screenX(docX: Float) = offsetX() + docX * scale()
    private fun screenY(docY: Float) = offsetY() + docY * scale()

    private fun darker(c: Int, f: Float = 0.62f) = Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        state.ensureLayout(docWidth(), docHeight())
        val ruler = state.activeRuler
        val sym = state.activeSymmetry
        if (sym == "Perspective") drawPerspectiveButtons(canvas)
        if (!state.isGuideVisible) return

        if (ruler != "OFF") {
            // Faint grey copies of rulers from other types, so everything you placed stays visible.
            for (type in RulerState.LINE_TYPES) {
                if (type == ruler) continue
                state.rulersOf(type).forEach { drawLineRuler(canvas, type, it, 0x99A0A0A0.toInt(), false, false) }
            }
            val list = state.rulersOf(ruler)
            val sel = state.selectedIndex(ruler)
            list.forEachIndexed { i, t -> if (i != sel) drawLineRuler(canvas, ruler, t, state.rulerColor, false, true) }
            list.getOrNull(sel)?.let { drawLineRuler(canvas, ruler, it, state.rulerColor, true, true) }
        }
        when (sym) {
            "Perspective" -> drawPerspective(canvas)
            "Array" -> drawArray(canvas)
            "Mirror", "Kaleidoscope", "Rotation" -> drawRaySymmetry(canvas, sym)
        }
    }

    // ---- Perspective Array ----

    /** Path through the four document-space corners returned by [PerspectiveBox]. */
    private fun quadPath(q: FloatArray): Path {
        val path = Path()
        for (k in 0 until 4) {
            val p = toView(q[k * 2], q[k * 2 + 1])
            if (k == 0) path.moveTo(p.first, p.second) else path.lineTo(p.first, p.second)
        }
        path.close()
        return path
    }

    private fun drawPerspective(canvas: Canvas) {
        val t = state.symmetryTransform
        val box = PerspectiveBox(t, state)
        for (face in box.visibleFaces()) {
            stroke(state.symmetryRulerColor, 1f, 170)
            for (j in 0 until face.nv) for (i in 0 until face.nu) {
                canvas.drawPath(quadPath(box.cellQuad(face, i, j)), paint)
            }
            stroke(state.symmetryRulerColor, 2f, 235)
            canvas.drawPath(quadPath(box.faceOutline(face)), paint)
        }
        val (center, size, rotate) = perspectiveHandles(box, t)
        stroke(symHandleColor(), 1.6f, 235)
        canvas.drawLine(center.first, center.second, rotate.first, rotate.second, paint)
        drawCenterHandle(canvas, center)
        canvas.drawCircle(size.first, size.second, 8f * density, paint)
        canvas.drawCircle(rotate.first, rotate.second, 8f * density, paint)
    }

    /** Document pixels -> overlay coordinates, the same conversion the other rulers use. */
    private fun toView(x: Float, y: Float) = Pair(screenX(x), screenY(y))

    /** Handle positions in the order: centre, resize, rotate. Shared by drawing and touch. */
    private fun perspectiveHandles(box: PerspectiveBox, t: RulerTransform): List<Pair<Float, Float>> {
        val center = toView(t.centerX, t.centerY)
        val size = box.sizeHandle()
        // The rotate handle hangs below the centre (rotation + 90 degrees), as the drag code expects.
        val a = Math.toRadians(t.rotation + 90.0)
        val r = 97f * density
        val rotate = Pair(center.first + cos(a).toFloat() * r, center.second + sin(a).toFloat() * r)
        return listOf(center, toView(size.x, size.y), rotate)
    }

    // ---- Perspective lock / show-hide buttons (bottom left) ----

    /**
     * MainActivity rotates this whole view with the canvas, so the buttons are placed in screen terms and mapped
     * back into view coordinates: bottom left, side by side, pulled inward if the rotated view would clip them.
     * Drawing and touch both use these (touch events already arrive in view coordinates).
     */
    private fun buttonCenter(side: Float): Pair<Float, Float> {
        val a = Math.toRadians(rotation.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        val mx = 52f * density - width / 2f
        val my = height / 2f - 28f * density
        val limitX = width / 2f - (20f + 24f * abs(c)) * density
        val limitY = height / 2f - (20f + 24f * abs(s)) * density
        val k = minOf(1f, limitX / abs(mx * c + my * s).coerceAtLeast(1f), limitY / abs(my * c - mx * s).coerceAtLeast(1f))
        val x = mx * k + side * 24f * density
        val y = my * k
        return Pair(width / 2f + x * c + y * s, height / 2f - x * s + y * c)
    }

    private fun lockButtonCenter() = buttonCenter(-1f)
    private fun visibleButtonCenter() = buttonCenter(1f)

    private fun drawButtonBackground(canvas: Canvas, c: Pair<Float, Float>, active: Boolean) {
        paint.style = Paint.Style.FILL
        paint.color = if (active) 0xE62979FF.toInt() else 0xCC333333.toInt()
        canvas.drawCircle(c.first, c.second, 20f * density, paint)
    }

    private fun drawPerspectiveButtons(canvas: Canvas) {
        val d = density
        // Lock: closed shackle when locked, open shackle otherwise.
        val l = lockButtonCenter()
        drawButtonBackground(canvas, l, state.isGuideLocked)
        var save = canvas.save()
        canvas.rotate(-rotation, l.first, l.second)
        stroke(Color.WHITE, 2f)
        val lift = if (state.isGuideLocked) 0f else 3f * d
        canvas.drawArc(l.first - 5f * d, l.second - 10f * d - lift, l.first + 5f * d, l.second - lift, 180f, 180f, false, paint)
        canvas.drawLine(l.first - 5f * d, l.second - 5f * d - lift, l.first - 5f * d, l.second - 1f * d, paint)
        canvas.drawLine(l.first + 5f * d, l.second - 5f * d - lift, l.first + 5f * d, l.second - 1f * d - lift, paint)
        paint.style = Paint.Style.FILL
        canvas.drawRect(l.first - 8f * d, l.second - 1f * d, l.first + 8f * d, l.second + 10f * d, paint)

        canvas.restoreToCount(save)

        // Visibility: an eye, struck through while the guide is hidden.
        val v = visibleButtonCenter()
        drawButtonBackground(canvas, v, !state.isGuideVisible)
        save = canvas.save()
        canvas.rotate(-rotation, v.first, v.second)
        stroke(Color.WHITE, 2f)
        canvas.drawOval(v.first - 11f * d, v.second - 6f * d, v.first + 11f * d, v.second + 6f * d, paint)
        if (!state.isGuideVisible) canvas.drawLine(v.first - 9f * d, v.second + 9f * d, v.first + 9f * d, v.second - 9f * d, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(v.first, v.second, 3f * d, paint)
        canvas.restoreToCount(save)
    }

    // ---- Symmetry rulers ----

    private fun symHandleColor() = darker(state.symmetryRulerColor, 0.8f)

    private fun drawCenterHandle(canvas: Canvas, p: Pair<Float, Float>) {
        canvas.drawCircle(p.first, p.second, 11f * density, paint)
        canvas.drawLine(p.first - 6f * density, p.second, p.first + 6f * density, p.second, paint)
        canvas.drawLine(p.first, p.second - 6f * density, p.first, p.second + 6f * density, paint)
    }

    /** Mirror (one axis), Kaleidoscope and Rotation (division rays through the centre). */
    private fun drawRaySymmetry(canvas: Canvas, type: String) {
        val t = state.symmetryTransform
        val cx = screenX(t.centerX); val cy = screenY(t.centerY)
        val base = Math.toRadians(state.guideAngle(type).toDouble())
        val reach = hypot(width.toFloat(), height.toFloat()) * 2f
        stroke(state.symmetryRulerColor, 1.6f, 235)
        if (type == "Mirror") {
            val dx = cos(base).toFloat(); val dy = sin(base).toFloat()
            canvas.drawLine(cx - dx * reach, cy - dy * reach, cx + dx * reach, cy + dy * reach, paint)
        } else {
            val n = state.divisionsOf(type)
            for (k in 0 until n) {
                val a = base + 2.0 * PI * k / n
                canvas.drawLine(cx, cy, cx + cos(a).toFloat() * reach, cy + sin(a).toFloat() * reach, paint)
            }
        }
        stroke(symHandleColor(), 1.6f, 235)
        symmetryHandles(type, t).forEach { h ->
            if (h.kind == Drag.CENTER) drawCenterHandle(canvas, h.pos) else canvas.drawCircle(h.pos.first, h.pos.second, 8f * density, paint)
        }
        val rot = symmetryHandles(type, t).first { it.kind == Drag.ROTATE }.pos
        canvas.drawLine(cx, cy, rot.first, rot.second, paint)
    }

    /** Array ruler: a grid of Division X by Y cells with eight resize handles; the source cell is outlined. */
    private fun drawArray(canvas: Canvas) {
        val t = state.symmetryTransform
        val a = Math.toRadians(t.rotation.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        fun pt(lx: Float, ly: Float) = Pair(screenX(t.centerX + lx * c - ly * s), screenY(t.centerY + lx * s + ly * c))
        val nu = state.arrayDivisions; val nv = state.arrayRows
        val rx = t.radiusX; val ry = t.radiusY
        stroke(state.symmetryRulerColor, 1.2f, 200)
        for (i in 0..nu) {
            val lx = -rx + 2f * rx * i / nu
            val p0 = pt(lx, -ry); val p1 = pt(lx, ry)
            canvas.drawLine(p0.first, p0.second, p1.first, p1.second, paint)
        }
        for (j in 0..nv) {
            val ly = -ry + 2f * ry * j / nv
            val p0 = pt(-rx, ly); val p1 = pt(rx, ly)
            canvas.drawLine(p0.first, p0.second, p1.first, p1.second, paint)
        }
        // Initial-position (source) cell, outlined thicker.
        val i0 = state.arrayOriginX.coerceIn(0, nu - 1); val j0 = state.arrayOriginY.coerceIn(0, nv - 1)
        val x0 = -rx + 2f * rx * i0 / nu; val x1 = -rx + 2f * rx * (i0 + 1) / nu
        val y0 = -ry + 2f * ry * j0 / nv; val y1 = -ry + 2f * ry * (j0 + 1) / nv
        stroke(darker(state.symmetryRulerColor, 0.7f), 2.4f, 255)
        val path = android.graphics.Path()
        val q = listOf(pt(x0, y0), pt(x1, y0), pt(x1, y1), pt(x0, y1))
        path.moveTo(q[0].first, q[0].second); for (k in 1..3) path.lineTo(q[k].first, q[k].second); path.close()
        canvas.drawPath(path, paint)
        stroke(symHandleColor(), 1.6f, 235)
        symmetryHandles("Array", t).forEach { h ->
            if (h.kind == Drag.CENTER) drawCenterHandle(canvas, h.pos) else canvas.drawCircle(h.pos.first, h.pos.second, 8f * density, paint)
        }
    }

    private fun symmetryHandles(type: String, t: RulerTransform): List<Handle> {
        val cx = screenX(t.centerX); val cy = screenY(t.centerY)
        val out = ArrayList<Handle>()
        out += Handle(Drag.CENTER, Pair(cx, cy))
        when (type) {
            "Mirror", "Kaleidoscope", "Rotation" -> {
                val a = Math.toRadians(state.guideAngle(type).toDouble())
                out += Handle(Drag.ROTATE, Pair(cx + cos(a).toFloat() * 110f * density, cy + sin(a).toFloat() * 110f * density))
            }
            "Array" -> {
                val a = Math.toRadians(t.rotation.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
                for (ey in -1..1) for (ex in -1..1) {
                    if (ex == 0 && ey == 0) continue
                    val lx = ex * t.radiusX; val ly = ey * t.radiusY
                    out += Handle(Drag.EDGE, Pair(screenX(t.centerX + lx * c - ly * s), screenY(t.centerY + lx * s + ly * c)), ex, ey)
                }
            }
            "Perspective" -> {
                val box = PerspectiveBox(t, state)
                val h = perspectiveHandles(box, t)
                out += Handle(Drag.SIZE, h[1]); out += Handle(Drag.ROTATE, h[2])
            }
        }
        return out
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
                for (i in 0 until RulerState.RADIAL_LINES) {
                    val ang = a + 2.0 * PI * i / RulerState.RADIAL_LINES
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

    // ---------------------------------------------------------------- touch

    private fun hit(x: Float, y: Float, p: Pair<Float, Float>, radiusDp: Float = 22f) =
        hypot(x - p.first, y - p.second) < radiusDp * density

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val ruler = state.activeRuler
        val sym = state.activeSymmetry
        if (sym == "Perspective" && event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (hit(event.x, event.y, lockButtonCenter(), 22f)) { state.isGuideLocked = !state.isGuideLocked; invalidate(); return true }
            if (hit(event.x, event.y, visibleButtonCenter(), 22f)) { state.isGuideVisible = !state.isGuideVisible; invalidate(); canvasView.invalidate(); return true }
        }
        if ((ruler == "OFF" && sym == "OFF") || !state.isGuideVisible || state.isGuideLocked) return false
        state.ensureLayout(docWidth(), docHeight())
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = Drag.NONE
                val x = event.x; val y = event.y
                // Candidates: (isSymmetry, handle). Specific handles win over centres; line rulers win over symmetry.
                val cands = ArrayList<Pair<Boolean, Handle>>()
                if (ruler != "OFF") state.current(ruler)?.let { t -> handles(ruler, t).forEach { cands += false to Handle(it.first, it.second) } }
                if (sym != "OFF") state.current(sym)?.let { t -> symmetryHandles(sym, t).forEach { cands += true to it } }
                val found = cands.firstOrNull { it.second.kind != Drag.CENTER && hit(x, y, it.second.pos) }
                    ?: cands.firstOrNull { it.second.kind == Drag.CENTER && hit(x, y, it.second.pos) }
                if (found != null) {
                    dragSym = found.first; dragging = found.second.kind
                    edgeX = found.second.ex; edgeY = found.second.ey
                } else if (ruler != "OFF") {
                    // Tap another ruler's centre to select it (and start moving it).
                    val idx = state.rulersOf(ruler).indexOfFirst { hit(x, y, Pair(screenX(it.centerX), screenY(it.centerY))) }
                    if (idx >= 0) { state.selectRuler(ruler, idx); dragSym = false; dragging = Drag.CENTER; invalidate() }
                }
                if (dragging != Drag.NONE) {
                    val cur = if (dragSym) state.symmetryTransform else state.rulerTransform
                    grabDx = screenX(cur.centerX) - x; grabDy = screenY(cur.centerY) - y
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                return dragging != Drag.NONE
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging == Drag.NONE) return false
                val t = if (dragSym) state.symmetryTransform else state.rulerTransform
                val type = if (dragSym) state.activeSymmetry else state.activeRuler
                val cxs = screenX(t.centerX); val cys = screenY(t.centerY)
                val angle = Math.toDegrees(atan2((event.y - cys).toDouble(), (event.x - cxs).toDouble())).toFloat()
                val a = Math.toRadians(t.rotation.toDouble())
                val vx = (event.x - cxs) / scale(); val vy = (event.y - cys) / scale()
                val along = vx * cos(a).toFloat() + vy * sin(a).toFloat()
                val across = -vx * sin(a).toFloat() + vy * cos(a).toFloat()
                when (dragging) {
                    Drag.CENTER -> {
                        t.centerX = (event.x + grabDx - offsetX()) / scale()
                        t.centerY = (event.y + grabDy - offsetY()) / scale()
                    }
                    Drag.ROTATE -> t.rotation = when (type) {
                        "Elliptical", "Radial", "Perspective" -> angle - 90f
                        "Mirror", "Kaleidoscope", "Rotation" -> angle - (state.guideAngle(type) - t.rotation)
                        else -> angle
                    }
                    Drag.ROTATE_FLIP -> t.rotation = angle + 180f
                    Drag.RADIUS_X -> t.radiusX = (if (type == "Circular") hypot(vx, vy) else abs(along)).coerceAtLeast(10f)
                    Drag.RADIUS_Y -> t.radiusY = abs(across).coerceAtLeast(10f)
                    Drag.SIZE -> t.radiusX = (hypot(vx, vy) / 1.4142f).coerceAtLeast(20f)
                    Drag.EDGE -> {
                        if (edgeX != 0) t.radiusX = abs(along).coerceAtLeast(10f)
                        if (edgeY != 0) t.radiusY = abs(across).coerceAtLeast(10f)
                    }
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
