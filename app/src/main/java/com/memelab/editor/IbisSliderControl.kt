package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import java.util.Locale
import kotlin.math.roundToInt

/** Native-view counterpart of the shared Compose IbisSlider/StepButton controls.
 * Keeps the same 7dp track, 22dp thumb, 34dp step targets and theme colors. */
internal class IbisSliderControl(
    context: Context,
    title: String,
    initial: Float,
    private val minValue: Float,
    private val maxValue: Float,
    private val step: Float = 1f,
    private val formatValue: (Float) -> String = { String.format(Locale.US, "%.0f", it) },
    private val checker: Boolean = false,
    private val onChange: (Float, Boolean) -> Unit,
    private val onRelease: () -> Unit = {},
    private val compact: Boolean = false
) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private var current = initial.coerceIn(minValue, maxValue)
    private val readout = TextView(context)
    private val track = TrackView(context)

    init {
        orientation = VERTICAL
        val header = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(context).apply { text = title; textSize = if (compact) 16f else 18f; setTextColor(android.graphics.Color.WHITE) }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        readout.textSize = 15f
        readout.setTextColor(android.graphics.Color.rgb(225, 225, 225))
        readout.text = formatValue(current)
        header.addView(readout)
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(stepButton("−") { nudge(-step) }, LayoutParams(dp(if (compact) 30f else 34f).toInt(), dp(if (compact) 30f else 34f).toInt()))
        track.layoutParams = LayoutParams(0, dp(if (compact) 30f else 34f).toInt(), 1f).apply { leftMargin = dp(4f).toInt(); rightMargin = dp(4f).toInt() }
        row.addView(track)
        row.addView(stepButton("+") { nudge(step) }, LayoutParams(dp(if (compact) 30f else 34f).toInt(), dp(if (compact) 30f else 34f).toInt()))
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        setValue(initial)
    }

    fun setValue(value: Float) { current = value.coerceIn(minValue, maxValue); readout.text = formatValue(current); track.invalidate() }
    private fun nudge(delta: Float) { setValue(current + delta); onChange(current, false); onRelease() }
    private fun stepButton(glyph: String, action: () -> Unit) = TextView(context).apply {
        text = glyph; textSize = if (compact) 22f else 25f; gravity = Gravity.CENTER; includeFontPadding = false
        setTextColor(android.graphics.Color.WHITE); typeface = android.graphics.Typeface.DEFAULT_BOLD
        background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(android.graphics.Color.BLACK) }
        setOnClickListener { action() }
    }

    private inner class TrackView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val trackRect = RectF()
        private val thumbRadius get() = dp(if (compact) 10f else 11f)
        private fun fraction() = ((current - minValue) / (maxValue - minValue).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
        private fun update(x: Float, fromUser: Boolean) {
            val left = thumbRadius
            val width = (this.width - thumbRadius * 2).coerceAtLeast(1f)
            setValue(minValue + ((x - left) / width).coerceIn(0f, 1f) * (maxValue - minValue))
            onChange(current, fromUser)
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cy = height / 2f
            val left = thumbRadius; val right = (width - thumbRadius).coerceAtLeast(left + 1f)
            trackRect.set(left, cy - dp(3.5f), right, cy + dp(3.5f))
            paint.color = AppUiThemePalette.track.toArgb(); canvas.drawRoundRect(trackRect, dp(4f), dp(4f), paint)
            if (checker) {
                val cell = dp(4f); paint.color = 0xFFFFFFFF.toInt()
                var y = trackRect.top
                var row = 0
                while (y < trackRect.bottom) { var x = left; var col = 0; while (x < right) { paint.color = if ((row + col) % 2 == 0) 0xFFFFFFFF.toInt() else 0xFFCCCCCC.toInt(); canvas.drawRect(x, y, (x + cell).coerceAtMost(right), (y + cell).coerceAtMost(trackRect.bottom), paint); x += cell; col++ }; y += cell; row++ }
            }
            val cx = left + (right - left) * fraction()
            paint.color = AppUiThemePalette.activeAccent.toArgb()
            canvas.drawRoundRect(left, cy - dp(3.5f), cx, cy + dp(3.5f), dp(4f), dp(4f), paint)
            paint.color = 0x33000000; canvas.drawCircle(cx, cy + dp(1f), thumbRadius + dp(1f), paint)
            paint.color = AppUiThemePalette.thumb.toArgb(); canvas.drawCircle(cx, cy, thumbRadius, paint)
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); update(event.x, true); return true }
                MotionEvent.ACTION_MOVE -> { update(event.x, true); return true }
                MotionEvent.ACTION_UP -> { update(event.x, true); onRelease(); performClick(); return true }
                MotionEvent.ACTION_CANCEL -> { onRelease(); return true }
            }
            return true
        }
        override fun performClick(): Boolean { super.performClick(); return true }
    }
}
