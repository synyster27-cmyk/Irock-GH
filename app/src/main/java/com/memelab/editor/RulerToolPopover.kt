package com.memelab.editor

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Compact ibisPaint-inspired ruler and symmetry-ruler popover. */
class RulerToolPopover(
    context: Context,
    private val state: RulerState,
    private val changed: () -> Unit,
    private val dp: (Int) -> Int
) : LinearLayout(context) {
    private val rulerButtons = linkedMapOf<String, TextView>()
    private val symmetryButtons = linkedMapOf<String, TextView>()
    private lateinit var rulerColorSwatch: TextView
    private lateinit var symmetryColorSwatch: TextView

    init {
        orientation = VERTICAL
        setPadding(dp(8), dp(5), dp(8), dp(8))
        background = rounded(0xF05B5B5B.toInt(), dp(14))
        elevation = dp(12).toFloat()

        addView(View(context).apply {
            background = TriangleDrawable()
            layoutParams = LayoutParams(-1, dp(10))
        })

        addSectionTitle("Ruler")
        addControlBar(
            listOf("OFF", "Straight", "Circular", "Elliptical", "Radial"),
            rulerButtons,
            mapOf("OFF" to "⌂\nOFF", "Straight" to "／", "Circular" to "○", "Elliptical" to "◎", "Radial" to "☼")
        )

        addSectionTitle("Symmetry Ruler", top = 5)
        addControlBar(
            listOf("OFF", "Mirror", "Kaleidoscope", "Array"),
            symmetryButtons,
            mapOf("OFF" to "⌂\nOFF", "Mirror" to "◀│▶", "Kaleidoscope" to "✣", "Array" to "▤")
        )

        addSectionTitle("Ruler Color", top = 5)
        val colorBox = LinearLayout(context).apply {
            orientation = VERTICAL
            background = rounded(0x55333333, dp(9))
            setPadding(dp(7), dp(4), dp(7), dp(4))
        }
        colorBox.addView(colorRow("Ruler", state.rulerColor, true), LayoutParams(-1, dp(39)))
        colorBox.addView(colorRow("Symmetry Ruler", state.symmetryRulerColor, false), LayoutParams(-1, dp(39)))
        addView(colorBox, LayoutParams(-1, dp(86)))
        refresh()
    }

    private fun addSectionTitle(title: String, top: Int = 0) {
        addView(TextView(context).apply {
            text = title
            textSize = 15.5f
            setTextColor(Color.WHITE)
            setPadding(dp(2), dp(top + 2), 0, dp(5))
        }, LayoutParams(-1, dp(31 + top)))
    }

    private fun addControlBar(
        names: List<String>,
        target: MutableMap<String, TextView>,
        labels: Map<String, String>
    ) {
        val bar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(Color.BLACK, dp(8))
            setPadding(dp(3), dp(2), dp(3), dp(2))
        }
        names.forEach { name ->
            val button = TextView(context).apply {
                text = labels[name] ?: name
                gravity = Gravity.CENTER
                textSize = if (name == "OFF") 10.5f else 18f
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                setTextColor(0xFFECECEC.toInt())
                setOnClickListener {
                    state.activeRuler = name
                    refresh()
                    changed()
                }
            }
            target[name] = button
            bar.addView(button, LinearLayout.LayoutParams(0, dp(42), if (name == "OFF") 1.15f else 1f))
        }
        addView(bar, LayoutParams(-1, dp(46)))
    }

    private fun colorRow(label: String, initial: Int, ruler: Boolean): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(context).apply {
            text = label
            textSize = 14f
            setTextColor(Color.WHITE)
        }, LayoutParams(0, -1, 1f))
        val swatch = TextView(context).apply {
            background = colorSwatch(initial)
            contentDescription = "$label color"
            setOnClickListener { showColorChoices(ruler) }
        }
        if (ruler) rulerColorSwatch = swatch else symmetryColorSwatch = swatch
        row.addView(swatch, LayoutParams(dp(60), dp(27)))
        return row
    }

    private fun showColorChoices(ruler: Boolean) {
        val colors = intArrayOf(
            0xFFFF2020.toInt(), 0xFFFF8A00.toInt(), 0xFFFFFF00.toInt(),
            0xFF24D45A.toInt(), 0xFF1599F5.toInt(), 0xFF7B55E8.toInt(),
            0xFFFF45B8.toInt(), Color.WHITE, Color.BLACK
        )
        val names = arrayOf("Red", "Orange", "Yellow", "Green", "Blue", "Purple", "Pink", "White", "Black")
        AlertDialog.Builder(context, AppUiTheme.alertDialogStyle())
            .setTitle(if (ruler) "Ruler Color" else "Symmetry Ruler Color")
            .setItems(names) { _, which ->
                if (ruler) state.rulerColor = colors[which] else state.symmetryRulerColor = colors[which]
                refresh()
                changed()
            }
            .show()
    }

    private fun refresh() {
        rulerButtons.forEach { (name, view) ->
            val selected = state.activeRuler == name && name in setOf("OFF", "Straight", "Circular", "Elliptical", "Radial")
            view.background = if (selected) rounded(0xFF555555.toInt(), dp(5)) else null
            view.setTextColor(if (selected) 0xFF9CCBFF.toInt() else Color.WHITE)
        }
        symmetryButtons.forEach { (name, view) ->
            val selected = when (name) {
                "OFF" -> state.activeRuler == "OFF"
                else -> state.activeRuler == name
            }
            view.background = if (selected) rounded(0xFF555555.toInt(), dp(5)) else null
            view.setTextColor(if (selected) 0xFF9CCBFF.toInt() else Color.WHITE)
        }
        rulerColorSwatch.background = colorSwatch(state.rulerColor)
        symmetryColorSwatch.background = colorSwatch(state.symmetryRulerColor)
    }

    private fun colorSwatch(color: Int) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.WHITE, color)
    ).apply {
        cornerRadius = dp(5).toFloat()
        setStroke(dp(1), 0xFFE6E6E6.toInt())
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private class TriangleDrawable : android.graphics.drawable.Drawable() {
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xF05B5B5B.toInt()
        }
        override fun draw(canvas: android.graphics.Canvas) {
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            val path = android.graphics.Path().apply {
                moveTo(w / 2f - 10f, h)
                lineTo(w / 2f, 0f)
                lineTo(w / 2f + 10f, h)
                close()
            }
            canvas.drawPath(path, paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
        @Suppress("DEPRECATION")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
}
