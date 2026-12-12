package com.memelab.editor

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout

/** Bottom-toolbar color swatch with a crisp open-state ring. */
class ColorSwatchButton(context: Context) : FrameLayout(context) {
    private val swatch = GradientDrawable()
    private var opened = false
    var activeColor: Int = Color.BLACK
        private set
    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Color"
        swatch.cornerRadius = dp(8).toFloat()
        addView(android.view.View(context).apply { background = swatch }, LayoutParams(dp(36), dp(36), Gravity.CENTER))
        refresh()
    }
    fun setColor(color: Int) { activeColor = color; refresh() }
    fun setOpened(value: Boolean) { opened = value; refresh() }
    private fun refresh() {
        swatch.setColor(activeColor)
        swatch.setStroke(dp(1), Color.argb(115,255,255,255))
        background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(Color.TRANSPARENT)
            if (opened) setStroke(dp(2), Color.WHITE)
        }
        invalidate()
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
