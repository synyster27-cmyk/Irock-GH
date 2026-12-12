package com.memelab.editor

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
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
    private data class FilterDef(val id: String, val name: String, val category: String, val type: BlurFilterType, val sliders: List<SliderDef>)

    private val filters = listOf(
        FilterDef("gaussian", "Gaussian Blur", "Blur", BlurFilterType.GAUSSIAN, listOf(SliderDef("Strength", 1, 100, 40, "px"))),
        FilterDef("zooming", "Zooming Blur", "Blur", BlurFilterType.ZOOMING, listOf(SliderDef("Strength", 1, 100, 40, "%"))),
        FilterDef("moving", "Moving Blur", "Blur", BlurFilterType.MOVING, listOf(SliderDef("Strength", 1, 100, 40, "px"), SliderDef("Direction", 0, 360, 0, "°"))),
        FilterDef("spin", "Spin Blur", "Blur", BlurFilterType.SPIN, listOf(SliderDef("Strength", 1, 100, 40, "%"))),
        FilterDef("lens", "Lens Blur", "Blur", BlurFilterType.LENS, listOf(SliderDef("Strength", 1, 100, 40, "%"), SliderDef("Focus", 1, 100, 50, "%"))),
        FilterDef("mosaic", "Mosaic", "Effect", BlurFilterType.MOSAIC, listOf(SliderDef("Strength", 1, 100, 45, "%"), SliderDef("Size", 1, 100, 50, "%"))),
        FilterDef("frosted", "Frosted Glass", "Effect", BlurFilterType.FROSTED_GLASS, listOf(SliderDef("Strength", 1, 100, 45, "%"), SliderDef("Detail", 1, 100, 50, "%"))),
        FilterDef("unsharp", "Unsharp Mask", "Sharpen", BlurFilterType.UNSHARP_MASK, listOf(SliderDef("Strength", 1, 100, 45, "%"), SliderDef("Radius", 1, 100, 50, "%")))
    )
    private val tabs = listOf("All", "History", "Blur", "Effect", "Sharpen")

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
    private lateinit var collapseButton: TextView
    private lateinit var busy: ProgressBar

    private var source: Bitmap? = null
    private var original: IntArray? = null
    private var current: FilterDef? = null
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
        column.addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(strip) },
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
            setPadding(dp(8), dp(8), dp(4), dp(8))
            isClickable = true
            visibility = View.GONE
        }
        slidersBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.argb(235, 62, 62, 62), 14f)
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        outer.addView(slidersBox, LinearLayout.LayoutParams(0, -2, 1f).apply { gravity = Gravity.CENTER_VERTICAL })
        val icons = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        icons.addView(icon("✓", 30f) { commit() }, LinearLayout.LayoutParams(dp(52), dp(46)))
        icons.addView(icon("↻", 26f) { resetValues() }, LinearLayout.LayoutParams(dp(52), dp(46)))
        collapseButton = icon("⌄", 26f) { toggleCollapsed() }
        icons.addView(collapseButton, LinearLayout.LayoutParams(dp(52), dp(46)))
        outer.addView(icons, LinearLayout.LayoutParams(dp(52), -2).apply { gravity = Gravity.CENTER_VERTICAL })
        busy = ProgressBar(context).apply { isIndeterminate = true; visibility = View.GONE }
        overlayFrame.addView(outer, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            leftMargin = dp(10); rightMargin = dp(10); bottomMargin = dp(10)
        })
        overlayFrame.addView(busy, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.TOP or Gravity.END).apply { topMargin = dp(10); rightMargin = dp(10) })
        overlay = outer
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
            item.setOnClickListener { select(def) }
            thumbViews[def.id] = item
            strip.addView(item, LinearLayout.LayoutParams(dp(74), -1).apply { setMargins(dp(3), 0, dp(3), 0) })
        }
        refreshThumbBorders()
        generateThumbnails()
    }

    private fun refreshThumbBorders() {
        thumbViews.forEach { (filterId, v) ->
            v.foreground = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(if (filterId == selectedFilterId) 3 else 1), if (filterId == selectedFilterId) Color.rgb(106, 166, 240) else Color.rgb(30, 30, 30))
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
            val small = try { smallBase(src) } catch (t: Throwable) { null } ?: return@execute
            missing.forEach { def ->
                if (closed) return@forEach
                val out = try { run(small, def, defaults(def)) } catch (t: Throwable) { null } ?: return@forEach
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
        overlay?.visibility = View.VISIBLE
        slidersBox.visibility = View.VISIBLE; collapseButton.text = "⌄"
        requestPreview()
    }

    private fun resetValues() {
        val def = current ?: return
        values = defaults(def)
        buildSliders()
        requestPreview()
    }

    private fun toggleCollapsed() {
        val hidden = slidersBox.visibility == View.GONE
        slidersBox.visibility = if (hidden) View.VISIBLE else View.GONE
        collapseButton.text = if (hidden) "⌄" else "⌃"
    }

    private fun buildSliders() {
        slidersBox.removeAllViews()
        val def = current ?: return
        def.sliders.forEachIndexed { index, s -> slidersBox.addView(sliderRow(s, index)) }
    }

    private fun format(s: SliderDef, v: Int) = if (s.unit == "°") String.format(Locale.US, "%.1f°", v.toFloat()) else "$v${s.unit}"

    private fun sliderRow(s: SliderDef, index: Int): View {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(2), 0, dp(2)) }
        val head = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(context).apply { text = s.title; textSize = 18f; setTextColor(Color.WHITE) }, LinearLayout.LayoutParams(0, -2, 1f))
        val readout = TextView(context).apply { text = format(s, values[index]); textSize = 14f; setTextColor(Color.rgb(225, 225, 225)); setPadding(0, 0, dp(10), 0) }
        head.addView(readout)
        column.addView(head, LinearLayout.LayoutParams(-1, -2))

        val seek = SeekBar(context).apply {
            max = s.max - s.min; progress = values[index] - s.min
            splitTrack = false
            progressDrawable = LayerDrawable(arrayOf(
                GradientDrawable().apply { setColor(Color.rgb(170, 170, 170)); cornerRadius = dpf(3f); setSize(1, dp(6)) },
                ClipDrawable(GradientDrawable().apply { setColor(Color.rgb(62, 110, 184)); cornerRadius = dpf(3f); setSize(1, dp(6)) }, Gravity.START, ClipDrawable.HORIZONTAL)
            )).also { it.setId(0, android.R.id.background); it.setId(1, android.R.id.progress) }
            thumb = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE); setSize(dp(26), dp(26)) }
            setPadding(dp(13), 0, dp(13), 0)
        }
        fun set(v: Int, fromUser: Boolean, draft: Boolean = false) {
            val value = v.coerceIn(s.min, s.max)
            values[index] = value
            readout.text = format(s, value)
            if (fromUser) requestPreview(draft)
        }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) set(p + s.min, true, draft = true) }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) { requestPreview(draft = false) }
        })
        fun step(delta: Int) { val v = (values[index] + delta).coerceIn(s.min, s.max); seek.progress = v - s.min; set(v, true) }
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(roundButton("−") { step(-1) }, LinearLayout.LayoutParams(dp(30), dp(30)))
        row.addView(seek, LinearLayout.LayoutParams(0, dp(36), 1f).apply { setMargins(dp(6), 0, dp(6), 0) })
        row.addView(roundButton("+") { step(1) }, LinearLayout.LayoutParams(dp(30), dp(30)))
        column.addView(row, LinearLayout.LayoutParams(-1, -2))
        return column
    }

    private fun roundButton(glyph: String, onClick: () -> Unit) = TextView(context).apply {
        text = glyph; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.BLACK) }
        setOnClickListener { onClick() }
    }

    private fun icon(glyph: String, size: Float, onClick: () -> Unit) = TextView(context).apply {
        text = glyph; textSize = size; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
        setOnClickListener { onClick() }
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = dpf(radius) }

    // ---------------------------------------------------------------------------------------------------------
    // Processing
    // ---------------------------------------------------------------------------------------------------------
    private fun run(src: Bitmap, def: FilterDef, v: IntArray, scale: Float = 1f, cancelled: () -> Boolean = { false }): Bitmap =
        if (def.type == BlurFilterType.MOVING) BitmapBlurFilters.apply(src, def.type, v[0], 50, v[1], scale, cancelled)
        else BitmapBlurFilters.apply(src, def.type, v[0], if (def.sliders.size > 1) v[1] else 50, 0, scale, cancelled)

    /** Reduced-size copy of the layer used for fast "draft" previews while a slider is being dragged. */
    private val draftLimit = 420
    private var draftSource: Bitmap? = null
    private var draftScale = 1f
    private fun ensureDraft(src: Bitmap) {
        if (draftSource != null) return
        draftScale = minOf(1f, draftLimit.toFloat() / maxOf(src.width, src.height))
        draftSource = if (draftScale >= 1f) src else Bitmap.createScaledBitmap(src, (src.width * draftScale).toInt().coerceAtLeast(1), (src.height * draftScale).toInt().coerceAtLeast(1), true)
    }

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
                        val d = run(small, def, v, draftScale, stale)
                        // Stretch the draft back to layer size so it lines up with the canvas.
                        val big = if (d.width == src.width && d.height == src.height) d else Bitmap.createScaledBitmap(d, src.width, src.height, true)
                        if (big !== d) d.recycle()
                        out = big
                    } else {
                        out = run(src, def, v, 1f, stale)
                    }
                    pixels = out!!.let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) } }
                } catch (t: Throwable) { out?.recycle(); out = null; pixels = null }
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
                val out = try { run(src, def, v) } catch (t: Throwable) { null }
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
        dockView = null; overlay = null
        val src = source; val draftBmp = draftSource?.takeIf { it !== src }; draftSource = null; val last = lastResult; val tiny = thumbs.values.toList()
        source = null; original = null; lastResult = null; thumbs.clear()
        // Free bitmaps only after any in-flight job has finished reading them.
        worker.execute { ui.post { last?.takeIf { !it.isRecycled }?.recycle(); draftBmp?.takeIf { !it.isRecycled }?.recycle(); src?.takeIf { !it.isRecycled }?.recycle(); tiny.forEach { if (!it.isRecycled) it.recycle() } } }
        worker.shutdown()
        onClosed()
    }
}
