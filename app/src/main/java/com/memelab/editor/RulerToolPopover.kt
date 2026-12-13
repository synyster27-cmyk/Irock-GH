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
import kotlin.math.abs
import android.widget.TextView

/**
 * ibisPaint X style Ruler panel.
 *
 * Layout (dp, measured from the reference screenshot at 2x):
 *  - panel 277 wide, 16dp corners, darker header block + lighter lower block
 *  - section titles 17sp white; black icon bars 262 x 33, 8dp corners
 *  - icon cells 33.5 wide, right aligned, OFF cell takes the remaining left space
 *  - "Ruler Color" box 262 x 78 with two 37dp rows and 71 x 26 gradient swatches
 *  - caret on top, centred under the toolbar button (see [setCaretCenterX])
 */
class RulerToolPopover(
    context: Context,
    private val state: RulerState,
    private val changed: () -> Unit,
    private val dp: (Int) -> Int
) : LinearLayout(context) {

    private val rulerGlyphs = linkedMapOf<String, RulerGlyph>()
    private val symmetryGlyphs = linkedMapOf<String, RulerGlyph>()
    private lateinit var rulerColorSwatch: View
    private lateinit var symmetryColorSwatch: View
    private val caret: View
    private lateinit var rulerMenu: LinearLayout
    private val symmetryPanels = linkedMapOf<String, LinearLayout>()
    private val bars = linkedMapOf<String, LinearLayout>()
    private val whole = { v: Float -> v.toInt().toString() }
    private val percent = { v: Float -> String.format(java.util.Locale.US, "%.1f%%", v) }
    private var menuType: String? = null
    private val headerBlock: LinearLayout
    private val lowerBlock: LinearLayout

    private val headerColor = 0xC8666666.toInt()
    private val lowerColor = 0xC8808080.toInt()
    private val boxColor = 0xC85A5A5A.toInt()
    private val selectedBlue = 0xFF5C8DE6.toInt()

    init {
        orientation = VERTICAL
        clipChildren = false

        // Caret (hidden until the host tells us where the button is).
        caret = View(context).apply {
            background = CaretDrawable(headerColor)
            visibility = GONE
        }
        addView(caret, LayoutParams(dp(20), dp(10)))

        val panel = LinearLayout(context).apply {
            orientation = VERTICAL
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, v.width, v.height, dp(16).toFloat())
                }
            }
            clipToOutline = true
            elevation = dp(10).toFloat()
        }
        addView(panel, LayoutParams(-1, -2))

        headerBlock = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(headerColor)
            setPadding(dp(7), dp(3), dp(7), dp(6))
        }
        panel.addView(headerBlock, LayoutParams(-1, -2))
        headerBlock.addView(title("Ruler"))
        headerBlock.addView(
            iconBar(
                "ruler",
                listOf("OFF", "Straight", "Circular", "Elliptical", "Radial"),
                rulerGlyphs
            ) { pickRuler(it) }
        )
        rulerMenu = LinearLayout(context).apply {
            orientation = VERTICAL
            visibility = GONE
            background = GradientDrawable().apply {
                setColor(0xFFE8E8E8.toInt())
                val r = dp(9).toFloat()
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
            }
        }
        headerBlock.addView(rulerMenu, LayoutParams(-1, -2))

        lowerBlock = LinearLayout(context).apply {
            orientation = VERTICAL
            setBackgroundColor(lowerColor)
            setPadding(dp(7), dp(0), dp(7), dp(8))
        }
        panel.addView(lowerBlock, LayoutParams(-1, -2))
        lowerBlock.addView(title("Symmetry Ruler"))
        lowerBlock.addView(
            iconBar(
                "symmetry",
                listOf("OFF", "Mirror", "Kaleidoscope", "Rotation", "Array", "Perspective"),
                symmetryGlyphs
            ) { pickSymmetry(it) }
        )
        buildSymmetryPanels()
        symmetryPanels.values.forEach { lowerBlock.addView(it, LayoutParams(-1, -2)) }
        lowerBlock.addView(title("Ruler Color"))

        val colorBox = LinearLayout(context).apply {
            orientation = VERTICAL
            background = GradientDrawable().apply { setColor(boxColor); cornerRadius = dp(10).toFloat() }
            setPadding(dp(8), 0, dp(8), 0)
        }
        colorBox.addView(colorRow("Ruler", true), LayoutParams(-1, dp(39)))
        colorBox.addView(colorRow("Symmetry Ruler", false), LayoutParams(-1, dp(39)))
        lowerBlock.addView(colorBox, LayoutParams(-1, dp(78)))
        refresh()
    }

    /** Position the caret so its tip is [px] pixels from this view's left edge. */
    fun setCaretCenterX(px: Int) {
        val lp = caret.layoutParams as LayoutParams
        lp.leftMargin = (px - dp(10)).coerceAtLeast(dp(16))
        caret.layoutParams = lp
        caret.visibility = VISIBLE
    }

    private fun title(text: String) = TextView(context).apply {
        this.text = text
        textSize = 17f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), 0, 0, 0)
        layoutParams = LayoutParams(-1, dp(30))
    }

    private fun barBackground(attached: Boolean) = GradientDrawable().apply {
        setColor(Color.BLACK)
        val r = dp(9).toFloat(); val bottom = if (attached) 0f else r
        cornerRadii = floatArrayOf(r, r, r, r, bottom, bottom, bottom, bottom)
    }

    private fun iconBar(key: String, names: List<String>, target: MutableMap<String, RulerGlyph>, pick: (String) -> Unit): View {
        val bar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = barBackground(false)
        }
        bars[key] = bar
        names.forEach { name ->
            val glyph = RulerGlyph(context, name, dp) { pick(name) }
            target[name] = glyph
            if (name == "OFF") {
                bar.addView(glyph, LinearLayout.LayoutParams(dp(34), -1))
                bar.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))   // OFF hugs the left edge, icons the right
            } else {
                bar.addView(glyph, LinearLayout.LayoutParams(dp(67) / 2, -1))
            }
        }
        bar.layoutParams = LayoutParams(-1, dp(33))
        return bar
    }

    private fun attachBar(key: String, attached: Boolean) { bars[key]?.background = barBackground(attached) }

    private fun colorRow(label: String, ruler: Boolean): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(TextView(context).apply {
            text = label
            textSize = 17f
            setTextColor(Color.WHITE)
            setPadding(dp(1), 0, 0, 0)
        }, LayoutParams(0, -1, 1f))
        val swatch = View(context).apply {
            contentDescription = "$label color"
            setOnClickListener { showColorChoices(ruler) }
        }
        if (ruler) rulerColorSwatch = swatch else symmetryColorSwatch = swatch
        row.addView(swatch, LayoutParams(dp(71), dp(26)))
        return row
    }

    private fun settingsBox(caption: String): LinearLayout {
        val box = LinearLayout(context).apply {
            orientation = VERTICAL
            visibility = GONE
            background = GradientDrawable().apply {
                setColor(boxColor)
                val r = dp(9).toFloat()
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
            }
            setPadding(0, 0, 0, dp(3))
        }
        box.addView(TextView(context).apply {
            text = caption
            textSize = 16f
            setTextColor(0xFFE6E6E6.toInt())
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }, LayoutParams(-1, dp(23)))
        return box
    }

    private fun LinearLayout.slider(title: String, initial: Float, min: Float, max: Float, fmt: (Float) -> String, apply: (Float) -> Unit) {
        addView(RulerSlider(context, title, initial, min, max, fmt) { v -> apply(v); changed() }, LayoutParams(-1, (dp(113) / 2f + 0.5f).toInt()))
    }

    /** "Initial Position" row: label on the left, round black buttons on the right (ibis: 56dp row). */
    private fun LinearLayout.positionRow(glyphs: List<PositionGlyph>) {
        val row = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), 0, dp(7), 0) }
        row.addView(TextView(context).apply {
            text = "Initial Position"
            textSize = 18f
            setTextColor(Color.WHITE)
        }, LayoutParams(0, -2, 1f))
        glyphs.forEachIndexed { i, g ->
            row.addView(g, LayoutParams(dp(33), dp(33)).apply { if (i > 0) leftMargin = dp(5) / 2 })
        }
        addView(row, LayoutParams(-1, dp(56)))
    }

    /** One settings box per symmetry ruler, exactly the controls ibis shows; only the active one is visible. */
    private fun buildSymmetryPanels() {
        symmetryPanels["Mirror"] = settingsBox("Mirror Ruler").apply {
            slider("Phase", state.phaseOf("Mirror"), -100f, 300f, percent) { state.setPhase("Mirror", it) }
        }
        symmetryPanels["Kaleidoscope"] = settingsBox("Kaleidoscope Ruler").apply {
            slider("Division", state.kaleidoscopeDivisions.toFloat(), 2f, 80f, whole) { state.kaleidoscopeDivisions = it.toInt() }
            slider("Phase", state.phaseOf("Kaleidoscope"), -100f, 300f, percent) { state.setPhase("Kaleidoscope", it) }
        }
        symmetryPanels["Rotation"] = settingsBox("Rotation Ruler").apply {
            slider("Division", state.rotationDivisions.toFloat(), 2f, 80f, whole) { state.rotationDivisions = it.toInt() }
            slider("Phase", state.phaseOf("Rotation"), -100f, 300f, percent) { state.setPhase("Rotation", it) }
        }
        symmetryPanels["Array"] = settingsBox("Array Ruler").apply {
            slider("Division X", state.arrayDivisions.toFloat(), 1f, 10f, whole) { state.arrayDivisions = it.toInt() }
            slider("Division Y", state.arrayRows.toFloat(), 1f, 10f, whole) { state.arrayRows = it.toInt() }
            positionRow(listOf(PositionGlyph(context, 3) { showArrayInitialPosition() }))
        }
        symmetryPanels["Perspective"] = settingsBox("Perspective Array Ruler").apply {
            slider("Division X", state.divisionX.toFloat(), 1f, 10f, whole) { state.divisionX = it.toInt() }
            slider("Division Y", state.divisionY.toFloat(), 1f, 10f, whole) { state.divisionY = it.toInt() }
            slider("Division Z", state.divisionZ.toFloat(), 1f, 10f, whole) { state.divisionZ = it.toInt() }
            slider("Phase", state.phase, -100f, 300f, percent) { state.phase = it }
            positionRow((0..2).map { mode ->
                PositionGlyph(context, mode) {
                    state.perspectiveMode = mode
                    state.symmetryTransform.rotation = 0f
                    changed()
                }
            })
        }
    }

    /** Picks which Array cell is the "initial position": the cell you draw in; every other cell receives a copy. */
    private fun showArrayInitialPosition() {
        val picker = ArrayCellPicker(context, state.arrayDivisions, state.arrayRows, state.arrayOriginX, state.arrayOriginY, dp) { x, y ->
            state.arrayOriginX = x; state.arrayOriginY = y
            changed()
        }
        val box = LinearLayout(context).apply { gravity = Gravity.CENTER; setPadding(dp(16), dp(12), dp(16), dp(4)) }
        box.addView(picker, LayoutParams(dp(220), dp(220)))
        AlertDialog.Builder(context, AppUiTheme.alertDialogStyle())
            .setTitle("Initial Position")
            .setView(box)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun pickRuler(name: String) {
        if (name == "OFF") {
            state.activeRuler = "OFF"
            hideMenu()
        } else {
            val sameMenuOpen = menuType == name
            state.activeRuler = name          // also creates the first ruler of this type
            if (sameMenuOpen) hideMenu() else showMenu(name)
        }
        refresh()
        changed()
    }

    private fun pickSymmetry(name: String) {
        state.activeSymmetry = name
        refresh()
        changed()
    }

    private fun hideMenu() {
        menuType = null
        rulerMenu.visibility = GONE
        rulerMenu.removeAllViews()
    }

    /** ibis "Add / Select / Delete <type> Ruler" list, shown right under the ruler icon bar. */
    private fun showMenu(type: String) {
        menuType = type
        rulerMenu.removeAllViews()
        val name = RulerState.displayName(type)
        val actions = listOf<Pair<String, () -> Unit>>(
            "Add $name Ruler" to { state.addRuler(type); Unit },
            "Select $name Ruler" to { state.selectNext(type); Unit },
            "Delete $name Ruler" to {
                if (state.deleteSelected(type) == 0) state.activeRuler = "OFF"
                Unit
            }
        )
        actions.forEachIndexed { index, (label, run) ->
            if (index > 0) rulerMenu.addView(View(context).apply { setBackgroundColor(0xFFB9B9B9.toInt()) }, LayoutParams(-1, 1))
            rulerMenu.addView(TextView(context).apply {
                text = label
                textSize = 18f
                setTextColor(0xFF101010.toInt())
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(19), 0, dp(8), 0)
                setOnClickListener { run(); hideMenu(); refresh(); changed() }
            }, LayoutParams(-1, dp(34)))
        }
        rulerMenu.visibility = VISIBLE
    }

    /** Colour wheel picker (same ibis wheel the colour window uses). */
    private fun showColorChoices(ruler: Boolean) {
        var color = if (ruler) state.rulerColor else state.symmetryRulerColor
        val box = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(10), dp(16), dp(4))
        }
        val preview = View(context).apply { background = colorSwatch(color) }
        box.addView(preview, LayoutParams(dp(120), dp(30)).apply { bottomMargin = dp(10) })
        val wheel = ColorWheelView(context, color) { picked ->
            color = picked or 0xFF000000.toInt()
            if (ruler) state.rulerColor = color else state.symmetryRulerColor = color
            preview.background = colorSwatch(color)
            refresh()
            changed()
        }
        box.addView(wheel, LayoutParams(dp(250), dp(250)))
        AlertDialog.Builder(context, AppUiTheme.alertDialogStyle())
            .setTitle(if (ruler) "Ruler Color" else "Symmetry Ruler Color")
            .setView(box)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun refresh() {
        rulerGlyphs.forEach { (name, v) -> v.selectedColor = selectedBlue; v.setSelectedState(state.activeRuler == name) }
        symmetryGlyphs.forEach { (name, v) -> v.selectedColor = selectedBlue; v.setSelectedState(state.activeSymmetry == name) }
        // The panel only grows while a symmetry ruler is chosen; with OFF it falls back to its default size.
        symmetryPanels.forEach { (type, box) -> box.visibility = if (state.activeSymmetry == type) VISIBLE else GONE }
        attachBar("symmetry", state.activeSymmetry != "OFF")
        attachBar("ruler", menuType != null)
        rulerColorSwatch.background = colorSwatch(state.rulerColor)
        symmetryColorSwatch.background = colorSwatch(state.symmetryRulerColor)
    }

    /** Glossy ibis swatch: translucent checker corner on the left, bright colour with a diagonal gloss. */
    private fun colorSwatch(color: Int): android.graphics.drawable.Drawable {
        val base = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(blend(color, Color.WHITE, 0.25f), color, color)
        ).apply {
            cornerRadius = dp(5).toFloat()
            setStroke(dp(1), 0xFFF2F2F2.toInt())
        }
        val gloss = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(0x44FFFFFF, 0x00FFFFFF)
        ).apply { cornerRadius = dp(5).toFloat() }
        return android.graphics.drawable.LayerDrawable(arrayOf(base, gloss))
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        val r = (Color.red(a) * (1 - t) + Color.red(b) * t).toInt()
        val g = (Color.green(a) * (1 - t) + Color.green(b) * t).toInt()
        val bl = (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
        return Color.rgb(r, g, bl)
    }

    private class CaretDrawable(private val color: Int) : android.graphics.drawable.Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
            val path = Path().apply {
                moveTo(0f, h); lineTo(w / 2f, 0f); lineTo(w, h); close()
            }
            canvas.drawPath(path, paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: android.graphics.ColorFilter?) { paint.colorFilter = filter }
        @Suppress("DEPRECATION")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
}

