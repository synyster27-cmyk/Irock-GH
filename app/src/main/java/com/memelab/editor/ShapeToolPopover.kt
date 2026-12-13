package com.memelab.editor

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.sin

/**
 * ibis Paint X "Shape Tool" panel, rebuilt from the reference screenshots.
 *
 * Measured layout (dp, screenshots are 2x):
 *  - panel 277 wide, 16dp corners, translucent #242424 (60%) with a top caret under the toolbar button
 *  - 17sp title, 32.5dp high; darker inner box (31% black, 8dp corners) inset 7.5dp (7dp at the bottom)
 *  - 4 x 3 grid, 61.6 x 28dp cells separated by 1dp white lines; selected cell is white with a dark icon;
 *    OFF, Line, Rectangle, Circle / Hexagon, Arrow*, Ellipse, Rounded Rectangle* / Bezier, Polyline, Speech Bubble*
 *    (* = small yellow dot in the corner of the cell)
 *  - rows are 39dp high, 17sp labels, 46 x 27dp toggles (off #A6A6A6, on #396AAC, white thumb);
 *    disabled rows are dimmed (label 54%, on-track #23436A, thumb #A0A0A0)
 *  - "Corners" slider = RulerSlider (56.5dp block, black round -/+ buttons)
 *  - Fill Color swatch 70 x 26dp with white 1dp border
 *  - OFF shows "Smart Shape" (toggle) and the black "Smart Shape Settings" pill
 *
 * Per-shape settings (Draw Line by Brush, Fill, Anti-aliasing, Fill with Current Color, Fill Color) live in
 * [ShapeToolState.optionsFor]; Corners / Corner Radius are shared values on the state.
 */
