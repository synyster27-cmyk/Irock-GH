package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.FrameLayout
import android.view.Gravity

/** Far-right bottom toolbar button that opens save/exit actions. */
class BackMenuButton(context: Context) : FrameLayout(context) {
    private var opened = false
    init {
        isClickable = true; isFocusable = true; contentDescription = "Back / Menu"
        addView(BackArrowGlyph(context), LayoutParams(dp(24), dp(24), Gravity.CENTER))
        refresh()
    }
    fun setOpened(value: Boolean) { opened = value; refresh() }
    private fun refresh() {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (opened) Color.argb(217,110,110,110) else Color.argb(184,70,70,70))
            setStroke(dp(1), if (opened) Color.WHITE else Color.argb(64,255,255,255))
        }
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

private class BackArrowGlyph(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE
        strokeWidth = 1.6f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val p = Path().apply {
            moveTo(19*d,12*d); lineTo(5*d,12*d)
            moveTo(5*d,12*d); lineTo(11*d,6*d)
            moveTo(5*d,12*d); lineTo(11*d,18*d)
        }
        canvas.drawPath(p, paint)
    }
}
