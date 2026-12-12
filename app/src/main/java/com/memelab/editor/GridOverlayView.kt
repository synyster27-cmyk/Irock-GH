package com.memelab.editor

import android.content.Context
import android.graphics.*
import android.view.View

/** Non-destructive grid and optional pixel-boundary overlay. */
class GridOverlayView(context: Context, private val canvasView: MemeCanvasView, private val state: ViewSettingsState) : View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { style=Paint.Style.STROKE }
    init { isClickable=false; importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w=canvasView.documentWidth(); val h=canvasView.documentHeight(); if(w<=0||h<=0) return
        val scale=canvasView.viewportScale(); val ox=canvasView.viewportOffsetX(); val oy=canvasView.viewportOffsetY()
        val save=c.save(); c.translate(ox,oy); c.scale(scale,scale)
        if(state.isGridVisible) {
            paint.color=state.gridConfig.color; paint.alpha=(state.gridConfig.opacity.coerceIn(0,100)*255/100); paint.strokeWidth=1f/scale.coerceAtLeast(.01f)
            val step=state.gridConfig.spacingPx.coerceIn(4,512)
            var x=0; while(x<=w){c.drawLine(x.toFloat(),0f,x.toFloat(),h.toFloat(),paint);x+=step}
            var y=0; while(y<=h){c.drawLine(0f,y.toFloat(),w.toFloat(),y.toFloat(),paint);y+=step}
        }
        // Pixel markers appear only when the effective viewport scale reaches 400%.
        if(scale>=4f && state.displayWhenZoomed!=ViewSettingsState.DisplayWhenZoomed.NONE) {
            paint.color=0x55707070; paint.alpha=85; paint.strokeWidth=1f/scale
            if(state.displayWhenZoomed==ViewSettingsState.DisplayWhenZoomed.GRID) {
                for(x in 0..w) c.drawLine(x.toFloat(),0f,x.toFloat(),h.toFloat(),paint)
                for(y in 0..h) c.drawLine(0f,y.toFloat(),w.toFloat(),y.toFloat(),paint)
            } else {
                paint.style=Paint.Style.FILL
                val stride=maxOf(1, maxOf(w,h)/220)
                var y=0; while(y<h){ var x=0; while(x<w){ c.drawCircle(x+.5f,y+.5f,.10f,paint); x+=stride }; y+=stride }
                paint.style=Paint.Style.STROKE
            }
        }
        c.restoreToCount(save)
    }
}
