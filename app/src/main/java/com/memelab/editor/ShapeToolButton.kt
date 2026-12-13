package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.view.View

/**
 * Circular toolbar button of the Shape Tool, drawn like ibis Paint X:
 *  - OFF: white outline square with an outline circle in front of it.
 *  - any shape: light-blue (#6FA8F7) solid square behind the solid blue icon of the selected shape.
 *    The front shape cuts a thin notch out of the square, exactly like the ibis button.
 * Coordinates are fractions of the button size (measured from the ibis screenshots).
 */
class ShapeToolButton(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private var opened = false
    private var active = false
    private var shape = "OFF"

    fun setOpened(value: Boolean) { opened = value; invalidate() }
    fun setActive(value: Boolean) { active = value; invalidate() }
    /** Name of the shape currently selected in [ShapeToolState] ("OFF" shows the outline icon). */
    fun setShape(name: String) { if (shape != name) { shape = name; invalidate() } }

    private val blue = 0xFF6FA8F7.toInt()

    override fun onDraw(canvas: Canvas) {
        val s = minOf(width, height).toFloat()
        val ox = (width - s) / 2f
        val oy = (height - s) / 2f
        paint.style = Paint.Style.FILL
        paint.color = if (opened) 0xFF6A6A6A.toInt() else 0xB8464646.toInt()
        canvas.drawCircle(width / 2f, height / 2f, s * .43f, paint)

        fun x(f: Float) = ox + f * s
        fun y(f: Float) = oy + f * s
        val backRect = RectF(x(.23f), y(.24f), x(.60f), y(.61f))
        val corner = s * .025f

        if (shape == "OFF") {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f * d
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = Color.WHITE
            // The square is open where the circle overlaps it, like the ibis outline icon.
            val sq = Path().apply {
                moveTo(x(.43f), y(.61f)); lineTo(x(.23f), y(.61f)); lineTo(x(.23f), y(.24f))
                lineTo(x(.60f), y(.24f)); lineTo(x(.60f), y(.45f))
            }
            canvas.drawPath(sq, paint)
            canvas.drawCircle(x(.615f), y(.615f), s * .185f, paint)
            return
        }

        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        paint.style = Paint.Style.FILL
        paint.color = blue
        canvas.drawRoundRect(backRect, corner, corner, paint)

        val front = frontPath(shape, ::x, ::y, s)
        val stroked = shape in STROKE_ONLY
        val strokeW = s * .045f
        val halo = s * .035f
        // Notch around the front shape.
        if (stroked) {
            clear.style = Paint.Style.STROKE; clear.strokeWidth = strokeW + halo * 2; clear.strokeCap = Paint.Cap.ROUND; clear.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(front, clear)
        } else {
            clear.style = Paint.Style.FILL_AND_STROKE; clear.strokeWidth = halo * 2; clear.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(front, clear)
        }
        paint.color = blue
        if (stroked) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = strokeW; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
        } else {
            paint.style = Paint.Style.FILL
        }
        canvas.drawPath(front, paint)
        canvas.restoreToCount(layer)
    }

    private fun frontPath(name: String, x: (Float) -> Float, y: (Float) -> Float, s: Float): Path {
        val p = Path()
        when (name) {
            "Line" -> { p.moveTo(x(.43f), y(.78f)); p.lineTo(x(.79f), y(.42f)) }
            "Rectangle" -> p.addRect(x(.43f), y(.43f), x(.78f), y(.78f), Path.Direction.CW)
            "Circle" -> p.addCircle(x(.615f), y(.615f), s * .175f, Path.Direction.CW)
            "Polygon" -> {
                val cx = x(.61f); val cy = y(.61f); val r = s * .19f
                for (i in 0 until 6) {
                    val a = Math.toRadians(-90.0 + 60.0 * i)
                    val px = cx + (r * Math.cos(a)).toFloat(); val py = cy + (r * Math.sin(a)).toFloat()
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                p.close()
            }
            "Arrow" -> {
                p.moveTo(x(.43f), y(.78f)); p.lineTo(x(.77f), y(.44f))
                p.moveTo(x(.58f), y(.44f)); p.lineTo(x(.77f), y(.44f)); p.lineTo(x(.77f), y(.63f))
            }
            "Ellipse" -> p.addOval(RectF(x(.42f), y(.49f), x(.80f), y(.75f)), Path.Direction.CW)
            "Rounded Rectangle" -> p.addRoundRect(RectF(x(.43f), y(.43f), x(.78f), y(.78f)), s * .09f, s * .09f, Path.Direction.CW)
            "Bezier Curve" -> {
                p.moveTo(x(.80f), y(.41f))
                p.cubicTo(x(.56f), y(.36f), x(.52f), y(.56f), x(.62f), y(.61f))
                p.cubicTo(x(.72f), y(.66f), x(.70f), y(.78f), x(.40f), y(.78f))
            }
            "Polyline" -> {
                p.moveTo(x(.42f), y(.80f)); p.lineTo(x(.55f), y(.52f)); p.lineTo(x(.65f), y(.66f)); p.lineTo(x(.80f), y(.42f))
            }
            "Speech Bubble" -> {
                p.addRoundRect(RectF(x(.43f), y(.43f), x(.80f), y(.69f)), s * .08f, s * .08f, Path.Direction.CW)
                p.moveTo(x(.52f), y(.66f)); p.lineTo(x(.50f), y(.80f)); p.lineTo(x(.64f), y(.67f)); p.close()
            }
        }
        return p
    }

    private companion object {
        val STROKE_ONLY = setOf("Line", "Arrow", "Bezier Curve", "Polyline")
    }
}
