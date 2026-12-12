package com.memelab.editor

import android.content.Context
import android.graphics.Color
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
            setPadding(dp(10), dp(4), dp(6), dp(6))
        }
        // grabber
        sheet.addView(View(context).apply { background = rounded(Color.rgb(225, 225, 225), 3) },
            LinearLayout.LayoutParams(dp(110), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(3) })

        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; background = rounded(bodyColor, 12); clipToOutline = true }

        val tabs = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.BLACK) }
        Tab.values().forEach { t ->
            val v = TextView(context).apply {
                text = "${t.glyph}\n${t.label}"; gravity = Gravity.CENTER; textSize = 11f; maxLines = 2
                setPadding(dp(2), dp(4), dp(2), dp(3)); setTextColor(Color.WHITE)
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
        body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(6)) }
        left.addView(ScrollView(context).apply { addView(body) }, LinearLayout.LayoutParams(-1, 0, 1f))
        row.addView(left, LinearLayout.LayoutParams(0, -1, 1f))

        val right = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val ok = TextView(context).apply { text = "✓"; textSize = 30f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setOnClickListener { close(apply = true) } }
        val no = TextView(context).apply { text = "✕"; textSize = 28f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setOnClickListener { close(apply = false) } }
        right.addView(ok, LinearLayout.LayoutParams(dp(46), dp(46)))
        right.addView(View(context), LinearLayout.LayoutParams(1, 0, 1f))
        right.addView(no, LinearLayout.LayoutParams(dp(46), dp(46)))
        row.addView(right, LinearLayout.LayoutParams(dp(48), -1))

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
    private fun label(text: String, size: Float = 14f) = TextView(context).apply { this.text = text; setTextColor(Color.WHITE); textSize = size }

    private fun circleButton(text: String, size: Float = 20f, onClick: () -> Unit) = TextView(context).apply {
        this.text = text; gravity = Gravity.CENTER; textSize = size; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.BLACK) }
        setOnClickListener { onClick() }
    }

    /** Title + value on top; [−] slider [+] underneath, like ibis. Compact so more sliders fit in the docked panel. */
    private fun slider(title: String, lo: Float, hi: Float, initial: Float, stepUnit: Float, format: (Float) -> String, onRelease: () -> Unit = {}, onChange: (Float) -> Unit) {
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val value = TextView(context).apply { text = format(initial); setTextColor(Color.rgb(225, 225, 225)); textSize = 12f; gravity = Gravity.END }
        header.addView(label(title, 13f), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(value)
        body.addView(header, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(1) })

        val resolution = 10f // progress ticks per unit
        val bar = SeekBar(context).apply {
            Studio.styleSeekBarThin(this)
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
        line.addView(circleButton("−", 15f) { bar.progress = (bar.progress - step).coerceIn(0, bar.max); onRelease() }, LinearLayout.LayoutParams(dp(24), dp(24)))
        line.addView(bar, LinearLayout.LayoutParams(0, dp(24), 1f).apply { leftMargin = dp(5); rightMargin = dp(5) })
        line.addView(circleButton("+", 15f) { bar.progress = (bar.progress + step).coerceIn(0, bar.max); onRelease() }, LinearLayout.LayoutParams(dp(24), dp(24)))
        body.addView(line, LinearLayout.LayoutParams(-1, -2))
        setters.add { v -> bar.progress = ((v - lo) * resolution).toInt().coerceIn(0, bar.max) }
    }

    private fun preview() = canvas.previewPanelTransform(tx, ty, scalePct, angle, targetCanvas)

    // ---------- Translate Scale ----------
    private fun buildTranslate() {
        tx = 0f; ty = 0f; scalePct = 100f; angle = 0f
        val size = canvas.documentSize()
        val w = size[0].toFloat(); val h = size[1].toFloat()

        val repeatRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        repeatRow.addView(label("Repeat"), LinearLayout.LayoutParams(0, -2, 1f))
        repeatRow.addView(Switch(context).apply {
            isChecked = canvas.isActiveLayerRepeat()
            setOnCheckedChangeListener { _, on -> canvas.setActiveLayerRepeat(on) }
        })
        body.addView(repeatRow, LinearLayout.LayoutParams(-1, dp(30)))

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
            setTextColor(Color.BLACK); textSize = 14f; setPadding(dp(10), dp(5), dp(10), dp(5))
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
        body.addView(interpRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        // Target: Current Layer | Canvas
        body.addView(label("Target"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        val seg = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; background = rounded(Color.TRANSPARENT, 4, Color.WHITE) }
        val a = TextView(context); val b = TextView(context)
        fun styleSeg() {
            listOf(a to !targetCanvas, b to targetCanvas).forEach { (v, selected) ->
                v.setBackgroundColor(if (selected) Color.WHITE else Color.TRANSPARENT)
                v.setTextColor(if (selected) Color.BLACK else Color.WHITE)
            }
        }
        listOf(a to "Current Layer", b to "Canvas").forEach { (v, t) ->
            v.text = t; v.gravity = Gravity.CENTER; v.textSize = 14f; v.setPadding(0, dp(4), 0, dp(4))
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
