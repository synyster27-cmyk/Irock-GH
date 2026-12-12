package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.FrameLayout

/** Circular bottom-toolbar control for entering fullscreen canvas view. */
class FullscreenButton(context: Context) : FrameLayout(context) {
    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Fullscreen View"
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(184, 70, 70, 70))
            setStroke(dp(1), Color.argb(64, 255, 255, 255))
        }
        addView(FullscreenGlyph(context, true), LayoutParams(dp(24), dp(24), android.view.Gravity.CENTER))
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

/** Small corner control shown only while the editor is fullscreen. */
class ExitFullscreenFloatingButton(context: Context) : FrameLayout(context) {
    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Exit Fullscreen"
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(166, 48, 48, 48))
            setStroke(dp(1), Color.argb(70, 255, 255, 255))
        }
        elevation = dp(8).toFloat()
        addView(FullscreenGlyph(context, false), LayoutParams(dp(24), dp(24), android.view.Gravity.CENTER))
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}

private class FullscreenGlyph(context: Context, private val expand: Boolean) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val p = Path()
        if (expand) {
            // Four diagonal corner arrows pointing outward.
            p.moveTo(4*d, 9*d); p.lineTo(4*d, 4*d); p.lineTo(9*d, 4*d)
            p.moveTo(4*d, 4*d); p.lineTo(9*d, 9*d)
            p.moveTo(15*d, 4*d); p.lineTo(20*d, 4*d); p.lineTo(20*d, 9*d)
            p.moveTo(20*d, 4*d); p.lineTo(15*d, 9*d)
            p.moveTo(4*d, 15*d); p.lineTo(4*d, 20*d); p.lineTo(9*d, 20*d)
            p.moveTo(4*d, 20*d); p.lineTo(9*d, 15*d)
            p.moveTo(15*d, 20*d); p.lineTo(20*d, 20*d); p.lineTo(20*d, 15*d)
            p.moveTo(20*d, 20*d); p.lineTo(15*d, 15*d)
        } else {
            // Four diagonal corner arrows pointing inward.
            p.moveTo(3*d, 8*d); p.lineTo(8*d, 8*d); p.lineTo(8*d, 3*d)
            p.moveTo(8*d, 8*d); p.lineTo(3*d, 3*d)
            p.moveTo(21*d, 8*d); p.lineTo(16*d, 8*d); p.lineTo(16*d, 3*d)
            p.moveTo(16*d, 8*d); p.lineTo(21*d, 3*d)
            p.moveTo(3*d, 16*d); p.lineTo(8*d, 16*d); p.lineTo(8*d, 21*d)
            p.moveTo(8*d, 16*d); p.lineTo(3*d, 21*d)
            p.moveTo(21*d, 16*d); p.lineTo(16*d, 16*d); p.lineTo(16*d, 21*d)
            p.moveTo(16*d, 16*d); p.lineTo(21*d, 21*d)
        }
        canvas.drawPath(p, paint)
    }
}
