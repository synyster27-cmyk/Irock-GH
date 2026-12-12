package com.memelab.editor

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

/**
 * Stabilizer / Fade panel laid out like ibis Paint X: translucent grey rounded panel, section captions,
 * darker rounded cards, white-knob switches, white/outlined segmented controls and thin blue sliders with a
 * big white thumb and round black −/+ buttons. It draws its own colours on purpose (the app theme is NOT
 * applied to it), so it looks the same in every theme.
 *
 * [maxHeightPx] limits the panel height; the content scrolls when the screen is shorter than the panel.
 */
class StabilizerPopover(
    context: Context,
    private val state: StabilizerState,
    private val onChanged: () -> Unit,
    private val dp: (Int) -> Int,
    private val maxHeightPx: Int = Int.MAX_VALUE
) : LinearLayout(context) {
    private val panelColor = 0xD0505050.toInt()      // translucent grey (ibis)
    private val cardColor = 0x40000000               // darkens the panel behind each card
    private val textColor = 0xFFF4F4F4.toInt()
    private val captionColor = 0xFFE6E6E6.toInt()
    private val blue = 0xFF3F72B8.toInt()
    private val trackGrey = 0xFFB4B4B4.toInt()

    private val fadeDependents = mutableListOf<View>()

    init {
        orientation = VERTICAL
        setPadding(dp(8), dp(8), dp(8), dp(8))
        elevation = dp(8).toFloat()
        background = GradientDrawable().apply { setColor(panelColor); cornerRadius = dp(12).toFloat() }
        buildPanel()
    }

    private fun buildPanel() {
        val body = LinearLayout(context).apply { orientation = VERTICAL }

        // ── Stabilizer ───────────────────────────────────────────────────────────
        body.addView(caption("Stabilizer"), LayoutParams(LayoutParams.MATCH_PARENT, dp(25)))
        val stab = card()
        stab.addView(switchRow("Set for Current Brush", state.stabilizerForCurrentBrush) { state.stabilizerForCurrentBrush = it; onChanged() })
        stab.addView(rowLabel("Method"), LayoutParams(LayoutParams.MATCH_PARENT, dp(28)))
        stab.addView(textSegmented(listOf("Real Time" to "realtime", "After" to "after"), state.method) { state.method = it; onChanged() },
            LayoutParams(LayoutParams.MATCH_PARENT, dp(27)).apply { bottomMargin = dp(7) })
        stab.addView(sliderRow("Constant", state.level, 0, 100, { if (it == 0) "OFF" else "$it" }) { state.level = it; onChanged() })
        stab.addView(sliderRow("Fast Strokes", state.fastStrokes, 0, 100, { if (it == 0) "OFF" else "$it%" }) { state.fastStrokes = it; onChanged() })
        stab.addView(switchRow("Use Legacy Stabilization", state.useLegacyStabilization) { state.useLegacyStabilization = it; onChanged() })
        body.addView(stab, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        // ── Fade ─────────────────────────────────────────────────────────────────
        body.addView(caption("Fade"), LayoutParams(LayoutParams.MATCH_PARENT, dp(33)).apply { topMargin = dp(8) })
        val fade = card()
        fade.addView(switchRow("Set for Current Brush", state.fadeForCurrentBrush) { state.fadeForCurrentBrush = it; onChanged() })
        fade.addView(switchRow("Force Fade", state.forceFade) { state.forceFade = it; refreshFadeControls(); onChanged() })
        val start = sliderRow("Start Length", state.startLength, 0, 100, { "$it%" }) { state.startLength = it; onChanged() }
        val end = sliderRow("End Length", state.endLength, 0, 100, { "$it%" }) { state.endLength = it; onChanged() }
        val shapeLabel = rowLabel("Fade Shape")
        val shape = shapeSegmented(state.fadeShape) { state.fadeShape = it; onChanged() }
        fade.addView(start); fade.addView(end)
        fade.addView(shapeLabel, LayoutParams(LayoutParams.MATCH_PARENT, dp(28)))
        fade.addView(shape, LayoutParams(LayoutParams.MATCH_PARENT, dp(27)).apply { bottomMargin = dp(7) })
        fadeDependents += listOf(start, end, shapeLabel, shape)
        body.addView(fade, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        refreshFadeControls()

        val scroll = object : ScrollView(context) {
            override fun onMeasure(w: Int, h: Int) {
                val cap = (maxHeightPx - paddingTopOfParent()).coerceAtLeast(dp(200))
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST))
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            addView(body, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun paddingTopOfParent() = paddingTop + paddingBottom

    /** Start/End length and Fade Shape are only active while Force Fade is on (dimmed otherwise, like ibis). */
    private fun refreshFadeControls() {
        val on = state.forceFade
        fadeDependents.forEach { v -> setEnabledDeep(v, on); v.alpha = if (on) 1f else .45f }
    }

    private fun setEnabledDeep(v: View, enabled: Boolean) {
        v.isEnabled = enabled
        if (v is ViewGroup) for (i in 0 until v.childCount) setEnabledDeep(v.getChildAt(i), enabled)
    }

    // ── building blocks ─────────────────────────────────────────────────────────────

    private fun card() = LinearLayout(context).apply {
        orientation = VERTICAL
        setPadding(dp(8), 0, dp(8), 0)
        background = GradientDrawable().apply { setColor(cardColor); cornerRadius = dp(8).toFloat() }
    }

    private fun caption(text: String) = TextView(context).apply {
        this.text = text; textSize = 15f; setTextColor(captionColor); gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(8), 0, 0, 0)
    }

    private fun rowLabel(text: String) = TextView(context).apply {
        this.text = text; textSize = 15f; setTextColor(textColor); gravity = Gravity.CENTER_VERTICAL
    }

    private fun switchRow(title: String, checked: Boolean, changed: (Boolean) -> Unit): View = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(39))
        addView(rowLabel(title), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(IbisSwitch(context, checked, dp, blue, changed), LayoutParams(dp(47), dp(28)))
    }

    private fun sliderRow(title: String, initial: Int, min: Int, max: Int, valueText: (Int) -> String, changed: (Int) -> Unit): View {
        val root = LinearLayout(context).apply { orientation = VERTICAL }
        // The readout ends where the track ends (above the + button), as in ibis.
        val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, dp(34), 0) }
        val value = TextView(context).apply { text = valueText(initial); textSize = 14f; setTextColor(captionColor); gravity = Gravity.END or Gravity.CENTER_VERTICAL }
        header.addView(rowLabel(title), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        header.addView(value, LayoutParams(dp(64), LayoutParams.MATCH_PARENT))
        root.addView(header, LayoutParams(LayoutParams.MATCH_PARENT, dp(28)))

        val seek = SeekBar(context).apply {
            this.max = max - min
            progress = (initial - min).coerceIn(0, this.max)
            progressDrawable = trackDrawable()
            thumb = thumbDrawable()
            splitTrack = false
            thumbOffset = 0
            setPadding(dp(11), 0, dp(11), 0)
            minimumHeight = dp(22)
        }
        fun update(p: Int) { val v = p + min; value.text = valueText(v); changed(v) }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) { if (fromUser) update(progress) }
            override fun onStartTrackingTouch(bar: SeekBar?) = Unit
            override fun onStopTrackingTouch(bar: SeekBar?) = Unit
        })
        val controls = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        controls.addView(StepButton(context, false) { seek.progress = (seek.progress - 1).coerceAtLeast(0); update(seek.progress) }, LayoutParams(dp(22), dp(22)))
        controls.addView(seek, LayoutParams(0, dp(24), 1f))
        controls.addView(StepButton(context, true) { seek.progress = (seek.progress + 1).coerceAtMost(seek.max); update(seek.progress) }, LayoutParams(dp(22), dp(22)))
        root.addView(controls, LayoutParams(LayoutParams.MATCH_PARENT, dp(24)).apply { bottomMargin = dp(6) })
        return root
    }

    private fun trackDrawable(): LayerDrawable {
        fun pill(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(3).toFloat(); setSize(dp(10), dp(6)) }
        val bg = pill(trackGrey)
        val fill = ClipDrawable(pill(blue), Gravity.START, ClipDrawable.HORIZONTAL)
        return LayerDrawable(arrayOf(bg, fill)).apply {
            setId(0, android.R.id.background); setId(1, android.R.id.progress)
            setLayerHeight(0, dp(6)); setLayerHeight(1, dp(6))
            setLayerGravity(0, Gravity.CENTER_VERTICAL); setLayerGravity(1, Gravity.CENTER_VERTICAL)
        }
    }

    private fun thumbDrawable() = GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(Color.WHITE); setSize(dp(22), dp(22)); setStroke(dp(1), 0x33000000)
    }

    /** Text segmented control: outlined, selected segment white with dark text (ibis "Real Time | After"). */
    private fun textSegmented(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit): View {
        val row = LinearLayout(context).apply {
            background = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(7).toFloat(); setStroke(dp(1), 0xCCFFFFFF.toInt()) }
            setPadding(dp(1), dp(1), dp(1), dp(1))
        }
        val items = mutableListOf<TextView>()
        fun paint(current: String) = items.forEachIndexed { i, tv ->
            val active = options[i].second == current
            tv.background = GradientDrawable().apply { setColor(if (active) Color.WHITE else Color.TRANSPARENT); cornerRadius = dp(6).toFloat() }
            tv.setTextColor(if (active) 0xFF111111.toInt() else textColor)
        }
        options.forEach { (title, key) ->
            val tv = TextView(context).apply {
                text = title; textSize = 15f; gravity = Gravity.CENTER
                setOnClickListener { if (isEnabled) { onSelect(key); paint(key) } }
            }
            items += tv
            row.addView(tv, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        paint(selected)
        return row
    }

    /** Fade-shape picker drawn with the two taper glyphs ibis uses. */
    private fun shapeSegmented(selected: String, onSelect: (String) -> Unit): View {
        val row = LinearLayout(context).apply {
            background = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = dp(7).toFloat(); setStroke(dp(1), 0xCCFFFFFF.toInt()) }
            setPadding(dp(1), dp(1), dp(1), dp(1))
        }
        val keys = listOf("smooth", "linear")
        val glyphs = keys.map { ShapeGlyph(context, it == "linear") }
        fun paint(current: String) = glyphs.forEachIndexed { i, g -> g.setSelectedKey(keys[i] == current) }
        glyphs.forEachIndexed { i, g ->
            g.setOnClickListener { if (g.isEnabled) { onSelect(keys[i]); paint(keys[i]) } }
            row.addView(g, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        paint(selected)
        return row
    }

    // ── custom views ──────────────────────────────────────────────────────────────────

    /** ibis-style switch: grey pill with a large white knob (blue pill when on). */
    private class IbisSwitch(context: Context, private var checked: Boolean, private val dp: (Int) -> Int,
                             private val onColor: Int, private val changed: (Boolean) -> Unit) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init { setOnClickListener { if (isEnabled) { checked = !checked; invalidate(); changed(checked) } } }
        override fun onDraw(c: Canvas) {
            val h = height.toFloat(); val w = width.toFloat()
            p.color = if (checked) onColor else 0xFF9C9C9C.toInt()
            c.drawRoundRect(RectF(0f, h * .12f, w, h * .88f), h, h, p)
            p.color = Color.WHITE
            val r = h / 2f - dp(1)
            c.drawCircle(if (checked) w - h / 2f else h / 2f, h / 2f, r, p)
        }
    }

    /** Round black −/+ button. */
    private class StepButton(context: Context, private val plus: Boolean, private val action: () -> Unit) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init { setOnClickListener { if (isEnabled) action() } }
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val d = resources.displayMetrics.density
            p.style = Paint.Style.FILL; p.color = Color.BLACK
            c.drawCircle(cx, cy, minOf(cx, cy), p)
            p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = 2.2f * d; p.strokeCap = Paint.Cap.ROUND
            val a = 5f * d
            c.drawLine(cx - a, cy, cx + a, cy, p)
            if (plus) c.drawLine(cx, cy - a, cx, cy + a, p)
        }
    }

    /** Fade-shape glyph: curved taper (Smooth) or straight-edged wedge (Linear). */
    private class ShapeGlyph(context: Context, private val flat: Boolean) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private var selectedKey = false
        fun setSelectedKey(v: Boolean) { selectedKey = v; invalidate() }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val r = RectF(0f, 0f, w, h)
            p.style = Paint.Style.FILL
            p.color = if (selectedKey) Color.WHITE else Color.TRANSPARENT
            val inset = 1f * resources.displayMetrics.density
            c.drawRoundRect(RectF(inset, inset, w - inset, h - inset), 6f * resources.displayMetrics.density, 6f * resources.displayMetrics.density, p)
            p.color = if (selectedKey) 0xFF111111.toInt() else 0xFFB8B8B8.toInt()
            val gw = w * .36f; val gh = h * .52f
            val left = (w - gw) / 2f; val top = (h - gh) / 2f
            val path = Path()
            if (flat) {
                path.moveTo(left, top); path.lineTo(left + gw, h / 2f); path.lineTo(left, top + gh); path.close()
            } else {
                path.moveTo(left + gw, h / 2f)
                path.cubicTo(left + gw * .7f, top, left + gw * .2f, top - gh * .05f, left, top + gh * .15f)
                path.lineTo(left, top + gh * .85f)
                path.cubicTo(left + gw * .2f, top + gh * 1.05f, left + gw * .7f, top + gh, left + gw, h / 2f)
                path.close()
            }
            c.drawPath(path, p)
        }
    }
}
