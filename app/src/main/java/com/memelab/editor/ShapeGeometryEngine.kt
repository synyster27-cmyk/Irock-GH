package com.memelab.editor

import android.graphics.PointF
import kotlin.math.*

/** Geometry utilities shared by the Shape Tool preview and final vector commit. */
object ShapeGeometryEngine {
    fun buildCommands(
        shape: String,
        start: PointF,
        end: PointF,
        state: ShapeToolState,
        freehand: List<PointF> = emptyList()
    ): List<VectorCommand> {
        val left = min(start.x, end.x); val right = max(start.x, end.x)
        val top = min(start.y, end.y); val bottom = max(start.y, end.y)
        val w = (right-left).coerceAtLeast(1f); val h = (bottom-top).coerceAtLeast(1f)
        val cx = (left+right)/2f; val cy = (top+bottom)/2f
        fun polygon(points: List<PointF>, close: Boolean = true): List<VectorCommand> = buildList {
            if (points.isEmpty()) return@buildList
            add(VectorCommand.Move(points.first().x, points.first().y))
            points.drop(1).forEach { add(VectorCommand.Line(it.x,it.y)) }
            if (close) add(VectorCommand.Close)
        }
        fun ellipse(rx: Float, ry: Float): List<VectorCommand> {
            val k = 0.5522848f
            return listOf(
                VectorCommand.Move(cx+rx,cy),
                VectorCommand.Cubic(cx+rx,cy+k*ry,cx+k*rx,cy+ry,cx,cy+ry),
                VectorCommand.Cubic(cx-k*rx,cy+ry,cx-rx,cy+k*ry,cx-rx,cy),
                VectorCommand.Cubic(cx-rx,cy-k*ry,cx-k*rx,cy-ry,cx,cy-ry),
                VectorCommand.Cubic(cx+k*rx,cy-ry,cx+rx,cy-k*ry,cx+rx,cy), VectorCommand.Close
            )
        }
        return when (shape) {
            "Line" -> listOf(VectorCommand.Move(start.x,start.y), VectorCommand.Line(end.x,end.y))
            "Rectangle" -> polygon(listOf(PointF(left,top),PointF(right,top),PointF(right,bottom),PointF(left,bottom)))
            "Circle" -> { val r=min(w,h)/2f; ellipse(r,r) }
            "Ellipse" -> ellipse(w/2f,h/2f)
            "Polygon" -> {
                val sides=state.polygonSides.coerceIn(ShapeToolState.POLYGON_MIN, ShapeToolState.POLYGON_MAX)
                polygon((0 until sides).map { i -> val a=-Math.PI/2+i*2*Math.PI/sides; PointF(cx+cos(a).toFloat()*w/2f,cy+sin(a).toFloat()*h/2f) })
            }
            "Arrow" -> {
                val angle=atan2(end.y-start.y,end.x-start.x); val head=(min(w,h)*0.28f).coerceAtLeast(8f)
                val a1=angle+Math.PI*0.82; val a2=angle-Math.PI*0.82
                listOf(VectorCommand.Move(start.x,start.y),VectorCommand.Line(end.x,end.y),VectorCommand.Move(end.x,end.y),VectorCommand.Line(end.x+cos(a1).toFloat()*head,end.y+sin(a1).toFloat()*head),VectorCommand.Move(end.x,end.y),VectorCommand.Line(end.x+cos(a2).toFloat()*head,end.y+sin(a2).toFloat()*head))
            }
            "Rounded Rectangle" -> {
                val r=(min(w,h)*state.cornerRadius.coerceIn(0,100)/200f).coerceAtMost(min(w,h)/2f)
                val k=0.5522848f
                listOf(VectorCommand.Move(left+r,top),VectorCommand.Line(right-r,top),VectorCommand.Cubic(right-r+k*r,top,right,top+r-k*r,right,top+r),VectorCommand.Line(right,bottom-r),VectorCommand.Cubic(right,bottom-r+k*r,right-r+k*r,bottom,right-r,bottom),VectorCommand.Line(left+r,bottom),VectorCommand.Cubic(left+r-k*r,bottom,left,bottom-r+k*r,left,bottom-r),VectorCommand.Line(left,top+r),VectorCommand.Cubic(left,top+r-k*r,left+r-k*r,top,left+r,top),VectorCommand.Close)
            }
            "Bezier Curve" -> {
                val dx = end.x - start.x; val dy = end.y - start.y
                listOf(VectorCommand.Move(start.x,start.y), VectorCommand.Cubic(
                    start.x + dx * 0.25f - dy * 0.20f, start.y + dy * 0.25f + dx * 0.20f,
                    start.x + dx * 0.75f + dy * 0.20f, start.y + dy * 0.75f - dx * 0.20f,
                    end.x, end.y
                ))
            }
            "Polyline" -> {
                val pts=decimate(freehand.ifEmpty { listOf(start,end) }, 2.5f)
                polygon(pts,false)
            }
            "Speech Bubble" -> {
                val r=min(w,h)*0.18f; val tailX=left+w*0.30f
                listOf(VectorCommand.Move(left+r,top),VectorCommand.Line(right-r,top),VectorCommand.Cubic(right-r/2,top,right,top+r/2,right,top+r),VectorCommand.Line(right,bottom-r),VectorCommand.Cubic(right,bottom-r/2,right-r/2,bottom,right-r,bottom),VectorCommand.Line(tailX+12f,bottom),VectorCommand.Line(tailX,bottom+min(h*0.22f,24f)),VectorCommand.Line(tailX-2f,bottom),VectorCommand.Line(left+r,bottom),VectorCommand.Cubic(left+r/2,bottom,left,bottom-r/2,left,bottom-r),VectorCommand.Line(left,top+r),VectorCommand.Cubic(left,top+r/2,left+r/2,top,left+r,top),VectorCommand.Close)
            }
            else -> emptyList()
        }
    }

