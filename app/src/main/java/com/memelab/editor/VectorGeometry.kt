package com.memelab.editor

import android.graphics.PointF
import kotlin.math.hypot

/** Exact De Casteljau operations for editable vector segments. */
object VectorGeometry {
    data class Cubic(val p0: PointF, val p1: PointF, val p2: PointF, val p3: PointF)
    data class Split(val left: Cubic, val right: Cubic)

    fun split(c: Cubic, t0: Float): Split {
        val t=t0.coerceIn(0.000001f,0.999999f); fun mix(a:PointF,b:PointF)=PointF(a.x+(b.x-a.x)*t,a.y+(b.y-a.y)*t)
        val a=mix(c.p0,c.p1); val b=mix(c.p1,c.p2); val d=mix(c.p2,c.p3)
        val e=mix(a,b); val f=mix(b,d); val m=mix(e,f)
        return Split(Cubic(c.p0,a,e,m),Cubic(m,f,d,c.p3))
    }
    fun subcurve(c:Cubic, from:Float, to:Float):Cubic {
        val a=from.coerceIn(0f,1f); val b=to.coerceIn(a,1f)
        if(a<=0f && b>=1f) return c
        val right=if(a<=0f)c else split(c,a).right
        val local=if(a>=1f) 0f else ((b-a)/(1f-a)).coerceIn(0f,1f)
        return if(local>=1f) right else split(right,local).left
    }
    fun commandToCubic(start:PointF, command:VectorCommand):Cubic? = when(command) {
        is VectorCommand.Line -> Cubic(start,PointF(start.x+(command.x-start.x)/3f,start.y+(command.y-start.y)/3f),PointF(start.x+2f*(command.x-start.x)/3f,start.y+2f*(command.y-start.y)/3f),PointF(command.x,command.y))
        is VectorCommand.Quad -> { val end=PointF(command.x,command.y); val q=PointF(command.cx,command.cy); Cubic(start,PointF(start.x+2f*(q.x-start.x)/3f,start.y+2f*(q.y-start.y)/3f),PointF(end.x+2f*(q.x-end.x)/3f,end.y+2f*(q.y-end.y)/3f),end) }
        is VectorCommand.Cubic -> Cubic(start,PointF(command.c1x,command.c1y),PointF(command.c2x,command.c2y),PointF(command.x,command.y))
        else -> null
    }
    fun toCommand(c:Cubic)=VectorCommand.Cubic(c.p1.x,c.p1.y,c.p2.x,c.p2.y,c.p3.x,c.p3.y)
    fun point(c:Cubic,t:Float):PointF { val u=1-t; val a=u*u*u; val b=3*u*u*t; val d=3*u*t*t; val e=t*t*t; return PointF(a*c.p0.x+b*c.p1.x+d*c.p2.x+e*c.p3.x,a*c.p0.y+b*c.p1.y+d*c.p2.y+e*c.p3.y) }
    fun distanceToSegment(p:PointF,a:PointF,b:PointF):Float { val dx=b.x-a.x; val dy=b.y-a.y; val den=dx*dx+dy*dy; val t=if(den<1e-8f)0f else (((p.x-a.x)*dx+(p.y-a.y)*dy)/den).coerceIn(0f,1f); return hypot(p.x-(a.x+t*dx),p.y-(a.y+t*dy)) }
}

/** Inserts an anchor on any L/Q/C segment. Curves are split exactly; geometry is unchanged. */
fun VectorObject.insertAnchor(segmentCommandIndex:Int,t:Float=0.5f):Int? {
    if(segmentCommandIndex !in commands.indices || t<=0f || t>=1f) return null
    val end=commands[segmentCommandIndex]
    val startCommand=commands.subList(0,segmentCommandIndex).lastOrNull { it is VectorCommand.Move || it is VectorCommand.Line || it is VectorCommand.Quad || it is VectorCommand.Cubic } ?: return null
    val start=when(startCommand){ is VectorCommand.Move->PointF(startCommand.x,startCommand.y);is VectorCommand.Line->PointF(startCommand.x,startCommand.y);is VectorCommand.Quad->PointF(startCommand.x,startCommand.y);is VectorCommand.Cubic->PointF(startCommand.x,startCommand.y);else->return null }
    val cubic=VectorGeometry.commandToCubic(start,end) ?: return null
    val halves=VectorGeometry.split(cubic,t)
    val left=VectorGeometry.toCommand(halves.left); val right=VectorGeometry.toCommand(halves.right)
    commands[segmentCommandIndex]=left
    commands.add(segmentCommandIndex+1,right)
    return segmentCommandIndex+1
}

/** Erases portions of line/quad/cubic segments under an eraser stroke while retaining exact Bézier fragments. */
fun VectorObject.eraseAlong(stroke:List<PointF>,radius:Float):Boolean {
    if(stroke.size<1 || radius<=0f) return false
    val out=mutableListOf<VectorCommand>(); var current:PointF?=null; var changed=false
    fun erased(p:PointF):Boolean = if(stroke.size==1) hypot(p.x-stroke[0].x,p.y-stroke[0].y)<=radius else stroke.zipWithNext().any { (a,b)->VectorGeometry.distanceToSegment(p,a,b)<=radius }
    for(cmd in commands) {
        if(cmd is VectorCommand.Move){out.add(cmd);current=PointF(cmd.x,cmd.y);continue}
        if(cmd is VectorCommand.Close){out.add(cmd);continue}
        val start=current ?: continue
        val cubic=VectorGeometry.commandToCubic(start,cmd) ?: continue
        val steps=96; val flags=(0..steps).map { erased(VectorGeometry.point(cubic,it.toFloat()/steps)) }
        if(flags.none { it }) { out.add(cmd);current=when(cmd){is VectorCommand.Line->PointF(cmd.x,cmd.y);is VectorCommand.Quad->PointF(cmd.x,cmd.y);is VectorCommand.Cubic->PointF(cmd.x,cmd.y);else->current};continue }
        changed=true
        var i=0
        while(i<=steps){ while(i<=steps && flags[i]) i++; if(i>steps) break; val begin=i; while(i<=steps && !flags[i]) i++; val finish=i-1
            val t0=(begin.toFloat()/steps).coerceIn(0f,1f); val t1=(finish.toFloat()/steps).coerceIn(0f,1f)
            if(t1-t0>0.002f){ val fragment=VectorGeometry.subcurve(cubic,t0,t1); out.add(VectorCommand.Move(fragment.p0.x,fragment.p0.y)); out.add(VectorGeometry.toCommand(fragment)) }
        }
        current=when(cmd){is VectorCommand.Line->PointF(cmd.x,cmd.y);is VectorCommand.Quad->PointF(cmd.x,cmd.y);is VectorCommand.Cubic->PointF(cmd.x,cmd.y);else->current}
    }
    if(changed){commands.clear();commands.addAll(out)}
    return changed
}
