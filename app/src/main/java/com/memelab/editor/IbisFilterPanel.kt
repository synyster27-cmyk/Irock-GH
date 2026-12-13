package com.memelab.editor

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Color
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.content.res.ColorStateList
import android.graphics.drawable.RippleDrawable
import com.memelab.editor.ui.Studio
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * ibis Paint X-style Filter mode.
 *
 *  - Bottom dock: a horizontal strip of filter thumbnails and a category tab row (All / History / Blur / ...).
 *  - A floating settings panel over the canvas shows the chosen filter's sliders (each with - / + buttons),
 *    plus  ✓ apply,  ↻ reset  and  ⌄ collapse.
 *  - The result is previewed live on the canvas layer; Cancel (Back) restores the layer, ✓ commits it as one undo step.
 *
 * All pixel work runs on a background thread so the UI never freezes.
 */
class IbisFilterPanel(
    private val context: Context,
    private val canvas: MemeCanvasView,
    private val prefs: SharedPreferences,
    private val onClosed: () -> Unit
) {
    private data class SliderDef(val title: String, val min: Int, val max: Int, val default: Int, val unit: String)
    private data class FilterDef(val id: String, val name: String, val category: String, val type: BlurFilterType?, val sliders: List<SliderDef>, val style: String? = null)

    private val filters = listOf(
        FilterDef("gaussian", "Gaussian Blur", "Blur", BlurFilterType.GAUSSIAN, listOf(SliderDef("Strength", 1, 100, 40, "px"))),
        FilterDef("zooming", "Zooming Blur", "Blur", BlurFilterType.ZOOMING, listOf(SliderDef("Strength", 1, 100, 40, "%"))),
        FilterDef("moving", "Moving Blur", "Blur", BlurFilterType.MOVING, listOf(SliderDef("Strength", 1, 100, 40, "px"), SliderDef("Direction", 0, 360, 0, "°"))),
        FilterDef("spin", "Spin Blur", "Blur", BlurFilterType.SPIN, listOf(SliderDef("Strength", 1, 100, 40, "%"))),
        FilterDef("lens", "Lens Blur", "Blur", BlurFilterType.LENS, listOf(SliderDef("Strength", 1, 100, 40, "%"), SliderDef("Focus", 1, 100, 50, "%"))),
        FilterDef("mosaic", "Mosaic", "Effect", BlurFilterType.MOSAIC, listOf(SliderDef("Strength", 1, 100, 45, "%"), SliderDef("Size", 1, 100, 50, "%"))),
        FilterDef("frosted", "Frosted Glass", "Effect", BlurFilterType.FROSTED_GLASS, listOf(SliderDef("Strength", 1, 100, 45, "%"), SliderDef("Detail", 1, 100, 50, "%"))),
        FilterDef("unsharp", "Unsharp Mask", "Sharpen", BlurFilterType.UNSHARP_MASK, listOf(SliderDef("Strength", 1, 100, 45, "%"), SliderDef("Radius", 1, 100, 50, "%"))),
        // ---- Stylize ----
        FilterDef("emboss", "Emboss", "Stylize", null, listOf(SliderDef("Strength", 1, 100, 40, "%"), SliderDef("Direction", 0, 360, 135, "°")), "emboss"),
        FilterDef("outline", "Edge Outline", "Stylize", null, listOf(SliderDef("Strength", 1, 100, 50, "%"), SliderDef("Cutoff", 0, 100, 10, "%")), "outline"),
        FilterDef("vignette", "Vignette", "Stylize", null, listOf(SliderDef("Strength", 1, 100, 60, "%"), SliderDef("Size", 1, 100, 40, "%")), "vignette"),
        FilterDef("noise", "Film Grain", "Stylize", null, listOf(SliderDef("Strength", 1, 100, 30, "%"), SliderDef("Color", 0, 100, 0, "%")), "noise"),
        FilterDef("chromatic", "Chromatic Shift", "Stylize", null, listOf(SliderDef("Strength", 1, 100, 25, "%"), SliderDef("Direction", 0, 360, 0, "°")), "chromatic"),
        FilterDef("glow", "Glow", "Stylize", null, listOf(SliderDef("Strength", 1, 100, 40, "%"), SliderDef("Radius", 1, 100, 40, "%")), "glow"),
        FilterDef("glitch", "Motion Glitch", "Stylize", null, listOf(SliderDef("Strength", 1, 100, 35, "%"), SliderDef("Slices", 1, 100, 35, "%")), "glitch"),
        FilterDef("sketch", "Pencil Sketch", "Stylize", null, listOf(SliderDef("Strength", 1, 100, 40, "%"), SliderDef("Line", 1, 100, 30, "%")), "sketch"),
        // ---- Color ----
        FilterDef("sepia", "Sepia", "Color", null, listOf(SliderDef("Strength", 1, 100, 100, "%")), "sepia"),
        FilterDef("threshold", "Threshold", "Color", null, listOf(SliderDef("Level", 1, 100, 50, "%")), "threshold"),
        FilterDef("posterize", "Posterize", "Color", null, listOf(SliderDef("Amount", 1, 100, 30, "%")), "posterize")
    )
    private val tabs = listOf("All", "History", "Blur", "Effect", "Sharpen", "Stylize", "Color")

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()
    private fun dpf(v: Float) = v * density
    private val blue = Color.rgb(75, 140, 230)
    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val generation = AtomicInteger(0)

    private var dock: FrameLayout? = null
    private var overlayHost: FrameLayout? = null
    private var dockView: View? = null
    private var overlay: View? = null
    private lateinit var strip: LinearLayout
    private lateinit var tabRow: LinearLayout
    private lateinit var slidersBox: LinearLayout
    private lateinit var collapseButton: FilterActionButton
    private lateinit var busy: ProgressBar
    private var controlsCollapsed = false
    /** ibis ✕: leaves Filter mode. Shown while no settings panel is open; hidden when the panel appears. */
    private var exitButton: TextView? = null

    private var source: Bitmap? = null
    private var original: IntArray? = null
    private var current: FilterDef? = null
    /** Id of the selected filter. Kept separate from [current] because inside GradientDrawable.apply { } the name `current` resolves to Drawable.getCurrent(). */
    private var selectedFilterId: String? = null
    private var values = IntArray(2)
    private var selectedTab = 0
    private var closed = false
    private var applying = false
    private var previewDirty = false
    private var lastResult: Bitmap? = null
    private var lastKey: String? = null
    private var debounce: Runnable? = null
    private val thumbs = HashMap<String, Bitmap>()
    private val thumbViews = HashMap<String, FrameLayout>()

    val isOpen: Boolean get() = !closed && dockView != null

    fun show(dockFrame: FrameLayout, overlayFrame: FrameLayout) {
        dock = dockFrame; overlayHost = overlayFrame
        source = canvas.activeLayerFilterSource()
        original = canvas.filterPreviewSnapshot()
        if (source == null || original == null) { teardown(); return }

        // ---- dock: thumbnail strip + category tabs -------------------------------------------------------
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(92, 92, 92)) }
        strip = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(4), dp(6), dp(4), dp(6)) }
        column.addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false; addView(strip)
            // ibis: scrolling the thumbnails hides the settings panel (tap the filter again to bring it back).
            setOnScrollChangeListener { _, x, _, oldX, _ ->
                if (x != oldX && settingsPanelShowing()) hideSettingsPanel()
            }
        },
            LinearLayout.LayoutParams(-1, 0, 1f))
        tabRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        column.addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; setBackgroundColor(Color.BLACK); addView(tabRow) },
            LinearLayout.LayoutParams(-1, dp(46)))
        dockFrame.addView(column, FrameLayout.LayoutParams(-1, -1))
        dockView = column
        buildTabs()
        rebuildStrip()

        // ---- floating settings panel over the canvas (hidden until a filter is chosen) ---------------------
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(Color.argb(205, 96, 96, 96), 22f)
            setPadding(dp(6), dp(5), dp(2), dp(5))
            isClickable = true
            visibility = View.GONE
        }
        slidersBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.argb(235, 62, 62, 62), 14f)
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        outer.addView(slidersBox, LinearLayout.LayoutParams(0, -2, 1f).apply { gravity = Gravity.CENTER_VERTICAL })
        val icons = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        icons.addView(FilterActionButton(context, FilterActionButton.Symbol.APPLY) { commit() }, LinearLayout.LayoutParams(dp(52), dp(46)))
        icons.addView(FilterActionButton(context, FilterActionButton.Symbol.RESET) { resetValues() }, LinearLayout.LayoutParams(dp(52), dp(46)))
        collapseButton = FilterActionButton(context, FilterActionButton.Symbol.COLLAPSE) { toggleCollapsed() }
        icons.addView(collapseButton, LinearLayout.LayoutParams(dp(52), dp(46)))
        outer.addView(icons, LinearLayout.LayoutParams(dp(52), -2).apply { gravity = Gravity.CENTER_VERTICAL })
        busy = ProgressBar(context).apply { isIndeterminate = true; visibility = View.GONE }
        // MemeCanvasView has a positive elevation (3dp), which draws it ABOVE non-elevated siblings and hid this panel.
        // Lift the panel above it (no shadow, so the translucent sheet looks the same).
        outer.elevation = dp(16).toFloat(); outer.outlineProvider = null
        busy.elevation = dp(16).toFloat()
        overlayFrame.addView(outer, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            leftMargin = dp(24); rightMargin = 0; bottomMargin = dp(10)
        })
        overlayFrame.addView(busy, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP or Gravity.END).apply { topMargin = dp(10); rightMargin = dp(10) })
        overlay = outer

        // ✕ above the thumbnail strip, bottom-right (like ibis). Cancels the filter and returns to the editor.
        exitButton = TextView(context).apply {
            text = "✕"; textSize = 24f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.rgb(102, 102, 102))
                cornerRadii = floatArrayOf(dpf(22f), dpf(22f), 0f, 0f, 0f, 0f, 0f, 0f)
            }
            elevation = dp(16).toFloat(); outlineProvider = null
            setOnClickListener { cancel() }
        }
        overlayFrame.addView(exitButton, FrameLayout.LayoutParams(dp(64), dp(44), Gravity.BOTTOM or Gravity.END))
    }

    private fun settingsPanelShowing() = overlay?.visibility == View.VISIBLE

    private fun updateExitButton() { exitButton?.visibility = if (overlay?.visibility == View.VISIBLE) View.GONE else View.VISIBLE }

    private fun hideSettingsPanel() { overlay?.visibility = View.GONE; updateExitButton() }

    private fun showSettingsPanel() {
        controlsCollapsed = false
        overlay?.visibility = View.VISIBLE
        buildSliders()
        slidersBox.visibility = View.VISIBLE
        collapseButton.setSymbol(FilterActionButton.Symbol.COLLAPSE)
        updateExitButton()
    }

    // ---------------------------------------------------------------------------------------------------------
    // Strip + tabs
    // ---------------------------------------------------------------------------------------------------------
    private fun historyIds(): List<String> = (prefs.getString("filter_history", "") ?: "").split(',').filter { id -> filters.any { it.id == id } }

    private fun visibleFilters(): List<FilterDef> = when (tabs[selectedTab]) {
        "All" -> filters
        "History" -> historyIds().mapNotNull { id -> filters.firstOrNull { it.id == id } }
        else -> filters.filter { it.category == tabs[selectedTab] }
    }

    private fun buildTabs() {
        tabRow.removeAllViews()
        tabs.forEachIndexed { i, name ->
            val label = if (name == "All") "All (${filters.size})" else name
            tabRow.addView(TextView(context).apply {
                text = label; textSize = 16f; gravity = Gravity.CENTER
                setTextColor(if (i == selectedTab) Color.rgb(106, 166, 240) else Color.WHITE)
                setPadding(dp(16), 0, dp(16), 0)
                setOnClickListener { selectedTab = i; buildTabs(); rebuildStrip() }
            }, LinearLayout.LayoutParams(-2, -1))
        }
    }

    private fun rebuildStrip() {
        strip.removeAllViews(); thumbViews.clear()
        visibleFilters().forEach { def ->
            val item = FrameLayout(context)
            val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Color.WHITE); thumbs[def.id]?.let { setImageBitmap(it) } }
            item.addView(image, FrameLayout.LayoutParams(-1, -1))
            item.addView(TextView(context).apply {
                text = def.name; textSize = 11f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setBackgroundColor(Color.argb(190, 80, 80, 80))
                setPadding(dp(2), dp(2), dp(2), dp(2))
            }, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            item.setOnClickListener {
                if (current === def && overlay?.visibility != View.VISIBLE) showSettingsPanel() else select(def)
            }
            thumbViews[def.id] = item
            strip.addView(item, LinearLayout.LayoutParams(dp(74), -1).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        refreshThumbBorders()
        generateThumbnails()
    }

    private fun refreshThumbBorders() {
        thumbViews.forEach { (filterId, v) ->
            val isSelected = filterId == selectedFilterId
            v.foreground = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(if (isSelected) 3 else 1), if (isSelected) Color.rgb(106, 166, 240) else Color.rgb(30, 30, 30))
                cornerRadius = dpf(3f)
            }
        }
    }

    /** Small previews of each filter applied to the current layer (default settings), built off the UI thread. */
    private fun generateThumbnails() {
        val src = source ?: return
        val missing = visibleFilters().filter { thumbs[it.id] == null }
        if (missing.isEmpty()) return
        worker.execute {
            if (closed) return@execute
            val small = try { smallBase(src) } catch (t: Throwable) { AvaDiagnostics.record("IbisFilter", "Could not prepare filter preview", t); null } ?: return@execute
            missing.forEach { def ->
                if (closed) return@forEach
                val out = try { run(small, def, defaults(def)) } catch (t: Throwable) { AvaDiagnostics.record("IbisFilter", "Filter thumbnail render failed", t); null } ?: return@forEach
                ui.post {
                    if (closed) { out.recycle(); return@post }
                    thumbs[def.id] = out
                    (thumbViews[def.id]?.getChildAt(0) as? ImageView)?.setImageBitmap(out)
                }
            }
        }
    }

    private fun smallBase(src: Bitmap): Bitmap {
        val scale = minOf(112f / src.width, 112f / src.height, 1f)
        val w = (src.width * scale).toInt().coerceAtLeast(1); val h = (src.height * scale).toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.WHITE)
        c.drawBitmap(Bitmap.createScaledBitmap(src, w, h, true), 0f, 0f, null)
        return out
    }

    // ---------------------------------------------------------------------------------------------------------
    // Settings panel
    // ---------------------------------------------------------------------------------------------------------
    private fun defaults(def: FilterDef) = IntArray(2).also { v -> def.sliders.forEachIndexed { i, s -> v[i] = s.default } }

    private fun select(def: FilterDef) {
        current = def
        selectedFilterId = def.id
        values = defaults(def)
        lastResult?.recycle(); lastResult = null; lastKey = null
        refreshThumbBorders()
        buildSliders()
        showSettingsPanel()
        requestPreview()
    }

    private fun resetValues() {
        val def = current ?: return
        values = defaults(def)
        buildSliders()
        requestPreview()
    }

    private fun toggleCollapsed() {
        controlsCollapsed = !controlsCollapsed
        if (controlsCollapsed) {
            // Keep a visible explanation in the panel instead of hiding the entire
            // settings area and making the floating panel look empty.
            slidersBox.removeAllViews()
            slidersBox.addView(TextView(context).apply {
                text = "Filter controls hidden — tap ⌃ to expand"
                textSize = 14f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }, LinearLayout.LayoutParams(-1, dp(44)))
            collapseButton.setSymbol(FilterActionButton.Symbol.EXPAND)
        } else {
            // Rebuild from the current values so collapsing never resets slider settings.
            buildSliders()
            collapseButton.setSymbol(FilterActionButton.Symbol.COLLAPSE)
        }
        slidersBox.visibility = View.VISIBLE
    }

    private fun buildSliders() {
        slidersBox.removeAllViews()
        val def = current ?: return
        def.sliders.forEachIndexed { index, s -> slidersBox.addView(sliderRow(s, index)) }
    }

    private fun format(s: SliderDef, v: Int) = if (s.unit == "°") String.format(Locale.US, "%.1f°", v.toFloat()) else "$v${s.unit}"

    private fun sliderRow(s: SliderDef, index: Int): View {
        return IbisSliderControl(
            context = context, title = s.title,
            initial = values[index].toFloat(),
            minValue = s.min.toFloat(), maxValue = s.max.toFloat(), step = 1f,
            formatValue = { format(s, it.toInt()) },
            onChange = { raw, fromUser ->
                val value = raw.toInt().coerceIn(s.min, s.max)
                values[index] = value
                requestPreview(draft = fromUser)
            },
            onRelease = { requestPreview(draft = false) },
            compact = true
        )
    }

    private fun roundButton(glyph: String, onClick: () -> Unit) = TextView(context).apply {
        text = glyph; textSize = 26f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setTypeface(null, android.graphics.Typeface.BOLD)
        includeFontPadding = false
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.BLACK) }
        setOnClickListener { onClick() }
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = dpf(radius) }

    // ---------------------------------------------------------------------------------------------------------
    // Processing
    // ---------------------------------------------------------------------------------------------------------
    private fun run(src: Bitmap, def: FilterDef, v: IntArray, scale: Float = 1f, cancelled: () -> Boolean = { false }): Bitmap =
        if (def.style != null) StylizeFilters.apply(src, def.style, v[0], v[1], scale, cancelled)
        else if (def.type == BlurFilterType.MOVING) BitmapBlurFilters.apply(src, def.type ?: BlurFilterType.MOVING, v[0], 50, v[1], scale, cancelled)
        else BitmapBlurFilters.apply(src, def.type ?: BlurFilterType.GAUSSIAN, v[0], if (def.sliders.size > 1) v[1] else 50, 0, scale, cancelled)

    /** Reduced-size copy of the layer used for fast "draft" previews while a slider is being dragged. */
    private val draftLimit = 420
    private var draftSource: Bitmap? = null
    private var draftScale = 1f
    private fun ensureDraft(src: Bitmap) {
        if (draftSource != null) return
        draftScale = minOf(1f, draftLimit.toFloat() / maxOf(src.width, src.height))
        draftSource = if (draftScale >= 1f) src else Bitmap.createScaledBitmap(src, (src.width * draftScale).toInt().coerceAtLeast(1), (src.height * draftScale).toInt().coerceAtLeast(1), true)
    }

    /** Effect sizes are tuned for a ~1000 px image; grow them for larger photos so they stay visible. */
    private fun sizeFactor(full: Bitmap) = (maxOf(full.width, full.height) / 1000f).coerceAtLeast(1f)

    private fun keyOf(def: FilterDef, v: IntArray) = "${def.id}:${v[0]}:${v[1]}"

    /** [draft] = quick low-resolution preview (used while dragging); otherwise the full-quality render. */
    private fun requestPreview(draft: Boolean = false) {
        debounce?.let { ui.removeCallbacks(it) }
        val job = Runnable {
            val def = current ?: return@Runnable
            val src = source ?: return@Runnable
            if (closed) return@Runnable
            val id = generation.incrementAndGet()
            val v = values.copyOf()
            busy.visibility = View.VISIBLE
            val stale = { id != generation.get() }
            worker.execute {
                if (stale()) return@execute
                var out: Bitmap? = null
                var pixels: IntArray? = null
                try {
                    if (draft) {
                        ensureDraft(src)
                        val small = draftSource ?: src
                        val d = run(small, def, v, draftScale * sizeFactor(src), stale)
                        // Stretch the draft back to layer size so it lines up with the canvas.
                        val big = if (d.width == src.width && d.height == src.height) d else Bitmap.createScaledBitmap(d, src.width, src.height, true)
                        if (big !== d) d.recycle()
                        out = big
                    } else {
                        out = run(src, def, v, sizeFactor(src), stale)
                    }
                    pixels = out?.let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } }
                } catch (t: Throwable) { AvaDiagnostics.record("IbisFilter", "Filter preview pixel extraction failed", t); out?.recycle(); out = null; pixels = null }
                val result = out; val px = pixels
                ui.post {
                    if (result == null || px == null) { if (!stale()) busy.visibility = View.GONE; return@post }
                    if (closed || stale()) { result.recycle(); return@post }
                    if (canvas.setFilterPreviewPixels(px)) previewDirty = true
                    lastResult?.recycle()
                    if (draft) { result.recycle(); lastResult = null; lastKey = null }
                    else { lastResult = result; lastKey = keyOf(def, v) }
                    // A draft is followed by the full-quality render when the slider is released.
                    if (!draft) busy.visibility = View.GONE
                }
            }
        }
        debounce = job
        ui.postDelayed(job, if (draft) 20L else 40L)
    }

    /** ✓ : commit the previewed filter as a single undo step. */
    private fun commit() {
        if (applying || closed) return
        val def = current
        if (def == null) { cancel(); return }
        applying = true
        debounce?.let { ui.removeCallbacks(it) }
        generation.incrementAndGet()
        busy.visibility = View.VISIBLE
        val v = values.copyOf()
        val key = keyOf(def, v)
        fun finish(result: Bitmap?) {
            val before = original
            // Put the untouched pixels back first so the undo checkpoint holds the pre-filter state.
            if (before != null && previewDirty) canvas.setFilterPreviewPixels(before)
            val ok = result != null && canvas.applyRasterFilter(result)
            if (!ok) android.widget.Toast.makeText(context, "Could not apply filter to this layer", android.widget.Toast.LENGTH_SHORT).show()
            else {
                val h = (listOf(def.id) + historyIds().filter { it != def.id }).take(12)
                prefs.edit().putString("filter_history", h.joinToString(",")).apply()
            }
            previewDirty = false
            teardown()
        }
        val ready = lastResult
        if (ready != null && lastKey == key) { lastResult = null; finish(ready); ready.recycle() }
        else {
            val src = source
            if (src == null) { finish(null); return }
            worker.execute {
                val out = try { run(src, def, v, sizeFactor(src)) } catch (t: Throwable) { AvaDiagnostics.record("IbisFilter", "Filter render failed", t); null }
                ui.post { finish(out); out?.recycle() }
            }
        }
    }

    /** Back / cancel: restore the layer exactly as it was. */
    fun cancel() {
        if (closed) return
        debounce?.let { ui.removeCallbacks(it) }
        generation.incrementAndGet()
        val before = original
        if (before != null && previewDirty) canvas.setFilterPreviewPixels(before)
        previewDirty = false
        teardown()
    }

    private fun teardown() {
        if (closed) return
        closed = true
        debounce?.let { ui.removeCallbacks(it) }
        dockView?.let { dock?.removeView(it) }
        overlay?.let { overlayHost?.removeView(it) }
        if (::busy.isInitialized) overlayHost?.removeView(busy)
        exitButton?.let { overlayHost?.removeView(it) }; exitButton = null
        dockView = null; overlay = null
        val src = source; val draftBmp = draftSource?.takeIf { it !== src }; draftSource = null; val last = lastResult; val tiny = thumbs.values.toList()
        source = null; original = null; lastResult = null; thumbs.clear()
        // Free bitmaps only after any in-flight job has finished reading them.
        worker.execute { ui.post { last?.takeIf { !it.isRecycled }?.recycle(); draftBmp?.takeIf { !it.isRecycled }?.recycle(); src?.takeIf { !it.isRecycled }?.recycle(); tiny.forEach { if (!it.isRecycled) it.recycle() } } }
        worker.shutdown()
        onClosed()
    }
}


