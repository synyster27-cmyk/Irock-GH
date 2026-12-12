package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Compact bottom-toolbar layer button with a live layer-count badge. */
class LayerButton(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    var layerCount: Int = 1
        set(value) { field = value.coerceAtLeast(0); invalidate() }
    var opened: Boolean = false
        set(value) { field = value; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f; val cy = height / 2f
        val r = 19f * density
        p.style = Paint.Style.FILL
        p.color = if (opened) Color.rgb(110,110,110) else Color.argb(184,70,70,70)
        canvas.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = density
        p.color = if (opened) Color.WHITE else Color.argb(64,255,255,255)
        canvas.drawCircle(cx, cy, r - density/2f, p)
        p.color = Color.WHITE; p.strokeWidth = 1.6f*density; p.strokeJoin = Paint.Join.ROUND; p.strokeCap = Paint.Cap.ROUND
        val s = density
        val a = Path().apply { moveTo(cx-9*s,cy-5*s); lineTo(cx,cy-10*s); lineTo(cx+9*s,cy-5*s); lineTo(cx,cy); close() }
        val b = Path().apply { moveTo(cx-9*s,cy); lineTo(cx,cy+5*s); lineTo(cx+9*s,cy); }
        val c = Path().apply { moveTo(cx-9*s,cy+5*s); lineTo(cx,cy+10*s); lineTo(cx+9*s,cy+5*s); }
        p.style = Paint.Style.STROKE
        canvas.drawPath(a,p); canvas.drawPath(b,p); canvas.drawPath(c,p)
        // Count badge sits at the lower-right edge without obscuring the layer glyph.
        p.style = Paint.Style.FILL; p.color = Color.rgb(35,35,35)
        canvas.drawRoundRect(RectF(cx+5*s,cy+7*s,cx+18*s,cy+19*s),5*s,5*s,p)
        p.color = Color.WHITE; p.textSize = 8*s; p.textAlign = Paint.Align.CENTER; p.typeface = android.graphics.Typeface.DEFAULT_BOLD
        canvas.drawText(if (layerCount > 99) "99+" else layerCount.toString(), cx+11.5f*s, cy+15.8f*s, p)
    }
}
