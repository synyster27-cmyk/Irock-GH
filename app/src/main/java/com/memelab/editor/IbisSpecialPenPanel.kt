package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import kotlin.math.exp
import kotlin.math.sin

/*
 * Building blocks for the ibis-Paint-X-style Special Pen panels (compact strip + "Special Pen" detail page).
 * Every size below was measured on a 720 px wide ibis Paint X screenshot and is scaled to the real screen
 * width by [IbisScale], so the proportions match on any phone.
 */

/** Converts reference pixels (measured on a 720 px wide screenshot) to real pixels. */
internal class IbisScale(context: Context) {
    private val k = context.resources.displayMetrics.widthPixels / 720f
    fun f(v: Float): Float = v * k
    fun px(v: Float): Int = (v * k + 0.5f).toInt()
    fun px(v: Int): Int = px(v.toFloat())
}

internal object IbisPanelStyle {
    /** Translucent charcoal that reads #7D7D7D over white paper and #636363 over the grey toolbar. */
    val OUTER: Int = 0x99242424.toInt()
    /** Darker inset card that reads #575757 over the outer panel on white paper. */
    val INNER: Int = 0x4F000000
    val SLIDER_BLUE: Int = 0xFF396AAC.toInt()
    val SLIDER_GRAY: Int = 0xFFA6A6A6.toInt()
    val VALUE_TEXT: Int = 0xFFEAEAEA.toInt()
}

internal fun ibisRoundedBg(color: Int, radius: Float, strokeWidth: Int = 0, strokeColor: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        if (strokeWidth > 0) setStroke(strokeWidth, strokeColor)
    }

internal fun ibisText(context: Context, s: IbisScale, text: CharSequence, sizePx: Float, color: Int = Color.WHITE, medium: Boolean = false): TextView =
    TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_PX, s.f(sizePx))
        setTextColor(color)
        typeface = if (medium) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }

/** Black circular button with a white minus / plus / settings-sliders mark. */
internal class IbisRoundButtonView(context: Context, private val s: IbisScale, private val kind: Kind) : View(context) {
    enum class Kind { MINUS, PLUS, TUNE }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = s.f(4.2f)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    init { isClickable = true }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) / 2f
        c.drawCircle(cx, cy, r, fill)
        when (kind) {
            Kind.MINUS -> c.drawLine(cx - r * 0.42f, cy, cx + r * 0.42f, cy, ink)
            Kind.PLUS -> {
                c.drawLine(cx - r * 0.42f, cy, cx + r * 0.42f, cy, ink)
                c.drawLine(cx, cy - r * 0.42f, cx, cy + r * 0.42f, ink)
            }
            Kind.TUNE -> {
                ink.strokeWidth = s.f(3f)
                val gap = r * 0.34f
                val knobX = floatArrayOf(-0.22f, 0.22f, -0.12f)
                for (i in -1..1) {
                    c.drawLine(cx - r * 0.5f, cy + i * gap, cx + r * 0.5f, cy + i * gap, ink)
                    c.drawCircle(cx + knobX[i + 1] * r, cy + i * gap, r * 0.14f, dot)
                }
                ink.strokeWidth = s.f(4.2f)
            }
        }
    }
}

/** Solid white 8-tooth gear with a see-through hub. */
internal class IbisGearView(context: Context, private val s: IbisScale) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val gear = Path()

    init { isClickable = true }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val r = minOf(w, h) / 2f
        val g = Path().apply { addCircle(0f, 0f, r * 0.68f, Path.Direction.CW) }
        val tooth = Path().apply { addRoundRect(RectF(-r * 0.17f, -r, r * 0.17f, -r * 0.55f), r * 0.05f, r * 0.05f, Path.Direction.CW) }
        for (i in 0 until 8) {
            val t = Path(tooth)
            t.transform(Matrix().apply { setRotate(i * 45f) })
            g.op(t, Path.Op.UNION)
        }
        g.op(Path().apply { addCircle(0f, 0f, r * 0.30f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
        g.offset(w / 2f, h / 2f)
        gear.set(g)
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        c.drawPath(gear, paint)
    }
}

/** White "<" back chevron. */
internal class IbisBackChevronView(context: Context, private val s: IbisScale) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = s.f(4f)
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    init { isClickable = true }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val cx = width / 2f
        val cy = height / 2f
        path.rewind()
        path.moveTo(cx + s.f(8f), cy - s.f(16f))
        path.lineTo(cx - s.f(8f), cy)
        path.lineTo(cx + s.f(8f), cy + s.f(16f))
        c.drawPath(path, paint)
    }
}

