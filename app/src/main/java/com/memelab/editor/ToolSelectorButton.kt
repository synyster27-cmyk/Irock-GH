package com.memelab.editor

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.FrameLayout

/** 40dp bottom-toolbar button whose monoline glyph follows the selected tool. */
class ToolSelectorButton(context: Context) : FrameLayout(context) {
    private val icon = ToolPaletteIconView(context, "brush")
    private var opened = false

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Tool Select"
        addView(icon, LayoutParams(dp(24), dp(24), Gravity.CENTER))
        updateBackground()
    }

    fun setSelectedTool(iconKind: String, drawerOpen: Boolean) {
        opened = drawerOpen
        icon.setKind(iconKind)
        updateBackground()
        contentDescription = "Tool Select: ${TOOLS_LIST.firstOrNull { it.icon == iconKind }?.label ?: iconKind}"
    }

    private fun updateBackground() {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (opened) Color.argb(217, 110, 110, 110) else Color.argb(184, 70, 70, 70))
            setStroke(dp(1), if (opened) Color.WHITE else Color.argb(64, 255, 255, 255))
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
