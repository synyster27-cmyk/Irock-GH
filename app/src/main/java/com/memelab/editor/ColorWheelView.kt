package com.memelab.editor

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/**
 * ibis Paint X style color wheel: a THICK hue ring (about 31% of the radius) with a
 * saturation/value diamond sitting inside it.
 *
 * Proportions were measured from an ibis Paint X screenshot (all relative to the outer radius R):
 *   ring outer = 1.00R, ring inner = 0.685R, diamond corner distance = 0.59R, handle radius = 0.11R.
 * Hue runs counter-clockwise starting at 3 o'clock (red on the right, yellow up-right, green on top,
 * cyan on the left, blue bottom-left, magenta bottom-right), exactly like ibis.
 * Diamond corners: white = top, pure hue = right, black = bottom and left.
 *
 * The view is square by default. Give it any size; the wheel fits the smaller side.
 */
class ColorWheelView(
    context: Context,
    initialColor: Int,
    private val onColor: (Int) -> Unit
) : View(context) {
    private var hue = 0f          // 0..360
    private var saturation = 0f   // 0..1
    private var value = 0f        // 0..1
    private var alphaBits = 255

    /** Last color that was set or picked, including alpha. */
    var selectedColor: Int = initialColor
        private set

    private val density = resources.displayMetrics.density
    private val hsvTmp = FloatArray(3)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val handleHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x66000000 }
    private val handleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE }

    private var cx = 0f
    private var cy = 0f
    private var outerR = 0f
    private var innerR = 0f
    private var ringMidR = 0f
    private var diamondR = 0f     // distance from centre to a diamond corner
    private var halfSide = 0f     // half side of the (un-rotated) square that forms the diamond
    private var handleR = 0f
    private val diamondRect = RectF()
    private var whiteShader: Shader? = null
    private var blackShader: Shader? = null
    private var sweep: Shader? = null

    private enum class Drag { NONE, HUE, SV }
    private var drag = Drag.NONE

    init { setColor(initialColor) }

    /** Sets the wheel from an ARGB color. The hue is kept when the color is gray/black (hue undefined). */
    fun setColor(color: Int) {
        alphaBits = Color.alpha(color)
        val current = Color.HSVToColor(floatArrayOf(hue, saturation, value)) and 0xFFFFFF
        if ((color and 0xFFFFFF) != current) {
            Color.colorToHSV(color, hsvTmp)
            if (hsvTmp[1] > 0f && hsvTmp[2] > 0f) hue = hsvTmp[0]
            if (hsvTmp[2] > 0f) saturation = hsvTmp[1]
            value = hsvTmp[2]
        }
        selectedColor = color
        invalidate()
    }

    fun setSelectedColor(color: Int) = setColor(color)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val fallback = (240 * density).toInt()
        setMeasuredDimension(getDefaultSize(fallback, widthMeasureSpec), getDefaultSize(fallback, heightMeasureSpec))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w / 2f
        cy = h / 2f
        outerR = min(w, h) / 2f - 1.5f * density
        innerR = outerR * 0.685f
        ringMidR = (outerR + innerR) / 2f
        diamondR = outerR * 0.59f
        halfSide = diamondR / sqrt(2f)
        handleR = outerR * 0.105f
        diamondRect.set(cx - halfSide, cy - halfSide, cx + halfSide, cy + halfSide)

        ringPaint.strokeWidth = outerR - innerR
        handleRing.strokeWidth = max(2f * density, handleR * 0.22f)
        handleHalo.strokeWidth = handleRing.strokeWidth + 1.6f * density

        // Clockwise on screen: hue 0 (red), 300, 240, 180, 120, 60, back to red -> hue grows counter-clockwise.
        sweep = SweepGradient(
            cx, cy,
            intArrayOf(Color.RED, Color.MAGENTA, Color.BLUE, Color.CYAN, Color.GREEN, Color.YELLOW, Color.RED),
            null
        )
        whiteShader = LinearGradient(diamondRect.left, 0f, diamondRect.right, 0f, Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        blackShader = LinearGradient(0f, diamondRect.top, 0f, diamondRect.bottom, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (outerR <= 0f) return

        // Thick hue ring.
        ringPaint.shader = sweep
        canvas.drawCircle(cx, cy, ringMidR, ringPaint)
        ringPaint.shader = null

        // Saturation / value diamond (a square rotated by 45 degrees).
        val save = canvas.save()
        canvas.rotate(45f, cx, cy)
        fillPaint.shader = null
        fillPaint.color = Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
        canvas.drawRect(diamondRect, fillPaint)
        fillPaint.shader = whiteShader
        canvas.drawRect(diamondRect, fillPaint)
        fillPaint.shader = blackShader
        canvas.drawRect(diamondRect, fillPaint)
        fillPaint.shader = null
        canvas.restoreToCount(save)

        // Hue handle sits in the middle of the ring.
        val a = Math.toRadians(-hue.toDouble())
        drawHandle(canvas, cx + cos(a).toFloat() * ringMidR, cy + sin(a).toFloat() * ringMidR)

        // Saturation / value handle, mapped through the same 45 degree rotation as the diamond.
        val side = halfSide * 2f
        val ux = (saturation - .5f) * side
        val uy = (.5f - value) * side
        val c = COS45
        val px = cx + (ux * c - uy * c)
        val py = cy + (ux * c + uy * c)
        drawHandle(canvas, px, py)
    }

    /** ibis style handle: an open white ring (the color underneath stays visible) with a soft dark halo. */
    private fun drawHandle(canvas: Canvas, x: Float, y: Float) {
        canvas.drawCircle(x, y, handleR, handleHalo)
        canvas.drawCircle(x, y, handleR, handleRing)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val dist = hypot(event.x - cx, event.y - cy)
                // Lock the gesture to the part that was touched first, so dragging the diamond
                // handle across the ring edge does not suddenly change the hue (and vice versa).
                drag = if (dist >= (innerR + diamondR) / 2f) Drag.HUE else Drag.SV
                applyTouch(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> { if (drag != Drag.NONE) applyTouch(event.x, event.y); return true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                drag = Drag.NONE
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return true
    }

    private fun applyTouch(x: Float, y: Float) {
        val dx = x - cx
        val dy = y - cy
        if (drag == Drag.HUE) {
            hue = ((-Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 360.0) % 360.0).toFloat()
        } else {
            // Undo the 45 degree diamond rotation, then map the square coordinates to S/V.
            val ux = dx * COS45 + dy * COS45
            val uy = -dx * COS45 + dy * COS45
            val side = halfSide * 2f
            saturation = (ux / side + .5f).coerceIn(0f, 1f)
            value = (.5f - uy / side).coerceIn(0f, 1f)
        }
        selectedColor = Color.HSVToColor(alphaBits, floatArrayOf(hue, saturation, value))
        invalidate()
        onColor(selectedColor)
    }

    private companion object {
        const val COS45 = 0.70710678f
    }
}