/** Thin blue/grey track with a large white thumb, as in ibis Paint X. */
internal class IbisSliderView(
    context: Context,
    private val s: IbisScale,
    private val min: Int,
    private val max: Int,
    initial: Int,
    private val onChange: (Int) -> Unit
) : View(context) {
    var value: Int = initial.coerceIn(min, max)
        set(v) { field = v.coerceIn(min, max); invalidate() }

    private val blue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = IbisPanelStyle.SLIDER_BLUE }
    private val gray = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = IbisPanelStyle.SLIDER_GRAY }
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rect = RectF()

    private fun thumbRadius() = s.f(22f)
    private fun fraction(): Float = if (max == min) 0f else (value - min).toFloat() / (max - min)

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val cy = height / 2f
        val half = s.f(7f)
        val left = thumbRadius()
        val right = width - thumbRadius()
        val tx = left + (right - left) * fraction()
        rect.set(left, cy - half, right, cy + half)
        c.drawRoundRect(rect, half, half, gray)
        rect.set(left, cy - half, tx, cy + half)
        c.drawRoundRect(rect, half, half, blue)
        c.drawCircle(tx, cy, thumbRadius(), thumb)
    }

    private fun update(x: Float) {
        val left = thumbRadius()
        val right = width - thumbRadius()
        if (right <= left) return
        val f = ((x - left) / (right - left)).coerceIn(0f, 1f)
        val next = min + Math.round(f * (max - min))
        if (next != value) { value = next; onChange(next) }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); update(e.x); return true }
            MotionEvent.ACTION_MOVE -> { update(e.x); return true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { parent?.requestDisallowInterceptTouchEvent(false); return true }
        }
        return super.onTouchEvent(e)
    }
}

/**
 * The five-cell Liquify Type strip: a white outline with 2 px dividers; the active cell is filled white
 * with a black glyph. Cells: 0 Drag, 1 Shrink, 2 Expand, 3 Smoothen, 4 Eraser.
 */
internal class IbisLiquifyStripView(
    context: Context,
    private val s: IbisScale,
    private val selectedAt: (Int) -> Boolean,
    private val onPick: (Int) -> Unit
) : View(context) {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = s.f(2f) }
    private val fillWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val glyphFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glyphStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = 3.6f
    }
    private val rect = RectF()
    private val cells = 5

    init { isClickable = true }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        val inset = s.f(1f)
        val radius = s.f(10f)
        val cellW = w / cells
        for (i in 0 until cells) {
            if (selectedAt(i)) {
                rect.set(i * cellW + inset, inset, (i + 1) * cellW - inset, h - inset)
                c.drawRoundRect(rect, radius - inset, radius - inset, fillWhite)
            }
        }
        for (i in 1 until cells) {
            val x = i * cellW
            c.drawLine(x, inset, x, h - inset, line)
        }
        rect.set(inset, inset, w - inset, h - inset)
        c.drawRoundRect(rect, radius, radius, line)
        for (i in 0 until cells) {
            drawGlyph(c, i, (i + 0.5f) * cellW, h / 2f, if (selectedAt(i)) Color.BLACK else Color.WHITE)
        }
    }

    /** Glyphs are authored in a +/-20 unit box and scaled by the reference scale. */
    private fun drawGlyph(c: Canvas, kind: Int, cx: Float, cy: Float, color: Int) {
        glyphFill.color = color
        glyphStroke.color = color
        c.save()
        c.translate(cx, cy)
        c.scale(s.f(1f), s.f(1f))
        when (kind) {
            0 -> { // Drag: thick crescent opening to the left
                val outer = Path().apply { addCircle(-1f, 0f, 17f, Path.Direction.CW) }
                outer.op(Path().apply { addCircle(-9f, 0f, 14f, Path.Direction.CW) }, Path.Op.DIFFERENCE)
                c.drawPath(outer, glyphFill)
            }
            1 -> { // Shrink: hourglass
                val p = Path().apply {
                    moveTo(-13f, -16f); lineTo(13f, -16f); lineTo(13f, -10f)
                    quadTo(3f, -3f, 3f, 0f); quadTo(3f, 3f, 13f, 10f)
                    lineTo(13f, 16f); lineTo(-13f, 16f); lineTo(-13f, 10f)
                    quadTo(-3f, 3f, -3f, 0f); quadTo(-3f, -3f, -13f, -10f); close()
                }
                c.drawPath(p, glyphFill)
            }
            2 -> { // Expand: four-lobed blob
                c.drawRect(-10f, -10f, 10f, 10f, glyphFill)
                for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) c.drawCircle(sx * 8f, sy * 8f, 8.5f, glyphFill)
            }
            3 -> { // Smoothen: scribbled wave
                val p = Path().apply {
                    moveTo(-13f, -9f); cubicTo(-4f, -18f, 13f, -14f, 7f, -6f)
                    cubicTo(3f, -1f, -13f, -3f, -10f, 3f)
                    cubicTo(-8f, 8f, 9f, 2f, 12f, 9f)
                    moveTo(-8f, 13f); quadTo(0f, 9f, 9f, 14f)
                }
                c.drawPath(p, glyphStroke)
            }
            else -> { // Eraser
                c.rotate(-38f)
                val tip = glyphFill.color
                glyphFill.color = Color.argb(150, Color.red(tip), Color.green(tip), Color.blue(tip))
                rect.set(-17f, -8f, -2f, 8f)
                c.drawRoundRect(rect, 3f, 3f, glyphFill)
                glyphFill.color = tip
                rect.set(0f, -8f, 17f, 8f)
                c.drawRoundRect(rect, 3f, 3f, glyphFill)
            }
        }
        c.restore()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP && width > 0) {
            val index = (e.x / (width.toFloat() / cells)).toInt().coerceIn(0, cells - 1)
            onPick(index)
            invalidate()
            performClick()
            return true
        }
        return super.onTouchEvent(e) || e.actionMasked == MotionEvent.ACTION_DOWN
    }
}

