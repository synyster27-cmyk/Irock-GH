package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** Circular top-toolbar Material button with a crisp framed-landscape glyph. */
class MaterialToolButton(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var opened = false
    fun setOpened(value: Boolean) { opened = value; invalidate() }
    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        p.style = Paint.Style.FILL; p.color = if (opened) 0xFF417DBE.toInt() else 0xB8464646.toInt()
        canvas.drawCircle(cx, cy, minOf(width, height) * .43f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = Color.WHITE
        val r = android.graphics.RectF(cx - 11*d, cy - 8*d, cx + 11*d, cy + 8*d)
        canvas.drawRoundRect(r, 2*d, 2*d, p)
        canvas.drawCircle(cx + 5*d, cy - 3*d, 1.8f*d, p)
        val hill = Path().apply { moveTo(cx - 8*d, cy + 5*d); lineTo(cx - 3*d, cy); lineTo(cx + 1*d, cy + 3*d); lineTo(cx + 4*d, cy + 1*d); lineTo(cx + 9*d, cy + 6*d) }
        canvas.drawPath(hill, p)
    }
}
