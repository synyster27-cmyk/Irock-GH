// EXCERPTS from MainActivity.kt (original line numbers shown). Reference only - not compiled.

// ───── MainActivity.kt lines 110-125 ─────
        private const val SETTINGS_PREFS = "irock_settings"
        private const val PREF_SMART_GUIDES = "smart_guides"
        private const val PREF_KEEP_PROPORTIONS = "keep_proportions"
        private const val PREF_FILL_TOLERANCE = "fill_tolerance"
        private const val PREF_PRO_STABILIZER = "pro_pen_stabilizer"
        private const val PREF_PRO_CLOSE_GAP = "pro_pen_close_gap"
        private const val PREF_FILL_GROW = "fill_grow"
        private const val PREF_FILL_BELOW = "fill_below_lines"
        private const val PREF_SOFTEN_SIZE = "soften_size"
        private const val PREF_SOFTEN_STRENGTH = "soften_strength"
        private const val PREF_WAND_TOLERANCE = "wand_tolerance"
        private const val PREF_WAND_FEATHER = "wand_feather"
    }


    private lateinit var editor: MemeCanvasView

// ───── MainActivity.kt lines 150-180 ─────
    private lateinit var layersOpacityBox: LinearLayout
    private lateinit var layersBlendBtn: TextView
    private lateinit var selectionEditBtnRef: TextView
    private lateinit var selectionOverlayBtnRef: TextView
    private lateinit var restrictionBtnRef: TextView
    private lateinit var layersMergeBar: LinearLayout
    private lateinit var mergeActionPill: LinearLayout
    private lateinit var mergeActionLabel: TextView

    // Picsart-style multi-select merge.
    private var mergeMode = false
    private val mergeSelection = mutableSetOf<Int>()
    private lateinit var brushSubBar: LinearLayout
    private lateinit var eraserSettingsBar: LinearLayout
    private lateinit var smudgeSettingsBar: LinearLayout
    private lateinit var fillSettingsBar: LinearLayout
    private lateinit var softenSettingsBar: LinearLayout
    private lateinit var magicWandSettingsBar: LinearLayout
    private lateinit var fillBelowBtn: TextView
    private var brushSmoothingRow: View? = null
    private var brushOpacityRow: Studio.SliderRow? = null
    private var shadeSwatchRow: LinearLayout? = null
    private var softenMode = false
    private var softenButton: StudioToolButton? = null
    // Brush the user was using on each auto-setup layer role, restored when they come back to it.
    private var currentBrushRole: String? = null
    private val roleBrushMemory = mutableMapOf<String, Pair<BrushStyle, Int>>()
    private var proPenOptions: LinearLayout? = null
    private var proCloseGapBtn: TextView? = null
    private var smudgeStrengthRow: Studio.SliderRow? = null
    private var smudgeHardnessRow: Studio.SliderRow? = null

// ───── MainActivity.kt lines 745-760 ─────
        )

        bottomPanel.addView(sizeStrip)

        smudgeSettingsBar = buildSmudgeSettingsBar()
        bottomPanel.addView(smudgeSettingsBar)

        fillSettingsBar = buildFillSettingsBar()
        bottomPanel.addView(fillSettingsBar)
        softenSettingsBar = buildSoftenSettingsBar()
        bottomPanel.addView(softenSettingsBar)
        magicWandSettingsBar = buildMagicWandSettingsBar()
        bottomPanel.addView(magicWandSettingsBar)

        val toolScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false

