package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Circular top-toolbar stabilizer button with a finger-touching-a-curve glyph. */
class StabilizerButton(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var opened = false
    private var active = false
    fun setOpened(value: Boolean) { opened = value; invalidate() }
    fun setSettingsActive(value: Boolean) { active = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        paint.style = Paint.Style.FILL
        paint.color = if (opened) 0xFF417DBE.toInt() else 0xD237373C.toInt()
        canvas.drawCircle(cx, cy, minOf(width, height) * .43f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = 1.8f * d
        paint.color = Color.WHITE
        val curve = Path().apply {
            moveTo(cx - 11*d, cy + 5*d)
            cubicTo(cx - 7*d, cy - 7*d, cx - 2*d, cy + 10*d, cx + 3*d, cy - 2*d)
            cubicTo(cx + 6*d, cy - 9*d, cx + 9*d, cy - 5*d, cx + 11*d, cy - 1*d)
        }
        canvas.drawPath(curve, paint)
        // Upright index finger and fingertip touching the wavy stroke.
        val finger = Path().apply {
            moveTo(cx - 1*d, cy + 10*d); lineTo(cx - 1*d, cy - 8*d)
            cubicTo(cx - 1*d, cy - 12*d, cx + 5*d, cy - 12*d, cx + 5*d, cy - 8*d)
            lineTo(cx + 5*d, cy - 1*d)
        }
        canvas.drawPath(finger, paint)
        if (active && !opened) {
            paint.style = Paint.Style.FILL
            paint.color = 0xFF65C6FF.toInt()
            canvas.drawCircle(cx + 12*d, cy - 12*d, 3*d, paint)
        }
    }
}
