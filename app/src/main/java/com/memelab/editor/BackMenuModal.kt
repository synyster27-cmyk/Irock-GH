package com.memelab.editor

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb

/** Compact floating menu for export and leaving the editor. Colours follow the active app theme. */
class BackMenuModal(
    context: Context,
    private val onExportPng: () -> Unit,
    private val onExportTransparentPng: () -> Unit,
    private val onExportJpg: () -> Unit,
    private val onNewCanvas: () -> Unit,
    private val onBackToGallery: () -> Unit,
    private val onSaveForLater: (() -> Unit)? = null,
    private val onClosed: () -> Unit
) : Dialog(context) {
    private val colors = AppUiThemePalette.activeTheme.colors
    private val ink = colors.textPrimary.toArgb()
    private val muted = colors.textSecondary.toArgb()
    private val accent = colors.accent.toArgb()
    private val line = colors.hairline.toArgb()

    init {
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(10), dp(8), dp(8))
            background = GradientDrawable().apply {
                // Opaque panel colour (the Classic theme's panel token is translucent).
                setColor(Color.rgb(Color.red(AppUiThemePalette.popupSurface.toArgb()), Color.green(AppUiThemePalette.popupSurface.toArgb()), Color.blue(AppUiThemePalette.popupSurface.toArgb())))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), line)
            }
            elevation = dp(8).toFloat()
        }
        panel.addView(TextView(context).apply {
            text = "Menu"; textSize = 15f; setTextColor(ink); typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(2), dp(10), dp(4))
        })
        divider(panel)
        action(panel, "Save as PNG", onExportPng)
        action(panel, "Transparent PNG", onExportTransparentPng)
        action(panel, "Save as JPG", onExportJpg)
        divider(panel)
        action(panel, "New Canvas", onNewCanvas)
        if (onSaveForLater != null) action(panel, "Save for Later", onSaveForLater)
        else action(panel, "Back to Gallery", onBackToGallery)
        panel.addView(View(context).apply { setBackgroundColor(line) }, LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(6); bottomMargin = dp(2); leftMargin = dp(6); rightMargin = dp(6) })
        action(panel, "Cancel", { dismiss() }, subdued = true, center = true)
        setContentView(panel)
        window?.let { w ->
            w.setBackgroundDrawableResource(android.R.color.transparent)
            w.setDimAmount(0.22f)
            w.setLayout(dp(208), -2)
            w.setGravity(Gravity.BOTTOM or Gravity.END)
            w.attributes = w.attributes.apply { x = dp(12); y = dp(62) }
        }
        setCanceledOnTouchOutside(true)
        setOnDismissListener { onClosed() }
    }

    private fun divider(parent: LinearLayout) {
        parent.addView(View(context).apply {
            setBackgroundColor(line)
        }, LinearLayout.LayoutParams(-1, dp(1)).apply {
            topMargin = dp(5)
            bottomMargin = dp(5)
            leftMargin = dp(8)
            rightMargin = dp(8)
        })
    }

    private fun action(parent: LinearLayout, label: String, callback: () -> Unit, subdued: Boolean = false, center: Boolean = false) {
        val pressed = GradientDrawable().apply { setColor(Color.argb(60, Color.red(accent), Color.green(accent), Color.blue(accent))); cornerRadius = dp(10).toFloat() }
        val normal = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(10).toFloat() }
        parent.addView(TextView(context).apply {
            text = label; textSize = 14f
            gravity = if (center) Gravity.CENTER else Gravity.CENTER_VERTICAL
            setTextColor(if (subdued) muted else ink)
            setPadding(dp(10), 0, dp(10), 0); isClickable = true
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), pressed)
                addState(intArrayOf(), normal)
            }
            setOnClickListener { dismiss(); callback() }
        }, LinearLayout.LayoutParams(-1, dp(40)))
    }

    private fun dp(v: Int) = (v * context.resources.displayMetrics.density).toInt()
}