/** Crisp vector-drawn filter actions; avoids platform-dependent text glyphs. */
private class FilterActionButton(
    context: Context,
    initial: Symbol,
    private val action: () -> Unit
) : View(context) {
    enum class Symbol { APPLY, RESET, COLLAPSE, EXPAND }

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var symbol = initial

    init {
        isClickable = true
        isFocusable = true
        contentDescription = when (initial) {
            Symbol.APPLY -> "Apply filter"
            Symbol.RESET -> "Reset filter"
            Symbol.COLLAPSE -> "Collapse filter controls"
            Symbol.EXPAND -> "Expand filter controls"
        }
        val shape = GradientDrawable().apply {
            setColor(Color.argb(48, 20, 20, 20))
            cornerRadius = 11f * density
        }
        background = RippleDrawable(ColorStateList.valueOf(Color.argb(65, 255, 255, 255)), shape, null)
        setOnClickListener { action() }
    }

    fun setSymbol(value: Symbol) {
        symbol = value
        contentDescription = when (value) {
            Symbol.APPLY -> "Apply filter"
            Symbol.RESET -> "Reset filter"
            Symbol.COLLAPSE -> "Collapse filter controls"
            Symbol.EXPAND -> "Expand filter controls"
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val unit = density
        val path = Path()
        when (symbol) {
            Symbol.APPLY -> {
                path.moveTo(cx - 8.5f * unit, cy + 0.2f * unit)
                path.lineTo(cx - 2.5f * unit, cy + 6.5f * unit)
                path.lineTo(cx + 9.5f * unit, cy - 7.5f * unit)
                canvas.drawPath(path, paint)
            }
            Symbol.RESET -> {
                val r = 8.5f * unit
                val oval = RectF(cx - r, cy - r, cx + r, cy + r)
                canvas.drawArc(oval, 42f, 292f, false, paint)
                path.moveTo(cx + 7.1f * unit, cy - 10.2f * unit)
                path.lineTo(cx + 10.3f * unit, cy - 3.8f * unit)
                path.lineTo(cx + 3.3f * unit, cy - 4.2f * unit)
                canvas.drawPath(path, paint)
            }
            Symbol.COLLAPSE, Symbol.EXPAND -> {
                val direction = if (symbol == Symbol.COLLAPSE) 1f else -1f
                path.moveTo(cx - 7.5f * unit, cy - 2.5f * unit * direction)
                path.lineTo(cx, cy + 5f * unit * direction)
                path.lineTo(cx + 7.5f * unit, cy - 2.5f * unit * direction)
                canvas.drawPath(path, paint)
            }
        }
    }
}
