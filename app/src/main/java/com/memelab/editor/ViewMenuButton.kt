package com.memelab.editor

import android.content.Context
import android.graphics.*
import android.view.View

/** Circular View Menu toolbar button with two toggle-slider glyphs. */
class ViewMenuButton(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private var opened = false
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 2f*density; strokeCap = Paint.Cap.ROUND }
    fun setOpened(value: Boolean) { opened=value; invalidate() }
    override fun onDraw(canvas: Canvas) {
        val cx=width/2f; val cy=height/2f
        bg.color = if(opened) Color.rgb(65,125,190) else Color.argb(205,55,55,60)
        canvas.drawCircle(cx,cy,minOf(width,height)*.43f,bg)
        for (row in 0..1) {
            val y=cy+(row-0.5f)*9f*density
            canvas.drawLine(cx-8f*density,y,cx+8f*density,y,line)
            val knobX=if(row==0) cx-3f*density else cx+3f*density
            canvas.drawCircle(knobX,y,2.5f*density,Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE })
        }
    }
}