/** One vector glyph cell of the ruler icon bars (drawn, no font glyphs). */
class RulerGlyph(
    context: Context,
    private val kind: String,
    private val dp: (Int) -> Int,
    private val onPick: () -> Unit
) : View(context) {
    var selectedColor: Int = 0xFF5C8DE6.toInt()
    private var picked = false
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
    }

    init {
        contentDescription = kind
        isClickable = true
        setOnClickListener { onPick() }
    }

    fun setSelectedState(v: Boolean) { picked = v; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val ink = if (picked) selectedColor else Color.WHITE
        val d = resources.displayMetrics.density
        stroke.color = ink; fill.color = ink; text.color = ink
        stroke.strokeWidth = 1.5f * d
        val cx = width / 2f; val cy = height / 2f
        val u = d // 1dp
        when (kind) {
            "OFF" -> {
                val keep = stroke.alpha
                stroke.alpha = 120; stroke.strokeWidth = 1.2f * d
                val save = canvas.save(); canvas.rotate(-45f, cx + 5 * u, cy - 4 * u)
                canvas.drawRoundRect(RectF(cx - 2 * u, cy - 8 * u, cx + 12 * u, cy - 0 * u), 2 * u, 2 * u, stroke)
                canvas.restoreToCount(save)
                stroke.alpha = keep
                text.textSize = 15f * d
                canvas.drawText("OFF", cx, cy + 5f * u, text)
            }
            "Straight" -> {
                val save = canvas.save(); canvas.rotate(-45f, cx, cy)
                canvas.drawRoundRect(RectF(cx - 13 * u, cy - 4.5f * u, cx + 13 * u, cy + 4.5f * u), 2 * u, 2 * u, stroke)
                canvas.drawCircle(cx - 9 * u, cy, 1.4f * u, stroke)
                canvas.drawCircle(cx + 9 * u, cy, 1.4f * u, stroke)
                canvas.restoreToCount(save)
            }
            "Circular" -> {
                canvas.drawCircle(cx, cy, 10.5f * u, stroke)
                canvas.drawCircle(cx, cy, 1.5f * u, fill)
                canvas.drawCircle(cx + 8f * u, cy - 8f * u, 2f * u, stroke)
            }
            "Elliptical" -> {
                canvas.drawOval(RectF(cx - 8.5f * u, cy - 11 * u, cx + 8.5f * u, cy + 11 * u), stroke)
                canvas.drawCircle(cx + 9f * u, cy - 3f * u, 2f * u, stroke)
                canvas.drawCircle(cx - 2f * u, cy + 1f * u, 2f * u, stroke)
                canvas.drawCircle(cx + 2f * u, cy + 8f * u, 2f * u, stroke)
            }
            "Radial" -> {
                val n = 16
                for (i in 0 until n) {
                    val a = Math.PI * 2 * i / n
                    val c = Math.cos(a).toFloat(); val s = Math.sin(a).toFloat()
                    val inner = if (i % 2 == 0) 5.5f else 7f
                    canvas.drawLine(cx + c * inner * u, cy + s * inner * u, cx + c * 12.5f * u, cy + s * 12.5f * u, stroke)
                }
                canvas.drawCircle(cx, cy, 2.2f * u, stroke)
            }
            "Mirror" -> {
                val l = Path().apply { moveTo(cx - 12 * u, cy - 8 * u); lineTo(cx - 2 * u, cy); lineTo(cx - 12 * u, cy + 8 * u); close() }
                val r = Path().apply { moveTo(cx + 12 * u, cy - 8 * u); lineTo(cx + 2 * u, cy); lineTo(cx + 12 * u, cy + 8 * u); close() }
                canvas.drawPath(l, fill)
                canvas.drawPath(r, stroke)
                canvas.drawLine(cx, cy - 11 * u, cx, cy + 11 * u, stroke)
            }
            "Kaleidoscope" -> {
                canvas.drawLine(cx, cy - 12 * u, cx, cy + 12 * u, stroke)
                canvas.drawLine(cx - 12 * u, cy, cx + 12 * u, cy, stroke)
                fun tri(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, solid: Boolean) {
                    val p = Path().apply { moveTo(cx + x0 * u, cy + y0 * u); lineTo(cx + x1 * u, cy + y1 * u); lineTo(cx + x2 * u, cy + y2 * u); close() }
                    canvas.drawPath(p, if (solid) fill else stroke)
                }
                tri(-12f, -2f, -2f, -2f, -12f, -10f, true)
                tri(12f, -2f, 2f, -2f, 12f, -10f, false)
                tri(-12f, 2f, -2f, 2f, -12f, 10f, false)
                tri(12f, 2f, 2f, 2f, 12f, 10f, true)
            }
            "Rotation" -> {
                val rect = RectF(cx - 12 * u, cy - 12 * u, cx + 12 * u, cy + 12 * u)
                for (i in 0 until 8) {
                    if (i % 2 == 0) canvas.drawArc(rect, i * 45f, 45f, true, fill)
                }
                canvas.drawCircle(cx, cy, 12 * u, stroke)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    canvas.drawLine(cx, cy, cx + Math.cos(a).toFloat() * 12 * u, cy + Math.sin(a).toFloat() * 12 * u, stroke)
                }
            }
            "Array" -> {
                val p = Path().apply {
                    moveTo(cx - 5 * u, cy - 12 * u); lineTo(cx + 5 * u, cy - 12 * u)
                    lineTo(cx + 12 * u, cy + 12 * u); lineTo(cx - 12 * u, cy + 12 * u); close()
                }
                canvas.drawPath(p, fill)
                val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; color = Color.BLACK; strokeWidth = 1.6f * d
                }
                for (i in 1..2) { val y = cy - 12 * u + i * 8 * u; canvas.drawLine(cx - 14 * u, y, cx + 14 * u, y, cut) }
                canvas.drawLine(cx, cy - 12 * u, cx, cy + 12 * u, cut)
                canvas.drawLine(cx - 2.6f * u, cy - 12 * u, cx - 7.5f * u, cy + 12 * u, cut)
                canvas.drawLine(cx + 2.6f * u, cy - 12 * u, cx + 7.5f * u, cy + 12 * u, cut)
            }
            "Perspective" -> {
                // 3D box with grid faces
                val top = Path().apply { moveTo(cx - 12 * u, cy - 5 * u); lineTo(cx - 2 * u, cy - 11 * u); lineTo(cx + 12 * u, cy - 7 * u); lineTo(cx + 4 * u, cy - 1 * u); close() }
                val front = Path().apply { moveTo(cx - 12 * u, cy - 5 * u); lineTo(cx + 4 * u, cy - 1 * u); lineTo(cx + 4 * u, cy + 12 * u); lineTo(cx - 12 * u, cy + 7 * u); close() }
                val side = Path().apply { moveTo(cx + 4 * u, cy - 1 * u); lineTo(cx + 12 * u, cy - 7 * u); lineTo(cx + 12 * u, cy + 6 * u); lineTo(cx + 4 * u, cy + 12 * u); close() }
                canvas.drawPath(front, fill)
                canvas.drawPath(top, stroke)
                canvas.drawPath(side, stroke)
                val cut = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE; color = Color.BLACK; strokeWidth = 1.4f * d
                }
                canvas.drawLine(cx - 4 * u, cy - 3 * u, cx - 4 * u, cy + 9.5f * u, cut)
                canvas.drawLine(cx - 12 * u, cy + 1 * u, cx + 4 * u, cy + 5.5f * u, cut)
                canvas.drawLine(cx + 8 * u, cy - 4 * u, cx + 8 * u, cy + 9 * u, stroke)
            }
        }
    }
}


