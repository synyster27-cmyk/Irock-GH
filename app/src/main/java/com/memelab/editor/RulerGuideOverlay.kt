package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/**
 * Transparent ruler overlay. RulerTransform is stored in document pixels, while this
 * view is positioned in screen pixels above the canvas. The mapping below keeps guide
 * handles aligned with the artwork at every canvas zoom/pan level.
 */
class RulerGuideOverlay(
    context: Context,
    private val state: RulerState,
    private val canvasView: MemeCanvasView
) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var dragging = 0

    private fun scale() = canvasView.viewportScale().coerceAtLeast(0.0001f)
    private fun offsetX() = canvasView.viewportOffsetX()
    private fun offsetY() = canvasView.viewportOffsetY()
    private fun docWidth() = canvasView.documentWidth().coerceAtLeast(1)
    private fun docHeight() = canvasView.documentHeight().coerceAtLeast(1)
    private fun centerX(): Float {
        if (state.rulerTransform.centerX == 0f) state.rulerTransform.centerX = docWidth() / 2f
        return state.rulerTransform.centerX
    }
    private fun centerY(): Float {
        if (state.rulerTransform.centerY == 0f) state.rulerTransform.centerY = docHeight() / 2f
        return state.rulerTransform.centerY
    }
    private fun screenX(docX: Float) = offsetX() + docX * scale()
    private fun screenY(docY: Float) = offsetY() + docY * scale()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (state.activeRuler == "OFF" || !state.isGuideVisible) return
        val t = state.rulerTransform
        val cx = centerX()
        val cy = centerY()
        val s = scale()
        val guideRotation = t.rotation + if (state.activeRuler == "Mirror") state.mirrorPhase else 0f
        val save = canvas.save()
        canvas.translate(offsetX(), offsetY())
        canvas.scale(s, s)
        canvas.rotate(guideRotation, cx, cy)
        paint.color = if (state.activeRuler in setOf("Mirror", "Kaleidoscope", "Array")) state.symmetryRulerColor else state.rulerColor
        paint.alpha = 190
        paint.strokeWidth = (1.3f * density / s).coerceAtLeast(0.2f)
        paint.style = Paint.Style.STROKE
        val reach = max(docWidth(), docHeight()).toFloat() * 1.5f
        when (state.activeRuler) {
            "Straight", "Mirror" -> canvas.drawLine(0f, cy, docWidth().toFloat(), cy, paint)
            "Circular" -> canvas.drawCircle(cx, cy, t.radiusX.coerceAtLeast(20f), paint)
            "Elliptical" -> canvas.drawOval(cx - t.radiusX, cy - t.radiusY, cx + t.radiusX, cy + t.radiusY, paint)
            "Radial" -> for (i in 0 until 12) {
                val a = i * PI / 6.0
                canvas.drawLine(cx, cy, cx + cos(a).toFloat() * reach, cy + sin(a).toFloat() * reach, paint)
            }
            "Kaleidoscope" -> for (i in 0 until state.kaleidoscopeDivisions) {
                val a = i * 2.0 * PI / state.kaleidoscopeDivisions
                canvas.drawLine(cx, cy, cx + cos(a).toFloat() * reach, cy + sin(a).toFloat() * reach, paint)
            }
            "Array" -> {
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

        // Keep handles a constant screen size, independent of canvas zoom.
        val handleRadius = 7f * density
        val centerScreenX = screenX(cx)
        val centerScreenY = screenY(cy)
        val handleDocX = cx + cos(Math.toRadians(guideRotation.toDouble())).toFloat() * t.radiusX
        val handleDocY = cy + sin(Math.toRadians(guideRotation.toDouble())).toFloat() * t.radiusX
        paint.style = Paint.Style.FILL
        paint.color = if (state.activeRuler in setOf("Mirror", "Kaleidoscope", "Array")) state.symmetryRulerColor else state.rulerColor
        canvas.drawCircle(centerScreenX, centerScreenY, 5f * density, paint)
        canvas.drawCircle(screenX(handleDocX), screenY(handleDocY), handleRadius, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (state.activeRuler == "OFF" || !state.isGuideVisible || state.isGuideLocked) return false
        val cx = centerX()
        val cy = centerY()
        val guideRotation = state.rulerTransform.rotation + if (state.activeRuler == "Mirror") state.mirrorPhase else 0f
        val handleX = screenX(cx + cos(Math.toRadians(guideRotation.toDouble())).toFloat() * state.rulerTransform.radiusX)
        val handleY = screenY(cy + sin(Math.toRadians(guideRotation.toDouble())).toFloat() * state.rulerTransform.radiusX)
        val centerScreenX = screenX(cx)
        val centerScreenY = screenY(cy)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = when {
                    hypot(event.x - handleX, event.y - handleY) < 24f * density -> 2
                    hypot(event.x - centerScreenX, event.y - centerScreenY) < 24f * density -> 1
                    else -> 0
                }
                if (dragging != 0) parent?.requestDisallowInterceptTouchEvent(true)
                return dragging != 0
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging == 1) {
                    state.rulerTransform.centerX = (event.x - offsetX()) / scale()
                    state.rulerTransform.centerY = (event.y - offsetY()) / scale()
                } else if (dragging == 2) {
                    val pointerAngle = Math.toDegrees(
                        atan2((event.y - centerScreenY).toDouble(), (event.x - centerScreenX).toDouble())
                    ).toFloat()
                    state.rulerTransform.rotation = pointerAngle - if (state.activeRuler == "Mirror") state.mirrorPhase else 0f
                } else return false
                invalidate()
                canvasView.invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasDragging = dragging != 0
                dragging = 0
                if (wasDragging) performClick()
                return wasDragging
            }
        }
        return dragging != 0
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
