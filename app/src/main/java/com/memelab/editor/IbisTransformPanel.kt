package com.memelab.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.content.res.ColorStateList
import android.widget.ImageView
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.memelab.editor.ui.Studio
import java.util.Locale

/**
 * ibis Paint style Transform panel. The editor switches to a Transform mode (toolbars hidden, canvas fitted above this panel, which is docked below it).
 * Tabs: Translate Scale / Perspective Form / Mesh Form. Everything transforms the drawing inside the layer
 * (or all layers when Target = Canvas); the canvas size never changes. ✓ applies, ✕ cancels.
 * Switching tabs applies what was done on the previous tab, like ibis.
 */
class IbisTransformPanel(
    private val context: Context,
    private val canvas: MemeCanvasView,
    private val onClosed: () -> Unit,
    /** Reports (canUndo, canRedo) for the undo/redo buttons shown in Transform mode. */
    private val onHistoryState: (Boolean, Boolean) -> Unit = { _, _ -> },
    /** Angle (degrees) to show in the floating "0°" badge while the Angle slider is used; null hides it. */
    private val onAngleHud: (Float?) -> Unit = {}
) {
    private enum class Tab(val label: String, val glyph: String) {
        TRANSLATE("Translate Scale", "✥"), PERSPECTIVE("Perspective Form", "▦"), MESH("Mesh Form", "⌗")
    }

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()
    private val blue = Color.rgb(75, 140, 230)
    private val sheetColor = Color.rgb(98, 98, 98)
    private val bodyColor = Color.rgb(68, 68, 68)

    private var parent: FrameLayout? = null
    private var root: View? = null
    private var tab: Tab? = null
    private lateinit var body: LinearLayout
    private val tabViews = HashMap<Tab, TextView>()
    private val tabBars = HashMap<Tab, View>()

    // Translate Scale state
    private var tx = 0f
    private var ty = 0f
    private var scalePct = 100f
    private var angle = 0f
    private var targetCanvas = false
    private var filterBefore = true

    // Step history for the Translate Scale tab: snapshots of [tx, ty, scale, angle].
    private val history = ArrayList<FloatArray>()
    private var histIndex = 0
    private var applyingSnapshot = false
    private val setters = ArrayList<(Float) -> Unit>()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val hideHud = Runnable { onAngleHud(null) }

    private fun publishHistory() {
        if (tab == Tab.TRANSLATE) onHistoryState(histIndex > 0, histIndex < history.size - 1)
        else onHistoryState(true, false) // Perspective / Mesh: Undo resets the whole warp
    }

    private fun commitSnapshot() {
        if (applyingSnapshot || tab != Tab.TRANSLATE) return
        val snap = floatArrayOf(tx, ty, scalePct, angle)
        if (history.isNotEmpty() && history[histIndex].contentEquals(snap)) return
        while (history.size > histIndex + 1) history.removeAt(history.size - 1)
        history.add(snap); histIndex = history.size - 1
        publishHistory()
    }

    private fun applySnapshot(i: Int) {
        histIndex = i.coerceIn(0, history.size - 1)
        val snap = history[histIndex]
        applyingSnapshot = true
        snap.forEachIndexed { k, v -> setters.getOrNull(k)?.invoke(v) }
        applyingSnapshot = false
        publishHistory()
    }

    fun undo() {
        when (tab) {
            Tab.TRANSLATE -> if (histIndex > 0) applySnapshot(histIndex - 1)
            Tab.PERSPECTIVE, Tab.MESH -> { val t = tab; cancelCurrent(); tab = null; t?.let { selectTab(it) } }
            null -> Unit
        }
    }

    fun redo() { if (tab == Tab.TRANSLATE && histIndex < history.size - 1) applySnapshot(histIndex + 1) }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    fun show(frame: FrameLayout) {
        parent = frame
        filterBefore = TransformRenderOptions.filterBitmap

        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(sheetColor, 20)
            setPadding(dp(10), dp(6), dp(6), dp(8))
        }
        // grabber
        sheet.addView(View(context).apply { background = rounded(Color.rgb(225, 225, 225), 3) },
            LinearLayout.LayoutParams(dp(110), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(5) })

        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; background = rounded(bodyColor, 12); clipToOutline = true }

        val tabs = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.BLACK) }
        Tab.values().forEach { t ->
            val v = TextView(context).apply {
                val sp = android.text.SpannableString("${t.glyph}\n${t.label}")
                sp.setSpan(android.text.style.AbsoluteSizeSpan(26, true), 0, t.glyph.length, 0)
                sp.setSpan(android.text.style.AbsoluteSizeSpan(12, true), t.glyph.length + 1, sp.length, 0)
                text = sp; gravity = Gravity.CENTER; maxLines = 2
                setPadding(dp(2), dp(8), dp(2), dp(6)); setTextColor(Color.WHITE)
            }
            val bar = View(context).apply { setBackgroundColor(Color.TRANSPARENT) }
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(v, LinearLayout.LayoutParams(-1, -2))
                addView(bar, LinearLayout.LayoutParams(-1, dp(3)))
                setOnClickListener { selectTab(t) }
            }
            v.setOnClickListener { selectTab(t) }
            tabViews[t] = v; tabBars[t] = bar
            tabs.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        left.addView(tabs, LinearLayout.LayoutParams(-1, -2))
        body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(6), dp(16), dp(10)) }
        left.addView(ScrollView(context).apply { addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        row.addView(left, LinearLayout.LayoutParams(0, -1, 1f))

        val right = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        fun iconButton(kind: Int, onClick: () -> Unit) = ImageView(context).apply {
            setImageDrawable(GlyphDrawable(kind)); setPadding(dp(8), dp(8), dp(8), dp(8)); setOnClickListener { onClick() }
        }
        right.addView(iconButton(GlyphDrawable.CHECK) { close(apply = true) }, LinearLayout.LayoutParams(dp(52), dp(52)))
        right.addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))
        right.addView(iconButton(GlyphDrawable.CLOSE) { close(apply = false) }, LinearLayout.LayoutParams(dp(52), dp(52)))
        row.addView(right, LinearLayout.LayoutParams(dp(52), -1))

        sheet.addView(row, LinearLayout.LayoutParams(-1, 0, 1f))
        root = sheet
        // The host gives this frame its own slot below the canvas (toolbars are hidden), so just fill it.
        frame.addView(sheet, FrameLayout.LayoutParams(-1, -1).apply {
            leftMargin = dp(6); rightMargin = dp(6); topMargin = dp(2); bottomMargin = dp(6)
        })
        sheet.bringToFront()
        selectTab(Tab.TRANSLATE)
    }

    fun dismissSilently() { close(apply = false, notify = false) }

    /** Back button / ✕: discard the transform and leave Transform mode. */
    fun cancel() { close(apply = false) }

    private fun commitCurrent() {
        when (tab) {
            Tab.TRANSLATE -> canvas.confirmPanelTransform()
            Tab.PERSPECTIVE -> canvas.confirmPerspectiveTransform()
            Tab.MESH -> canvas.confirmMeshTransform()
            null -> Unit
        }
        tab = null
    }

    private fun cancelCurrent() {
        when (tab) {
            Tab.TRANSLATE -> canvas.cancelPanelTransform()
            Tab.PERSPECTIVE -> canvas.cancelPerspectiveTransform()
            Tab.MESH -> canvas.cancelMeshTransform()
            null -> Unit
        }
        tab = null
    }

    private fun close(apply: Boolean, notify: Boolean = true) {
        handler.removeCallbacks(hideHud); onAngleHud(null); onHistoryState(false, false)
        if (apply) commitCurrent() else {
            cancelCurrent()
            if (TransformRenderOptions.filterBitmap != filterBefore) canvas.setTransformInterpolation(filterBefore)
        }
        root?.let { parent?.removeView(it) }
        root = null
        if (notify) onClosed()
    }

    private fun selectTab(t: Tab) {
        if (tab == t) return
        commitCurrent()
        val started = when (t) {
            Tab.TRANSLATE -> canvas.beginPanelTransform()
            Tab.PERSPECTIVE -> canvas.beginPerspectiveTransform()
            Tab.MESH -> canvas.beginMeshTransform()
        }
        if (!started) {
            Toast.makeText(context, "Select an unlocked layer first", Toast.LENGTH_SHORT).show()
            close(apply = false); return
        }
        tab = t
        tabViews.forEach { (k, v) -> v.setTextColor(if (k == t) blue else Color.WHITE); v.setTypeface(null, if (k == t) Typeface.BOLD else Typeface.NORMAL) }
        tabBars.forEach { (k, b) -> b.setBackgroundColor(if (k == t) blue else Color.TRANSPARENT) }
        body.removeAllViews()
        history.clear(); setters.clear(); histIndex = 0
        when (t) {
            Tab.TRANSLATE -> buildTranslate()
            Tab.PERSPECTIVE -> buildPerspective()
            Tab.MESH -> buildMesh()
        }
        if (t == Tab.TRANSLATE) history.add(floatArrayOf(tx, ty, scalePct, angle))
        publishHistory()
    }

    // ---------- widgets ----------
    private fun label(text: String, size: Float = 18f) = TextView(context).apply { this.text = text; setTextColor(Color.WHITE); textSize = size }

    private fun circleButton(text: String, size: Float = 24f, onClick: () -> Unit) = TextView(context).apply {
        this.text = text; gravity = Gravity.CENTER; textSize = size; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
        includeFontPadding = false
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.BLACK) }
        setOnClickListener { onClick() }
    }

    /** Classic ibis look: big title + value, then a black round [−] button, thick blue slider, black round [+] button. */
    private fun slider(title: String, lo: Float, hi: Float, initial: Float, stepUnit: Float, format: (Float) -> String, onRelease: () -> Unit = {}, onChange: (Float) -> Unit) {
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val value = TextView(context).apply { text = format(initial); setTextColor(Color.rgb(225, 225, 225)); textSize = 16f; gravity = Gravity.END }
        header.addView(label(title), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(value)
        body.addView(header, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        val resolution = 10f // progress ticks per unit
        val bar = SeekBar(context).apply {
            Studio.styleSeekBar(this)
            this.max = ((hi - lo) * resolution).toInt().coerceAtLeast(1)
            progress = ((initial - lo) * resolution).toInt().coerceIn(0, this.max)
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val v = lo + progress / resolution
                value.text = format(v); onChange(v)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) { onRelease() }
        })
        val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val step = (stepUnit * resolution).toInt().coerceAtLeast(1)
        line.addView(circleButton("−", 26f) { bar.progress = (bar.progress - step).coerceIn(0, bar.max); onRelease() }, LinearLayout.LayoutParams(dp(42), dp(42)))
        line.addView(bar, LinearLayout.LayoutParams(0, dp(42), 1f).apply { leftMargin = dp(4); rightMargin = dp(4) })
        line.addView(circleButton("+", 26f) { bar.progress = (bar.progress + step).coerceIn(0, bar.max); onRelease() }, LinearLayout.LayoutParams(dp(42), dp(42)))
        body.addView(line, LinearLayout.LayoutParams(-1, -2))
        setters.add { v -> bar.progress = ((v - lo) * resolution).toInt().coerceIn(0, bar.max) }
    }

    /** Operation ↻ button: put Translation / Scale / Angle back to 0 / 100% / 0°. */
    private fun resetTranslateValues() {
        if (tab != Tab.TRANSLATE) return
        tx = 0f; ty = 0f; scalePct = 100f; angle = 0f
        applyingSnapshot = true
        floatArrayOf(0f, 0f, 100f, 0f).forEachIndexed { k, v -> setters.getOrNull(k)?.invoke(v) }
        applyingSnapshot = false
        preview(); commitSnapshot()
    }

    private fun preview() = canvas.previewPanelTransform(tx, ty, scalePct, angle, targetCanvas)

    // ---------- Translate Scale ----------
    private fun buildTranslate() {
        tx = 0f; ty = 0f; scalePct = 100f; angle = 0f
        val size = canvas.documentSize()
        val w = size[0].toFloat(); val h = size[1].toFloat()

        // Operation row: view fit (magnifier) and reset-transform (rotate arrow), like ibis.
        val opRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        opRow.addView(label("Operation", 20f), LinearLayout.LayoutParams(0, -2, 1f))
        fun opButton(kind: Int, onClick: () -> Unit) = ImageView(context).apply {
            setImageDrawable(GlyphDrawable(kind)); setPadding(dp(9), dp(9), dp(9), dp(9))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.BLACK); setStroke(dp(1), Color.rgb(90, 90, 90)) }
            setOnClickListener { onClick() }
        }
        opRow.addView(opButton(GlyphDrawable.SEARCH) { canvas.resetViewport() }, LinearLayout.LayoutParams(dp(46), dp(46)))
        opRow.addView(opButton(GlyphDrawable.ROTATE) { resetTranslateValues() }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { leftMargin = dp(6) })
        body.addView(opRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

        val repeatRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        repeatRow.addView(label("Repeat", 20f), LinearLayout.LayoutParams(0, -2, 1f))
        repeatRow.addView(Switch(context).apply {
            isChecked = canvas.isActiveLayerRepeat()
            scaleX = 1.3f; scaleY = 1.3f
            thumbTintList = ColorStateList.valueOf(Color.WHITE)
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(blue, Color.rgb(160, 160, 160)))
            setOnCheckedChangeListener { _, on -> canvas.setActiveLayerRepeat(on) }
        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
        body.addView(repeatRow, LinearLayout.LayoutParams(-1, dp(48)))

        val commit = { commitSnapshot() }
        slider("Translation X", -w, w, 0f, 1f, { String.format(Locale.US, "%dpx", it.toInt()) }, commit) { tx = it; preview() }
        slider("Translation Y", -h, h, 0f, 1f, { String.format(Locale.US, "%dpx", it.toInt()) }, commit) { ty = it; preview() }
        slider("Scale", 10f, 400f, 100f, 1f, { String.format(Locale.US, "%d%%", it.toInt()) }, commit) { scalePct = it; preview() }
        slider("Angle", -180f, 180f, 0f, 1f, { String.format(Locale.US, "%.1f°", it) }, {
            commitSnapshot(); handler.removeCallbacks(hideHud); handler.postDelayed(hideHud, 700)
        }) { angle = it; preview(); handler.removeCallbacks(hideHud); onAngleHud(it) }

        // Interpolation dropdown
        val interpRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        interpRow.addView(label("Interpolation"), LinearLayout.LayoutParams(0, -2, 1f))
        val dropdown = TextView(context).apply {
            text = if (TransformRenderOptions.filterBitmap) "Bilinear (smooth)  ⌃" else "Nearest Neighbor  ⌃"
            setTextColor(Color.BLACK); textSize = 18f; setPadding(dp(14), dp(7), dp(14), dp(7))
            background = rounded(Color.WHITE, 4)
        }
        dropdown.setOnClickListener {
            PopupMenu(context, dropdown).apply {
                menu.add("Nearest Neighbor"); menu.add("Bilinear (smooth)")
                setOnMenuItemClickListener { item ->
                    val smooth = item.title.toString().startsWith("Bilinear")
                    canvas.setTransformInterpolation(smooth)
                    dropdown.text = "${item.title}  ⌃"
                    true
                }
            }.show()
        }
        interpRow.addView(dropdown)
        body.addView(interpRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })

        // Target: Current Layer | Canvas
        body.addView(label("Target"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        val seg = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; background = rounded(Color.TRANSPARENT, 4, Color.WHITE); clipToOutline = true }
        val a = TextView(context); val b = TextView(context)
        fun styleSeg() {
            listOf(a to !targetCanvas, b to targetCanvas).forEach { (v, selected) ->
                v.setBackgroundColor(if (selected) Color.WHITE else Color.TRANSPARENT)
                v.setTextColor(if (selected) Color.BLACK else Color.WHITE)
            }
        }
        listOf(a to "Current Layer", b to "Canvas").forEach { (v, t) ->
            v.text = t; v.gravity = Gravity.CENTER; v.textSize = 18f; v.setPadding(0, dp(9), 0, dp(9))
            seg.addView(v, LinearLayout.LayoutParams(0, -2, 1f))
        }
        a.setOnClickListener { targetCanvas = false; styleSeg(); preview() }
        b.setOnClickListener { targetCanvas = true; styleSeg(); preview() }
        styleSeg()
        body.addView(seg, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
    }

    // ---------- Perspective Form ----------
    private fun buildPerspective() {
        body.addView(label("Drag a blue corner dot on the canvas to slant, tilt or squeeze the drawing in perspective.", 14f),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        body.addView(label("Switch tabs or tap ✓ to apply. ✕ cancels.", 13f).apply { setTextColor(Color.rgb(200, 200, 200)) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    // ---------- Mesh Form ----------
    private fun buildMesh() {
        body.addView(label("Drag the blue grid dots on the canvas to bend and warp the drawing.", 14f),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        slider("Grid divisions", 2f, 10f, 4f, 1f, { String.format(Locale.US, "%d × %d", it.toInt(), it.toInt()) }) { canvas.setMeshDivisions(it.toInt()) }
        body.addView(label("Changing divisions resets the grid.", 13f).apply { setTextColor(Color.rgb(200, 200, 200)) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }
}

/** Crisp vector icons drawn at any size: ✓, ✕, magnifier, rotate arrow. */
private class GlyphDrawable(private val kind: Int) : Drawable() {
    companion object { const val CHECK = 0; const val CLOSE = 1; const val SEARCH = 2; const val ROTATE = 3 }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    override fun draw(c: Canvas) {
        val b = bounds; val s = minOf(b.width(), b.height()).toFloat()
        if (s <= 0f) return
        val ox = b.left + (b.width() - s) / 2f; val oy = b.top + (b.height() - s) / 2f
        fun x(v: Float) = ox + v * s
        fun y(v: Float) = oy + v * s
        p.style = Paint.Style.STROKE; p.color = Color.WHITE
        when (kind) {
            CHECK -> { p.strokeWidth = s * .07f
                val path = Path().apply { moveTo(x(.14f), y(.54f)); lineTo(x(.40f), y(.78f)); lineTo(x(.86f), y(.24f)) }
                c.drawPath(path, p) }
            CLOSE -> { p.strokeWidth = s * .09f
                c.drawLine(x(.2f), y(.2f), x(.8f), y(.8f), p); c.drawLine(x(.8f), y(.2f), x(.2f), y(.8f), p) }
            SEARCH -> { p.color = Color.rgb(60, 140, 255); p.strokeWidth = s * .09f
                c.drawCircle(x(.42f), y(.42f), s * .24f, p)
                c.drawLine(x(.60f), y(.60f), x(.84f), y(.84f), p) }
            ROTATE -> { p.strokeWidth = s * .08f
                c.drawArc(RectF(x(.2f), y(.2f), x(.8f), y(.8f)), 30f, 285f, false, p)
                // arrow head at the arc's end (315°), pointing clockwise
                val a = Math.toRadians(315.0); val r = .3f
                val ex = .5f + r * Math.cos(a).toFloat(); val ey = .5f + r * Math.sin(a).toFloat()
                val tx = -Math.sin(a).toFloat(); val ty = Math.cos(a).toFloat()
                val nx = Math.cos(a).toFloat(); val ny = Math.sin(a).toFloat()
                p.style = Paint.Style.FILL
                val head = Path().apply {
                    moveTo(x(ex + tx * .14f), y(ey + ty * .14f))
                    lineTo(x(ex + nx * .1f), y(ey + ny * .1f)); lineTo(x(ex - nx * .1f), y(ey - ny * .1f)); close()
                }
                c.drawPath(head, p) }
        }
    }
    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
