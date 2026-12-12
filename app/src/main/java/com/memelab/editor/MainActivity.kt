package com.memelab.editor

import com.memelab.editor.ui.Studio

import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import android.app.AlertDialog
import android.app.Dialog
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.net.Uri
import java.io.File
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.content.ClipData
import android.widget.Button
import android.widget.ImageView
import android.widget.GridLayout
import android.widget.EditText
import android.widget.ScrollView
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.PopupWindow
import android.widget.RadioButton
import android.widget.RadioGroup
import androidx.compose.ui.platform.ComposeView
import androidx.activity.compose.setContent
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.toArgb
import android.widget.FrameLayout
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.CheckBox
import org.json.JSONArray
import org.json.JSONObject
import com.memelab.editor.tools.SmudgeTexture
import com.memelab.editor.tools.SoftenBrushShape

class MainActivity : ComponentActivity() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            LayerTreeRenderer.trimMemory()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        LayerTreeRenderer.trimMemory()
    }
    private lateinit var canvas: MemeCanvasView
    private lateinit var composeEditorState: EditorViewModel
    private lateinit var canvasEditorBridge: CanvasEditorBridge
    private var composeMaterialPreset: MaterialPreset? = null
    private var composeMaterialItem: MaterialItem? = null
    private var composeMaterialPreviewBitmap: Bitmap? = null
    private var composeMaterialPreviewStarted: Boolean = false
    private var composeEyedropperPreviousTool: String = "brush"
    private lateinit var sizeLabel: TextView
    private lateinit var strengthLabel: TextView
    private lateinit var undoButton: UndoRedoToolbarButton
    private lateinit var redoButton: UndoRedoToolbarButton
    private lateinit var viewMenuButton: ViewMenuButton
    private lateinit var selectionAreaButton: SelectionAreaButton
    private lateinit var stabilizerButton: StabilizerButton
    private lateinit var shapeToolButton: ShapeToolButton
    private lateinit var rulerToolButton: RulerToolButton
    private lateinit var materialToolButton: MaterialToolButton
    private lateinit var brushEraserToggleButton: BrushEraserToggleButton
    private lateinit var toolSelectorButton: ToolSelectorButton
    private lateinit var toolPropertiesButton: ToolPropertiesButton
    private lateinit var colorSwatchButton: ColorSwatchButton
    private lateinit var rulerGuideOverlay: RulerGuideOverlay
    private lateinit var canvasFrame: FrameLayout
    private lateinit var rootLayout: LinearLayout
    private lateinit var topToolbar: LinearLayout
    private lateinit var drawingToolbar: LinearLayout
    private var editorTitleView: TextView? = null
    private lateinit var fullscreenButton: FullscreenButton
    private lateinit var layerButton: LayerButton
    private lateinit var backMenuButton: BackMenuButton
    private var backMenuModal: BackMenuModal? = null
    private var isBackMenuOpen: Boolean = false
    private var hasUnsavedChanges: Boolean = false
    private var isLoadingGalleryProject: Boolean = false
    private lateinit var autosaveManager: ProjectAutosaveManager
    /** Set when the editor was opened from My Gallery; the project is saved back to the gallery automatically. */
    private var galleryProjectId: String? = null
    private var galleryStore: GalleryStore? = null
    private var layerWindowPopover: LayerWindowPopover? = null
    private var isLayerWindowOpen: Boolean = false
    private lateinit var exitFullscreenButton: ExitFullscreenFloatingButton
    private var isFullscreen: Boolean = false
    private val preFullscreenVisibility = LinkedHashMap<View, Int>()
    private lateinit var gridOverlay: GridOverlayView
    private var referenceWindow: ReferenceWindow? = null
    private val viewSettings = ViewSettingsState()
    private var viewMenuPopup: PopupWindow? = null
    private lateinit var workspaceStore: WorkspaceBackgroundStore
    private var selectionAreaPopup: PopupWindow? = null
    private var stabilizerPopup: PopupWindow? = null
    private var shapeToolPopup: PopupWindow? = null
    private var rulerToolPopup: PopupWindow? = null
    private val brushEraserState = BrushEraserState()
    private val toolSelectorState = ToolSelectorState()
    private var toolSelectPopover: ToolSelectPopover? = null
    private var toolPropertiesPopup: PopupWindow? = null
    private var colorWindowPopup: PopupWindow? = null
    private var previousColor: Int = Color.BLACK
    private val paletteColors = mutableListOf(Color.BLACK, Color.WHITE, Color.RED, Color.rgb(255, 152, 0), Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.rgb(121, 85, 72), Color.GRAY)
    private var isEyedropperActive = false
    private val toolPropertiesState = ToolPropertiesState()
    private val stabilizerState = StabilizerState()
    private val shapeToolState = ShapeToolState()
    private val rulerState = RulerState()
    private val selectionState = SelectionState()
    private var selectionOverlayShown = true
    private var selectionRestrictionOn = false
    private var mainToolbarExpanded = true
    private var selectedBrushStyle = BrushStyle.PEN
    private val brushPresetPrefs by lazy { getSharedPreferences("ava_brush_presets_v1", MODE_PRIVATE) }
    private var pendingBrushPresetExport: String? = null
    private var pendingColorLibraryExport: String? = null
    /** Frame currently loaded into the main canvas for layer-by-layer editing. */

    private fun showSelectionModeDialog(onChanged: () -> Unit) {
        val modes = arrayOf("Set — replace current selection", "Add — combine with current selection", "Subtract — remove from current selection")
        val selected = when (canvas.selectionMode) {
            SelectionMode.SET -> 0
            SelectionMode.ADD -> 1
            SelectionMode.SUBTRACT -> 2
        }
        buildIbisAlertDialog()
            .setTitle("Lasso Selection Mode")
            .setSingleChoiceItems(modes, selected) { dialog, which ->
                canvas.setSelectionMode(when (which) {
                    1 -> SelectionMode.ADD
                    2 -> SelectionMode.SUBTRACT
                    else -> SelectionMode.SET
                })
                onChanged()
                dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Uses the matching native dialog style for the selected editor appearance. */
    private fun buildIbisAlertDialog(): AlertDialog.Builder {
        val dialogTheme = AppUiTheme.alertDialogStyle()
        return AlertDialog.Builder(android.view.ContextThemeWrapper(this, dialogTheme))
    }

    /** Applies theme tokens and inset floating chrome while preserving control order and listeners. */
    private fun applyEditorChromeTheme(theme: Int) {
        if (!::rootLayout.isInitialized) return
        val classic = theme == AppUiTheme.CLASSIC_IBIS
        val obsidian = theme == AppUiTheme.OBSIDIAN_STUDIO
        val tokens = AppUiThemePalette.activeTheme.colors
        rootLayout.setBackgroundColor(tokens.workspace.toArgb())
        if (::topToolbar.isInitialized) {
            if (classic) {
                topToolbar.setBackgroundColor(Color.rgb(245, 245, 245))
                topToolbar.setPadding(dp(12), dp(4), dp(10), dp(4))
                topToolbar.layoutParams = (topToolbar.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(-1, -2)).apply {
                    width = -1; height = -2; leftMargin = 0; rightMargin = 0; topMargin = 0
                }
            } else {
                topToolbar.background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(tokens.rail.toArgb())
                    cornerRadius = dp(if (obsidian) 18 else 16).toFloat()
                    setStroke(dp(1), tokens.hairline.toArgb())
                }
                topToolbar.layoutParams = (topToolbar.layoutParams as? LinearLayout.LayoutParams ?: LinearLayout.LayoutParams(-1, -2)).apply {
                    width = -1; height = dp(58); leftMargin = dp(if (obsidian) 12 else 10); rightMargin = dp(if (obsidian) 12 else 10); topMargin = dp(6)
                }
                topToolbar.setPadding(dp(10), dp(4), dp(10), dp(4))
                topToolbar.elevation = 0f
            }
            topToolbar.requestLayout()
        }
        if (::drawingToolbar.isInitialized) {
            drawingToolbar.setBackgroundColor(if (classic) Color.rgb(35, 35, 39) else tokens.rail.toArgb())
        }
        editorTitleView?.setTextColor(if (!classic) 0xFFF0F3F7.toInt() else Color.rgb(45, 45, 45))
    }

    /** Changes only Android status/navigation bar appearance; editor geometry and input remain untouched. */
    private fun applyAppUiSystemBars(theme: Int) {
        val classic = theme == AppUiTheme.CLASSIC_IBIS
        val tokens = AppUiThemePalette.activeTheme.colors
        window.statusBarColor = if (classic) getColor(R.color.studio_canvas) else tokens.rail.toArgb()
        window.navigationBarColor = if (classic) getColor(R.color.studio_panel) else tokens.rail.toArgb()
        var flags = window.decorView.systemUiVisibility
        val lightFlags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
        flags = if (!classic) flags and lightFlags.inv() else flags or lightFlags
        window.decorView.systemUiVisibility = flags
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val savedUiTheme = getSharedPreferences("ava_ui_v1", MODE_PRIVATE).getInt("app_ui_theme", AppUiTheme.CLASSIC_IBIS)
            .coerceIn(AppUiTheme.CLASSIC_IBIS, AppUiTheme.OBSIDIAN_STUDIO)
        AppUiThemePalette.selected = savedUiTheme
        applyAppUiSystemBars(savedUiTheme)
        galleryProjectId = intent?.getStringExtra(GalleryStore.EXTRA_ID)
        if (galleryProjectId != null) galleryStore = GalleryStore.shared(this)
        // Crash-recovery copies are kept per gallery project so one project can never overwrite another.
        autosaveManager = ProjectAutosaveManager(galleryProjectId?.let { File(filesDir, "gallery_recovery/$it") } ?: File(filesDir, "ava_autosave"))

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(176, 176, 176))
        }

        // Top editor bar: Undo/Redo sit at the far left, followed by the project title.
        topToolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(4), dp(10), dp(4))
            setBackgroundColor(Color.rgb(245, 245, 245))
        }
        undoButton = UndoRedoToolbarButton(this, undo = true).apply {
            setOnClickListener { if (canvas.canUndo) canvas.undo() }
        }
        redoButton = UndoRedoToolbarButton(this, undo = false).apply {
            setOnClickListener { if (canvas.canRedo) canvas.redo() }
        }
        topToolbar.addView(undoButton, LinearLayout.LayoutParams(dp(40), dp(40)))
        topToolbar.addView(redoButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply { leftMargin = dp(6) })
        val title = TextView(this).apply {
            text = "Ava"
            textSize = 20f
            setTextColor(Color.rgb(45, 45, 45))
            gravity = Gravity.CENTER_VERTICAL
        }
        editorTitleView = title
        topToolbar.addView(title, LinearLayout.LayoutParams(0, dp(48), 1f))
        viewMenuButton = ViewMenuButton(this).apply { contentDescription = "View menu"; setOnClickListener { toggleViewMenu() } }
        topToolbar.addView(viewMenuButton, LinearLayout.LayoutParams(dp(36), dp(36)).apply { leftMargin = dp(2) })
        selectionAreaButton = SelectionAreaButton(this).apply { contentDescription = "Selection Area"; setOnClickListener { toggleSelectionArea() } }
        topToolbar.addView(selectionAreaButton, LinearLayout.LayoutParams(dp(36), dp(36)).apply { leftMargin = dp(2) })
        stabilizerButton = StabilizerButton(this).apply { contentDescription = "Stabilizer"; setOnClickListener { toggleStabilizer() } }
        topToolbar.addView(stabilizerButton, LinearLayout.LayoutParams(dp(36), dp(36)).apply { leftMargin = dp(2) })
        shapeToolButton = ShapeToolButton(this).apply { contentDescription = "Shape Tool"; setOnClickListener { toggleShapeTool() } }
        topToolbar.addView(shapeToolButton, LinearLayout.LayoutParams(dp(36), dp(36)).apply { leftMargin = dp(2) })
        rulerToolButton = RulerToolButton(this).apply { contentDescription = "Ruler"; setOnClickListener { toggleRulerTool() } }
        topToolbar.addView(rulerToolButton, LinearLayout.LayoutParams(dp(36), dp(36)).apply { leftMargin = dp(2) })
        materialToolButton = MaterialToolButton(this).apply { contentDescription = "Material Tool"; setOnClickListener { toggleMaterialBrowser() } }
        topToolbar.addView(materialToolButton, LinearLayout.LayoutParams(dp(36), dp(36)).apply { leftMargin = dp(2) })
        rootLayout.addView(topToolbar)

        canvas = MemeCanvasView(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            onEyedropperLayerIdentified = { _, layerName ->
                Toast.makeText(this@MainActivity, "Selected layer: $layerName", Toast.LENGTH_SHORT).show()
            }
            onColorPicked = { color ->
                if (::composeEditorState.isInitialized) composeEditorState.update { it.copy(previousColor = it.activeColor, activeColor = androidx.compose.ui.graphics.Color(color), isEyedropperActive = false, activeTool = composeEyedropperPreviousTool, openPopover = null) }
                if (::colorSwatchButton.isInitialized) colorSwatchButton.setColor(color)
                if (isEyedropperActive) {
                    isEyedropperActive = false
                    colorWindowPopup?.dismiss(); colorWindowPopup = null
                    if (::colorSwatchButton.isInitialized) colorSwatchButton.setOpened(false)
                }
                val hex = String.format("#%06X", 0xFFFFFF and color)
                val rgb = "RGB ${Color.red(color)}, ${Color.green(color)}, ${Color.blue(color)}"
                Toast.makeText(this@MainActivity, "$hex  ·  $rgb", Toast.LENGTH_SHORT).show()
            }
        }
        canvas.onToolStateChanged = { runOnUiThread {
            syncBrushEraserState(); syncToolSelectorState()
            if (::composeEditorState.isInitialized) composeEditorState.update { it.copy(activeTool = when {
                canvas.activeTool == CanvasTool.FILL || canvas.activeTool == CanvasTool.SURROUNDING_FILL || canvas.activeTool == CanvasTool.SURROUNDING_ERASER -> "bucket"
                canvas.eraserEnabled -> "eraser"
                canvas.activeTool == CanvasTool.SMUDGE -> "smudge"
                canvas.activeTool == CanvasTool.SOFTEN -> "blur"
                canvas.activeTool == CanvasTool.FILL -> "bucket"
                canvas.activeTool == CanvasTool.MAGIC_WAND -> "magic_wand"
                canvas.activeTool == CanvasTool.SELECT_BY_COLOR -> "select_by_color"
                canvas.activeTool == CanvasTool.LASSO -> "lasso"
                canvas.activeTool == CanvasTool.EYEDROPPER -> "eyedropper"
                canvas.activeTool == CanvasTool.FRAME_DIVIDER -> "frame_divider"
                canvas.activeTool == CanvasTool.VECTOR_PEN -> "vector_pen"
                canvas.activeTool == CanvasTool.VECTOR_ERASER -> "vector_eraser"
                canvas.activeTool == CanvasTool.VECTOR_SELECT -> "vector_select"
                else -> "brush"
            }) }
        } }
        canvas.onColorChanged = { colorInt -> runOnUiThread {
            if (::composeEditorState.isInitialized) {
                val color = androidx.compose.ui.graphics.Color(colorInt)
                composeEditorState.update { current ->
                    if (current.activeColor == color) current else current.copy(previousColor = current.activeColor, activeColor = color, recentColors = (listOf(color) + current.recentColors.filterNot { it == color }).take(12))
                }
            }
        } }
        stabilizerState.syncToCanvas(canvas)
        canvas.shapeToolState = shapeToolState
        canvas.rulerState = rulerState
        canvas.onViewportChanged = { if (::gridOverlay.isInitialized) { gridOverlay.rotation = canvas.viewportRotation; gridOverlay.invalidate() }; if (::rulerGuideOverlay.isInitialized) { rulerGuideOverlay.rotation = canvas.viewportRotation; rulerGuideOverlay.invalidate() } }
        canvas.onViewportRotationChanged = { degrees, active -> runOnUiThread {
            if (::composeEditorState.isInitialized) {
                composeEditorState.update { it.copy(viewportRotationDegrees = degrees, isRotatingViewport = active) }
            }
        } }
        syncStabilizerButton()
        syncShapeToolButton()
        canvas.onSelectionStateChanged = { runOnUiThread { syncSelectionState() } }
        canvas.onLayersInitialized = { runOnUiThread { refreshComposeLayers() } }
        canvas.onHistoryChanged = { canUndo, canRedo ->
            runOnUiThread {
                if (!isLoadingGalleryProject) {
                    hasUnsavedChanges = true
                    scheduleProjectAutosave()
                }
                undoButton.setHistoryEnabled(canUndo)
                redoButton.setHistoryEnabled(canRedo)
                if (::composeEditorState.isInitialized) { composeEditorState.update { it.copy(canUndo = canUndo, canRedo = canRedo, hasUnsavedChanges = true) }; refreshComposeLayers() }
            }
        }
        undoButton.setHistoryEnabled(canvas.canUndo)
        redoButton.setHistoryEnabled(canvas.canRedo)
        loadBrushProfile(selectedBrushStyle)
        syncBrushEraserState()
        syncToolSelectorState()
        canvasFrame = FrameLayout(this).apply { setBackgroundColor(Color.TRANSPARENT) }
        canvasFrame.addView(canvas, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        gridOverlay = GridOverlayView(this, canvas, viewSettings)
        canvasFrame.addView(gridOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        rulerGuideOverlay = RulerGuideOverlay(this, rulerState, canvas)
        canvasFrame.addView(rulerGuideOverlay, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        rulerGuideOverlay.elevation = dp(4).toFloat()
        exitFullscreenButton = ExitFullscreenFloatingButton(this).apply {
            visibility = View.GONE
            setOnClickListener { exitFullscreen() }
        }
        canvasFrame.addView(exitFullscreenButton, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, dp(16), dp(16))
        })
        rootLayout.addView(canvasFrame, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ).apply { setMargins(dp(12), dp(8), dp(12), dp(8)) })
        canvas.elevation = dp(3).toFloat()

        val tools = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(6, 8, 6, 4)
        }
        fun toolButton(label: String, tool: CanvasTool) {
            tools.addView(Button(this).apply {
                text = label
                setOnClickListener { canvas.activeTool = tool }
            }, LinearLayout.LayoutParams(0, 48, 1f))
        }
        toolButton("Brush", CanvasTool.BRUSH)
        tools.addView(Button(this).apply { text = "Eraser"; setOnClickListener { showEraserSettings() } }, LinearLayout.LayoutParams(0, 48, 1f))
        tools.addView(Button(this).apply { text = "Smudge"; setOnClickListener { showSmudgeSettings() } }, LinearLayout.LayoutParams(0, 48, 1f))
        tools.addView(Button(this).apply { text = "Soften"; setOnClickListener { showSoftenSettings() } }, LinearLayout.LayoutParams(0, 48, 1f))
        toolButton("Fill", CanvasTool.FILL)
        rootLayout.addView(tools)

        val selectionTools = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(6, 2, 6, 2) }
        fun selectionButton(label: String, action: () -> Unit) {
            selectionTools.addView(Button(this).apply { text = label; setOnClickListener { action() } },
                LinearLayout.LayoutParams(0, 44, 1f))
        }
        selectionButton("Select") { canvas.setSelectionEraseMode(false) }
        selectionButton("Sel Erase") { canvas.setSelectionEraseMode(true) }
        selectionButton("Wand") { canvas.activeTool = CanvasTool.MAGIC_WAND; canvas.setSelectionEditing(false) }
        selectionButton("Lasso") { canvas.activeTool = CanvasTool.LASSO; canvas.setSelectionEditing(false) }
        val selectionModeButton = Button(this).apply {
            text = "Mode: ${canvas.getSelectionModeLabel()}"
            setOnClickListener { showSelectionModeDialog { text = "Mode: ${canvas.getSelectionModeLabel()}" } }
        }
        selectionTools.addView(selectionModeButton, LinearLayout.LayoutParams(0, 44, 1f))
        selectionButton("Invert") { canvas.invertSelectionLayer() }
        rootLayout.addView(selectionTools)

        val advancedSelectionTools = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(6, 0, 6, 2) }
        fun advancedSelectionButton(label: String, action: () -> Unit) {
            advancedSelectionTools.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { action() } }, LinearLayout.LayoutParams(0, 44, 1f))
        }
        advancedSelectionButton("Polygon") { canvas.cancelPolygonalLasso(); canvas.activeTool = CanvasTool.POLYGONAL_LASSO; canvas.setSelectionEditing(false); info("Tap to place corners. Tap the first point or double-tap to finish.") }
        advancedSelectionButton("Magnetic") { canvas.activeTool = CanvasTool.MAGNETIC_LASSO; canvas.setSelectionEditing(false) }
        advancedSelectionButton("By Color") {
            canvas.activeTool = CanvasTool.SELECT_BY_COLOR
            canvas.setSelectionEditing(false)
            composeEditorState.update { it.copy(activeTool = "select_by_color", openPopover = EditorPopover.TOOL_PROPERTIES) }
            canvasEditorBridge.publishTool()
        }
        advancedSelectionButton("Finish Poly") { if (!canvas.finishPolygonalLasso()) info("Place at least three polygon points first") }
        rootLayout.addView(advancedSelectionTools)

        val selectionActions = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(6, 0, 6, 2) }
        fun selectionAction(label: String, action: () -> Unit) {
            selectionActions.addView(Button(this).apply { text = label; setOnClickListener { action() } },
                LinearLayout.LayoutParams(0, 40, 1f))
        }
        selectionAction("Show/Hide") { canvas.setSelectionOverlayVisible(!selectionOverlayShown); selectionOverlayShown = !selectionOverlayShown }
        selectionAction("Restrict") { selectionRestrictionOn = !selectionRestrictionOn; canvas.setSelectionRestrictionEnabled(selectionRestrictionOn) }
        selectionAction("Clear Sel") {
            buildIbisAlertDialog().setTitle("Clear selection?")
                .setMessage("This clears the selection mask only. Artwork will not be changed.")
                .setNegativeButton("Cancel", null).setPositiveButton("Clear") { _, _ -> canvas.clearSelectionLayer() }.show()
        }
        selectionAction("Sel Undo") { canvas.undoSelection() }
        selectionAction("Sel Redo") { canvas.redoSelection() }
        selectionAction("All") { canvas.selectAll() }
        selectionAction("Deselect") { canvas.deselectAll() }
        selectionAction("Expand") { canvas.modifySelection(true, 3) }
        selectionAction("Shrink") { canvas.modifySelection(false, 3) }
        selectionAction("Feather") { canvas.featherSelection(5) }
        selectionAction("Float Sel") {
            if (!canvas.beginSelectionTransform()) info("Create a selection and unlock the active layer first")
            else info("Drag to move; use two fingers to scale, rotate and move")
        }
        selectionAction("Apply") { if (!canvas.confirmSelectionTransform()) info("No selection transform is active") }
        selectionAction("Cancel") { canvas.cancelSelectionTransform() }
        selectionAction("Clear Pixels") {
            buildIbisAlertDialog().setTitle("Clear selected pixels?")
                .setMessage("This erases pixels on the active artwork layer inside the selection.")
                .setNegativeButton("Cancel", null).setPositiveButton("Clear") { _, _ -> canvas.clearArtworkInsideSelection() }.show()
        }
        rootLayout.addView(selectionActions)
        rootLayout.addView(Button(this).apply {
            text = "Stage 21 Professional Rulers"; isAllCaps = false
            setOnClickListener { showStage21RulerSettings() }
        }, LinearLayout.LayoutParams(-1, 44))

        val selectionClipboardActions = LinearLayout(this).apply { gravity = Gravity.CENTER; setPadding(6, 0, 6, 2) }
        fun clipboardAction(label: String, action: () -> Unit) {
            selectionClipboardActions.addView(Button(this).apply { text = label; setOnClickListener { action() } },
                LinearLayout.LayoutParams(0, 40, 1f))
        }
        clipboardAction("Cut") { if (!canvas.cutSelection()) info("Create a selection on an unlocked layer first") }
        clipboardAction("Copy") { if (!canvas.copySelection()) info("Create a selection first") }
        clipboardAction("Paste") { if (!canvas.pasteSelection()) info("Copy or cut a selection first") else info("Drag to position; use two fingers to scale and rotate, then Apply") }
        rootLayout.addView(selectionClipboardActions)

        sizeLabel = settingLabel("Brush size: 36")
        rootLayout.addView(sizeLabel)
        rootLayout.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
            max = 198
            progress = 34
            setOnSeekBarChangeListener(simpleListener { value ->
                val size = value + 2
                sizeLabel.text = "Brush size: $size"
                canvas.brushSize = size.toFloat()
            })
        })

        strengthLabel = settingLabel("Strength: 60%")
        rootLayout.addView(strengthLabel)
        rootLayout.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
            max = 99
            progress = 59
            setOnSeekBarChangeListener(simpleListener { value ->
                val strength = value + 1
                strengthLabel.text = "Strength: $strength%"
                canvas.strength = strength
            })
        })

        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER }
        actions.addView(Button(this).apply {
            text = "Clear"
            setOnClickListener { canvas.clearCanvas() }
        })
        actions.addView(Button(this).apply {
            text = "Undo"
            setOnClickListener { canvas.undo() }
        })
        actions.addView(Button(this).apply {
            text = "Redo"
            setOnClickListener { canvas.redo() }
        })
        actions.addView(Button(this).apply { text = "Layers"; setOnClickListener { showLayerPanel() } })
        actions.addView(Button(this).apply { text = "Save .ava"; setOnClickListener { saveProjectPicker() } })
        actions.addView(Button(this).apply { text = "Open .ava"; setOnClickListener { openProjectPicker() } })
        actions.addView(Button(this).apply { text = "Import Photo"; setOnClickListener { importPhotoPicker() } })
        actions.addView(Button(this).apply {
            text = "Export"
            setOnClickListener {
                val composite = canvas.renderComposite()
                if (composite == null) {
                    android.widget.Toast.makeText(this@MainActivity, "Canvas is not ready", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    try {
                        ExportManager.exportPng(this@MainActivity, composite)
                        android.widget.Toast.makeText(this@MainActivity, "Saved to Pictures/AVA", android.widget.Toast.LENGTH_SHORT).show()
                    } catch (error: Exception) {
                        android.widget.Toast.makeText(this@MainActivity, "Export failed: ${error.message}", android.widget.Toast.LENGTH_LONG).show()
                    } finally {
                        composite.recycle()
                    }
                }
            }
        })
        rootLayout.addView(actions)

        // Compact, horizontally scrollable drawing toolbar inspired by ibis Paint X.
        drawingToolbar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(35, 35, 39))
            setPadding(4, 5, 4, 5)
        }
        val toolbarScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val toolbarRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        fun drawingAction(caption: String, action: () -> Unit) {
            toolbarRow.addView(Button(this).apply {
                text = caption; isAllCaps = false; textSize = 12f
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(dp(66), dp(44)).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
        brushEraserToggleButton = BrushEraserToggleButton(this).apply {
            setOnClickListener { toggleBrushEraser() }
        }
        toolbarRow.addView(brushEraserToggleButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            setMargins(dp(2), 0, dp(3), 0)
        })
        toolSelectorButton = ToolSelectorButton(this).apply { setOnClickListener { toggleToolSelect() } }
        toolbarRow.addView(toolSelectorButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply {
            setMargins(dp(1), 0, dp(4), 0)
        })
        syncToolSelectorState()
        toolPropertiesButton = ToolPropertiesButton(this).apply { setOnClickListener { toggleToolProperties() } }
        toolbarRow.addView(toolPropertiesButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(1), 0, dp(4), 0) })
        colorSwatchButton = ColorSwatchButton(this).apply {
            setColor(canvas.brushColor)
            setOnClickListener { toggleColorWindow() }
        }
        toolbarRow.addView(colorSwatchButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(1), 0, dp(4), 0) })
        fullscreenButton = FullscreenButton(this).apply { setOnClickListener { enterFullscreen() } }
        toolbarRow.addView(fullscreenButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(1), 0, dp(4), 0) })
        layerButton = LayerButton(this).apply {
            layerCount = canvas.layers.size
            setOnClickListener { toggleLayerWindow() }
        }
        toolbarRow.addView(layerButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(1), 0, dp(4), 0) })
        backMenuButton = BackMenuButton(this).apply { setOnClickListener { toggleBackMenu() } }
        toolbarRow.addView(backMenuButton, LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(1), 0, dp(4), 0) })
        drawingAction("Canvas") { showCanvasToolDialog() }
        drawingAction("Brush") { activateBrushTool() }
        drawingAction("Eraser") { activateEraserTool() }
        drawingAction("Smudge") { showSmudgeSettings() }
        drawingAction("Soften") { showSoftenSettings() }
        drawingAction("Fill") { canvas.activeTool = CanvasTool.FILL; canvas.eraserEnabled = false }
        drawingAction("Gradient Fill") { showProfessionalGradientFill() }
        drawingAction("Edit Gradient Layer") { showEditGradientLayer() }
        drawingAction("Gradient Canvas Handles") { startGradientCanvasHandleEditing() }
        drawingAction("Layers") { showLayerPanel() }
        val collapse = Button(this).apply {
            text = "⌄"; isAllCaps = false
            setOnClickListener { mainToolbarExpanded = !mainToolbarExpanded; toolbarScroll.visibility = if (mainToolbarExpanded) android.view.View.VISIBLE else android.view.View.GONE; text = if (mainToolbarExpanded) "⌄" else "⌃" }
        }
        toolbarRow.addView(collapse, LinearLayout.LayoutParams(dp(42), dp(44)))
        toolbarScroll.addView(toolbarRow)
        drawingToolbar.addView(toolbarScroll)
        rootLayout.addView(drawingToolbar)
        applyEditorChromeTheme(AppUiThemePalette.selected)
        // Compose owns the complete editor chrome; the existing Android canvas engine remains
        // hosted as an AndroidView so drawing, transforms, layers and history stay intact.
        rootLayout.removeView(canvasFrame)
        workspaceStore = WorkspaceBackgroundStore(this)
        val initialEditorState = EditorUiState(
            appUiTheme = savedUiTheme,
            workspaceColor = workspaceStore.load(WorkspacePresets.DEFAULT),
            activeTool = when { canvas.eraserEnabled -> "eraser"; canvas.activeTool == CanvasTool.SMUDGE -> "smudge"; canvas.activeTool == CanvasTool.SOFTEN -> "blur"; canvas.activeTool == CanvasTool.FILL -> "bucket"; canvas.activeTool == CanvasTool.MAGIC_WAND -> "magic_wand"; canvas.activeTool == CanvasTool.SELECT_BY_COLOR -> "select_by_color"; canvas.activeTool == CanvasTool.LASSO -> "lasso"; canvas.activeTool == CanvasTool.EYEDROPPER -> "eyedropper"; canvas.activeTool == CanvasTool.FRAME_DIVIDER -> "frame_divider"; canvas.activeTool == CanvasTool.VECTOR_PEN -> "vector_pen"; canvas.activeTool == CanvasTool.VECTOR_ERASER -> "vector_eraser"; canvas.activeTool == CanvasTool.VECTOR_SELECT -> "vector_select"; else -> "brush" },
            activeColor = androidx.compose.ui.graphics.Color(canvas.brushColor),
            previousColor = androidx.compose.ui.graphics.Color(canvas.brushColor),
            layers = canvas.layers.mapIndexed { index, layer -> LayerItem(
                id = layer.stableId, name = layer.name, visible = layer.visible,
                opacity = layer.opacity, blendMode = layer.uiBlendName(),
                alphaLocked = layer.alphaLocked, locked = layer.locked,
                rasterizable = layer is ImageLayer || !layer.transform.isIdentity
            ) },
            activeLayerId = canvas.layers.getOrNull(canvas.activeLayerIndex)?.stableId ?: "",
            canUndo = canvas.canUndo, canRedo = canvas.canRedo,
            undoDescription = canvas.undoDescription, redoDescription = canvas.redoDescription,
            gridEnabled = viewSettings.isGridVisible,
            hasUnsavedChanges = hasUnsavedChanges
        )
        composeEditorState = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = EditorViewModel(initialEditorState) as T
        })[EditorViewModel::class.java]
        canvasEditorBridge = CanvasEditorBridge(canvas, composeEditorState).also { it.attach() }
        canvas.onTransformRotationChanged = { degrees, active ->
            canvasEditorBridge.publishTransformRotation(degrees, active)
        }
        AvaIconStyle.style = getSharedPreferences("ava_ui_v1", MODE_PRIVATE).getInt("icon_style", AvaIconStyle.LINE).coerceIn(0, 3)
        val shellCallbacks = EditorShellCallbacks(
            undo = { if (canvas.canUndo) canvas.undo() },
            redo = { if (canvas.canRedo) canvas.redo() },
            setTool = { name ->
                if (canvas.isGestureTransformActive() && name != "transform") {
                    canvas.confirmGestureTransform()
                    composeEditorState.endTransformRotation()
                }
                val mapped = when (name) {
                    "brush", "eraser" -> CanvasTool.BRUSH
                    "smudge" -> CanvasTool.SMUDGE
                    "blur" -> CanvasTool.SOFTEN
                    "bucket" -> CanvasTool.FILL
                    "magic_wand" -> CanvasTool.MAGIC_WAND
                    "select_by_color" -> CanvasTool.SELECT_BY_COLOR
                    "lasso" -> CanvasTool.LASSO
                    "eyedropper" -> CanvasTool.EYEDROPPER
                    "frame_divider" -> CanvasTool.FRAME_DIVIDER
                    "shape" -> CanvasTool.VECTOR_SHAPE
                    "vector_pen" -> CanvasTool.VECTOR_PEN
                    "vector_eraser" -> CanvasTool.VECTOR_ERASER
                    "vector_select", "transform", "vector_vertex_edit" -> CanvasTool.VECTOR_SELECT
                    else -> null
                }
                if (mapped == null) {
                    Toast.makeText(this, "${name.replace('_', ' ')} is not connected yet", Toast.LENGTH_SHORT).show()
                    canvasEditorBridge.publishTool()
                } else {
                    if (name == "eyedropper") { composeEyedropperPreviousTool = composeEditorState.state.activeTool; canvas.eyedropperReturnTool = canvas.activeTool; canvas.eyedropperReturnEraserEnabled = canvas.eraserEnabled }
                    canvas.eraserEnabled = name == "eraser"
                    canvas.activeTool = mapped
                    if (name == "vector_pen" && canvas.vectorDocument.activeLayer() == null) canvas.addVectorLayer()
                    if (name == "vector_pen") canvas.vectorVertexEdit = false
                    if (name == "transform") {
                        canvas.beginGestureTransform()
                        composeEditorState.update { it.copy(transformRotationDegrees = canvas.getActiveTransformValues()[3], isRotatingTransform = false) }
                    }
                    canvasEditorBridge.publishTool()
                    if (name == "eraser") composeEditorState.update { it.copy(activeTool = "eraser", openPopover = EditorPopover.TOOL_PROPERTIES) }
                    if (name == "vector_eraser") composeEditorState.update { it.copy(activeTool = "vector_eraser", openPopover = EditorPopover.TOOL_PROPERTIES) }
                    if (name == "vector_select") { canvas.vectorVertexEdit = false; composeEditorState.update { it.copy(activeTool = "vector_select", openPopover = EditorPopover.TOOL_PROPERTIES) } }
                    if (name == "vector_vertex_edit") { canvas.vectorVertexEdit = true; composeEditorState.update { it.copy(activeTool = "vector_vertex_edit", openPopover = EditorPopover.TOOL_PROPERTIES) } }
                }
            },
            vectorToolAccess = createVectorToolAccess(),
            toggleVectorMultiSelect = { canvas.vectorMultiSelect = !canvas.vectorMultiSelect; canvas.invalidate(); info(if (canvas.vectorMultiSelect) "Multi-select enabled." else "Multi-select disabled.") },
            toggleVectorVertexEdit = { canvas.vectorVertexEdit = !canvas.vectorVertexEdit; canvas.invalidate(); info(if (canvas.vectorVertexEdit) "Vertex editing enabled." else "Vertex editing disabled.") },
            selectAllVectors = { canvas.selectAllVectorObjects(); canvas.invalidate(); info("All visible vector objects selected.") },
            deleteSelectedVectors = { if (!canvas.deleteSelectedVectorObjects()) info("Select a vector object first.") else info("Selected vector objects deleted."); canvas.invalidate() },
            setColor = { color -> canvas.brushColor = color.toArgb() },
            eyedropper = { composeEyedropperPreviousTool = composeEditorState.state.activeTool; canvas.eyedropperReturnTool = canvas.activeTool; canvas.eyedropperReturnEraserEnabled = canvas.eraserEnabled; composeEditorState.update { it.copy(isEyedropperActive = true, openPopover = null) }; canvas.activeTool = CanvasTool.EYEDROPPER },
            addLayer = { canvas.addPaintLayerAbove(canvas.activeLayerIndex); refreshComposeLayers() },
            deleteLayer = { canvas.deleteLayer(canvas.activeLayerIndex); refreshComposeLayers() },
            duplicateLayer = { canvas.duplicateLayer(canvas.activeLayerIndex); refreshComposeLayers() },
            mergeDown = { if (canvas.mergeActiveLayerDown()) info("Layers merged successfully.") else info(canvas.lastLayerOperationError.ifBlank { "Merge Down could not be completed." }); refreshComposeLayers() },
            clearLayer = { canvas.clearActiveLayer(); refreshComposeLayers() },
            invertLayer = { if (!canvas.invertActiveLayerColors()) info("Cannot invert this layer while it is locked or unsupported"); refreshComposeLayers() },
            selectLayer = { id -> canvasEditorBridge.layerIndex(id).takeIf { it >= 0 }?.let { index ->
                canvas.selectLayer(index)
                if (composeEditorState.state.activeTool == "transform") {
                    canvas.beginGestureTransform()
                    composeEditorState.update { it.copy(transformRotationDegrees = canvas.getActiveTransformValues()[3]) }
                }
                refreshComposeLayers()
            } },
            layerVisibility = { id -> canvasEditorBridge.layerIndex(id).takeIf { it >= 0 }?.let { i -> canvas.setLayerVisibility(i, !(canvas.layers.getOrNull(i)?.visible ?: true)) }; refreshComposeLayers() },
            setLayerOpacity = { value -> canvas.setLayerOpacity(canvas.activeLayerIndex, value); refreshComposeLayers() },
            setLayerBlendMode = { mode -> canvas.setLayerBlendMode(canvas.activeLayerIndex, runCatching { LayerBlendMode.valueOf(mode.uppercase()) }.getOrDefault(LayerBlendMode.NORMAL)); refreshComposeLayers() },
            setLayerScreenTone = { label -> canvas.setLayerScreenTone(canvas.activeLayerIndex, ScreenTone.fromLabel(label) ?: ScreenTone.NONE); refreshComposeLayers() },
            toggleLayerAlphaLock = { canvas.toggleAlphaLock(canvas.activeLayerIndex); refreshComposeLayers() },
            moveLayer = { id, direction -> canvasEditorBridge.layerIndex(id).takeIf { it >= 0 }?.let { canvas.moveLayer(it, direction); refreshComposeLayers() } },
            exportPng = { onExportPng() }, exportTransparentPng = { onExportTransparentPng() }, exportJpg = { onExportJpg() },
            saveProject = { saveProjectPicker() }, openProject = { openProjectPicker() }, importImage = { importPhotoPicker() },
            backToGallery = { requestBackToGallery() },
            flipHorizontal = { canvas.flipActiveLayer(true) },
            resetView = { canvas.resetViewport() },
            rotateViewBy = { degrees -> canvas.rotateViewportBy(degrees) },
            resetViewRotation = {
                // Level the view AND the selected photo/layer in one tap.
                canvas.resetViewportRotation()
                if (!composeMaterialPreviewStarted && canvas.resetActiveLayerRotation()) {
                    composeEditorState.update { it.copy(transformRotationDegrees = 0f, isRotatingTransform = false) }
                }
            },
            toggleGrid = { enabled -> viewSettings.isGridVisible = enabled; gridOverlay.invalidate() },
            setTransformRotation = { degrees ->
                if (composeMaterialPreviewStarted) {
                    val st = composeEditorState.state
                    canvas.setMaterialPreviewTransform(st.materialScale, degrees, st.materialOpacity)
                } else canvas.setActiveLayerRotationDegrees(degrees)
            },
            finishTransformRotation = { if (!composeMaterialPreviewStarted) canvas.finishActiveLayerRotationEdit() },
            beginHistoryTransaction = { label -> canvas.beginHistoryTransaction(label) },
            endHistoryTransaction = { canvas.endHistoryTransaction() },
            selectMaterialPreset = { materialId -> startComposeMaterialSelection(materialId) },
            updateMaterialPlacement = { scale, rotation, opacity -> updateComposeMaterialPlacement(scale, rotation, opacity) },
            importMaterial = { openComposeMaterialImportPicker() },
            confirmMaterial = { confirmComposeMaterialPreview() },
            cancelMaterial = { cancelComposeMaterialPreview() },
            getToolSize = { composeToolSize() },
            getToolSizeMax = { if (canvas.activeTool == CanvasTool.SMUDGE || canvas.activeTool == CanvasTool.SOFTEN) 200f else 300f },
            setToolSize = { value -> setComposeToolSize(value) },
            getToolOpacity = { composeToolOpacity() },
            setToolOpacity = { value -> setComposeToolOpacity(value) },
            getBrushBlur = { (100 - canvas.brushHardness).coerceIn(0, 100) },
            setBrushBlur = { value -> canvas.brushBlurDegree = value.coerceIn(0, 100); canvas.invalidate() },
            getBrushBlurShape = { canvas.brushBlurShape },
            setBrushBlurShape = { canvas.brushBlurShape = it; canvas.invalidate() },
            getBrushBlurStart = { canvas.brushBlurStart }, setBrushBlurStart = { canvas.brushBlurStart = it; canvas.invalidate() },
            getBrushBlurMiddle = { canvas.brushBlurMiddle }, setBrushBlurMiddle = { canvas.brushBlurMiddle = it; canvas.invalidate() },
            getBrushBlurEnd = { canvas.brushBlurEnd }, setBrushBlurEnd = { canvas.brushBlurEnd = it; canvas.invalidate() },
            getBrushBlurJitter = { canvas.brushBlurJitter }, setBrushBlurJitter = { canvas.brushBlurJitter = it; canvas.invalidate() },
            getBrushStyleName = { selectedBrushStyle.name },
            setBrushStyle = { name -> applyComposeBrushStyle(name) },
            openBrushLibrary = { showBrushLibrary(); canvasEditorBridge.publishTool() },
            bucketAccess = createBucketAccess(),
            eraserAccess = createEraserAccess(),
            smudgeAccess = createSmudgeAccess(),
            blurAccess = createBlurAccess(),
            magicWandAccess = createMagicWandAccess(),
            selectByColorAccess = createSelectByColorAccess(),
            healingCloneAccess = createHealingCloneAccess(),
            getBrushPresetSize = { name -> brushPresetSize(name) },
            getBrushFavorites = { (brushPresetPrefs.getStringSet("favorite_styles", emptySet()) ?: emptySet()).toSet() },
            toggleBrushFavorite = { name -> toggleBrushFavorite(name) },
            createBrushSettingsPanel = { createBrushSettingsPanel() },
            createToolPanel = { pop -> createComposeToolPanel(pop) },
            openToolSelect = { toggleToolSelect() },
            openLayerPanel = { showLayerPanel() },
            openTransformPanel = { showIbisTransformPanel() },
            transformUndo = { ibisTransformPanel?.undo() },
            transformRedo = { ibisTransformPanel?.redo() },
            whiteToTransparent = { keepColor ->
                if (canvas.whiteToTransparent(keepColor)) info("White removed from the layer")
                else info("Nothing to remove, or the layer is locked / alpha-locked")
                refreshComposeLayers()
            },
            selectLayerOpacity = {
                if (!canvas.selectOpaquePixelsFromActiveLayer()) info("The active layer has no visible pixels to select")
                syncSelectionState(); refreshComposeLayers()
            },
            renameLayer = { renameActiveLayer { refreshComposeLayers() } },
            toggleLayerLock = {
                canvas.layers.getOrNull(canvas.activeLayerIndex)?.let { canvas.setLayerLocked(canvas.activeLayerIndex, !it.locked) }
                refreshComposeLayers()
            },
            toggleSoloMode = {
                if (canvas.soloMode) canvas.endSoloMode() else canvas.startSoloMode()
                refreshComposeLayers()
            },
            rasterizeLayer = {
                if (!canvas.rasterizeActiveLayer()) info("Could not rasterize this layer")
                refreshComposeLayers()
            },
            saveLayerTransparentPng = { saveActiveLayerAsTransparentPng() },
            layerThumbnail = { id -> canvasEditorBridge.layerIndex(id).takeIf { it >= 0 }?.let { canvas.layerThumbnail(it, 64) } },
            expandSelection = { px -> if (px != 0) canvas.adjustSelectionBounds(px); syncSelectionState(); composeSelectionPanel?.refresh() },
            featherSelection = { radius -> canvas.featherSelection(radius); syncSelectionState(); composeSelectionPanel?.refresh() },
            createSelectionBorder = { width -> canvas.createSelectionBorder(width); syncSelectionState(); composeSelectionPanel?.refresh() },
            smoothSelection = { radius -> canvas.smoothSelection(radius); syncSelectionState(); composeSelectionPanel?.refresh() },
            toggleClipping = { canvas.toggleClipping(canvas.activeLayerIndex); refreshComposeLayers() },
            flipLayer = { horizontal -> canvas.flipActiveLayer(horizontal); refreshComposeLayers() },
            selectionAction = { which ->
                when (which) {
                    0 -> { selectionOverlayShown = !selectionOverlayShown; canvas.setSelectionOverlayVisible(selectionOverlayShown) }
                    1 -> canvas.invertSelectionLayer()
                    2 -> canvas.clearSelectionLayer()
                    3 -> canvas.undoSelection()
                    4 -> canvas.redoSelection()
                }
                refreshComposeLayers()
            },
            selectSelectionLayer = { canvas.setSelectionLayerActive(true); refreshComposeLayers() },
            canvasWidthPx = { canvas.width },
            addText = { spec ->
                val newTextLayer = canvas.addTextLayer(
                    spec.text, color = spec.color, textSize = spec.sizePx, fontFamily = spec.fontFamily,
                    bold = spec.bold, italic = spec.italic,
                    align = when (spec.align) { 1 -> android.graphics.Paint.Align.CENTER; 2 -> android.graphics.Paint.Align.RIGHT; else -> android.graphics.Paint.Align.LEFT },
                    outlineColor = if (spec.outline) spec.outlineColor else null, outlineWidth = if (spec.outline) spec.outlineWidth else 0f,
                    shadow = spec.shadow, lineSpacing = spec.lineSpacing
                )
                // Enter placement right away so the new text can be moved/rotated/resized before it is committed.
                canvas.beginGestureTransform()
                showTextPlacementControls(newTextLayer)
                refreshComposeLayers()
            },
            setWorkspaceColor = { argb -> workspaceStore.save(argb); composeEditorState.update { it.copy(workspaceColor = argb or 0xFF000000.toInt()) } },
            selectionExtra = { which ->
                when (which) {
                    0 -> canvas.selectAll()
                    1 -> if (!canvas.beginSelectionTransform()) info("Create a selection and unlock the active layer first") else info("Drag to move; use two fingers to scale, rotate and move")
                    2 -> buildIbisAlertDialog().setTitle("Clear selected pixels?")
                        .setMessage("This erases pixels on the active artwork layer inside the selection.")
                        .setNegativeButton("Cancel", null).setPositiveButton("Clear") { _, _ -> canvas.clearArtworkInsideSelection(); refreshComposeLayers() }.show()
                }
                refreshComposeLayers()
            },
            setPaperMode = { mode -> canvas.paperMode = mode; refreshComposeLayers() },
            pickTool = { id -> TOOLS_LIST.firstOrNull { it.id == id }?.let { handleToolSelection(it) } },
            setIconStyle = { index ->
                AvaIconStyle.style = index.coerceIn(0, 3)
                getSharedPreferences("ava_ui_v1", MODE_PRIVATE).edit().putInt("icon_style", AvaIconStyle.style).apply()
            },
            setAppUiTheme = { index ->
                val selectedTheme = index.coerceIn(AppUiTheme.CLASSIC_IBIS, AppUiTheme.OBSIDIAN_STUDIO)
                getSharedPreferences("ava_ui_v1", MODE_PRIVATE).edit().putInt("app_ui_theme", selectedTheme).apply()
                AppUiThemePalette.selected = selectedTheme
                if (::workspaceStore.isInitialized && !workspaceStore.hasSavedColor()) {
                    // Workspace color is independent of the UI theme; first-run default stays light gray.
                    if (::composeEditorState.isInitialized) composeEditorState.update { it.copy(workspaceColor = WorkspacePresets.DEFAULT) }
                }
                AppUiNativeTheme.refreshRegistered()
                applyEditorChromeTheme(selectedTheme)
                applyAppUiSystemBars(selectedTheme)
            },
            createCanvas = { w, h, background ->
                val store = galleryStore
                if (galleryProjectId != null && store != null) {
                    // Never replace a gallery artwork in place: save it, then open the new canvas as its own artwork.
                    if (saveGalleryProject()) {
                        val created = store.create(w, h, background)
                        startActivity(Intent(this, MainActivity::class.java)
                            .putExtra(GalleryStore.EXTRA_ID, created.id)
                            .putExtra(GalleryStore.EXTRA_MODE, GalleryStore.MODE_NEW))
                        finish()
                    } else {
                        Toast.makeText(this, "Couldn't save this artwork first. Check free storage.", Toast.LENGTH_LONG).show()
                    }
                } else {
                    canvas.createNewCanvas(w, h, background)
                    hasUnsavedChanges = false
                    refreshComposeLayers()
                    composeEditorState.update { it.copy(hasUnsavedChanges = false, canUndo = false, canRedo = false) }
                    Toast.makeText(this, "New canvas: $w × $h px", Toast.LENGTH_SHORT).show()
                }
            }
        )
        composeSetTool = shellCallbacks.setTool
        val composeRoot = ComposeView(this).apply {
            setContent {
                AvaEditorShell(composeEditorState, shellCallbacks, transformDock = {
                    AndroidView(factory = {
                        (transformDockFrame.parent as? ViewGroup)?.removeView(transformDockFrame)
                        transformDockFrame.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        transformDockFrame
                    }, modifier = Modifier.fillMaxSize())
                }) {
                    AndroidView(factory = {
                        // The frame was first assembled inside the legacy LinearLayout. Reset its
                        // old weighted (zero-height) params before Compose hosts it in the workspace.
                        canvasFrame.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        canvasFrame
                    }, modifier = Modifier.fillMaxSize())
                }
            }
        }
        setContentView(composeRoot)
        onBackPressedDispatcher.addCallback(this, transformBackCallback)
        installCanvasModeViewKeeper()
        galleryProjectId?.let {
            val requestedMode = intent?.getStringExtra(GalleryStore.EXTRA_MODE)
            // Backward compatibility: older gallery intents did not include a mode.
            val mode = requestedMode ?: if (galleryStore?.projectFile(it)?.exists() == true) GalleryStore.MODE_EDIT else GalleryStore.MODE_NEW
            openGalleryProject(it, mode)
        }
        // "Import Picture" from the gallery's New sheet: the new artwork is sized to the picture, then the picture is placed on it.
        intent?.getStringExtra(GalleryStore.EXTRA_IMPORT_URI)?.let { uriText ->
            intent.removeExtra(GalleryStore.EXTRA_IMPORT_URI)
            if (savedInstanceState == null) window.decorView.post { importPictureIntoNewProject(android.net.Uri.parse(uriText)) }
        }
    }

    private fun importPictureIntoNewProject(uri: android.net.Uri) {
        try {
            val photo = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: throw IllegalArgumentException("Could not read this picture")
            canvas.addImageLayerFitToCanvas(photo, "Photo ${photo.width}×${photo.height}")
            hasUnsavedChanges = true
            refreshComposeLayers()
            composeEditorState.update { it.copy(hasUnsavedChanges = true, canUndo = canvas.canUndo, canRedo = canvas.canRedo) }
        } catch (e: Exception) {
            Toast.makeText(this, e.message ?: "Could not import this picture", Toast.LENGTH_LONG).show()
        }
    }

    private fun scheduleProjectAutosave() {
        if (!::autosaveManager.isInitialized || !::canvas.isInitialized || !hasUnsavedChanges) return
        autosaveManager.schedule { canvas.createProjectSnapshot() }
    }


    private fun startComposeMaterialSelection(materialId: String) {
        val item = MaterialCatalog.load(this).firstOrNull { it.id == materialId } ?: return
        if (item.preset != null) {
            composeMaterialItem = null
            startComposeMaterialPreview(item.preset)
            return
        }
        if (item.sticker != null) {
            startComposeStickerPreview(item)
            return
        }
        if (canvas.isGestureTransformActive()) {
            canvas.confirmGestureTransform()
            composeEditorState.endTransformRotation()
        }
        try {
            composeMaterialPreset = null
            composeMaterialItem = item
            composeMaterialPreviewStarted = false
            val state = composeEditorState.state
            composeEditorState.update { it.copy(materialName = item.title, transformRotationDegrees = item.defaultAngle, materialRotation = item.defaultAngle, materialScale = 1f) }
            val factor = minOf(1f, 1200f / maxOf(canvas.documentWidth, canvas.documentHeight))
            val bitmap = item.render(this, (canvas.documentWidth * factor).toInt().coerceAtLeast(1),
                (canvas.documentHeight * factor).toInt().coerceAtLeast(1), (item.defaultTile(this) * factor).toInt().coerceIn(8, 512), item.defaultAngle, 100)
            canvas.beginMaterialPreview(bitmap, item.title)
            composeMaterialPreviewBitmap = bitmap
            composeMaterialPreviewStarted = true
            canvas.setMaterialPreviewTransform(1f, 0f, state.materialOpacity)
        } catch (error: Exception) {
            Toast.makeText(this, "Could not preview material: ${error.message}", Toast.LENGTH_SHORT).show()
        }
    }

    /** Neon stickers are single objects: drawn once, centred, then scaled/rotated like an image layer. */
    private fun startComposeStickerPreview(item: MaterialItem) {
        val spec = item.sticker ?: return
        if (canvas.isGestureTransformActive()) {
            canvas.confirmGestureTransform()
            composeEditorState.endTransformRotation()
        }
        try {
            composeMaterialPreset = null
            composeMaterialItem = item
            composeMaterialPreviewStarted = false
            val state = composeEditorState.state
            val startScale = 0.5f
            composeEditorState.update { it.copy(materialName = item.title, transformRotationDegrees = 0f, materialRotation = 0f, materialScale = startScale) }
            val side = minOf(1200, maxOf(canvas.documentWidth, canvas.documentHeight))
            val bitmap = NeonStickerGenerator.render(spec, side)
            canvas.beginMaterialPreview(bitmap, item.title, fitInside = true)
            composeMaterialPreviewBitmap = bitmap
            composeMaterialPreviewStarted = true
            canvas.setMaterialPreviewTransform(startScale, 0f, state.materialOpacity)
        } catch (error: Exception) {
            Toast.makeText(this, "Could not preview sticker: ${error.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startComposeMaterialPreview(preset: MaterialPreset?) {
        if (preset == null) return
        if (canvas.isGestureTransformActive()) {
            canvas.confirmGestureTransform()
            composeEditorState.endTransformRotation()
        }
        composeMaterialPreset = preset
        composeMaterialItem = null
        composeMaterialPreviewStarted = false
        val state = composeEditorState.state
        composeEditorState.update { it.copy(materialName = preset.title, transformRotationDegrees = preset.defaultAngle, materialRotation = preset.defaultAngle, materialScale = 1f) }
        renderComposeMaterialPreview(1f, preset.defaultAngle, state.materialOpacity)
        scheduleHiResMaterialPreview(1f, preset.defaultAngle, state.materialOpacity)
    }

    // While a slider is being dragged the preview is rendered small (fast). Once input pauses it is re-rendered at the
    // artwork's full resolution, so what you see is exactly what Confirm produces (no "sharper after Confirm" surprise).
    private val materialHiResHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var materialHiResJob: Runnable? = null
    private fun scheduleHiResMaterialPreview(scale: Float, rotation: Float, opacity: Float) {
        materialHiResJob?.let { materialHiResHandler.removeCallbacks(it) }
        val job = Runnable {
            materialHiResJob = null
            if (composeMaterialPreviewStarted && composeMaterialPreset != null) renderComposeMaterialPreview(scale, rotation, opacity, fullResolution = true)
        }
        materialHiResJob = job
        materialHiResHandler.postDelayed(job, 250)
    }
    private fun cancelHiResMaterialPreview() { materialHiResJob?.let { materialHiResHandler.removeCallbacks(it) }; materialHiResJob = null }

    private fun renderComposeMaterialPreview(scale: Float, rotation: Float, opacity: Float, fullResolution: Boolean = false) {
        val preset = composeMaterialPreset ?: return
        try {
            val maxSide = if (fullResolution) Int.MAX_VALUE else 1200
            val factor = minOf(1f, maxSide.toFloat() / maxOf(canvas.documentWidth, canvas.documentHeight))
            val width = (canvas.documentWidth * factor).toInt().coerceAtLeast(1)
            val height = (canvas.documentHeight * factor).toInt().coerceAtLeast(1)
            // Scale feeds the generator (tile size / border width) instead of zooming the finished bitmap around the
            // canvas centre. A zoomed frame/edge/fog/leak overlay slid off the canvas and looked "missing"; patterns left gaps.
            val tile = (preset.defaultTile * scale * factor).toInt().coerceIn(8, 512)
            val bitmap = MaterialGenerator.generate(preset, width, height, tile, rotation, 100)
            if (!composeMaterialPreviewStarted) {
                canvas.beginMaterialPreview(bitmap, preset.title)
                composeMaterialPreviewStarted = true
            } else canvas.updateMaterialPreview(bitmap)
            composeMaterialPreviewBitmap = bitmap
            canvas.setMaterialPreviewTransform(1f, 0f, opacity)
        } catch (error: Exception) {
            Toast.makeText(this, "Could not preview material: ${error.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateComposeMaterialPlacement(scale: Float, rotation: Float, opacity: Float) {
        if (!composeMaterialPreviewStarted) return
        if (composeMaterialPreset != null) { renderComposeMaterialPreview(scale, rotation, opacity); scheduleHiResMaterialPreview(scale, rotation, opacity) }
        else canvas.setMaterialPreviewTransform(scale, rotation, opacity)
    }

    private fun confirmComposeMaterialPreview() {
        if (!composeMaterialPreviewStarted) {
            composeEditorState.closePopover()
            return
        }
        cancelHiResMaterialPreview()
        try {
            val state = composeEditorState.state
            val preset = composeMaterialPreset
            if (preset != null) {
                val finalTile = (preset.defaultTile * state.materialScale).toInt().coerceIn(8, 512)
                val finalBitmap = MaterialGenerator.generate(preset, canvas.documentWidth, canvas.documentHeight, finalTile, state.transformRotationDegrees, 100)
                canvas.updateMaterialPreview(finalBitmap)
                composeMaterialPreviewBitmap = finalBitmap
                canvas.setMaterialPreviewTransform(1f, 0f, state.materialOpacity)
            } else canvas.setMaterialPreviewTransform(state.materialScale, state.transformRotationDegrees, state.materialOpacity)
            canvas.confirmMaterialPreview(preserveImage = preset == null)
            composeMaterialPreviewBitmap = null
            composeMaterialPreviewStarted = false
            composeMaterialPreset = null
            composeMaterialItem = null
            composeEditorState.update { it.copy(materialName = null, isRotatingTransform = false, openPopover = null, hasUnsavedChanges = true) }
            refreshComposeLayers()
            Toast.makeText(this, "Material added as a new layer", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Could not place material: ${error.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun cancelComposeMaterialPreview() {
        cancelHiResMaterialPreview()
        if (composeMaterialPreviewStarted) canvas.cancelMaterialPreview()
        composeMaterialPreviewBitmap = null
        composeMaterialPreviewStarted = false
        composeMaterialPreset = null
        composeMaterialItem = null
        composeEditorState.update { it.copy(materialName = null, isRotatingTransform = false, openPopover = null) }
    }

    private fun openComposeMaterialImportPicker() {
        if (canvas.isGestureTransformActive()) {
            canvas.confirmGestureTransform()
            composeEditorState.endTransformRotation()
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, 606)
    }

    private var composeSelectionPanel: SelectionAreaPopover? = null
    private var composeSetTool: ((String) -> Unit)? = null

    private fun createSmudgePropertiesPanel(): android.view.View = ToolPropertiesPopup(
        this, "smudge", canvas, toolPropertiesState, brushEraserState,
        { selectedBrushStyle },
        { style -> selectedBrushStyle = style },
        { canvas.invalidate(); canvasEditorBridge.publishTool() },
        ::dp
    )

    /** Compact, grouped Blur/Soften properties hosted in the context-sensitive tool panel. */
    private fun createBlurPropertiesPanel(): android.view.View {
        val density = resources.displayMetrics.density
        fun d(value: Int) = (value * density).toInt()
        val theme = AppUiThemePalette.activeTheme
        val matte = theme.matteLayout
        val ink = if (matte) theme.colors.textPrimary.toArgb() else 0xFF20242B.toInt()
        val muted = if (matte) theme.colors.textSecondary.toArgb() else 0xFF68717D.toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(12), d(7), d(12), d(7))
        }
        fun section(title: String): LinearLayout {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(d(10), d(6), d(10), d(6))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (matte) theme.colors.raised.toArgb() else 0xFFF3F4F6.toInt()); cornerRadius = d(if (matte) theme.shapes.control.value.toInt() else 8).toFloat(); if (matte) setStroke(d(1), theme.colors.hairline.toArgb())
                }
            }
            card.addView(TextView(this).apply {
                text = title.uppercase(); textSize = if (matte) 12f else 10f
                setTextColor(muted); setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(0, 0, 0, d(2))
            })
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = d(5) })
            return card
        }
        fun slider(group: LinearLayout, title: String, min: Int, max: Int, initial: Int, suffix: String = "", changed: (Int) -> Unit) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, d(1), 0, d(1)) }
            val values = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
            val label = TextView(this).apply { text = title; textSize = 12f; setTextColor(ink) }
            val value = TextView(this).apply { text = "$initial$suffix"; textSize = 11f; setTextColor(muted); gravity = android.view.Gravity.END }
            values.addView(label, LinearLayout.LayoutParams(0, -2, 1f)); values.addView(value, LinearLayout.LayoutParams(-2, -2))
            row.addView(values)
            row.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
                this.max = max - min; progress = (initial - min).coerceIn(0, this.max)
                Studio.styleSeekBar(this)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val v = progress + min; value.text = "$v$suffix"; if (fromUser) { changed(v); canvas.invalidate() }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            }, LinearLayout.LayoutParams(-1, d(30)))
            group.addView(row)
        }
        root.addView(TextView(this).apply {
            text = "Blur"; textSize = 16f; setTextColor(ink)
            setTypeface(null, android.graphics.Typeface.BOLD); setPadding(0, 0, 0, d(4))
        })
        val brush = section("Brush")
        slider(brush, "Size", 2, 200, canvas.softenSize.toInt(), " px") { canvas.softenSize = it.toFloat() }
        slider(brush, "Strength", 1, 100, canvas.softenStrength, "%") { canvas.softenStrength = it }
        slider(brush, "Edge hardness", 0, 100, canvas.softenHardness, "%") { canvas.softenHardness = it }
        slider(brush, "Opacity", 1, 100, canvas.softenBrushOpacity, "%") { canvas.softenBrushOpacity = it }

        val effect = section("Blur effect")
        val shapes = SoftenBrushShape.values()
        val selectedShape = shapes.indexOf(canvas.softenShape).coerceAtLeast(0)
        effect.addView(Button(this).apply {
            text = "Brush shape  ·  ${shapes[selectedShape].name.lowercase().replaceFirstChar { it.uppercase() }}"
            textSize = 11f; isAllCaps = false; minHeight = d(32); setPadding(d(8), 0, d(8), 0)
            setOnClickListener {
                buildIbisAlertDialog()
                    .setTitle("Brush shape").setSingleChoiceItems(shapes.map { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }.toTypedArray(), shapes.indexOf(canvas.softenShape).coerceAtLeast(0)) { dialog, which ->
                        canvas.softenShape = shapes[which]; text = "Brush shape  ·  ${shapes[which].name.lowercase().replaceFirstChar { it.uppercase() }}"; canvas.invalidate(); dialog.dismiss()
                    }.show()
            }
        }, LinearLayout.LayoutParams(-1, d(34)))
        slider(effect, "Blur amount", 1, 100, canvas.softenBlurDegree, "%") { canvas.softenBlurDegree = it }
        slider(effect, "Start blur", 0, 100, canvas.softenStartBlur, "%") { canvas.softenStartBlur = it }
        return ScrollView(this).apply { isFillViewport = true; addView(root) }
    }

    /** Compact, plain-language Bucket controls. Advanced options stay collapsed until requested. */
    private fun createEraserAccess(): EraserAccess = object : EraserAccess {
        override var hardness: Int
            get() = canvas.eraserHardness
            set(value) { canvas.eraserHardness = value; brushEraserState.eraserSettings.hardness = canvas.eraserHardness; canvas.invalidate() }
        override var shape: String
            get() = canvas.eraserShape
            set(value) { canvas.eraserShape = value; brushEraserState.eraserSettings.preset = value; canvas.invalidate() }
    }

    private fun createHealingCloneAccess(): HealingCloneAccess = object : HealingCloneAccess {
        override var strength: Int
            get() = canvas.healingCloneStrength
            set(value) { canvas.healingCloneStrength = value.coerceIn(1, 100); canvas.invalidate() }
        override var edgeFeather: Int
            get() = canvas.healingCloneFeather
            set(value) { canvas.healingCloneFeather = value.coerceIn(0, 100); canvas.invalidate() }
        override fun resetSource() { canvas.resetHealingCloneSource(); canvas.invalidate() }
    }

    private fun createMagicWandAccess(): MagicWandAccess = object : MagicWandAccess {
        override var tolerance: Int
            get() = canvas.fillTolerancePct
            set(value) { canvas.fillTolerancePct = value.coerceIn(0, 100); canvas.invalidate() }
        override var expansion: Int
            get() = canvas.fillGrowPx.coerceIn(-8, 8)
            set(value) { canvas.fillGrowPx = value.coerceIn(-8, 8); canvas.invalidate() }
        override var gapRecognition: Int
            get() = canvas.fillGapRecognitionPx.coerceIn(0, 4)
            set(value) { canvas.fillGapRecognitionPx = value.coerceIn(0, 4); canvas.invalidate() }
        override var recognizeUnpainted: Boolean
            get() = canvas.fillUnpaintedRecognition
            set(value) { canvas.fillUnpaintedRecognition = value; canvas.invalidate() }
        override var continuous: Boolean
            get() = canvas.magicWandContinuous
            set(value) { canvas.magicWandContinuous = value; canvas.invalidate() }
        override var boundary: String
            get() = canvas.fillBoundary
            set(value) { canvas.fillBoundary = value; canvas.invalidate() }
        override var reference: String
            get() = canvas.fillReference
            set(value) { canvas.fillReference = value; canvas.invalidate() }
        override var selectionMode: String
            get() = canvas.getSelectionModeLabel()
            set(value) { canvas.setSelectionMode(when (value) { "Add" -> SelectionMode.ADD; "Subtract" -> SelectionMode.SUBTRACT; else -> SelectionMode.SET }); canvas.invalidate() }
        override fun reset() {
            canvas.fillTolerancePct = 20
            canvas.fillGrowPx = 2
            canvas.fillGapRecognitionPx = 0
            canvas.fillUnpaintedRecognition = false
            canvas.magicWandContinuous = false
            canvas.fillBoundary = "Color"
            canvas.fillReference = "Current Layer"
            canvas.setSelectionMode(SelectionMode.SET)
            canvas.invalidate()
        }
    }

    private fun createBlurAccess(): BlurAccess = object : BlurAccess {
        override var strength: Int
            get() = canvas.softenStrength
            set(value) { canvas.softenStrength = value; canvas.invalidate() }
        override var hardness: Int
            get() = canvas.softenHardness
            set(value) { canvas.softenHardness = value; canvas.invalidate() }
        override var shape: String
            get() = if (canvas.softenShape == SoftenBrushShape.SQUARE) "Square" else "Round"
            set(value) { canvas.softenShape = if (value.equals("Square", true)) SoftenBrushShape.SQUARE else SoftenBrushShape.ROUND; canvas.invalidate() }
        override var blurAmount: Int
            get() = canvas.softenBlurDegree
            set(value) { canvas.softenBlurDegree = value; canvas.invalidate() }
        override var startBlur: Int
            get() = canvas.softenStartBlur
            set(value) { canvas.softenStartBlur = value; canvas.invalidate() }
        override var middleBlur: Int
            get() = canvas.softenMiddleBlur
            set(value) { canvas.softenMiddleBlur = value; canvas.invalidate() }
        override var endBlur: Int
            get() = canvas.softenEndBlur
            set(value) { canvas.softenEndBlur = value; canvas.invalidate() }
        override var jitter: Int
            get() = canvas.softenJitter
            set(value) { canvas.softenJitter = value; canvas.invalidate() }
        override var texture: com.memelab.editor.tools.SmudgeTexture
            get() = canvas.softenTexture
            set(value) { canvas.softenTexture = value; canvas.invalidate() }
        override var textureOpacity: Int
            get() = canvas.softenTextureOpacity
            set(value) { canvas.softenTextureOpacity = value; canvas.invalidate() }
        override var textureScale: Int
            get() = canvas.softenTextureScale
            set(value) { canvas.softenTextureScale = value; canvas.invalidate() }
        override var textureAngle: Int
            get() = canvas.softenTextureAngle
            set(value) { canvas.softenTextureAngle = value; canvas.invalidate() }
        override var textureMovement: Boolean
            get() = canvas.softenTextureMovement
            set(value) { canvas.softenTextureMovement = value; canvas.invalidate() }
        override var textureAntialias: Boolean
            get() = canvas.softenTextureAntialias
            set(value) { canvas.softenTextureAntialias = value; canvas.invalidate() }
        override var textureInverted: Boolean
            get() = canvas.softenTextureInverted
            set(value) { canvas.softenTextureInverted = value; canvas.invalidate() }
        override var pressureSensitivity: Int
            get() = canvas.softenPressureSensitivity
            set(value) { canvas.softenPressureSensitivity = value; canvas.invalidate() }
        override var speedSensitivity: Int
            get() = canvas.softenSpeedSensitivity
            set(value) { canvas.softenSpeedSensitivity = value; canvas.invalidate() }
    }

    private fun createSmudgeAccess(): SmudgeAccess = object : SmudgeAccess {
        override var strength: Int
            get() = canvas.smudgeStrength
            set(value) { canvas.smudgeStrength = value; canvas.invalidate() }
        override var hardness: Int
            get() = canvas.smudgeHardness
            set(value) { canvas.smudgeHardness = value; canvas.invalidate() }
        override var texture: com.memelab.editor.tools.SmudgeTexture
            get() = canvas.smudgeTexture
            set(value) { canvas.smudgeTexture = value; canvas.invalidate() }
        override var textureOpacity: Int
            get() = canvas.smudgeTextureOpacity
            set(value) { canvas.smudgeTextureOpacity = value; canvas.invalidate() }
        override var textureScale: Int
            get() = canvas.smudgeTextureScale
            set(value) { canvas.smudgeTextureScale = value; canvas.invalidate() }
        override var textureAngle: Int
            get() = canvas.smudgeTextureAngle
            set(value) { canvas.smudgeTextureAngle = value; canvas.invalidate() }
        override var textureMovement: Boolean
            get() = canvas.smudgeTextureMovement
            set(value) { canvas.smudgeTextureMovement = value; canvas.invalidate() }
        override var textureAntialias: Boolean
            get() = canvas.smudgeTextureAntialias
            set(value) { canvas.smudgeTextureAntialias = value; canvas.invalidate() }
        override var textureInverted: Boolean
            get() = canvas.smudgeTextureInverted
            set(value) { canvas.smudgeTextureInverted = value; canvas.invalidate() }
        override var pressureSensitivity: Int
            get() = canvas.smudgePressureSensitivity
            set(value) { canvas.smudgePressureSensitivity = value; canvas.invalidate() }
        override var speedSensitivity: Int
            get() = canvas.smudgeSpeedSensitivity
            set(value) { canvas.smudgeSpeedSensitivity = value; canvas.invalidate() }
    }

    private fun createBucketAccess(): BucketAccess = object : BucketAccess {
        override var mode: Int
            get() = when {
                canvas.activeTool == CanvasTool.SURROUNDING_FILL -> 2
                canvas.activeTool == CanvasTool.SURROUNDING_ERASER -> 3
                canvas.eraserEnabled -> 1
                else -> 0
            }
            set(value) {
                when (value) {
                    0 -> { canvas.eraserEnabled = false; canvas.activeTool = CanvasTool.FILL }
                    1 -> { canvas.eraserEnabled = true; canvas.activeTool = CanvasTool.FILL }
                    2 -> { canvas.eraserEnabled = false; canvas.activeTool = CanvasTool.SURROUNDING_FILL }
                    else -> { canvas.eraserEnabled = false; canvas.activeTool = CanvasTool.SURROUNDING_ERASER }
                }
                canvas.invalidate()
            }
        override var boundary: String
            get() = canvas.fillBoundary
            set(value) { canvas.fillBoundary = value }
        override var strengthPct: Int
            get() = canvas.fillTolerancePct
            set(value) { canvas.fillTolerancePct = value.coerceIn(0, 100); canvas.invalidate() }
        override var unpainted: Boolean
            get() = canvas.fillUnpaintedRecognition
            set(value) { canvas.fillUnpaintedRecognition = value }
        override var expansionPx: Int
            get() = canvas.fillGrowPx.coerceIn(-8, 8)
            set(value) { canvas.fillGrowPx = value.coerceIn(-8, 8); canvas.invalidate() }
        override var gapPx: Int
            get() = canvas.fillGapRecognitionPx
            set(value) { canvas.fillGapRecognitionPx = value.coerceIn(0, 4); canvas.invalidate() }
        override var continuous: Boolean
            get() = canvas.fillContinuous
            set(value) { canvas.fillContinuous = value }
        override var underLine: Boolean
            get() = canvas.fillUnderLine
            set(value) { canvas.fillUnderLine = value }
        override var matchingColors: Boolean
            get() = canvas.fillNonContiguous
            set(value) { canvas.fillNonContiguous = value }
        override var referUpper: Boolean
            get() = canvas.fillReferToUpperLayer
            set(value) { canvas.fillReferToUpperLayer = value; canvas.invalidate() }
        override var reference: String
            get() = canvas.fillReference
            set(value) { canvas.fillReference = value }
        override fun activeLayerIsReference(): Boolean = canvas.layers.getOrNull(canvas.activeLayerIndex)?.referenceLayer == true
        override fun toggleActiveLayerReference() { canvas.toggleReferenceLayer(canvas.activeLayerIndex) }
        override fun autoLayerSetup() {
            val created = canvas.autoLayerSetup()
            Toast.makeText(this@MainActivity, if (created) "Colouring layers created." else "Auto layers already exist; Line Art selected.", Toast.LENGTH_LONG).show()
            showLayerPanel()
        }
        override fun autoFillFromHints() {
            canvas.autoFillFromHints { r ->
                val message = when (r.status) {
                    MemeCanvasView.AutoFillStatus.OK -> "Filled ${r.filled} region(s); ${r.skipped} skipped."
                    MemeCanvasView.AutoFillStatus.NEEDS_SETUP -> "Tap Auto Layer Setup first."
                    MemeCanvasView.AutoFillStatus.NO_HINTS -> "No valid color hint dots found."
                    MemeCanvasView.AutoFillStatus.BUSY -> "Auto-Fill is already running."
                    MemeCanvasView.AutoFillStatus.CHANGED -> "Layers changed during filling. Try again."
                    MemeCanvasView.AutoFillStatus.FAILED -> "Auto-Fill failed."
                }
                Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
            }
        }
        override fun resetToRecommended() {
            canvas.fillTolerancePct = 20; canvas.fillGrowPx = 2; canvas.fillGapRecognitionPx = 1
            canvas.fillContinuous = false; canvas.fillNonContiguous = false; canvas.fillUnpaintedRecognition = false
            canvas.fillUnderLine = true; canvas.fillBoundary = "Color"; canvas.fillReference = "Canvas"
            canvas.invalidate()
        }
    }

    private fun createEyedropperPropertiesPanel(): android.view.View {
        val density = resources.displayMetrics.density
        fun d(v: Int) = (v * density).toInt()
        val ink = 0xFF171717.toInt()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(12), d(10), d(12), d(10))
        }
        box.addView(TextView(this).apply {
            text = "Eyedropper"
            textSize = 17f; setTextColor(ink); setTypeface(null, android.graphics.Typeface.BOLD)
        })
        box.addView(TextView(this).apply {
            text = "Tap anywhere on the canvas to sample a color. Fixava returns to your previous tool after sampling."
            textSize = 12f; setTextColor(0xFF444444.toInt()); setPadding(0, d(4), 0, d(8))
        })
        fun label(value: String) { box.addView(TextView(this).apply { text = value; textSize = 13f; setTextColor(ink); setPadding(0,d(6),0,d(2)) }) }
        label("Sample source")
        val source = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val canvasChoice = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "Canvas"; setTextColor(ink) }
        val layerChoice = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "Current layer"; setTextColor(ink) }
        source.addView(canvasChoice); source.addView(layerChoice)
        source.check(if (canvas.eyedropperSampleMode == "Current Layer") layerChoice.id else canvasChoice.id)
        source.setOnCheckedChangeListener { _, checked -> canvas.eyedropperSampleMode = if (checked == layerChoice.id) "Current Layer" else "Canvas" }
        box.addView(source)
        label("Sampling area")
        val average = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val exact = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "1 × 1"; setTextColor(ink) }
        val three = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "3 × 3"; setTextColor(ink) }
        val five = RadioButton(this).apply { id = android.view.View.generateViewId(); text = "5 × 5"; setTextColor(ink) }
        average.addView(exact); average.addView(three); average.addView(five)
        average.check(when(canvas.eyedropperAverageSize) { 3 -> three.id; 5 -> five.id; else -> exact.id })
        average.setOnCheckedChangeListener { _, checked -> canvas.eyedropperAverageSize = when(checked) { three.id -> 3; five.id -> 5; else -> 1 } }
        box.addView(average)
        val magnifier = CheckBox(this).apply { text = "Show magnifying preview"; setTextColor(ink); isChecked = canvas.eyedropperMagnifierEnabled; setOnCheckedChangeListener { _, checked -> canvas.eyedropperMagnifierEnabled = checked; canvas.invalidate() } }
        val identify = CheckBox(this).apply { text = "Identify sampled layer"; setTextColor(ink); isChecked = canvas.eyedropperLayerIdentificationEnabled; setOnCheckedChangeListener { _, checked -> canvas.eyedropperLayerIdentificationEnabled = checked } }
        box.addView(magnifier); box.addView(identify)
        label("Recent sampled colors")
        val history = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        canvas.eyedropperColorHistory.take(10).forEach { color ->
            View(this@MainActivity).apply {
                background = android.graphics.drawable.GradientDrawable().apply { setColor(color); cornerRadius = d(5).toFloat(); setStroke(d(1), 0xFF777777.toInt()) }
                setOnClickListener { canvas.brushColor = color; canvas.onColorPicked?.invoke(color) }
            }.also { history.addView(it, LinearLayout.LayoutParams(d(30), d(30)).apply { rightMargin = d(5) }) }
        }
        if (canvas.eyedropperColorHistory.isEmpty()) box.addView(TextView(this).apply { text = "No sampled colors yet"; textSize = 11f; setTextColor(0xFF666666.toInt()) }) else box.addView(history)
        return ScrollView(this).apply { addView(box) }
    }

    private fun createFilterPropertiesPanel(): android.view.View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        panel.addView(TextView(this).apply {
            text = "Apply a filter to the active raster layer. Choose a filter, adjust its strength and detail, preview the result, then Apply. The original layer remains undoable."
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(0, 0, 0, dp(8))
        })
        panel.addView(android.widget.Button(this).apply {
            text = "Open Image Filters"
            setOnClickListener { showIbisFilterPanel() }
        }, LinearLayout.LayoutParams(-1, dp(44)))
        return panel
    }

    private fun createLassoPropertiesPanel(): android.view.View {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        panel.addView(TextView(this).apply {
            text = "Drag around an area on the canvas to create a freehand selection. Close the outline to finish, then use Selection Actions to edit, copy, cut, invert, or feather the selected area."
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(0, 0, 0, dp(8))
        })
        panel.addView(android.widget.Button(this).apply {
            text = "Selection Actions"
            setOnClickListener {
                composeEditorState.update { it.copy(openPopover = EditorPopover.SELECTION) }
            }
        }, LinearLayout.LayoutParams(-1, dp(44)))
        return panel
    }

    /** Apply only visual tokens to native View panels. Classic mode deliberately performs no mutations. */
    private fun applyMatteThemeToNativePanel(view: android.view.View): android.view.View = AppUiNativeTheme.apply(view)

    /** Builds the existing View-based panels so the Compose popovers can host them with full functionality. */
    private fun createComposeToolPanel(pop: EditorPopover): android.view.View? {
        // The Stabilizer panel carries its own ibis Paint X look; the app theme must not re-tint it.
        if (pop == EditorPopover.STABILIZER) return createComposeToolPanelRaw(pop)
        val panel = createComposeToolPanelRaw(pop) ?: return null
        return applyMatteThemeToNativePanel(panel)
    }

    private fun createComposeToolPanelRaw(pop: EditorPopover): android.view.View? = when (pop) {
        EditorPopover.STABILIZER -> StabilizerPopover(this, stabilizerState, {
            stabilizerState.syncToCanvas(canvas)
            syncStabilizerButton()
        }, ::dp, resources.displayMetrics.heightPixels - dp(150))
        EditorPopover.SELECTION -> {
            syncSelectionState()
            val actions = object : SelectionAreaPopover.Actions {
                private fun changed() { syncSelectionState(); composeSelectionPanel?.refresh() }
                override fun clearSelection() { canvas.clearSelection(); changed() }
                override fun invertSelection() { canvas.invertSelection(); changed() }
                override fun cutSelection() { if (!canvas.cutSelection()) info("Create a selection on an unlocked layer first"); changed() }
                override fun copySelection() { if (!canvas.copySelection()) info("Create a selection first"); changed() }
                override fun pasteSelection() { if (!canvas.pasteSelection()) info("Copy or cut a selection first") else info("Drag to position; use two fingers to scale and rotate, then Apply"); changed() }
                override fun removeSelectedArea() { canvas.removeSelectedArea(); changed() }
                override fun adjustSelectionBounds(px: Int) { canvas.adjustSelectionBounds(px); changed() }
                override fun changeSelectionMode(mode: String) { selectionState.setMode(canvas, mode); changed() }
                override fun clearLayer() { if (!canvas.clearActiveLayer()) info("Cannot clear a locked or Alpha-Locked layer"); changed() }
                override fun selectOpacity() { if (!canvas.selectOpaquePixelsFromActiveLayer()) info("The active layer has no visible pixels to select"); changed() }
                override fun colorRange() { info("Color Range selection is not implemented yet") }
            }
            SelectionAreaPopover(this, selectionState, actions, ::dp).also { composeSelectionPanel = it }
        }
        EditorPopover.SHAPE -> ShapeToolPopover(this, shapeToolState, { applyShapeToolSettings(); canvasEditorBridge.publishTool() }, ::dp)
        EditorPopover.RULER -> RulerToolPopover(this, rulerState, { syncRulerButton() }, ::dp)
        EditorPopover.TOOL_PROPERTIES -> if (composeEditorState.state.activeTool == "vector_pen") {
            createVectorPenPropertiesPanel()
        } else if (composeEditorState.state.activeTool == "vector_eraser") {
            createVectorEraserPropertiesPanel()
        } else if (composeEditorState.state.activeTool == "vector_select") {
            createVectorSelectPropertiesPanel()
        } else if (composeEditorState.state.activeTool == "vector_vertex_edit") {
            createVectorVertexEditPropertiesPanel()
        } else if (composeEditorState.state.activeTool == "smudge") {
            createSmudgePropertiesPanel()
        } else if (composeEditorState.state.activeTool == "blur") {
            createBlurPropertiesPanel()
        } else if (composeEditorState.state.activeTool == "eyedropper") {
            createEyedropperPropertiesPanel()
        } else if (composeEditorState.state.activeTool == "filter") {
            createFilterPropertiesPanel()
        } else if (composeEditorState.state.activeTool == "lasso") {
            createLassoPropertiesPanel()
        } else if (composeEditorState.state.activeTool == "eraser") {
            toolPropertiesState.colorTolerance = (canvas.fillTolerancePct * 255f / 100f).toInt().coerceIn(0, 255)
            ToolPropertiesPopup(
                this, "eraser", canvas, toolPropertiesState, brushEraserState,
                { selectedBrushStyle },
                { style -> selectedBrushStyle = style },
                { canvas.invalidate(); brushEraserState.syncFromCanvas(canvas, selectedBrushStyle); canvasEditorBridge.publishTool() },
                ::dp
            )
        } else null
        else -> null
    }

    // Compose Tool / Brush Properties: read and write the canvas directly so the sliders reflect real values.
    private fun composeToolSize(): Float? = when (canvas.activeTool) {
        CanvasTool.SMUDGE -> canvas.smudgeSize
        CanvasTool.SOFTEN -> canvas.softenSize
        CanvasTool.HEALING_CLONE -> canvas.healingCloneSize
        CanvasTool.BRUSH -> if (canvas.eraserEnabled) canvas.eraserSize else canvas.brushSize
        else -> null
    }

    private fun setComposeToolSize(value: Float) {
        when (canvas.activeTool) {
            CanvasTool.SMUDGE -> canvas.smudgeSize = value
            CanvasTool.SOFTEN -> canvas.softenSize = value
            CanvasTool.HEALING_CLONE -> canvas.healingCloneSize = value.coerceIn(2f, 300f)
            CanvasTool.BRUSH -> { if (canvas.eraserEnabled) canvas.eraserSize = value else canvas.brushSize = value; brushEraserState.syncFromCanvas(canvas, selectedBrushStyle) }
            else -> Unit
        }
        canvas.invalidate()
    }

    private fun composeToolOpacity(): Int? = when (canvas.activeTool) {
        CanvasTool.SMUDGE -> canvas.smudgeBrushOpacity
        CanvasTool.SOFTEN -> canvas.softenBrushOpacity
        CanvasTool.BRUSH -> if (canvas.eraserEnabled) canvas.eraserOpacity else canvas.brushOpacity
        else -> null
    }

    private fun setComposeToolOpacity(value: Int) {
        when (canvas.activeTool) {
            CanvasTool.SMUDGE -> canvas.smudgeBrushOpacity = value
            CanvasTool.SOFTEN -> canvas.softenBrushOpacity = value
            CanvasTool.BRUSH -> { if (canvas.eraserEnabled) canvas.eraserOpacity = value else canvas.brushOpacity = value; brushEraserState.syncFromCanvas(canvas, selectedBrushStyle) }
            else -> Unit
        }
        canvas.invalidate()
    }

    private fun applyComposeBrushStyle(name: String) {
        val style = runCatching { BrushStyle.valueOf(name) }.getOrNull() ?: return
        if (canvas.activeTool != CanvasTool.BRUSH || canvas.eraserEnabled) activateBrushTool()
        saveCurrentBrushProfile()
        val previousStyle = selectedBrushStyle
        selectedBrushStyle = style
        canvas.brushStyle = style
        loadBrushProfile(style)
        // Charcoal ships with a grain texture; other pens drop it again unless they have their own saved settings.
        val hasSavedProfile = brushPresetPrefs.getString("style_${style.name}", null) != null
        val texturedDefault = setOf(BrushStyle.CHARCOAL, BrushStyle.SOFT_PENCIL)
        if (style == BrushStyle.CHARCOAL && !hasSavedProfile) {
            canvas.brushTexturePattern = "Charcoal"; canvas.brushTextureOpacityPct = 100; canvas.brushTextureScalePct = 100
        } else if (style == BrushStyle.CHARCOAL && canvas.brushTexturePattern == "Noise") {
            // Old Charcoal default was white-noise static; upgrade saved profiles to the soft grain.
            canvas.brushTexturePattern = "Charcoal"
        } else if (style == BrushStyle.SOFT_PENCIL && !hasSavedProfile) {
            canvas.brushTexturePattern = "Paper"; canvas.brushTextureOpacityPct = 70; canvas.brushTextureScalePct = 100
        } else if (previousStyle in texturedDefault && style !in texturedDefault && !hasSavedProfile) {
            canvas.brushTexturePattern = "Solid"
        }
        brushEraserState.brushSettings.preset = style
        canvasEditorBridge.publishTool()
    }

    private fun refreshComposeLayers() {
        if (!::composeEditorState.isInitialized) return
        canvas.resyncSolo()
        if (::canvasEditorBridge.isInitialized) canvasEditorBridge.publishDocument()
        else {
            val items = canvas.layers.map { layer -> LayerItem(
                id = layer.stableId, name = layer.name, visible = layer.visible,
                opacity = layer.opacity, blendMode = layer.uiBlendName(),
                alphaLocked = layer.alphaLocked, clipped = layer.clipToBelow, locked = layer.locked,
                rasterizable = layer is ImageLayer || !layer.transform.isIdentity
            ) }
            composeEditorState.update { it.copy(layers = items, soloMode = canvas.soloMode, activeLayerId = canvas.layers.getOrNull(canvas.activeLayerIndex)?.stableId ?: "", canUndo = canvas.canUndo, canRedo = canvas.canRedo) }
        }
    }

    private fun toggleBackMenu() {
        if (isBackMenuOpen) { closeBackMenu(); return }
        // Keep the menu exclusive with other floating editor panels.
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false)
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false)
        closeShapeToolPopup()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false)
        toolPropertiesPopup?.dismiss(); toolPropertiesPopup = null; toolPropertiesButton.setOpened(false)
        colorWindowPopup?.dismiss(); colorWindowPopup = null; colorSwatchButton.setOpened(false)
        closeLayerWindow()
        closeToolSelectPopover()
        isBackMenuOpen = true
        backMenuButton.setOpened(true)
        backMenuModal = BackMenuModal(
            this,
            onExportPng = { onExportPng() },
            onExportTransparentPng = { onExportTransparentPng() },
            onExportJpg = { onExportJpg() },
            onNewCanvas = { showNewCanvasDialog() },
            onBackToGallery = { requestBackToGallery() },
            onSaveForLater = if (galleryProjectId != null) ({ saveForLater() }) else null,
            onClosed = {
                isBackMenuOpen = false
                backMenuButton.setOpened(false)
                backMenuModal = null
            }
        ).also { it.show() }
    }

    private fun closeBackMenu() {
        backMenuModal?.dismiss()
        backMenuModal = null
        isBackMenuOpen = false
        if (::backMenuButton.isInitialized) backMenuButton.setOpened(false)
    }

    private fun exportCurrentImage(format: String) {
        // "transparent_png" leaves the canvas background (paper colour) out so only the drawing remains.
        val composite = canvas.renderComposite(includePaper = format != "transparent_png")
        if (composite == null) {
            Toast.makeText(this, "Canvas is not ready", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            when (format) {
                "jpg" -> ExportManager.exportJpg(this, composite)
                else -> ExportManager.exportPng(this, composite)
            }
            Toast.makeText(this, "Saved to Pictures/AVA", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Export failed: ${error.message}", Toast.LENGTH_LONG).show()
        } finally { composite.recycle() }
    }

    /** ibis "Save Layer as Transparent PNG": the active layer alone, full canvas size, transparent background. */
    private fun saveActiveLayerAsTransparentPng() {
        val layer = canvas.layers.getOrNull(canvas.activeLayerIndex)
        val bitmap = canvas.renderActiveLayerTransparent()
        if (layer == null || bitmap == null) { Toast.makeText(this, "Canvas is not ready", Toast.LENGTH_SHORT).show(); return }
        try {
            val safe = layer.name.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifBlank { "Layer" }
            ExportManager.exportPng(this, bitmap, "Ava-$safe-${System.currentTimeMillis()}.png")
            Toast.makeText(this, "Layer saved to Pictures/AVA", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Toast.makeText(this, "Export failed: ${error.message}", Toast.LENGTH_LONG).show()
        } finally { bitmap.recycle() }
    }

    private fun onExportPng() = exportCurrentImage("png")
    // The canvas renderer preserves the bitmap alpha channel; this export keeps PNG encoding.
    private fun onExportTransparentPng() = exportCurrentImage("transparent_png")
    private fun onExportJpg() = exportCurrentImage("jpg")

    /** Commits the current document to Gallery and returns without flattening editable layers. */
    private fun saveForLater() {
        if (galleryProjectId == null) return
        if (!::canvas.isInitialized) return
        canvas.prepareForProjectSave()
        if (!saveGalleryProject()) {
            Toast.makeText(this, "Couldn't save this artwork. Your safety checkpoint is being kept.", Toast.LENGTH_LONG).show()
            if (::autosaveManager.isInitialized) autosaveManager.flush({ canvas.createProjectSnapshot() }, timeoutSeconds = 7)
            return
        }
        if (::autosaveManager.isInitialized) autosaveManager.discardRecovery()
        Toast.makeText(this, "Saved for later", Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun requestBackToGallery() {
        // Gallery projects are saved automatically, so there is nothing to ask about.
        if (galleryProjectId != null) { onBackToGallery(); return }
        if (hasUnsavedChanges) {
            buildIbisAlertDialog()
                .setTitle("Unsaved Changes")
                .setMessage("Leave the editor without saving this project?")
                .setNegativeButton("Stay", null)
                .setPositiveButton("Leave") { _, _ -> onBackToGallery() }
                .show()
        } else onBackToGallery()
    }

    private fun onBackToGallery() {
        if (galleryProjectId != null) {
            if (!saveGalleryProject()) {
                Toast.makeText(this, "Couldn't save this artwork. Check free storage and try again.", Toast.LENGTH_LONG).show()
                return
            }
            if (::autosaveManager.isInitialized) autosaveManager.discardRecovery()
            finish()
            return
        }
        hasUnsavedChanges = false
        if (::autosaveManager.isInitialized) autosaveManager.discardRecovery()
        finish()
    }

    private fun toggleLayerWindow() {
        if (isLayerWindowOpen) { closeLayerWindow(); return }
        // Keep the Layer window exclusive with other transient toolbar panels.
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false)
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false)
        closeShapeToolPopup()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false)
        toolPropertiesPopup?.dismiss(); toolPropertiesPopup = null; toolPropertiesButton.setOpened(false)
        colorWindowPopup?.dismiss(); colorWindowPopup = null; colorSwatchButton.setOpened(false)
        closeToolSelectPopover()
        isLayerWindowOpen = true
        layerButton.opened = true
        layerButton.layerCount = canvas.layers.size
        layerWindowPopover = LayerWindowPopover(this, canvas, layerButton) {
            isLayerWindowOpen = false
            layerButton.opened = false
            layerButton.layerCount = canvas.layers.size
            layerWindowPopover = null
        }.also { it.show() }
    }

    private fun closeLayerWindow() {
        layerWindowPopover?.dismiss()
        layerWindowPopover = null
        isLayerWindowOpen = false
        if (::layerButton.isInitialized) {
            layerButton.opened = false
            layerButton.layerCount = canvas.layers.size
        }
    }

    private fun enterFullscreen() {
        if (isFullscreen) return
        closeBackMenu()
        // Fullscreen is a clean canvas mode: close every transient panel first.
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false); stabilizerState.isPopoverOpen = false
        closeShapeToolPopup()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false); rulerState.isPopoverOpen = false
        toolPropertiesPopup?.dismiss(); toolPropertiesPopup = null; toolPropertiesButton.setOpened(false)
        colorWindowPopup?.dismiss(); colorWindowPopup = null; colorSwatchButton.setOpened(false)
        closeLayerWindow()
        closeToolSelectPopover()

        preFullscreenVisibility.clear()
        for (i in 0 until rootLayout.childCount) {
            val child = rootLayout.getChildAt(i)
            preFullscreenVisibility[child] = child.visibility
            if (child !== canvasFrame) child.visibility = View.GONE
        }
        (canvasFrame.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.setMargins(0, 0, 0, 0)
            canvasFrame.layoutParams = lp
        }
        isFullscreen = true
        exitFullscreenButton.visibility = View.VISIBLE
        canvasFrame.requestLayout()
    }

    private fun exitFullscreen() {
        if (!isFullscreen) return
        isFullscreen = false
        for ((view, visibility) in preFullscreenVisibility) view.visibility = visibility
        preFullscreenVisibility.clear()
        (canvasFrame.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.setMargins(dp(12), dp(8), dp(12), dp(8))
            canvasFrame.layoutParams = lp
        }
        exitFullscreenButton.visibility = View.GONE
        rootLayout.requestLayout()
    }

    private fun showAdvancedTextEditor(existingTextLayer: ImageLayer? = null) {
        val textMetadata = existingTextLayer?.textData?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
        val initialTextColor = textMetadata?.optInt("color", canvas.brushColor) ?: canvas.brushColor
        val accent = 0xFF72B7FF.toInt()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
            setBackgroundColor(0xFF202329.toInt())
        }
        fun sectionTitle(value: String) {
            panel.addView(TextView(this).apply {
                text = value.uppercase(); textSize = 11f; letterSpacing = .08f
                setTextColor(0xFF9DA8B7.toInt())
                setPadding(0, dp(13), 0, dp(7))
            })
        }
        fun rounded(color: Int, stroke: Int = 0): GradientDrawable = GradientDrawable().apply {
            setColor(color); cornerRadius = dp(10).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }
        fun makeChip(textValue: String, selected: Boolean = false): TextView = TextView(this).apply {
            text = textValue; textSize = 13f; gravity = Gravity.CENTER
            setTextColor(if (selected) 0xFF101820.toInt() else 0xFFE0E6EE.toInt())
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = rounded(if (selected) accent else 0xFF303640.toInt(), if (selected) accent else 0xFF454D59.toInt())
        }
        fun sliderRow(title: String, initial: Int, maxValue: Int, suffix: String, onValue: (Int) -> Unit): Pair<LinearLayout, SeekBar> {
            val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val head = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val value = TextView(this).apply { text = "$title: $initial$suffix"; textSize = 13f; setTextColor(0xFFE3E8EF.toInt()) }
            head.addView(value, LinearLayout.LayoutParams(0, dp(24), 1f))
            row.addView(head)
            val seek = SeekBar(this).apply {
                this.max = maxValue
                progress = initial
                progressTintList = android.content.res.ColorStateList.valueOf(accent)
                thumbTintList = android.content.res.ColorStateList.valueOf(0xFFF1F5FA.toInt())
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFF4A515C.toInt())
            }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    value.text = "$title: $progress$suffix"; onValue(progress)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
            row.addView(seek)
            return row to seek
        }

        // Text entry
        sectionTitle("Text")
        val input = EditText(this).apply {
            hint = "Type your text…"; minLines = 2; maxLines = 5; gravity = Gravity.TOP
            textMetadata?.optString("text")?.let { setText(it) }
            textSize = 16f; setTextColor(0xFFF4F6F9.toInt()); setHintTextColor(0xFF8993A1.toInt())
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = rounded(0xFF2B3038.toInt(), 0xFF48515E.toInt())
        }
        panel.addView(input, LinearLayout.LayoutParams(-1, dp(104)))

        // Font family chips replace the generic Spinner.
        sectionTitle("Font family")
        val fonts = listOf("sans-serif", "sans-serif-condensed", "sans-serif-light", "serif", "monospace", "casual", "cursive")
        var selectedFont = (0 until fonts.size).firstOrNull { fonts[it] == textMetadata?.optString("fontFamily") } ?: 0
        val fontStrip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val fontScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(fontStrip) }
        fun refreshFontChips() {
            fontStrip.removeAllViews()
            fonts.forEachIndexed { index, family ->
                val chip = makeChip(family.replace("sans-serif", "Sans"), index == selectedFont)
                chip.typeface = android.graphics.Typeface.create(family, android.graphics.Typeface.NORMAL)
                chip.setOnClickListener { selectedFont = index; refreshFontChips() }
                fontStrip.addView(chip, LinearLayout.LayoutParams(-2, dp(40)).apply { rightMargin = dp(7) })
            }
        }
        refreshFontChips()
        panel.addView(fontScroll)

        // Size slider
        sectionTitle("Size")
        val initialSize = textMetadata?.optDouble("textSize", 64.0)?.toInt()?.minus(8)?.coerceIn(0, 504) ?: 56
        val sizePair = sliderRow("Text size", initialSize + 8, 504, " px") {}
        sizePair.second.progress = initialSize
        panel.addView(sizePair.first)

        // Style toggles replace CheckBoxes.
        sectionTitle("Style")
        var isBold = textMetadata?.optBoolean("bold", true) ?: true
        var isItalic = textMetadata?.optBoolean("italic", false) ?: false
        var hasShadow = textMetadata?.optBoolean("shadow", false) ?: false
        val styleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val styleViews = mutableListOf<TextView>()
        fun updateStyle() {
            listOf(isBold, isItalic, hasShadow).forEachIndexed { i, active ->
                styleViews[i].background = rounded(if (active) accent else 0xFF303640.toInt(), if (active) accent else 0xFF454D59.toInt())
                styleViews[i].setTextColor(if (active) 0xFF101820.toInt() else 0xFFE0E6EE.toInt())
            }
        }
        listOf("B  Bold", "I  Italic", "☾  Shadow").forEachIndexed { index, title ->
            val chip = makeChip(title, index == 0)
            styleViews.add(chip)
            chip.setOnClickListener {
                when (index) { 0 -> isBold = !isBold; 1 -> isItalic = !isItalic; else -> hasShadow = !hasShadow }
                updateStyle()
            }
            styleRow.addView(chip, LinearLayout.LayoutParams(0, dp(40), 1f).apply { rightMargin = dp(6) })
        }
        panel.addView(styleRow)

        // Alignment segmented control replaces the generic Spinner.
        sectionTitle("Alignment")
        var selectedAlignment = when (textMetadata?.optString("align")) { "CENTER" -> 1; "RIGHT" -> 2; else -> 0 }
        val alignmentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; background = rounded(0xFF2B3038.toInt())
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val alignmentViews = mutableListOf<TextView>()
        fun updateAlignment() {
            alignmentViews.forEachIndexed { i, view ->
                view.background = rounded(if (i == selectedAlignment) accent else 0xFF2B3038.toInt())
                view.setTextColor(if (i == selectedAlignment) 0xFF101820.toInt() else 0xFFD8DEE7.toInt())
            }
        }
        listOf("☰  Left", "≡  Center", "☷  Right").forEachIndexed { index, title ->
            val chip = makeChip(title, index == 0)
            alignmentViews.add(chip)
            chip.setOnClickListener { selectedAlignment = index; updateAlignment() }
            alignmentRow.addView(chip, LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(3) })
        }
        panel.addView(alignmentRow)

        // Outline toggle and width
        sectionTitle("Outline")
        var hasOutline = textMetadata?.optInt("outlineWidth", 0)?.let { it > 0 } ?: false
        val outlineToggle = makeChip("＋  Add black outline")
        outlineToggle.gravity = Gravity.CENTER
        panel.addView(outlineToggle, LinearLayout.LayoutParams(-1, dp(40)))
        val outlinePair = sliderRow("Outline width", textMetadata?.optInt("outlineWidth", 3)?.coerceIn(0,24) ?: 3, 24, " px") {}
        outlinePair.second.progress = textMetadata?.optInt("outlineWidth", 3)?.coerceIn(0,24) ?: 3
        outlinePair.second.isEnabled = false
        outlineToggle.text = if (hasOutline) "✓  Black outline enabled" else "＋  Add black outline"
        outlineToggle.background = rounded(if (hasOutline) accent else 0xFF303640.toInt(), if (hasOutline) accent else 0xFF454D59.toInt())
        outlineToggle.setTextColor(if (hasOutline) 0xFF101820.toInt() else 0xFFE0E6EE.toInt())
        outlinePair.second.isEnabled = hasOutline
        outlineToggle.setOnClickListener {
            hasOutline = !hasOutline
            outlineToggle.text = if (hasOutline) "✓  Black outline enabled" else "＋  Add black outline"
            outlineToggle.background = rounded(if (hasOutline) accent else 0xFF303640.toInt(), if (hasOutline) accent else 0xFF454D59.toInt())
            outlineToggle.setTextColor(if (hasOutline) 0xFF101820.toInt() else 0xFFE0E6EE.toInt())
            outlinePair.second.isEnabled = hasOutline
        }
        panel.addView(outlinePair.first)

        // Line spacing
        sectionTitle("Paragraph")
        val initialSpacing = ((textMetadata?.optDouble("lineSpacing", 1.2) ?: 1.2) * 10).toInt().coerceIn(8,25)
        val spacingPair = sliderRow("Line spacing", initialSpacing, 25, "×") {}
        spacingPair.second.progress = initialSpacing
        panel.addView(spacingPair.first)

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(panel)
        }

        // A dedicated editor sheet replaces the stock Android AlertDialog chrome.
        val dialog = android.app.Dialog(this)
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(0xFF202329.toInt()).apply {
                cornerRadii = floatArrayOf(dp(22).toFloat(), dp(22).toFloat(), dp(22).toFloat(), dp(22).toFloat(), 0f, 0f, 0f, 0f)
            }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(15), dp(14), dp(12))
        }
        val heading = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        heading.addView(TextView(this).apply {
            text = if (existingTextLayer == null) "Text editor" else "Edit text"; textSize = 19f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFFF4F6F9.toInt())
        })
        heading.addView(TextView(this).apply {
            text = if (existingTextLayer == null) "Create and style your text layer" else "Update the selected text layer"; textSize = 12f
            setTextColor(0xFF9DA8B7.toInt()); setPadding(0, dp(3), 0, 0)
        })
        header.addView(heading, LinearLayout.LayoutParams(0, -2, 1f))
        val close = TextView(this).apply {
            text = "×"; textSize = 27f; gravity = Gravity.CENTER
            setTextColor(0xFFB9C2CE.toInt())
            background = rounded(0xFF303640.toInt())
        }
        header.addView(close, LinearLayout.LayoutParams(dp(40), dp(40)))
        close.setOnClickListener { dialog.dismiss() }
        sheet.addView(header)
        sheet.addView(View(this).apply { setBackgroundColor(0xFF39414C.toInt()) }, LinearLayout.LayoutParams(-1, dp(1)))
        sheet.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(14))
            background = rounded(0xFF252A31.toInt())
        }
        val cancel = TextView(this).apply {
            text = "Cancel"; textSize = 14f; gravity = Gravity.CENTER
            setTextColor(0xFFD8DEE7.toInt()); background = rounded(0xFF343B45.toInt())
        }
        footer.addView(cancel, LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(8) })
        val add = TextView(this).apply {
            text = if (existingTextLayer == null) "＋  Add text" else "✓  Update text"; textSize = 14f; gravity = Gravity.CENTER
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(0xFF101820.toInt()); background = rounded(accent)
        }
        footer.addView(add, LinearLayout.LayoutParams(0, dp(46), 1.35f).apply { leftMargin = dp(8) })
        sheet.addView(footer)

        fun addTextLayer() {
            val value = input.text.toString()
            if (value.isNotBlank()) {
                val align = when (selectedAlignment) {
                    1 -> android.graphics.Paint.Align.CENTER
                    2 -> android.graphics.Paint.Align.RIGHT
                    else -> android.graphics.Paint.Align.LEFT
                }
                val chosenColor = if (existingTextLayer != null) initialTextColor else canvas.brushColor
                val chosenOutlineColor = if (hasOutline) (textMetadata?.optInt("outlineColor", Color.BLACK) ?: Color.BLACK) else null
                if (existingTextLayer != null) {
                    canvas.updateTextLayer(
                        existingTextLayer, value, chosenColor, (sizePair.second.progress + 8).toFloat(), fonts[selectedFont],
                        isBold, isItalic, align, chosenOutlineColor, if (hasOutline) outlinePair.second.progress.toFloat() else 0f,
                        hasShadow, spacingPair.second.progress / 10f
                    )
                } else {
                    val newTextLayer = canvas.addTextLayer(
                        text = value,
                        color = chosenColor,
                        textSize = (sizePair.second.progress + 8).toFloat(),
                        fontFamily = fonts[selectedFont],
                        bold = isBold,
                        italic = isItalic,
                        align = align,
                        outlineColor = chosenOutlineColor,
                        outlineWidth = if (hasOutline) outlinePair.second.progress.toFloat() else 0f,
                        shadow = hasShadow,
                        lineSpacing = spacingPair.second.progress / 10f
                    )
                    // Enter placement immediately: the text stays on its own editable layer.
                    canvas.beginGestureTransform()
                    showTextPlacementControls(newTextLayer)
                }
                dialog.dismiss()
            } else {
                input.error = "Enter some text first"
            }
        }
        cancel.setOnClickListener { dialog.dismiss() }
        add.setOnClickListener { addTextLayer() }
        dialog.setContentView(sheet)
        dialog.window?.let { window ->
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.setLayout(-1, (resources.displayMetrics.heightPixels * .88f).toInt())
            window.setGravity(Gravity.BOTTOM)
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(.55f)
        }
        dialog.show()
        dialog.window?.setLayout(-1, (resources.displayMetrics.heightPixels * .88f).toInt())
        dialog.window?.setGravity(Gravity.BOTTOM)
    }

    /** Opens the current-document Canvas tool; New Canvas remains a separate Back/Menu action. */
    private fun showCanvasToolDialog() {
        val options = arrayOf("Change Canvas Size", "Resize", "Trim", "Rotate Left", "Rotate Right", "Flip Horizontal", "Flip Vertical")
        buildIbisAlertDialog().setTitle("Canvas Tool")
            .setItems(options) { _, which ->
                // These are document-wide operations, not layer or viewport transforms.
                // The current canvas engine does not yet expose document-wide resize/trim/rotate/flip APIs.
                Toast.makeText(this, "${options[which]} is not connected yet", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("Close", null).show()
    }

    private fun showNewCanvasDialog() {
        val presets = arrayOf(
            "Square · 1080 × 1080", "Portrait · 1080 × 1350", "Story · 1080 × 1920",
            "Landscape · 1920 × 1080", "A4 · 2480 × 3508", "HD · 1280 × 720", "Custom size…"
        )
        val widths = intArrayOf(1080, 1080, 1080, 1920, 2480, 1280)
        val heights = intArrayOf(1080, 1350, 1920, 1080, 3508, 720)
        buildIbisAlertDialog().setTitle("Add New Canvas")
            .setItems(presets) { _, which ->
                if (which < widths.size) confirmNewCanvas(widths[which], heights[which])
                else showCustomCanvasSize()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun showCustomCanvasSize() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val widthInput = EditText(this).apply { hint = "Width in pixels"; inputType = 2; setText("2048") }
        val heightInput = EditText(this).apply { hint = "Height in pixels"; inputType = 2; setText("2048") }
        box.addView(widthInput); box.addView(heightInput)
        buildIbisAlertDialog().setTitle("Custom Canvas Size").setView(box)
            .setNegativeButton("Cancel", null).setPositiveButton("Continue") { _, _ ->
                val w = widthInput.text.toString().toIntOrNull(); val h = heightInput.text.toString().toIntOrNull()
                if (w == null || h == null || w !in 64..8192 || h !in 64..8192) {
                    android.widget.Toast.makeText(this, "Enter dimensions from 64 to 8192 px", android.widget.Toast.LENGTH_LONG).show()
                } else confirmNewCanvas(w, h)
            }.show()
    }

    private fun confirmNewCanvas(w: Int, h: Int) {
        buildIbisAlertDialog().setTitle("Create ${w} × ${h} canvas?")
            .setMessage("A new blank canvas will replace the current document. Save your current project first if needed.")
            .setNegativeButton("Cancel", null).setPositiveButton("Create") { _, _ ->
                canvas.createNewCanvas(w, h)
                android.widget.Toast.makeText(this, "New canvas: ${w} × ${h} px", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun selectionSessionFile() = File(filesDir, galleryProjectId?.let { "selection-session-$it.png" } ?: "selection-session.png")

    /** New and Edit are deliberately separate: New never restores an old .ava file; Edit must. */
    private fun openGalleryProject(id: String, mode: String) {
        val store = galleryStore ?: return
        val entry = store.get(id)
        if (entry == null) { Toast.makeText(this, "This artwork no longer exists", Toast.LENGTH_LONG).show(); finish(); return }
        val file = store.projectFile(id)
        when (mode) {
            GalleryStore.MODE_EDIT -> {
                if (!file.exists() && !autosaveManager.hasPendingRecovery()) {
                    Toast.makeText(this, "The saved project file is missing", Toast.LENGTH_LONG).show()
                    finish()
                    return
                }
                // The project was never saved normally (for example the app was closed or crashed during the
                // first session): the newest recovery checkpoint is loaded below instead of failing.
                if (file.exists()) {
                    isLoadingGalleryProject = true
                    val ok = try { runCatching { canvas.loadEditableProject(file) }.getOrDefault(false) }
                        finally { isLoadingGalleryProject = false }
                    if (!ok && !autosaveManager.hasPendingRecovery()) {
                        Toast.makeText(this, "Couldn't restore this artwork", Toast.LENGTH_LONG).show()
                        finish()
                        return
                    }
                }
                // Tool state is rebuilt by the Compose shell, so start editing with the brush selected.
                canvas.activeTool = CanvasTool.BRUSH
                canvas.eraserEnabled = false
            }
            GalleryStore.MODE_NEW -> canvas.createNewCanvas(entry.width, entry.height, entry.background)
            else -> {
                Toast.makeText(this, "Unknown Gallery action", Toast.LENGTH_LONG).show()
                finish()
                return
            }
        }
        // A newer per-project checkpoint is silently restored over the last Gallery save.
        // It is only promoted into Gallery after a successful normal project save.
        if (mode == GalleryStore.MODE_EDIT && autosaveManager.hasPendingRecovery()) {
            val galleryModified = file.lastModified()
            if (autosaveManager.recoveryTimestamp() > galleryModified) {
                isLoadingGalleryProject = true
                val recovered = try { runCatching { canvas.loadEditableProject(autosaveManager.recoveryFile()) }.getOrDefault(false) }
                    finally { isLoadingGalleryProject = false }
                if (recovered) {
                    hasUnsavedChanges = true
                } else if (!file.exists()) {
                    Toast.makeText(this, "Couldn't restore this artwork", Toast.LENGTH_LONG).show()
                    finish()
                    return
                }
            } else {
                autosaveManager.markProjectSaved()
            }
        } else {
            hasUnsavedChanges = false
        }
        refreshComposeLayers()
        composeEditorState.update {
            val c = androidx.compose.ui.graphics.Color(canvas.brushColor)
            it.copy(hasUnsavedChanges = hasUnsavedChanges, canUndo = canvas.canUndo, canRedo = canvas.canRedo, activeColor = c, previousColor = c, paperMode = canvas.paperMode)
        }
        // A brand-new Gallery project gets its (blank) .ava file immediately, so a crash during the first
        // session can never leave an entry that has no project file at all.
        if (mode == GalleryStore.MODE_NEW) runCatching { saveGalleryProject() }
    }

    /**
     * Writes the current artwork into the gallery: <id>.ava first (through a temp file, so a failed save never
     * destroys the previous version), then the thumbnail. Returns false only if writing really failed.
     */
    private fun saveGalleryProject(): Boolean {
        val id = galleryProjectId ?: return true
        val store = galleryStore ?: return true
        if (!::canvas.isInitialized || canvas.layers.isEmpty()) return true
        canvas.prepareForProjectSave()
        val target = store.projectFile(id)
        if (!hasUnsavedChanges && target.exists()) return true
        return try {
            syncProjectColorLibraryFromPreferences()
            val temp = File(target.parentFile, "$id.ava.tmp")
            val ok = canvas.saveEditableProject(temp)
            if (!ok || !temp.exists() || temp.length() <= 0L) { temp.delete(); return false }
            // renameTo replaces an existing file atomically; the old project is only removed if that fails,
            // and the finished temp file is kept (not deleted) if even the retry fails.
            if (!temp.renameTo(target)) {
                target.delete()
                if (!temp.renameTo(target)) return false
            }
            val composite = runCatching { canvas.renderComposite() }.getOrNull()
            runCatching { store.finishSave(id, composite) }
            composite?.takeUnless { it.isRecycled }?.recycle()
            if (::autosaveManager.isInitialized) autosaveManager.markProjectSaved()
            hasUnsavedChanges = false
            if (::composeEditorState.isInitialized) composeEditorState.update { it.copy(hasUnsavedChanges = false) }
            true
        } catch (_: Throwable) {
            false
        }
    }

    override fun onPause() {
        if (::canvas.isInitialized) {
            canvas.saveSelectionMask(selectionSessionFile())
            if (galleryProjectId != null) {
                // Save the primary Gallery project first; keep a per-project recovery checkpoint if that fails.
                if (!saveGalleryProject() && hasUnsavedChanges) {
                    autosaveManager.flush({ canvas.createProjectSnapshot() }, timeoutSeconds = 7)
                }
            } else if (hasUnsavedChanges && ::autosaveManager.isInitialized) {
                autosaveManager.flush({ canvas.createProjectSnapshot() }, timeoutSeconds = 7)
            }
        }
        super.onPause()
    }

    override fun onDestroy() {
        if (::autosaveManager.isInitialized) autosaveManager.close()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        if (::canvas.isInitialized) canvas.post { canvas.loadSelectionMask(selectionSessionFile()) }
    }


    /** Two-column floating tool palette inspired by the supplied ibis Paint X screenshot. */
    private fun showToolPopup() {
        val dialog = Dialog(this)
        val density = resources.displayMetrics.density
        fun d(v: Int) = (v * density).toInt()
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(8), d(8), d(8), d(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(218, 38, 38, 48))
                cornerRadius = d(14).toFloat()
                setStroke(d(1), Color.argb(90, 255, 255, 255))
            }
        }
        outer.addView(TextView(this).apply {
            text = "Tools"
            textSize = 17f
            setTextColor(Color.WHITE)
            setPadding(d(5), d(2), d(5), d(8))
        })
        val grid = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        fun tile(icon: String, name: String, action: () -> Unit) {
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(d(5), d(7), d(5), d(7))
                isClickable = true
                isFocusable = true
                setOnClickListener { dialog.dismiss(); action() }
                background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(Color.argb(70,255,255,255)),
                    null, null)
            }
            cell.addView(ToolPaletteIconView(this, icon), LinearLayout.LayoutParams(d(92), d(42)))
            cell.addView(TextView(this).apply {
                text = name; textSize = 11f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            })
            grid.addView(cell, GridLayout.LayoutParams().apply {
                width = d(100); height = d(74); rowSpec = GridLayout.spec(GridLayout.UNDEFINED)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED)
            })
        }
        tile("vector", "Vector") { showVectorTools() }
        tile("transform", "Transform") { showTransformControls { } }
        tile("wand", "Magic Wand") {
            canvas.activeTool = CanvasTool.MAGIC_WAND
            canvas.setSelectionEditing(false)
            composeEditorState.update { it.copy(activeTool = "magic_wand", openPopover = EditorPopover.TOOL_PROPERTIES) }
            canvasEditorBridge.publishTool()
        }
        tile("lasso", "Lasso") { canvas.activeTool = CanvasTool.LASSO; canvas.setSelectionEditing(false) }
        tile("filter", "Filter") { showIbisFilterPanel() }
        tile("adjust", "Adjust") { showAdvancedColorAdjustments() }
        tile("gradient", "Gradient Studio") { showGradientColorStudio() }
        tile("palette", "Color Studio") { showAdvancedColorStudio() }
        tile("brush", "Brush") { activateBrushTool() }
        tile("eraser", "Eraser") { activateEraserTool() }
        tile("smudge", "Smudge") { showSmudgeSettings() }
        tile("blur", "Soften") { showSoftenSettings() }
        tile("special", "Special Pen") { showSpecialPenSettings() }
        tile("bucket", "Bucket") { showBucketFillSettings() }
        tile("text", "Text") { showAdvancedTextEditor() }
        tile("frame", "Frame Divider") { canvas.activeTool = CanvasTool.FRAME_DIVIDER; info("Drag across the canvas to draw a panel divider.") }
        tile("eyedropper", "Eyedropper") {
            val modes = arrayOf("Canvas (all visible layers)", "Current Layer")
            val selected = if (canvas.eyedropperSampleMode == "Current Layer") 1 else 0
            buildIbisAlertDialog().setTitle("Eyedropper sampling")
                .setSingleChoiceItems(modes, selected) { dialog, which ->
                    canvas.eyedropperSampleMode = if (which == 1) "Current Layer" else "Canvas"
                    canvas.activeTool = CanvasTool.EYEDROPPER
                    dialog.dismiss()
                    info("${modes[which]} sampling. Tap the canvas to pick a color.")
                }.setNegativeButton("Cancel", null)
                .setPositiveButton("Advanced settings") { _, _ -> showEyedropperAdvancedSettings() }.show()
        }
        tile("canvas", "Canvas") {
            val colors = arrayOf("White", "Transparent", "Black", "Light gray", "Lavender")
            val values = intArrayOf(Color.WHITE, Color.TRANSPARENT, Color.BLACK, Color.LTGRAY, Color.rgb(125,120,245))
            buildIbisAlertDialog().setTitle("Canvas preview").setItems(colors) { _, which -> canvas.setCanvasBackground(values[which]) }.show()
        }
        val scroll = ScrollView(this).apply { addView(grid) }
        outer.addView(scroll)
        AppUiNativeTheme.apply(outer)
        dialog.setContentView(outer)
        dialog.window?.let { w ->
            w.setBackgroundDrawableResource(android.R.color.transparent)
            w.setDimAmount(0.18f)
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setLayout(d(220), d(560))
            w.setGravity(Gravity.BOTTOM or Gravity.START)
            w.attributes = w.attributes.apply { x = d(10); y = d(78) }
        }
        dialog.show()
        dialog.window?.setLayout(d(220), d(560))
        dialog.window?.setGravity(Gravity.BOTTOM or Gravity.START)
    }

    private fun info(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
    }

    /** Floating, ibis-Paint-inspired layer workspace. Artwork remains in the canvas model. */
    /** Bucket settings: controls are kept together in the Bucket popup. */

    /**
     * Compact ibis-inspired Special Pen properties strip.
     * The gear opens the detailed settings for the currently selected sub-tool.
     */
    private fun showSpecialPenSettings() {
        val ctx: android.content.Context = this
        val s = IbisScale(ctx)
        val density = resources.displayMetrics.density
        val modes = listOf("Liquify · Drag", "Liquify · Shrink", "Liquify · Expand", "Liquify · Smoothen")
        if (canvas.activeTool != CanvasTool.SPECIAL_LIQUIFY || modes.none { it == canvas.specialMode }) {
            canvas.specialMode = "Liquify · Drag"
            canvas.activeTool = CanvasTool.SPECIAL_LIQUIFY
        }
        canvas.eraserEnabled = false

        // Proportions and colours measured from ibis Paint X's compact Liquify Pen panel (see IbisSpecialPenPanel.kt).
        val dialog = Dialog(ctx)
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(s.px(15), 0, s.px(15), s.px(16))
            background = ibisRoundedBg(IbisPanelStyle.OUTER, s.f(32f), s.px(1), 0x33FFFFFF)
        }
        val header = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(
            ibisText(ctx, s, "Liquify Pen", 31f, medium = true).apply { setPadding(s.px(8), 0, 0, 0) },
            LinearLayout.LayoutParams(0, s.px(86), 1f)
        )
        header.addView(
            IbisGearView(ctx, s).apply {
                contentDescription = "Liquify settings"
                setOnClickListener { dialog.dismiss(); showLiquifySettings(canvas.specialMode) }
            },
            LinearLayout.LayoutParams(s.px(48), s.px(48)).apply { marginEnd = s.px(2) }
        )
        panel.addView(header)

        val inner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(s.px(15), s.px(16), s.px(15), s.px(19))
            background = ibisRoundedBg(IbisPanelStyle.INNER, s.f(16f))
        }
        val topRow = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        val strip = IbisLiquifyStripView(ctx, s, { i -> i < modes.size && canvas.specialMode == modes[i] }) { i ->
            if (i < modes.size) {
                canvas.specialMode = modes[i]
                canvas.activeTool = CanvasTool.SPECIAL_LIQUIFY
                canvas.invalidate()
            } else {
                Toast.makeText(ctx, "Liquify Eraser isn't available yet", Toast.LENGTH_SHORT).show()
            }
        }
        topRow.addView(strip, LinearLayout.LayoutParams(0, s.px(56), 1f))
        topRow.addView(
            IbisRoundButtonView(ctx, s, IbisRoundButtonView.Kind.TUNE).apply {
                contentDescription = "Liquify settings"
                setOnClickListener { dialog.dismiss(); showLiquifySettings(canvas.specialMode) }
            },
            LinearLayout.LayoutParams(s.px(56), s.px(56)).apply { marginStart = s.px(16) }
        )
        inner.addView(topRow)

        val value = ibisText(ctx, s, "${canvas.specialSize.toInt()}.0px", 24f, IbisPanelStyle.VALUE_TEXT).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END }
        val labelRow = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        labelRow.addView(ibisText(ctx, s, "Thickness", 27f), LinearLayout.LayoutParams(0, -1, 1f))
        labelRow.addView(value, LinearLayout.LayoutParams(-2, -1))
        inner.addView(labelRow, LinearLayout.LayoutParams(-1, s.px(40)).apply { topMargin = s.px(19); marginStart = s.px(2); marginEnd = s.px(77) })

        val slider = IbisSliderView(ctx, s, 5, 300, canvas.specialSize.toInt()) { v ->
            canvas.specialSize = v.toFloat(); value.text = "${v}.0px"; canvas.invalidate()
        }
        fun nudge(delta: Int) {
            slider.value = slider.value + delta
            canvas.specialSize = slider.value.toFloat(); value.text = "${slider.value}.0px"; canvas.invalidate()
        }
        val sliderRow = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        sliderRow.addView(
            IbisRoundButtonView(ctx, s, IbisRoundButtonView.Kind.MINUS).apply { setOnClickListener { nudge(-5) } },
            LinearLayout.LayoutParams(s.px(46), s.px(46)).apply { marginStart = s.px(4) }
        )
        sliderRow.addView(slider, LinearLayout.LayoutParams(0, s.px(48), 1f))
        sliderRow.addView(
            IbisRoundButtonView(ctx, s, IbisRoundButtonView.Kind.PLUS).apply { setOnClickListener { nudge(5) } },
            LinearLayout.LayoutParams(s.px(46), s.px(46)).apply { marginEnd = s.px(4) }
        )
        inner.addView(sliderRow, LinearLayout.LayoutParams(-1, s.px(48)).apply { topMargin = s.px(4) })
        panel.addView(inner)

        dialog.setContentView(panel)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setDimAmount(0f)
        // The reference panel is about 83% of the screen width and hugs the right edge.
        val panelWidth = s.px(598)
        dialog.show()
        dialog.window?.setLayout(panelWidth, -2)
        dialog.window?.setGravity(Gravity.BOTTOM or Gravity.END)
        // Lift the panel above Ava's persistent bottom tool strip, as before.
        dialog.window?.attributes = dialog.window?.attributes?.apply { y = (76 * density).toInt(); x = 0 }
        canvas.invalidate()
    }

    private fun showSpecialPenSelector() {
        // Custom ibis-inspired selector. The existing tool engines and setting dialogs
        // remain the source of truth; this only replaces the generic choice-list UI.
        val density = resources.displayMetrics.density
        fun d(v: Int) = (v * density).toInt()
        val dialog = Dialog(this)
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(18), d(16), d(18), d(14))
            setBackground(android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(29, 30, 36)); cornerRadius = d(22).toFloat()
                setStroke(d(1), Color.rgb(65, 67, 78))
            })
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "Special Pen"; textSize = 21f; typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply {
            text = "×"; textSize = 27f; gravity = Gravity.CENTER; setTextColor(Color.LTGRAY)
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(d(38), d(38)))
        outer.addView(header)
        outer.addView(TextView(this).apply {
            text = "Choose a special drawing tool"; textSize = 13f; setTextColor(Color.LTGRAY)
            setPadding(0, d(2), 0, d(14))
        })
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun section(title: String, subtitle: String, entries: List<Triple<String, String, Int>>) {
            content.addView(TextView(this).apply {
                text = title.uppercase(); textSize = 11f; typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(155, 164, 190)); setPadding(d(2), d(12), 0, d(7))
            })
            entries.forEach { (name, description, index) ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(d(13), d(11), d(13), d(11))
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(Color.rgb(42, 44, 53)); cornerRadius = d(13).toFloat()
                        setStroke(d(1), Color.rgb(61, 64, 76))
                    }
                    isClickable = true; isFocusable = true
                    foreground = android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(Color.argb(45, 255, 255, 255)), null, null)
                    setOnClickListener {
                        dialog.dismiss()
                        val names = arrayOf("Liquify · Drag", "Liquify · Shrink", "Liquify · Expand", "Liquify · Smoothen", "Lasso Fill", "Lasso Eraser", "Copy Pen (Relative)", "Copy Pen (Fixed)", "Copy Pen (Move)", "Parallel Gradation Pen", "Concentric Gradation Pen")
                        canvas.specialMode = names[index]
                        canvas.activeTool = when (index) {
                            in 0..3 -> CanvasTool.SPECIAL_LIQUIFY
                            4 -> CanvasTool.SPECIAL_LASSO_FILL
                            5 -> CanvasTool.SPECIAL_LASSO_ERASER
                            in 6..8 -> CanvasTool.SPECIAL_COPY
                            else -> CanvasTool.SPECIAL_GRADATION
                        }
                        if (index == 4 || index == 5) showSpecialLassoSettings(index == 5)
                        else if (index in 6..8) showCopyPenSettings(names[index])
                        else if (index in 0..3) showLiquifySettings(names[index])
                        else showGradationSettings(names[index])
                    }
                }
                card.addView(TextView(this).apply {
                    text = name; textSize = 15f; typeface = android.graphics.Typeface.DEFAULT_BOLD
                    setTextColor(Color.WHITE)
                })
                card.addView(TextView(this).apply {
                    text = description; textSize = 12f; setTextColor(Color.rgb(184, 187, 198))
                    setPadding(0, d(3), 0, 0)
                })
                content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = d(7) })
            }
        }
        section("Liquify", "Deform pixels with a pressure-like brush", listOf(
            Triple("Drag", "Push pixels in the direction of your stroke", 0),
            Triple("Shrink", "Pull the image inward around the brush", 1),
            Triple("Expand", "Push the image outward around the brush", 2),
            Triple("Smoothen", "Smooth local distortions", 3)
        ))
        section("Lasso", "Fill or erase a freehand-selected area", listOf(
            Triple("Lasso Fill", "Fill inside the lasso selection", 4),
            Triple("Lasso Eraser", "Erase inside the lasso selection", 5)
        ))
        section("Copy Pen", "Sample a source area and paint it elsewhere", listOf(
            Triple("Relative", "Copy while preserving relative source movement", 6),
            Triple("Fixed", "Copy from a fixed source position", 7),
            Triple("Move", "Move the sampled source as you paint", 8)
        ))
        section("Gradation", "Apply a color-to-transparent gradient", listOf(
            Triple("Parallel Gradation Pen", "Create a linear gradient", 9),
            Triple("Concentric Gradation Pen", "Create a radial gradient", 10)
        ))
        scroll.addView(content)
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        dialog.setContentView(outer)
        dialog.window?.let { window ->
            window.setBackgroundDrawableResource(android.R.color.transparent)
            window.setDimAmount(0.45f)
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setLayout((resources.displayMetrics.widthPixels * 0.90f).toInt(), d(600))
            window.setGravity(Gravity.CENTER)
        }
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.90f).toInt(), d(600))
    }


    private fun showSpecialLassoSettings(erase: Boolean) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        fun slider(title: String, max: Int, initial: Int, suffix: String = "", changed: (Int) -> Unit) {
            val label = TextView(this).apply { text = "$title: $initial$suffix"; setTextColor(Color.WHITE) }
            box.addView(label)
            box.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
                this.max = max; progress = initial
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) { label.text = "$title: $value$suffix"; changed(value) }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
            })
        }
        slider("Edge Feather", 40, canvas.specialLassoFeatherPx, " px") { canvas.specialLassoFeatherPx = it }
        if (!erase) slider("Fill Opacity", 100, canvas.specialLassoFillOpacityPct, "%") { canvas.specialLassoFillOpacityPct = it.coerceAtLeast(1) }
        box.addView(android.widget.CheckBox(this).apply {
            text = "Anti-aliased edges"; setTextColor(Color.WHITE); isChecked = canvas.specialLassoAntialias
            setOnCheckedChangeListener { _, checked -> canvas.specialLassoAntialias = checked }
        })
        if (erase) {
            val scopes = arrayOf("Current Layer", "All Visible Layers")
            box.addView(TextView(this).apply { text = "Erase Scope"; setTextColor(Color.WHITE); setPadding(0, dp(8), 0, 0) })
            box.addView(Spinner(this).apply {
                adapter = android.widget.ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, scopes)
                setSelection(scopes.indexOf(canvas.lassoEraserScope).coerceAtLeast(0))
                onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) { canvas.lassoEraserScope = scopes[position] }
                }
            })
        }
        buildIbisAlertDialog().setTitle(if (erase) "Lasso Eraser Settings" else "Lasso Fill Settings")
            .setView(box).setPositiveButton("Done", null).show()
    }


    private fun showCopyPenSettings(mode: String) {
        canvas.specialMode = mode
        canvas.activeTool = CanvasTool.SPECIAL_COPY

        val accent = 0xFF72B7FF.toInt()
        val panelBg = when (AppUiThemePalette.selected) { AppUiTheme.OBSIDIAN_STUDIO -> 0xFF20262E.toInt(); AppUiTheme.MATTE_STUDIO_GRAY -> 0xFF292E35.toInt(); else -> 0xFF202329.toInt() }
        fun rounded(color: Int, stroke: Int = 0, radius: Int = 14) = GradientDrawable().apply {
            setColor(color); cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1), stroke)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            setBackgroundColor(panelBg)
        }
        content.addView(TextView(this).apply {
            text = "COPY PEN · ${mode.substringAfter('(').substringBefore(')')}"
            textSize = 11f; letterSpacing = .1f
            setTextColor(accent); setPadding(0, 0, 0, dp(7))
        })
        content.addView(TextView(this).apply {
            text = "Sample from one area, then paint that image detail at another location."
            textSize = 14f; setTextColor(0xFFE8EDF4.toInt()); setPadding(0, 0, 0, dp(12))
        })
        val instruction = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(11), dp(13), dp(11))
            background = rounded(0xFF293746.toInt(), 0xFF45627D.toInt(), 12)
        }
        instruction.addView(TextView(this).apply {
            text = "HOW TO USE"; textSize = 10f; letterSpacing = .08f
            setTextColor(accent)
        })
        instruction.addView(TextView(this).apply {
            text = "1. Tap the canvas to set the source area.\n2. Drag on the destination to copy.\nThe cyan circle marks the source area."
            textSize = 12f; setTextColor(0xFFD5DEE8.toInt()); setPadding(0, dp(5), 0, 0)
        })
        content.addView(instruction)

        fun addSliderCard(title: String, description: String, max: Int, initial: Int, suffix: String = "", changed: (Int) -> Unit) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(10), dp(13), dp(8))
                background = rounded(0xFF2B3038.toInt(), 0xFF414955.toInt(), 12)
            }
            val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            val label = TextView(this).apply { text = title; textSize = 13f; setTextColor(0xFFE8EDF4.toInt()) }
            val value = TextView(this).apply {
                text = "$initial$suffix"; textSize = 13f; gravity = Gravity.CENTER
                setTextColor(accent); setPadding(dp(9), dp(4), dp(9), dp(4))
                background = rounded(0xFF1D252E.toInt(), 0xFF43566B.toInt(), 8)
            }
            header.addView(label, LinearLayout.LayoutParams(0, dp(30), 1f))
            header.addView(value)
            card.addView(header)
            card.addView(TextView(this).apply {
                text = description; textSize = 11f; setTextColor(0xFF9FAAB8.toInt())
                setPadding(0, 0, 0, dp(3))
            })
            card.addView(SeekBar(this).apply {
                this.max = max; progress = initial
                progressTintList = android.content.res.ColorStateList.valueOf(accent)
                thumbTintList = android.content.res.ColorStateList.valueOf(0xFFF1F5FA.toInt())
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFF4A515C.toInt())
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, amount: Int, fromUser: Boolean) {
                        value.text = "$amount$suffix"; changed(amount)
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            })
            val params = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) }
            content.addView(card, params)
        }
        addSliderCard("Copy Area Size", "Diameter of the sampled source area", 300, canvas.specialSize.toInt().coerceIn(0, 300), " px") {
            canvas.specialSize = it.coerceAtLeast(5).toFloat()
        }
        addSliderCard("Copy Zoom", "Enlarge or reduce the sampled image", 400, (canvas.specialCopyZoom * 100).toInt().coerceIn(0, 400), "%") {
            canvas.specialCopyZoom = it.coerceAtLeast(25) / 100f
        }
        addSliderCard("Angle Jitter", "Random rotation variation while copying", 180, canvas.specialCopyAngleJitter.coerceIn(0, 180), "°") {
            canvas.specialCopyAngleJitter = it
        }
        val guideCard = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(13), dp(8), dp(13), dp(8))
            background = rounded(0xFF2B3038.toInt(), 0xFF414955.toInt(), 12)
        }
        guideCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply { text = "Source-area guide"; textSize = 13f; setTextColor(0xFFE8EDF4.toInt()) })
            addView(TextView(this@MainActivity).apply { text = "Show the cyan source indicator on canvas"; textSize = 11f; setTextColor(0xFF9FAAB8.toInt()) })
        }, LinearLayout.LayoutParams(0, -2, 1f))
        guideCard.addView(android.widget.Switch(this).apply {
            isChecked = canvas.copyGuideVisible
            setOnCheckedChangeListener { _, checked -> canvas.copyGuideVisible = checked; canvas.invalidate() }
        })
        content.addView(guideCard, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, 0)
        }
        fun actionButton(label: String, fill: Int, textColor: Int, onClick: () -> Unit, weight: Float = 1f) {
            val button = TextView(this).apply {
                text = label; gravity = Gravity.CENTER; textSize = 12f
                setTextColor(textColor); setPadding(dp(8), dp(11), dp(8), dp(11))
                background = rounded(fill, if (fill == panelBg) 0xFF505965.toInt() else fill, 10)
                setOnClickListener { onClick() }
            }
            actions.addView(button, LinearLayout.LayoutParams(0, dp(42), weight).apply { marginEnd = dp(6) })
        }
        lateinit var dialog: AlertDialog
        actionButton("Clear Source", 0xFF353B44.toInt(), 0xFFE2E7ED.toInt(), { canvas.clearCopySource() })
        actionButton("Close", 0xFF353B44.toInt(), 0xFFE2E7ED.toInt(), { dialog.dismiss() })
        actionButton("Start Editing", accent, 0xFF101820.toInt(), {
            canvas.invalidate(); dialog.dismiss(); info("Tap once to choose the source, then drag to copy.")
        })
        content.addView(actions)
        dialog = buildIbisAlertDialog().create()
        dialog.setTitle("Copy Pen Settings")
        dialog.setView(ScrollView(this).apply { isFillViewport = true; addView(content) })
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.94f).toInt(), -2)
    }

    private fun showLiquifySettings(mode: String) {
        canvas.specialMode = mode
        canvas.activeTool = CanvasTool.SPECIAL_LIQUIFY
        val ctx: android.content.Context = this
        val s = IbisScale(ctx)
        val density = resources.displayMetrics.density
        val modes = listOf("Liquify · Drag", "Liquify · Shrink", "Liquify · Expand", "Liquify · Smoothen")
        val dialog = Dialog(ctx)

        // "Special Pen(N)" detail page, measured from ibis Paint X (see IbisSpecialPenPanel.kt).
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(s.px(14), 0, s.px(14), s.px(13))
            background = ibisRoundedBg(IbisPanelStyle.OUTER, s.f(32f), s.px(1), 0x33FFFFFF)
        }
        val header = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(
            IbisBackChevronView(ctx, s).apply {
                contentDescription = "Back"
                setOnClickListener { dialog.dismiss(); showSpecialPenSettings() }
            },
            LinearLayout.LayoutParams(s.px(52), s.px(86))
        )
        header.addView(
            ibisText(ctx, s, "Special Pen(11)", 33f, medium = true).apply { setPadding(s.px(26), 0, 0, 0) },
            LinearLayout.LayoutParams(0, s.px(86), 1f)
        )
        panel.addView(header)

        val preview = IbisPenPreviewView(ctx, s, "Liquify Pen") { modes.indexOf(canvas.specialMode).coerceAtLeast(0) }
        panel.addView(preview, LinearLayout.LayoutParams(-1, s.px(221)))

        val inner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(s.px(16), s.px(13), s.px(16), s.px(25))
            background = ibisRoundedBg(IbisPanelStyle.INNER, s.f(16f))
        }

        /** One "Label ........ value" line followed by a "(-) slider (+)" line, as in the reference. */
        fun addSliderBlock(title: String, min: Int, max: Int, initial: Int, format: (Int) -> String, step: Int, changed: (Int) -> Unit): IbisSliderView {
            val valueText = ibisText(ctx, s, format(initial), 24f, IbisPanelStyle.VALUE_TEXT).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.END }
            val labelRow = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
            labelRow.addView(ibisText(ctx, s, title, 28f), LinearLayout.LayoutParams(0, -1, 1f))
            labelRow.addView(valueText, LinearLayout.LayoutParams(-2, -1))
            inner.addView(labelRow, LinearLayout.LayoutParams(-1, s.px(40)).apply { marginEnd = s.px(77) })
            val slider = IbisSliderView(ctx, s, min, max, initial) { v -> valueText.text = format(v); changed(v) }
            fun nudge(delta: Int) { slider.value = slider.value + delta; valueText.text = format(slider.value); changed(slider.value) }
            val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(
                IbisRoundButtonView(ctx, s, IbisRoundButtonView.Kind.MINUS).apply { setOnClickListener { nudge(-step) } },
                LinearLayout.LayoutParams(s.px(46), s.px(46)).apply { marginStart = s.px(3) }
            )
            row.addView(slider, LinearLayout.LayoutParams(0, s.px(48), 1f))
            row.addView(
                IbisRoundButtonView(ctx, s, IbisRoundButtonView.Kind.PLUS).apply { setOnClickListener { nudge(step) } },
                LinearLayout.LayoutParams(s.px(46), s.px(46)).apply { marginEnd = s.px(3) }
            )
            inner.addView(row, LinearLayout.LayoutParams(-1, s.px(48)).apply { topMargin = s.px(3) })
            return slider
        }

        addSliderBlock("Strength", 1, 100, canvas.specialStrength.coerceIn(1, 100), { "$it%" }, 1) { canvas.specialStrength = it.coerceAtLeast(1); canvas.invalidate() }

        val reset = ibisText(ctx, s, "Reset", 28f).apply {
            gravity = Gravity.CENTER
            background = ibisRoundedBg(Color.BLACK, s.f(27f))
            setOnClickListener { canvas.specialStrength = 50; canvas.specialSize = 72f; canvas.specialHardness = 35; dialog.dismiss(); showLiquifySettings(canvas.specialMode) }
        }
        inner.addView(reset, LinearLayout.LayoutParams(-1, s.px(54)).apply { topMargin = s.px(22) })

        // Open band: the canvas stays visible through the translucent panel, as in the reference.
        inner.addView(View(ctx), LinearLayout.LayoutParams(-1, 0, 1f))

        inner.addView(ibisText(ctx, s, "Liquify Type", 28f), LinearLayout.LayoutParams(-1, s.px(40)))
        val strip = IbisLiquifyStripView(ctx, s, { i -> i < modes.size && canvas.specialMode == modes[i] }) { i ->
            if (i < modes.size) {
                canvas.specialMode = modes[i]
                canvas.activeTool = CanvasTool.SPECIAL_LIQUIFY
                preview.invalidate()
                canvas.invalidate()
            } else {
                Toast.makeText(ctx, "Liquify Eraser isn't available yet", Toast.LENGTH_SHORT).show()
            }
        }
        inner.addView(strip, LinearLayout.LayoutParams(-1, s.px(56)).apply { topMargin = s.px(15) })

        addSliderBlock("Thickness", 5, 300, canvas.specialSize.toInt().coerceIn(5, 300), { "$it.0px" }, 5) { canvas.specialSize = it.coerceAtLeast(5).toFloat(); canvas.invalidate() }
        panel.addView(inner, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = s.px(15) })

        dialog.setContentView(panel)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setDimAmount(0f)
        dialog.show()
        val maxHeight = (resources.displayMetrics.heightPixels * 0.92f).toInt()
        dialog.window?.setLayout(s.px(688), minOf(s.px(1168), maxHeight))
        dialog.window?.setGravity(Gravity.BOTTOM or Gravity.START)
        dialog.window?.attributes = dialog.window?.attributes?.apply { y = (76 * density).toInt(); x = s.px(8) }
    }


    private fun showGradationSettings(mode: String) {
        canvas.specialMode = mode
        canvas.activeTool = CanvasTool.SPECIAL_GRADATION
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(8)) }
        fun slider(title: String, max: Int, initial: Int, suffix: String = "", changed: (Int) -> Unit) {
            val label = TextView(this).apply { text = "$title: $initial$suffix"; setTextColor(Color.WHITE) }
            box.addView(label)
            box.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
                this.max = max; progress = initial
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) { label.text = "$title: $value$suffix"; changed(value) }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
            })
        }
        box.addView(TextView(this).apply {
            text = if (mode.contains("Concentric")) "Drag from the gradient center outward to set its radius. The active brush color fades to transparent." else "Drag in the gradient direction. The active brush color fades to transparent across the canvas."
            setTextColor(Color.LTGRAY); textSize = 13f
        })
        slider("Opacity (%)", 100, canvas.gradationOpacity) { canvas.gradationOpacity = it.coerceAtLeast(1) }
        val reverse = android.widget.CheckBox(this).apply {
            text = "Reverse gradient direction"; setTextColor(Color.WHITE); isChecked = canvas.gradationReverse
            setOnCheckedChangeListener { _, checked -> canvas.gradationReverse = checked }
        }
        box.addView(reverse)
        buildIbisAlertDialog().setTitle(mode)
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Start Editing") { _, _ -> canvas.invalidate(); info("Drag on the canvas to place the gradient. The preview appears before you release.") }
            .setNegativeButton("Close", null).show()
    }

    private fun showVectorTools() {
        val choices = arrayOf("Draw Rectangle", "Draw Ellipse", "Draw Line", "Freehand Vector Pen", "Select / Transform Objects", "Edit Vertices", "Multi-select Objects", "Select All Objects", "Duplicate Selected", "Delete Selected", "Bring to Front", "Send to Back", "Scale Up 10%", "Scale Down 10%", "Rotate 15°", "Rotate -15°", "Flip Horizontal", "Flip Vertical", "Clear Selection", "Rasterize Active Vector Layer", "Vector Eraser · Entire Line", "Vector Eraser · Up to Intersection", "Vector Eraser Size", "Add Anchor Node (longest segment; exact curve split)", "Delete Selected Anchor Node", "Convert Selected Node to Smooth", "Convert Selected Node to Corner", "Handle Mode · Smooth", "Handle Mode · Normal", "Handle Mode · Angular", "Simplify Selected Paths", "Change Selected Stroke Width / Opacity", "Apply Current Color to Selected Strokes", "Vector Eraser · Partial Erasing")
        buildIbisAlertDialog().setTitle("Vector Tools").setItems(choices) { _, which ->
            when(which) {
                0,1,2 -> { val shape=arrayOf("Rectangle","Ellipse","Line")[which]; if(canvas.vectorDocument.activeLayer()==null) canvas.addVectorLayer(); canvas.setVectorShape(shape); canvas.activeTool=CanvasTool.VECTOR_SHAPE; info("Drag on the canvas to create an editable vector $shape.") }
                3 -> {
                    if (canvas.vectorDocument.activeLayer() == null) canvas.addVectorLayer()
                    canvas.eraserEnabled = false
                    canvas.activeTool = CanvasTool.VECTOR_PEN
                    if (::composeEditorState.isInitialized) composeEditorState.update { it.copy(activeTool = "vector_pen", openPopover = EditorPopover.TOOL_PROPERTIES) }
                    canvasEditorBridge.publishTool()
                    info("Draw an editable vector path on the active Vector Layer.")
                }
                4 -> { canvas.vectorVertexEdit=false; canvas.activeTool=CanvasTool.VECTOR_SELECT; info("Tap an object to select it, then drag to move it.") }
                5 -> { canvas.vectorVertexEdit=true; canvas.activeTool=CanvasTool.VECTOR_SELECT; info("Select an object, then drag its visible endpoint nodes to edit its path.") }
                6 -> { canvas.vectorMultiSelect=!canvas.vectorMultiSelect; canvas.activeTool=CanvasTool.VECTOR_SELECT; info(if(canvas.vectorMultiSelect) "Multi-select is ON. Tap objects to add or remove them." else "Multi-select is OFF.") }
                7 -> { canvas.selectAllVectorObjects(); canvas.activeTool=CanvasTool.VECTOR_SELECT }
                8 -> { val n=canvas.duplicateSelectedVectorObjects(); info("Duplicated $n vector object(s).") }
                9 -> { canvas.deleteSelectedVectorObjects(); info("Selected vector objects deleted.") }
                10 -> canvas.moveSelectedVectorToFront()
                11 -> canvas.moveSelectedVectorToBack()
                12 -> canvas.transformSelectedVector(1.1f)
                13 -> canvas.transformSelectedVector(0.9f)
                14 -> canvas.transformSelectedVector(1f,15f)
                15 -> canvas.transformSelectedVector(1f,-15f)
                16 -> canvas.flipSelectedVector(true)
                17 -> canvas.flipSelectedVector(false)
                18 -> canvas.clearVectorSelection()
                19 -> { if(!canvas.rasterizeVectorLayer()) info("No active vector layer to rasterize.") }
                20 -> { canvas.vectorEraserMode="Entire Line"; canvas.activeTool=CanvasTool.VECTOR_ERASER; info("Vector Eraser: drag across a vector object to remove the entire line.") }
                21 -> { canvas.vectorEraserMode="Up to Intersection"; canvas.activeTool=CanvasTool.VECTOR_ERASER; info("Vector Eraser: drag across a line to erase the span up to its nearest intersection.") }
                22 -> { val input=EditText(this).apply { inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL; setText(canvas.vectorEraserSize.toInt().toString()) }; buildIbisAlertDialog().setTitle("Vector Eraser Size (px)").setView(input).setPositiveButton("Apply") { _,_-> canvas.vectorEraserSize=(input.text.toString().toFloatOrNull()?:18f).coerceIn(4f,200f) }.setNegativeButton("Cancel",null).show() }
                23 -> info(if (canvas.addAnchorToSelectedVector()) "Anchor added at the midpoint of the longest straight segment. Select the new node to edit it." else "Select a vector object containing a straight segment first.")
                24 -> info(if (canvas.deleteSelectedVectorAnchor()) "Selected anchor deleted." else "Select an anchor node first. The first Move node cannot be deleted.")
                25 -> info(if (canvas.convertSelectedVectorAnchorToSmooth()) "Node converted to a smooth Bézier node." else "Select a line or curve anchor first.")
                26 -> info(if (canvas.convertSelectedVectorAnchorToCorner()) "Node converted to a corner node." else "Select a smooth Bézier node first.")
                27 -> { canvas.updateVectorHandleMode("SMOOTH"); info("Smooth handles: aligned handles move together and keep equal lengths.") }
                28 -> { canvas.updateVectorHandleMode("NORMAL"); info("Normal handles: aligned handles move together but keep independent lengths.") }
                29 -> { canvas.updateVectorHandleMode("ANGULAR"); info("Angular handles: handles move independently.") }
                30 -> { val n=canvas.simplifySelectedVector(); info("Simplified selected paths; removed $n redundant line nodes.") }
                31 -> {
                    val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(18),dp(8),dp(18),dp(8)) }
                    val width=EditText(this).apply { inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL; hint="Stroke width (px)" }
                    val opacity=EditText(this).apply { inputType=android.text.InputType.TYPE_CLASS_NUMBER; hint="Opacity (0–255)" }
                    box.addView(width); box.addView(opacity)
                    buildIbisAlertDialog().setTitle("Vector Brush Properties").setView(box).setPositiveButton("Apply") { _,_->
                        val w=width.text.toString().toFloatOrNull(); val a=opacity.text.toString().toIntOrNull()
                        if(!canvas.updateSelectedVectorStyle(width=w,alpha=a)) info("Select an unlocked vector object first.")
                    }.setNegativeButton("Cancel",null).show()
                }
                32 -> info(if(canvas.updateSelectedVectorStyle(color=canvas.brushColor)) "Current color applied to selected vector strokes." else "Select an unlocked vector object first.")
                33 -> { canvas.vectorEraserMode="Partial Erasing"; canvas.activeTool=CanvasTool.VECTOR_ERASER; info("Partial Vector Eraser: drag over a stroke to remove only the portions under the eraser tip while preserving remaining Bézier curves.") }
            }
        }.setNegativeButton("Close",null).show()
    }

    /** Vector Eraser controls drive the existing editable-vector erasing engine. */
    private fun createVectorEraserPropertiesPanel(): android.view.View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8)) }
        box.addView(TextView(this).apply { text = "VECTOR ERASER"; textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0, dp(4), 0, dp(6)) })
        val modes = arrayOf("Partial Erasing", "Entire Line", "Up to Intersection")
        box.addView(Button(this).apply {
            isAllCaps = false; setTextColor(Color.DKGRAY)
            fun refresh() { text = "Mode: ${canvas.vectorEraserMode}" }
            refresh()
            setOnClickListener {
                buildIbisAlertDialog()
                    .setTitle("Vector Eraser Mode")
                    .setSingleChoiceItems(modes, modes.indexOf(canvas.vectorEraserMode).coerceAtLeast(0)) { dialog, which ->
                        canvas.vectorEraserMode = modes[which]; refresh(); dialog.dismiss()
                    }.show()
            }
        })
        val value = TextView(this).apply { text = "Eraser size  ${canvas.vectorEraserSize.toInt()} px"; textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0, dp(8), 0, 0) }
        box.addView(value)
        box.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
            max = 196; progress = (canvas.vectorEraserSize.toInt() - 4).coerceIn(0, 196)
            setOnSeekBarChangeListener(simpleListener { n ->
                canvas.vectorEraserSize = (n + 4).toFloat()
                value.text = "Eraser size  ${n + 4} px"
            })
        })
        box.addView(TextView(this).apply {
            text = "Erase editable vector strokes only. Partial Erasing preserves the remaining curve; Entire Line removes a crossed stroke; Up to Intersection cuts the span to the nearest crossing stroke."
            textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0, dp(8), 0, dp(4))
        })
        return ScrollView(this).apply { addView(box) }
    }

    /** Vector Pen settings use the existing vector path engine and shared foreground color. */
    private fun createVectorSelectPropertiesPanel(): android.view.View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8)) }
        box.addView(TextView(this).apply { text = "VECTOR SELECT"; textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0, dp(4), 0, dp(6)) })
        fun action(label: String, run: () -> Unit) { box.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { run(); canvas.invalidate() } }) }
        action(if (canvas.vectorMultiSelect) "Multi-select: ON" else "Multi-select: OFF") { canvas.vectorMultiSelect = !canvas.vectorMultiSelect; info(if (canvas.vectorMultiSelect) "Multi-select enabled. Tap strokes to add or remove them." else "Multi-select disabled.") }
        action(if (canvas.vectorVertexEdit) "Vertex Edit: ON" else "Vertex Edit: OFF") { canvas.vectorVertexEdit = !canvas.vectorVertexEdit; info(if (canvas.vectorVertexEdit) "Vertex editing enabled. Select a path and drag its nodes." else "Vertex editing disabled. Drag selected strokes to move them.") }
        action("Select All Vector Objects") { canvas.selectAllVectorObjects(); info("All visible vector objects selected.") }
        action("Clear Selection") { canvas.clearVectorSelection(); info("Vector selection cleared.") }
        action("Duplicate Selected") { val n = canvas.duplicateSelectedVectorObjects(); info("Duplicated $n vector object(s).") }
        action("Delete Selected") { if (!canvas.deleteSelectedVectorObjects()) info("Select a vector object first.") else info("Selected vector objects deleted.") }
        return ScrollView(this).apply { addView(box) }
    }


    /** Dedicated vertex editor controls for editable vector anchors and Bézier handles. */
    private fun createVectorVertexEditPropertiesPanel(): android.view.View {
        canvas.vectorVertexEdit = true
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8)) }
        box.addView(TextView(this).apply {
            text = "VECTOR VERTEX EDIT"; textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0, dp(4), 0, dp(6))
        })
        box.addView(TextView(this).apply {
            text = "Select a vector stroke first. Drag an anchor node to reshape the path, or drag a Bézier handle to adjust its curve."
            textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0, 0, 0, dp(8))
        })
        fun action(label: String, run: () -> Unit) {
            box.addView(Button(this).apply { text = label; isAllCaps = false; setOnClickListener { run(); canvas.invalidate() } })
        }
        action("Add Anchor Node") { info(if (canvas.addAnchorToSelectedVector()) "Anchor added. Drag the highlighted node to reshape the path." else "Select an editable vector stroke with a straight segment first.") }
        action("Delete Selected Anchor") { info(if (canvas.deleteSelectedVectorAnchor()) "Anchor deleted." else "Tap an anchor node first, then delete it.") }
        action("Convert Anchor to Smooth") { info(if (canvas.convertSelectedVectorAnchorToSmooth()) "Anchor converted to smooth." else "Select an anchor node first.") }
        action("Convert Anchor to Corner") { info(if (canvas.convertSelectedVectorAnchorToCorner()) "Anchor converted to corner." else "Select an anchor node first.") }
        val handleModes = arrayOf("SMOOTH", "NORMAL", "ANGULAR")
        action("Cycle Bézier Handle Mode (${canvas.vectorHandleMode})") {
            val next = handleModes[(handleModes.indexOf(canvas.vectorHandleMode).coerceAtLeast(0) + 1) % handleModes.size]
            canvas.updateVectorHandleMode(next); info("Bézier handle mode: $next")
        }
        action("Simplify Selected Path") {
            val removed = canvas.simplifySelectedVector()
            info(if (removed > 0) "Removed $removed redundant path point(s)." else "No redundant straight-line points found.")
        }
        action("Back to Vector Select") {
            canvas.vectorVertexEdit = false
            canvas.activeTool = CanvasTool.VECTOR_SELECT
            composeEditorState.update { it.copy(activeTool = "vector_select", openPopover = EditorPopover.TOOL_PROPERTIES) }
            canvas.invalidate()
        }
        return ScrollView(this).apply { addView(box) }
    }

    private fun createVectorPenPropertiesPanel(): android.view.View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8)) }
        val value = TextView(this).apply { text = "Stroke width  ${canvas.brushSize.toInt()} px"; setTextColor(Color.DKGRAY); textSize = 12f }
        box.addView(value)
        box.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
            max = 298; progress = (canvas.brushSize.toInt() - 2).coerceIn(0, 298)
            setOnSeekBarChangeListener(simpleListener { n ->
                canvas.brushSize = (n + 2).toFloat()
                value.text = "Stroke width  ${n + 2} px"
                canvas.invalidate()
            })
        })
        box.addView(TextView(this).apply {
            text = "Vector Pen creates editable Bézier paths on the active Vector Layer. Stroke color follows the current foreground color."
            setTextColor(Color.DKGRAY); textSize = 12f; setPadding(0, dp(8), 0, dp(4))
        })
        return ScrollView(this).apply { addView(box) }
    }

    private fun createVectorToolAccess(): VectorToolAccess = object : VectorToolAccess {
        override var penWidth: Float
            get() = canvas.brushSize
            set(v) { canvas.brushSize = v.coerceIn(2f, 300f); canvas.invalidate() }
        override var multiSelect: Boolean
            get() = canvas.vectorMultiSelect
            set(v) { canvas.vectorMultiSelect = v; canvas.invalidate() }
        override var handleMode: String
            get() = canvas.vectorHandleMode
            set(v) { canvas.updateVectorHandleMode(v); canvas.invalidate() }
        override var eraserMode: String
            get() = canvas.vectorEraserMode
            set(v) { canvas.vectorEraserMode = v }
        override var eraserSize: Float
            get() = canvas.vectorEraserSize
            set(v) { canvas.vectorEraserSize = v.coerceIn(4f, 200f) }
        override fun selectAll() { canvas.selectAllVectorObjects(); canvas.invalidate(); info("All visible vector objects selected.") }
        override fun clearSelection() { canvas.clearVectorSelection() }
        override fun duplicate() { val n = canvas.duplicateSelectedVectorObjects(); info(if (n > 0) "Duplicated $n vector object(s)." else "Select a vector object first.") }
        override fun deleteSelected() { info(if (canvas.deleteSelectedVectorObjects()) "Selected vector objects deleted." else "Select a vector object first.") }
        override fun addAnchor() { info(if (canvas.addAnchorToSelectedVector()) "Anchor added. Drag the highlighted node to reshape the path." else "Select an editable vector stroke with a straight segment first.") }
        override fun deleteAnchor() { info(if (canvas.deleteSelectedVectorAnchor()) "Anchor deleted." else "Tap an anchor node first, then delete it.") }
        override fun anchorSmooth() { info(if (canvas.convertSelectedVectorAnchorToSmooth()) "Anchor converted to smooth." else "Select an anchor node first.") }
        override fun anchorCorner() { info(if (canvas.convertSelectedVectorAnchorToCorner()) "Anchor converted to corner." else "Select an anchor node first.") }
        override fun simplify() { val n = canvas.simplifySelectedVector(); info(if (n > 0) "Removed $n redundant path point(s)." else "No redundant straight-line points found.") }
    }

    private fun createSelectByColorAccess(): SelectByColorAccess = object : SelectByColorAccess {
        override var tolerance: Int
            get() = canvas.selectByColorTolerancePct
            set(value) { canvas.selectByColorTolerancePct = value.coerceIn(0, 100); canvas.invalidate() }
        override fun reset() {
            canvas.selectByColorTolerancePct = 18
            canvas.invalidate()
        }
    }

    private fun showStage21RulerSettings() {
        val modes = arrayOf("Off", "Symmetry", "Multi-axis Symmetry", "Radial", "Parallel", "Perspective", "Perspective 2-Point", "Perspective 3-Point", "Concentric")
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)) }
        box.addView(TextView(this).apply { text = "Select a guide mode. Guides affect brush strokes only. Multi-axis symmetry repeats strokes; 2-/3-point perspective snaps strokes toward editable vanishing points. Turn on guide editing to drag VP handles."; setTextColor(Color.WHITE) })
        box.addView(Button(this).apply { text = "Guide: ${canvas.stage21RulerMode}"; isAllCaps = false; setOnClickListener {
            buildIbisAlertDialog().setTitle("Professional ruler").setSingleChoiceItems(modes, modes.indexOf(canvas.stage21RulerMode).coerceAtLeast(0)) { d, which -> canvas.setStage21Ruler(modes[which]); if (modes[which] == "Perspective 2-Point" || modes[which] == "Perspective 3-Point") canvas.resetStage27VanishingPoints(); text="Guide: ${modes[which]}"; d.dismiss() }.show()
        } })
        box.addView(Button(this).apply { text = "Symmetry axes: ${canvas.stage27SymmetryAxes}"; isAllCaps = false; setOnClickListener {
            val counts = arrayOf("2 axes", "3 axes", "4 axes", "5 axes", "6 axes", "8 axes", "12 axes")
            val nums = intArrayOf(2,3,4,5,6,8,12)
            buildIbisAlertDialog().setTitle("Multi-axis symmetry").setSingleChoiceItems(counts, nums.indexOf(canvas.stage27SymmetryAxes).coerceAtLeast(0)) { d, which -> canvas.stage27SymmetryAxes=nums[which]; text="Symmetry axes: ${nums[which]}"; d.dismiss() }.show()
        } })
        box.addView(android.widget.Switch(this).apply {
            text = "Edit perspective vanishing points"; setTextColor(Color.WHITE)
            isChecked = canvas.stage27GuideEditMode
            setOnCheckedChangeListener { _, checked -> canvas.stage27GuideEditMode = checked; info(if (checked) "Drag the VP handles on the canvas; turn this off to draw." else "Perspective guide editing disabled") }
        })
        box.addView(Button(this).apply { text = "Reset perspective points"; isAllCaps = false; setOnClickListener { canvas.resetStage27VanishingPoints(); info("Perspective vanishing points reset") } })
        box.addView(Button(this).apply { text = "Radial copies: ${canvas.stage21RadialCount}"; isAllCaps = false; setOnClickListener {
            val counts = arrayOf("4", "6", "8", "10", "12", "16", "24"); val nums=intArrayOf(4,6,8,10,12,16,24)
            buildIbisAlertDialog().setTitle("Radial segments").setSingleChoiceItems(counts, nums.indexOf(canvas.stage21RadialCount).coerceAtLeast(0)) { d, which -> canvas.stage21RadialCount=nums[which]; text="Radial copies: ${nums[which]}"; d.dismiss() }.show()
        } })
        box.addView(Button(this).apply { text = "Guide angle: ${canvas.stage21RulerAngleDegrees.toInt()}°"; isAllCaps = false; setOnClickListener {
            val angles = arrayOf("0°", "15°", "30°", "45°", "60°", "75°", "90°", "-45°", "-30°")
            val values = floatArrayOf(0f,15f,30f,45f,60f,75f,90f,-45f,-30f)
            buildIbisAlertDialog().setTitle("Guide angle").setSingleChoiceItems(angles, values.indexOfFirst { it == canvas.stage21RulerAngleDegrees }.coerceAtLeast(0)) { d, which -> canvas.stage21RulerAngleDegrees=values[which]; text="Guide angle: ${values[which].toInt()}°"; d.dismiss() }.show()
        } })
        buildIbisAlertDialog().setTitle("Professional Rulers 2.0").setView(box).setPositiveButton("Done", null).show()
    }

    private fun showBucketFillSettings() {
        canvas.eraserEnabled = false
        canvas.activeTool = CanvasTool.FILL
        composeEditorState.update { it.copy(activeTool = "bucket", openPopover = EditorPopover.TOOL_PROPERTIES) }
        canvasEditorBridge.publishTool()
    }

    private fun showLayerPanel() {
        val dialog = Dialog(this)
        val density = resources.displayMetrics.density
        fun d(v: Int) = (v * density).toInt()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(10), d(10), d(10), d(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(198, 58, 58, 62)); cornerRadius = d(18).toFloat()
                setStroke(d(1), Color.rgb(105, 105, 110))
            }
        }
        fun label(text: String, size: Float = 14f, color: Int = Color.WHITE) = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER_VERTICAL
        }
        fun button(text: String, action: () -> Unit, width: Int = 48, height: Int = 44) = TextView(this).apply {
            this.text = text; textSize = 19f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(15, 15, 17)); cornerRadius = d(7).toFloat()
            }
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(if (width < 0) width else d(width), d(height)).apply { setMargins(d(2), d(2), d(2), d(2)) }
        }
        fun refresh() { dialog.dismiss(); showLayerPanel() }
        fun info(message: String) = android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("Layer", 19f), LinearLayout.LayoutParams(0, d(38), 1f))
        header.addView(label("Ava", 12f, Color.LTGRAY))
        panel.addView(header)

        val content = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, d(6), 0, d(6)) }
        // Left thumbnail rail and quick layer creation controls.
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(d(4), d(4), d(4), d(4))
            setBackgroundColor(Color.rgb(13, 13, 15))
        }
        val activeThumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; background = TransparencyCheckerDrawable(resources.displayMetrics.density)
            canvas.layerThumbnail(canvas.activeLayerIndex, 180)?.let { setImageBitmap(it) }
        }
        left.addView(activeThumb, LinearLayout.LayoutParams(d(104), d(150)))
        left.addView(button("＋", { canvas.addPaintLayer(); refresh() }, 100, 44))
        left.addView(button("▱+", { if (!canvas.createFolder()) info("Select a layer first") else refresh() }, 100, 44))
        left.addView(button("▣+", { canvas.duplicateLayer(canvas.activeLayerIndex); refresh() }, 100, 44))
        left.addView(button("⇅", { canvas.moveLayer(canvas.activeLayerIndex, 1); refresh() }, 100, 44))
        left.addView(button("Transform", { showTransformControls { refresh() } }, 100, 42))
        left.addView(button("▧", { info("Use Add Image from the main toolbar to import an image layer") }, 100, 44))
        left.addView(button("📷", { info("Capture/import is available from Add Image") }, 100, 40))
        content.addView(left, LinearLayout.LayoutParams(d(108), -1))

        // Center stack: selection layer is a separate editing mask, not artwork.
        val center = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.argb(238, 224, 224, 224)) }
        val stackScroll = ScrollView(this)
        val stack = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val selectionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(d(5), d(5), d(5), d(5)); setBackgroundColor(if (canvas.isSelectionLayerActive()) Color.rgb(190, 207, 235) else Color.rgb(235, 235, 235))
        }
        val checker = TextView(this).apply {
            text = "▦"; textSize = 34f; gravity = Gravity.CENTER; setTextColor(Color.rgb(180, 125, 155))
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.rgb(250, 225, 237)); cornerRadius = d(6).toFloat(); setStroke(d(1), Color.GRAY) }
        }
        selectionRow.addView(checker, LinearLayout.LayoutParams(d(56), d(58)))
        val selectionText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(8), 0, 0, 0) }
        selectionText.addView(label("Selection Layer", 16f, Color.BLACK))
        selectionText.addView(label(if (canvas.hasActiveSelection()) "Selection active" else "No Selection", 13f, Color.DKGRAY))
        selectionRow.addView(selectionText, LinearLayout.LayoutParams(0, -2, 1f))
        selectionRow.setOnClickListener {
            if (!canvas.isSelectionLayerActive()) { canvas.setSelectionLayerActive(true); refresh(); return@setOnClickListener }
            buildIbisAlertDialog().setTitle("Selection Layer")
                .setItems(arrayOf("Show / hide selection overlay", "Invert selection", "Clear selection", "Selection undo", "Selection redo")) { _, which ->
                    when (which) {
                        0 -> { selectionOverlayShown = !selectionOverlayShown; canvas.setSelectionOverlayVisible(selectionOverlayShown) }
                        1 -> canvas.invertSelectionLayer()
                        2 -> canvas.clearSelectionLayer()
                        3 -> canvas.undoSelection()
                        4 -> canvas.redoSelection()
                    }
                    refresh()
                }.show()
        }
        stack.addView(selectionRow, LinearLayout.LayoutParams(-1, d(76)))

        val dragNodes = mutableMapOf<String, LayerNode>()
        fun renderTree(nodes: List<LayerNode>, depth: Int) {
            nodes.asReversed().forEach { node ->
                when (node) {
                    is LayerLeaf -> {
                        val index = canvas.layers.indexOf(node.layer)
                        if (index < 0) return@forEach
                        val layer = node.layer
                        val row = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                            setPadding(d(5 + depth * 16), d(4), d(5), d(4))
                            setBackgroundColor(if (index == canvas.activeLayerIndex && !canvas.isSelectionLayerActive()) Color.rgb(190,207,235) else Color.rgb(232,232,232))
                        }
                        val thumb = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; background = TransparencyCheckerDrawable(resources.displayMetrics.density); canvas.layerThumbnail(index, 100)?.let { setImageBitmap(it) } }
                        row.addView(thumb, LinearLayout.LayoutParams(d(48), d(52)))
                        val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(7),0,0,0) }
                        details.addView(label(layer.name + (if(layer.locked) " 🔒" else "") + (if(layer.alphaLocked) " A" else "") + (if(node.clipToBelow) " ◩" else "") + (if(node.maskBitmap?.isRecycled == false) if(node.maskEnabled) " ◧" else " ◫" else "") + (if(layer.referenceLayer) " R" else ""), 13f, Color.BLACK))
                        details.addView(label("${(layer.opacity*100).toInt()}% · ${layer.blendMode.name}", 11f, Color.DKGRAY))
                        row.addView(details, LinearLayout.LayoutParams(0,-2,1f))
                        row.addView(TextView(this).apply { text=if(layer.visible) "◉" else "○"; setTextColor(Color.DKGRAY); textSize=20f; gravity=Gravity.CENTER; setOnClickListener { canvas.setLayerVisibility(index,!layer.visible); refresh() } }, LinearLayout.LayoutParams(d(34),d(50)))
                        row.setOnClickListener { canvas.selectLayer(index); refresh() }
                        val id = "node_${System.identityHashCode(node)}"; dragNodes[id]=node
                        row.addView(TextView(this).apply {
                            text = "⋮"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(Color.DKGRAY)
                            setOnClickListener {
                                canvas.selectLayer(index)
                                buildIbisAlertDialog().setTitle(layer.name).setItems(arrayOf("Rename","Duplicate","Move up","Move down","Merge down","Delete","Transform","Reference Layer: ${if(layer.referenceLayer) "On" else "Off"}","Clear Layer","Invert Colors","Flip Horizontal","Flip Vertical","Rasterize","Extract Lineart (Remove White)","Add Reveal-All Mask","Add Hide-All Mask","${if(node.maskEnabled) "Disable" else "Enable"} Layer Mask","Invert Layer Mask","Reveal All (Mask)","Hide All (Mask)","Delete Layer Mask", "Edit Text")) { _, which ->
                                    when(which){
                                        0->renameActiveLayer{refresh()};1->{canvas.duplicateLayer(index);refresh()};2->{canvas.moveLayer(index,1);refresh()};3->{canvas.moveLayer(index,-1);refresh()};4->{ if (!canvas.mergeActiveLayerDown()) info(canvas.lastLayerOperationError.ifBlank { "Merge Down could not be completed." }); refresh() };5->confirmDeleteLayer{refresh()};6->showTransformControls{refresh()};7->{canvas.toggleReferenceLayer(index);refresh()};8->{if(!canvas.clearActiveLayer()) info("Cannot clear a locked or Alpha-Locked layer");refresh()};9->{if(!canvas.invertActiveLayerColors()) info("Layer is locked");refresh()};10->{if(!canvas.flipActiveLayer(true)) info("Layer is locked");refresh()};11->{if(!canvas.flipActiveLayer(false)) info("Layer is locked");refresh()};12->{if(!canvas.rasterizeActiveLayer()) info("Cannot rasterize this layer");refresh()};13->{if(!canvas.extractLineartRemoveWhite()) info("No white background pixels to remove, or the layer is locked");else info("White background removed");refresh()}
                                        14->{if(!canvas.createLayerMask(index,true)) info("A mask already exists or the document is not ready");refresh()}
                                        15->{if(!canvas.createLayerMask(index,false)) info("A mask already exists or the document is not ready");refresh()}
                                        16->{if(!canvas.setLayerMaskEnabled(index,!node.maskEnabled)) info("This layer has no mask");refresh()}
                                        17->{if(!canvas.invertLayerMask(index)) info("This layer has no mask");refresh()}
                                        18->{if(!canvas.fillLayerMask(index,true)) info("This layer has no mask");refresh()}
                                        19->{if(!canvas.fillLayerMask(index,false)) info("This layer has no mask");refresh()}
                                        20->{if(!canvas.deleteLayerMask(index)) info("This layer has no mask");refresh()}
                                        21->{(layer as? ImageLayer)?.takeIf { it.textData != null }?.let { showAdvancedTextEditor(it) } ?: info("This is not an editable text layer");refresh()}
                                    }
                                }.show()
                            }
                        }, LinearLayout.LayoutParams(d(30),d(50)))
                        row.setOnLongClickListener {
                            val clip = ClipData.newPlainText("ava-layer-node", id)
                            @Suppress("DEPRECATION")
                            row.startDrag(clip, View.DragShadowBuilder(row), null, 0)
                            true
                        }
                        stack.addView(row,LinearLayout.LayoutParams(-1,d(62)))
                    }
                    is LayerFolder -> {
                        val row = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; setPadding(d(5+depth*16),d(5),d(5),d(5)); setBackgroundColor(Color.rgb(198,202,210)) }
                        row.addView(label(if(node.collapsed) "▸" else "▾",18f,Color.BLACK),LinearLayout.LayoutParams(d(26),d(44)))
                        val folderThumb = ImageView(this).apply {
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            background = TransparencyCheckerDrawable(resources.displayMetrics.density)
                            canvas.layerNodeThumbnail(node, 88)?.let { setImageBitmap(it) }
                        }
                        row.addView(folderThumb, LinearLayout.LayoutParams(d(44), d(44)))
                        row.addView(label("📁  ${node.name}${if(node.maskBitmap?.isRecycled == false) if(node.maskEnabled) " ◧" else " ◫" else ""}",14f,Color.BLACK),LinearLayout.LayoutParams(0,d(44),1f))
                        row.addView(label("${node.children.size} items · ${(node.opacity*100).toInt()}% · ${node.blendMode.name}",10f,Color.DKGRAY))
                        row.setOnClickListener { canvas.toggleFolderCollapsed(node); refresh() }
                        val id="node_${System.identityHashCode(node)}"; dragNodes[id]=node
                        row.setOnLongClickListener { buildIbisAlertDialog().setTitle(node.name).setItems(arrayOf("Rename","Duplicate Folder","Delete Folder","Merge Folder","Folder Blend Mode","Folder Opacity","Move out","Reference Layer","Add Reveal-All Mask","Add Hide-All Mask","${if(node.maskEnabled) "Disable" else "Enable"} Folder Mask","Invert Folder Mask","Reveal All (Mask)","Hide All (Mask)","Delete Folder Mask")) { _, choice ->
                            when(choice){
                                0->{val input=EditText(this).apply{setText(node.name)};buildIbisAlertDialog().setTitle("Rename folder").setView(input).setPositiveButton("Save"){_,_->canvas.renameFolder(node,input.text.toString());refresh()}.setNegativeButton("Cancel",null).show()}
                                1->{canvas.duplicateFolder(node);refresh()}
                                2->{buildIbisAlertDialog().setMessage("Delete folder and its contents?").setPositiveButton("Delete"){_,_->canvas.deleteFolder(node);refresh()}.setNegativeButton("Cancel",null).show()}
                                3->{canvas.mergeFolderWithHistory(node);refresh()}
                                4->{val modes=FolderBlendMode.values();buildIbisAlertDialog().setTitle("Folder blend mode").setItems(modes.map{it.name.replace('_',' ')}.toTypedArray()){_,m->canvas.setFolderBlendMode(node,modes[m]);refresh()}.show()}
                                5->{val seek=SeekBar(this).apply{ Studio.styleSeekBar(this);max=100;progress=(node.opacity*100).toInt()};buildIbisAlertDialog().setTitle("Folder opacity").setView(seek).setPositiveButton("Apply"){_,_->canvas.setFolderOpacity(node,seek.progress/100f);refresh()}.setNegativeButton("Cancel",null).show()}
                                6->{canvas.moveNode(node,null,canvas.currentLayerTree().roots.size);refresh()}
                                7->{val on=canvas.toggleFolderReference(node);info(if(on)"Folder is a Reference Layer" else "Reference Layer off");refresh()}
                                8->{if(!canvas.createFolderMask(node,true)) info("A folder mask already exists or the document is not ready");refresh()}
                                9->{if(!canvas.createFolderMask(node,false)) info("A folder mask already exists or the document is not ready");refresh()}
                                10->{if(!canvas.setFolderMaskEnabled(node,!node.maskEnabled)) info("This folder has no mask");refresh()}
                                11->{if(!canvas.invertFolderMask(node)) info("This folder has no mask");refresh()}
                                12->{if(!canvas.fillFolderMask(node,true)) info("This folder has no mask");refresh()}
                                13->{if(!canvas.fillFolderMask(node,false)) info("This folder has no mask");refresh()}
                                14->{if(!canvas.deleteFolderMask(node)) info("This folder has no mask");refresh()}
                            }
                        }.show(); true }
                        row.setOnDragListener { _, event ->
                            when(event.action){
                                android.view.DragEvent.ACTION_DRAG_STARTED -> true
                                android.view.DragEvent.ACTION_DROP -> { val moving=dragNodes[event.clipData.getItemAt(0).text.toString()]; if(moving!=null) canvas.moveNode(moving,node,node.children.size); refresh(); true }
                                else -> true
                            }
                        }
                        stack.addView(row,LinearLayout.LayoutParams(-1,d(52)))
                        if(!node.collapsed) renderTree(node.children,depth+1)
                    }
                    is AdjustmentLayerNode -> {
                        val row = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL; setPadding(d(10+depth*16),d(5),d(6),d(5)); setBackgroundColor(Color.rgb(225,218,240)) }
                        row.addView(label(if(node.kind==AdjustmentKind.CURVES) "〰  ${node.name}" else "◉  ${node.name}",14f,Color.BLACK),LinearLayout.LayoutParams(0,d(42),1f))
                        row.addView(label("${(node.opacity*100).toInt()}%",11f,Color.DKGRAY))
                        row.addView(TextView(this).apply { text=if(node.visible) "◉" else "○"; textSize=19f; gravity=Gravity.CENTER; setTextColor(Color.DKGRAY); setOnClickListener { node.visible=!node.visible; canvas.invalidate(); refresh() } },LinearLayout.LayoutParams(d(34),d(42)))
                        row.setOnClickListener { editAdjustmentLayer(node) { refresh() } }
                        row.setOnLongClickListener { buildIbisAlertDialog().setTitle(node.name).setItems(arrayOf("Edit Adjustment","Rename","Delete Adjustment","Opacity")){_,choice-> when(choice){
                            0->editAdjustmentLayer(node){refresh()}
                            1->{val input=EditText(this).apply{setText(node.name)};buildIbisAlertDialog().setTitle("Rename adjustment").setView(input).setPositiveButton("Save"){_,_->node.name=input.text.toString().ifBlank{"Adjustment"};canvas.invalidate();refresh()}.setNegativeButton("Cancel",null).show()}
                            2->{buildIbisAlertDialog().setMessage("Delete this adjustment layer?").setPositiveButton("Delete"){_,_->canvas.currentLayerTree().findParent(node)?.remove(node);canvas.invalidate();refresh()}.setNegativeButton("Cancel",null).show()}
                            3->{val seek=SeekBar(this).apply{ Studio.styleSeekBar(this);max=100;progress=(node.opacity*100).toInt()};buildIbisAlertDialog().setTitle("Adjustment opacity").setView(seek).setPositiveButton("Apply"){_,_->node.opacity=seek.progress/100f;canvas.invalidate();refresh()}.setNegativeButton("Cancel",null).show()}
                        }}.show(); true }
                        stack.addView(row,LinearLayout.LayoutParams(-1,d(50)))
                    }
                }
            }
        }
        renderTree(canvas.currentLayerTree().roots,0)

        // Vector layers are stored in their own VectorDocument, separate from raster layers.
        // Keep them visible and selectable in the same Layers panel without rasterizing them.
        val vectorHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(8), d(7), d(6), d(7))
            setBackgroundColor(Color.rgb(210, 220, 235))
        }
        vectorHeader.addView(label("Vector Layers", 14f, Color.BLACK), LinearLayout.LayoutParams(0, d(38), 1f))
        vectorHeader.addView(TextView(this).apply {
            text = "+ Add Vector Layer"; textSize = 12f; gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(55, 91, 145)); cornerRadius = d(6).toFloat()
            }
            setPadding(d(10), d(7), d(10), d(7))
            setOnClickListener {
                val number = canvas.vectorDocument.layers.size + 1
                canvas.addVectorLayer("Vector Layer $number")
                canvas.invalidate()
                info("Vector Layer $number created and selected")
                refresh()
            }
        }, LinearLayout.LayoutParams(-2, d(34)))
        stack.addView(vectorHeader, LinearLayout.LayoutParams(-1, d(48)))

        canvas.vectorDocument.layers.forEachIndexed { vectorIndex, vectorLayer ->
            val selected = vectorIndex == canvas.vectorDocument.activeLayerIndex
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(d(9), d(5), d(8), d(5))
                setBackgroundColor(if (selected) Color.rgb(177, 205, 240) else Color.rgb(232, 236, 242))
                setOnClickListener {
                    canvas.vectorDocument.activeLayerIndex = vectorIndex
                    canvas.invalidate()
                    info("${vectorLayer.name} selected")
                    refresh()
                }
            }
            row.addView(TextView(this).apply {
                text = "⌁"; textSize = 25f; gravity = Gravity.CENTER
                setTextColor(Color.rgb(48, 83, 135))
            }, LinearLayout.LayoutParams(d(48), d(48)))
            val details = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(vectorLayer.name + if (vectorLayer.locked) " 🔒" else "", 13f, Color.BLACK))
                addView(label("${vectorLayer.objects.size} vector object(s) · ${(vectorLayer.opacity * 100).toInt()}%", 11f, Color.DKGRAY))
            }
            row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(TextView(this).apply {
                text = if (vectorLayer.visible) "◉" else "○"
                textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.DKGRAY)
                setOnClickListener {
                    vectorLayer.visible = !vectorLayer.visible
                    canvas.invalidate()
                    refresh()
                }
            }, LinearLayout.LayoutParams(d(36), d(48)))
            stack.addView(row, LinearLayout.LayoutParams(-1, d(58)))
        }

        stack.setOnDragListener { _, event ->
            if(event.action==android.view.DragEvent.ACTION_DROP){ val moving=dragNodes[event.clipData.getItemAt(0).text.toString()]; if(moving!=null) canvas.moveNode(moving,null,canvas.currentLayerTree().roots.size); refresh(); true } else true
        }
        stackScroll.addView(stack)
        center.addView(stackScroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val bgRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(d(6), d(4), d(6), d(4)); setBackgroundColor(Color.rgb(215, 215, 215)) }
        bgRow.addView(label("Canvas Preview", 13f, Color.BLACK), LinearLayout.LayoutParams(0, d(38), 1f))
        bgRow.addView(button("●", { showCanvasBackgroundMenu() }, 38, 38))
        bgRow.addView(button("▦", { canvas.paperMode = 1; refresh() }, 38, 38))
        bgRow.addView(button("▧", { canvas.paperMode = 2; refresh() }, 38, 38))
        bgRow.addView(button("▤", { canvas.paperMode = 3; refresh() }, 38, 38))
        center.addView(bgRow)
        content.addView(center, LinearLayout.LayoutParams(0, -1, 1f))

        // Right-side icon strip, like the reference panel.
        val right = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(2), d(4), d(2), d(4)); setBackgroundColor(Color.BLACK) }
        right.addView(button("▦", { canvas.duplicateLayer(canvas.activeLayerIndex); refresh() }, 42, 48))
        right.addView(button("◐", { chooseLayerBlendMode { refresh() } }, 42, 48))
        right.addView(button("↕", { canvas.moveLayer(canvas.activeLayerIndex, 1); refresh() }, 42, 48))
        right.addView(button("⇩", { if (!canvas.mergeActiveLayerDown()) info(canvas.lastLayerOperationError.ifBlank { "Merge Down could not be completed." }); refresh() }, 42, 48))
        right.addView(button("▤", { confirmDeleteLayer { refresh() } }, 42, 48))
        right.addView(button("FX", { chooseLayerFx { refresh() } }, 42, 48))
        // Quick Invert Colors action for the currently selected layer.
        right.addView(button("◍", {
            if (!canvas.invertActiveLayerColors()) info("Cannot invert this layer while it is locked or unsupported")
            refresh()
        }, 42, 48))
        right.addView(button("Adj", {
            buildIbisAlertDialog().setTitle("Add Adjustment Layer").setItems(arrayOf("Curves", "Hue / Saturation")) { _, which ->
                val node = canvas.addAdjustmentLayer(if(which==0) AdjustmentKind.CURVES else AdjustmentKind.HUE_SATURATION)
                editAdjustmentLayer(node) { refresh() }; refresh()
            }.show()
        }, 42, 48))
        right.addView(button("⋮", {
            buildIbisAlertDialog().setItems(arrayOf("Rename", "Duplicate", "Move up", "Move down", "Merge down", "Delete", "Transform / flip", "Clear Layer", "Invert Layer Colors", "Flip Horizontal", "Flip Vertical", "Rasterize", "Toggle Reference Layer", "Extract Lineart (Remove White)")) { _, which ->
                when (which) {
                    0 -> renameActiveLayer { refresh() }
                    1 -> { canvas.duplicateLayer(canvas.activeLayerIndex); refresh() }
                    2 -> { canvas.moveLayer(canvas.activeLayerIndex, 1); refresh() }
                    3 -> { canvas.moveLayer(canvas.activeLayerIndex, -1); refresh() }
                    4 -> { if (!canvas.mergeActiveLayerDown()) info(canvas.lastLayerOperationError.ifBlank { "Merge Down could not be completed." }); refresh() }
                    5 -> confirmDeleteLayer { refresh() }
                    6 -> showTransformControls { refresh() }
                    7 -> { if(!canvas.clearActiveLayer()) info("Cannot clear a locked or Alpha-Locked layer"); refresh() }
                    8 -> { canvas.invertActiveLayerColors(); refresh() }
                    9 -> { canvas.flipActiveLayer(true); refresh() }
                    10 -> { canvas.flipActiveLayer(false); refresh() }
                    11 -> { if(!canvas.rasterizeActiveLayer()) info("Could not rasterize this layer"); refresh() }
                    12 -> { val on=canvas.toggleReferenceLayer(canvas.activeLayerIndex); info(if(on)"Reference Layer on" else "Reference Layer off"); refresh() }
                    13 -> { if(!canvas.extractLineartRemoveWhite()) info("No white background pixels to remove, or the layer is locked") else info("White background removed"); refresh() }
                }
            }.show()
        }, 42, 48))
        content.addView(right, LinearLayout.LayoutParams(d(46), -1))
        panel.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        // Bottom controls: undo, lock, blend mode and opacity.
        val selected = canvas.layers.getOrNull(canvas.activeLayerIndex)
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d(4), d(5), d(4), d(2)); setBackgroundColor(Color.argb(235, 25, 25, 27)) }
        val topControls = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        topControls.addView(button("↶", { canvas.undo(); refresh() }, 48, 42))
        topControls.addView(button(if (selected?.locked == true) "🔒" else "▣", {
            selected?.let { canvas.setLayerLocked(canvas.activeLayerIndex, !it.locked); refresh() }
        }, 48, 42))
        topControls.addView(button(if (selected?.alphaLocked == true) "A✓" else "A", {
            if (canvas.toggleAlphaLock(canvas.activeLayerIndex)) info("Alpha Lock on") else info("Alpha Lock off or unavailable for this layer")
            refresh()
        }, 48, 42))
        topControls.addView(button(if (selected?.clipToBelow == true || (selected as? PaintLayer)?.clipToBase == true) "◩✓" else "◩", {
            val enabled = canvas.toggleClipping(canvas.activeLayerIndex)
            if (canvas.activeLayerIndex == 0) info("Clipping needs a layer beneath the active layer") else info(if (enabled) "Clipping on" else "Clipping off")
            refresh()
        }, 48, 42))
        topControls.addView(button(if(selected?.referenceLayer == true) "R✓" else "R", { val on=canvas.toggleReferenceLayer(canvas.activeLayerIndex); info(if(on) "Reference Layer on" else "Reference Layer off"); refresh() }, 48, 42))
        val blend = TextView(this).apply {
            text = selected?.blendMode?.name?.replace('_', ' ') ?: "Normal"; textSize = 15f; gravity = Gravity.CENTER
            setTextColor(Color.BLACK); background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = d(6).toFloat() }
            setOnClickListener { chooseLayerBlendMode { refresh() } }
        }
        topControls.addView(blend, LinearLayout.LayoutParams(0, d(42), 1f).apply { setMargins(d(6), 0, d(4), 0) })
        panel.addView(controls)
        controls.addView(topControls)
        val opacityRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(d(5), d(3), d(5), 0) }
        val opacityRowText = label("${((selected?.opacity ?: 1f) * 100).toInt()}%", 12f)
        opacityRow.addView(opacityRowText, LinearLayout.LayoutParams(d(42), d(34)))
        opacityRow.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
            max = 100; progress = ((selected?.opacity ?: 1f) * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) { canvas.setLayerOpacity(canvas.activeLayerIndex, value / 100f); opacityRowText.text = "$value%" }
                }
                override fun onStartTrackingTouch(bar: SeekBar?) { canvas.beginHistoryTransaction("Layer Opacity") }
                override fun onStopTrackingTouch(bar: SeekBar?) { canvas.endHistoryTransaction() }
            })
        }, LinearLayout.LayoutParams(0, d(34), 1f))
        opacityRow.addView(button("＋", { selected?.let { canvas.setLayerOpacity(canvas.activeLayerIndex, (it.opacity + .1f).coerceAtMost(1f)); refresh() } }, 36, 34))
        controls.addView(opacityRow)
        panel.addView(button("Close", { dialog.dismiss() }, -1, 38))

        AppUiNativeTheme.apply(panel)
        dialog.setContentView(panel)
        dialog.setOnDismissListener { refreshComposeLayers() }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * .97f).toInt(), (resources.displayMetrics.heightPixels * .76f).toInt())
    }

    private fun syncBrushEraserState() {
        if (!::canvas.isInitialized) return
        brushEraserState.syncFromCanvas(canvas, selectedBrushStyle)
        if (::brushEraserToggleButton.isInitialized) {
            brushEraserToggleButton.setToolActive(canvas.activeTool == CanvasTool.BRUSH)
        }
        syncToolSelectorState()
    }

    private fun toggleBrushEraser() {
        brushEraserState.toggleBrushEraser(canvas, selectedBrushStyle) { style ->
            saveCurrentBrushProfile()
            selectedBrushStyle = style
            canvas.brushStyle = style
            loadBrushProfile(style)
        }
        syncBrushEraserState()
    }

    private fun activateBrushTool() {
        brushEraserState.syncFromCanvas(canvas, selectedBrushStyle)
        brushEraserState.activateBrush(canvas) { style ->
            selectedBrushStyle = style
            canvas.brushStyle = style
            loadBrushProfile(style)
        }
        syncBrushEraserState()
    }

    private fun activateEraserTool() {
        brushEraserState.syncFromCanvas(canvas, selectedBrushStyle)
        brushEraserState.activateEraser(canvas)
        syncBrushEraserState()
    }

    private fun syncToolSelectorState() {
        if (!::canvas.isInitialized) return
        toolSelectorState.syncFromCanvas(canvas)
        if (::toolSelectorButton.isInitialized) {
            val icon = TOOLS_LIST.firstOrNull { it.id == toolSelectorState.selectedToolId }?.icon ?: "brush"
            toolSelectorButton.setSelectedTool(icon, toolSelectorState.isToolDrawerOpen)
        }
    }

    private fun currentPropertiesToolId(): String {
        if (canvas.activeTool == CanvasTool.BRUSH) return if (canvas.eraserEnabled) "eraser" else "brush"
        return when (canvas.activeTool) {
            CanvasTool.SMUDGE -> "smudge"
            CanvasTool.SOFTEN -> "blur"
            CanvasTool.HEALING_CLONE -> toolSelectorState.selectedToolId.takeIf { it == "healing" || it == "clone" } ?: "clone"
            CanvasTool.FILL, CanvasTool.SURROUNDING_FILL, CanvasTool.SURROUNDING_ERASER -> "bucket"
            CanvasTool.MAGIC_WAND -> "magic_wand"
            else -> toolSelectorState.selectedToolId
        }
    }

    private fun toggleColorWindow() {
        if (colorWindowPopup?.isShowing == true) {
            colorWindowPopup?.dismiss(); colorWindowPopup = null
            return
        }
        toolPropertiesPopup?.dismiss(); toolPropertiesPopup = null; toolPropertiesButton.setOpened(false)
        closeToolSelectPopover()
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false); stabilizerState.isPopoverOpen = false
        closeShapeToolPopup()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false); rulerState.isPopoverOpen = false
        val prefs = getSharedPreferences("ava_color_palette_v1", MODE_PRIVATE)
        if (paletteColors.size <= 11) {
            val saved = prefs.getString("colors", null)
            if (!saved.isNullOrBlank()) try {
                val array = JSONArray(saved)
                for (i in 0 until array.length()) { val c = array.getInt(i); if (c !in paletteColors) paletteColors.add(c) }
            } catch (_: Exception) { }
        }
        val panel = ColorWindowPopover(this, canvas.brushColor, previousColor, paletteColors, ::dp,
            onColorChanged = { color ->
                if (canvas.brushColor != color) previousColor = canvas.brushColor
                canvas.brushColor = color
                canvas.eyedropperColorHistory.remove(color)
                canvas.eyedropperColorHistory.add(0, color)
                while (canvas.eyedropperColorHistory.size > 20) canvas.eyedropperColorHistory.removeAt(canvas.eyedropperColorHistory.lastIndex)
                canvas.invalidate()
                colorSwatchButton.setColor(color)
            },
            onSaveColor = { color ->
                if (color !in paletteColors) paletteColors.add(color)
                prefs.edit().putString("colors", JSONArray(paletteColors).toString()).apply()
            },
            onPickFromCanvas = {
                previousColor = canvas.brushColor
                isEyedropperActive = true
                canvas.eyedropperReturnTool = canvas.activeTool
                canvas.eyedropperReturnEraserEnabled = canvas.eraserEnabled
                canvas.activeTool = CanvasTool.EYEDROPPER
                canvas.eraserEnabled = false
                canvas.invalidate()
                colorWindowPopup?.dismiss(); colorWindowPopup = null
                colorSwatchButton.setOpened(false)
                Toast.makeText(this, "Tap the canvas to pick a color", Toast.LENGTH_SHORT).show()
            }
        )
        // Match the compact ibis-style floating color window: nearly square in
        // proportion, but leave more of the canvas visible around it.
        val width = (resources.displayMetrics.widthPixels * .90f).toInt()
        val maxHeight = (resources.displayMetrics.heightPixels * .82f).toInt()
        // Do not run the generic theme adapter over this view: it was recoloring
        // the dedicated ibis-style dark panel into a light card in some themes.
        val scroller = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, 0, 0, 0)
            setBackgroundColor(Color.TRANSPARENT)
            addView(panel, android.widget.FrameLayout.LayoutParams(-1, -2))
        }
        scroller.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST))
        val height = scroller.measuredHeight.coerceAtMost(maxHeight)
        val popup = PopupWindow(scroller, width, height, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(14).toFloat()
            setOnDismissListener { colorSwatchButton.setOpened(false); colorWindowPopup = null }
        }
        colorWindowPopup = popup
        colorSwatchButton.setOpened(true)
        popup.showAsDropDown(colorSwatchButton, -dp(140), -(height + colorSwatchButton.height + dp(6)), Gravity.TOP or Gravity.START)
    }

    private fun toggleToolProperties() {
        if (toolPropertiesPopup?.isShowing == true) {
            toolPropertiesPopup?.dismiss()
            return
        }
        // Keep all floating tool panels mutually exclusive.
        closeToolSelectPopover()
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false); stabilizerState.isPopoverOpen = false
        closeShapeToolPopup()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false); rulerState.isPopoverOpen = false
        val toolId = currentPropertiesToolId()
        // Healing and Clone Stamp use the Compose selector panels. Never open the
        // legacy native ToolPropertiesPopup for these tools from the context button.
        if ((toolId == "healing" || toolId == "clone") && ::composeEditorState.isInitialized) {
            composeEditorState.update { it.copy(activeTool = toolId, openPopover = EditorPopover.TOOL_PROPERTIES) }
            return
        }
        toolPropertiesState.colorTolerance = (canvas.fillTolerancePct * 255f / 100f).toInt().coerceIn(0, 255)
        toolPropertiesState.expandShrinkPx = canvas.fillGrowPx.coerceIn(-10, 10)
        toolPropertiesState.fallbackStrength = canvas.strength
        toolPropertiesState.fallbackSize = when (canvas.activeTool) { CanvasTool.SMUDGE -> canvas.smudgeSize.toInt(); CanvasTool.SOFTEN -> canvas.softenSize.toInt(); CanvasTool.HEALING_CLONE -> canvas.healingCloneSize.toInt(); else -> canvas.brushSize.toInt() }
        val panel = ToolPropertiesPopup(
            this, toolId, canvas, toolPropertiesState, brushEraserState,
            selectedBrushPreset = { selectedBrushStyle },
            selectBrushPreset = { style ->
                saveCurrentBrushProfile()
                selectedBrushStyle = style
                canvas.brushStyle = style
                loadBrushProfile(style)
                brushEraserState.brushSettings.preset = style
            },
            onChanged = {
                if (toolId == "brush" || toolId == "eraser") brushEraserState.syncFromCanvas(canvas, selectedBrushStyle)
                canvas.invalidate()
            },
            dp = ::dp
        )
        AppUiNativeTheme.apply(panel)
        panel.measure(android.view.View.MeasureSpec.makeMeasureSpec(dp(300), android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED))
        val popup = PopupWindow(panel, dp(300), android.view.ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            setOnDismissListener {
                toolPropertiesState.isPopupOpen = false
                if (::toolPropertiesButton.isInitialized) toolPropertiesButton.setOpened(false)
                toolPropertiesPopup = null
            }
        }
        toolPropertiesPopup = popup
        toolPropertiesState.isPopupOpen = true
        toolPropertiesButton.setOpened(true)
        val location = IntArray(2)
        toolPropertiesButton.getLocationOnScreen(location)
        val y = (location[1] - panel.measuredHeight - dp(8)).coerceAtLeast(dp(4))
        popup.showAtLocation(toolPropertiesButton, Gravity.TOP or Gravity.LEFT, location[0].coerceAtMost(resources.displayMetrics.widthPixels - dp(304)), y)
    }

    private fun toggleToolSelect() {
        toolPropertiesPopup?.dismiss(); toolPropertiesPopup = null
        if (toolSelectPopover?.isShowing == true) {
            toolSelectPopover?.dismiss()
            toolSelectPopover = null
            return
        }
        // Keep the top toolbar's floating panels mutually exclusive.
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false); stabilizerState.isPopoverOpen = false
        closeShapeToolPopup()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false); rulerState.isPopoverOpen = false
        toolSelectorState.syncFromCanvas(canvas)
        toolSelectorState.isToolDrawerOpen = true
        syncToolSelectorState()
        val popup = ToolSelectPopover(
            this,
            toolSelectorState.selectedToolId,
            onSelected = { item -> handleToolSelection(item) },
            onClosed = {
                toolSelectorState.isToolDrawerOpen = false
                toolSelectPopover = null
                syncToolSelectorState()
            },
            dp = ::dp
        )
        toolSelectPopover = popup
        popup.showAtBottomLeft(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
    }

    private fun handleToolSelection(item: ToolMetadata) {
        toolSelectorState.select(item.id, item.canvasTool)
        // Keep the Compose tool selector and context-settings button in sync even for
        // one-shot tools (Text, Filter, Canvas, Settings) that do not change CanvasTool.
        if (::composeEditorState.isInitialized) {
            composeEditorState.update { it.copy(activeTool = item.id, openPopover = null) }
        }
        if (::composeEditorState.isInitialized && item.id != "transform" && canvas.isGestureTransformActive()) {
            canvas.confirmGestureTransform()
            composeEditorState.endTransformRotation()
        }
        when (item.id) {
            "transform" -> { val route = composeSetTool; if (route != null) route("transform") else showLayerPanel() }
            "healing", "clone" -> {
                canvas.eraserEnabled = false
                canvas.healingCloneMode = if (item.id == "healing") "Healing" else "Clone"
                canvas.resetHealingCloneSource()
                canvas.activeTool = CanvasTool.HEALING_CLONE
                info("Tap a clean source area once, then paint over the area to fix.")
            }
            "magic_wand" -> { canvas.activeTool = CanvasTool.MAGIC_WAND; canvas.setSelectionEditing(false) }
            "lasso" -> {
                canvas.eraserEnabled = false
                canvas.activeTool = CanvasTool.LASSO
                canvas.setSelectionEditing(false)
                composeEditorState.update { it.copy(activeTool = "lasso", openPopover = EditorPopover.TOOL_PROPERTIES) }
                canvasEditorBridge.publishTool()
            }
            "filter" -> {
                composeEditorState.update { it.copy(activeTool = "filter", openPopover = null) }
                showIbisFilterPanel()
            }
            "brush" -> activateBrushTool()
            "eraser" -> activateEraserTool()
            "smudge" -> { canvas.eraserEnabled = false; canvas.activeTool = CanvasTool.SMUDGE; canvasEditorBridge.publishTool() }
            "blur" -> { canvas.eraserEnabled = false; canvas.activeTool = CanvasTool.SOFTEN; canvas.invalidate(); canvasEditorBridge.publishTool() }
            "vector" -> {
                if (canvas.vectorDocument.activeLayer() == null) canvas.addVectorLayer()
                canvas.eraserEnabled = false
                canvas.vectorVertexEdit = false
                canvas.activeTool = CanvasTool.VECTOR_PEN
                composeEditorState.update { it.copy(activeTool = "vector_pen", openPopover = EditorPopover.TOOL_PROPERTIES) }
                canvasEditorBridge.publishTool()
                info("Draw editable paths on the active Vector Layer.")
            }
            "special" -> showSpecialPenSettings()
            "bucket" -> showBucketFillSettings()
            "text" -> {
                // Custom Compose dialog (AddTextDialog.kt) replaces the stock Android AlertDialog.
                composeEditorState.update { it.copy(showTextDialog = true, openPopover = null) }
            }
            "frame_divider" -> { canvas.activeTool = CanvasTool.FRAME_DIVIDER; info("Drag across the canvas to draw a panel divider.") }
            "eyedropper" -> {
                composeEyedropperPreviousTool = composeEditorState.state.activeTool.takeIf { it != "eyedropper" } ?: "brush"
                canvas.eyedropperReturnTool = canvas.activeTool
                canvas.eyedropperReturnEraserEnabled = canvas.eraserEnabled
                canvas.eraserEnabled = false
                canvas.activeTool = CanvasTool.EYEDROPPER
                composeEditorState.update { it.copy(activeTool = "eyedropper", isEyedropperActive = true, openPopover = EditorPopover.TOOL_PROPERTIES) }
                canvasEditorBridge.publishTool()
                info("Eyedropper ready. Tap the canvas to sample a color.")
            }
            "canvas" -> showCanvasBackgroundMenu()
            "settings" -> showToolSettingsMenu()
        }
        syncBrushEraserState()
        syncToolSelectorState()
        // Only canvas-backed selections should overwrite the selected tool id from the
        // canvas. Text, Filter, Canvas, and Settings are contextual/one-shot tools.
        if (::canvasEditorBridge.isInitialized &&
            (item.canvasTool != null || item.id in setOf("transform", "healing", "clone"))) {
            canvasEditorBridge.publishTool()
        }
    }

    private fun showCanvasBackgroundMenu() {
        // Custom compact panel replaces the old Android single-choice list.
        val options = listOf(
            Triple("White", Color.WHITE, "Display preview only"),
            Triple("Transparent", Color.TRANSPARENT, "Show transparency"),
            Triple("Black", Color.BLACK, "Display preview only"),
            Triple("Light gray", Color.LTGRAY, "Display preview only"),
            Triple("Lavender", Color.rgb(125, 120, 245), "Display preview only")
        )
        val dialog = Dialog(this)
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.rgb(35, 35, 39))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(75, 75, 82))
            }
        }
        TextView(this).apply {
            text = "CANVAS PREVIEW"
            textSize = 11f
            letterSpacing = 0.12f
            setTextColor(Color.LTGRAY)
        }.also { outer.addView(it) }
        TextView(this).apply {
            text = "Choose a preview appearance"
            textSize = 21f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, dp(4), 0, dp(14))
        }.also { outer.addView(it) }
        val grid = GridLayout(this).apply { columnCount = 2; useDefaultMargins = false }
        options.forEach { (label, color, subtitle) ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(10), dp(8), dp(10))
                background = GradientDrawable().apply {
                    setColor(Color.rgb(48, 48, 53)); cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), Color.rgb(78, 78, 85))
                }
                setOnClickListener { canvas.setCanvasBackground(color); dialog.dismiss() }
            }
            val preview = View(this).apply {
                background = GradientDrawable().apply {
                    setColor(if (color == Color.TRANSPARENT) Color.WHITE else color)
                    cornerRadius = dp(8).toFloat()
                    setStroke(dp(1), if (color == Color.BLACK) Color.DKGRAY else Color.rgb(145, 145, 145))
                }
            }
            card.addView(preview, LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(10) })
            val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            TextView(this).apply { text = label; textSize = 14f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(Color.WHITE) }.also { labels.addView(it) }
            TextView(this).apply { text = subtitle; textSize = 10f; setTextColor(Color.LTGRAY) }.also { labels.addView(it) }
            card.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
            val params = GridLayout.LayoutParams().apply {
                width = 0; height = dp(64); columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }
            grid.addView(card, params)
        }
        outer.addView(grid)
        TextView(this).apply {
            text = "Preview only. Exported images keep transparent areas transparent."
            textSize = 11f
            setTextColor(Color.LTGRAY)
            setPadding(0, dp(10), 0, 0)
        }.also { outer.addView(it) }
        dialog.setContentView(outer)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * .92f).toInt(), -2)
        dialog.window?.setGravity(Gravity.BOTTOM)
        dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        dialog.window?.setDimAmount(.55f)
    }

    private fun showToolSettingsMenu() {
        val entries = arrayOf("Grid Settings", "Eyedropper Settings", "Stabilizer Settings")
        buildIbisAlertDialog().setTitle("Settings").setItems(entries) { _, which ->
            when (which) {
                0 -> showGridSettings()
                1 -> showEyedropperAdvancedSettings()
                2 -> if (::composeEditorState.isInitialized) composeEditorState.update { it.copy(openPopover = EditorPopover.STABILIZER) } else toggleStabilizer()
            }
        }.show()
    }

    private fun syncSelectionState() {
        if (!::canvas.isInitialized) return
        selectionState.sync(canvas)
        if (::selectionAreaButton.isInitialized) selectionAreaButton.setSelectionActive(selectionState.hasSelection)
        if (selectionAreaPopup?.isShowing == true) (selectionAreaPopup?.contentView as? SelectionAreaPopover)?.refresh()
        composeSelectionPanel?.let { if (it.isAttachedToWindow) it.refresh() }
    }

    private fun syncStabilizerButton() {
        if (!::stabilizerButton.isInitialized) return
        stabilizerButton.setSettingsActive(stabilizerState.level > 0 || stabilizerState.forceFade)
    }

    private fun closeToolSelectPopover() {
        toolSelectPopover?.let { if (it.isShowing) it.dismiss() }
        toolSelectPopover = null
        toolSelectorState.isToolDrawerOpen = false
        if (::toolSelectorButton.isInitialized) syncToolSelectorState()
    }

    private fun toggleStabilizer() {
        closeToolSelectPopover()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false); rulerState.isPopoverOpen = false
        closeShapeToolPopup()
        if (stabilizerPopup?.isShowing == true) {
            stabilizerPopup?.dismiss(); stabilizerPopup = null
            stabilizerState.isPopoverOpen = false
            stabilizerButton.setOpened(false)
            syncStabilizerButton()
            return
        }
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null
        selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false
        val panel = StabilizerPopover(this, stabilizerState, {
            stabilizerState.syncToCanvas(canvas)
            syncStabilizerButton()
        }, ::dp, resources.displayMetrics.heightPixels - dp(150))
        val popup = PopupWindow(panel, dp(270), -2, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            setOnDismissListener {
                stabilizerButton.setOpened(false)
                stabilizerState.isPopoverOpen = false
                stabilizerPopup = null
                syncStabilizerButton()
            }
        }
        stabilizerPopup = popup
        stabilizerState.isPopoverOpen = true
        stabilizerButton.setOpened(true)
        popup.showAsDropDown(stabilizerButton, -dp(112), dp(6), Gravity.START)
    }

    private fun toggleSelectionArea() {
        closeToolSelectPopover()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false); rulerState.isPopoverOpen = false
        closeShapeToolPopup()
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false); stabilizerState.isPopoverOpen = false
        if (selectionAreaPopup?.isShowing == true) { selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false; return }
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)
        syncSelectionState()
        val panel = AppUiNativeTheme.apply(SelectionAreaPopover(this, selectionState, object : SelectionAreaPopover.Actions {
            private fun changed() { syncSelectionState(); (selectionAreaPopup?.contentView as? SelectionAreaPopover)?.refresh() }
            override fun clearSelection() { canvas.clearSelection(); changed() }
            override fun invertSelection() { canvas.invertSelection(); changed() }
            override fun cutSelection() { if (!canvas.cutSelection()) info("Create a selection on an unlocked layer first"); changed() }
            override fun copySelection() { if (!canvas.copySelection()) info("Create a selection first"); changed() }
            override fun pasteSelection() { if (!canvas.pasteSelection()) info("Copy or cut a selection first") else info("Drag to position; use two fingers to scale and rotate, then Apply"); changed() }
            override fun removeSelectedArea() { canvas.removeSelectedArea(); changed() }
            override fun adjustSelectionBounds(px: Int) { canvas.adjustSelectionBounds(px); changed() }
            override fun changeSelectionMode(mode: String) { selectionState.setMode(canvas, mode); changed() }
            override fun clearLayer() { if (!canvas.clearActiveLayer()) info("Cannot clear a locked or Alpha-Locked layer"); changed() }
            override fun selectOpacity() { if (!canvas.selectOpaquePixelsFromActiveLayer()) info("The active layer has no visible pixels to select"); changed() }
            override fun colorRange() { info("Color Range selection is not implemented yet") }
        }, ::dp))
        val popup = PopupWindow(panel, dp(290), -2, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            setOnDismissListener { selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false; selectionAreaPopup = null }
        }
        selectionAreaPopup = popup
        selectionState.isPopoverOpen = true
        selectionAreaButton.setOpened(true)
        popup.showAsDropDown(selectionAreaButton, -dp(120), dp(6), Gravity.START)
    }

    private fun syncShapeToolButton() {
        if (!::shapeToolButton.isInitialized) return
        shapeToolButton.setActive(shapeToolState.activeShape != "OFF" || shapeToolState.smartShapeEnabled)
    }

    /** Applies toolbar state to the live canvas interaction engine. */
    private fun applyShapeToolSettings() {
        if (!::canvas.isInitialized) return
        canvas.shapeToolState = shapeToolState
        if (shapeToolState.activeShape != "OFF" || shapeToolState.smartShapeEnabled) {
            if (canvas.vectorDocument.activeLayer() == null) canvas.addVectorLayer("Shape Tool")
            canvas.activeTool = CanvasTool.VECTOR_SHAPE
        } else if (canvas.activeTool == CanvasTool.VECTOR_SHAPE) {
            canvas.activeTool = CanvasTool.BRUSH
        }
        syncShapeToolButton()
        canvas.invalidate()
    }

    private fun closeShapeToolPopup() {
        shapeToolPopup?.dismiss()
        shapeToolPopup = null
        shapeToolState.isPopoverOpen = false
        if (::shapeToolButton.isInitialized) shapeToolButton.setOpened(false)
        syncShapeToolButton()
    }

    private fun toggleShapeTool() {
        closeToolSelectPopover()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false); rulerState.isPopoverOpen = false
        if (shapeToolPopup?.isShowing == true) {
            closeShapeToolPopup()
            return
        }
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false); stabilizerState.isPopoverOpen = false

        val panel = AppUiNativeTheme.apply(ShapeToolPopover(this, shapeToolState, { applyShapeToolSettings() }, ::dp))
        val popup = PopupWindow(panel, dp(320), -2, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            setOnDismissListener {
                shapeToolButton.setOpened(false)
                shapeToolState.isPopoverOpen = false
                shapeToolPopup = null
                syncShapeToolButton()
            }
        }
        shapeToolPopup = popup
        shapeToolState.isPopoverOpen = true
        shapeToolButton.setOpened(true)
        // Center the 320dp popover under the 40dp toolbar button.
        popup.showAsDropDown(shapeToolButton, -dp(140), dp(6), Gravity.START)
    }

    private fun syncRulerButton() {
        if (!::rulerToolButton.isInitialized) return
        rulerToolButton.setActive(rulerState.activeRuler != "OFF")
        if (::rulerGuideOverlay.isInitialized) rulerGuideOverlay.invalidate()
    }

    private fun toggleRulerTool() {
        closeToolSelectPopover()
        if (rulerToolPopup?.isShowing == true) { rulerToolPopup?.dismiss(); return }
        closeShapeToolPopup()
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false); stabilizerState.isPopoverOpen = false
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)
        val panel = AppUiNativeTheme.apply(RulerToolPopover(this, rulerState, { syncRulerButton() }, ::dp))
        val popup = PopupWindow(panel, dp(300), -2, true).apply {
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            setOnDismissListener { rulerToolButton.setOpened(false); rulerState.isPopoverOpen = false; rulerToolPopup = null; syncRulerButton() }
        }
        rulerToolPopup = popup; rulerState.isPopoverOpen = true; rulerToolButton.setOpened(true)
        popup.showAsDropDown(rulerToolButton, -dp(130), dp(6), Gravity.START)
    }

    private var materialBrowserFolder: String? = null
    private val materialThumbCache = android.util.LruCache<String, Bitmap>(96)
    private val materialThumbExecutor: java.util.concurrent.ExecutorService by lazy { java.util.concurrent.Executors.newFixedThreadPool(2) }

    /**
     * ibis Paint-style material browser: the All tab lists folders (thumbnail + name + count); a folder opens its own
     * thumbnail grid. Thumbnails are generated/decoded on a background thread, so big packs never bulk up one panel.
     */
    private fun toggleMaterialBrowser() {
        closeToolSelectPopover()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false); rulerState.isPopoverOpen = false
        closeShapeToolPopup()
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false); stabilizerState.isPopoverOpen = false
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false
        viewMenuPopup?.dismiss(); viewMenuPopup = null; viewMenuButton.setOpened(false)

        val prefs = getSharedPreferences("material_browser", MODE_PRIVATE)
        val favorites = prefs.getStringSet("favorites", emptySet())?.toMutableSet() ?: mutableSetOf()
        val recent = prefs.getString("recent", "")!!.split('|').filter { it.isNotBlank() }.toMutableList()
        val allItems = MaterialCatalog.load(this)
        val byId = allItems.associateBy { it.id }
        val folders = allItems.groupBy { it.group }          // insertion order = display order
        val dialog = Dialog(this)
        val bg = 0xFF17191E.toInt(); val panel = 0xFF22262D.toInt(); val tile = 0xFF2B3039.toInt()
        val accent = 0xFF4C91D9.toInt(); val textMain = 0xFFF3F5F8.toInt(); val textMuted = 0xFF9AA5B2.toInt()
        fun shape(color: Int, radius: Int, stroke: Int = 0) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat(); if (stroke != 0) setStroke(dp(1), stroke) }
        fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply { text = value; textSize = size; setTextColor(color); if (bold) setTypeface(null, android.graphics.Typeface.BOLD) }

        var tab = "All"
        var openFolder: String? = materialBrowserFolder?.takeIf { it in folders }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(12)); background = shape(bg, 18, 0xFF3A414B.toInt()) }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val backButton = TextView(this).apply { text = "‹"; textSize = 32f; gravity = Gravity.CENTER; setTextColor(textMain); contentDescription = "Back to folders"; visibility = View.GONE }
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        val titleText = label("Materials", 20f, textMain, true)
        val subtitleText = label("Choose a folder", 11f, textMuted)
        titleBox.addView(titleText); titleBox.addView(subtitleText)
        header.addView(backButton, LinearLayout.LayoutParams(dp(40), dp(42)))
        header.addView(titleBox, LinearLayout.LayoutParams(0, dp(48), 1f))
        header.addView(TextView(this).apply { text = "✕"; textSize = 21f; gravity = Gravity.CENTER; setTextColor(textMuted); contentDescription = "Close materials"; setOnClickListener { dialog.dismiss() } }, LinearLayout.LayoutParams(dp(42), dp(42)))
        root.addView(header)

        val searchRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = shape(panel, 11); setPadding(dp(12), 0, dp(8), 0) }
        searchRow.addView(label("⌕", 23f, textMuted), LinearLayout.LayoutParams(dp(28), dp(42)))
        val search = EditText(this).apply { hint = "Search all materials"; textSize = 13f; setSingleLine(true); setTextColor(textMain); setHintTextColor(textMuted); background = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT); setPadding(0, 0, 0, 0); imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH }
        searchRow.addView(search, LinearLayout.LayoutParams(0, dp(42), 1f))
        searchRow.addView(TextView(this).apply { text = "✕"; textSize = 14f; gravity = Gravity.CENTER; setTextColor(textMuted); setOnClickListener { search.setText("") } }, LinearLayout.LayoutParams(dp(30), dp(42)))
        root.addView(searchRow, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8); bottomMargin = dp(10) })

        val mainTabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; background = shape(panel, 10); setPadding(dp(3), dp(3), dp(3), dp(3)) }
        root.addView(mainTabs, LinearLayout.LayoutParams(-1, dp(40)))
        val sectionHeader = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val sectionTitle = label("FOLDERS", 10f, textMuted, true)
        val countLabel = label("", 10f, textMuted)
        sectionHeader.addView(sectionTitle, LinearLayout.LayoutParams(0, dp(28), 1f)); sectionHeader.addView(countLabel)
        root.addView(sectionHeader)

        val folderList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val grid = GridLayout(this).apply { columnCount = 3; useDefaultMargins = false }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(folderList, LinearLayout.LayoutParams(-1, -2)); content.addView(grid, LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(this).apply { isFillViewport = false; clipToPadding = false; isVerticalScrollBarEnabled = false; addView(content) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        fun loadThumb(item: MaterialItem, target: ImageView) {
            target.tag = item.id
            val cached = materialThumbCache.get(item.id)
            if (cached != null) { target.setImageBitmap(cached); return }
            target.setImageDrawable(null)
            materialThumbExecutor.execute {
                val bmp = runCatching { item.render(applicationContext, 220, 170, item.thumbTile(), item.defaultAngle, 100, 256) }.getOrNull() ?: return@execute
                materialThumbCache.put(item.id, bmp)
                target.post { if (target.tag == item.id) target.setImageBitmap(bmp) }
            }
        }

        val tabViews = linkedMapOf<String, TextView>()
        fun updateTabStyles() { tabViews.forEach { (name, view) -> val active = name == tab; view.background = shape(if (active) accent else Color.TRANSPARENT, 8); view.setTextColor(if (active) Color.WHITE else textMuted) } }

        lateinit var refresh: () -> Unit
        fun openFolderNow(name: String?) { openFolder = name; materialBrowserFolder = name; scroll.scrollTo(0, 0); refresh() }

        fun folderRow(name: String, items: List<MaterialItem>): View {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; background = shape(tile, 10, 0xFF39414C.toInt()); setPadding(dp(6), dp(6), dp(12), dp(6)); isClickable = true; setOnClickListener { openFolderNow(name) } }
            val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; background = shape(0xFF15181D.toInt(), 7); clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND }
            row.addView(img, LinearLayout.LayoutParams(dp(68), dp(68)))
            row.addView(label("$name (${items.size})", 15f, textMain, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(14) })
            row.addView(label("›", 30f, textMuted))
            loadThumb(items.first(), img)
            return row
        }

        fun itemCard(item: MaterialItem): View {
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), dp(5), dp(5), dp(6)); background = shape(tile, 10, 0xFF39414C.toInt()) }
            val imageFrame = FrameLayout(this).apply { background = shape(0xFF15181D.toInt(), 7) }
            val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            imageFrame.addView(img, FrameLayout.LayoutParams(-1, dp(82)))
            loadThumb(item, img)
            imageFrame.addView(TextView(this).apply {
                text = if (item.id in favorites) "★" else "☆"; textSize = 17f; gravity = Gravity.CENTER
                setTextColor(if (item.id in favorites) 0xFFFFD166.toInt() else Color.WHITE); background = shape(0x990E1116.toInt(), 20)
                setOnClickListener {
                    if (!favorites.add(item.id)) favorites.remove(item.id)
                    prefs.edit().putStringSet("favorites", favorites).apply()
                    text = if (item.id in favorites) "★" else "☆"; setTextColor(if (item.id in favorites) 0xFFFFD166.toInt() else Color.WHITE)
                    if (tab == "Favorites") refresh()
                }
            }, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(4), dp(4), 0) })
            card.addView(imageFrame, LinearLayout.LayoutParams(-1, dp(82)))
            card.addView(label(item.title, 10.5f, textMain, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.CENTER_VERTICAL }, LinearLayout.LayoutParams(-1, dp(27)).apply { topMargin = dp(2) })
            card.setOnClickListener {
                recent.remove(item.id); recent.add(0, item.id); while (recent.size > 20) recent.removeAt(recent.lastIndex)
                prefs.edit().putString("recent", recent.joinToString("|")).apply()
                dialog.dismiss(); showMaterialPreview(item)
            }
            return card
        }

        refresh = {
            val query = search.text.toString().trim().lowercase()
            folderList.removeAllViews(); grid.removeAllViews()
            val showFolders = tab == "All" && openFolder == null && query.isEmpty()
            folderList.visibility = if (showFolders) View.VISIBLE else View.GONE
            grid.visibility = if (showFolders) View.GONE else View.VISIBLE
            backButton.visibility = if (tab == "All" && openFolder != null) View.VISIBLE else View.GONE
            if (showFolders) {
                titleText.text = "Materials"; subtitleText.text = "Choose a folder"
                sectionTitle.text = "FOLDERS"; countLabel.text = "${folders.size} folders · ${allItems.size} items"
                folders.forEach { (name, items) -> folderList.addView(folderRow(name, items), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }) }
            } else {
                val base = when {
                    tab == "Favorites" -> allItems.filter { it.id in favorites }
                    tab == "History" -> recent.mapNotNull { byId[it] }
                    openFolder != null && query.isEmpty() -> openFolder?.let { folders[it] }.orEmpty()
                    else -> allItems
                }
                val items = base.filter { query.isEmpty() || it.title.lowercase().contains(query) || it.group.lowercase().contains(query) }
                titleText.text = if (tab == "All" && openFolder != null) openFolder!! else "Materials"
                subtitleText.text = if (tab == "All" && openFolder != null) "${items.size} items" else "Choose a folder"
                sectionTitle.text = when { query.isNotEmpty() -> "SEARCH RESULTS"; tab == "Favorites" -> "FAVORITES"; tab == "History" -> "RECENTLY USED"; else -> openFolder!!.uppercase() }
                countLabel.text = "${items.size} items"
                items.forEach { grid.addView(itemCard(it), GridLayout.LayoutParams().apply { width = 0; columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f); setMargins(dp(3), dp(4), dp(3), dp(4)) }) }
                if (items.isEmpty()) grid.addView(label("No materials found", 13f, textMuted).apply { gravity = Gravity.CENTER }, GridLayout.LayoutParams().apply { width = -1; height = dp(90); columnSpec = GridLayout.spec(0, 3) })
            }
        }

        listOf("All", "Favorites", "History").forEach { name ->
            val t = TextView(this).apply {
                text = name; textSize = 12f; gravity = Gravity.CENTER; setTypeface(null, android.graphics.Typeface.BOLD); setPadding(dp(4), 0, dp(4), 0)
                setOnClickListener { tab = name; if (name == "All") { openFolder = null; materialBrowserFolder = null }; updateTabStyles(); scroll.scrollTo(0, 0); refresh() }
            }
            tabViews[name] = t; mainTabs.addView(t, LinearLayout.LayoutParams(0, dp(34), 1f))
        }
        backButton.setOnClickListener { openFolderNow(null) }
        search.addTextChangedListener(object : android.text.TextWatcher { override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}; override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refresh() }; override fun afterTextChanged(s: android.text.Editable?) {} })
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK && event.action == android.view.KeyEvent.ACTION_UP && tab == "All" && openFolder != null) { openFolderNow(null); true } else false
        }
        updateTabStyles(); refresh()

        val importButton = TextView(this).apply { text = "＋   Import from Device"; gravity = Gravity.CENTER; textSize = 13f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(Color.WHITE); background = shape(accent, 11); setOnClickListener { dialog.dismiss(); val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) }; startActivityForResult(intent, 605) } }
        root.addView(importButton, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(9) })
        dialog.setContentView(root); dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.setOnDismissListener { materialToolButton.setOpened(false) }
        materialToolButton.setOpened(true); dialog.show(); dialog.window?.setLayout((resources.displayMetrics.widthPixels * .94f).toInt(), (resources.displayMetrics.heightPixels * .88f).toInt())
    }

    private fun showMaterialPreview(item: MaterialItem) {
        val dialog = Dialog(this); materialToolButton.setOpened(true)
        val bg = 0xFF202329.toInt(); val cardBg = 0xFF2B3038.toInt(); val accent = 0xFF69A7E8.toInt(); val muted = 0xFFABB4C0.toInt()
        fun rounded(color: Int, radius: Int = 14) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)); background = rounded(bg, 20) }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "‹"; textSize = 30f; gravity = Gravity.CENTER; setTextColor(muted)
            contentDescription = "Back to materials"
            setOnClickListener {
                dialog.dismiss()
                window.decorView.post { toggleMaterialBrowser() }
            }
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        header.addView(TextView(this).apply { text = item.title; textSize = 18f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(Color.WHITE) }, LinearLayout.LayoutParams(0, dp(42), 1f))
        header.addView(TextView(this).apply { text = "✕"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(muted); contentDescription = "Close material preview"; setOnClickListener { dialog.dismiss() } }, LinearLayout.LayoutParams(dp(40), dp(42)))
        root.addView(header)
        val preview = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER; background = rounded(0xFF171A1F.toInt(), 14) }
        root.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8); bottomMargin = dp(12) })
        var tileSize = item.defaultTile(this).coerceIn(16, 256); var angle = item.defaultAngle.toInt(); var opacity = 100; var previewBitmap: Bitmap? = null; var previewLayerStarted = false; var materialConfirmed = false
        fun refreshPreview() { val scale = minOf(1f, 1000f / maxOf(canvas.documentWidth, canvas.documentHeight)); val w = (canvas.documentWidth * scale).toInt().coerceAtLeast(1); val h = (canvas.documentHeight * scale).toInt().coerceAtLeast(1); val next = item.render(this@MainActivity, w, h, (tileSize * scale).toInt().coerceAtLeast(8), angle.toFloat(), opacity); previewBitmap = next; preview.setImageBitmap(next); if (!previewLayerStarted) { canvas.beginMaterialPreview(next, item.title); previewLayerStarted = true } else canvas.updateMaterialPreview(next) }
        fun slider(label: String, minValue: Int, maxValue: Int, initial: Int, suffix: String, changed: (Int) -> Unit) {
            val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(6)); background = rounded(cardBg, 12) }
            val line = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            line.addView(TextView(this).apply { text = label; textSize = 13f; setTextColor(Color.WHITE) }, LinearLayout.LayoutParams(0, dp(26), 1f))
            val value = TextView(this).apply { text = "$initial$suffix"; textSize = 13f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(accent) }; line.addView(value)
            box.addView(line)
            val bar = SeekBar(this).apply { max = maxValue - minValue; progress = initial - minValue; maxHeight = dp(20); minHeight = dp(20); splitTrack = false; progressTintList = android.content.res.ColorStateList.valueOf(accent); progressBackgroundTintList = android.content.res.ColorStateList.valueOf(0xFF59616C.toInt()); thumbTintList = android.content.res.ColorStateList.valueOf(accent); setPadding(dp(2), 0, dp(2), 0) }
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { val v = minValue + p; value.text = "$v$suffix"; changed(v); refreshPreview() }; override fun onStartTrackingTouch(s: SeekBar?) {}; override fun onStopTrackingTouch(s: SeekBar?) {} })
            box.addView(bar); root.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
        }
        slider("Scale", 16, 256, tileSize, " px") { tileSize = it }
        slider("Rotation", -180, 180, angle, "°") { angle = it }
        slider("Opacity", 0, 100, opacity, "%") { opacity = it }
        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, 0) }
        val cancel = TextView(this).apply { text = "Cancel"; gravity = Gravity.CENTER; setTextColor(muted); textSize = 14f; background = rounded(cardBg, 12); setOnClickListener { dialog.dismiss() } }
        val browseMaterials = TextView(this).apply {
            text = "▧"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(muted)
            contentDescription = "Choose another material"
            background = rounded(cardBg, 12)
            setOnClickListener {
                dialog.dismiss()
                window.decorView.post { toggleMaterialBrowser() }
            }
        }
        actions.addView(browseMaterials, LinearLayout.LayoutParams(dp(48), dp(46)).apply { rightMargin = dp(8) })
        actions.addView(cancel, LinearLayout.LayoutParams(0, dp(46), 1f).apply { rightMargin = dp(8) })
        val confirm = TextView(this).apply { text = "✓  Add to Canvas"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 14f; setTypeface(null, android.graphics.Typeface.BOLD); background = rounded(accent, 12); setOnClickListener { try { val finalBitmap = item.render(this@MainActivity, canvas.documentWidth, canvas.documentHeight, tileSize, angle.toFloat(), opacity, 2048); canvas.updateMaterialPreview(finalBitmap); previewBitmap = finalBitmap; canvas.confirmMaterialPreview(); materialConfirmed = true; dialog.dismiss(); Toast.makeText(this@MainActivity, "${item.title} added as a new layer", Toast.LENGTH_SHORT).show() } catch (e: Exception) { Toast.makeText(this@MainActivity, "Could not create material: ${e.message}", Toast.LENGTH_LONG).show() } } }
        actions.addView(confirm, LinearLayout.LayoutParams(0, dp(46), 1f)); root.addView(actions)
        refreshPreview(); dialog.setContentView(root); dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.setOnDismissListener { if (!materialConfirmed) canvas.cancelMaterialPreview(); previewBitmap?.takeUnless { it.isRecycled }?.let { if (!materialConfirmed) it.recycle() }; materialToolButton.setOpened(false) }
        dialog.show(); dialog.window?.setLayout((resources.displayMetrics.widthPixels * .94f).toInt(), (resources.displayMetrics.heightPixels * .88f).toInt())
    }

    private fun toggleViewMenu() {
        closeToolSelectPopover()
        rulerToolPopup?.dismiss(); rulerToolPopup = null; rulerToolButton.setOpened(false); rulerState.isPopoverOpen = false
        closeShapeToolPopup()
        stabilizerPopup?.dismiss(); stabilizerPopup = null; stabilizerButton.setOpened(false); stabilizerState.isPopoverOpen = false
        selectionAreaPopup?.dismiss(); selectionAreaPopup = null; selectionAreaButton.setOpened(false); selectionState.isPopoverOpen = false
        if (viewMenuPopup?.isShowing == true) { viewMenuPopup?.dismiss(); viewMenuPopup=null; viewMenuButton.setOpened(false); return }
        val panel = LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(10),dp(12),dp(10)); elevation=dp(12).toFloat()
            background=GradientDrawable().apply { setColor(0xF02B2D32.toInt()); cornerRadius=dp(12).toFloat(); setStroke(dp(1),0xFF666A70.toInt()) }
        }
        panel.addView(object : View(this) {
            private val p=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color=0xF02B2D32.toInt() }
            override fun onDraw(c:android.graphics.Canvas) { val path=android.graphics.Path().apply { moveTo(width/2f-dp(8),height.toFloat()); lineTo(width/2f,height.toFloat()-dp(9)); lineTo(width/2f+dp(8),height.toFloat()); close() }; c.drawPath(path,p) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,dp(10)))
        fun row(label:String, checked:Boolean, onChange:(Boolean)->Unit, extra:View?=null) {
            val line=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL; setPadding(0,dp(5),0,dp(5)) }
            val text=TextView(this).apply { this.text=label; textSize=14f; setTextColor(Color.WHITE) }
            line.addView(text,LinearLayout.LayoutParams(0,dp(40),1f))
            val sw=android.widget.Switch(this).apply { isChecked=checked; setOnCheckedChangeListener { _,v -> onChange(v) } }
            line.addView(sw)
            if(extra!=null) line.addView(extra)
            panel.addView(line)
        }
        val settingsBtn=TextView(this).apply { text="Grid Settings"; textSize=11f; setTextColor(0xFFB9D8FF.toInt()); gravity=Gravity.CENTER; setPadding(dp(8),dp(4),dp(8),dp(4)); setOnClickListener { showGridSettings() } }
        row("Reference Window",viewSettings.isReferenceWindowOpen,{ enabled -> setReferenceWindowVisible(enabled) })
        row("Grid",viewSettings.isGridVisible,{ enabled -> viewSettings.isGridVisible=enabled; gridOverlay.invalidate() },settingsBtn)
        row("Interpolation on Zoom In",viewSettings.zoomInterpolation,{ enabled -> viewSettings.zoomInterpolation=enabled; canvas.zoomInterpolationEnabled=enabled })
        val displayRow=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(0,dp(8),0,dp(4)) }
        displayRow.addView(TextView(this).apply { text="Display When Zoomed"; textSize=14f; setTextColor(Color.WHITE) })
        val choices=LinearLayout(this).apply { gravity=Gravity.CENTER; setPadding(0,dp(6),0,0) }
        val values=ViewSettingsState.DisplayWhenZoomed.values()
        values.forEach { value ->
            val b=TextView(this).apply { text=value.name.lowercase().replaceFirstChar{it.uppercase()}; gravity=Gravity.CENTER; textSize=12f; setPadding(dp(9),dp(7),dp(9),dp(7)); setTextColor(Color.WHITE); background=GradientDrawable().apply { cornerRadius=dp(6).toFloat(); setColor(if(viewSettings.displayWhenZoomed==value) 0xFF426D9A.toInt() else 0xFF45484E.toInt()) }; setOnClickListener { viewSettings.displayWhenZoomed=value; gridOverlay.invalidate(); viewMenuPopup?.dismiss(); viewMenuPopup=null; viewMenuButton.setOpened(false); toggleViewMenu() } }
            choices.addView(b,LinearLayout.LayoutParams(0,dp(34),1f).apply { if(value!=values.first()) leftMargin=dp(4) })
        }
        displayRow.addView(choices); panel.addView(displayRow)
        AppUiNativeTheme.apply(panel)
        val popup=PopupWindow(panel,dp(300),-2,true).apply { isOutsideTouchable=true; setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)); elevation=dp(12).toFloat(); setOnDismissListener { viewMenuButton.setOpened(false); viewMenuPopup=null } }
        viewMenuPopup=popup; viewMenuButton.setOpened(true); popup.showAsDropDown(viewMenuButton, -dp(8), dp(6), Gravity.START)
    }

    private fun setReferenceWindowVisible(show:Boolean) {
        viewSettings.isReferenceWindowOpen=show
        if(show) {
            if(referenceWindow==null) referenceWindow=ReferenceWindow(this,canvas,{ setReferenceWindowVisible(false) },{ pickReferenceImage() })
            val panel=referenceWindow!!
            if(panel.parent==null) { val size=dp(220); val lp=FrameLayout.LayoutParams(size,dp(190),Gravity.TOP or Gravity.END).apply { topMargin=dp(18); rightMargin=dp(18) }; canvasFrame.addView(panel,lp) }
            panel.visibility=View.VISIBLE; panel.refreshPreview()
        } else { referenceWindow?.let { canvasFrame.removeView(it) }; referenceWindow=null }
        gridOverlay.invalidate()
    }

    private fun pickReferenceImage() {
        val intent=Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="image/*"; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) }
        startActivityForResult(intent,604)
    }

    private fun showGridSettings() {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(20),dp(8),dp(20),dp(8)) }
        val spacingLabel=TextView(this).apply { text="Grid spacing: ${viewSettings.gridConfig.spacingPx}px" }
        val spacing=SeekBar(this).apply { Studio.styleSeekBar(this); max=496; progress=(viewSettings.gridConfig.spacingPx-4).coerceIn(0,496); setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){viewSettings.gridConfig.spacingPx=p+4;spacingLabel.text="Grid spacing: ${p+4}px";gridOverlay.invalidate()};override fun onStartTrackingTouch(s:SeekBar?){};override fun onStopTrackingTouch(s:SeekBar?){} }) }
        val opacityLabel=TextView(this).apply { text="Opacity: ${viewSettings.gridConfig.opacity}%" }
        val opacity=SeekBar(this).apply { Studio.styleSeekBar(this); max=100; progress=viewSettings.gridConfig.opacity; setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener { override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){viewSettings.gridConfig.opacity=p;opacityLabel.text="Opacity: $p%";gridOverlay.invalidate()};override fun onStartTrackingTouch(s:SeekBar?){};override fun onStopTrackingTouch(s:SeekBar?){} }) }
        box.addView(spacingLabel);box.addView(spacing);box.addView(TextView(this).apply{text="Line color"});
        val colors=intArrayOf(Color.GRAY,Color.WHITE,Color.RED,Color.GREEN,Color.CYAN,Color.YELLOW)
        val colorRow=LinearLayout(this); colors.forEach { color -> colorRow.addView(View(this).apply { background=GradientDrawable().apply{setColor(color);cornerRadius=dp(12).toFloat();setStroke(dp(1),Color.DKGRAY)};setOnClickListener{viewSettings.gridConfig.color=color;gridOverlay.invalidate()} },LinearLayout.LayoutParams(dp(30),dp(30)).apply{rightMargin=dp(8)}) };box.addView(colorRow);box.addView(opacityLabel);box.addView(opacity)
        buildIbisAlertDialog().setTitle("Grid Settings").setView(box).setPositiveButton("Done",null).show()
    }

    private fun showEraserSettings() {
        // All Eraser entry points now open the same compact ibis-style properties popover.
        activateEraserTool()
        composeEditorState.update { it.copy(activeTool = "eraser", openPopover = EditorPopover.TOOL_PROPERTIES) }
        canvasEditorBridge.publishTool()
    }

    private fun showSmudgeSettings() {
        canvas.activeTool = CanvasTool.SMUDGE
        canvas.eraserEnabled = false
        composeEditorState.update { it.copy(activeTool = "smudge", openPopover = EditorPopover.TOOL_PROPERTIES) }
        canvasEditorBridge.publishTool()
    }

    private fun showEyedropperAdvancedSettings() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 16, 28, 8) }
        val historyButton = Button(this).apply {
            text = "Recently sampled colors (${canvas.eyedropperColorHistory.size})"
            setOnClickListener { showEyedropperColorHistory() }
        }
        box.addView(historyButton)
        box.addView(TextView(this).apply { text = "Sampling reference"; textSize = 15f })
        val reference = android.widget.RadioGroup(this).apply { orientation = android.widget.RadioGroup.VERTICAL }
        val canvasChoice = android.widget.RadioButton(this).apply { text = "Canvas — all visible layers"; id = android.view.View.generateViewId() }
        val layerChoice = android.widget.RadioButton(this).apply { text = "Current Layer — active layer only"; id = android.view.View.generateViewId() }
        reference.addView(canvasChoice); reference.addView(layerChoice)
        if (canvas.eyedropperSampleMode == "Current Layer") layerChoice.isChecked = true else canvasChoice.isChecked = true
        box.addView(reference)
        val identify = android.widget.CheckBox(this).apply {
            text = "Identify and switch to layer under sampled pixel"
            isChecked = canvas.eyedropperLayerIdentificationEnabled
        }
        box.addView(identify)
        box.addView(TextView(this).apply { text = "Color sampling precision"; textSize = 15f })
        val averageGroup = android.widget.RadioGroup(this).apply { orientation = android.widget.RadioGroup.VERTICAL }
        val exactChoice = android.widget.RadioButton(this).apply { text = "Single pixel (exact)"; id = android.view.View.generateViewId() }
        val threeChoice = android.widget.RadioButton(this).apply { text = "3×3 average"; id = android.view.View.generateViewId() }
        val fiveChoice = android.widget.RadioButton(this).apply { text = "5×5 average"; id = android.view.View.generateViewId() }
        averageGroup.addView(exactChoice); averageGroup.addView(threeChoice); averageGroup.addView(fiveChoice)
        when (canvas.eyedropperAverageSize) { 3 -> threeChoice.isChecked = true; 5 -> fiveChoice.isChecked = true; else -> exactChoice.isChecked = true }
        box.addView(averageGroup)
        box.addView(TextView(this).apply {
            text = "Layer identification works with Canvas sampling. It selects the topmost visible raster/image layer containing a pixel at the sampled position."
            textSize = 12f
        })
        val label = TextView(this).apply { text = "Long-press activation delay: ${canvas.eyedropperLongPressDelayMs} ms" }
        val delay = SeekBar(this).apply { Studio.styleSeekBar(this); max = 750; progress = canvas.eyedropperLongPressDelayMs - 150 }
        delay.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { label.text = "Long-press activation delay: ${progress + 150} ms" }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        val magnifier = android.widget.CheckBox(this).apply { text = "Show magnifying preview"; isChecked = canvas.eyedropperMagnifierEnabled }
        val stylusQuick = android.widget.CheckBox(this).apply {
            text = "Use primary stylus button for quick sampling"
            isChecked = canvas.eyedropperStylusButtonEnabled
        }
        box.addView(label); box.addView(delay); box.addView(magnifier); box.addView(stylusQuick)
        buildIbisAlertDialog().setTitle("Advanced Eyedropper")
            .setView(box).setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                canvas.eyedropperSampleMode = if (layerChoice.isChecked) "Current Layer" else "Canvas"
                canvas.eyedropperLayerIdentificationEnabled = identify.isChecked
                canvas.eyedropperAverageSize = when { threeChoice.isChecked -> 3; fiveChoice.isChecked -> 5; else -> 1 }
                canvas.eyedropperLongPressDelayMs = delay.progress + 150
                canvas.eyedropperMagnifierEnabled = magnifier.isChecked
                canvas.eyedropperStylusButtonEnabled = stylusQuick.isChecked
                info("Eyedropper settings updated.")
            }.show()
    }

    private fun showEyedropperColorHistory() {
        val colors = canvas.eyedropperColorHistory.toList()
        if (colors.isEmpty()) {
            Toast.makeText(this, "No sampled colors yet", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = colors.map { color ->
            String.format("#%06X  ·  RGB %d, %d, %d", 0xFFFFFF and color, Color.red(color), Color.green(color), Color.blue(color))
        }.toTypedArray()
        buildIbisAlertDialog().setTitle("Recently sampled colors")
            .setItems(labels) { _, which ->
                canvas.brushColor = colors[which]
                canvas.onColorPicked?.invoke(colors[which])
                Toast.makeText(this, "Color restored: ${labels[which]}", Toast.LENGTH_SHORT).show()
            }.setPositiveButton("Close", null).show()
    }

    /** Stage 22: expanded tonal/color controls with temporary preview and undoable full-resolution apply. */
    /** Stage 34: apply a non-destructive-previewed gradient render to the active raster layer. */
    private fun showProfessionalGradientFill() {
        if (!canvas.canFilterActiveLayer()) { Toast.makeText(this, "Select an unlocked paint or image layer first.", Toast.LENGTH_SHORT).show(); return }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(10), dp(18), dp(8)) }
        val colors = EditText(this).apply { setSingleLine(false); minLines = 2; setText("#FF4D8D, #FFC857, #4D96FF"); hint = "#RRGGBB, #RRGGBB" }
        panel.addView(TextView(this).apply { text = "Gradient colors (2–16 HEX stops)"; setTextColor(Color.DKGRAY) }); panel.addView(colors)
        val mode = android.widget.Spinner(this)
        mode.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, arrayOf("Linear", "Radial", "Conical / Sweep"))
        panel.addView(TextView(this).apply { text = "Gradient type"; setTextColor(Color.DKGRAY) }); panel.addView(mode)
        fun slider(label: String, maxValue: Int, initial: Int): Pair<SeekBar, TextView> {
            val caption = TextView(this).apply { text = "$label: $initial"; setTextColor(Color.DKGRAY) }
            val bar = SeekBar(this).apply { Studio.styleSeekBar(this); max = maxValue; progress = initial; setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) { caption.text = "$label: $value" }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }) }
            panel.addView(caption); panel.addView(bar); return bar to caption
        }
        val angle = slider("Angle (degrees)", 359, 0).first
        val opacity = slider("Opacity (%)", 100, 100).first
        val selectedOnly = android.widget.CheckBox(this).apply { text = "Restrict fill to current selection"; isChecked = canvas.hasActiveSelection(); setTextColor(Color.DKGRAY); isEnabled = canvas.hasActiveSelection() }
        panel.addView(selectedOnly)
        val editableLayer = CheckBox(this).apply { text = "Create as a separate editable gradient layer"; isChecked = true; isEnabled = !canvas.hasActiveSelection(); setTextColor(Color.DKGRAY) }
        panel.addView(editableLayer)
        panel.addView(TextView(this).apply {
            text = "Editable mode creates a new transparent layer and saves its gradient recipe in the AVA project. Selection-restricted fills remain raster edits so the selection edge is preserved."
            textSize = 12f; setTextColor(Color.GRAY)
        })
        val dialog = buildIbisAlertDialog().setTitle("Professional Gradient Fill").setView(ScrollView(this).apply { addView(panel) })
            .setNegativeButton("Cancel", null).setPositiveButton("Apply", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val stops = GradientColorStudio.parseStops(colors.text.toString())
                if (stops.size < 2) { Toast.makeText(this, "Enter at least two valid HEX colors.", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                val source = canvas.activeLayerFilterSource() ?: return@setOnClickListener
                val coverage = if (selectedOnly.isChecked) canvas.activeSelectionCoverage() else null
                if (selectedOnly.isChecked && coverage == null) { source.recycle(); Toast.makeText(this, "Create a selection first.", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                val type = when (mode.selectedItemPosition) {
                    1 -> ProfessionalFillEngine.GradientType.RADIAL
                    2 -> ProfessionalFillEngine.GradientType.CONICAL
                    else -> ProfessionalFillEngine.GradientType.LINEAR
                }
                val spec = ProfessionalFillEngine.GradientSpec(colors = stops, type = type, angleDegrees = angle.progress.toFloat(), opacity = opacity.progress)
                if (editableLayer.isChecked && !selectedOnly.isChecked) {
                    source.recycle()
                    val name = "Gradient · ${System.currentTimeMillis()}"
                    val document = EditableGradientLayer(name = name, colors = stops, type = type,
                        angleDegrees = angle.progress.toFloat(), opacity = opacity.progress)
                    val rendered = try { document.render(canvas.documentWidth, canvas.documentHeight) } catch (e: Exception) {
                        Toast.makeText(this, "Gradient layer failed: ${e.message ?: "invalid settings"}", Toast.LENGTH_LONG).show(); return@setOnClickListener
                    }
                    canvas.addImageLayer(rendered, name)
                    val layerId = canvas.layers.getOrNull(canvas.activeLayerIndex)?.stableId.orEmpty()
                    val docs = runCatching { JSONArray(canvas.gradientLayerDocumentsJson) }.getOrDefault(JSONArray())
                    docs.put(document.copy(layerId = layerId).toJson()); canvas.gradientLayerDocumentsJson = docs.toString()
                    Toast.makeText(this, "Editable gradient layer created. Its recipe is saved with the AVA project.", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                } else {
                    val rendered = try { ProfessionalFillEngine.renderGradient(source, spec, coverage) } catch (e: Exception) {
                        source.recycle(); Toast.makeText(this, "Gradient fill failed: ${e.message ?: "invalid settings"}", Toast.LENGTH_LONG).show(); return@setOnClickListener
                    }
                    source.recycle()
                    val applied = canvas.applyRasterFilter(rendered); rendered.recycle()
                    if (applied) { Toast.makeText(this, "Gradient fill applied. Undo is available.", Toast.LENGTH_SHORT).show(); dialog.dismiss() }
                    else Toast.makeText(this, "Could not apply gradient fill to this layer.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        dialog.show()
    }

    private fun startGradientCanvasHandleEditing() {
        if (canvas.isGradientCanvasEditing()) {
            canvas.finishGradientCanvasEditing(commit = true)
            Toast.makeText(this, "Canvas gradient editing finished.", Toast.LENGTH_SHORT).show()
            return
        }
        if (!canvas.beginGradientCanvasEditing()) {
            Toast.makeText(this, "Select an editable Gradient layer first.", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "Canvas editing active: drag the center, direction/radius handle, or linear color-stop handles. Tap this action again to finish.", Toast.LENGTH_LONG).show()
    }

    /** Reopens the saved recipe for the selected gradient layer and re-renders it in place. */
    private fun showEditGradientLayer() {
        val docs = runCatching { JSONArray(canvas.gradientLayerDocumentsJson) }.getOrDefault(JSONArray())
        val activeLayer = canvas.layers.getOrNull(canvas.activeLayerIndex)
        val activeName = canvas.activeLayerDisplayName
        val activeId = activeLayer?.stableId.orEmpty()
        val index = (0 until docs.length()).firstOrNull { i ->
            val item = docs.optJSONObject(i) ?: return@firstOrNull false
            item.optString("layerId") == activeId || (item.optString("layerId").isBlank() && item.optString("name") == activeName)
        }
        if (index == null) {
            Toast.makeText(this, "Select a saved Gradient layer first.", Toast.LENGTH_SHORT).show(); return
        }
        val recipeJson = docs.optJSONObject(index) ?: return
        val recipe = runCatching { EditableGradientLayer.fromJson(recipeJson) }.getOrNull() ?: return
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(10), dp(18), dp(8)) }
        val colors = EditText(this).apply { setSingleLine(false); minLines = 2; setText(recipe.colors.joinToString(", ") { String.format("#%06X", 0xFFFFFF and it) }) }
        panel.addView(TextView(this).apply { text = "Gradient color stops (HEX, in order)"; setTextColor(Color.DKGRAY) }); panel.addView(colors)
        val stopActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        stopActions.addView(Button(this@MainActivity).apply { text = "＋ Add stop"; isAllCaps = false; setOnClickListener {
            val current = colors.text.toString().split(',', '\n').map { it.trim() }.filter { it.isNotBlank() }
            colors.setText((current + "#FFFFFF").joinToString(", "))
        } }, LinearLayout.LayoutParams(0, dp(42), 1f))
        stopActions.addView(Button(this@MainActivity).apply { text = "− Remove last"; isAllCaps = false; setOnClickListener {
            val current = colors.text.toString().split(',', '\n').map { it.trim() }.filter { it.isNotBlank() }
            if (current.size > 2) colors.setText(current.dropLast(1).joinToString(", "))
            else Toast.makeText(this@MainActivity, "A gradient needs at least two stops.", Toast.LENGTH_SHORT).show()
        } }, LinearLayout.LayoutParams(0, dp(42), 1f))
        panel.addView(stopActions)
        val types = arrayOf("Linear", "Radial", "Conical / Sweep")
        val mode = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, types); setSelection(recipe.type.ordinal) }
        panel.addView(TextView(this).apply { text = "Gradient type"; setTextColor(Color.DKGRAY) }); panel.addView(mode)
        fun slider(label: String, maxValue: Int, initial: Int): SeekBar {
            val caption = TextView(this).apply { text = "$label: $initial"; setTextColor(Color.DKGRAY) }
            val bar = SeekBar(this).apply { Studio.styleSeekBar(this); max = maxValue; progress = initial; setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) { caption.text = "$label: $value" }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }) }
            panel.addView(caption); panel.addView(bar); return bar
        }
        val angle = slider("Angle", 359, recipe.angleDegrees.toInt().coerceIn(0,359))
        val opacity = slider("Opacity", 100, recipe.opacity)
        val centerX = slider("Center X (%)", 100, (recipe.centerX * 100).toInt().coerceIn(0,100))
        val centerY = slider("Center Y (%)", 100, (recipe.centerY * 100).toInt().coerceIn(0,100))
        val scale = slider("Gradient scale (%)", 300, (recipe.scale * 100).toInt().coerceIn(5,300))
        val rotation = slider("Rotation offset", 359, recipe.rotationDegrees.toInt().coerceIn(0,359))
        val radius = slider("Radial radius (%)", 150, (recipe.radius * 100).toInt().coerceIn(1,150))
        val offsetX = slider("Gradient offset X (%)", 200, ((recipe.offsetX + 1f) * 100).toInt().coerceIn(0,200))
        val offsetY = slider("Gradient offset Y (%)", 200, ((recipe.offsetY + 1f) * 100).toInt().coerceIn(0,200))
        val reverse = CheckBox(this).apply { text = "Reverse gradient"; isChecked = recipe.reverse; setTextColor(Color.DKGRAY) }
        panel.addView(reverse)
        val previewNote = TextView(this).apply { text = "Live preview is shown on the canvas. Use Gradient Canvas Handles to drag the center, direction/radius and individual linear color stops directly on the artwork."; textSize = 12f; setTextColor(Color.GRAY) }
        panel.addView(previewNote)
        var previewStarted = false
        fun currentRecipe(): EditableGradientLayer? {
            val stops = GradientColorStudio.parseStops(colors.text.toString())
            if (stops.size < 2) return null
            return recipe.copy(colors = stops, type = ProfessionalFillEngine.GradientType.values()[mode.selectedItemPosition.coerceIn(0, 2)],
                angleDegrees = angle.progress.toFloat(), opacity = opacity.progress,
                centerX = centerX.progress / 100f, centerY = centerY.progress / 100f,
                scale = scale.progress / 100f, rotationDegrees = rotation.progress.toFloat(),
                radius = radius.progress / 100f, offsetX = offsetX.progress / 100f - 1f,
                offsetY = offsetY.progress / 100f - 1f, reverse = reverse.isChecked, layerId = activeId)
        }
        fun refreshLivePreview() {
            val updated = currentRecipe() ?: return
            val rendered = runCatching { updated.render(canvas.documentWidth, canvas.documentHeight) }.getOrNull() ?: return
            if (!previewStarted) { canvas.beginMaterialPreview(rendered, "Gradient Live Preview"); previewStarted = true }
            else canvas.updateMaterialPreview(rendered)
        }
        val liveListener = object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) { refreshLivePreview() }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }
        listOf(angle, opacity, centerX, centerY, scale, rotation, radius, offsetX, offsetY).forEach { it.setOnSeekBarChangeListener(liveListener) }
        reverse.setOnCheckedChangeListener { _, _ -> refreshLivePreview() }
        mode.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) { refreshLivePreview() }
        }
        colors.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { refreshLivePreview() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        buildIbisAlertDialog().setTitle("Edit Gradient Layer").setView(ScrollView(this).apply { addView(panel) })
            .setNegativeButton("Cancel", null).setPositiveButton("Update", null).create().also { dialog ->
                dialog.setOnShowListener {
                    refreshLivePreview()
                    dialog.setOnDismissListener { if (previewStarted) { canvas.cancelMaterialPreview(); previewStarted = false } }
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val stops = GradientColorStudio.parseStops(colors.text.toString())
                        if (stops.size < 2) { Toast.makeText(this, "Enter at least two valid HEX colors.", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                        val updated = currentRecipe() ?: run { Toast.makeText(this, "Enter at least two valid HEX colors.", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                        if (previewStarted) { canvas.cancelMaterialPreview(); previewStarted = false }
                        val layerId = activeLayer?.stableId.orEmpty()
                        val applied = canvas.updateProceduralGradientLayer(layerId, updated)
                        if (!applied) { Toast.makeText(this, "Could not update the editable gradient recipe.", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                        Toast.makeText(this, "Gradient recipe updated. It remains editable and is saved with the AVA project.", Toast.LENGTH_SHORT).show(); dialog.dismiss()
                    }
                }
                dialog.show()
            }
    }

    private fun showGradientColorStudio() {
        if (!canvas.canFilterActiveLayer()) {
            Toast.makeText(this, "Select an unlocked raster layer first", Toast.LENGTH_SHORT).show()
            return
        }
        val source = canvas.activeLayerFilterSource() ?: return
        val scale = minOf(1f, 640f / source.width, 640f / source.height)
        val previewSource = if (scale < 1f) Bitmap.createScaledBitmap(source,
            (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true)
            else source.copy(Bitmap.Config.ARGB_8888, false)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8)) }
        val preview = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER; setImageBitmap(previewSource) }
        box.addView(preview, LinearLayout.LayoutParams(-1, dp(170)))
        var startX = 0.08f; var startY = 0.5f; var endX = 0.92f; var endY = 0.5f
        var centerX = 0.5f; var centerY = 0.5f; var radialRadius = 0.5f; var conicalAngle = 0f
        var activeHandle = 0
        val handleButton = android.widget.Button(this).apply { text = "Move gradient start handle" }
        box.addView(handleButton)
        handleButton.setOnClickListener {
            activeHandle = (activeHandle + 1) % 3
            handleButton.text = when (activeHandle) { 0 -> "Move gradient start handle"; 1 -> "Move gradient end handle"; else -> "Move radial center handle" }
        }
        box.addView(TextView(this).apply {
            text = "Touch the preview to position the selected gradient handle. Switch handles above."
            textSize = 11f; setTextColor(Color.DKGRAY); setPadding(0, dp(3), 0, dp(5))
        })
        box.addView(TextView(this).apply {
            text = "Enter 2–8 color stops in order. Example: #10102F, #3156A8, #F2A65A, #FFF4D6"
            textSize = 11f; setTextColor(Color.DKGRAY); setPadding(0, dp(5), 0, dp(4))
        })
        val stopsInput = EditText(this).apply {
            setSingleLine(false); minLines = 2; textSize = 13f
            setText("#10102F, #3156A8, #F2A65A, #FFF4D6")
            hint = "#000000, #FFFFFF"
        }
        box.addView(stopsInput)
        val modeSpinner = android.widget.Spinner(this)
        val modeLabels = arrayOf("Gradient Map · tonal recolor", "Linear Gradient Overlay", "Radial Gradient Overlay", "Conical / Sweep Gradient")
        modeSpinner.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, modeLabels)
        box.addView(modeSpinner)
        val reverse = android.widget.CheckBox(this).apply { text = "Reverse gradient direction"; setTextColor(Color.DKGRAY) }
        box.addView(reverse)
        val presetSpinner = android.widget.Spinner(this)
        val builtInPresetLabels = listOf("Custom", "Sunset", "Ocean", "Neon", "Sepia", "Pastel")
        val savedGradientPresets = getSharedPreferences("ava_gradient_presets", MODE_PRIVATE).getStringSet("items", emptySet())!!.toList().sortedBy { it.substringBefore("|").lowercase() }
        val presetLabels = builtInPresetLabels + savedGradientPresets.map { "★ ${it.substringBefore("|")}" }
        presetSpinner.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, presetLabels)
        box.addView(TextView(this).apply { text = "Gradient preset"; textSize = 12f; setTextColor(Color.DKGRAY) })
        box.addView(presetSpinner)
        val savePresetButton = android.widget.Button(this).apply { text = "Save current gradient as preset" }
        box.addView(savePresetButton)
        savePresetButton.setOnClickListener {
            val nameInput = EditText(this).apply { hint="Preset name" }
            buildIbisAlertDialog().setTitle("Save gradient preset").setView(nameInput)
                .setNegativeButton("Cancel", null).setPositiveButton("Save") { _, _ ->
                    val name=nameInput.text.toString().trim().take(40)
                    if(name.isNotEmpty()) {
                        val prefs=getSharedPreferences("ava_gradient_presets", MODE_PRIVATE)
                        val entries=prefs.getStringSet("items", emptySet())!!.toMutableSet()
                        val hex=GradientColorStudio.parseStops(stopsInput.text.toString()).joinToString(",") { String.format("#%06X",0xFFFFFF and it) }
                        entries.removeAll { it.substringBefore("|").equals(name,true) }; entries.add("$name|$hex")
                        prefs.edit().putStringSet("items",entries).apply()
                        Toast.makeText(this,"Saved gradient preset: $name",Toast.LENGTH_SHORT).show()
                    }
                }.show()
        }
        val stopIndex = android.widget.SeekBar(this).apply { Studio.styleSeekBar(this); max = 7; progress = 0 }
        val stopPosition = android.widget.SeekBar(this).apply { Studio.styleSeekBar(this); max = 100; progress = 0 }
        val stopLabel = TextView(this).apply { text = "Selected stop position: 0%"; textSize = 12f; setTextColor(Color.DKGRAY) }
        box.addView(TextView(this).apply { text = "Select stop (0–7) and adjust its position"; textSize = 11f; setTextColor(Color.DKGRAY) })
        box.addView(stopIndex); box.addView(stopLabel); box.addView(stopPosition)
        var stopPositions = emptyList<Float>()
        var selectedStop = 0
        var refreshGradient: (() -> Unit)? = null
        val stopColorButton = android.widget.Button(this).apply { text = "Edit selected stop color" }
        box.addView(stopColorButton)
        stopColorButton.setOnClickListener {
            val colors = GradientColorStudio.parseStops(stopsInput.text.toString())
            val hex = EditText(this).apply { setSingleLine(); setText(String.format("#%06X", 0xFFFFFF and colors[selectedStop.coerceIn(0, colors.lastIndex)])); hint = "#RRGGBB" }
            buildIbisAlertDialog().setTitle("Stop ${selectedStop + 1} color").setView(hex)
                .setNegativeButton("Cancel", null).setPositiveButton("Set color") { _, _ ->
                    val parsed = GradientColorStudio.parseStops(hex.text.toString())
                    val chosen = try { Color.parseColor(hex.text.toString().trim()) } catch (_: Exception) { parsed.firstOrNull() ?: Color.WHITE }
                    val updated = colors.toMutableList(); updated[selectedStop.coerceIn(0, updated.lastIndex)] = chosen
                    stopsInput.setText(updated.joinToString(", ") { String.format("#%06X", 0xFFFFFF and it) }); refreshGradient?.invoke()
                }.show()
        }
        val stopTrack = object : View(this) {
            private val line = Paint(Paint.ANTI_ALIAS_FLAG)
            private var dragging = -1
            override fun onDraw(c: Canvas) {
                super.onDraw(c)
                val colors = GradientColorStudio.parseStops(stopsInput.text.toString())
                val y = height / 2f
                line.style = Paint.Style.STROKE; line.strokeWidth = dp(12).toFloat(); line.strokeCap = Paint.Cap.ROUND
                line.shader = android.graphics.LinearGradient(0f, y, width.toFloat(), y, colors.toIntArray(), null, android.graphics.Shader.TileMode.CLAMP)
                c.drawLine(dp(10).toFloat(), y, (width-dp(10)).toFloat(), y, line); line.shader = null
                val positions = if (stopPositions.size == colors.size) stopPositions else colors.indices.map { it.toFloat()/(colors.size-1).coerceAtLeast(1) }
                positions.forEachIndexed { i, pos ->
                    line.style = Paint.Style.FILL; line.color = colors[i]; c.drawCircle(dp(10)+(width-dp(20))*pos, y, dp(if(i==selectedStop) 10 else 7).toFloat(), line)
                    line.style = Paint.Style.STROKE; line.strokeWidth = dp(2).toFloat(); line.color = if(i==selectedStop) Color.WHITE else Color.DKGRAY
                    c.drawCircle(dp(10)+(width-dp(20))*pos, y, dp(if(i==selectedStop) 10 else 7).toFloat(), line)
                }
            }
            override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
                val colors = GradientColorStudio.parseStops(stopsInput.text.toString())
                val positions = if(stopPositions.size==colors.size) stopPositions else colors.indices.map { it.toFloat()/(colors.size-1).coerceAtLeast(1) }
                when(e.action) {
                    android.view.MotionEvent.ACTION_DOWN -> { dragging=positions.indices.minByOrNull { kotlin.math.abs((dp(10)+(width-dp(20))*positions[it])-e.x) } ?: 0; selectedStop=dragging; parent?.requestDisallowInterceptTouchEvent(true); invalidate(); return true }
                    android.view.MotionEvent.ACTION_MOVE, android.view.MotionEvent.ACTION_UP -> {
                        val lower=if(dragging>0) positions[dragging-1] else 0f; val upper=if(dragging<positions.lastIndex) positions[dragging+1] else 1f
                        val p=((e.x-dp(10))/(width-dp(20)).coerceAtLeast(1)).coerceIn(lower,upper)
                        stopPositions=positions.toMutableList().also { it[dragging]=p }; stopIndex.progress=dragging; stopPosition.progress=(p*100).toInt(); stopLabel.text="Stop ${dragging+1} position: ${stopPosition.progress}%"; invalidate(); refreshGradient?.invoke()
                        if(e.action==android.view.MotionEvent.ACTION_UP) dragging=-1; return true
                    }
                }; return true
            }
        }.apply { contentDescription = "Drag gradient stop markers to reposition colors" }
        box.addView(TextView(this).apply { text="Drag a marker to reposition its color stop"; textSize=11f; setTextColor(Color.DKGRAY) })
        box.addView(stopTrack, LinearLayout.LayoutParams(-1, dp(48)))
        val radialRadiusSeek = SeekBar(this).apply { Studio.styleSeekBar(this); max=100; progress=50 }
        val radialRadiusLabel = TextView(this).apply { text="Radial radius: 50%"; textSize=12f; setTextColor(Color.DKGRAY) }
        box.addView(radialRadiusLabel); box.addView(radialRadiusSeek)
        radialRadiusSeek.setOnSeekBarChangeListener(simpleListener { radialRadius=(it.coerceAtLeast(2))/100f; radialRadiusLabel.text="Radial radius: ${it}%"; refreshGradient?.invoke() })
        val angleSeek = SeekBar(this).apply { Studio.styleSeekBar(this); max=359; progress=0 }
        val angleLabel = TextView(this).apply { text="Conical angle: 0°"; textSize=12f; setTextColor(Color.DKGRAY) }
        box.addView(angleLabel); box.addView(angleSeek)
        angleSeek.setOnSeekBarChangeListener(simpleListener { conicalAngle=it.toFloat(); angleLabel.text="Conical angle: ${it}°"; refreshGradient?.invoke() })
        val values = IntArray(5)
        val sliderLabels = arrayOf("Gradient strength", "Master curve", "Red curve", "Green curve", "Blue curve")
        val valueLabels = ArrayList<TextView>()
        val sliders = ArrayList<SeekBar>()
        var previewResult: Bitmap? = null
        fun settings(): GradientColorStudio.Settings = GradientColorStudio.Settings(
            stops = GradientColorStudio.parseStops(stopsInput.text.toString()), stopPositions = stopPositions,
            startX = startX, startY = startY, endX = endX, endY = endY,
            centerX = centerX, centerY = centerY, radialRadius = radialRadius,
            mode = when (modeSpinner.selectedItemPosition) {
                1 -> GradientColorStudio.Mode.LINEAR_OVERLAY
                2 -> GradientColorStudio.Mode.RADIAL_OVERLAY
                3 -> GradientColorStudio.Mode.CONICAL_OVERLAY
                else -> GradientColorStudio.Mode.GRADIENT_MAP
            }, opacity = values[0], conicalAngleDegrees = conicalAngle, masterCurve = values[1], redCurve = values[2],
            greenCurve = values[3], blueCurve = values[4], reverse = reverse.isChecked
        )
        fun refresh() {
            val parsed = GradientColorStudio.parseStops(stopsInput.text.toString())
            if (stopPositions.size != parsed.size) stopPositions = parsed.indices.map { it.toFloat() / (parsed.size - 1).coerceAtLeast(1) }
            selectedStop = selectedStop.coerceIn(0, parsed.lastIndex)
            val next = GradientColorStudio.apply(previewSource, settings())
            preview.setImageBitmap(next)
            previewResult?.takeIf { it !== previewSource && !it.isRecycled }?.recycle()
            previewResult = next
        }
        refreshGradient = { refresh() }
        preview.setOnTouchListener { _, event ->
            if (event.action == android.view.MotionEvent.ACTION_DOWN || event.action == android.view.MotionEvent.ACTION_MOVE) {
                val nx = (event.x / preview.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                val ny = (event.y / preview.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                when (activeHandle) { 0 -> { startX = nx; startY = ny }; 1 -> { endX = nx; endY = ny }; else -> { centerX = nx; centerY = ny } }
                refresh()
                true
            } else event.action == android.view.MotionEvent.ACTION_UP
        }
        for (i in sliderLabels.indices) {
            val range = if (i == 0) 0..100 else -100..100
            val label = TextView(this).apply {
                text = "${sliderLabels[i]}: ${if (i == 0) 100 else 0}${if (i == 0) "%" else ""}"
                textSize = 12f; setTextColor(Color.DKGRAY)
            }
            valueLabels.add(label); box.addView(label)
            val seek = SeekBar(this).apply { Studio.styleSeekBar(this);
                max = range.last - range.first
                progress = if (i == 0) 100 else -range.first
                values[i] = if (i == 0) 100 else 0
                setOnSeekBarChangeListener(simpleListener { p ->
                    values[i] = p + range.first
                    label.text = "${sliderLabels[i]}: ${values[i]}${if (i == 0) "%" else ""}"
                    refresh()
                })
            }
            sliders.add(seek); box.addView(seek)
        }
        stopIndex.max = 7
        stopIndex.setOnSeekBarChangeListener(simpleListener { selectedStop = it.coerceIn(0, GradientColorStudio.parseStops(stopsInput.text.toString()).lastIndex); stopIndex.progress = selectedStop; stopPosition.progress = (stopPositions.getOrNull(selectedStop)?.times(100f)?.toInt() ?: 0); stopLabel.text = "Stop ${selectedStop + 1} position: ${stopPosition.progress}%" })
        stopPosition.setOnSeekBarChangeListener(simpleListener { p ->
            val parsed = GradientColorStudio.parseStops(stopsInput.text.toString())
            if (stopPositions.size != parsed.size) stopPositions = parsed.indices.map { it.toFloat() / (parsed.size - 1).coerceAtLeast(1) }
            if (selectedStop in stopPositions.indices) {
                val mutable = stopPositions.toMutableList()
                val lower = if (selectedStop > 0) mutable[selectedStop - 1] else 0f
                val upper = if (selectedStop < mutable.lastIndex) mutable[selectedStop + 1] else 1f
                mutable[selectedStop] = (p / 100f).coerceIn(lower, upper)
                stopPositions = mutable
                stopLabel.text = "Selected stop position: ${(mutable[selectedStop] * 100f).toInt()}%"; refresh()
            }
        })
        presetSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                val preset = when (position) {
                    1 -> "#3B174F, #E85D75, #F6AE5D, #FFF1C1"
                    2 -> "#061A40, #0353A4, #00A6A6, #B8F2E6"
                    3 -> "#18002E, #7B2CFF, #FF2E93, #00E5FF"
                    4 -> "#3B2418, #8C6239, #C49A6C, #F2E3C6"
                    5 -> "#514A9D, #A8C0FF, #FBC2EB, #FFF1F7"
                    else -> null
                }
                val customIndex = position - builtInPresetLabels.size
                val selectedPreset = if (customIndex >= 0) savedGradientPresets.getOrNull(customIndex)?.substringAfter("|")?.replace(",", ", ") else preset
                if (selectedPreset != null) { stopsInput.setText(selectedPreset); stopPositions = emptyList(); refresh() }
            }
        }
        val update = android.widget.Button(this).apply { text = "Update Preview"; setOnClickListener { refresh() } }
        box.addView(update)
        box.addView(TextView(this).apply {
            text = "Gradient Map recolors by image brightness. Linear/Radial Overlay adds spatial color. Curves adjust master and individual RGB channels. Preview is scaled; Apply processes the full-resolution active layer and creates an undo step."
            textSize = 11f; setTextColor(Color.GRAY); setPadding(0, dp(5), 0, 0)
        })
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(box) }
        val dialog = buildIbisAlertDialog().setTitle("Gradient & Color Studio")
            .setView(scroll).setNegativeButton("Cancel", null)
            .setNeutralButton("Reset", null).setPositiveButton("Apply", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val full = GradientColorStudio.apply(source, settings())
                val applied = canvas.applyRasterFilter(full)
                full.recycle()
                if (!applied) Toast.makeText(this, "Could not apply Gradient Studio to this layer", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                stopsInput.setText("#10102F, #3156A8, #F2A65A, #FFF4D6")
                stopPositions = emptyList(); startX = 0.08f; startY = 0.5f; endX = 0.92f; endY = 0.5f; centerX = 0.5f; centerY = 0.5f
                modeSpinner.setSelection(0); presetSpinner.setSelection(0); reverse.isChecked = false
                radialRadius=0.5f; radialRadiusSeek.progress=50; conicalAngle=0f; angleSeek.progress=0
                for (i in values.indices) {
                    values[i] = if (i == 0) 100 else 0
                    sliders[i].progress = if (i == 0) 100 else 100
                    valueLabels[i].text = "${sliderLabels[i]}: ${values[i]}${if (i == 0) "%" else ""}"
                }
                refresh()
            }
        }
        dialog.setOnDismissListener {
            previewResult?.takeIf { !it.isRecycled }?.recycle()
            if (!previewSource.isRecycled) previewSource.recycle()
            if (!source.isRecycled) source.recycle()
        }
        dialog.show()
    }

    private fun showAdvancedColorAdjustments() {
        if (!canvas.canFilterActiveLayer()) {
            Toast.makeText(this, "Select an unlocked raster layer first", Toast.LENGTH_SHORT).show()
            return
        }
        val source = canvas.activeLayerFilterSource() ?: return
        val scale = minOf(1f, 640f / source.width, 640f / source.height)
        val previewSource = if (scale < 1f) Bitmap.createScaledBitmap(source,
            (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true)
            else source.copy(Bitmap.Config.ARGB_8888, false)
        val labels = listOf("Brightness", "Contrast", "Saturation", "Hue", "Exposure", "Temperature", "Tint", "Vibrance",
            "Black point", "White point", "Shadows", "Midtones", "Highlights", "Red balance", "Green balance", "Blue balance")
        val ranges = listOf(-100..100, -100..100, -100..100, -180..180, -100..100, -100..100, -100..100, -100..100,
            0..95, 0..95, -100..100, -100..100, -100..100, -100..100, -100..100, -100..100)
        val values = IntArray(labels.size)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(6)) }
        val preview = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER; setImageBitmap(previewSource) }
        box.addView(preview, LinearLayout.LayoutParams(-1, dp(190)))
        val valueLabels = ArrayList<TextView>()
        val sliders = ArrayList<SeekBar>()
        var previewResult: Bitmap? = null
        fun currentValues() = ColorAdjustmentValues(
            brightness = values[0], contrast = values[1], saturation = values[2], hue = values[3],
            exposure = values[4], temperature = values[5], tint = values[6], vibrance = values[7],
            blackPoint = values[8], whitePoint = values[9], shadows = values[10], midtones = values[11],
            highlights = values[12], redBalance = values[13], greenBalance = values[14], blueBalance = values[15]
        )
        fun refresh() {
            val next = BitmapColorAdjustments.apply(previewSource, currentValues())
            preview.setImageBitmap(next)
            previewResult?.takeIf { it !== previewSource && !it.isRecycled }?.recycle()
            previewResult = next
        }
        for (index in labels.indices) {
            val range = ranges[index]
            val suffix = if (index == 3) "°" else "%"
            val label = TextView(this).apply { text = "${labels[index]}: 0$suffix"; textSize = 12f; setTextColor(Color.DKGRAY) }
            valueLabels.add(label); box.addView(label)
            val seek = SeekBar(this).apply { Studio.styleSeekBar(this);
                max = range.last - range.first
                progress = -range.first
                setOnSeekBarChangeListener(simpleListener { progressValue ->
                    values[index] = progressValue + range.first
                    label.text = "${labels[index]}: ${values[index]}$suffix"
                    refresh()
                })
            }
            sliders.add(seek); box.addView(seek)
        }
        box.addView(TextView(this).apply {
            text = "Preview is temporary and scaled for speed. Apply processes the full-resolution active raster layer and creates an undo step. These adjustments are currently committed destructively; adjustment layers are a separate future feature."
            textSize = 11f; setTextColor(Color.GRAY); setPadding(0, dp(5), 0, 0)
        })
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(box) }
        val dialog = buildIbisAlertDialog().setTitle("Professional Image Adjustments").setView(scroll)
            .setNegativeButton("Cancel", null).setNeutralButton("Reset", null).setPositiveButton("Apply", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val full = BitmapColorAdjustments.apply(source, currentValues())
                val applied = canvas.applyRasterFilter(full)
                full.recycle()
                if (!applied) Toast.makeText(this, "Could not apply adjustments to this layer", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                for (i in values.indices) {
                    values[i] = 0
                    valueLabels[i].text = "${labels[i]}: 0${if (i == 3) "°" else "%"}"
                    sliders[i].progress = -ranges[i].first
                }
                refresh()
            }
        }
        dialog.setOnDismissListener {
            previewResult?.takeIf { !it.isRecycled }?.recycle()
            if (!previewSource.isRecycled) previewSource.recycle()
            if (!source.isRecycled) source.recycle()
        }
        dialog.show()
    }

    private fun showBlurFilters() {
        if (!canvas.canFilterActiveLayer()) {
            android.widget.Toast.makeText(this, "Select an unlocked raster layer first", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val source = canvas.activeLayerFilterSource() ?: return
        val previewSource = if (source.width > 640 || source.height > 640) {
            val scale = minOf(640f / source.width, 640f / source.height)
            Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true)
        } else source.copy(Bitmap.Config.ARGB_8888, false)

        val names = listOf("Gaussian Blur", "Zooming Blur", "Moving Blur", "Spin Blur", "Lens Blur", "Mosaic", "Frosted Glass", "Unsharp Mask")
        val types = BlurFilterType.values()
        var selected = BlurFilterType.GAUSSIAN
        var amount = 45
        var detail = 50
        var previewResult: Bitmap? = null
        // Filters are CPU heavy: run them off the UI thread, newest request wins.
        val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
        val ui = android.os.Handler(android.os.Looper.getMainLooper())
        val generation = java.util.concurrent.atomic.AtomicInteger(0)
        var closed = false
        var applying = false
        var previewDebounce: Runnable? = null

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = Studio.surface(this@MainActivity, Studio.PANEL, 14f)
        }
        val previewFrame = FrameLayout(this).apply {
            background = Studio.surface(this@MainActivity, Studio.BACKGROUND, 10f)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val preview = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(previewSource)
        }
        previewFrame.addView(preview, FrameLayout.LayoutParams(-1, dp(142)))
        box.addView(previewFrame, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })

        val filterButton = android.widget.Button(this).apply {
            text = "Filter  ·  Gaussian Blur"
            isAllCaps = false
            textSize = 12f
            minHeight = dp(38)
            setTextColor(Color.WHITE)
            background = Studio.surface(this@MainActivity, Studio.CHIP, 9f)
            setPadding(dp(10), 0, dp(10), 0)
        }
        box.addView(filterButton, LinearLayout.LayoutParams(-1, dp(38)).apply { bottomMargin = dp(7) })

        val busy = android.widget.ProgressBar(this).apply { isIndeterminate = true; visibility = android.view.View.GONE }
        previewFrame.addView(busy, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))

        fun refreshFilterPreview() {
            previewDebounce?.let { ui.removeCallbacks(it) }
            val job = Runnable {
                if (closed) return@Runnable
                val id = generation.incrementAndGet()
                val type = selected; val amt = amount; val det = detail
                busy.visibility = android.view.View.VISIBLE
                worker.execute {
                    if (id != generation.get()) return@execute
                    val next = try { BitmapBlurFilters.apply(previewSource, type, amt, det) } catch (t: Throwable) { null }
                    ui.post {
                        if (next == null) { busy.visibility = android.view.View.GONE; return@post }
                        if (closed || id != generation.get()) { next.recycle(); return@post }
                        preview.setImageBitmap(next)
                        previewResult?.takeIf { it !== previewSource && !it.isRecycled }?.recycle()
                        previewResult = next
                        busy.visibility = android.view.View.GONE
                    }
                }
            }
            previewDebounce = job
            ui.postDelayed(job, 120)
        }

        val amountRow = Studio.SliderRow(this, "Amount", 1, 100, amount, "%", 58, 42) { value, fromUser ->
            amount = value
            if (fromUser) refreshFilterPreview()
        }
        val detailTitle = if (selected == BlurFilterType.UNSHARP_MASK) "Radius" else "Detail"
        val detailRow = Studio.SliderRow(this, detailTitle, 1, 100, detail, "%", 58, 42) { value, fromUser ->
            detail = value
            if (fromUser) refreshFilterPreview()
        }
        box.addView(amountRow.root)
        box.addView(detailRow.root)

        val hint = TextView(this).apply {
            text = "Preview is temporary. Apply commits the full-resolution result to the active raster layer and can be undone."
            textSize = 10f
            setTextColor(Studio.MUTED_LABEL)
            setPadding(0, dp(5), 0, 0)
        }
        box.addView(hint)

        fun updateDetailTitle() {
            if (selected == BlurFilterType.UNSHARP_MASK) {
                detailRow.setTitle("Radius")
                detailRow.setValue(detail)
            } else {
                detailRow.setTitle("Detail")
                detailRow.setValue(detail)
            }
        }
        filterButton.setOnClickListener {
            buildIbisAlertDialog()
                .setTitle("Choose Filter")
                .setSingleChoiceItems(names.toTypedArray(), types.indexOf(selected)) { choiceDialog, which ->
                    selected = types[which]
                    filterButton.text = "Filter  ·  ${names[which]}"
                    updateDetailTitle()
                    refreshFilterPreview()
                    choiceDialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        val dialog = buildIbisAlertDialog()
            .setTitle("Image Filters")
            .setView(box)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Reset", null)
            .setPositiveButton("Apply", null)
            .create()
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(Studio.surface(this, Studio.PANEL, 16f))
            dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.92f).toInt(), -2)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { applyButton ->
                if (applying) return@setOnClickListener
                applying = true
                previewDebounce?.let { ui.removeCallbacks(it) }
                generation.incrementAndGet()
                applyButton.isEnabled = false
                busy.visibility = android.view.View.VISIBLE
                val type = selected; val amt = amount; val det = detail
                worker.execute {
                    val full = try { BitmapBlurFilters.apply(source, type, amt, det) } catch (t: Throwable) { null }
                    ui.post {
                        val applied = full != null && !closed && canvas.applyRasterFilter(full)
                        full?.recycle()
                        if (!applied && !closed) android.widget.Toast.makeText(this, "Could not apply filter to this layer", android.widget.Toast.LENGTH_SHORT).show()
                        dialog.dismiss()
                    }
                }
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                selected = BlurFilterType.GAUSSIAN
                amount = 45
                detail = 50
                filterButton.text = "Filter  ·  Gaussian Blur"
                amountRow.setValue(amount)
                detailRow.setTitle("Detail")
                detailRow.setValue(detail)
                refreshFilterPreview()
            }
        }
        dialog.setOnDismissListener {
            closed = true
            previewDebounce?.let { ui.removeCallbacks(it) }
            generation.incrementAndGet()
            // Let any in-flight job finish before freeing the bitmaps it reads.
            worker.execute { ui.post {
                previewResult?.takeIf { !it.isRecycled }?.recycle()
                if (!previewSource.isRecycled) previewSource.recycle()
                if (!source.isRecycled) source.recycle()
            } }
            worker.shutdown()
        }
        dialog.show()
    }

    private fun showSoftenSettings() {
        canvas.activeTool = CanvasTool.SOFTEN
        canvas.eraserEnabled = false
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val scroll = ScrollView(this).apply { addView(box) }
        fun slider(label: String, initial: Int, min: Int, max: Int, suffix: String = "%", apply: (Int) -> Unit) {
            val value = TextView(this).apply { text = "$label: $initial$suffix"; setTextColor(Color.DKGRAY) }
            box.addView(value)
            box.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
                this.max = max - min
                progress = (initial - min).coerceIn(0, this.max)
                setOnSeekBarChangeListener(simpleListener { n ->
                    val v = n + min; value.text = "$label: $v$suffix"; apply(v)
                })
            })
        }
        slider("Brush size", canvas.softenSize.toInt(), 2, 200, " px") { canvas.softenSize = it.toFloat() }
        slider("Strength", canvas.softenStrength, 1, 100) { canvas.softenStrength = it }
        slider("Edge hardness", canvas.softenHardness, 0, 100) { canvas.softenHardness = it }
        slider("Brush opacity", canvas.softenBrushOpacity, 1, 100) { canvas.softenBrushOpacity = it }
        box.addView(TextView(this).apply { text = "Blurring shape"; setTextColor(Color.DKGRAY); setPadding(0, dp(8), 0, dp(2)) })
        val shapes = SoftenBrushShape.values()
        box.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, shapes.map { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } })
            setSelection(shapes.indexOf(canvas.softenShape).coerceAtLeast(0))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { canvas.softenShape = shapes[position] }
            }
        })
        slider("Blurring degree", canvas.softenBlurDegree, 1, 100) { canvas.softenBlurDegree = it }
        slider("Start blur", canvas.softenStartBlur, 0, 100) { canvas.softenStartBlur = it }
        slider("Middle blur", canvas.softenMiddleBlur, 0, 100) { canvas.softenMiddleBlur = it }
        slider("End blur", canvas.softenEndBlur, 0, 100) { canvas.softenEndBlur = it }
        slider("Jitter", canvas.softenJitter, 0, 100) { canvas.softenJitter = it }
        slider("Pressure sensitivity", canvas.softenPressureSensitivity, 0, 100) { canvas.softenPressureSensitivity = it }
        slider("Speed sensitivity", canvas.softenSpeedSensitivity, 0, 100) { canvas.softenSpeedSensitivity = it }
        box.addView(TextView(this).apply { text = "Texture pattern"; setTextColor(Color.DKGRAY); setPadding(0, dp(10), 0, dp(2)) })
        val textureOptions = SmudgeTexture.values()
        box.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                textureOptions.map { it.name.replace('_', ' ').lowercase().replaceFirstChar { c -> c.uppercase() } })
            setSelection(textureOptions.indexOf(canvas.softenTexture).coerceAtLeast(0))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { canvas.softenTexture = textureOptions[position] }
            }
        })
        slider("Texture opacity", canvas.softenTextureOpacity, 0, 100) { canvas.softenTextureOpacity = it }
        slider("Texture scale", canvas.softenTextureScale, 10, 400, "%") { canvas.softenTextureScale = it }
        slider("Texture angle", canvas.softenTextureAngle, 0, 359, "°") { canvas.softenTextureAngle = it }
        fun textureCheck(label: String, initial: Boolean, apply: (Boolean) -> Unit) {
            box.addView(CheckBox(this).apply { text = label; isChecked = initial; setOnCheckedChangeListener { _, checked -> apply(checked) } })
        }
        textureCheck("Texture moves with the brush", canvas.softenTextureMovement) { canvas.softenTextureMovement = it }
        textureCheck("Texture antialiasing", canvas.softenTextureAntialias) { canvas.softenTextureAntialias = it }
        textureCheck("Invert texture", canvas.softenTextureInverted) { canvas.softenTextureInverted = it }
        buildIbisAlertDialog().setTitle("Soften Settings").setView(scroll)
            .setPositiveButton("Done", null).show()
    }

    private fun showPixelToolSettings(
        title: String, tool: CanvasTool, size: Float, strength: Int, edge: Int,
        onSize: (Float) -> Unit, onStrength: (Int) -> Unit, onEdge: (Int) -> Unit,
        edgeLabel: String
    ) {
        canvas.activeTool = tool
        canvas.eraserEnabled = false
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        fun addSlider(label: String, initial: Int, max: Int, min: Int = 0, apply: (Int) -> Unit) {
            val value = TextView(this).apply {
                text = "$label: $initial${if (label == "Brush size") " px" else "%"}"
                setTextColor(Color.DKGRAY)
            }
            box.addView(value)
            box.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
                this.max = max - min
                progress = (initial - min).coerceIn(0, this.max)
                setOnSeekBarChangeListener(simpleListener { n ->
                    val current = n + min
                    value.text = "$label: $current${if (label == "Brush size") " px" else "%"}"
                    apply(current)
                })
            })
        }
        addSlider("Brush size", size.toInt(), 200, 2) { onSize(it.toFloat()) }
        addSlider("Strength", strength, 100, 1, onStrength)
        addSlider(edgeLabel, edge, 100, 0, onEdge)
        buildIbisAlertDialog().setTitle(title).setView(box)
            .setPositiveButton("Done", null).show()
    }

    private fun createBrushSettingsPanel(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val scroll = ScrollView(this).apply { addView(box) }
        fun addSwitch(label: String, initial: Boolean, apply: (Boolean) -> Unit) {
            box.addView(android.widget.Switch(this).apply {
                text = label; setTextColor(Color.DKGRAY); isChecked = initial
                setOnCheckedChangeListener { _, checked -> apply(checked) }
            })
        }
        fun addSlider(label: String, initial: Int, min: Int, max: Int, suffix: String, apply: (Int) -> Unit) {
            val value = TextView(this).apply {
                text = "$label: $initial$suffix"
                setTextColor(Color.DKGRAY)
                setPadding(0, dp(7), 0, dp(2))
            }
            box.addView(value)
            box.addView(SeekBar(this).apply { Studio.styleSeekBar(this);
                this.max = max - min
                progress = (initial - min).coerceIn(0, this.max)
                setOnSeekBarChangeListener(simpleListener { n ->
                    val v = n + min
                    value.text = "$label: $v$suffix"
                    apply(v)
                })
            })
        }
        addSlider("Brush size", canvas.brushSize.toInt(), 2, 200, " px") { canvas.brushSize = it.toFloat() }
        addSlider("Brush opacity", canvas.brushOpacity, 1, 100, "%") { canvas.brushOpacity = it }
        addSlider("Edge hardness", canvas.brushHardness, 0, 100, "%") { canvas.brushHardness = it }
        box.addView(TextView(this).apply {
            text = "BRUSH SHAPE & SPACING"
            setTextColor(Color.BLACK); textSize = 13f; setPadding(0, dp(14), 0, dp(2))
        })
        box.addView(TextView(this).apply { text = "Stamp shape"; setTextColor(Color.DKGRAY); setPadding(0, dp(5), 0, dp(3)) })
        val shapeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Round", "Square", "Diamond", "Star").forEach { shape ->
            shapeRow.addView(Button(this).apply {
                text = shape
                isAllCaps = false
                setOnClickListener { canvas.brushStampShape = shape }
            }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(3) })
        }
        box.addView(shapeRow)
        addSlider("Stamp spacing", canvas.brushStampSpacingPct, 5, 200, "% of size") { canvas.brushStampSpacingPct = it }
        addSlider("Shape aspect ratio", canvas.brushStampAspectPct, 25, 200, "%") { canvas.brushStampAspectPct = it }
        addSlider("Shape angle", canvas.brushStampAngleDeg, 0, 359, "°") { canvas.brushStampAngleDeg = it }
        box.addView(TextView(this).apply {
            text = "JITTER & PARTICLES"
            setTextColor(Color.BLACK); textSize = 13f; setPadding(0, dp(14), 0, dp(2))
        })
        addSlider("Position jitter", canvas.brushPositionJitterPct, 0, 100, "% of size") { canvas.brushPositionJitterPct = it }
        addSlider("Thickness jitter", canvas.brushThicknessJitterPct, 0, 100, "%") { canvas.brushThicknessJitterPct = it }
        addSlider("Opacity jitter", canvas.brushOpacityJitterPct, 0, 100, "%") { canvas.brushOpacityJitterPct = it }
        addSlider("Angle jitter", canvas.brushAngleJitterDeg, 0, 180, "°") { canvas.brushAngleJitterDeg = it }
        addSlider("Particle density", canvas.brushParticleDensityPct, 10, 300, "%") { canvas.brushParticleDensityPct = it }
        box.addView(TextView(this).apply {
            text = "NATURAL MEDIA"
            setTextColor(Color.BLACK); textSize = 13f; setPadding(0, dp(14), 0, dp(2))
        })
        box.addView(TextView(this).apply { text = "Painting medium"; setTextColor(Color.DKGRAY); setPadding(0, dp(5), 0, dp(2)) })
        val mediaSpinner = Spinner(this)
        mediaSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, NaturalMediaEngine.modes)
        mediaSpinner.setSelection(NaturalMediaEngine.modes.indexOf(canvas.naturalMediaMode).coerceAtLeast(0))
        mediaSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { canvas.naturalMediaMode = NaturalMediaEngine.modes[position] }
        }
        box.addView(mediaSpinner)
        addSlider("Wetness", canvas.naturalMediaWetnessPct, 0, 100, "%") { canvas.naturalMediaWetnessPct = it }
        addSlider("Pigment load", canvas.naturalMediaPigmentPct, 0, 100, "%") { canvas.naturalMediaPigmentPct = it }
        addSlider("Paper / bristle grain", canvas.naturalMediaPaperGrainPct, 0, 100, "%") { canvas.naturalMediaPaperGrainPct = it }
        addSlider("Canvas color pickup (oil)", canvas.naturalMediaColorPickupPct, 0, 100, "%") { canvas.naturalMediaColorPickupPct = it }
        box.addView(TextView(this).apply { text = "Watercolor creates soft pigment diffusion and pooled edges; Oil Paint adds bristle breakup and optional color pickup; Dry Brush creates textured gaps."; setTextColor(Color.GRAY); textSize = 12f; setPadding(0, dp(4), 0, dp(8)) })
        box.addView(TextView(this).apply {
            text = "BRUSH TEXTURE"
            setTextColor(Color.BLACK); textSize = 13f; setPadding(0, dp(14), 0, dp(2))
        })
        box.addView(TextView(this).apply { text = "Texture pattern"; setTextColor(Color.DKGRAY); setPadding(0, dp(5), 0, dp(2)) })
        val textureNames = com.memelab.editor.tools.BrushTextureEngine.patterns
        box.addView(Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, textureNames)
            setSelection(textureNames.indexOf(canvas.brushTexturePattern).coerceAtLeast(0))
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { canvas.brushTexturePattern = textureNames[position] }
            }
        })
        addSlider("Texture opacity", canvas.brushTextureOpacityPct, 0, 100, "%") { canvas.brushTextureOpacityPct = it }
        addSlider("Texture scale", canvas.brushTextureScalePct, 10, 400, "%") { canvas.brushTextureScalePct = it }
        addSlider("Texture angle", canvas.brushTextureAngleDeg, 0, 359, "°") { canvas.brushTextureAngleDeg = it }
        fun textureToggle(label: String, checked: Boolean, changed: (Boolean) -> Unit) {
            box.addView(CheckBox(this).apply { text = label; isChecked = checked; setOnCheckedChangeListener { _, value -> changed(value) } })
        }
        textureToggle("Texture moves with the brush", canvas.brushTextureMovesWithBrush) { canvas.brushTextureMovesWithBrush = it }
        textureToggle("Texture antialiasing", canvas.brushTextureAntialias) { canvas.brushTextureAntialias = it }
        textureToggle("Invert texture", canvas.brushTextureInverted) { canvas.brushTextureInverted = it }
        box.addView(TextView(this).apply {
            text = "Textures are applied as alpha masks when the stroke is committed. Solid keeps the original brush. Paper, Canvas, Grain, Noise, Crosshatch, Dots and Fibers create different surface effects."
            setTextColor(Color.DKGRAY); textSize = 12f; setPadding(0, dp(8), 0, 0)
        })
        box.addView(TextView(this).apply {
            text = "Round keeps continuous strokes. Square, Diamond and Star place repeated stamps along the stroke path. Spacing controls the gap; density adds or removes stamps. Jitter randomizes each stamp's position, size, opacity and angle. Zero jitter keeps stamps uniform."
            setTextColor(Color.DKGRAY); textSize = 12f; setPadding(0, dp(8), 0, 0)
        })
        box.addView(TextView(this).apply {
            text = "START / END DYNAMICS"
            setTextColor(Color.BLACK); textSize = 13f; setPadding(0, dp(14), 0, dp(2))
        })
        addSlider("Start thickness", canvas.brushStartThicknessPct, 1, 200, "%") { canvas.brushStartThicknessPct = it }
        addSlider("End thickness", canvas.brushEndThicknessPct, 1, 200, "%") { canvas.brushEndThicknessPct = it }
        addSlider("Start opacity", canvas.brushStartOpacityPct, 0, 100, "%") { canvas.brushStartOpacityPct = it }
        addSlider("End opacity", canvas.brushEndOpacityPct, 0, 100, "%") { canvas.brushEndOpacityPct = it }
        addSlider("Start fade length", canvas.brushStartFadePct, 0, 100, "%") { canvas.brushStartFadePct = it }
        addSlider("End fade length", canvas.brushEndFadePct, 0, 100, "%") { canvas.brushEndFadePct = it }
        box.addView(TextView(this).apply {
            text = "PRESSURE & SPEED DYNAMICS"
            setTextColor(Color.BLACK); textSize = 13f; setPadding(0, dp(14), 0, dp(2))
        })
        addSlider("Pressure → thickness", canvas.brushPressureThicknessSensitivity, 0, 100, "%") { canvas.brushPressureThicknessSensitivity = it }
        addSlider("Pressure → opacity", canvas.brushPressureOpacitySensitivity, 0, 100, "%") { canvas.brushPressureOpacitySensitivity = it }
        addSlider("Speed → thickness", canvas.brushSpeedThicknessSensitivity, 0, 100, "%") { canvas.brushSpeedThicknessSensitivity = it }
        addSlider("Speed → opacity", canvas.brushSpeedOpacitySensitivity, 0, 100, "%") { canvas.brushSpeedOpacitySensitivity = it }
        box.addView(TextView(this).apply { text = "STYLUS PRO · TILT / AZIMUTH / CALIBRATION"; setTextColor(Color.BLACK); textSize = 13f; setPadding(0, dp(14), 0, dp(2)) })
        addSwitch("Tilt controls nib shape", canvas.stylusTiltEnabled) { canvas.stylusTiltEnabled = it }
        addSlider("Tilt response", canvas.stylusTiltResponsePct, 0, 100, "%") { canvas.stylusTiltResponsePct = it }
        addSwitch("Azimuth controls brush direction", canvas.stylusAzimuthEnabled) { canvas.stylusAzimuthEnabled = it }
        addSwitch("Stylus rotation controls brush direction", canvas.stylusRotationEnabled) { canvas.stylusRotationEnabled = it }
        addSlider("Pressure minimum", canvas.stylusPressureMinimumPct, 0, 95, "%") { canvas.stylusPressureMinimumPct = it; if (canvas.stylusPressureMaximumPct <= it) canvas.stylusPressureMaximumPct = (it + 1).coerceAtMost(100) }
        addSlider("Pressure maximum", canvas.stylusPressureMaximumPct, canvas.stylusPressureMinimumPct + 1, 100, "%") { canvas.stylusPressureMaximumPct = it }
        addSlider("Pressure curve", (canvas.stylusPressureCurve * 100).toInt(), 35, 250, "%") { canvas.stylusPressureCurve = it / 100f }
        box.addView(TextView(this).apply { text = "Tilt and azimuth require a compatible stylus and device. Finger input keeps the existing behavior. Pressure calibration remaps the stylus's reported range before thickness and opacity dynamics are applied. A curve above 100% favors firmer pressure; below 100% responds more quickly to light pressure."; setTextColor(Color.DKGRAY); textSize = 12f; setPadding(0, dp(8), 0, 0) })
        box.addView(TextView(this).apply {
            text = "Pressure sensitivity responds to stylus pressure when supported; finger input uses the device-reported pressure. Speed sensitivity makes faster strokes thinner and/or lighter. Set each slider to 0% to disable that response. Changes apply to the next stroke."

            setTextColor(Color.DKGRAY)
            textSize = 12f
            setPadding(0, dp(8), 0, 0)
        })
        return scroll
    }


    private fun showAdvancedColorStudio() {
        val prefs = getSharedPreferences("ava_advanced_color_studio_v1", MODE_PRIVATE)
        val palettes = JSONArray(prefs.getString("palettes", "[]") ?: "[]")
        val projectLibrary = canvas.projectColorLibraryJson.takeIf { it.isNotBlank() }?.let { runCatching { ColorLibraryEngine.decode(it) }.getOrNull() }
        val saved = mutableListOf<AdvancedColorStudio.Palette>()
        if (projectLibrary != null) saved.addAll(projectLibrary.palettes) else for (i in 0 until palettes.length()) try {
            val item = palettes.getJSONObject(i)
            val colors = item.getJSONArray("colors")
            val values = (0 until colors.length()).map { colors.getInt(it) }
            if (values.isNotEmpty()) saved.add(AdvancedColorStudio.Palette(item.optString("name", "Palette ${i + 1}"), values))
        } catch (_: Exception) { }

        val colorHistory = JSONArray(prefs.getString("history", "[]") ?: "[]").let { a -> (0 until a.length()).mapNotNull { runCatching { a.getInt(it) }.getOrNull() }.take(ColorLibraryEngine.MAX_HISTORY) }.toMutableList()
        val savedSwatches = (projectLibrary?.swatches ?: JSONArray(prefs.getString("swatches", "[]") ?: "[]").let { a -> (0 until a.length()).mapNotNull { runCatching { a.getInt(it) }.getOrNull() }.distinct().takeLast(ColorLibraryEngine.MAX_SWATCHES) }).toMutableList()
        var selected = canvas.brushColor
        fun syncProjectColorLibrary() {
            canvas.projectColorLibraryJson = ColorLibraryEngine.encode(saved, savedSwatches)
        }
        var selectedHarmony = AdvancedColorStudio.Harmony.COMPLEMENTARY
        var colorSpace = "HSV"
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(8)) }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(box) }
        val preview = TextView(this).apply {
            text = AdvancedColorStudio.hex(selected); gravity = Gravity.CENTER; textSize = 17f
            setTextColor(AdvancedColorStudio.contrastText(selected)); setPadding(dp(8), dp(14), dp(8), dp(14))
            background = GradientDrawable().apply { setColor(selected); cornerRadius = dp(10).toFloat() }
        }
        box.addView(preview, LinearLayout.LayoutParams(-1, dp(54)))
        fun section(title: String) { box.addView(TextView(this).apply { text = title; textSize = 13f; setTypeface(null, android.graphics.Typeface.BOLD); setTextColor(Color.LTGRAY); setPadding(0, dp(12), 0, dp(5)) }) }
        val hex = EditText(this).apply { setSingleLine(); hint = "HEX · #RRGGBB"; setText(AdvancedColorStudio.hex(selected)); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
        box.addView(hex)
        box.addView(TextView(this).apply { text = "Interactive hue & saturation wheel"; setTextColor(Color.LTGRAY); setPadding(0, dp(8), 0, dp(3)) })
        val colorWheel = ColorWheelView(this, selected) { color ->
            selected = color
            preview.text = AdvancedColorStudio.hex(selected); preview.setTextColor(AdvancedColorStudio.contrastText(selected))
            (preview.background as? GradientDrawable)?.setColor(selected)
            hex.setText(AdvancedColorStudio.hex(selected))
        }
        box.addView(colorWheel, LinearLayout.LayoutParams(-1, dp(190)))
        val spaceRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val hsvButton = Button(this).apply { text = "HSV" }
        val hslButton = Button(this).apply { text = "HSL" }
        spaceRow.addView(hsvButton, LinearLayout.LayoutParams(0, dp(42), 1f)); spaceRow.addView(hslButton, LinearLayout.LayoutParams(0, dp(42), 1f)); box.addView(spaceRow)
        val sliderLabels = listOf(TextView(this), TextView(this), TextView(this))
        val sliders = listOf(SeekBar(this), SeekBar(this), SeekBar(this)).onEach { Studio.styleSeekBar(it) }
        val sliderNames = arrayOf("Hue", "Saturation", "Value")
        for (i in 0..2) {
            box.addView(sliderLabels[i]); sliders[i].max = if (i == 0) 359 else 100; box.addView(sliders[i])
        }
        val harmonySpinner = Spinner(this)
        val harmonyValues = AdvancedColorStudio.Harmony.values()
        harmonySpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, harmonyValues.map { it.name.replace('_', ' ').lowercase().replaceFirstChar { c -> c.uppercase() } })
        box.addView(TextView(this).apply { text = "Color harmony"; setTextColor(Color.LTGRAY); setPadding(0, dp(8), 0, 0) })
        box.addView(harmonySpinner)
        val harmonyGrid = GridLayout(this).apply { columnCount = 5; useDefaultMargins = true }
        box.addView(harmonyGrid)
        val shadeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        box.addView(TextView(this).apply { text = "Tints & shades"; setTextColor(Color.LTGRAY); setPadding(0, dp(10), 0, dp(4)) })
        box.addView(shadeRow)
        fun colorChip(color: Int, size: Int = 42, action: () -> Unit): View = View(this).apply {
            background = GradientDrawable().apply { setColor(color); cornerRadius = dp(7).toFloat(); setStroke(dp(1), 0x66888888) }
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(38)).apply { rightMargin = dp(5); bottomMargin = dp(5) }
            contentDescription = AdvancedColorStudio.hex(color)
        }
        lateinit var renderSwatches: () -> Unit
        fun syncFromColor() {
            val components = if (colorSpace == "HSV") {
                val c = AdvancedColorStudio.hsv(selected); floatArrayOf(c.hue, c.saturation * 100f, c.value * 100f)
            } else {
                val c = AdvancedColorStudio.hsl(selected); floatArrayOf(c.hue, c.saturation * 100f, c.lightness * 100f)
            }
            preview.text = AdvancedColorStudio.hex(selected); preview.setTextColor(AdvancedColorStudio.contrastText(selected))
            (preview.background as? GradientDrawable)?.setColor(selected)
            hex.setText(AdvancedColorStudio.hex(selected))
            colorWheel.setSelectedColor(selected)
            val third = if (colorSpace == "HSV") "Value" else "Lightness"
            for (i in 0..2) { sliderLabels[i].text = "${if (i == 2) third else sliderNames[i]}: ${components[i].toInt()}"; sliders[i].progress = components[i].toInt() }
            renderSwatches()
        }
        renderSwatches = {
            harmonyGrid.removeAllViews()
            AdvancedColorStudio.harmony(selected, selectedHarmony).forEach { c ->
                harmonyGrid.addView(colorChip(c, 48) { selected = c; syncFromColor() })
            }
            shadeRow.removeAllViews()
            AdvancedColorStudio.shades(selected).forEach { c -> shadeRow.addView(colorChip(c, 38) { selected = c; syncFromColor() }) }
        }
        fun applySliderValues() {
            selected = if (colorSpace == "HSV") AdvancedColorStudio.fromHsv(sliders[0].progress.toFloat(), sliders[1].progress / 100f, sliders[2].progress / 100f)
                else AdvancedColorStudio.fromHsl(sliders[0].progress.toFloat(), sliders[1].progress / 100f, sliders[2].progress / 100f)
            preview.text = AdvancedColorStudio.hex(selected); preview.setTextColor(AdvancedColorStudio.contrastText(selected)); (preview.background as? GradientDrawable)?.setColor(selected)
            hex.setText(AdvancedColorStudio.hex(selected)); colorWheel.setSelectedColor(selected); renderSwatches()
        }
        sliders.forEachIndexed { index, seek -> seek.setOnSeekBarChangeListener(simpleListener { _ -> applySliderValues() }) }
        hsvButton.setOnClickListener { colorSpace = "HSV"; syncFromColor() }
        hslButton.setOnClickListener { colorSpace = "HSL"; syncFromColor() }
        harmonySpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { selectedHarmony = harmonyValues[position]; renderSwatches() }
        }
        section("Saved palettes")
        val savedPaletteRow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(savedPaletteRow)
        fun renderSavedPalettes() {
            savedPaletteRow.removeAllViews()
            if (saved.isEmpty()) savedPaletteRow.addView(TextView(this).apply { text = "No saved palettes yet"; setTextColor(Color.GRAY) })
            saved.forEachIndexed { index, palette ->
                val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                line.addView(TextView(this).apply { text = palette.name; setTextColor(Color.WHITE); textSize = 12f }, LinearLayout.LayoutParams(0, dp(38), 1f))
                palette.colors.take(7).forEach { c -> line.addView(colorChip(c, 28) { selected = c; syncFromColor() }) }
                line.addView(Button(this).apply { text = "Use"; setOnClickListener { selected = palette.colors.first(); syncFromColor(); Toast.makeText(this@MainActivity, "${palette.name} loaded", Toast.LENGTH_SHORT).show() } })
                line.addView(Button(this).apply { text = "Edit"; setOnClickListener {
                    val nameInput = EditText(this@MainActivity).apply { setSingleLine(); setText(palette.name); setSelection(palette.name.length) }
                    buildIbisAlertDialog().setTitle("Edit palette").setView(nameInput)
                        .setPositiveButton("Rename") { _, _ ->
                            val newName = nameInput.text.toString().trim().take(64)
                            if (newName.isNotEmpty()) saved[index] = saved[index].copy(name = newName)
                            persistColorPalettes(prefs, saved); syncProjectColorLibrary(); renderSavedPalettes()
                        }
                        .setNeutralButton("Replace colors") { _, _ ->
                            saved[index] = saved[index].copy(colors = AdvancedColorStudio.harmony(selected, selectedHarmony))
                            persistColorPalettes(prefs, saved); syncProjectColorLibrary(); renderSavedPalettes()
                        }.setNegativeButton("Cancel", null).show()
                } })
                line.addView(Button(this).apply { text = "↑"; isEnabled = index > 0; setOnClickListener { val item = saved.removeAt(index); saved.add(index - 1, item); persistColorPalettes(prefs, saved); syncProjectColorLibrary(); renderSavedPalettes() } })
                line.addView(Button(this).apply { text = "↓"; isEnabled = index < saved.lastIndex; setOnClickListener { val item = saved.removeAt(index); saved.add(index + 1, item); persistColorPalettes(prefs, saved); syncProjectColorLibrary(); renderSavedPalettes() } })
                line.addView(Button(this).apply { text = "×"; setOnClickListener { saved.removeAt(index); persistColorPalettes(prefs, saved); syncProjectColorLibrary(); renderSavedPalettes() } })
                savedPaletteRow.addView(line)
            }
        }
        val saveRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val paletteName = EditText(this).apply { hint = "Palette name"; setSingleLine(); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY) }
        saveRow.addView(paletteName, LinearLayout.LayoutParams(0, dp(48), 1f))
        saveRow.addView(Button(this).apply { text = "Save harmony"; setOnClickListener {
            val name = paletteName.text.toString().trim().ifBlank { "Palette ${saved.size + 1}" }
            saved.add(AdvancedColorStudio.Palette(name, AdvancedColorStudio.harmony(selected, selectedHarmony)))
            persistColorPalettes(prefs, saved)
            syncProjectColorLibrary()
            renderSavedPalettes(); Toast.makeText(this@MainActivity, "Palette saved", Toast.LENGTH_SHORT).show()
        } })
        box.addView(saveRow)
        section("Color history & saved swatches")
        val historyRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        box.addView(historyRow)
        fun renderHistory() {
            historyRow.removeAllViews()
            colorHistory.take(12).forEach { c -> historyRow.addView(colorChip(c, 34) { selected = c; syncFromColor() }) }
        }
        val swatchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        box.addView(swatchRow)
        fun renderSavedSwatches() {
            swatchRow.removeAllViews()
            savedSwatches.takeLast(14).forEach { c -> swatchRow.addView(colorChip(c, 34) { selected = c; syncFromColor() }) }
        }
        val libraryActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        libraryActions.addView(Button(this).apply { text = "Save swatch"; setOnClickListener {
            val updated = ColorLibraryEngine.addSwatch(savedSwatches, selected)
            savedSwatches.clear(); savedSwatches.addAll(updated)
            prefs.edit().putString("swatches", JSONArray(savedSwatches).toString()).apply()
            syncProjectColorLibrary()
            renderSavedSwatches(); Toast.makeText(this@MainActivity, "Swatch saved", Toast.LENGTH_SHORT).show()
        } }, LinearLayout.LayoutParams(0, dp(44), 1f))
        libraryActions.addView(Button(this).apply { text = "Export library"; setOnClickListener {
            pendingColorLibraryExport = ColorLibraryEngine.encode(saved, savedSwatches)
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"; putExtra(Intent.EXTRA_TITLE, "ava-color-library.json"); addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            startActivityForResult(intent, 615)
        } }, LinearLayout.LayoutParams(0, dp(44), 1f))
        libraryActions.addView(Button(this).apply { text = "Import library"; setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"; putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/json", "text/plain")); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            startActivityForResult(intent, 616)
        } }, LinearLayout.LayoutParams(0, dp(44), 1f))
        box.addView(libraryActions)
        syncProjectColorLibrary()
        renderSavedPalettes()
        renderHistory()
        renderSavedSwatches()
        syncFromColor()
        buildIbisAlertDialog().setTitle("Advanced Color Studio").setView(scroll)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Save palette") { _, _ ->
                val name = paletteName.text.toString().trim().ifBlank { "Palette ${saved.size + 1}" }
                saved.add(AdvancedColorStudio.Palette(name, AdvancedColorStudio.harmony(selected, selectedHarmony)))
                persistColorPalettes(prefs, saved)
                Toast.makeText(this, "Palette saved", Toast.LENGTH_SHORT).show()
            }
            .setPositiveButton("Apply color") { _, _ ->
                val parsed = AdvancedColorStudio.parseHex(hex.text.toString())
                canvas.brushColor = parsed ?: selected; syncProjectColorLibrary(); colorSwatchButton.setColor(canvas.brushColor); canvas.invalidate()
                val updatedHistory = ColorLibraryEngine.addToHistory(colorHistory, canvas.brushColor)
                colorHistory.clear(); colorHistory.addAll(updatedHistory)
                prefs.edit().putString("history", JSONArray(colorHistory).toString()).apply()
                persistColorPalettes(prefs, saved)
                syncProjectColorLibrary()
            }.show().also { dialog -> dialog.window?.setLayout((resources.displayMetrics.widthPixels * .94f).toInt(), (resources.displayMetrics.heightPixels * .88f).toInt()) }
    }

    private fun persistColorPalettes(prefs: android.content.SharedPreferences, palettes: List<AdvancedColorStudio.Palette>) {
        val array = JSONArray()
        palettes.forEach { palette -> array.put(JSONObject().put("name", palette.name).put("colors", JSONArray(palette.colors))) }
        prefs.edit().putString("palettes", array.toString()).apply()
    }

    private fun syncProjectColorLibraryFromPreferences() {
        val prefs = getSharedPreferences("ava_advanced_color_studio_v1", MODE_PRIVATE)
        val paletteArray = JSONArray(prefs.getString("palettes", "[]") ?: "[]")
        val palettes = mutableListOf<AdvancedColorStudio.Palette>()
        for (i in 0 until paletteArray.length()) runCatching {
            val item = paletteArray.getJSONObject(i); val colors = item.getJSONArray("colors")
            val values = (0 until colors.length()).map { colors.getInt(it) }
            if (values.isNotEmpty()) palettes.add(AdvancedColorStudio.Palette(item.optString("name", "Palette ${i + 1}"), values))
        }
        val swatchArray = JSONArray(prefs.getString("swatches", "[]") ?: "[]")
        val swatches = (0 until swatchArray.length()).mapNotNull { runCatching { swatchArray.getInt(it) }.getOrNull() }.distinct().takeLast(ColorLibraryEngine.MAX_SWATCHES)
        canvas.projectColorLibraryJson = ColorLibraryEngine.encode(palettes, swatches)
    }

    private fun showBrushColorDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(8), dp(14), dp(8)) }
        val preview = TextView(this).apply { text = "  Current brush color  "; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setPadding(8, 10, 8, 10); setBackgroundColor(canvas.brushColor) }
        box.addView(preview, LinearLayout.LayoutParams(-1, dp(42)))
        val wheel = ColorWheelView(this, canvas.brushColor) { color -> preview.setBackgroundColor(color) }
        box.addView(wheel, LinearLayout.LayoutParams(-1, dp(250)))
        val hex = EditText(this).apply { setSingleLine(); hint = "HEX e.g. #FF4081"; setText(String.format("#%06X", 0xFFFFFF and canvas.brushColor)) }
        box.addView(hex)
        val swatches = intArrayOf(Color.BLACK, Color.WHITE, Color.RED, Color.rgb(255,140,0), Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.rgb(156,39,176), Color.rgb(121,85,72), Color.GRAY)
        val row = GridLayout(this).apply { columnCount = 6 }
        swatches.forEach { color ->
            val chip = Button(this).apply { text = "●"; textSize = 18f; setTextColor(color); setOnClickListener { canvas.brushColor = color; preview.setBackgroundColor(color); hex.setText(String.format("#%06X", 0xFFFFFF and color)) } }
            row.addView(chip, GridLayout.LayoutParams().apply { width = dp(42); height = dp(42); setMargins(2,2,2,2) })
        }
        box.addView(row)
        buildIbisAlertDialog().setTitle("Color wheel").setView(box)
            .setNegativeButton("Cancel", null).setPositiveButton("Apply") { _, _ ->
                val parsed = runCatching { Color.parseColor(hex.text.toString().trim()) }.getOrNull()
                canvas.brushColor = parsed ?: wheel.selectedColor
                colorSwatchButton.setColor(canvas.brushColor); canvas.invalidate()
                val prefs = getSharedPreferences("ava_advanced_color_studio_v1", MODE_PRIVATE)
                val history = JSONArray(prefs.getString("history", "[]") ?: "[]")
                val current = (0 until history.length()).mapNotNull { runCatching { history.getInt(it) }.getOrNull() }
                prefs.edit().putString("history", JSONArray(ColorLibraryEngine.addToHistory(current, canvas.brushColor)).toString()).apply()
            }.show()
    }

    private fun captureBrushSettings(): JSONObject = JSONObject().apply {
        put("size", canvas.brushSize.toDouble()); put("opacity", canvas.brushOpacity); put("hardness", canvas.brushHardness)
        put("stampShape", canvas.brushStampShape); put("stampSpacing", canvas.brushStampSpacingPct); put("stampAspect", canvas.brushStampAspectPct); put("stampAngle", canvas.brushStampAngleDeg)
        put("positionJitter", canvas.brushPositionJitterPct); put("thicknessJitter", canvas.brushThicknessJitterPct); put("opacityJitter", canvas.brushOpacityJitterPct); put("angleJitter", canvas.brushAngleJitterDeg); put("particleDensity", canvas.brushParticleDensityPct)
        put("texturePattern", canvas.brushTexturePattern); put("textureOpacity", canvas.brushTextureOpacityPct); put("textureScale", canvas.brushTextureScalePct); put("textureAngle", canvas.brushTextureAngleDeg)
        put("textureMoves", canvas.brushTextureMovesWithBrush); put("textureAntialias", canvas.brushTextureAntialias); put("textureInverted", canvas.brushTextureInverted)
        put("startThickness", canvas.brushStartThicknessPct); put("endThickness", canvas.brushEndThicknessPct); put("startOpacity", canvas.brushStartOpacityPct); put("endOpacity", canvas.brushEndOpacityPct); put("startFade", canvas.brushStartFadePct); put("endFade", canvas.brushEndFadePct)
        put("pressureThickness", canvas.brushPressureThicknessSensitivity); put("pressureOpacity", canvas.brushPressureOpacitySensitivity); put("speedThickness", canvas.brushSpeedThicknessSensitivity); put("speedOpacity", canvas.brushSpeedOpacitySensitivity)
        put("stylusTiltEnabled", canvas.stylusTiltEnabled); put("stylusTiltResponse", canvas.stylusTiltResponsePct); put("stylusAzimuthEnabled", canvas.stylusAzimuthEnabled); put("stylusRotationEnabled", canvas.stylusRotationEnabled)
        put("stylusPressureMin", canvas.stylusPressureMinimumPct); put("stylusPressureMax", canvas.stylusPressureMaximumPct); put("stylusPressureCurve", canvas.stylusPressureCurve.toDouble())
        put("naturalMediaMode", canvas.naturalMediaMode); put("naturalMediaWetness", canvas.naturalMediaWetnessPct)
        put("naturalMediaPigment", canvas.naturalMediaPigmentPct); put("naturalMediaGrain", canvas.naturalMediaPaperGrainPct)
        put("naturalMediaPickup", canvas.naturalMediaColorPickupPct)
    }

    private fun applyBrushSettings(o: JSONObject) {
        canvas.brushSize = o.optDouble("size", canvas.brushSize.toDouble()).toFloat(); canvas.brushOpacity = o.optInt("opacity", canvas.brushOpacity); canvas.brushHardness = o.optInt("hardness", canvas.brushHardness)
        canvas.brushStampShape = o.optString("stampShape", canvas.brushStampShape); canvas.brushStampSpacingPct = o.optInt("stampSpacing", canvas.brushStampSpacingPct); canvas.brushStampAspectPct = o.optInt("stampAspect", canvas.brushStampAspectPct); canvas.brushStampAngleDeg = o.optInt("stampAngle", canvas.brushStampAngleDeg)
        canvas.brushPositionJitterPct = o.optInt("positionJitter", canvas.brushPositionJitterPct); canvas.brushThicknessJitterPct = o.optInt("thicknessJitter", canvas.brushThicknessJitterPct); canvas.brushOpacityJitterPct = o.optInt("opacityJitter", canvas.brushOpacityJitterPct); canvas.brushAngleJitterDeg = o.optInt("angleJitter", canvas.brushAngleJitterDeg); canvas.brushParticleDensityPct = o.optInt("particleDensity", canvas.brushParticleDensityPct)
        canvas.brushTexturePattern = o.optString("texturePattern", canvas.brushTexturePattern); canvas.brushTextureOpacityPct = o.optInt("textureOpacity", canvas.brushTextureOpacityPct); canvas.brushTextureScalePct = o.optInt("textureScale", canvas.brushTextureScalePct); canvas.brushTextureAngleDeg = o.optInt("textureAngle", canvas.brushTextureAngleDeg)
        canvas.brushTextureMovesWithBrush = o.optBoolean("textureMoves", canvas.brushTextureMovesWithBrush); canvas.brushTextureAntialias = o.optBoolean("textureAntialias", canvas.brushTextureAntialias); canvas.brushTextureInverted = o.optBoolean("textureInverted", canvas.brushTextureInverted)
        canvas.brushStartThicknessPct = o.optInt("startThickness", canvas.brushStartThicknessPct); canvas.brushEndThicknessPct = o.optInt("endThickness", canvas.brushEndThicknessPct); canvas.brushStartOpacityPct = o.optInt("startOpacity", canvas.brushStartOpacityPct); canvas.brushEndOpacityPct = o.optInt("endOpacity", canvas.brushEndOpacityPct); canvas.brushStartFadePct = o.optInt("startFade", canvas.brushStartFadePct); canvas.brushEndFadePct = o.optInt("endFade", canvas.brushEndFadePct)
        canvas.brushPressureThicknessSensitivity = o.optInt("pressureThickness", canvas.brushPressureThicknessSensitivity); canvas.brushPressureOpacitySensitivity = o.optInt("pressureOpacity", canvas.brushPressureOpacitySensitivity); canvas.brushSpeedThicknessSensitivity = o.optInt("speedThickness", canvas.brushSpeedThicknessSensitivity); canvas.brushSpeedOpacitySensitivity = o.optInt("speedOpacity", canvas.brushSpeedOpacitySensitivity)
        canvas.stylusTiltEnabled = o.optBoolean("stylusTiltEnabled", canvas.stylusTiltEnabled); canvas.stylusTiltResponsePct = o.optInt("stylusTiltResponse", canvas.stylusTiltResponsePct); canvas.stylusAzimuthEnabled = o.optBoolean("stylusAzimuthEnabled", canvas.stylusAzimuthEnabled); canvas.stylusRotationEnabled = o.optBoolean("stylusRotationEnabled", canvas.stylusRotationEnabled)
        canvas.stylusPressureMinimumPct = o.optInt("stylusPressureMin", canvas.stylusPressureMinimumPct); canvas.stylusPressureMaximumPct = o.optInt("stylusPressureMax", canvas.stylusPressureMaximumPct); canvas.stylusPressureCurve = o.optDouble("stylusPressureCurve", canvas.stylusPressureCurve.toDouble()).toFloat()
        canvas.naturalMediaMode = o.optString("naturalMediaMode", canvas.naturalMediaMode); canvas.naturalMediaWetnessPct = o.optInt("naturalMediaWetness", canvas.naturalMediaWetnessPct)
        canvas.naturalMediaPigmentPct = o.optInt("naturalMediaPigment", canvas.naturalMediaPigmentPct); canvas.naturalMediaPaperGrainPct = o.optInt("naturalMediaGrain", canvas.naturalMediaPaperGrainPct)
        canvas.naturalMediaColorPickupPct = o.optInt("naturalMediaPickup", canvas.naturalMediaColorPickupPct)
    }

    private fun saveCurrentBrushProfile() {
        brushPresetPrefs.edit().putString("style_${selectedBrushStyle.name}", captureBrushSettings().toString()).apply()
    }

    private fun brushPresetSize(name: String): Float? {
        if (name == selectedBrushStyle.name) return canvas.brushSize
        val raw = brushPresetPrefs.getString("style_$name", null) ?: return null
        val v = runCatching { JSONObject(raw).optDouble("size", Double.NaN) }.getOrNull() ?: return null
        return if (v.isNaN()) null else v.toFloat()
    }

    private fun toggleBrushFavorite(name: String) {
        val set = (brushPresetPrefs.getStringSet("favorite_styles", emptySet()) ?: emptySet()).toMutableSet()
        if (!set.add(name)) set.remove(name)
        brushPresetPrefs.edit().putStringSet("favorite_styles", set).apply()
    }

    private fun loadBrushProfile(style: BrushStyle) {
        val raw = brushPresetPrefs.getString("style_${style.name}", null) ?: return
        runCatching { applyBrushSettings(JSONObject(raw)) }
    }

    private fun customBrushes(): JSONArray = runCatching { JSONArray(brushPresetPrefs.getString("custom_brushes", "[]")) }.getOrElse { JSONArray() }

    private fun saveCustomBrush(name: String, duplicate: Boolean = false) {
        val items = customBrushes()
        val cleanName = name.trim().take(32).ifBlank { "Custom Brush" }
        items.put(JSONObject().put("id", System.currentTimeMillis().toString()).put("name", cleanName).put("baseStyle", selectedBrushStyle.name).put("settings", captureBrushSettings()))
        brushPresetPrefs.edit().putString("custom_brushes", items.toString()).apply()
        Toast.makeText(this, if (duplicate) "Brush duplicated" else "Custom brush saved", Toast.LENGTH_SHORT).show()
    }

    private fun promptSaveCustomBrush(duplicate: Boolean = false) {
        val input = EditText(this).apply { setSingleLine(); setText(if (duplicate) "${selectedBrushStyle.name.replace('_',' ')} Copy" else "My ${selectedBrushStyle.name.replace('_',' ')}") }
        buildIbisAlertDialog().setTitle(if (duplicate) "Duplicate brush" else "Save as custom brush").setView(input)
            .setNegativeButton("Cancel", null).setPositiveButton("Save") { _, _ -> saveCustomBrush(input.text.toString(), duplicate) }.show()
    }

    private fun showCustomBrushes() {
        val items = customBrushes()
        if (items.length() == 0) { Toast.makeText(this, "No custom brushes saved yet", Toast.LENGTH_SHORT).show(); return }
        val labels = Array(items.length()) { i -> items.optJSONObject(i)?.optString("name", "Custom Brush") ?: "Custom Brush" }
        buildIbisAlertDialog().setTitle("Custom brushes")
            .setItems(labels) { _, which ->
                val item = items.optJSONObject(which) ?: return@setItems
                val style = runCatching { BrushStyle.valueOf(item.optString("baseStyle", "PEN")) }.getOrDefault(BrushStyle.PEN)
                saveCurrentBrushProfile(); selectedBrushStyle = style; canvas.brushStyle = style
                runCatching { applyBrushSettings(item.optJSONObject("settings") ?: JSONObject()) }
                Toast.makeText(this, "${labels[which]} selected", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Manage") { _, _ -> manageCustomBrushes() }
            .setNegativeButton("Close", null).show()
    }

    private fun manageCustomBrushes() {
        val items = customBrushes()
        if (items.length() == 0) return
        val labels = Array(items.length()) { i -> items.optJSONObject(i)?.optString("name", "Custom Brush") ?: "Custom Brush" }
        buildIbisAlertDialog().setTitle("Manage custom brushes").setItems(labels) { _, which ->
            val selected = items.optJSONObject(which) ?: return@setItems
            buildIbisAlertDialog().setTitle(selected.optString("name"))
                .setItems(arrayOf("Apply", "Rename", "Delete")) { _, action ->
                    when (action) {
                        0 -> { val style = runCatching { BrushStyle.valueOf(selected.optString("baseStyle", "PEN")) }.getOrDefault(BrushStyle.PEN); saveCurrentBrushProfile(); selectedBrushStyle = style; canvas.brushStyle = style; runCatching { applyBrushSettings(selected.optJSONObject("settings") ?: JSONObject()) } }
                        1 -> { val input = EditText(this).apply { setText(selected.optString("name")); setSingleLine() }; buildIbisAlertDialog().setTitle("Rename brush").setView(input).setNegativeButton("Cancel", null).setPositiveButton("Save") { _, _ -> selected.put("name", input.text.toString().trim().take(32).ifBlank { "Custom Brush" }); brushPresetPrefs.edit().putString("custom_brushes", items.toString()).apply() }.show() }
                        2 -> { items.remove(which); brushPresetPrefs.edit().putString("custom_brushes", items.toString()).apply(); Toast.makeText(this, "Custom brush deleted", Toast.LENGTH_SHORT).show() }
                    }
                }.setNegativeButton("Cancel", null).show()
        }.setNegativeButton("Close", null).show()
    }

    private fun brushCategory(style: BrushStyle): String {
        return when (style) {
            BrushStyle.PRO_PEN, BrushStyle.PEN, BrushStyle.DIP_PEN, BrushStyle.G_PEN,
            BrushStyle.MAPPING_PEN, BrushStyle.SOFT_MAPPING_PEN_BLEED, BrushStyle.TECHNICAL_PEN, BrushStyle.MONOLINE,
            BrushStyle.REALISTIC_INK, BrushStyle.BRUSH_PEN -> "Ink"
            BrushStyle.MARKER, BrushStyle.BLURRING_MARKER, BrushStyle.AIRBRUSH, BrushStyle.SOFT, BrushStyle.FELT_TIP,
            BrushStyle.CALLIGRAPHY, BrushStyle.WATERCOLOR, BrushStyle.OIL_PAINT, BrushStyle.ACRYLIC, BrushStyle.GOUACHE, BrushStyle.FLAT_BRUSH, BrushStyle.DRY_BRUSH -> "Paint"
            BrushStyle.PENCIL, BrushStyle.SOFT_PENCIL, BrushStyle.COLORED_PENCIL, BrushStyle.CHARCOAL, BrushStyle.CHALK, BrushStyle.GRAIN, BrushStyle.ROUGH, BrushStyle.SLICED_LINE, BrushStyle.SKETCH_PENCIL, BrushStyle.COARSE_PENCIL, BrushStyle.VINTAGE_TILT_MESH -> "Texture"
            BrushStyle.NEON, BrushStyle.DOTS, BrushStyle.PARTICLES, BrushStyle.TRIANGLE_STAMP, BrushStyle.SPLATTER -> "Effects"
            BrushStyle.PIXEL_BRUSH -> "Other"
            else -> "Other"
        }
    }

    private fun exportBrushPreset() {
        saveCurrentBrushProfile()
        val payload = JSONObject()
            .put("format", "ava-brush-preset")
            .put("version", 1)
            .put("name", "${selectedBrushStyle.name.replace('_', ' ')} Preset")
            .put("baseStyle", selectedBrushStyle.name)
            .put("settings", captureBrushSettings())
        pendingBrushPresetExport = payload.toString(2)
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "ava-${selectedBrushStyle.name.lowercase()}-brush.json")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, 613)
    }

    private fun exportBrushPack() {
        val items = customBrushes()
        if (items.length() == 0) {
            Toast.makeText(this, "Save at least one custom brush first", Toast.LENGTH_SHORT).show()
            return
        }
        val payload = JSONObject()
            .put("format", "ava-brush-pack")
            .put("version", 1)
            .put("presets", items)
        pendingBrushPresetExport = payload.toString(2)
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "ava-custom-brush-pack.json")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, 613)
    }

    private fun importBrushPreset() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/json", "text/plain"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, 614)
    }

    private fun applyImportedBrushPreset(uri: Uri) {
        val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalArgumentException("Could not read brush preset")
        require(raw.length <= 256_000) { "Brush preset file is too large" }
        val root = JSONObject(raw)
        require(root.optInt("version", 0) == 1) { "Unsupported brush preset version" }
        val format = root.optString("format")
        val entries = when (format) {
            "ava-brush-preset" -> JSONArray().put(root)
            "ava-brush-pack" -> root.optJSONArray("presets") ?: throw IllegalArgumentException("Brush pack is empty")
            else -> throw IllegalArgumentException("This is not an AVA brush preset or brush pack")
        }
        require(entries.length() in 1..200) { "The brush pack must contain between 1 and 200 presets" }
        val items = customBrushes()
        require(items.length() + entries.length() <= 200) { "Custom brush limit reached (200)" }
        var firstStyle: BrushStyle? = null
        var firstSettings: JSONObject? = null
        for (index in 0 until entries.length()) {
            val entry = entries.optJSONObject(index) ?: throw IllegalArgumentException("Invalid brush entry #${index + 1}")
            val style = runCatching { BrushStyle.valueOf(entry.optString("baseStyle")) }
                .getOrElse { throw IllegalArgumentException("Brush entry #${index + 1} uses an unknown brush type") }
            val settings = entry.optJSONObject("settings") ?: throw IllegalArgumentException("Brush settings are missing in entry #${index + 1}")
            val clean = JSONObject().apply {
                val keys = arrayOf("size", "opacity", "hardness", "stampShape", "stampSpacing", "stampAspect", "stampAngle", "positionJitter", "thicknessJitter", "opacityJitter", "angleJitter", "particleDensity", "texturePattern", "textureOpacity", "textureScale", "textureAngle", "textureMoves", "textureAntialias", "textureInverted", "startThickness", "endThickness", "startOpacity", "endOpacity", "startFade", "endFade", "pressureThickness", "pressureOpacity", "speedThickness", "speedOpacity")
                keys.forEach { key -> if (settings.has(key)) put(key, settings.get(key)) }
                put("size", optDouble("size", 36.0).coerceIn(1.0, 2000.0))
                listOf("opacity", "hardness", "textureOpacity", "startOpacity", "endOpacity", "pressureThickness", "pressureOpacity", "speedThickness", "speedOpacity", "positionJitter", "thicknessJitter", "opacityJitter", "startFade", "endFade").forEach { key -> if (has(key)) put(key, optInt(key).coerceIn(0, 100)) }
                listOf("stampSpacing", "stampAspect", "particleDensity", "textureScale").forEach { key -> if (has(key)) put(key, optInt(key).coerceIn(5, 400)) }
                listOf("stampAngle", "textureAngle").forEach { key -> if (has(key)) put(key, optInt(key).coerceIn(0, 359)) }
                if (has("angleJitter")) put("angleJitter", optInt("angleJitter").coerceIn(0, 180))
            }
            val name = entry.optString("name", "Imported Brush").trim().take(32).ifBlank { "Imported Brush ${index + 1}" }
            items.put(JSONObject().put("id", "import-${System.currentTimeMillis()}-$index").put("name", name).put("baseStyle", style.name).put("settings", clean))
            if (firstStyle == null) { firstStyle = style; firstSettings = clean }
        }
        brushPresetPrefs.edit().putString("custom_brushes", items.toString()).apply()
        if (firstStyle != null && firstSettings != null) {
            saveCurrentBrushProfile()
            selectedBrushStyle = firstStyle!!
            canvas.brushStyle = firstStyle!!
            applyBrushSettings(firstSettings!!)
            brushEraserState.brushSettings.preset = firstStyle!!
            brushEraserState.syncFromCanvas(canvas, selectedBrushStyle)
        }
        Toast.makeText(this, "Imported ${entries.length()} brush preset(s) into My Brushes", Toast.LENGTH_LONG).show()
    }

    private inner class BrushStrokePreviewView(
        context: android.content.Context,
        private val styleName: String,
        private val color: Int,
        private val settings: JSONObject
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val cy = h * .53f
            val path = android.graphics.Path().apply {
                moveTo(w * .08f, cy + h * .12f)
                cubicTo(w * .30f, h * .04f, w * .58f, h * .94f, w * .92f, cy - h * .10f)
            }
            val opacity = settings.optInt("opacity", 100).coerceIn(1, 100) * 255 / 100
            val size = settings.optDouble("size", 36.0).toFloat().coerceIn(2f, 200f)
            paint.color = color
            paint.alpha = opacity
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = (size * .22f).coerceIn(2f, h * .42f)
            paint.pathEffect = null
            when (styleName) {
                "AIRBRUSH", "SOFT" -> { paint.maskFilter = android.graphics.BlurMaskFilter((h * .10f).coerceAtLeast(2f), android.graphics.BlurMaskFilter.Blur.NORMAL); paint.strokeWidth = h * .30f }
                "CHALK", "PENCIL", "SOFT_PENCIL", "CHARCOAL", "GRAIN", "ROUGH", "SLICED_LINE", "SKETCH_PENCIL", "COARSE_PENCIL", "VINTAGE_TILT_MESH" -> { paint.alpha = (opacity * .72f).toInt(); paint.strokeWidth = (h * .20f).coerceAtLeast(2f); paint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f, 2f, 1f, 2f), 0f) }
                "DOTS", "PARTICLES", "TRIANGLE_STAMP" -> { paint.strokeWidth = h * .15f; paint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(1f, 5f), 0f) }
                "CALLIGRAPHY" -> { paint.strokeWidth = h * .35f; paint.strokeCap = Paint.Cap.SQUARE }
                "NEON" -> { paint.strokeWidth = h * .22f; paint.setShadowLayer(h * .18f, 0f, 0f, color) }
                "MARKER", "FELT_TIP" -> { paint.strokeWidth = h * .27f; paint.alpha = (opacity * .55f).toInt() }
                "BLURRING_MARKER" -> { paint.strokeWidth = h * .29f; paint.alpha = (opacity * .72f).toInt(); paint.maskFilter = android.graphics.BlurMaskFilter(h * .11f, android.graphics.BlurMaskFilter.Blur.NORMAL) }
                "WATERCOLOR" -> { paint.strokeWidth = h * .34f; paint.alpha = (opacity * .38f).toInt(); paint.maskFilter = android.graphics.BlurMaskFilter(h * .07f, android.graphics.BlurMaskFilter.Blur.NORMAL) }
                "OIL_PAINT" -> { paint.strokeWidth = h * .36f; paint.pathEffect = android.graphics.DiscretePathEffect(4f, 1.5f) }
                "FLAT_BRUSH" -> { paint.strokeWidth = h * .38f; paint.strokeCap = Paint.Cap.SQUARE }
                "DRY_BRUSH" -> { paint.strokeWidth = h * .25f; paint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f, 2f, 1f, 2f), 0f) }
                "SPLATTER" -> { paint.strokeWidth = h * .19f; paint.pathEffect = android.graphics.DiscretePathEffect(5f, 3f) }
                "PIXEL_BRUSH" -> { paint.strokeWidth = h * .22f; paint.isAntiAlias = false; paint.strokeCap = Paint.Cap.SQUARE }
                else -> Unit
            }
            canvas.drawPath(path, paint)
            paint.clearShadowLayer(); paint.maskFilter = null; paint.pathEffect = null
        }
    }

    private fun showBrushLibrary() {
        activateBrushTool()
        val styles = BrushStyle.values().toList()
        val labels = mapOf(
            BrushStyle.PRO_PEN to "Pro Pen", BrushStyle.PEN to "Pen", BrushStyle.MARKER to "Marker",
            BrushStyle.AIRBRUSH to "Airbrush", BrushStyle.PENCIL to "Pencil", BrushStyle.SOFT_PENCIL to "Soft Pencil (6B)", BrushStyle.COLORED_PENCIL to "Colored Pencil", BrushStyle.CHARCOAL to "Charcoal", BrushStyle.NEON to "Neon",
            BrushStyle.CHALK to "Chalk", BrushStyle.CALLIGRAPHY to "Calligraphy", BrushStyle.SOFT to "Soft Brush",
            BrushStyle.GRAIN to "Grain", BrushStyle.DOTS to "Dots", BrushStyle.PARTICLES to "Particles",
            BrushStyle.TRIANGLE_STAMP to "Triangle Stamp", BrushStyle.ROUGH to "Rough", BrushStyle.DIP_PEN to "Dip Pen (Hard)",
            BrushStyle.G_PEN to "G-Pen", BrushStyle.MAPPING_PEN to "Mapping Pen", BrushStyle.SOFT_MAPPING_PEN_BLEED to "Soft Mapping Pen (Bleed)", BrushStyle.TECHNICAL_PEN to "Technical Pen",
            BrushStyle.FELT_TIP to "Felt Tip Pen (Hard)", BrushStyle.BRUSH_PEN to "Brush Pen", BrushStyle.REALISTIC_INK to "Realistic Ink",
            BrushStyle.MONOLINE to "Monoline", BrushStyle.WATERCOLOR to "Watercolor", BrushStyle.OIL_PAINT to "Oil Paint", BrushStyle.ACRYLIC to "Acrylic", BrushStyle.GOUACHE to "Gouache",
            BrushStyle.FLAT_BRUSH to "Flat Brush", BrushStyle.DRY_BRUSH to "Dry Brush", BrushStyle.SPLATTER to "Splatter",
            BrushStyle.PIXEL_BRUSH to "Pixel Brush", BrushStyle.SLICED_LINE to "Sliced Line",
            BrushStyle.SKETCH_PENCIL to "Sketch Pencil", BrushStyle.COARSE_PENCIL to "Coarse Pencil",
            BrushStyle.VINTAGE_TILT_MESH to "Vintage Tilt Mesh 1", BrushStyle.BLURRING_MARKER to "Blurring Marker 1"
        )
        val favorites = (brushPresetPrefs.getStringSet("favorite_styles", emptySet()) ?: emptySet()).toMutableSet()
        val categories = listOf("All", "Simple", "Sketch", "Comic", "Ink", "Vector", "Airbrush", "Watercolor")
        val dark = Color.rgb(65, 65, 65)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(76, 76, 76)); cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.rgb(105, 105, 105))
            }
        }
        fun label(text: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
            this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER_VERTICAL
            typeface = if (bold) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
            includeFontPadding = false
        }
        lateinit var dialog: android.app.Dialog
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(label("Brush (${styles.size})", 20f, Color.WHITE, true), LinearLayout.LayoutParams(0, dp(44), 1f))
        val more = TextView(this).apply { text = "⋮"; textSize = 28f; gravity = Gravity.CENTER; setTextColor(Color.WHITE) }
        val closeBrushLibrary = TextView(this).apply {
            text = "✕"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(0xFF30363D.toInt())
            contentDescription = "Close brush library"
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(closeBrushLibrary, LinearLayout.LayoutParams(dp(42), dp(44)))
        header.addView(more, LinearLayout.LayoutParams(dp(42), dp(44)))
        panel.addView(header)
        val previewBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(10), dp(5), dp(10), dp(5))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(235, 235, 235)); cornerRadius = dp(10).toFloat()
            }
        }
        val previewHost = FrameLayout(this)
        fun refreshPreview() {
            previewHost.removeAllViews()
            previewHost.addView(BrushStrokePreviewView(this, selectedBrushStyle.name, canvas.brushColor, JSONObject()),
                FrameLayout.LayoutParams(-1, -1))
        }
        refreshPreview()
        previewBox.addView(previewHost, LinearLayout.LayoutParams(-1, dp(56)))
        val previewName = label(labels[selectedBrushStyle] ?: selectedBrushStyle.name.replace('_', ' '), 15f, Color.BLACK)
        previewBox.addView(previewName, LinearLayout.LayoutParams(-1, dp(24)))
        val previewParams = LinearLayout.LayoutParams(-1, dp(88)).apply { topMargin = dp(2); bottomMargin = dp(6) }
        panel.addView(previewBox, previewParams)

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val tabsPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply { setColor(Color.rgb(125, 125, 125)); cornerRadius = dp(8).toFloat(); setStroke(dp(2), Color.WHITE) }
            setPadding(dp(1), dp(1), dp(1), dp(1))
        }
        val tabButtons = mutableMapOf<String, TextView>()
        var selectedTab = "Basic"
        listOf("Basic", "Custom", "Online").forEach { tab ->
            val t = TextView(this).apply {
                text = tab; textSize = 14f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                setPadding(dp(8), 0, dp(8), 0); isClickable = true
            }
            tabButtons[tab] = t
            tabsPill.addView(t, LinearLayout.LayoutParams(0, dp(40), 1f))
        }
        tabs.addView(tabsPill, LinearLayout.LayoutParams(0, dp(42), 1f).apply { rightMargin = dp(8) })
        val searchButton = TextView(this).apply {
            text = "⌕"; textSize = 30f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.BLACK) }; isClickable = true
        }
        tabs.addView(searchButton, LinearLayout.LayoutParams(dp(44), dp(44)))
        panel.addView(tabs)
        val search = EditText(this).apply {
            hint = "Search brushes…"; textSize = 13f; setSingleLine(true)
            setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
            setPadding(dp(10), 0, dp(10), 0)
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.rgb(55,55,55)); cornerRadius = dp(9).toFloat() }
        }
        val searchHolder = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }
        searchHolder.addView(search, LinearLayout.LayoutParams(0, dp(40), 1f))
        panel.addView(searchHolder, LinearLayout.LayoutParams(-1, dp(42)))

        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        val sideScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val side = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        sideScroll.addView(side)
        body.addView(sideScroll, LinearLayout.LayoutParams(dp(82), -1))
        val rowsScroll = ScrollView(this).apply { isFillViewport = true }
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.WHITE) }
        rowsScroll.addView(rows)
        body.addView(rowsScroll, LinearLayout.LayoutParams(0, -1, 1f))
        panel.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(8))
            background = android.graphics.drawable.GradientDrawable().apply { setColor(0xDD444444.toInt()); cornerRadius = dp(12).toFloat() }
        }
        fun addBrushSlider(title: String, initial: Int, min: Int, max: Int, suffix: String, checker: Boolean = false, changed: (Int) -> Unit) {
            // ibisPaint-style row: title left, value right; below it [-] thick track with big round handle [+].
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            line.addView(label(title, 19f, Color.rgb(235, 235, 235)), LinearLayout.LayoutParams(0, dp(34), 1f))
            val value = label("$initial$suffix", 15f, Color.rgb(215, 215, 215))
            line.addView(value)
            controls.addView(line)

            fun roundButton(sign: String) = TextView(this).apply {
                text = sign; textSize = 22f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
                includeFontPadding = false; isClickable = true
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.BLACK) }
            }
            fun trackShape(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(4).toFloat(); setSize(-1, dp(7)) }
            val seek = SeekBar(this).apply {
                this.max = max - min; progress = (initial - min).coerceIn(0, this.max)
                splitTrack = false
                thumbTintList = null; progressTintList = null; progressBackgroundTintList = null
                val bg: android.graphics.drawable.Drawable
                val fill: android.graphics.drawable.Drawable
                if (checker) {
                    val cell = dp(4)
                    val bmp = Bitmap.createBitmap(cell * 2, cell * 2, Bitmap.Config.ARGB_8888)
                    val c = android.graphics.Canvas(bmp)
                    c.drawColor(Color.WHITE)
                    val p = android.graphics.Paint().apply { color = Color.rgb(205, 205, 205) }
                    c.drawRect(0f, 0f, cell.toFloat(), cell.toFloat(), p)
                    c.drawRect(cell.toFloat(), cell.toFloat(), cell * 2f, cell * 2f, p)
                    val tile = android.graphics.drawable.BitmapDrawable(resources, bmp).apply {
                        setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
                    }
                    val fade = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0x00000000, Color.BLACK)).apply { setSize(-1, dp(7)) }
                    bg = android.graphics.drawable.LayerDrawable(arrayOf(tile, fade))
                    fill = GradientDrawable().apply { setColor(Color.TRANSPARENT); setSize(-1, dp(7)) }
                } else {
                    bg = trackShape(Color.rgb(168, 168, 168))
                    fill = trackShape(Color.rgb(63, 111, 181))
                }
                val clip = android.graphics.drawable.ClipDrawable(fill, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL)
                progressDrawable = android.graphics.drawable.LayerDrawable(arrayOf(bg, clip)).apply {
                    setId(0, android.R.id.background); setId(1, android.R.id.progress)
                }
                thumb = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(Color.WHITE)
                    setStroke(dp(1), Color.rgb(176, 176, 176)); setSize(dp(22), dp(22))
                }
                thumbOffset = 0
                setPadding(dp(11), 0, dp(11), 0)
                setOnSeekBarChangeListener(simpleListener { n -> val v = n + min; value.text = "$v$suffix"; changed(v) })
            }
            val minus = roundButton("−").apply { setOnClickListener { seek.progress = (seek.progress - 1).coerceAtLeast(0) } }
            val plus = roundButton("+").apply { setOnClickListener { seek.progress = (seek.progress + 1).coerceAtMost(seek.max) } }
            val sliderLine = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            sliderLine.addView(minus, LinearLayout.LayoutParams(dp(30), dp(30)))
            sliderLine.addView(seek, LinearLayout.LayoutParams(0, dp(40), 1f))
            sliderLine.addView(plus, LinearLayout.LayoutParams(dp(30), dp(30)))
            controls.addView(sliderLine, LinearLayout.LayoutParams(-1, dp(40)))
        }
        addBrushSlider("Thickness", canvas.brushSize.toInt(), 2, 200, "px") { canvas.brushSize = it.toFloat() }
        addBrushSlider("Opacity", canvas.brushOpacity, 1, 100, "%", checker = true) { canvas.brushOpacity = it }
        panel.addView(controls, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

        fun updateTabs() {
            tabButtons.forEach { (name, view) ->
                view.background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (name == selectedTab) Color.WHITE else Color.rgb(125, 125, 125))
                    cornerRadius = dp(7).toFloat()
                }
                view.setTextColor(if (name == selectedTab) Color.BLACK else Color.WHITE)
            }
        }
        fun choose(style: BrushStyle) {
            saveCurrentBrushProfile(); selectedBrushStyle = style; canvas.brushStyle = style
            loadBrushProfile(style); brushEraserState.brushSettings.preset = style
            brushEraserState.syncFromCanvas(canvas, selectedBrushStyle)
            previewName.text = labels[style] ?: style.name.replace('_', ' ')
            refreshPreview()
        }
        fun renderRows() {
            side.removeAllViews(); rows.removeAllViews()
            val selectedCategory = side.tag as? String ?: "All"
            categories.forEach { category ->
                val item = label(when(category) { "All" -> "▥\nAll"; "Simple" -> "〰\nSimple"; "Sketch" -> "✎\nSketch"; "Comic" -> "▣\nComic"; "Ink" -> "◆\nInk"; "Vector" -> "⌁\nVector"; "Airbrush" -> "☷\nAirbrush"; else -> "◐\nWatercolor" }, 11f, if (selectedCategory == category) Color.rgb(110,180,255) else Color.WHITE)
                item.gravity = Gravity.CENTER; item.setPadding(dp(3), dp(7), dp(3), dp(7)); item.isClickable = true
                item.setBackgroundColor(Color.BLACK)
                item.setOnClickListener { side.tag = category; renderRows() }
                side.addView(item, LinearLayout.LayoutParams(-1, dp(65)))
            }
            if (selectedTab == "Online") {
                rows.addView(label("Online brush downloads are not connected yet.", 14f, Color.DKGRAY).apply { setPadding(dp(16), dp(24), dp(12), dp(12)) })
                return
            }
            val query = search.text.toString().trim().lowercase()
            val filtered = styles.filter { style ->
                val categoryOk = selectedCategory == "All" || when(selectedCategory) {
                    "Simple" -> style in listOf(BrushStyle.PEN, BrushStyle.PRO_PEN, BrushStyle.MONOLINE, BrushStyle.DIP_PEN, BrushStyle.G_PEN)
                    "Sketch" -> brushCategory(style) == "Texture" || style == BrushStyle.PENCIL
                    "Comic" -> style in listOf(BrushStyle.DIP_PEN, BrushStyle.G_PEN, BrushStyle.MAPPING_PEN, BrushStyle.SOFT_MAPPING_PEN_BLEED, BrushStyle.TECHNICAL_PEN, BrushStyle.BRUSH_PEN)
                    "Ink" -> brushCategory(style) == "Ink"
                    "Vector" -> style in listOf(BrushStyle.MONOLINE, BrushStyle.TECHNICAL_PEN, BrushStyle.PIXEL_BRUSH)
                    "Airbrush" -> style == BrushStyle.AIRBRUSH || style == BrushStyle.SOFT
                    else -> style == BrushStyle.WATERCOLOR
                }
                val tabOk = selectedTab != "Custom" || favorites.contains(style.name)
                categoryOk && tabOk && (query.isBlank() || (labels[style] ?: style.name).lowercase().contains(query))
            }
            filtered.forEach { style ->
                val item = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(3), dp(4), dp(3)); setBackgroundColor(if (style == selectedBrushStyle) Color.rgb(215,230,250) else Color.WHITE) }
                val saved = runCatching { JSONObject(brushPresetPrefs.getString("style_${style.name}", "{}") ?: "{}") }.getOrElse { JSONObject() }
                item.addView(BrushStrokePreviewView(this, style.name, canvas.brushColor, saved), LinearLayout.LayoutParams(dp(105), dp(48)))
                item.addView(label(labels[style] ?: style.name.replace('_',' '), 12f, Color.BLACK), LinearLayout.LayoutParams(0, -1, 1f))
                val star = TextView(this).apply { text = if (style.name in favorites) "★" else "+"; textSize = 22f; gravity = Gravity.CENTER; setTextColor(Color.DKGRAY)
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE); setStroke(dp(1), Color.rgb(190, 190, 190)) } }
                star.setOnClickListener { if (!favorites.add(style.name)) favorites.remove(style.name); brushPresetPrefs.edit().putStringSet("favorite_styles", favorites.toSet()).apply(); renderRows() }
                item.addView(star, LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(6) })
                val arrow = TextView(this).apply { text = "›"; textSize = 26f; gravity = Gravity.CENTER; setTextColor(Color.BLACK)
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE); setStroke(dp(1), Color.rgb(190, 190, 190)) } }
                arrow.setOnClickListener { choose(style); dialog.dismiss() }
                item.addView(arrow, LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(4) })
                item.setOnClickListener { choose(style); dialog.dismiss() }
                rows.addView(item, LinearLayout.LayoutParams(-1, dp(50)))
                rows.addView(View(this).apply { setBackgroundColor(0xFFE4E4E4.toInt()) }, LinearLayout.LayoutParams(-1, dp(1)))
            }
        }
        tabButtons.forEach { (name, view) -> view.setOnClickListener { selectedTab = name; updateTabs(); renderRows() } }
        searchButton.setOnClickListener { searchHolder.visibility = if (searchHolder.visibility == View.VISIBLE) View.GONE else View.VISIBLE; if (searchHolder.visibility == View.VISIBLE) search.requestFocus() else { search.setText(""); renderRows() } }
        more.setOnClickListener { android.widget.PopupMenu(this, more).apply {
            menu.add("Save custom brush").setOnMenuItemClickListener { promptSaveCustomBrush(false); true }
            menu.add("My Brushes / favorites").setOnMenuItemClickListener { showCustomBrushes(); true }
            menu.add("Export preset").setOnMenuItemClickListener { exportBrushPreset(); true }
            menu.add("Export pack").setOnMenuItemClickListener { exportBrushPack(); true }
            menu.add("Import preset / pack").setOnMenuItemClickListener { importBrushPreset(); true }
            show()
        } }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { renderRows() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        updateTabs(); renderRows()
        dialog = android.app.Dialog(this)
        AppUiNativeTheme.apply(panel)
        // The global theme pass tints every SeekBar and clickable background; the brush panel has its own
        // ibisPaint-style colors, so strip those tints again (re-run after rows are rebuilt too).
        fun stripThemeTints(v: View) {
            if (v is SeekBar) { v.thumbTintList = null; v.progressTintList = null; v.progressBackgroundTintList = null; v.secondaryProgressTintList = null }
            else if (v.isClickable && v !is android.widget.Button) v.backgroundTintList = null
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) stripThemeTints(v.getChildAt(i))
        }
        stripThemeTints(panel)
        dialog.setContentView(panel)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.let { w ->
            w.setBackgroundDrawableResource(android.R.color.transparent)
            // ibis Paint X: panel floats just above the bottom toolbar, ~72% of the screen, no dimming.
            w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.setLayout(resources.displayMetrics.widthPixels - dp(16), (resources.displayMetrics.heightPixels * .72f).toInt())
            w.setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            w.attributes = w.attributes.also { it.y = dp(54) }
        }
        dialog.show()
    }

    private fun renameActiveLayer(done: () -> Unit) {
        val layer = canvas.layers.getOrNull(canvas.activeLayerIndex) ?: return
        val input = EditText(this).apply { setText(layer.name) }
        buildIbisAlertDialog().setTitle("Rename layer").setView(input)
            .setNegativeButton("Cancel", null).setPositiveButton("Save") { _, _ ->
                canvas.renameLayer(canvas.activeLayerIndex, input.text.toString().ifBlank { "Layer" }); done()
            }.show()
    }

    private fun confirmDeleteLayer(done: () -> Unit) {
        buildIbisAlertDialog().setTitle("Delete layer?").setMessage("This removes the selected layer.")
            .setNegativeButton("Cancel", null).setPositiveButton("Delete") { _, _ ->
                if (!canvas.deleteLayer(canvas.activeLayerIndex)) android.widget.Toast.makeText(this, "The background layer cannot be deleted", android.widget.Toast.LENGTH_SHORT).show()
                done()
            }.show()
    }

    private var textPlacementControls: View? = null

    /** Compact ibisPaint-style placement controls shown while newly-added text is being positioned. */
    private fun showTextPlacementControls(layer: ImageLayer) {
        textPlacementControls?.let { canvasFrame.removeView(it) }
        val tc = AppUiThemePalette.activeTheme.colors
        fun opaque(c: androidx.compose.ui.graphics.Color) = Color.rgb((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
        val panelInt = opaque(tc.panel)
        val inkInt = tc.textPrimary.toArgb()
        val accentInt = tc.accent.toArgb()
        val lineInt = tc.hairline.toArgb()
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(5), dp(6), dp(5))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(panelInt)
                setStroke(dp(1), lineInt)
            }
            elevation = dp(10).toFloat()
        }
        fun action(glyph: String, description: String, primary: Boolean = false, onClick: () -> Unit) {
            val button = TextView(this).apply {
                text = "$glyph  $description"
                contentDescription = description
                textSize = 13f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(if (primary) Color.rgb(16, 20, 26) else inkInt)
                isClickable = true
                isFocusable = true
                setPadding(dp(12), 0, dp(12), 0)
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(if (primary) accentInt else Color.argb(26, 255, 255, 255))
                    if (!primary) setStroke(dp(1), lineInt)
                }
                setOnClickListener { onClick() }
            }
            bar.addView(button, LinearLayout.LayoutParams(-2, dp(36)).apply {
                leftMargin = dp(3); rightMargin = dp(3)
            })
        }
        action("✕", "Cancel") {
            canvas.cancelGestureTransform()
            val index = canvas.layers.indexOf(layer)
            if (index >= 0) canvas.deleteLayer(index)
            canvasFrame.removeView(bar); textPlacementControls = null
            refreshComposeLayers()
        }
        action("⟳", "Rotate") {
            canvas.adjustActiveLayerTransform(rotationDegrees = 15f)
        }
        action("⤢", "Resize") {
            canvas.adjustActiveLayerTransform(scaleFactor = 1.10f)
        }
        action("✓", "Done", primary = true) {
            canvas.confirmGestureTransform()
            canvasFrame.removeView(bar); textPlacementControls = null
            refreshComposeLayers()
        }
        val params = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(14)
        }
        canvasFrame.addView(bar, params)
        bar.bringToFront()
        textPlacementControls = bar
    }

    private var ibisTransformPanel: IbisTransformPanel? = null
    /** Slot below the canvas where the Transform panel lives while Transform mode is on (hosted by the Compose shell). */
    private val transformDockFrame: FrameLayout by lazy { FrameLayout(this) }
    private var ibisFilterPanel: IbisFilterPanel? = null
    private val transformBackCallback = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { ibisTransformPanel?.cancel(); ibisFilterPanel?.cancel() }
    }

    /** ibis-style Filter mode: thumbnail strip + category tabs below the canvas, floating sliders over it. */
    private fun showIbisFilterPanel() {
        if (ibisFilterPanel?.isOpen == true) return
        if (!canvas.canFilterActiveLayer()) { info("Select an unlocked raster layer first"); return }
        val panel = IbisFilterPanel(this, canvas, getSharedPreferences("ava_ui_v1", MODE_PRIVATE), onClosed = {
            ibisFilterPanel = null
            transformBackCallback.isEnabled = false
            composeEditorState.update { it.copy(isFilterMode = false) }
            refreshComposeLayers()
        })
        ibisFilterPanel = panel
        transformBackCallback.isEnabled = true
        composeEditorState.update { it.copy(isFilterMode = true, openPopover = null) }
        panel.show(transformDockFrame, canvasFrame)
    }

    // Canvas size/position bookkeeping so entering/leaving Transform or Material mode never changes how the artwork looks.
    private var canvasModeActive = false
    private var canvasLastW = 0
    private var canvasLastH = 0
    private val canvasLastLoc = IntArray(2)
    private val canvasNewLoc = IntArray(2)

    /**
     * Entering a mode (toolbars hidden, panel docked) re-fits the artwork to the smaller area. Leaving it keeps the
     * artwork at exactly the same on-screen size and position as it had inside the mode, even though the canvas grows back.
     */
    private fun installCanvasModeViewKeeper() {
        canvas.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val w = v.width; val h = v.height
            val st = composeEditorState.state
            val mode = st.isTransformMode || st.isFilterMode || st.materialName != null
            val modeChanged = mode != canvasModeActive
            canvasModeActive = mode
            if ((w != canvasLastW || h != canvasLastH) && canvasLastW > 0 && canvasLastH > 0 && w > 0 && h > 0) {
                v.getLocationOnScreen(canvasNewLoc)
                // Entering a mode: fit the artwork to the smaller area. Any other size change (leaving a mode, collapsing the
                // placement dock, fullscreen...) must not change how big/where the artwork appears, whatever the zoom is.
                if (modeChanged && mode) canvas.resetViewport()
                else canvas.keepViewAcrossResize(canvasLastW, canvasLastH, (canvasNewLoc[0] - canvasLastLoc[0]).toFloat(), (canvasNewLoc[1] - canvasLastLoc[1]).toFloat())
            }
            v.getLocationOnScreen(canvasLastLoc); canvasLastW = w; canvasLastH = h
        }
    }

    /**
     * ibis-style Transform mode (Translate Scale / Perspective Form / Mesh Form) for the drawing inside the active layer.
     * Like ibis, the editor toolbars disappear and only the canvas plus the settings panel remain.
     */
    private fun showIbisTransformPanel() {
        ibisTransformPanel?.dismissSilently()
        if (canvas.layers.getOrNull(canvas.activeLayerIndex)?.locked == true) { info("This layer is locked"); return }
        val panel = IbisTransformPanel(this, canvas, onClosed = {
            ibisTransformPanel = null
            transformBackCallback.isEnabled = false
            composeEditorState.update { it.copy(isTransformMode = false, transformCanUndo = false, transformCanRedo = false, transformAngleHud = null) }
            refreshComposeLayers()
        }, onHistoryState = { u, r -> composeEditorState.update { it.copy(transformCanUndo = u, transformCanRedo = r) } },
           onAngleHud = { a -> composeEditorState.update { it.copy(transformAngleHud = a) } })
        ibisTransformPanel = panel
        transformBackCallback.isEnabled = true
        composeEditorState.update { it.copy(isTransformMode = true, openPopover = null) }
        panel.show(transformDockFrame)
    }

    private fun showTransformControls(done: () -> Unit) {
        if (canvas.isPerspectiveTransformActive()) {
            buildIbisAlertDialog().setTitle("Perspective Form")
                .setMessage("Drag the four corner handles to distort the active layer in perspective.")
                .setPositiveButton("✓ Apply") { _, _ -> canvas.confirmPerspectiveTransform(); done() }
                .setNegativeButton("Cancel") { _, _ -> canvas.cancelPerspectiveTransform(); done() }
                .show()
            return
        }
        if (canvas.isGestureTransformActive()) {
            val options = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
            options.addView(TextView(this).apply {
                text = "Drag inside the frame to move. Use corner and edge handles to resize, the top handle to rotate, and the center pivot to change the rotation point."
                textSize = 14f; setTextColor(Color.DKGRAY)
            })
            options.addView(CheckBox(this).apply {
                text = "Keep aspect ratio when resizing corners"
                isChecked = canvas.keepTransformAspect
                setOnCheckedChangeListener { _, checked -> canvas.keepTransformAspect = checked }
            })
            buildIbisAlertDialog().setTitle("Finish transform").setView(options)
                .setPositiveButton("✓ Apply") { _, _ -> canvas.confirmGestureTransform(); done() }
                .setNegativeButton("Cancel") { _, _ -> canvas.cancelGestureTransform(); done() }
                .setNeutralButton("Precision controls") { _, _ -> showPrecisionTransformControls(done) }
                .show()
            return
        }
        buildIbisAlertDialog().setTitle("Transform layer")
            .setMessage("Move, resize and rotate with canvas gestures, or use precision controls for exact adjustments.")
            .setPositiveButton("Start gesture") { _, _ -> canvas.beginGestureTransform(); done() }
            .setNegativeButton("Advanced controls") { _, _ -> showAdvancedTransformPanel(done) }
            .setNeutralButton("More options") { _, _ ->
                val labels = arrayOf("Flip horizontal", "Flip vertical", "Reset transform", "Show Frame around Object: ${if (canvas.showTransformFrame) "On" else "Off"}", "Perspective Form", "Repeat Transform")
                buildIbisAlertDialog().setTitle("Transform options").setItems(labels) { _, which ->
                    when (which) {
                        0 -> { canvas.transformActiveLayer("flipH"); done() }
                        1 -> { canvas.transformActiveLayer("flipV"); done() }
                        2 -> { canvas.transformActiveLayer("reset"); done() }
                        3 -> { canvas.showTransformFrame = !canvas.showTransformFrame; done() }
                        4 -> { if (canvas.beginPerspectiveTransform()) showTransformControls(done) else info("Select an unlocked raster or image layer first") }
                        5 -> showRepeatTransformControls(done)
                    }
                }.show()
            }.show()
    }

    private fun showAdvancedTransformPanel(done: () -> Unit) {
        val bounds = canvas.beginAdvancedTransform()
        if (bounds == null) { info("Select an unlocked raster or image layer first"); return }
        AdvancedTransformPanel.show(this, bounds,
            onPreview = { controls -> canvas.previewAdvancedTransform(controls.buildDeltaMatrix()) },
            onApply = { canvas.confirmAdvancedTransform(); done() },
            onCancel = { canvas.cancelAdvancedTransform(); done() })
    }

    private fun showRepeatTransformControls(done: () -> Unit) {
        val layer = canvas.layers.getOrNull(canvas.activeLayerIndex)
        if (layer == null || layer.locked) { info("Select an unlocked layer first"); return }
        val settings = layer.repeatTransform
        val density = resources.displayMetrics.density
        fun px(v: Int) = (v * density).toInt()
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(16), px(8), px(16), px(4)) }
        panel.addView(TextView(this).apply { text = "Repeat mode"; setTextColor(Color.WHITE) })
        val mode = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, arrayOf("Off", "Inner", "Horizon", "Full"))
            setSelection(arrayOf("Off", "Inner", "Horizon", "Full").indexOf(settings.mode).coerceAtLeast(0))
        }
        panel.addView(mode)
        val x = CheckBox(this).apply { text = "Repeat X"; setTextColor(Color.WHITE); isChecked = settings.repeatX }
        val y = CheckBox(this).apply { text = "Repeat Y"; setTextColor(Color.WHITE); isChecked = settings.repeatY }
        panel.addView(x); panel.addView(y)
        fun phaseSlider(label: String, initial: Int, update: (Int) -> Unit) {
            val title = TextView(this).apply { text = "$label: $initial%"; setTextColor(Color.WHITE) }; panel.addView(title)
            val bar = SeekBar(this).apply { Studio.styleSeekBar(this); max = 200; progress = initial.coerceIn(-100, 100) + 100 }
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) { title.text = "$label: ${progress - 100}%"; update(progress - 100); canvas.invalidate() }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            }); panel.addView(bar)
        }
        phaseSlider("Phase X", settings.phaseX) { settings.phaseX = it }
        phaseSlider("Phase Y", settings.phaseY) { settings.phaseY = it }
        fun applyMode() {
            settings.mode = mode.selectedItem.toString()
            when (settings.mode) {
                "Off" -> { settings.repeatX = false; settings.repeatY = false; x.isChecked = false; y.isChecked = false }
                "Horizon" -> { settings.repeatX = true; settings.repeatY = false; x.isChecked = true; y.isChecked = false }
                "Inner", "Full" -> { settings.repeatX = true; settings.repeatY = true; x.isChecked = true; y.isChecked = true }
            }
            canvas.invalidate()
        }
        mode.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { applyMode() }
        }
        x.setOnCheckedChangeListener { _, checked -> settings.repeatX = checked; canvas.invalidate() }
        y.setOnCheckedChangeListener { _, checked -> settings.repeatY = checked; canvas.invalidate() }
        buildIbisAlertDialog().setTitle("Repeat Transform")
            .setMessage("Live preview for the active layer. Phase shifts the repeated pattern.")
            .setView(panel).setPositiveButton("Done") { _, _ -> applyMode(); done() }
            .setNegativeButton("Close", null).show()
    }

    private fun showPrecisionTransformControls(done: () -> Unit) {
        val density = resources.displayMetrics.density
        fun px(v: Int) = (v * density).toInt()
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(18), px(8), px(18), px(4)) }
        fun addSlider(label: String, max: Int, initial: Int, onDelta: (Int) -> Unit) {
            val title = TextView(this).apply { text = "$label: $initial"; setTextColor(Color.WHITE) }
            val bar = SeekBar(this).apply { Studio.styleSeekBar(this); this.max = max; progress = initial.coerceIn(0, max) }
            var previous = bar.progress
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    title.text = "$label: ${if (label == "Zoom") "${progress}%" else if (label == "Angle") "${progress - 180}°" else "${progress - max / 2}px"}"
                    if (fromUser) { onDelta(progress - previous); previous = progress }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
            panel.addView(title); panel.addView(bar)
        }
        addSlider("Move X", 2000, 1000) { delta -> canvas.adjustActiveLayerTransform(moveX = delta.toFloat()) }
        addSlider("Move Y", 2000, 1000) { delta -> canvas.adjustActiveLayerTransform(moveY = delta.toFloat()) }
        addSlider("Zoom", 400, 100) { delta ->
            val factor = (100f + delta).coerceAtLeast(1f) / 100f
            canvas.adjustActiveLayerTransform(scaleFactor = factor)
        }
        addSlider("Angle", 360, 180) { delta -> canvas.adjustActiveLayerTransform(rotationDegrees = delta.toFloat()) }
        val interpolation = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                arrayOf("Nearest Neighbor", "Average Pixel", "Bilinear", "Bicubic", "Lanczos 2", "Lanczos 3"))
            setSelection(if (TransformRenderOptions.filterBitmap) 2 else 0)
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    // Android Canvas exposes nearest-neighbor or filtered bitmap sampling; the other labels are compatibility choices pending a custom resampler.
                    canvas.setTransformInterpolation(position != 0)
                }
            }
        }
        panel.addView(TextView(this).apply { text = "Interpolation"; setTextColor(Color.WHITE) })
        panel.addView(interpolation)
        val frameToggle = CheckBox(this).apply { text = "Show Frame around Object"; setTextColor(Color.WHITE); isChecked = canvas.showTransformFrame
            setOnCheckedChangeListener { _, checked -> canvas.showTransformFrame = checked } }
        panel.addView(frameToggle)
        val scroll = ScrollView(this).apply { addView(panel) }
        buildIbisAlertDialog().setTitle("Precision Transform")
            .setView(scroll)
            .setPositiveButton("Apply") { _, _ -> done() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun editAdjustmentLayer(node: AdjustmentLayerNode, done: () -> Unit) {
        val draft = node.copy(masterCurve=node.masterCurve.copyOf(), redCurve=node.redCurve.copyOf(), greenCurve=node.greenCurve.copyOf(), blueCurve=node.blueCurve.copyOf())
        val panel = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(18),dp(8),dp(18),dp(4)) }
        fun addSlider(title: String, maxValue: Int, initial: Int, onChange: (Int)->Unit) {
            panel.addView(TextView(this).apply { text=title; textSize=13f; setTextColor(Color.DKGRAY) })
            panel.addView(SeekBar(this).apply { Studio.styleSeekBar(this); max=maxValue; progress=initial; setOnSeekBarChangeListener(object: SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seek: SeekBar?, value: Int, fromUser: Boolean) { onChange(value) }
                override fun onStartTrackingTouch(seek: SeekBar?) {}
                override fun onStopTrackingTouch(seek: SeekBar?) {}
            }) })
        }
        if (draft.kind == AdjustmentKind.HUE_SATURATION) {
            addSlider("Hue", 360, (draft.hue+180).toInt()) { draft.hue=it-180f }
            addSlider("Saturation", 200, (draft.saturation+100).toInt()) { draft.saturation=it-100f }
        } else {
            panel.addView(TextView(this).apply { text="Channel"; textSize=13f; setTextColor(Color.DKGRAY) })
            val channel = android.widget.Spinner(this)
            channel.adapter = android.widget.ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("Master RGB","Red","Green","Blue"))
            panel.addView(channel)
            val values = intArrayOf(25,50,75)
            fun curveFor(): FloatArray = when(channel.selectedItemPosition){1->draft.redCurve;2->draft.greenCurve;3->draft.blueCurve;else->draft.masterCurve}
            fun rebuild() {
                val curve=FloatArray(256)
                val xs=floatArrayOf(0f,.25f,.5f,.75f,1f)
                val ys=floatArrayOf(0f,values[0]/100f,values[1]/100f,values[2]/100f,1f)
                for(i in 0..255){ val x=i/255f; var seg=0; while(seg<3 && x>xs[seg+1]) seg++; val t=((x-xs[seg])/(xs[seg+1]-xs[seg])).coerceIn(0f,1f); curve[i]=ys[seg]+(ys[seg+1]-ys[seg])*t }
                when(channel.selectedItemPosition){1->draft.redCurve=curve;2->draft.greenCurve=curve;3->draft.blueCurve=curve;else->draft.masterCurve=curve}
            }
            channel.onItemSelectedListener=object: android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val curve=curveFor(); values[0]=(curve[64]*100).toInt();values[1]=(curve[128]*100).toInt();values[2]=(curve[191]*100).toInt()
                }
            }
            addSlider("Shadows",100,values[0]){values[0]=it;rebuild()}
            addSlider("Midtones",100,values[1]){values[1]=it;rebuild()}
            addSlider("Highlights",100,values[2]){values[2]=it;rebuild()}
        }
        buildIbisAlertDialog().setTitle(if(draft.kind==AdjustmentKind.CURVES) "Curves" else "Hue / Saturation").setView(panel)
            .setPositiveButton("Apply"){_,_->canvas.updateAdjustmentLayer(node,draft);done()}.setNegativeButton("Cancel",null).show()
    }

    private fun chooseLayerBlendMode(done: () -> Unit) {
        val dialog = Dialog(this)
        val density = resources.displayMetrics.density
        fun px(value: Int) = (value * density).toInt()
        val modes = LayerBlendMode.availableModes()
        val categories = linkedMapOf(
            "All" to modes,
            "Basic" to modes.filter { it == LayerBlendMode.NORMAL },
            "Darken" to modes.filter { it == LayerBlendMode.MULTIPLY || it == LayerBlendMode.DARKEN },
            "Lighten" to modes.filter { it == LayerBlendMode.SCREEN || it == LayerBlendMode.ADD || it == LayerBlendMode.LIGHTEN || it == LayerBlendMode.COLOR_DODGE || it == LayerBlendMode.COLOR_BURN },
            "Contrast" to modes.filter { it == LayerBlendMode.OVERLAY || it == LayerBlendMode.SOFT_LIGHT || it == LayerBlendMode.HARD_LIGHT || it == LayerBlendMode.DIFFERENCE },
            "Color" to modes.filter { it == LayerBlendMode.HUE || it == LayerBlendMode.COLOR || it == LayerBlendMode.LUMINOSITY }
        )
        var activeCategory = "All"
        var selectedMode = canvas.layers.getOrNull(canvas.activeLayerIndex)?.blendMode ?: LayerBlendMode.NORMAL

        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(16), px(14), px(16), px(12))
            setBackgroundColor(Color.rgb(30, 30, 32))
        }
        val title = TextView(this).apply {
            text = "Blend Mode"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, px(4))
        }
        shell.addView(title)
        shell.addView(TextView(this).apply {
            text = "Preview changes on the selected layer as you choose a mode."
            textSize = 12f
            setTextColor(Color.LTGRAY)
            setPadding(0, 0, 0, px(12))
        })
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        shell.addView(tabs)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(list) }
        shell.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        fun renderModes() {
            tabs.removeAllViews()
            categories.keys.forEach { category ->
                val tab = TextView(this).apply {
                    text = category
                    textSize = 12f
                    gravity = Gravity.CENTER
                    setTextColor(if (category == activeCategory) Color.WHITE else Color.LTGRAY)
                    setPadding(px(10), px(9), px(10), px(9))
                    background = GradientDrawable().apply {
                        cornerRadius = px(18).toFloat()
                        setColor(if (category == activeCategory) Color.rgb(55, 112, 190) else Color.rgb(55, 55, 58))
                    }
                    setOnClickListener { activeCategory = category; renderModes() }
                }
                tabs.addView(tab, LinearLayout.LayoutParams(-2, px(38)).apply { setMargins(0, 0, px(5), px(8)) })
            }
            list.removeAllViews()
            categories[activeCategory].orEmpty().forEach { mode ->
                val label = mode.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(px(12), px(4), px(12), px(4))
                    background = GradientDrawable().apply {
                        cornerRadius = px(8).toFloat()
                        setColor(if (mode == selectedMode) Color.rgb(48, 83, 119) else Color.rgb(43, 43, 46))
                        if (mode == selectedMode) setStroke(px(1), Color.rgb(105, 175, 255))
                    }
                    setOnClickListener {
                        selectedMode = mode
                        canvas.setLayerBlendMode(canvas.activeLayerIndex, mode)
                        renderModes()
                    }
                }
                row.addView(TextView(this).apply {
                    text = label
                    textSize = 15f
                    setTextColor(Color.WHITE)
                }, LinearLayout.LayoutParams(0, px(44), 1f))
                row.addView(TextView(this).apply {
                    text = if (mode == selectedMode) "✓" else ""
                    textSize = 18f
                    setTextColor(Color.rgb(130, 195, 255))
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(px(30), px(44)))
                list.addView(row, LinearLayout.LayoutParams(-1, px(48)).apply { setMargins(0, 0, 0, px(5)) })
            }
        }
        renderModes()
        val footer = LinearLayout(this).apply { gravity = Gravity.END; setPadding(0, px(10), 0, 0) }
        val doneButton = TextView(this).apply {
            text = "Done"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(px(22), px(10), px(22), px(10))
            background = GradientDrawable().apply { cornerRadius = px(8).toFloat(); setColor(Color.rgb(55, 112, 190)) }
            setOnClickListener { dialog.dismiss(); done() }
        }
        footer.addView(doneButton)
        shell.addView(footer)
        AppUiNativeTheme.apply(shell)
        dialog.setContentView(shell)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.88f).toInt(), px(520))
    }
    private fun chooseLayerFx(done: () -> Unit) {
        val effects = LayerFx.values()
        buildIbisAlertDialog().setTitle("Layer FX").setItems(effects.map { it.name.replace('_', ' ') }.toTypedArray()) { _, which -> canvas.setLayerFx(canvas.activeLayerIndex, effects[which]); done() }.show()
    }

    private fun importPhotoPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, 603)
    }


    private fun saveProjectPicker() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/x-ava-project"
            putExtra(Intent.EXTRA_TITLE, "Ava-project.ava")
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, 601)
    }
    private fun openProjectPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/x-ava-project", "application/zip"))
        }
        startActivityForResult(intent, 602)
    }
    @Deprecated("Uses the Android document picker for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 614 && resultCode != RESULT_OK) return
        if (requestCode == 615 && resultCode != RESULT_OK) { pendingColorLibraryExport = null; return }
        if (requestCode == 616 && resultCode != RESULT_OK) return
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            if (requestCode == 613) {
                val payload = pendingBrushPresetExport ?: throw IllegalStateException("Brush preset export is missing")
                contentResolver.openOutputStream(uri, "w")?.bufferedWriter()?.use { it.write(payload) }
                    ?: throw IllegalStateException("Could not write the brush preset")
                pendingBrushPresetExport = null
                Toast.makeText(this, "Brush preset exported", Toast.LENGTH_LONG).show()
                return
            }
            if (requestCode == 614) {
                applyImportedBrushPreset(uri)
                return
            }
            if (requestCode == 615) {
                val payload = pendingColorLibraryExport ?: throw IllegalStateException("Color library export is missing")
                contentResolver.openOutputStream(uri, "w")?.bufferedWriter()?.use { it.write(payload) }
                    ?: throw IllegalStateException("Could not write the color library")
                pendingColorLibraryExport = null
                Toast.makeText(this, "Color library exported", Toast.LENGTH_LONG).show()
                return
            }
            if (requestCode == 616) {
                val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: throw IllegalArgumentException("Could not read the selected color library")
                val library = ColorLibraryEngine.decode(raw)
                val prefs = getSharedPreferences("ava_advanced_color_studio_v1", MODE_PRIVATE)
                val existing = JSONArray(prefs.getString("palettes", "[]") ?: "[]")
                val merged = mutableListOf<AdvancedColorStudio.Palette>()
                for (i in 0 until existing.length()) runCatching {
                    val item = existing.getJSONObject(i); val colors = item.getJSONArray("colors")
                    merged.add(AdvancedColorStudio.Palette(item.optString("name", "Palette"), (0 until colors.length()).map { colors.getInt(it) }))
                }
                val names = merged.map { it.name }.toMutableSet()
                library.palettes.forEach { palette ->
                    var name = palette.name; var suffix = 2
                    while (name in names) { name = "${palette.name} ($suffix)"; suffix++ }
                    names.add(name); merged.add(AdvancedColorStudio.Palette(name, palette.colors))
                }
                require(merged.size <= ColorLibraryEngine.MAX_PALETTES) { "Palette limit reached (300)" }
                val swatches = JSONArray(prefs.getString("swatches", "[]") ?: "[]")
                val combinedSwatches = (0 until swatches.length()).mapNotNull { runCatching { swatches.getInt(it) }.getOrNull() } + library.swatches
                val finalSwatches = combinedSwatches.distinct().takeLast(ColorLibraryEngine.MAX_SWATCHES)
                prefs.edit()
                    .putString("palettes", JSONArray().also { a -> merged.forEach { a.put(JSONObject().put("name", it.name).put("colors", JSONArray(it.colors))) } }.toString())
                    .putString("swatches", JSONArray(finalSwatches).toString())
                    .apply()
                canvas.projectColorLibraryJson = ColorLibraryEngine.encode(merged, finalSwatches)
                Toast.makeText(this, "Imported ${library.palettes.size} palettes and ${library.swatches.size} swatches. Reopen Color Studio to view them.", Toast.LENGTH_LONG).show()
                return
            }
            if (requestCode == 601 || requestCode == 602 || requestCode == 603) {
                val grantFlags = data?.flags ?: 0
                val takeFlags = grantFlags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                if (takeFlags != 0) runCatching { contentResolver.takePersistableUriPermission(uri, takeFlags) }
            }
            if (requestCode == 606) {
                val imported = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: throw IllegalArgumentException("Could not read this image")
                cancelComposeMaterialPreview()
                canvas.beginMaterialPreview(imported, "Imported Material", fitInside = true)
                composeMaterialPreviewStarted = true
                composeMaterialPreviewBitmap = imported
                composeMaterialPreset = null
                val state = composeEditorState.state
                canvas.setMaterialPreviewTransform(state.materialScale, state.transformRotationDegrees, state.materialOpacity)
                composeEditorState.update { it.copy(materialName = "Imported Image", openPopover = EditorPopover.MATERIAL) }
                return
            }
            if (requestCode == 605) {
                val imported = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: throw IllegalArgumentException("Could not read this image")
                canvas.addImageLayerFitToCanvas(imported, "Imported Material")
                Toast.makeText(this, "Imported image added as a new layer", Toast.LENGTH_SHORT).show()
                return
            }
            if (requestCode == 604) {
                val bitmap=contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: throw IllegalArgumentException("Could not open reference image")
                if(viewSettings.isReferenceWindowOpen) referenceWindow?.setReference(bitmap) else bitmap.recycle()
                return
            }
            if (requestCode == 603) {
                val photo = contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input)
                } ?: throw IllegalArgumentException("Could not read this image")
                if (photo.width <= 0 || photo.height <= 0) {
                    photo.recycle()
                    throw IllegalArgumentException("This image has invalid dimensions")
                }
                canvas.addImageLayerFitToCanvas(photo, "Photo ${photo.width}×${photo.height}")
                android.widget.Toast.makeText(this, "Photo imported at original resolution (${photo.width}×${photo.height})", android.widget.Toast.LENGTH_LONG).show()
                return
            }
            val temp = File(cacheDir, "ava-transfer-${System.currentTimeMillis()}.ava")
            if (requestCode == 601) {
                syncProjectColorLibraryFromPreferences()
                val ok = canvas.saveEditableProject(temp)
                if (!ok || !temp.exists() || temp.length() <= 0L) throw IllegalStateException("Could not package project layers")
                val output = contentResolver.openOutputStream(uri, "w") ?: throw IllegalStateException("Could not open the selected save location")
                output.use { out -> temp.inputStream().use { input -> input.copyTo(out) } }
                temp.delete()
                autosaveManager.markProjectSaved()
                hasUnsavedChanges = false
                if (::composeEditorState.isInitialized) composeEditorState.update { it.copy(hasUnsavedChanges = false) }
                android.widget.Toast.makeText(this, "Editable Ava project saved", android.widget.Toast.LENGTH_LONG).show()
            } else if (requestCode == 602) {
                val input = contentResolver.openInputStream(uri) ?: throw IllegalArgumentException("Could not open the selected project")
                input.use { source -> temp.outputStream().use { target -> source.copyTo(target) } }
                if (temp.length() <= 0L || !canvas.loadEditableProject(temp)) throw IllegalArgumentException("This is not a valid Ava project")
                temp.delete()
                autosaveManager.markProjectSaved()
                hasUnsavedChanges = false
                refreshComposeLayers()
                if (::composeEditorState.isInitialized) composeEditorState.update { it.copy(hasUnsavedChanges = false, canUndo = canvas.canUndo, canRedo = canvas.canRedo) }
                android.widget.Toast.makeText(this, "Editable project opened", android.widget.Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            cacheDir.listFiles()?.filter { it.name.startsWith("ava-transfer-") && it.name.endsWith(".ava") }?.forEach { it.delete() }
            android.widget.Toast.makeText(this, "Project operation failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }


    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun settingLabel(value: String) = TextView(this).apply {
        text = value
        textSize = 13f
        setTextColor(Color.LTGRAY)
        setPadding(14, 4, 14, 0)
    }

    private fun simpleListener(onChange: (Int) -> Unit) =
        object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                onChange(progress)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        }
}