// ───── MainActivity.kt lines 795-860 ─────

        val modeButtons = listOf(
            Triple(EditorTool.MOVE, R.drawable.ic_move, "Move"),
            Triple(EditorTool.BRUSH, R.drawable.ic_brush, "Brush"),
            Triple(EditorTool.ERASER, R.drawable.ic_eraser, "Eraser"),
            Triple(EditorTool.SMUDGE, R.drawable.ic_smudge, "Smudge"),
            Triple(EditorTool.FILL, R.drawable.ic_bucket, "Fill")
        )

        modeButtons.forEach { (mode, iconRes, label) ->
            val btn = dockButton(StudioToolButton(this, iconRes, label))

            btn.setOnClickListener {
                returnToColorPickerAfterSample = false

                if (mode == EditorTool.ERASER) {
                    onEraserButtonTapped()
                } else if (mode == EditorTool.SMUDGE) {
                    selectSmudgeMode(false)
                } else {
                    selectTool(mode)
                }
            }

            if (mode == EditorTool.ERASER) {
                // Holding the eraser button always opens the preset dropdown.
                btn.setOnLongClickListener {
                    returnToColorPickerAfterSample = false
                    selectTool(EditorTool.ERASER)
                    showEraserPanel()
                    true
                }
            }

            toolButtons[mode] = btn
            if (mode == EditorTool.SMUDGE) {
                softenButton = dockButton(StudioToolButton(this, R.drawable.ic_soften, "Soften")).apply {
                    setOnClickListener {
                        returnToColorPickerAfterSample = false
                        selectSmudgeMode(true)
                    }
                }
            }
            if (mode == EditorTool.MOVE) {
                viewportLockButton = dockButton(StudioToolButton(this, R.drawable.ic_lock, "Move Lock", "Canvas movement locked. Brush, Eraser and Smudge remain available."))
                viewportLockButton.setActive(true)
                viewportLockButton.setOnClickListener {
                    setHandMode(!editor.isHandMode())
                }
            }
        }

        val magicWandButton = dockButton(StudioToolButton(this, R.drawable.ic_magic_wand, "Wand", "Select connected areas by colour. Adjust Tolerance and Feather in the settings below.")).apply {
            setOnClickListener {
                returnToColorPickerAfterSample = false
                editor.setSelectionEditing(false)
                selectTool(EditorTool.MAGIC_WAND)
            }
        }
        toolButtons[EditorTool.MAGIC_WAND] = magicWandButton

        pixelEditorToolButton = dockButton(StudioToolButton(this, null, "Pixel Edit", "Edit individual image pixels")).apply {
            setOnClickListener { showPixelEditorDialog() }
        }

        toolRow.addView(dockDivider())

