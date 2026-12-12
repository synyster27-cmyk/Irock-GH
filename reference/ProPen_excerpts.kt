// EXCERPTS: Pro Pen + Close gaps (copied; the old app keeps them). Reference only - not compiled.
// Real files in this project: tools/BrushTool.kt (PRO_PEN case), EditorModels.kt (BrushStyle.PRO_PEN).

// ───── MemeCanvasView.kt lines 89-99 ─────

    // Pro Pen: dedicated line-art pen with its own stabilizer and loop-closing.
    private var proPenStabilizerPct = 60
    private var proPenCloseGap = true
    private var proPenStroke = false            // the stroke in progress is a Pro Pen stroke
    private var proStartX = 0f
    private var proStartY = 0f
    private var proLastTx = 0f
    private var proLastTy = 0f
    private var proPathLen = 0f


// ───── MemeCanvasView.kt lines 1375-1377 ─────
    fun setProPenStabilizer(pct: Int) { proPenStabilizerPct = pct.coerceIn(0, 100) }
    fun setProPenCloseGap(enabled: Boolean) { proPenCloseGap = enabled }
    fun isProPenCloseGap(): Boolean = proPenCloseGap

// ───── MemeCanvasView.kt lines 2007-2012 ─────
        proPenStroke = tool == EditorTool.BRUSH && brushStyle == BrushStyle.PRO_PEN
        proStartX = mappedStartX
        proStartY = mappedStartY
        proLastTx = mappedStartX
        proLastTy = mappedStartY
        proPathLen = 0f

// ───── MemeCanvasView.kt lines 2094-2107 ─────
        val alphaFollow = if (proPenStroke) {
            (1f - proPenStabilizerPct / 100f * 0.95f).coerceIn(0.05f, 1f)
        } else {
            (1f - strokeSmoothing).coerceIn(0.1f, 1f)
        }

        val oldSx = smoothedX
        val oldSy = smoothedY
        smoothedX += (tx - smoothedX) * alphaFollow
        smoothedY += (ty - smoothedY) * alphaFollow
        proLastTx = tx
        proLastTy = ty
        proPathLen += hypot(smoothedX - oldSx, smoothedY - oldSy)


// ───── MemeCanvasView.kt lines 2145-2163 ─────
     * Pro Pen stroke end: (1) the stabilizer makes the pen trail the finger, so let it catch up to where the finger lifted;
     * (2) if the stroke came back to within a few line-widths of where it started, close the loop with a straight segment,
     * so the outline is watertight for Bucket Fill.
     */
    private fun finalizeProPenStroke() {
        val bufCanvas = strokeBufferCanvas ?: return
        var guard = 0
        while (guard++ < 160 && hypot(proLastTx - smoothedX, proLastTy - smoothedY) > 0.75f) {
            advanceStroke(proLastTx, proLastTy)
        }
        bufCanvas.drawLine(prevMidX, prevMidY, smoothedX, smoothedY, strokePaint)
        if (proPenCloseGap) {
            val r = max(strokePaint.strokeWidth * 3f, 20f)
            val gap = hypot(smoothedX - proStartX, smoothedY - proStartY)
            if (proPathLen > r * 6f && gap > 0.5f && gap <= r) {
                bufCanvas.drawLine(smoothedX, smoothedY, proStartX, proStartY, strokePaint)
            }
        }
    }

// ───── MemeCanvasView.kt lines 2216-2217 ─────
        if (commitToLayer && proPenStroke && buf != null) finalizeProPenStroke()
        proPenStroke = false

// ───── MainActivity.kt (prefs) lines 114-115 ─────
        private const val PREF_PRO_STABILIZER = "pro_pen_stabilizer"
        private const val PREF_PRO_CLOSE_GAP = "pro_pen_close_gap"

// ───── MainActivity.kt (fields) lines 177-178 ─────
    private var proPenOptions: LinearLayout? = null
    private var proCloseGapBtn: TextView? = null

// ───── MainActivity.kt (style chip list) lines 2480-2480 ─────
            BrushStyle.PRO_PEN to "Pro Pen", BrushStyle.PEN to "Pen", BrushStyle.PENCIL to "Pencil", BrushStyle.MARKER to "Marker",

// ───── MainActivity.kt (Stabilizer slider + Close gaps button) lines 2542-2571 ─────
        // Pro Pen only: stronger stabilizer (replaces Smoothing) and loop-closing for watertight outlines.
        val prefs = getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE)
        val stab = prefs.getInt(PREF_PRO_STABILIZER, 60)
        val closeGap = prefs.getBoolean(PREF_PRO_CLOSE_GAP, true)
        editor.setProPenStabilizer(stab)
        editor.setProPenCloseGap(closeGap)
        val proBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        proBox.addView(
            Studio.SliderRow(ctx, "Stabilizer", 0, 100, stab, "%", labelWidthDp = 72, readoutWidthDp = 52) { v, fromUser ->
                editor.setProPenStabilizer(v)
                if (fromUser) prefs.edit().putInt(PREF_PRO_STABILIZER, v).apply()
            }.root
        )
        val closeBtn = Studio.chip(ctx, "", closeGap, 32) {
            val next = !editor.isProPenCloseGap()
            editor.setProPenCloseGap(next)
            prefs.edit().putBoolean(PREF_PRO_CLOSE_GAP, next).apply()
            updateProCloseGapButton()
        }
        proCloseGapBtn = closeBtn
        updateProCloseGapButton()
        proBox.addView(
            closeBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply { topMargin = dp(6) }
        )
        proPenOptions = proBox
        panel.addView(proBox)

// ───── MainActivity.kt (updateProCloseGapButton + selectBrushStyle) lines 2621-2640 ─────
    private fun updateProCloseGapButton() {
        val btn = proCloseGapBtn ?: return
        val on = editor.isProPenCloseGap()
        btn.text = if (on) "Close gaps: ON" else "Close gaps: OFF"
        Studio.styleChip(btn, on)
    }

    private fun selectBrushStyle(style: BrushStyle) {
        selectedBrushStyle = style
        editor.setBrushStyle(style)
        proPenOptions?.visibility = if (style == BrushStyle.PRO_PEN) View.VISIBLE else View.GONE
        brushSmoothingRow?.visibility = if (style == BrushStyle.PRO_PEN) View.GONE else View.VISIBLE

        brushStyleButtons.forEach { (item, chip) ->
            Studio.styleChip(chip, item == style)
        }

        strokePreview?.apply {
            this.style = style
            refresh()

// ───── ui/StrokePreviewView.kt (PRO_PEN preview) lines 66-71 ─────

        val soft = style == BrushStyle.AIRBRUSH || style == BrushStyle.SOFT
        val blur = when {
            style == BrushStyle.PRO_PEN -> 0f
            soft -> visibleWidth * 0.55f
            hardnessPct < 100 -> visibleWidth * (1f - hardnessPct / 100f) * 0.5f
