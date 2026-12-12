package com.memelab.editor

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout

/** 40dp circular bottom-toolbar properties button. */
class ToolPropertiesButton(context: Context) : FrameLayout(context) {
    private val icon = ToolPaletteIconView(context, "properties")
    private var opened = false
    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Tool / Brush Properties"
        addView(icon, LayoutParams(dp(24), dp(24), Gravity.CENTER))
        refreshBackground()
    }
    fun setOpened(value: Boolean) { opened = value; refreshBackground() }
    private fun refreshBackground() {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (opened) Color.argb(217,110,110,110) else Color.argb(184,70,70,70))
            setStroke(dp(1), if (opened) Color.WHITE else Color.argb(64,255,255,255))
        }
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