// ───── MainActivity.kt lines 1033-1145 ─────
    /** Strength + Hardness sliders for the Smudge tool (Size comes from the shared Size strip). */
    private fun buildSmudgeSettingsBar(): LinearLayout {
        val initial = editor.getSmudgeSettings()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(20), dp(0), dp(20), dp(4))
        }

        smudgeStrengthRow = Studio.SliderRow(
            this, "Strength", 1, 100, initial.strength, "%",
            labelWidthDp = 56, readoutWidthDp = 52
        ) { v, fromUser ->
            if (fromUser) editor.setSmudgeStrength(v)
        }

        smudgeHardnessRow = Studio.SliderRow(
            this, "Edge", 0, 100, initial.hardness, "%",
            labelWidthDp = 56, readoutWidthDp = 52
        ) { v, fromUser ->
            if (fromUser) editor.setSmudgeHardness(v)
        }

        container.addView(smudgeStrengthRow!!.root)
        container.addView(smudgeHardnessRow!!.root)
        return container
    }

    private fun buildSoftenSettingsBar(): LinearLayout {
        val prefs = getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE)
        val size = prefs.getInt(PREF_SOFTEN_SIZE, 36).coerceIn(5, 200)
        val strength = prefs.getInt(PREF_SOFTEN_STRENGTH, 50).coerceIn(1, 100)
        editor.setSoftenSettings(com.memelab.editor.tools.SmudgeSettings(size.toFloat(), strength, 50))
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(dp(20), 0, dp(20), dp(4)) }
        val sizeRow = Studio.SliderRow(this, "Brush Size", 5, 200, size, " px", labelWidthDp = 82, readoutWidthDp = 52) { v, fromUser ->
            if (fromUser) { editor.setSoftenSize(v.toFloat()); prefs.edit().putInt(PREF_SOFTEN_SIZE, v).apply() }
        }
        val strengthRow = Studio.SliderRow(this, "Strength", 1, 100, strength, "%", labelWidthDp = 82, readoutWidthDp = 52) { v, fromUser ->
            if (fromUser) { editor.setSoftenStrength(v); prefs.edit().putInt(PREF_SOFTEN_STRENGTH, v).apply() }
        }
        box.addView(sizeRow.root); box.addView(strengthRow.root)
        return box
    }

    private fun buildMagicWandSettingsBar(): LinearLayout {
        val prefs = getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE)
        val tolerance = prefs.getInt(PREF_WAND_TOLERANCE, 30).coerceIn(0, 255)
        val feather = prefs.getInt(PREF_WAND_FEATHER, 0).coerceIn(0, 20)
        editor.setMagicWandTolerance(tolerance); editor.setMagicWandFeather(feather)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(dp(20), 0, dp(20), dp(4)) }
        val toleranceRow = Studio.SliderRow(this, "Tolerance", 0, 255, tolerance, "", labelWidthDp = 82, readoutWidthDp = 52) { v, fromUser ->
            if (fromUser) { editor.setMagicWandTolerance(v); prefs.edit().putInt(PREF_WAND_TOLERANCE, v).apply() }
        }
        val featherRow = Studio.SliderRow(this, "Feather", 0, 20, feather, " px", labelWidthDp = 82, readoutWidthDp = 52) { v, fromUser ->
            if (fromUser) { editor.setMagicWandFeather(v); prefs.edit().putInt(PREF_WAND_FEATHER, v).apply() }
        }
        box.addView(toleranceRow.root); box.addView(featherRow.root)
        return box
    }

    private fun buildFillSettingsBar(): LinearLayout {
        val prefs = getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE)
        val tol = prefs.getInt(PREF_FILL_TOLERANCE, 20)
        val grow = prefs.getInt(PREF_FILL_GROW, 2)
        val below = prefs.getBoolean(PREF_FILL_BELOW, true)
        editor.setFillTolerance(tol)
        editor.setFillGrow(grow)
        editor.setFillBelowLines(below)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(20), dp(0), dp(20), dp(4))
        }
        val tolRow = Studio.SliderRow(
            this, "Tolerance", 0, 100, tol, "%", labelWidthDp = 72, readoutWidthDp = 52
        ) { v, fromUser ->
            if (fromUser) {
                editor.setFillTolerance(v)
                prefs.edit().putInt(PREF_FILL_TOLERANCE, v).apply()
            }
        }
        val growRow = Studio.SliderRow(
            this, "Under lines", 0, 8, grow, " px", labelWidthDp = 72, readoutWidthDp = 52
        ) { v, fromUser ->
            if (fromUser) {
                editor.setFillGrow(v)
                prefs.edit().putInt(PREF_FILL_GROW, v).apply()
            }
        }
        fillBelowBtn = Studio.chip(this, "", below, 32) {
            val next = !editor.isFillBelowLines()
            editor.setFillBelowLines(next)
            prefs.edit().putBoolean(PREF_FILL_BELOW, next).apply()
            updateFillBelowButton()
        }
        updateFillBelowButton()
        val autoSetupChip = Studio.chip(this, "Auto Layer Setup", false, 32) { runAutoLayerSetup() }
        val autoFillChip = Studio.chip(this, "Auto-Fill from Hints", false, 32) { runAutoFillFromHints() }
        val autoRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(autoSetupChip, LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(6) })
            addView(autoFillChip, LinearLayout.LayoutParams(0, dp(32), 1f))
        }
        container.addView(autoRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
        container.addView(tolRow.root)
        container.addView(growRow.root)
        container.addView(
            fillBelowBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply { topMargin = dp(6) }
        )
        return container
    }

// ───── MainActivity.kt lines 1176-1182 ─────
    private fun updateFillBelowButton() {
        if (!::fillBelowBtn.isInitialized) return
        val on = editor.isFillBelowLines()
        fillBelowBtn.text = if (on) "Fill below lines: ON" else "Fill below lines: OFF"
        Studio.styleChip(fillBelowBtn, on)
    }


