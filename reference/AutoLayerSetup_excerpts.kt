// EXCERPTS: remaining Auto Layer Setup pieces (moved from the old app). Reference only - not compiled.
// The layer-creation code itself (autoLayerSetup, roleLayer, ROLE_* consts) is in AutoFill_excerpts.kt.
// PaintLayer fields multiply / clipToBase / role are in reference/CanvasElements.kt.

// ───── MemeCanvasView.kt: getActiveLayerRole (1397) ─────
    fun getActiveLayerRole(): String? = (activeLayerIndex?.let { elements.getOrNull(it) } as? PaintLayer)?.role

// ───── MemeCanvasView.kt: multiply + clip-to-Base-Fill drawing (2443-2468) ─────
    /** Draws a paint layer, applying Multiply blending and clip-to-Base-Fill when the layer asks for them. */
    private fun drawPaintLayer(
        canvas: Canvas,
        layer: PaintLayer,
        liveStrokeBitmap: Bitmap?
    ) {
        if (width <= 0 || height <= 0) return
        if (!layer.multiply && !layer.clipToBase) {
            drawPaintLayerPlain(canvas, layer, liveStrokeBitmap, layer.opacity)
            return
        }
        val dst = RectF(0f, 0f, width.toFloat(), height.toFloat())
        blendLayerPaint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt()
        blendLayerPaint.xfermode = if (layer.multiply) PorterDuffXfermode(PorterDuff.Mode.MULTIPLY) else null
        val save = canvas.saveLayer(dst, blendLayerPaint)
        drawPaintLayerPlain(canvas, layer, liveStrokeBitmap, 1f)
        if (layer.clipToBase) {
            val base = elements.firstOrNull { it is PaintLayer && it.role == ROLE_BASE_FILL } as? PaintLayer
            if (base != null) {
                canvas.drawBitmap(base.bitmap, Rect(0, 0, base.bitmap.width, base.bitmap.height), dst, clipMaskPaint)
            }
        }
        canvas.restoreToCount(save)
        blendLayerPaint.xfermode = null
    }


// ───── MemeCanvasView.kt: blend-mode setter resets legacy multiply flag (865) ─────
        // Avoid applying the legacy auto-shading Multiply flag a second time.
        if (item is PaintLayer) item.multiply = false

// ───── MainActivity.kt: fields (170-176), onLayersChanged hook (485), Shade swatch row (2573-2596), applyRoleBrush (2598-2619) ─────
    private var brushOpacityRow: Studio.SliderRow? = null
    private var shadeSwatchRow: LinearLayout? = null
    private var softenMode = false
    private var softenButton: StudioToolButton? = null
    // Brush the user was using on each auto-setup layer role, restored when they come back to it.
    private var currentBrushRole: String? = null
    private val roleBrushMemory = mutableMapOf<String, Pair<BrushStyle, Int>>()
// ...

            onLayersChanged = {
                refreshLayersPanel()
                refreshFilterPanel()
                applyRoleBrush()
            }
// ...
        // Shading layer only: ready-made shadow colours (Multiply works best with a tinted shadow, not grey or black).
        val shadeRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
        }
        shadeRow.addView(
            Studio.text(ctx, "Shade", 12f, Studio.MUTED_LABEL, 500),
            LinearLayout.LayoutParams(dp(72), ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        listOf(0xFFB8A9D9, 0xFF9FB1D1, 0xFFD4A5A5, 0xFFC9A27E, 0xFF8E8AB5, 0xFF7C8DA6).forEach { argb ->
            val c = argb.toInt()
            val dot = View(ctx).apply {
                background = Studio.swatchDrawable(ctx, c, false)
                contentDescription = "Shade colour"
                setOnClickListener { applySelectedColor(c) }
            }
            shadeRow.addView(dot, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(8) })
        }
        shadeSwatchRow = shadeRow
        panel.addView(shadeRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        return panel
    }

    /**
     * Picks a sensible brush when the selected layer is one of the Auto Layer Setup layers, and gives the user's own choice back
     * when they return to that layer: Line Art = Pro Pen, Shading = Airbrush at 35% (soft, builds up), Color Hints = hard Pen.
     */
    private fun applyRoleBrush() {
        val role = editor.getActiveLayerRole()
        if (role == currentBrushRole) return
        currentBrushRole?.let { roleBrushMemory[it] = selectedBrushStyle to brushOpacityPct }
        currentBrushRole = role
        shadeSwatchRow?.visibility = if (role == "shading") View.VISIBLE else View.GONE
        val choice = role?.let { roleBrushMemory[it] } ?: when (role) {
            "line_art" -> BrushStyle.PRO_PEN to 100
            "shading" -> BrushStyle.AIRBRUSH to 35
            "color_hints" -> BrushStyle.PEN to 100
            else -> null
        } ?: return
        selectBrushStyle(choice.first)
        brushOpacityPct = choice.second
        editor.setBrushOpacity(choice.second)
        brushOpacityRow?.setValue(choice.second)
        strokePreview?.apply { opacityPct = choice.second; refresh() }
    }
