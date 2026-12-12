package com.memelab.editor

import com.memelab.editor.ui.Studio
import com.memelab.editor.tools.SmudgeTexture

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.HorizontalScrollView

/** Dark floating property controls; every slider writes directly to the active canvas tool. */
class ToolPropertiesPopup(
    context: Context,
    private val toolId: String,
    private val canvas: MemeCanvasView,
    private val state: ToolPropertiesState,
    private val brushState: BrushEraserState,
    private val selectedBrushPreset: () -> BrushStyle,
    private val selectBrushPreset: (BrushStyle) -> Unit,
    private val onChanged: () -> Unit,
    private val dp: (Int) -> Int
) : LinearLayout(context) {
    private val presets = listOf(
        "Hard Pen" to BrushStyle.PEN,
        "Soft Pen" to BrushStyle.SOFT,
        "Airbrush" to BrushStyle.AIRBRUSH,
        "Marker" to BrushStyle.MARKER
    )
    init {
        orientation = VERTICAL
        setPadding(dp(14), dp(10), dp(14), dp(12))
        background = GradientDrawable().apply { setColor(Color.argb(224,48,48,48)); cornerRadius = dp(12).toFloat(); setStroke(dp(1), Color.argb(75,255,255,255)) }
        val title = TextView(context).apply { text = when (toolId) { "eraser" -> "Eraser"; "smudge" -> "Smudge"; else -> "Brush" }; textSize = 15f; setTextColor(Color.WHITE); setPadding(0,0,0,dp(6)) }
        addView(title)
        when (toolId) {
            "brush", "eraser" -> buildBrushControls()
            "smudge" -> buildSmudgeControls()
            // Healing and Clone Stamp are intentionally handled by the Compose
            // HealingCloneSelectorPanel; they must not fall back to this native panel.
            "blur" -> {
                slider("Thickness", canvas.softenSize.toInt(), 1, 300, " px") { canvas.softenSize = it.toFloat(); onChanged() }
                slider("Strength", canvas.softenStrength, 0, 100, "%") { canvas.softenStrength = it.coerceAtLeast(1); onChanged() }
            }
            "bucket", "magic_wand" -> {
                slider("Color Tolerance", state.colorTolerance, 0, 255, "") { state.colorTolerance = it; canvas.fillTolerancePct = (it * 100f / 255f).toInt(); onChanged() }
                slider("Expand / Shrink", state.expandShrinkPx, -10, 10, " px") { state.expandShrinkPx = it; canvas.fillGrowPx = it; onChanged() }
            }
            else -> {
                slider("Size", state.fallbackSize, 1, 300, " px") { state.fallbackSize = it; onChanged() }
                slider("Strength", state.fallbackStrength, 0, 100, "%") { state.fallbackStrength = it; canvas.strength = it.coerceAtLeast(1); onChanged() }
            }
        }
    }


    private fun buildSmudgeControls() {
        val previewRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(2), 0, dp(7)) }
        val preview = View(context).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT); setStroke(dp(2), Color.WHITE) }
            val d = (canvas.smudgeSize * .55f).toInt().coerceIn(dp(12), dp(52))
            layoutParams = LayoutParams(d, d).apply { marginEnd = dp(10) }
        }
        previewRow.addView(preview)
        val previewText = TextView(context).apply { text = "Smudge tip  ·  ${canvas.smudgeSize.toInt()} px"; textSize = 11f; setTextColor(Color.LTGRAY) }
        previewRow.addView(previewText)
        addView(previewRow)
        ibisSlider("Thickness", canvas.smudgeSize.toInt(), 2, 200, " px") { value ->
            canvas.smudgeSize = value.toFloat(); val d = (value * .55f).toInt().coerceIn(dp(12), dp(52))
            preview.layoutParams = preview.layoutParams.apply { width = d; height = d }; preview.requestLayout()
            previewText.text = "Smudge tip  ·  $value px"; onChanged()
        }
        ibisSlider("Strength", canvas.smudgeStrength, 1, 100, "%") { canvas.smudgeStrength = it; onChanged() }
        ibisSlider("Edge hardness", canvas.smudgeHardness, 0, 100, "%") { canvas.smudgeHardness = it; onChanged() }
        ibisSlider("Opacity", canvas.smudgeBrushOpacity, 1, 100, "%") { canvas.smudgeBrushOpacity = it; onChanged() }

        addView(TextView(context).apply { text = "Smudge texture"; textSize = 11f; setTextColor(Color.LTGRAY); setPadding(0, dp(7), 0, dp(4)) })
        val textureRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        SmudgeTexture.values().forEach { texture ->
            val label = texture.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
            val view = chip(label, canvas.smudgeTexture == texture) {
                canvas.smudgeTexture = texture
                for (i in 0 until textureRow.childCount) setChipSelected(textureRow.getChildAt(i) as TextView, SmudgeTexture.values()[i] == texture)
                onChanged()
            }
            textureRow.addView(view, LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(3) })
        }
        addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(textureRow) })

        var expanded = false
        val more = TextView(context).apply {
            text = "More Smudge Settings  ▾"; textSize = 11f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE); setPadding(dp(8), dp(9), dp(8), dp(7))
            background = GradientDrawable().apply { setColor(Color.argb(48,255,255,255)); cornerRadius = dp(7).toFloat() }
        }
        addView(more)
        val advanced = LinearLayout(context).apply { orientation = VERTICAL; visibility = GONE; setPadding(0, dp(4), 0, 0) }
        fun advancedSlider(label: String, value: Int, min: Int, max: Int, suffix: String = "%", apply: (Int) -> Unit) {
            val row = LinearLayout(context).apply { orientation = VERTICAL }
            row.addView(TextView(context).apply { text = label; textSize = 10f; setTextColor(Color.LTGRAY) })
            val holder = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val valueLabel = TextView(context).apply { text = "$value$suffix"; textSize = 10f; setTextColor(Color.WHITE); gravity = Gravity.END; minWidth = dp(42) }
            val track = ThinIbisTrack(context, min, max, value) { v -> apply(v); valueLabel.text = "$v$suffix"; onChanged() }
            holder.addView(track, LayoutParams(0, dp(28), 1f)); holder.addView(valueLabel)
            row.addView(holder); advanced.addView(row)
        }
        advancedSlider("Texture opacity", canvas.smudgeTextureOpacity, 0, 100) { canvas.smudgeTextureOpacity = it }
        advancedSlider("Texture scale", canvas.smudgeTextureScale, 10, 400) { canvas.smudgeTextureScale = it }
        advancedSlider("Texture angle", canvas.smudgeTextureAngle, 0, 359, "°") { canvas.smudgeTextureAngle = it }
        advancedSlider("Pressure sensitivity", canvas.smudgePressureSensitivity, 0, 100) { canvas.smudgePressureSensitivity = it }
        advancedSlider("Speed sensitivity", canvas.smudgeSpeedSensitivity, 0, 100) { canvas.smudgeSpeedSensitivity = it }
        fun toggleChip(label: String, initial: Boolean, apply: (Boolean) -> Unit) {
            var checked = initial
            lateinit var item: TextView
            item = chip("$label: ${if (checked) "On" else "Off"}", checked) {
                checked = !checked; item.text = "$label: ${if (checked) "On" else "Off"}"; setChipSelected(item, checked)
                apply(checked); onChanged()
            }
            advanced.addView(item, LayoutParams(-1, dp(32)).apply { topMargin = dp(3) })
        }
        toggleChip("Texture follows brush", canvas.smudgeTextureMovement) { canvas.smudgeTextureMovement = it }
        toggleChip("Texture antialiasing", canvas.smudgeTextureAntialias) { canvas.smudgeTextureAntialias = it }
        toggleChip("Invert texture", canvas.smudgeTextureInverted) { canvas.smudgeTextureInverted = it }
        addView(advanced)
        more.setOnClickListener { expanded = !expanded; advanced.visibility = if (expanded) VISIBLE else GONE; more.text = if (expanded) "More Smudge Settings  ▴" else "More Smudge Settings  ▾" }
    }

    private fun buildBrushControls() {
        val eraser = toolId == "eraser"
        val size = if (eraser) canvas.eraserSize else canvas.brushSize
        val opacity = if (eraser) canvas.eraserOpacity else canvas.brushOpacity
        if (eraser) {
            // ibis-inspired eraser panel: visible tip preview + compact thin sliders with +/- nudges.
            val previewRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3), 0, dp(8)) }
            val preview = View(context).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT); setStroke(dp(2), Color.WHITE) }
                val diameter = (canvas.eraserSize * .55f).toInt().coerceIn(dp(10), dp(48))
                layoutParams = LayoutParams(diameter, diameter).apply { marginEnd = dp(10) }
            }
            previewRow.addView(preview)
            previewRow.addView(TextView(context).apply {
                text = "Eraser tip preview  ·  ${canvas.eraserSize.toInt()} px"
                textSize = 11f; setTextColor(Color.LTGRAY)
            })
            addView(previewRow)
            ibisSlider("Thickness", canvas.eraserSize.toInt(), 1, 300, " px") { value ->
                canvas.eraserSize = value.toFloat(); brushState.eraserSettings.size = value.toFloat()
                val d = (value * .55f).toInt().coerceIn(dp(10), dp(48))
                preview.layoutParams = preview.layoutParams.apply { width = d; height = d }; preview.requestLayout()
                previewRow.getChildAt(1).let { (it as TextView).text = "Eraser tip preview  ·  $value px" }
                onChanged()
            }
            ibisSlider("Opacity", opacity, 1, 100, "%") { value ->
                canvas.eraserOpacity = value; brushState.eraserSettings.opacity = value; onChanged()
            }
            ibisSlider("Edge hardness", canvas.eraserHardness, 0, 100, "%") { value ->
                canvas.eraserHardness = value; brushState.eraserSettings.hardness = value; onChanged()
            }
            addView(TextView(context).apply { text = "Edge preset"; textSize = 11f; setTextColor(Color.LTGRAY); setPadding(0, dp(7), 0, dp(4)) })
            val edgeRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val edgeChips = mutableListOf<Pair<TextView, Int>>()
            listOf("Hard Edge" to 100, "Soft Edge" to 25).forEach { (label, hardness) ->
                val view = chip(label, canvas.eraserHardness == hardness) {
                    canvas.eraserHardness = hardness; brushState.eraserSettings.hardness = hardness
                    edgeChips.forEach { (v, h) -> setChipSelected(v, h == hardness) }; onChanged()
                }
                edgeChips.add(view to hardness)
                edgeRow.addView(view, LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(5) })
            }
            addView(edgeRow)
            addView(TextView(context).apply { text = "Tip shape"; textSize = 11f; setTextColor(Color.LTGRAY); setPadding(0, dp(7), 0, dp(4)) })
            val shapeRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val shapeChips = mutableListOf<Pair<TextView, String>>()
            listOf("Round", "Square").forEach { shape ->
                val view = chip(shape, canvas.eraserShape.equals(shape, true)) {
                    canvas.eraserShape = shape; brushState.eraserSettings.preset = shape
                    shapeChips.forEach { (v, value) -> setChipSelected(v, value == shape) }; onChanged()
                }
                shapeChips.add(view to shape)
                shapeRow.addView(view, LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(5) })
            }
            addView(shapeRow)
        } else {
            slider("Thickness", size.toInt(), 1, 300, " px") { value -> canvas.brushSize = value.toFloat(); brushState.brushSettings.size = value.toFloat(); onChanged() }
            slider("Opacity", opacity, 0, 100, "%") { value -> canvas.brushOpacity = value.coerceAtLeast(1); brushState.brushSettings.opacity = value.coerceAtLeast(1); onChanged() }
            addView(TextView(context).apply { text = "Brush Tip / Preset"; textSize = 12f; setTextColor(Color.LTGRAY); setPadding(0,dp(8),0,dp(4)) })
            val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            presets.forEach { (name, style) ->
                row.addView(chip(name, selectedBrushPreset() == style) {
                    selectBrushPreset(style); brushState.brushSettings.preset = style; onChanged()
                }, LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(4) })
            }
            addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(row) })
        }
    }

    private fun chip(label: String, selected: Boolean, action: () -> Unit): TextView = TextView(context).apply {
        text = label; textSize = 10f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        setPadding(dp(7), dp(7), dp(7), dp(7)); setChipSelected(this, selected)
        setOnClickListener { action() }
    }

    private fun setChipSelected(view: TextView, selected: Boolean) {
        view.background = GradientDrawable().apply {
            setColor(if (selected) Color.argb(125, 75, 120, 184) else Color.argb(55, 255, 255, 255))
            cornerRadius = dp(7).toFloat(); setStroke(dp(if (selected) 2 else 1), if (selected) Color.WHITE else Color.argb(65,255,255,255))
        }
    }

    private fun ibisSlider(label: String, initial: Int, min: Int, max: Int, suffix: String, changed: (Int) -> Unit) {
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3), 0, dp(3)) }
        val labelView = TextView(context).apply { text = label; textSize = 11f; setTextColor(Color.WHITE); minWidth = dp(82) }
        val valueView = TextView(context).apply { text = "$initial$suffix"; textSize = 11f; setTextColor(Color.LTGRAY); gravity = Gravity.END; minWidth = dp(42) }
        val minus = nudgeButton("−")
        val plus = nudgeButton("+")
        var current = initial.coerceIn(min, max)
        lateinit var track: ThinIbisTrack
        fun setValue(v: Int, notify: Boolean) {
            current = v.coerceIn(min, max); valueView.text = "$current$suffix"; track.progress = current; track.invalidate()
            if (notify) changed(current)
        }
        track = ThinIbisTrack(context, min, max, current) { v -> setValue(v, true) }
        minus.setOnClickListener { setValue(current - if (max > 100) 1 else 5, true) }
        plus.setOnClickListener { setValue(current + if (max > 100) 1 else 5, true) }
        row.addView(labelView); row.addView(minus, LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(5) })
        row.addView(track, LayoutParams(0, dp(28), 1f)); row.addView(valueView, LayoutParams(dp(48), -2)); row.addView(plus, LayoutParams(dp(30), dp(30)).apply { marginStart = dp(5) })
        addView(row)
    }

    private fun nudgeButton(label: String): TextView = TextView(context).apply {
        text = label; textSize = 19f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.BLACK) }
    }

    private class ThinIbisTrack(context: Context, private val minValue: Int, private val maxValue: Int, initial: Int, private val changed: (Int) -> Unit) : View(context) {
        var progress = initial
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(22,22,22); strokeWidth = dp(5f); strokeCap = Paint.Cap.ROUND }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(77,120,184); strokeWidth = dp(5f); strokeCap = Paint.Cap.ROUND }
        private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private fun dp(v: Float) = v * resources.displayMetrics.density
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas); val cy = height / 2f; val left = dp(7f); val right = width - dp(7f)
            val f = ((progress - minValue).toFloat() / (maxValue - minValue).coerceAtLeast(1)).coerceIn(0f,1f); val x = left + (right-left)*f
            canvas.drawLine(left,cy,right,cy,trackPaint); canvas.drawLine(left,cy,x,cy,fillPaint); canvas.drawCircle(x,cy,dp(9f),thumbPaint)
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE || event.action == MotionEvent.ACTION_UP) {
                val left = dp(7f); val right = (width - dp(7f)).coerceAtLeast(left+1); val f = ((event.x-left)/(right-left)).coerceIn(0f,1f)
                progress = (minValue + f*(maxValue-minValue)).toInt().coerceIn(minValue,maxValue); invalidate(); changed(progress)
                return true
            }
            return true
        }
    }

    private fun slider(label: String, initial: Int, min: Int, max: Int, suffix: String, changed: (Int) -> Unit) {
        val value = TextView(context).apply { text = "$label: $initial$suffix"; textSize = 12f; setTextColor(Color.WHITE) }
        addView(value)
        addView(SeekBar(context).apply {
            this.max = max - min
            progress = (initial - min).coerceIn(0, this.max)
            Studio.styleSeekBar(this)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = progress + min
                    value.text = "$label: $v$suffix"
                    if (fromUser) changed(v)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }, LayoutParams(-1, dp(36)))
    }
}
