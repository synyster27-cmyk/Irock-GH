package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/** Circular ibis-style toolbar control. Disabled controls remain visible but ignore taps. */
class UndoRedoToolbarButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    /** true draws Undo; false draws Redo. */
    private val undo: Boolean = true
) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(190, 55, 55, 60) }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var historyEnabled = false

    init {
        isClickable = true
        isFocusable = true
        contentDescription = if (undo) "Undo" else "Redo"
        setHistoryEnabled(false)
    }

    fun setHistoryEnabled(enabled: Boolean) {
        historyEnabled = enabled
        isEnabled = enabled
        alpha = if (enabled) 1f else 0.38f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) * 0.43f
        canvas.drawCircle(cx, cy, radius, backgroundPaint)

        // Draw a smooth curved arrow. The mirrored path gives the matching Redo icon.
        val direction = if (undo) 1f else -1f
        fun x(value: Float) = cx + value * density * direction
        val path = Path().apply {
            moveTo(x(5f), cy - 6f * density)
            cubicTo(x(0f), cy - 10f * density, x(-8f), cy - 7f * density, x(-8f), cy)
            cubicTo(x(-8f), cy + 6f * density, x(-2f), cy + 8f * density, x(5f), cy + 6f * density)
            moveTo(x(-8f), cy)
            lineTo(x(-8f), cy - 5f * density)
            moveTo(x(-8f), cy)
            lineTo(x(-3f), cy)
        }
        canvas.drawPath(path, iconPaint)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return historyEnabled
    }
}