/** Round black "Initial Position" button: 1-point, 2-point or 3-point box icon. */
class PositionGlyph(context: Context, private val mode: Int, private val onPick: () -> Unit) : View(context) {
    private var picked = false
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }

    init { isClickable = true; contentDescription = "Initial position ${mode + 1}"; setOnClickListener { onPick() } }

    fun setSelectedState(v: Boolean) { picked = v; invalidate() }

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        val cx = width / 2f; val cy = height / 2f
        canvas.drawCircle(cx, cy, minOf(width, height) / 2f, bg)
        stroke.color = Color.WHITE
        stroke.strokeWidth = 1.5f * d
        val u = d
        when (mode) {
            0 -> { // one-point: square inside a square, joined at the corners
                canvas.drawRect(cx - 9 * u, cy - 9 * u, cx + 9 * u, cy + 9 * u, stroke)
                canvas.drawRect(cx - 4 * u, cy - 4 * u, cx + 4 * u, cy + 4 * u, stroke)
                canvas.drawLine(cx - 9 * u, cy - 9 * u, cx - 4 * u, cy - 4 * u, stroke)
                canvas.drawLine(cx + 9 * u, cy - 9 * u, cx + 4 * u, cy - 4 * u, stroke)
                canvas.drawLine(cx - 9 * u, cy + 9 * u, cx - 4 * u, cy + 4 * u, stroke)
                canvas.drawLine(cx + 9 * u, cy + 9 * u, cx + 4 * u, cy + 4 * u, stroke)
            }
            1 -> { // two-point: cube with a vertical front edge
                val p = Path().apply {
                    moveTo(cx - 10 * u, cy - 5 * u); lineTo(cx, cy - 10 * u); lineTo(cx + 10 * u, cy - 5 * u)
                    lineTo(cx + 10 * u, cy + 5 * u); lineTo(cx, cy + 10 * u); lineTo(cx - 10 * u, cy + 5 * u); close()
                }
                canvas.drawPath(p, stroke)
                canvas.drawLine(cx, cy, cx, cy + 10 * u, stroke)
                canvas.drawLine(cx, cy, cx - 10 * u, cy - 5 * u, stroke)
                canvas.drawLine(cx, cy, cx + 10 * u, cy - 5 * u, stroke)
            }
            3 -> { // array grid
                canvas.drawRect(cx - 10 * u, cy - 10 * u, cx + 10 * u, cy + 10 * u, stroke)
                for (k in 1..2) {
                    val o = -10 * u + k * 20 * u / 3f
                    canvas.drawLine(cx + o, cy - 10 * u, cx + o, cy + 10 * u, stroke)
                    canvas.drawLine(cx - 10 * u, cy + o, cx + 10 * u, cy + o, stroke)
                }
            }
            else -> { // three-point: cube seen from above
                val p = Path().apply {
                    moveTo(cx - 10 * u, cy - 3 * u); lineTo(cx, cy - 10 * u); lineTo(cx + 10 * u, cy - 3 * u)
                    lineTo(cx + 7 * u, cy + 8 * u); lineTo(cx, cy + 10 * u); lineTo(cx - 7 * u, cy + 8 * u); close()
                }
                canvas.drawPath(p, stroke)
                canvas.drawLine(cx, cy + 1 * u, cx, cy + 10 * u, stroke)
                canvas.drawLine(cx, cy + 1 * u, cx - 10 * u, cy - 3 * u, stroke)
                canvas.drawLine(cx, cy + 1 * u, cx + 10 * u, cy - 3 * u, stroke)
            }
        }
    }
}


