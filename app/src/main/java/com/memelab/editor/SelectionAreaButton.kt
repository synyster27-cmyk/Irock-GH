package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Circular toolbar button with a marching-ants selection-square glyph. */
class SelectionAreaButton(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private var opened = false
    private var selected = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun setOpened(value: Boolean) { opened = value; invalidate() }
    fun setSelectionActive(value: Boolean) { selected = value; invalidate() }
    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        paint.style = Paint.Style.FILL
        paint.color = if (opened) 0xFF417DBE.toInt() else 0xD237373C.toInt()
        canvas.drawCircle(cx, cy, minOf(width, height) * .43f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.8f * d
        paint.color = Color.WHITE
        paint.pathEffect = DashPathEffect(floatArrayOf(2.4f*d, 2.2f*d), 0f)
        val r = 8f*d
        canvas.drawRect(cx-r, cy-r, cx+r, cy+r, paint)
        paint.pathEffect = null
        if (selected) {
            paint.style = Paint.Style.FILL
            paint.color = 0xFF65C6FF.toInt()
            canvas.drawCircle(cx + 12f*d, cy - 12f*d, 3.2f*d, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1f*d
            canvas.drawCircle(cx + 12f*d, cy - 12f*d, 4.5f*d, paint)
        }
    }
}