/**
 * The pink woven-pattern card at the top of the detail page: the pen name sits bottom-left and a red grid
 * is bent by the selected liquify type (mode 0 Drag, 1 Shrink, 2 Expand, 3 Smoothen).
 */
internal class IbisPenPreviewView(
    context: Context,
    private val s: IbisScale,
    private val title: String,
    private val modeIndex: () -> Int
) : View(context) {
    private val paper = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val weave = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99F08A8A.toInt(); style = Paint.Style.STROKE; strokeWidth = s.f(1.6f)
    }
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF06A6E.toInt(); style = Paint.Style.STROKE; strokeWidth = s.f(2.6f); strokeJoin = Paint.Join.ROUND
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = s.f(38f); typeface = Typeface.DEFAULT }
    private val clip = Path()
    private val weavePath = Path()
    private val gridPath = Path()
    private val point = FloatArray(2)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        clip.rewind()
        clip.addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), s.f(16f), s.f(16f), Path.Direction.CW)
        // Interlaced wavy rows and columns give the woven "basket" texture.
        weavePath.rewind()
        val step = s.f(18f)
        val amp = s.f(4f)
        var row = 0
        var y = 0f
        while (y <= h + step) {
            weavePath.moveTo(0f, y)
            var x = 0f
            while (x <= w) { weavePath.lineTo(x, y + amp * sin(x / s.f(9f) + row)); x += s.f(6f) }
            y += step; row++
        }
        var col = 0
        var x0 = 0f
        while (x0 <= w + step) {
            weavePath.moveTo(x0, 0f)
            var yy = 0f
            while (yy <= h) { weavePath.lineTo(x0 + amp * sin(yy / s.f(9f) + col), yy); yy += s.f(6f) }
            x0 += step * 1.6f; col++
        }
    }

    /** Bends a grid point around (cx, cy) the way the selected liquify type would. */
    private fun warp(x: Float, y: Float, cx: Float, cy: Float, radius: Float, mode: Int) {
        val dx = x - cx
        val dy = y - cy
        val g = exp(-(dx * dx + dy * dy) / (radius * radius) * 1.6f)
        when (mode) {
            1 -> { point[0] = x - dx * 0.42f * g; point[1] = y - dy * 0.42f * g }
            2 -> { point[0] = x + dx * 0.42f * g; point[1] = y + dy * 0.42f * g }
            3 -> { point[0] = x + radius * 0.12f * g * sin(y * 0.15f); point[1] = y }
            else -> { point[0] = x + radius * 0.55f * g; point[1] = y - radius * 0.10f * g }
        }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val w = width.toFloat()
        val h = height.toFloat()
        c.save()
        c.clipPath(clip)
        c.drawRect(0f, 0f, w, h, paper)
        c.drawPath(weavePath, weave)

        val mode = modeIndex()
        val step = s.f(34f)
        val left = s.f(30f)
        val right = w - s.f(30f)
        val top = s.f(46f)
        val rows = 4
        val bottom = top + rows * step
        val cx = w * 0.5f
        val cy = (top + bottom) / 2f
        val radius = w * 0.2f
        gridPath.rewind()
        for (r in 0..rows) {
            val y = top + r * step
            var x = left
            var first = true
            while (x <= right) {
                warp(x, y, cx, cy, radius, mode)
                if (first) { gridPath.moveTo(point[0], point[1]); first = false } else gridPath.lineTo(point[0], point[1])
                x += s.f(8f)
            }
        }
        var gx = left
        while (gx <= right + 1f) {
            var y = top
            var first = true
            while (y <= bottom) {
                warp(gx, y, cx, cy, radius, mode)
                if (first) { gridPath.moveTo(point[0], point[1]); first = false } else gridPath.lineTo(point[0], point[1])
                y += s.f(8f)
            }
            gx += step
        }
        c.drawPath(gridPath, grid)
        c.drawText(title, s.f(16f), h - s.f(14f), label)
        c.restore()
    }
}
