package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Circular toolbar button with the ibis-style overlapping square and circle glyph. */
class ShapeToolButton(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var opened = false
    private var active = false

    fun setOpened(value: Boolean) { opened = value; invalidate() }
    fun setActive(value: Boolean) { active = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        paint.style = Paint.Style.FILL
        paint.color = if (opened) 0xFF417DBE.toInt() else 0xB8464646.toInt()
        canvas.drawCircle(cx, cy, minOf(width, height) * .43f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.6f * d
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = Color.WHITE
        // Square sits behind the circle, matching the requested overlapping mark.
        canvas.drawRect(cx - 9*d, cy - 9*d, cx + 3*d, cy + 3*d, paint)
        canvas.drawCircle(cx + 4*d, cy + 4*d, 7*d, paint)
        if (active && !opened) {
            paint.style = Paint.Style.FILL
            paint.color = 0xFF65C6FF.toInt()
            canvas.drawCircle(cx + 12*d, cy - 12*d, 3*d, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1*d
            canvas.drawCircle(cx + 12*d, cy - 12*d, 4.5f*d, paint)
        }
    }
}
