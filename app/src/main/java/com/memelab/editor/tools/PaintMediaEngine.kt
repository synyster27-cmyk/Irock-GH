package com.memelab.editor.tools

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import kotlin.math.*

/** Stage 7 opaque paint deposition. Streams short brush dabs and bristle tracks; no canvas-sized buffers. */
object PaintMediaEngine {
    enum class Kind { OIL, ACRYLIC, GOUACHE, FLAT, DRY }

    private fun noise(x: Int, y: Int, k: Int): Float {
        var n = x * 374761393 + y * 668265263 + k * 1442695041.toInt()
        n = (n xor (n ushr 13)) * 1274126177
        n = n xor (n ushr 16)
        return (n and 0x7fffffff) / 2147483647f
    }

    fun draw(canvas: Canvas, points: List<PointF>, pressures: List<Float>, speeds: List<Float>,
             size: Float, color: Int, alpha: Int, kind: Kind, fingerDynamics: Boolean,
             pressureSensitivity: Int = 45) {
        if (points.isEmpty() || size <= 0f || alpha <= 0) return
        val base = when (kind) { Kind.OIL -> 1.22f; Kind.ACRYLIC -> 1.12f; Kind.GOUACHE -> 1.08f; Kind.FLAT -> 1.45f; Kind.DRY -> 1.05f }
        val spacing = max(1f, size * if (kind == Kind.DRY) .18f else .12f)
        val body = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            this.color = color; this.alpha = (alpha * when(kind) { Kind.OIL -> .96f; Kind.ACRYLIC -> 1f; Kind.GOUACHE -> .94f; Kind.FLAT -> .96f; Kind.DRY -> .72f }).roundToInt().coerceIn(0,255)
            style = Paint.Style.FILL
        }
        val bristle = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val sensitivity = pressureSensitivity.coerceIn(0,100) / 100f
        var travelled = 0f
        var stampIndex = 0
        fun stamp(x: Float, y: Float, angle: Float, pressureRaw: Float, speedRaw: Float) {
            val pressure = pressureRaw.coerceIn(0f,1f)
            val speed = if (fingerDynamics) BrushResponseCurves.speed(BrushResponseCurves.Material.PAINT, speedRaw) else speedRaw.coerceIn(0f,1f)
            val dynamics = if (fingerDynamics) .62f + (1f-speed)*.48f else 1f-sensitivity*(1f-pressure)*.48f
            val widthResponse = if (fingerDynamics) BrushResponseCurves.thickness(BrushResponseCurves.Material.PAINT, speedRaw) else 1f
            val opacityResponse = if (fingerDynamics) BrushResponseCurves.opacity(BrushResponseCurves.Material.PAINT, speedRaw) else 1f
            val width = (size * base * dynamics * widthResponse).coerceAtLeast(1f)
            val halfW = width * .5f
            val length = width * when(kind) { Kind.OIL -> 1.55f; Kind.ACRYLIC -> 1.35f; Kind.GOUACHE -> 1.18f; Kind.FLAT -> 1.9f; Kind.DRY -> 1.5f }
            val save = canvas.save()
            canvas.rotate(Math.toDegrees(angle.toDouble()).toFloat(), x, y)
            if (kind == Kind.FLAT || kind == Kind.DRY) {
                canvas.drawRoundRect(x-halfW, y-length*.5f, x+halfW, y+length*.5f, halfW*.18f, halfW*.18f, body)
            } else {
                canvas.drawOval(x-halfW, y-length*.5f, x+halfW, y+length*.5f, body)
            }
            if (kind != Kind.GOUACHE) {
                val count = when(kind) { Kind.OIL -> 7; Kind.ACRYLIC -> 5; Kind.FLAT -> 9; Kind.DRY -> 12; else -> 3 }
                for (j in 0 until count) {
                    val n = noise(stampIndex, j, kind.ordinal + 31)
                    val offset = (n-.5f) * width * .78f
                    val trackAlpha = (when(kind) { Kind.DRY -> (alpha*.52f); Kind.OIL -> (alpha*.22f); else -> (alpha*.13f) } * opacityResponse).roundToInt()
                    bristle.alpha = trackAlpha.coerceIn(0,255)
                    bristle.strokeWidth = max(.45f, width * if(kind==Kind.DRY) .035f else .055f)
                    val y0 = y-length*.38f
                    val y1 = y+length*.38f
                    if (kind == Kind.DRY && n < .30f) continue
                    canvas.drawLine(x+offset, y0, x+offset+(n-.5f)*width*.08f, y1, bristle)
                }
            } else {
                // Gouache's opaque, softly irregular edge; subtle edge deposits avoid a plastic blur.
                edge.alpha = (alpha*.18f*opacityResponse).roundToInt().coerceIn(0,255)
                edge.strokeWidth = max(.5f, width*.035f)
                canvas.drawOval(x-halfW*.96f, y-length*.49f, x+halfW*.96f, y+length*.49f, edge)
            }
            canvas.restoreToCount(save)
            stampIndex++
        }
        if (points.size == 1) stamp(points[0].x, points[0].y, 0f, pressures.firstOrNull() ?: 1f, speeds.firstOrNull() ?: 0f)
        for (i in 1 until points.size) {
            val a=points[i-1]; val b=points[i]
            val dx=b.x-a.x; val dy=b.y-a.y; val len=hypot(dx,dy)
            if (len < .001f) continue
            val steps=max(1, ceil(len/spacing).toInt())
            val angle=atan2(dy,dx)
            for (s in 0..steps) {
                if (i>1 && s==0) continue
                val t=s.toFloat()/steps
                stamp(a.x+dx*t, a.y+dy*t, angle,
                    (pressures.getOrElse(i-1){1f}*(1-t)+pressures.getOrElse(i){1f}*t),
                    (speeds.getOrElse(i-1){0f}*(1-t)+speeds.getOrElse(i){0f}*t))
            }
            travelled += len
        }
    }
}
