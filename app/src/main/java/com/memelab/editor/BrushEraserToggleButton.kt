package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.View
import kotlin.math.min

/** Compact 24x24 monoline brush/eraser quick-switch icon. */
class BrushEraserToggleButton(context: Context) : View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private var isBrushOrEraserActive = true

    init {
        contentDescription = "Brush / Eraser quick switch"
        isClickable = true
        isFocusable = true
        updateVisualState(true)
    }

    fun setToolActive(active: Boolean) {
        isBrushOrEraserActive = active
        updateVisualState(active)
        invalidate()
    }

    private fun updateVisualState(active: Boolean) {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (active) Color.argb(217, 110, 110, 110) else Color.argb(184, 70, 70, 70))
            setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), if (active) Color.WHITE else Color.argb(64, 255, 255, 255))
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val side = min(width, height).toFloat()
        val s = side / 24f
        val save = canvas.save()
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.scale(s, s)
        // Brush body and ferrule.
        val brush = Path().apply {
            moveTo(4.1f, 16.8f); lineTo(13.6f, 7.3f); lineTo(17.1f, 10.8f); lineTo(7.6f, 20.3f)
            quadTo(6.0f, 20.9f, 4.7f, 19.6f); close()
        }
        canvas.drawPath(brush, stroke)
        canvas.drawLine(11.7f, 9.2f, 15.2f, 12.7f, stroke)
        canvas.drawPath(Path().apply { moveTo(4.2f, 17.2f); lineTo(2.9f, 20.7f); lineTo(6.5f, 19.8f) }, stroke)
        // Small eraser block to make the quick-switch meaning explicit.
        val eraser = Path().apply {
            moveTo(15.8f, 14.0f); lineTo(19.2f, 10.6f); lineTo(22.0f, 13.4f); lineTo(18.6f, 16.8f); close()
        }
        canvas.drawPath(eraser, stroke)
        canvas.drawLine(17.2f, 15.4f, 20.0f, 12.6f, stroke)
        canvas.restoreToCount(save)
    }
}