class ShapeToolPopover(
    context: Context,
    private val state: ShapeToolState,
    private val onChanged: () -> Unit,
    private val dp: (Int) -> Int
) : LinearLayout(context) {

    private val panelColor = 0x99242424.toInt()
    private val innerColor = 0x4F000000
    private val dotColor = 0xFFFCD230.toInt()

    private val cells = linkedMapOf<String, ShapeCell>()
    private val caret: View
    private val smartGroup: LinearLayout
    private val smartSettingsBox: LinearLayout
    private val smartPill: TextView
    private lateinit var cornersSlider: RulerSlider
    private lateinit var radiusSlider: RulerSlider
    private val brushRow: ToggleRow
    private val fillRow: ToggleRow
    private val aaRow: ToggleRow
    private val currentColorRow: ToggleRow
    private val fillColorRow: LinearLayout
    private val fillColorLabel: TextView
    private val fillSwatch: View
    private val smartRow: ToggleRow
    private val fillGroup: LinearLayout
    private var smartSettingsExpanded = false
    private val toggleRows = mutableListOf<ToggleRow>()
    private val smartChecks = mutableListOf<ToggleRow>()

    init {
        orientation = VERTICAL
        clipChildren = false

        caret = View(context).apply { background = CaretDrawable(panelColor); visibility = GONE }
        addView(caret, LayoutParams(dp(20), dp(10)))

        val panel = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(panelColor)
            setPadding(dp(15) / 2, 0, dp(15) / 2, dp(7))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, v.width, v.height, dp(16).toFloat())
                }
            }
            clipToOutline = true
            elevation = dp(10).toFloat()
        }
        addView(panel, LayoutParams(-1, -2))

        panel.addView(TextView(context).apply {
            text = "Shape Tool"; textSize = 17f; setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, 0, 0)
        }, LayoutParams(-1, dp(65) / 2))

        val inner = LinearLayout(context).apply {
            orientation = VERTICAL
            background = GradientDrawable().apply { setColor(innerColor); cornerRadius = dp(8).toFloat() }
            setPadding(0, dp(8), 0, dp(1))
        }
        panel.addView(MaxHeightScrollView(context, (resources.displayMetrics.heightPixels - dp(170)).coerceAtLeast(dp(260))).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            addView(inner, android.widget.FrameLayout.LayoutParams(-1, -2))
        }, LayoutParams(-1, -2))

        // ---- 4 x 3 shape grid -------------------------------------------------------------------------------
        val grid = LinearLayout(context).apply { orientation = VERTICAL }
        ShapeToolState.SHAPES.chunked(4).forEachIndexed { r, rowShapes ->
            val row = LinearLayout(context).apply { orientation = HORIZONTAL }
            for (c in 0 until 4) {
                val shape = rowShapes.getOrNull(c)
                if (shape == null) {
                    row.addView(View(context), LayoutParams(0, dp(28), 1f))
                } else {
                    val cell = ShapeCell(context, shape, r, c, dp) {
                        state.activeShape = shape
                        refresh()
                        onChanged()
                    }
                    cells[shape] = cell
                    row.addView(cell, LayoutParams(0, dp(28), 1f))
                }
            }
            grid.addView(row, LayoutParams(-1, dp(28)))
        }
        inner.addView(grid, LayoutParams(-1, -2).apply { leftMargin = dp(15) / 2; rightMargin = dp(15) / 2 })

        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(0, dp(11) / 2, 0, 0)
        }
        inner.addView(content, LayoutParams(-1, -2))

        // ---- OFF: Smart Shape ---------------------------------------------------------------------------------
        smartGroup = LinearLayout(context).apply { orientation = VERTICAL }
        content.addView(smartGroup, LayoutParams(-1, -2))
        smartRow = ToggleRow("Smart Shape", dotted = true, get = { state.smartShapeEnabled }, set = { state.smartShapeEnabled = it }, enabledIf = { true })
        smartGroup.addView(smartRow.view, LayoutParams(-1, dp(39)))
        smartPill = TextView(context).apply {
            text = "Smart Shape Settings"; textSize = 17f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = dp(14).toFloat() }
            setOnClickListener { smartSettingsExpanded = !smartSettingsExpanded; refresh() }
        }
        smartGroup.addView(smartPill, LayoutParams(dp(224), dp(53) / 2).apply {
            gravity = Gravity.END; topMargin = dp(15) / 2; rightMargin = dp(15) / 2; bottomMargin = dp(8)
        })
        smartSettingsBox = LinearLayout(context).apply { orientation = VERTICAL; visibility = GONE }
        smartGroup.addView(smartSettingsBox, LayoutParams(-1, -2))
        val cfg = state.smartShapeConfig
        smartSettingsBox.addView(RulerSlider(context, "Hold Delay", cfg.holdDelayMs.toFloat(), 100f, 1500f, { "${it.toInt()} ms" }) {
            cfg.holdDelayMs = it.toInt(); onChanged()
        }, LayoutParams(-1, (dp(113) / 2f + 0.5f).toInt()))
        fun smartCheck(label: String, get: () -> Boolean, set: (Boolean) -> Unit) {
            val row = ToggleRow(label, false, get, set) { true }
            smartChecks.add(row)
            smartSettingsBox.addView(row.view, LayoutParams(-1, dp(39)))
        }
        smartCheck("Line", { cfg.recognizeLine }) { cfg.recognizeLine = it }
        smartCheck("Circle / Ellipse", { cfg.recognizeCircleEllipse }) { cfg.recognizeCircleEllipse = it }
        smartCheck("Triangle", { cfg.recognizeTriangle }) { cfg.recognizeTriangle = it }
        smartCheck("Rectangle / Polygon", { cfg.recognizeRectanglePolygon }) { cfg.recognizeRectanglePolygon = it }

        // ---- sliders ------------------------------------------------------------------------------------------
        cornersSlider = RulerSlider(context, "Corners", state.polygonSides.toFloat(),
            ShapeToolState.POLYGON_MIN.toFloat(), ShapeToolState.POLYGON_MAX.toFloat(), { it.toInt().toString() }) {
            state.polygonSides = it.toInt(); onChanged()
        }
        content.addView(cornersSlider, LayoutParams(-1, (dp(113) / 2f + 0.5f).toInt()).apply { topMargin = dp(3); bottomMargin = dp(6) })
        radiusSlider = RulerSlider(context, "Corner Radius", state.cornerRadius.toFloat(), 0f, 100f, { "${it.toInt()}%" }) {
            state.cornerRadius = it.toInt(); onChanged()
        }
        content.addView(radiusSlider, LayoutParams(-1, (dp(113) / 2f + 0.5f).toInt()).apply { topMargin = dp(3); bottomMargin = dp(6) })

        // ---- per-shape switches -------------------------------------------------------------------------------
        brushRow = ToggleRow("Draw Line by Brush", false, { state.activeOptions.drawLineByBrush }, { state.activeOptions.drawLineByBrush = it }) { true }
        content.addView(brushRow.view, LayoutParams(-1, dp(39)))

        fillGroup = LinearLayout(context).apply { orientation = VERTICAL }
        content.addView(fillGroup, LayoutParams(-1, -2))
        fillRow = ToggleRow("Fill", false, { state.activeOptions.fill }, { state.activeOptions.fill = it }) { true }
        aaRow = ToggleRow("Anti-aliasing", false, { state.activeOptions.antiAlias }, { state.activeOptions.antiAlias = it }) { state.activeOptions.fill }
        currentColorRow = ToggleRow("Fill with Current Color", false, { state.activeOptions.fillWithCurrentColor }, { state.activeOptions.fillWithCurrentColor = it }) { state.activeOptions.fill }
        fillGroup.addView(fillRow.view, LayoutParams(-1, dp(39)))
        fillGroup.addView(aaRow.view, LayoutParams(-1, dp(39)))
        fillGroup.addView(currentColorRow.view, LayoutParams(-1, dp(39)))

        fillColorRow = LinearLayout(context).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15) / 2, 0, dp(15) / 2, 0)
        }
        fillColorLabel = TextView(context).apply { text = "Fill Color"; textSize = 17f; setTextColor(Color.WHITE) }
        fillColorRow.addView(fillColorLabel, LayoutParams(0, -2, 1f))
        fillSwatch = View(context).apply { contentDescription = "Fill Color"; setOnClickListener { if (fillColorEnabled()) pickFillColor() } }
        fillColorRow.addView(fillSwatch, LayoutParams(dp(70), dp(26)))
        fillGroup.addView(fillColorRow, LayoutParams(-1, dp(39)))

        refresh()
    }

    /** Position the caret so its tip is [px] pixels from this view's left edge. */
    fun setCaretCenterX(px: Int) {
        val lp = caret.layoutParams as LayoutParams
        lp.leftMargin = (px - dp(10)).coerceAtLeast(dp(16))
        caret.layoutParams = lp
        caret.visibility = VISIBLE
    }

    private fun fillColorEnabled() = state.activeShape != "OFF" && state.activeOptions.fill && !state.activeOptions.fillWithCurrentColor

    /** Re-reads everything from [state] and shows only the rows the selected shape has in ibis. */
    fun refresh() {
        val shape = state.activeShape
        cells.forEach { (name, cell) -> cell.setPicked(name == shape) }
        val off = shape == "OFF"
        smartGroup.visibility = if (off) VISIBLE else GONE
        smartSettingsBox.visibility = if (off && smartSettingsExpanded) VISIBLE else GONE
        smartPill.background = GradientDrawable().apply { setColor(if (smartSettingsExpanded) 0xFF1E2226.toInt() else Color.BLACK); cornerRadius = dp(14).toFloat() }
        cornersSlider.visibility = if (shape == "Polygon") VISIBLE else GONE
        radiusSlider.visibility = if (shape == "Rounded Rectangle") VISIBLE else GONE
        brushRow.view.visibility = if (off) GONE else VISIBLE
        fillGroup.visibility = if (ShapeToolState.supportsFill(shape)) VISIBLE else GONE
        toggleRows.forEach { it.sync() }
        smartChecks.forEach { it.sync() }
        val enabled = fillColorEnabled()
        fillColorLabel.setTextColor(if (enabled) Color.WHITE else 0x8AFFFFFF.toInt())
        val color = state.activeOptions.fillColor
        fillSwatch.background = GradientDrawable().apply {
            setColor(if (enabled) color else (color and 0x00FFFFFF) or (0x75 shl 24))
            setStroke(dp(1), Color.WHITE); cornerRadius = dp(2).toFloat()
        }
    }

    private fun pickFillColor() {
        val options = state.activeOptions
        var color = options.fillColor
        val box = LinearLayout(context).apply {
            orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(10), dp(16), dp(4))
        }
        val preview = View(context).apply { background = GradientDrawable().apply { setColor(color); setStroke(dp(1), Color.WHITE); cornerRadius = dp(3).toFloat() } }
        box.addView(preview, LayoutParams(dp(120), dp(30)).apply { bottomMargin = dp(10) })
        val wheel = ColorWheelView(context, color) { picked ->
            color = picked or 0xFF000000.toInt()
            options.fillColor = color
            preview.background = GradientDrawable().apply { setColor(color); setStroke(dp(1), Color.WHITE); cornerRadius = dp(3).toFloat() }
            refresh(); onChanged()
        }
        box.addView(wheel, LayoutParams(dp(250), dp(250)))
        AlertDialog.Builder(context, AppUiTheme.alertDialogStyle())
            .setTitle("Fill Color").setView(box).setPositiveButton("OK", null).show()
    }

    // =====================================================================================================
    /** Label + ibis toggle row (39dp). [enabledIf] false = dimmed and not clickable, like a disabled ibis row. */
    private inner class ToggleRow(
        label: String,
        dotted: Boolean,
        private val get: () -> Boolean,
        private val set: (Boolean) -> Unit,
        private val enabledIf: () -> Boolean
    ) {
        val view = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(15) / 2, 0, dp(15) / 2, 0)
        }
        private val labelView = DotLabel(context, dotted, dotColor, dp).apply { setText(label); textSize = 17f; setTextColor(Color.WHITE) }
        private val toggle = IbisToggle(context)

        init {
            view.addView(labelView, LinearLayout.LayoutParams(0, -2, 1f))
            view.addView(toggle, LinearLayout.LayoutParams(dp(46), dp(27)))
            toggle.onToggle = { value -> set(value); refresh(); onChanged() }
            toggleRows.add(this)
        }

        fun sync() {
            val on = enabledIf()
            toggle.checked = get()
            toggle.dimmed = !on
            labelView.setTextColor(if (on) Color.WHITE else 0x8AFFFFFF.toInt())
        }
    }

    /** Grid cell: white when selected, otherwise #444 with white 1dp separators; yellow dot on premium shapes. */
    private class ShapeCell(
        context: Context,
        private val shape: String,
        private val row: Int,
        private val col: Int,
        private val dp: (Int) -> Int,
        private val choose: () -> Unit
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var picked = false
        private val d = resources.displayMetrics.density
        init { setOnClickListener { choose() }; contentDescription = shape }

        fun setPicked(v: Boolean) { if (picked != v) { picked = v; invalidate() } }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val line = d
            paint.style = Paint.Style.FILL
            paint.color = if (picked) Color.WHITE else 0xFF444444.toInt()
            canvas.drawRect(0f, 0f, w, h, paint)
            // separators: every cell draws its right and bottom edge; the first column / row also draw left / top
            paint.color = Color.WHITE
            canvas.drawRect(w - line, 0f, w, h, paint)
            canvas.drawRect(0f, h - line, w, h, paint)
            if (col == 0) canvas.drawRect(0f, 0f, line, h, paint)
            if (row == 0) canvas.drawRect(0f, 0f, w, line, paint)

            val ink = if (picked) 0xFF222222.toInt() else Color.WHITE
            if (shape == "OFF") {
                paint.color = ink; paint.textSize = 15f * resources.displayMetrics.scaledDensity; paint.textAlign = Paint.Align.CENTER
                val fm = paint.fontMetrics
                canvas.drawText("OFF", w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, paint)
            } else {
                drawGlyph(canvas, w, h, ink)
            }
            if (shape in ShapeToolState.MARKED_SHAPES) {
                paint.style = Paint.Style.FILL; paint.color = 0xFFFCD230.toInt()
                canvas.drawCircle(w - 6f * d, 5.5f * d, 2f * d, paint)
            }
        }

        /** 24-unit monoline glyphs drawn into a 20dp square, like the thin white ibis icons. */
        private fun drawGlyph(canvas: Canvas, w: Float, h: Float, ink: Int) {
            val side = 20f * d
            val save = canvas.save()
            canvas.translate((w - side) / 2f, (h - side) / 2f)
            canvas.scale(side / 24f, side / 24f)
            paint.style = Paint.Style.STROKE; paint.color = ink
            paint.strokeWidth = 1.25f * 24f / 20f * 0.9f
            paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND
            val p = Path()
            when (shape) {
                "Line" -> { p.moveTo(4f, 20f); p.lineTo(20f, 4f); canvas.drawPath(p, paint) }
                "Rectangle" -> canvas.drawRect(4f, 4f, 20f, 20f, paint)
                "Circle" -> canvas.drawCircle(12f, 12f, 8.5f, paint)
                "Polygon" -> {
                    for (i in 0 until 6) {
                        val a = -Math.PI / 2 + i * Math.PI / 3
                        val x = 12f + 9f * cos(a).toFloat(); val y = 12f + 9f * sin(a).toFloat()
                        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                    }
                    p.close(); canvas.drawPath(p, paint)
                }
                "Arrow" -> { p.moveTo(4f, 20f); p.lineTo(20f, 4f); p.moveTo(11f, 4f); p.lineTo(20f, 4f); p.lineTo(20f, 13f); canvas.drawPath(p, paint) }
                "Ellipse" -> canvas.drawOval(RectF(2.5f, 6.5f, 21.5f, 17.5f), paint)
                "Rounded Rectangle" -> canvas.drawRoundRect(RectF(4f, 4f, 20f, 20f), 5f, 5f, paint)
                "Bezier Curve" -> { p.moveTo(18f, 4.5f); p.cubicTo(7f, 3f, 5.5f, 11f, 11f, 12.5f); p.cubicTo(17f, 14f, 17f, 20f, 5f, 20f); canvas.drawPath(p, paint) }
                "Polyline" -> { p.moveTo(3.5f, 20f); p.lineTo(9f, 7f); p.lineTo(14f, 15f); p.lineTo(20.5f, 3.5f); canvas.drawPath(p, paint) }
                "Speech Bubble" -> {
                    p.addOval(RectF(3f, 3f, 21f, 19f), Path.Direction.CW)
                    p.moveTo(7.5f, 17f); p.lineTo(5f, 21.5f); p.lineTo(12f, 18.8f)
                    canvas.drawPath(p, paint)
                }
            }
            canvas.restoreToCount(save)
        }
    }

    /** ibis switch: 46 x 27dp, white thumb; off #A6A6A6, on #396AAC; dimmed variant for disabled rows. */
    private class IbisToggle(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val d = resources.displayMetrics.density
        var checked = false
            set(v) { if (field != v) { field = v; invalidate() } }
        var dimmed = false
            set(v) { if (field != v) { field = v; invalidate() } }
        var onToggle: ((Boolean) -> Unit)? = null

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val trackH = 26f * d
            val top = (h - trackH) / 2f
            paint.style = Paint.Style.FILL
            paint.color = when {
                !dimmed && checked -> 0xFF396AAC.toInt()
                !dimmed -> 0xFFA6A6A6.toInt()
                checked -> 0xFF23436A.toInt()
                else -> 0xFF626262.toInt()
            }
            canvas.drawRoundRect(RectF(0f, top, w, top + trackH), trackH / 2f, trackH / 2f, paint)
            val r = 12f * d
            val cx = if (checked) w - r - 1.5f * d else r + 1.5f * d
            paint.color = if (dimmed) 0xFFA0A0A0.toInt() else Color.WHITE
            canvas.drawCircle(cx, h / 2f, r, paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> return !dimmed
                MotionEvent.ACTION_UP -> {
                    if (!dimmed && event.x in 0f..width.toFloat() && event.y in 0f..height.toFloat()) {
                        checked = !checked; onToggle?.invoke(checked); performClick()
                    }
                    return true
                }
            }
            return !dimmed
        }

        override fun performClick(): Boolean { super.performClick(); return true }
    }

    /** Label that can carry the small yellow ibis "premium" dot after its text. */
    private class DotLabel(context: Context, private val dotted: Boolean, private val dotColor: Int, private val dp: (Int) -> Int) : TextView(context) {
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dotColor }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (dotted) {
                val textW = paint.measureText(text.toString())
                canvas.drawCircle(paddingLeft + textW + dp(4), height / 2f - dp(8), dp(2).toFloat(), dotPaint)
            }
        }
    }

    private class CaretDrawable(private val color: Int) : android.graphics.drawable.Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
            canvas.drawPath(Path().apply { moveTo(0f, h); lineTo(w / 2f, 0f); lineTo(w, h); close() }, paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
        @Suppress("DEPRECATION")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    /** ScrollView that wraps its content up to [maxHeightPx], so tall settings (Smart Shape) scroll inside the panel. */
    private class MaxHeightScrollView(context: Context, private val maxHeightPx: Int) : ScrollView(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxHeightPx, MeasureSpec.AT_MOST))
        }
    }
}
