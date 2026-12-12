package com.memelab.editor

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Dark floating Tool Select drawer. Outside tap/back dismisses it; tile tap returns a metadata item. */
class ToolSelectPopover(
    context: Context,
    private val selectedToolId: String,
    private val onSelected: (ToolMetadata) -> Unit,
    private val onClosed: () -> Unit,
    private val dp: (Int) -> Int
) : Dialog(context) {
    init {
        setCanceledOnTouchOutside(true)
        setCancelable(true)
        val outer = AppUiNativeTheme.apply(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(9), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.argb(220, 48, 48, 48))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.argb(100, 255, 255, 255))
            }
        }) as LinearLayout
        outer.addView(TextView(context).apply {
            text = "Tool Select"
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(5), dp(2), dp(5), dp(8))
        })
        val grid = GridLayout(context).apply { columnCount = 3; useDefaultMargins = false }
        TOOLS_LIST.forEach { item ->
            val selected = item.id == selectedToolId
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(6), dp(4), dp(5))
                isClickable = true
                isFocusable = true
                background = GradientDrawable().apply {
                    cornerRadius = dp(7).toFloat()
                    setColor(if (selected) Color.WHITE else Color.argb(90, 35, 35, 35))
                    setStroke(dp(1), if (selected) Color.WHITE else Color.argb(90, 255, 255, 255))
                }
                setOnClickListener { dismiss(); onSelected(item) }
            }
            val icon = ToolPaletteIconView(context, item.icon).apply {
                isSelectedForPalette = selected
                applyAppUiTheme(AppUiThemePalette.selected)
            }
            cell.addView(icon, LinearLayout.LayoutParams(dp(42), dp(38)))
            cell.addView(TextView(context).apply {
                text = item.label
                textSize = 10.5f
                gravity = Gravity.CENTER
                maxLines = 2
                setTextColor(if (selected) Color.rgb(34, 34, 34) else Color.WHITE)
            }, LinearLayout.LayoutParams(-1, dp(28)))
            grid.addView(cell, GridLayout.LayoutParams().apply {
                width = dp(91)
                height = dp(72)
                setMargins(dp(2), dp(2), dp(2), dp(2))
                rowSpec = GridLayout.spec(GridLayout.UNDEFINED)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED)
            })
        }
        outer.addView(ScrollView(context).apply {
            isFillViewport = true
            addView(grid)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        AppUiNativeTheme.apply(outer)
        setContentView(outer)
        setOnDismissListener { onClosed() }
    }

    fun showAtBottomLeft(screenWidth: Int, screenHeight: Int) {
        show()
        window?.let { w ->
            w.setBackgroundDrawableResource(android.R.color.transparent)
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setDimAmount(0.12f)
            w.setGravity(Gravity.BOTTOM or Gravity.START)
            w.setLayout(dp(302).coerceAtMost(screenWidth - dp(12)), (screenHeight * .68f).toInt())
            w.attributes = w.attributes.apply { x = dp(8); y = dp(72) }
        }
    }
}
