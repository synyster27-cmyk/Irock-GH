package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp

/** ibis Paint X-inspired Shape Tool panel. UI state is owned by [ShapeToolState]. */
class ShapeToolPopover(
    context: Context,
    private val state: ShapeToolState,
    private val onChanged: () -> Unit,
    private val dp: (Int) -> Int
) : LinearLayout(context) {
    private val dark = 0xDB303030.toInt()
    private val gridCells = mutableMapOf<String, ShapeToolCell>()
    private lateinit var body: LinearLayout
    private lateinit var contextualOptions: LinearLayout
    private lateinit var smartOptions: LinearLayout
    private lateinit var smartSettingsButton: TextView
    private var smartSettingsExpanded = false
    private var polygonValue: TextView? = null
    private var radiusValue: TextView? = null

    init {
        orientation = VERTICAL
        setPadding(dp(10), dp(6), dp(10), dp(12))
        elevation = dp(12).toFloat()
        background = GradientDrawable().apply { setColor(dark); cornerRadius = dp(12).toFloat() }
        build()
    }

    private fun build() {
        addView(object : View(context) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dark }
            override fun onDraw(c: Canvas) {
                val x = width / 2f
                val path = Path().apply { moveTo(x-dp(9), height.toFloat()); lineTo(x, height.toFloat()-dp(10)); lineTo(x+dp(9), height.toFloat()); close() }
                c.drawPath(path, p)
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(11)))
        addView(TextView(context).apply {
            text = "Shape Tool"; textSize = 16f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, 0, dp(7))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32)))
        body = LinearLayout(context).apply { orientation = VERTICAL }
        val maxBodyHeight = ((resources.displayMetrics.heightPixels / resources.displayMetrics.density).toInt() - 150).coerceAtLeast(260)
        addView(ScrollView(context).apply {
            isFillViewport = false
            addView(body, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(maxBodyHeight)))

        val grid = GridLayout(context).apply { columnCount = 4; useDefaultMargins = false }
        ShapeToolState.SHAPES.forEachIndexed { index, shape ->
            val cell = ShapeToolCell(context, shape, dp) { state.activeShape = shape; refresh(); onChanged() }
            gridCells[shape] = cell
            val params = GridLayout.LayoutParams(
                GridLayout.spec(index / 4, 1f), GridLayout.spec(index % 4, 1f)
            ).apply { width = 0; height = dp(69); setMargins(dp(1), dp(1), dp(1), dp(1)) }
            grid.addView(cell, params)
        }
        body.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        contextualOptions = LinearLayout(context).apply { orientation = VERTICAL; setPadding(dp(3), dp(8), dp(3), 0) }
        body.addView(contextualOptions, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        buildContextualOptions()

        divider()
        val smartRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(3), dp(5), dp(2), dp(5)) }
        smartRow.addView(TextView(context).apply { text = "Smart Shape"; textSize = 14f; setTextColor(Color.WHITE) }, LinearLayout.LayoutParams(0, dp(40), 1f))
        smartRow.addView(Switch(context).apply {
            isChecked = state.smartShapeEnabled
            setOnCheckedChangeListener { _, checked -> state.smartShapeEnabled = checked; onChanged() }
        })
        body.addView(smartRow)

        smartSettingsButton = TextView(context).apply {
            text = "Smart Shape Settings"; textSize = 13f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); setPadding(dp(8), 0, dp(8), 0)
            background = rounded(0xD90F0F0F.toInt(), dp(18))
            setOnClickListener { smartSettingsExpanded = !smartSettingsExpanded; refresh() }
        }
        body.addView(smartSettingsButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))
        smartOptions = LinearLayout(context).apply { orientation = VERTICAL; setPadding(dp(4), dp(7), dp(4), 0) }
        body.addView(smartOptions)
        buildSmartOptions()
        refresh()
    }

    private fun buildContextualOptions() {
        val fillRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        fillRow.addView(TextView(context).apply { text = "Fill"; textSize = 13f; setTextColor(Color.WHITE) }, LinearLayout.LayoutParams(0, dp(36), 1f))
        fillRow.addView(Switch(context).apply {
            isChecked = state.fillShape
            setOnCheckedChangeListener { _, checked -> state.fillShape = checked; onChanged() }
        })
        contextualOptions.addView(fillRow)
        polygonValue = addValueSlider(contextualOptions, "Sides", state.polygonSides, 3, 12, "") { state.polygonSides = it; onChanged() }
        radiusValue = addValueSlider(contextualOptions, "Corner Radius", state.cornerRadius, 0, 100, "%") { state.cornerRadius = it; onChanged() }
    }

    private fun buildSmartOptions() {
        addValueSlider(smartOptions, "Hold Delay (ms)", state.smartShapeConfig.holdDelayMs, 100, 1500, " ms") {
            state.smartShapeConfig.holdDelayMs = it; onChanged()
        }
        check("Line", state.smartShapeConfig.recognizeLine) { state.smartShapeConfig.recognizeLine = it; onChanged() }
        check("Circle / Ellipse", state.smartShapeConfig.recognizeCircleEllipse) { state.smartShapeConfig.recognizeCircleEllipse = it; onChanged() }
        check("Triangle", state.smartShapeConfig.recognizeTriangle) { state.smartShapeConfig.recognizeTriangle = it; onChanged() }
        check("Rectangle / Polygon", state.smartShapeConfig.recognizeRectanglePolygon) { state.smartShapeConfig.recognizeRectanglePolygon = it; onChanged() }
    }

    private fun check(title: String, checked: Boolean, changed: (Boolean) -> Unit) {
        smartOptions.addView(CheckBox(context).apply {
            text = title; textSize = 12.5f; setTextColor(Color.WHITE); buttonTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            isChecked = checked; setOnCheckedChangeListener { _, value -> changed(value) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)))
    }

    private fun addValueSlider(parent: LinearLayout, title: String, initial: Int, min: Int, max: Int, suffix: String, apply: (Int) -> Unit): TextView {
        // Label and slider share one group so refresh() can show or hide them together.
        val group = LinearLayout(context).apply { orientation = VERTICAL }
        val value = TextView(context).apply { text = "$title: $initial$suffix"; textSize = 12.5f; setTextColor(Color.WHITE) }
        group.addView(value, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(23)))
        group.addView(ComposeView(context).apply {
            setContent {
                var current by remember { mutableFloatStateOf(initial.coerceIn(min, max).toFloat()) }
                fun set(v: Float) {
                    val next = v.coerceIn(min.toFloat(), max.toFloat())
                    val whole = next.toInt()
                    if (whole != current.toInt()) { value.text = "$title: $whole$suffix"; apply(whole) }
                    current = next
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    StepButton(plus = false) { set(current.toInt() - 1f) }
                    IbisSlider(current, min.toFloat()..max.toFloat(), { set(it) }, null, false, Modifier.weight(1f).padding(horizontal = 4.dp))
                    StepButton(plus = true) { set(current.toInt() + 1f) }
                }
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)))
        parent.addView(group)
        return value
    }

    fun refresh() {
        gridCells.forEach { (shape, cell) -> cell.setSelected(shape == state.activeShape) }
        contextualOptions.visibility = if (state.showsFill) View.VISIBLE else View.GONE
        // Fill is always first; polygon and radius sliders are only visible for their shape.
        if (contextualOptions.childCount >= 3) {
            contextualOptions.getChildAt(1).visibility = if (state.activeShape == "Polygon") View.VISIBLE else View.GONE
            contextualOptions.getChildAt(2).visibility = if (state.activeShape == "Rounded Rectangle") View.VISIBLE else View.GONE
        }
        smartOptions.visibility = if (smartSettingsExpanded) View.VISIBLE else View.GONE
        smartSettingsButton.background = rounded(if (smartSettingsExpanded) 0xFF34383D.toInt() else 0xD90F0F0F.toInt(), dp(18))
    }

    private fun divider() { body.addView(View(context).apply { setBackgroundColor(0x66FFFFFF) }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(8); bottomMargin = dp(5) }) }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat() }

    private class ShapeToolCell(context: Context, private val shape: String, private val dp: (Int) -> Int, private val choose: () -> Unit) : LinearLayout(context) {
        private val title: TextView
        private val icon: ShapeToolIconView
        init {
            orientation = VERTICAL; gravity = Gravity.CENTER
            icon = ShapeToolIconView(context, shape, dp)
            addView(icon, LinearLayout.LayoutParams(dp(27), dp(27)))
            title = TextView(context).apply { text = shape; textSize = if (shape.length > 13) 8f else 9.5f; gravity = Gravity.CENTER; maxLines = 2; setPadding(dp(1), 0, dp(1), 0) }
            addView(title, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(32)))
            setOnClickListener { choose() }
            setSelected(false)
        }
        override fun setSelected(value: Boolean) {
            super.setSelected(value)
            val color = if (value) Color.WHITE else 0x66303030
            background = GradientDrawable().apply { setColor(color); setStroke(dp(1), 0x59FFFFFF); cornerRadius = dp(2).toFloat() }
            val foreground = if (value) 0xFF222222.toInt() else Color.WHITE
            title.setTextColor(foreground); icon.setTint(foreground)
        }
    }

    /** Custom 24x24 monoline glyph renderer for every shape selector cell. */
    private class ShapeToolIconView(context: Context, private val shape: String, private val dp: (Int) -> Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var tint = Color.WHITE
        fun setTint(color: Int) { tint = color; invalidate() }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val side = minOf(width, height).toFloat()
            val save = canvas.save()
            canvas.translate((width-side)/2f, (height-side)/2f)
            canvas.scale(side/24f, side/24f)
            paint.color = tint; paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.6f; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
            val path = Path()
            when (shape) {
                "Line" -> { path.moveTo(4f,20f); path.lineTo(20f,4f); canvas.drawPath(path,paint) }
                "Rectangle" -> canvas.drawRect(4f,5f,20f,19f,paint)
                "Circle" -> canvas.drawCircle(12f,12f,8f,paint)
                "Polygon" -> polygon(canvas, 6)
                "Arrow" -> { path.moveTo(4f,19f); path.lineTo(19f,4f); path.moveTo(10f,4f); path.lineTo(19f,4f); path.lineTo(19f,13f); canvas.drawPath(path,paint) }
                "Ellipse" -> canvas.drawOval(RectF(3f,7f,21f,17f),paint)
                "Rounded Rectangle" -> canvas.drawRoundRect(RectF(4f,5f,20f,19f),4f,4f,paint)
                "Bezier Curve" -> { path.moveTo(3f,18f); path.cubicTo(5f,2f,18f,22f,21f,6f); canvas.drawPath(path,paint) }
                "Polyline" -> { path.moveTo(3f,18f); path.lineTo(9f,7f); path.lineTo(14f,15f); path.lineTo(21f,4f); canvas.drawPath(path,paint) }
                "Speech Bubble" -> { path.addRoundRect(RectF(3f,4f,21f,17f),5f,5f,Path.Direction.CW); path.moveTo(8f,17f); path.lineTo(6f,21f); path.lineTo(13f,17f); canvas.drawPath(path,paint) }
            }
            canvas.restoreToCount(save)
        }
        private fun polygon(canvas: Canvas, sides: Int) {
            val p = Path(); val r = 8f
            for (i in 0 until sides) { val a = -Math.PI/2 + i*2*Math.PI/sides; val x=12+r*kotlin.math.cos(a).toFloat(); val y=12+r*kotlin.math.sin(a).toFloat(); if(i==0)p.moveTo(x,y) else p.lineTo(x,y) }
            p.close(); canvas.drawPath(p,paint)
        }
    }
}