    /** Classifies a freehand path using endpoint straightness, closure, radial variance and corner count. */
    fun detectSmartShape(points: List<PointF>, config: SmartShapeConfig, holdMs: Long): String? {
        if (points.size < 4 || holdMs < config.holdDelayMs) return null
        val first=points.first(); val last=points.last()
        val left=points.minOf { it.x }; val right=points.maxOf { it.x }
        val top=points.minOf { it.y }; val bottom=points.maxOf { it.y }
        val w=(right-left).coerceAtLeast(1f); val h=(bottom-top).coerceAtLeast(1f); val diag=hypot(w,h).coerceAtLeast(1f)
        val pathLength=points.zipWithNext().sumOf { hypot((it.second.x-it.first.x).toDouble(),(it.second.y-it.first.y).toDouble()) }.toFloat().coerceAtLeast(1f)
        val endpointDistance=hypot(last.x-first.x,last.y-first.y)
        if (config.recognizeLine && endpointDistance/pathLength > 0.94f) return "Line"
        val closed=endpointDistance < diag*0.24f
        if (!closed) return null
        val corners=countCorners(points)
        // Polygonal corners take precedence over radial similarity: a regular hexagon
        // is also radially symmetric, but should remain a polygon rather than a circle.
        if (corners == 3) return if (config.recognizeTriangle) "Triangle" else null
        if (config.recognizeRectanglePolygon && corners >= 4) {
            return if (corners == 4) "Rectangle" else "Polygon"
        }
        val cx=(left+right)/2f; val cy=(top+bottom)/2f
        // Normalize each axis by its own half-extent. True circles/ellipses stay near
        // radius 1, while rectangular corners produce a larger radial variance.
        val normalizedRadii=points.map { hypot((it.x-cx)/(w/2f), (it.y-cy)/(h/2f)) }
        val mean=normalizedRadii.average().toFloat().coerceAtLeast(0.001f)
        val variation=sqrt(normalizedRadii.map { (it-mean).pow(2) }.average().toFloat())/mean
        if (config.recognizeCircleEllipse && variation < 0.10f) return if (abs(w-h)/max(w,h) < 0.18f) "Circle" else "Ellipse"
        return null
    }

    /** Returns the approximate vertex count for a recognized freehand polygon. */
    fun estimatePolygonSides(points: List<PointF>): Int = countCorners(points).coerceIn(3, 12)

    /** Counts meaningful turns after removing near-duplicate samples and the closing duplicate. */
    private fun countCorners(points: List<PointF>): Int {
        if (points.size < 4) return 0
        val clean = mutableListOf<PointF>()
        points.forEach { point ->
            if (clean.isEmpty() || hypot(point.x-clean.last().x, point.y-clean.last().y) >= 2.5f) clean.add(point)
        }
        if (clean.size > 3 && hypot(clean.first().x-clean.last().x, clean.first().y-clean.last().y) < 0.20f * hypot(
                (clean.maxOf { it.x }-clean.minOf { it.x }).coerceAtLeast(1f),
                (clean.maxOf { it.y }-clean.minOf { it.y }).coerceAtLeast(1f))) clean.removeAt(clean.lastIndex)
        if (clean.size < 3) return 0
        var corners = 0
        for (i in clean.indices) {
            val a = clean[(i-1+clean.size)%clean.size]
            val b = clean[i]
            val c = clean[(i+1)%clean.size]
            val abx=b.x-a.x; val aby=b.y-a.y; val bcx=c.x-b.x; val bcy=c.y-b.y
            val denom=hypot(abx,aby)*hypot(bcx,bcy)
            if (denom > 1f) {
                val turn = acos(((abx*bcx+aby*bcy)/denom).coerceIn(-1f,1f))
                if (turn > 0.55f) corners++
            }
        }
        return corners.coerceIn(0,12)
    }

    private fun decimate(points: List<PointF>, minDistance: Float): List<PointF> {
        if (points.size < 3) return points
        val out=mutableListOf(points.first()); points.drop(1).forEach { p -> if (hypot(p.x-out.last().x,p.y-out.last().y) >= minDistance) out.add(p) }
        if (out.last() != points.last()) out.add(points.last())
        return out
    }
}