// ───── MainActivity.kt lines 1895-1972 ─────
            })

            // Independent Selection Layer controls (selection data is not an artwork layer).
            val selectionTitle = Studio.text(this@MainActivity, "Selection Layer", 12f, Studio.ACTIVE, 700)
            layersOpacityBox.addView(selectionTitle, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(5) })
            val selectionRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val selectionEditBtn = Studio.chip(this@MainActivity, "Select", false, 32) {
                val active = !editor.isSelectionEditing()
                editor.setSelectionEditing(active)
                Studio.styleChip(selectionEditBtnRef, active)
                Studio.toast(this@MainActivity, if (active) "Selection brush active" else "Selection brush off")
            }
            selectionEditBtnRef = selectionEditBtn
            val selectionOverlayBtn = Studio.chip(this@MainActivity, "Overlay: On", true, 32) {
                val visible = !editor.isSelectionOverlayVisible()
                editor.setSelectionOverlayVisible(visible)
                selectionOverlayBtnRef.text = if (visible) "Overlay: On" else "Overlay: Off"
                Studio.styleChip(selectionOverlayBtnRef, visible)
            }
            selectionOverlayBtnRef = selectionOverlayBtn
            selectionRow.addView(selectionEditBtn, LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(5) })
            selectionRow.addView(selectionOverlayBtn, LinearLayout.LayoutParams(0, dp(32), 1f))
            val selectionEraseBtn = Studio.chip(this@MainActivity, "Erase", false, 32) {
                val active = !editor.isSelectionEraseMode()
                editor.setSelectionEraseMode(active)
                editor.setSelectionEditing(true)
                Studio.styleChip(selectionEditBtnRef, true)
                Studio.toast(this@MainActivity, if (active) "Selection eraser active" else "Selection brush active")
            }
            selectionRow.addView(selectionEraseBtn, LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginStart = dp(5) })
            layersOpacityBox.addView(selectionRow)
            val selectionHistoryRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val selectionUndoBtn = Studio.chip(this@MainActivity, "Undo selection", false, 30) {
                if (!editor.undoSelection()) Studio.toast(this@MainActivity, "No selection undo")
            }
            val selectionRedoBtn = Studio.chip(this@MainActivity, "Redo selection", false, 30) {
                if (!editor.redoSelection()) Studio.toast(this@MainActivity, "No selection redo")
            }
            selectionHistoryRow.addView(selectionUndoBtn, LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginEnd = dp(5) })
            selectionHistoryRow.addView(selectionRedoBtn, LinearLayout.LayoutParams(0, dp(30), 1f))
            layersOpacityBox.addView(selectionHistoryRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(5) })
            val selectionActions = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val restrictionBtn = Studio.chip(this@MainActivity, "Restrict: Off", false, 32) {
                val enabled = !editor.isSelectionRestrictionEnabled()
                editor.setSelectionRestrictionEnabled(enabled)
                restrictionBtnRef.text = if (enabled) "Restrict: On" else "Restrict: Off"
                Studio.styleChip(restrictionBtnRef, enabled)
            }
            restrictionBtnRef = restrictionBtn
            val invertBtn = Studio.chip(this@MainActivity, "Invert", false, 32) { editor.invertSelectionLayer() }
            val clearBtn = Studio.chip(this@MainActivity, "Clear", false, 32) {
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("Clear selection?")
                    .setMessage("This clears only the selection mask, not your artwork.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Clear") { _, _ -> editor.clearSelectionLayer() }
                    .show()
            }
            selectionActions.addView(restrictionBtn, LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(5) })
            selectionActions.addView(invertBtn, LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(5) })
            selectionActions.addView(clearBtn, LinearLayout.LayoutParams(0, dp(32), 1f))
            layersOpacityBox.addView(selectionActions, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(5); bottomMargin = dp(5) })

