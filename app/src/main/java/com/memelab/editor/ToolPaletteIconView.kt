package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Crisp white line-art icons for Ava's floating two-column tool palette. */
class ToolPaletteIconView(context: Context, private var kind: String) : View(context), AppUiThemeAwareView {
    var isSelectedForPalette: Boolean = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
    }
    fun setKind(value: String) { kind = value; invalidate() }
    fun setTintColor(color: Int) { p.color = color; fill.color = color; invalidate() }

    override fun applyAppUiTheme(theme: Int) {
        val tint = when (theme) {
            AppUiTheme.MATTE_STUDIO_GRAY -> if (isSelectedForPalette) 0xFF83A9D8.toInt() else 0xFFE0E5EC.toInt()
            AppUiTheme.OBSIDIAN_STUDIO -> if (isSelectedForPalette) 0xFFB5D2F5.toInt() else 0xFFE4EAF2.toInt()
            else -> if (isSelectedForPalette) android.graphics.Color.rgb(34, 34, 34) else android.graphics.Color.WHITE
        }
        setTintColor(tint)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat() * .88f
        val save = canvas.save()
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.scale(side / 48f, side / 48f)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = canvas.drawLine(x1,y1,x2,y2,p)
        fun circle(x: Float,y: Float,r: Float) = canvas.drawCircle(x,y,r,p)
        fun rect(l: Float,t: Float,r: Float,b: Float, radius: Float=2f) = canvas.drawRoundRect(RectF(l,t,r,b),radius,radius,p)
        fun path(vararg pts: Float) { val q=Path(); q.moveTo(pts[0],pts[1]); var i=2; while(i<pts.size){q.lineTo(pts[i],pts[i+1]);i+=2}; canvas.drawPath(q,p) }
        when(kind) {
            "transform" -> { line(24f,5f,24f,43f); line(5f,24f,43f,24f); path(18f,11f,24f,5f,30f,11f); path(18f,37f,24f,43f,30f,37f); path(11f,18f,5f,24f,11f,30f); path(37f,18f,43f,24f,37f,30f) }
            "wand" -> { path(10f,37f,35f,12f); path(31f,8f,34f,3f,37f,8f,42f,11f,37f,14f,34f,19f,31f,14f,26f,11f,31f,8f); line(8f,8f,12f,12f); line(6f,17f,10f,17f); line(40f,32f,44f,36f) }
            "lasso" -> { val q=Path(); q.moveTo(36f,13f); q.cubicTo(30f,3f,8f,7f,7f,22f); q.cubicTo(6f,35f,26f,37f,35f,27f); q.cubicTo(41f,20f,34f,16f,27f,20f); canvas.drawPath(q,p); path(15f,34f,10f,42f,19f,39f) }
            "filter" -> { rect(5f,7f,43f,41f,5f); line(10f,32f,18f,22f); line(18f,22f,25f,29f); line(25f,29f,34f,16f); line(10f,13f,18f,13f) }
            "brush" -> { path(9f,37f,14f,29f,31f,12f,37f,18f,20f,35f,9f,37f); path(7f,40f,14f,38f,10f,34f); line(29f,10f,35f,16f) }
            "eraser" -> { path(8f,28f,25f,10f,40f,25f,24f,41f,8f,28f); line(18f,34f,32f,20f); line(20f,41f,40f,41f) }
            "smudge" -> { path(9f,30f,15f,18f,22f,22f,27f,14f,34f,19f,39f,29f); path(12f,31f,18f,38f,29f,38f,37f,31f); line(20f,8f,20f,15f); line(32f,7f,29f,14f) }
            "blur" -> { path(24f,5f,15f,19f,13f,27f,18f,36f,24f,40f,30f,36f,35f,27f,33f,19f,24f,5f); line(19f,28f,29f,28f) }
            "healing" -> { path(8f,29f,27f,10f,39f,22f,20f,41f,8f,29f); line(14f,23f,26f,35f); circle(33f,16f,2f) }
            "clone" -> { rect(8f,12f,34f,38f,3f); rect(16f,6f,40f,32f,3f); line(21f,13f,35f,27f); line(35f,13f,21f,27f) }
            "vector_pen" -> { path(7f,38f,15f,14f,29f,10f,41f,28f); line(5f,38f,9f,38f); line(39f,28f,43f,28f) }
            "special" -> { path(7f,36f,28f,15f,35f,22f,14f,43f,7f,36f); line(34f,5f,34f,15f); line(29f,10f,39f,10f); line(39f,25f,39f,33f); line(35f,29f,43f,29f) }
            "bucket" -> { path(10f,20f,24f,7f,40f,23f,26f,37f,10f,20f); path(7f,39f,18f,39f,21f,35f); path(35f,30f,38f,35f,36f,40f,31f,40f,29f,36f,35f,30f) }
            "vector" -> { rect(6f,8f,42f,40f,2f); circle(24f,24f,10f); line(7f,40f,41f,8f) }
            "text" -> { p.style=Paint.Style.FILL; p.textSize=36f; canvas.drawText("T",8f,38f,p); p.style=Paint.Style.STROKE; p.textSize=12f; line(8f,8f,40f,8f) }
            "frame" -> { rect(6f,7f,42f,41f,2f); line(6f,25f,42f,25f); line(25f,25f,25f,41f); line(6f,25f,25f,7f) }
            "eyedropper" -> { path(11f,34f,30f,15f,37f,22f,18f,41f,11f,34f); line(27f,18f,34f,25f); line(8f,42f,15f,35f); circle(36f,10f,3f) }
            "canvas" -> { rect(6f,6f,42f,42f,2f); line(6f,18f,42f,18f); line(18f,18f,18f,42f); line(30f,18f,30f,42f); line(6f,30f,42f,30f) }
            "settings" -> { circle(24f,24f,8f); circle(24f,24f,3f); for (a in 0 until 8) { val angle = Math.toRadians(a * 45.0); val x1 = 24f + kotlin.math.cos(angle).toFloat()*11f; val y1 = 24f + kotlin.math.sin(angle).toFloat()*11f; val x2 = 24f + kotlin.math.cos(angle).toFloat()*17f; val y2 = 24f + kotlin.math.sin(angle).toFloat()*17f; line(x1,y1,x2,y2) } }
            "properties" -> { line(8f,12f,40f,12f); line(8f,24f,40f,24f); line(8f,36f,40f,36f); circle(19f,12f,4f); circle(31f,24f,4f); circle(15f,36f,4f) }
        }
        canvas.restoreToCount(save)
    }
}
