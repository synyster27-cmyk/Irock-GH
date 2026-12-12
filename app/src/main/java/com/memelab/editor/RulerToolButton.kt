package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

class RulerToolButton(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var opened = false; private var active = false
    fun setOpened(v:Boolean) { opened=v; invalidate() }
    fun setActive(v:Boolean) { active=v; invalidate() }
    override fun onDraw(canvas: Canvas) {
        val cx=width/2f; val cy=height/2f; p.style=Paint.Style.FILL; p.color=if(opened) 0xFF417DBE.toInt() else 0xB8464646.toInt(); canvas.drawCircle(cx,cy,minOf(width,height)*.43f,p)
        p.style=Paint.Style.STROKE; p.strokeWidth=1.6f*d; p.strokeCap=Paint.Cap.ROUND; p.strokeJoin=Paint.Join.ROUND; p.color=Color.WHITE
        val save=canvas.save(); canvas.rotate(-42f,cx,cy); canvas.drawRoundRect(cx-5*d,cy-13*d,cx+5*d,cy+13*d,2*d,2*d,p)
        for(i in 0..5) { val y=cy-9*d+i*4*d; canvas.drawLine(cx-5*d,y,cx+if(i%2==0) 1*d else -1*d,y,p) }; canvas.restoreToCount(save)
        if(active&&!opened){p.style=Paint.Style.FILL;p.color=0xFF65C6FF.toInt();canvas.drawCircle(cx+12*d,cy-12*d,3*d,p)}
    }
}