/**
 * ibis settings slider, drawn in one piece to the screenshot's measurements (dp, relative to the settings box):
 * label 18sp at x=8, readout 15sp right-aligned to the track end, black 23dp round -/+ buttons centred 20dp from the
 * edges, 7dp track, 23dp white thumb whose centre travels the full track, block height 56.5.
 */
class RulerSlider(
    context: Context,
    private val title: String,
    initial: Float,
    private val minValue: Float,
    private val maxValue: Float,
    private val format: (Float) -> String,
    private val onValue: (Float) -> Unit
) : View(context) {
    private val d = resources.displayMetrics.density
    private var value = initial.coerceIn(minValue, maxValue)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var dragging = false

    private val w get() = width / d
    private val minusX get() = 20.5f
    private val plusX get() = w - 20f
    private val trackL get() = 44f
    private val trackR get() = w - 43f
    private val trackY = 40.5f

    private fun fraction() = ((value - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
    private fun setFromX(xDp: Float) {
        val f = ((xDp - trackL) / (trackR - trackL)).coerceIn(0f, 1f)
        commit((minValue + f * (maxValue - minValue)).let { Math.round(it).toFloat() })
    }
    private fun commit(v: Float) {
        val nv = v.coerceIn(minValue, maxValue)
        if (nv != value) { value = nv; invalidate(); onValue(nv) }
    }

    override fun onDraw(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.textSize = 18f * resources.displayMetrics.scaledDensity
        paint.textAlign = Paint.Align.LEFT
        var fm = paint.fontMetrics
        canvas.drawText(title, 8f * d, 12.5f * d - (fm.ascent + fm.descent) / 2f, paint)
        paint.color = 0xFFE1E1E1.toInt()
        paint.textSize = 15f * resources.displayMetrics.scaledDensity
        paint.textAlign = Paint.Align.RIGHT
        fm = paint.fontMetrics
        canvas.drawText(format(value), (trackR - 2.5f) * d, 17f * d - (fm.ascent + fm.descent) / 2f, paint)

        // track
        val h = 3.5f * d
        val ty = trackY * d
        paint.color = 0xFFC4C4C4.toInt()
        canvas.drawRoundRect(RectF(trackL * d, ty - h, trackR * d, ty + h), h, h, paint)
        val tx = (trackL + fraction() * (trackR - trackL)) * d
        paint.color = 0xFF3C6EB4.toInt()
        canvas.drawRoundRect(RectF(trackL * d, ty - h, tx, ty + h), h, h, paint)
        // thumb
        paint.color = 0x33000000
        canvas.drawCircle(tx, ty + 1f * d, 11.5f * d, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(tx, ty, 11.5f * d, paint)

        // step buttons
        for (side in 0..1) {
            val cx = (if (side == 0) minusX else plusX) * d
            paint.style = Paint.Style.FILL; paint.color = Color.BLACK
            canvas.drawCircle(cx, ty, 11.5f * d, paint)
            paint.style = Paint.Style.STROKE; paint.color = Color.WHITE; paint.strokeWidth = 2.4f * d
            paint.strokeCap = Paint.Cap.BUTT
            canvas.drawLine(cx - 5f * d, ty, cx + 5f * d, ty, paint)
            if (side == 1) canvas.drawLine(cx, ty - 5f * d, cx, ty + 5f * d, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x / d; val y = event.y / d
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (abs(y - trackY) > 20f) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                when {
                    abs(x - minusX) < 18f -> { commit(value - 1f); return true }
                    abs(x - plusX) < 18f -> { commit(value + 1f); return true }
                    x > trackL - 14f && x < trackR + 14f -> { dragging = true; setFromX(x); return true }
                }
                return false
            }
            MotionEvent.ACTION_MOVE -> if (dragging) { setFromX(x); return true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { dragging = false; return true }
        }
        return true
    }
}

/** Grid of Division X by Division Y cells; tap one to make it the Array's initial (source) cell. */
class ArrayCellPicker(
    context: Context,
    private val nu: Int,
    private val nv: Int,
    private var ox: Int,
    private var oy: Int,
    private val dp: (Int) -> Int,
    private val onPick: (Int, Int) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    init { ox = ox.coerceIn(0, nu - 1); oy = oy.coerceIn(0, nv - 1) }

    override fun onDraw(canvas: Canvas) {
        val cw = width.toFloat() / nu; val ch = height.toFloat() / nv
        for (j in 0 until nv) for (i in 0 until nu) {
            paint.style = Paint.Style.FILL
            paint.color = if (i == ox && j == oy) 0xFF5C8DE6.toInt() else 0x22FFFFFF
            canvas.drawRect(i * cw + 2, j * ch + 2, (i + 1) * cw - 2, (j + 1) * ch - 2, paint)
        }
        paint.style = Paint.Style.STROKE; paint.color = 0xFF999999.toInt(); paint.strokeWidth = 2f
        for (i in 0..nu) canvas.drawLine(i * cw, 0f, i * cw, height.toFloat(), paint)
        for (j in 0..nv) canvas.drawLine(0f, j * ch, width.toFloat(), j * ch, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_MOVE) {
            ox = (event.x / width * nu).toInt().coerceIn(0, nu - 1)
            oy = (event.y / height * nv).toInt().coerceIn(0, nv - 1)
            invalidate(); onPick(ox, oy)
        }
        return true
    }
}
