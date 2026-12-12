package com.memelab.editor

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModel
import com.memelab.editor.ui.theme.*

private val Chrome get() = AppUiThemePalette.popupSurface
private val ButtonBg get() = AppUiThemePalette.buttonSurface
private val ButtonActive get() = AppUiThemePalette.buttonActive
private val WhiteBorder get() = AppUiThemePalette.popupBorder
// The Classic values below intentionally reproduce the previous ibis-inspired chrome.
private val IbisPanel get() = AppUiThemePalette.editorSurface
private val IbisBar get() = AppUiThemePalette.toolbarSurface
private val IbisCircle get() = AppUiThemePalette.recessedSurface
private val IbisSystemBar get() = AppUiThemePalette.systemSurface
private val IbisSizeFill get() = AppUiThemePalette.activeAccent

@Stable
data class LayerItem(
    val id: String,
    val name: String,
    val visible: Boolean = true,
    val opacity: Float = 1f,
    val blendMode: String = "Normal",
    val alphaLocked: Boolean = false,
    val thumbnailUrl: String? = null,
    val clipped: Boolean = false,
    /** Layer is locked against editing (ibis "Lock Layer"). */
    val locked: Boolean = false,
    /** Rasterize has something to bake (photo / text / transformed layer). Greyed out otherwise, like ibis. */
    val rasterizable: Boolean = false
)

enum class EditorPopover { VIEW, SELECTION, STABILIZER, SHAPE, RULER, MATERIAL, TOOL_SELECT, TOOL_PROPERTIES, COLOR, LAYERS, BACK_MENU }

data class EditorUiState(
    val activeTool: String = "brush",
    val activeColor: Color = Color.Black,
    val previousColor: Color = Color.Black,
    val paletteColors: List<Color> = listOf(Color.Black, Color.White, Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta),
    val recentColors: List<Color> = listOf(Color.Black),
    val isEyedropperActive: Boolean = false,
    val isFullscreen: Boolean = false,
    /** ibis-style Transform mode: top/bottom toolbars are hidden and the canvas is fitted above a docked settings panel. */
    val isTransformMode: Boolean = false,
    /** ibis-style Filter mode: thumbnail strip + tabs docked below the canvas, sliders floating over it. */
    val isFilterMode: Boolean = false,
    val transformCanUndo: Boolean = false,
    val transformCanRedo: Boolean = false,
    /** Live angle shown in the floating badge while the Transform panel's Angle slider is used. */
    val transformAngleHud: Float? = null,
    val layers: List<LayerItem> = listOf(LayerItem("layer-1", "Layer 1")),
    val activeLayerId: String = "layer-1",
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val undoDescription: String? = null,
    val redoDescription: String? = null,
    /** Changes whenever canvas pixels/history change so cached layer previews are regenerated. */
    val thumbnailRevision: Long = 0L,
    val openPopover: EditorPopover? = null,
    val gridEnabled: Boolean = false,
    val stabilizer: Float = 0f,
    val selectionMode: String = "None",
    val shapeMode: String = "None",
    val rulerMode: String = "Off",
    val hasUnsavedChanges: Boolean = false,
    val showExitConfirmation: Boolean = false,
    val showNewCanvas: Boolean = false,
    val showIconStyle: Boolean = false,
    val showAppUiTheme: Boolean = false,
    val appUiTheme: Int = AppUiTheme.CLASSIC_IBIS,
    val materialName: String? = null,
    /** Last material the person picked (and its folder chip); the browser reopens scrolled to it. */
    val lastMaterialId: String? = null,
    val lastMaterialCategory: String = "All",
    val materialScale: Float = 1f,
    val materialRotation: Float = 0f,
    val materialOpacity: Float = 1f,
    val isRotatingTransform: Boolean = false,
    val transformRotationDegrees: Float = 0f,
    val isRotatingViewport: Boolean = false,
    val viewportRotationDegrees: Float = 0f,
    val snapRotationToCardinal: Boolean = true,
    val hasSelection: Boolean = false,
    val selectionLayerActive: Boolean = false,
    /** Viewport/workspace backdrop (ARGB). UI chrome only: never part of layers, project data or exports. */
    val workspaceColor: Int = WorkspacePresets.DEFAULT,
    val showTextDialog: Boolean = false,
    val paperMode: Int = 1,
    /** ibis "Solo Mode": only the active layer is shown. */
    val soloMode: Boolean = false
)

/** Lightweight state holder; canvas engine callbacks are supplied by the host Activity. */
class EditorViewModel(initial: EditorUiState = EditorUiState()) : ViewModel() {
    var state by mutableStateOf(initial); private set
    fun update(block: (EditorUiState) -> EditorUiState) { state = block(state) }
    fun toggle(popover: EditorPopover) { update { it.copy(openPopover = if (it.openPopover == popover) null else popover) } }
    fun closePopover() { update { it.copy(openPopover = null) } }
    fun setTool(tool: String) { update { it.copy(activeTool = tool, openPopover = null) } }
    fun setColor(color: Color) { update { it.copy(previousColor = it.activeColor, activeColor = color, recentColors = (listOf(color) + it.recentColors.filterNot { old -> old == color }).take(12), hasUnsavedChanges = true) } }
    fun savePaletteColor() { update { if (it.activeColor in it.paletteColors) it else it.copy(paletteColors = it.paletteColors + it.activeColor) } }
    fun addLayer() { update { val item = LayerItem("layer-${System.nanoTime()}", "Layer ${it.layers.size + 1}"); val index = it.layers.indexOfFirst { l -> l.id == it.activeLayerId }.coerceAtLeast(0); val next = it.layers.toMutableList().apply { add(index + 1, item) }; it.copy(layers = next, activeLayerId = item.id, hasUnsavedChanges = true) } }
    fun deleteLayer() { update { if (it.layers.size <= 1) it else { val idx = it.layers.indexOfFirst { l -> l.id == it.activeLayerId }.coerceAtLeast(0); val next = it.layers.toMutableList().apply { removeAt(idx) }; it.copy(layers = next, activeLayerId = next[(idx - 1).coerceAtLeast(0)].id, hasUnsavedChanges = true) } } }
    fun duplicateLayer() { update { val src = it.layers.firstOrNull { l -> l.id == it.activeLayerId } ?: return@update it; val copy = src.copy(id = "layer-${System.nanoTime()}", name = "${src.name} Copy"); val idx = it.layers.indexOf(src); val next = it.layers.toMutableList().apply { add(idx + 1, copy) }; it.copy(layers = next, activeLayerId = copy.id, hasUnsavedChanges = true) } }
    fun updateActiveLayer(transform: (LayerItem) -> LayerItem) { update { it.copy(layers = it.layers.map { layer -> if (layer.id == it.activeLayerId) transform(layer) else layer }, hasUnsavedChanges = true) } }
    fun setActiveLayerOpacity(value: Float) = updateActiveLayer { it.copy(opacity = value.coerceIn(0f, 1f)) }
    fun setActiveLayerBlendMode(value: String) = updateActiveLayer { it.copy(blendMode = value) }
    fun toggleActiveLayerAlphaLock() = updateActiveLayer { it.copy(alphaLocked = !it.alphaLocked) }
    fun toggleLayerVisibility(id: String) { update { it.copy(layers = it.layers.map { l -> if (l.id == id) l.copy(visible = !l.visible) else l }) } }
    fun toggleVisibility(id: String) = toggleLayerVisibility(id)
    fun clearActiveLayer() { update { it.copy(hasUnsavedChanges = true) } }
    fun mergeDownLayer() { update { val index = it.layers.indexOfFirst { l -> l.id == it.activeLayerId }; if (index <= 0) it else { val next = it.layers.toMutableList().apply { removeAt(index) }; it.copy(layers = next, activeLayerId = next[index - 1].id, hasUnsavedChanges = true) } } }
    fun moveLayer(id: String, delta: Int) { update { val list = it.layers.toMutableList(); val from = list.indexOfFirst { l -> l.id == id }; val to = (from + delta).coerceIn(0, list.lastIndex); if (from >= 0) { val item = list.removeAt(from); list.add(to, item) }; it.copy(layers = list) } }
    fun selectLayer(id: String) { update { it.copy(activeLayerId = id) } }

    /** Updates the live item/material rotation; angles are normalized to [-180, 180]. */
    fun updateTransformRotation(degrees: Float, isActive: Boolean = true): Float {
        var appliedAngle = normalizeRotation(degrees)
        update { current ->
            var angle = normalizeRotation(degrees)
            if (current.snapRotationToCardinal) {
                val cardinals = floatArrayOf(0f, 90f, -90f, 180f)
                val nearest = cardinals.minByOrNull { kotlin.math.abs(normalizeRotation(angle - it)) }
                if (nearest != null && kotlin.math.abs(normalizeRotation(angle - nearest)) <= 2f) angle = nearest
            }
            appliedAngle = angle
            current.copy(transformRotationDegrees = angle, materialRotation = angle, isRotatingTransform = isActive)
        }
        return appliedAngle
    }
    fun endTransformRotation() { update { it.copy(isRotatingTransform = false) } }
    fun resetTransformRotation() { update { it.copy(transformRotationDegrees = 0f, materialRotation = 0f, isRotatingTransform = false) } }
    fun setSnapRotationToCardinal(enabled: Boolean) { update { it.copy(snapRotationToCardinal = enabled) } }
    private fun normalizeRotation(value: Float): Float {
        var angle = value % 360f
        if (angle > 180f) angle -= 360f
        if (angle < -180f) angle += 360f
        return angle
    }
}

data class EditorShellCallbacks(
    val undo: () -> Unit = {}, val redo: () -> Unit = {}, val setTool: (String) -> Unit = {},
    val setColor: (Color) -> Unit = {}, val eyedropper: () -> Unit = {}, val addLayer: () -> Unit = {},
    val deleteLayer: () -> Unit = {}, val duplicateLayer: () -> Unit = {}, val mergeDown: () -> Unit = {},
    val clearLayer: () -> Unit = {}, val invertLayer: () -> Unit = {}, val selectLayer: (String) -> Unit = {}, val layerVisibility: (String) -> Unit = {},
    val setLayerOpacity: (Float) -> Unit = {}, val setLayerBlendMode: (String) -> Unit = {}, val setLayerScreenTone: (String) -> Unit = {}, val toggleLayerAlphaLock: () -> Unit = {}, val moveLayer: (String, Int) -> Unit = { _, _ -> },
    val exportPng: () -> Unit = {}, val exportTransparentPng: () -> Unit = {}, val exportJpg: () -> Unit = {},
    val saveProject: () -> Unit = {}, val openProject: () -> Unit = {}, val importImage: () -> Unit = {},
    val backToGallery: () -> Unit = {}, val flipHorizontal: () -> Unit = {}, val resetView: () -> Unit = {}, val rotateViewBy: (Float) -> Unit = {}, val resetViewRotation: () -> Unit = {}, val toggleGrid: (Boolean) -> Unit = {},
    val importMaterial: () -> Unit = {}, val confirmMaterial: () -> Unit = {}, val cancelMaterial: () -> Unit = {},
    val setTransformRotation: (Float) -> Unit = {},
    val finishTransformRotation: () -> Unit = {},
    val beginHistoryTransaction: (String) -> Unit = {},
    val endHistoryTransaction: () -> Unit = {},
    val selectMaterialPreset: (String) -> Unit = {},
    val updateMaterialPlacement: (Float, Float, Float) -> Unit = { _, _, _ -> },
    // Brush / tool properties: values are read from and written to the canvas, not stored in Compose.
    val getToolSize: () -> Float? = { null },
    val getToolSizeMax: () -> Float = { 300f },
    val setToolSize: (Float) -> Unit = {},
    val getToolOpacity: () -> Int? = { null },
    val setToolOpacity: (Int) -> Unit = {},
    val getBrushBlur: () -> Int? = { null },
    val setBrushBlur: (Int) -> Unit = {},
    val getBrushBlurShape: () -> String = { "Normal" },
    val setBrushBlurShape: (String) -> Unit = {},
    val getBrushBlurStart: () -> Int = { 100 }, val setBrushBlurStart: (Int) -> Unit = {},
    val getBrushBlurMiddle: () -> Int = { 100 }, val setBrushBlurMiddle: (Int) -> Unit = {},
    val getBrushBlurEnd: () -> Int = { 100 }, val setBrushBlurEnd: (Int) -> Unit = {},
    val getBrushBlurJitter: () -> Int = { 0 }, val setBrushBlurJitter: (Int) -> Unit = {},
    val getBrushStyleName: () -> String = { "" },
    val setBrushStyle: (String) -> Unit = {},
    val openBrushLibrary: () -> Unit = {},
    val bucketAccess: BucketAccess? = null,
    val eraserAccess: EraserAccess? = null,
    val smudgeAccess: SmudgeAccess? = null,
    val blurAccess: BlurAccess? = null,
    val magicWandAccess: MagicWandAccess? = null,
    val selectByColorAccess: SelectByColorAccess? = null,
    val healingCloneAccess: HealingCloneAccess? = null,
    val getBrushPresetSize: (String) -> Float? = { null },
    val getBrushFavorites: () -> Set<String> = { emptySet() },
    val toggleBrushFavorite: (String) -> Unit = {},
    val createBrushSettingsPanel: () -> android.view.View? = { null },
    // Hosts the existing View-based tool panels (Selection, Stabilizer, Shape, Ruler) inside the Compose popover.
    val createToolPanel: (EditorPopover) -> android.view.View? = { null },
    val vectorToolAccess: VectorToolAccess? = null,
    val toggleVectorMultiSelect: () -> Unit = {}, val toggleVectorVertexEdit: () -> Unit = {},
    val selectAllVectors: () -> Unit = {}, val deleteSelectedVectors: () -> Unit = {},
    val openToolSelect: () -> Unit = {},
    val openLayerPanel: () -> Unit = {},
    val openTransformPanel: () -> Unit = {},
    val transformUndo: () -> Unit = {},
    val transformRedo: () -> Unit = {},
    // Layer panel ⋮ menu (ibis style)
    val whiteToTransparent: (Boolean) -> Unit = {},
    val selectLayerOpacity: () -> Unit = {},
    val renameLayer: () -> Unit = {},
    val toggleLayerLock: () -> Unit = {},
    val toggleSoloMode: () -> Unit = {},
    val rasterizeLayer: () -> Unit = {},
    val saveLayerTransparentPng: () -> Unit = {},
    val layerThumbnail: (String) -> android.graphics.Bitmap? = { null },
    val expandSelection: (Int) -> Unit = {},
    val featherSelection: (Int) -> Unit = {},
    val createSelectionBorder: (Int) -> Unit = {},
    val smoothSelection: (Int) -> Unit = {},
    val toggleClipping: () -> Unit = {},
    val flipLayer: (Boolean) -> Unit = {},
    val selectionAction: (Int) -> Unit = {},
    val selectSelectionLayer: () -> Unit = {},
    val setWorkspaceColor: (Int) -> Unit = {},
    val addText: (TextLayerSpec) -> Unit = {},
    val canvasWidthPx: () -> Int = { 1080 },
    val selectionExtra: (Int) -> Unit = {}, // 0 select all, 1 move/float selection, 2 clear pixels inside selection
    val setPaperMode: (Int) -> Unit = {},
    val pickTool: (String) -> Unit = {},
    val createCanvas: (Int, Int, Int) -> Unit = { _, _, _ -> },
    val setIconStyle: (Int) -> Unit = {},
    val setAppUiTheme: (Int) -> Unit = {}
)

@Composable
fun AvaEditorShell(viewModel: EditorViewModel, callbacks: EditorShellCallbacks = EditorShellCallbacks(), transformDock: @Composable () -> Unit = {}, canvasContent: @Composable BoxScope.() -> Unit) {
    ProvideAvaTheme(AppUiThemePalette.activeTheme) { AvaEditorShellContent(viewModel, callbacks, transformDock, canvasContent) }
}

@Composable
private fun AvaEditorShellContent(viewModel: EditorViewModel, callbacks: EditorShellCallbacks, transformDock: @Composable () -> Unit, canvasContent: @Composable BoxScope.() -> Unit) {
    val s = viewModel.state
    var liveSize by remember(s.activeTool, s.openPopover) { mutableStateOf<Float?>(null) }
    // While a material/texture is being placed the editor chrome is hidden too, so the live preview is easy to judge.
    val materialMode = s.materialName != null && !s.isFullscreen
    val chromeHidden = s.isFullscreen || s.isTransformMode || s.isFilterMode || materialMode
    val bottomDockOffset = if (materialMode) 4.dp else if (AppUiThemePalette.activeTheme.matteLayout) AppUiThemePalette.activeTheme.metrics.railHeight + 18.dp else 52.dp
    Box(Modifier.fillMaxSize().background(IbisPanel)) {
        Column(Modifier.fillMaxSize()) {
            // Reserve the status bar area so nothing draws underneath the clock/battery.
            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(IbisSystemBar))
            if (!chromeHidden) TopToolbar(s, viewModel, callbacks)
            // Workspace backdrop: fixed behind the artboard; zoom/pan/rotate only transform the artboard drawn by the canvas view.
            Box(Modifier.weight(1f).fillMaxWidth().background(Color(s.workspaceColor)), content = canvasContent)
            if (s.isTransformMode) {
                // ibis Transform mode: the settings panel takes the toolbars' place BELOW the canvas, so the canvas
                // shrinks to fit above it and can never cover the panel.
                Box(Modifier.fillMaxWidth().fillMaxHeight(0.36f).heightIn(max = 300.dp).background(Color(s.workspaceColor))) { transformDock() }
            }
            if (s.isFilterMode) {
                Box(Modifier.fillMaxWidth().height(132.dp).background(Color.Black)) { transformDock() }
            }
            if (materialMode) {
                // Placement controls sit below the canvas (not over it); the thumbnail strip, when open, overlays this slot.
                Box(Modifier.fillMaxWidth().background(Color(s.workspaceColor)).padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
                    MaterialPlacementDock(s, viewModel, callbacks, Modifier.widthIn(max = 560.dp).fillMaxWidth())
                }
            }
            if (!chromeHidden) QuickSliders(s, callbacks) { liveSize = it }
            if (!chromeHidden) BottomToolbar(s, viewModel, callbacks, liveSize)
            // Reserve the navigation bar area.
            Box(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.navigationBars).background(IbisSystemBar))
        }
        if (s.isTransformMode) {
            // ibis keeps only undo/redo on screen during Transform; here they step through the panel's changes.
            Row(
                Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 8.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChromeButton("undo", enabled = s.transformCanUndo, size = 40.dp, description = "Undo transform step") { callbacks.transformUndo() }
                ChromeButton("redo", enabled = s.transformCanRedo, size = 40.dp, description = "Redo transform step") { callbacks.transformRedo() }
            }
            s.transformAngleHud?.let { a ->
                FloatingHudBadge(String.format(java.util.Locale.US, "%.1f°", a), Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp))
            }
        }
        if (s.isFilterMode) {
            Row(
                Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 8.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChromeButton("undo", enabled = false, size = 40.dp, description = "Undo") { }
                ChromeButton("redo", enabled = false, size = 40.dp, description = "Redo") { }
            }
        }
        if (s.isRotatingTransform || s.isRotatingViewport) {
            Row(
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = if (chromeHidden) 12.dp else 52.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FloatingHudBadge(
                    text = String.format(java.util.Locale.US, "%.1f°", if (s.isRotatingViewport) s.viewportRotationDegrees else s.transformRotationDegrees)
                )
                if (s.isRotatingTransform && !s.isRotatingViewport) {
                    Surface(
                        modifier = Modifier.clickable {
                            callbacks.setTransformRotation(0f)
                            callbacks.finishTransformRotation()
                            viewModel.update { it.copy(transformRotationDegrees = 0f, isRotatingTransform = false) }
                        },
                        color = if (AppUiThemePalette.activeTheme.matteLayout) AppUiThemePalette.activeTheme.colors.panel else Color(0xE02A2A2A),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (AppUiThemePalette.activeTheme.matteLayout) AppUiThemePalette.activeTheme.colors.hairline else Color(0x40FFFFFF)),
                        shadowElevation = 8.dp
                    ) {
                        Text("0°", Modifier.padding(horizontal = 12.dp, vertical = 7.dp), color = AppUiThemePalette.activeTheme.colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (s.isFullscreen) ExitFullscreenButton(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp)) { viewModel.update { it.copy(isFullscreen = false) } }
        s.openPopover?.let { pop ->
            if (pop != EditorPopover.MATERIAL) Box(Modifier.fillMaxSize().clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { viewModel.closePopover() })
            if (pop == EditorPopover.MATERIAL) {
                // Thumbnail strip only. The placement dock is drawn separately (below) and survives closing this strip.
                // Bottom-anchored so the canvas stays visible. It takes the place of the placement dock while it is open.
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                    MaterialThumbnailStrip(s, viewModel, callbacks, Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp).padding(bottom = bottomDockOffset).widthIn(max = 560.dp).fillMaxWidth())
                }
            } else if (pop == EditorPopover.TOOL_SELECT) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    IbisToolPopup(
                        selectedTool = s.activeTool,
                        anchorCenterX = maxWidth * (1.5f / 8f),
                        onPick = { id ->
                            callbacks.pickTool(id)
                            if (id == "vector") viewModel.update { it.copy(activeTool = "vector_pen", openPopover = EditorPopover.TOOL_PROPERTIES) } else viewModel.update { it.copy(activeTool = id, openPopover = if (id == "brush" || id == "eraser" || id == "smudge" || id == "magic_wand" || id == "select_by_color" || id == "bucket" || id == "blur" || id == "eyedropper" || id == "lasso" || id == "healing" || id == "clone") EditorPopover.TOOL_PROPERTIES else null) }
                        },
                        modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 8.dp, bottom = bottomDockOffset)
                    )
                }
            } else if (pop == EditorPopover.TOOL_PROPERTIES && s.activeTool.startsWith("vector_") && callbacks.vectorToolAccess != null) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 10.dp).padding(bottom = bottomDockOffset),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    VectorToolPanel(
                        tool = s.activeTool,
                        access = callbacks.vectorToolAccess,
                        onPickTool = { id -> viewModel.update { it.copy(activeTool = id, openPopover = EditorPopover.TOOL_PROPERTIES) }; callbacks.setTool(id) },
                        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().pointerInput(Unit) {}
                    )
                }
            } else if (pop == EditorPopover.TOOL_PROPERTIES && s.activeTool == "bucket" && callbacks.bucketAccess != null) {
                // Two-step Bucket UI: compact quick card above the toolbar; the gear expands to the full settings panel.
                Box(
                    Modifier.align(Alignment.BottomEnd).fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).padding(bottom = bottomDockOffset),
                    contentAlignment = Alignment.BottomEnd
                ) { BucketPanel(s, viewModel, callbacks) }
            } else if (pop == EditorPopover.TOOL_PROPERTIES && (s.activeTool == "healing" || s.activeTool == "clone") && callbacks.healingCloneAccess != null) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 10.dp).padding(bottom = bottomDockOffset),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    HealingCloneSelectorPanel(viewModel, callbacks, callbacks.healingCloneAccess, Modifier.widthIn(max = 560.dp).fillMaxWidth())
                }
            } else if (pop == EditorPopover.TOOL_PROPERTIES && s.activeTool == "magic_wand" && callbacks.magicWandAccess != null) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 10.dp).padding(bottom = bottomDockOffset),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    MagicWandSelectorPanel(viewModel, callbacks.magicWandAccess, Modifier.widthIn(max = 560.dp).fillMaxWidth())
                }
            } else if (pop == EditorPopover.TOOL_PROPERTIES && s.activeTool == "select_by_color" && callbacks.selectByColorAccess != null) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 10.dp).padding(bottom = bottomDockOffset),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    SelectByColorSelectorPanel(viewModel, callbacks.selectByColorAccess, Modifier.widthIn(max = 560.dp).fillMaxWidth())
                }
            } else if (pop == EditorPopover.TOOL_PROPERTIES && s.activeTool == "eraser" && callbacks.eraserAccess != null) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 10.dp).padding(bottom = bottomDockOffset),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    EraserSelectorPanel(viewModel, callbacks, Modifier.widthIn(max = 560.dp).fillMaxWidth().pointerInput(Unit) {})
                }
            } else if (pop == EditorPopover.TOOL_PROPERTIES && s.activeTool == "smudge" && callbacks.smudgeAccess != null) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 10.dp).padding(bottom = bottomDockOffset),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    SmudgeSelectorPanel(viewModel, callbacks, Modifier.widthIn(max = 560.dp).fillMaxWidth().pointerInput(Unit) {})
                }
            } else if (pop == EditorPopover.TOOL_PROPERTIES && s.activeTool == "blur" && callbacks.blurAccess != null) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 10.dp).padding(bottom = bottomDockOffset),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    BlurSelectorPanel(viewModel, callbacks, Modifier.widthIn(max = 560.dp).fillMaxWidth().pointerInput(Unit) {})
                }
            } else if (pop == EditorPopover.STABILIZER) {
                // ibis Paint X layout: translucent panel hanging under the Stabilizer button with a small caret,
                // no title bar. The panel View draws its own colours (no app-theme tinting).
                BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                    val theme = AppUiThemePalette.activeTheme
                    val matte = theme.matteLayout
                    val gap = if (matte) 5.dp else 8.dp
                    val btn = ((maxWidth - gap * 7) / 8).coerceAtMost(if (matte) 40.dp else 36.dp)
                    val toolbarRight = if (matte) theme.metrics.chromeInset + 6.dp else 4.dp
                    // Stabilizer is the 4th button from the right edge of the toolbar.
                    val caretFromRight = toolbarRight + btn * 3.5f + gap * 3
                    val panelEnd = 6.dp
                    val panelWidth = (maxWidth * 0.77f).coerceIn(260.dp, 400.dp)
                    val top = (if (matte) 9.dp else 6.dp) + btn + 2.dp
                    val panelColor = Color(0xD0505050)
                    Column(Modifier.align(Alignment.TopEnd).padding(top = top, end = panelEnd).width(panelWidth)) {
                        Canvas(Modifier.padding(end = (caretFromRight - panelEnd - 10.dp).coerceAtLeast(8.dp)).size(20.dp, 9.dp).align(Alignment.End)) {
                            val path = androidx.compose.ui.graphics.Path().apply { moveTo(0f, size.height); lineTo(size.width / 2f, 0f); lineTo(size.width, size.height); close() }
                            drawPath(path, panelColor)
                        }
                        androidx.compose.ui.viewinterop.AndroidView(
                            factory = { ctx -> callbacks.createToolPanel(pop) ?: android.view.View(ctx) },
                            modifier = Modifier.fillMaxWidth().pointerInput(Unit) {}
                        )
                    }
                }
            } else if (pop == EditorPopover.COLOR) {
                // ibis Paint X style color window: compact dark floating panel above the toolbar.
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.systemBars).padding(horizontal = 10.dp).padding(bottom = bottomDockOffset),
                    contentAlignment = Alignment.BottomCenter
                ) { IbisColorWindow(s, viewModel, callbacks) }
            } else {
            val isBottom = pop in setOf(EditorPopover.TOOL_SELECT, EditorPopover.TOOL_PROPERTIES, EditorPopover.COLOR, EditorPopover.LAYERS, EditorPopover.BACK_MENU)
            val brushProperties = pop == EditorPopover.TOOL_PROPERTIES && s.activeTool == "brush"
            val ibisSelectionPanel = pop == EditorPopover.SELECTION
            Surface(
                Modifier.align(if (pop == EditorPopover.BACK_MENU) Alignment.BottomEnd else if (isBottom) Alignment.BottomCenter else Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(horizontal = if (brushProperties) 10.dp else 8.dp, vertical = if (isBottom) bottomDockOffset else 52.dp)
                    .widthIn(max = if (pop == EditorPopover.BACK_MENU) 236.dp else if (pop == EditorPopover.LAYERS) 560.dp else if (brushProperties || ibisSelectionPanel) 560.dp else 420.dp)
                    .then(if (pop == EditorPopover.BACK_MENU) Modifier.width(236.dp) else Modifier.fillMaxWidth()),
                color = when {
                    pop == EditorPopover.LAYERS -> AppUiThemePalette.popupSurface
                    brushProperties || ibisSelectionPanel -> AppUiThemePalette.popupSurface
                    else -> Chrome
                },
                shape = RoundedCornerShape(if (AppUiThemePalette.activeTheme.matteLayout) AppUiThemePalette.activeTheme.shapes.sheet else if (brushProperties || ibisSelectionPanel) 9.dp else 16.dp),
                border = if (AppUiThemePalette.activeTheme.matteLayout) BorderStroke(1.dp, AppUiThemePalette.activeTheme.colors.hairline) else null,
                shadowElevation = if (AppUiThemePalette.activeTheme.matteLayout) 0.dp else 12.dp
            ) {
                EditorPopoverContent(pop, s, viewModel, callbacks)
            }
            }
        }
        // (The placement dock is now part of the main column above, shown for as long as a material is pending.)
        if (s.showNewCanvas) NewCanvasDialog(
            hasUnsaved = s.hasUnsavedChanges,
            onDismiss = { viewModel.update { it.copy(showNewCanvas = false) } },
            onCreate = { width, height, background ->
                viewModel.update { it.copy(showNewCanvas = false, openPopover = null) }
                callbacks.createCanvas(width, height, background)
            }
        )
        if (s.showIconStyle || s.showAppUiTheme) CreativeStudioSettingsPanel(
            hasUnsaved = s.hasUnsavedChanges,
            selectedTheme = s.appUiTheme,
            onDismiss = { viewModel.update { it.copy(showIconStyle = false, showAppUiTheme = false) } },
            onIconStyle = { callbacks.setIconStyle(it) },
            onTheme = { selected -> callbacks.setAppUiTheme(selected); viewModel.update { it.copy(appUiTheme = selected) } }
        )
        if (s.showTextDialog) AddTextDialog(
            brushColor = s.activeColor.toArgb(), referenceWidthPx = callbacks.canvasWidthPx(),
            onDismiss = { viewModel.update { it.copy(showTextDialog = false) } },
            onAdd = { spec -> viewModel.update { it.copy(showTextDialog = false) }; callbacks.addText(spec) }
        )
        if (s.showExitConfirmation) Surface(Modifier.align(Alignment.Center).padding(24.dp), color = Chrome, shape = RoundedCornerShape(if (AppUiThemePalette.activeTheme.matteLayout) AppUiThemePalette.activeTheme.shapes.sheet else 12.dp), border = if (AppUiThemePalette.activeTheme.matteLayout) BorderStroke(1.dp, AppUiThemePalette.activeTheme.colors.hairline) else null, shadowElevation = 0.dp) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Text("Unsaved changes", color = AppUiThemePalette.textPrimary, fontWeight = FontWeight.Bold); Text("Leave the editor without saving?", color = AppUiThemePalette.textPrimary); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TextButton(onClick = { viewModel.update { it.copy(showExitConfirmation = false) } }) { Text("Cancel", color = AppUiThemePalette.textPrimary) }; TextButton(onClick = { viewModel.update { it.copy(showExitConfirmation = false, openPopover = null) }; callbacks.backToGallery() }) { Text("Leave", color = AppUiThemePalette.textPrimary) } } }
        }
    }
}

@Composable fun TopToolbar(s: EditorUiState, vm: EditorViewModel, cb: EditorShellCallbacks) {
    // 2 buttons on the left (undo/redo), 6 on the right. Button size shrinks to fit so nothing is ever cut off.
    val theme = AppUiThemePalette.activeTheme
    val matte = theme.matteLayout
    val topShape = RoundedCornerShape(theme.shapes.sheet)
    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = if (matte) theme.metrics.chromeInset else 4.dp, vertical = 6.dp)
            .clip(topShape).background(if (matte) theme.colors.rail else IbisPanel)
            .then(if (matte) Modifier.border(1.dp, theme.colors.hairline, topShape).padding(horizontal = 6.dp, vertical = 3.dp) else Modifier)
    ) {
        // Classic (ibis-style, measured from ibis Paint X): 36dp circles, 8dp gaps, 4dp side margins.
        // The other themes keep the larger buttons.
        val gap = if (matte) 5.dp else 8.dp
        val btn = ((maxWidth - gap * 7) / 8).coerceAtMost(if (matte) 40.dp else 36.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                ChromeButton("undo", enabled = s.canUndo, size = btn, description = s.undoDescription?.let { "Undo $it" } ?: "Undo") { cb.undo() }
                ChromeButton("redo", enabled = s.canRedo, size = btn, description = s.redoDescription?.let { "Redo $it" } ?: "Redo") { cb.redo() }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                listOf("view" to EditorPopover.VIEW, "selection" to EditorPopover.SELECTION, "stabilizer" to EditorPopover.STABILIZER, "shape" to EditorPopover.SHAPE, "ruler" to EditorPopover.RULER, "material" to EditorPopover.MATERIAL).forEach { (icon, pop) -> ChromeButton(icon, s.openPopover == pop, size = btn) { vm.toggle(pop) } }
            }
        }
    }
}

/** Ibis-style stacked sliders: value, minus, track + big white thumb, plus. Kept in sync with the canvas. */
@Composable fun QuickSliders(s: EditorUiState, cb: EditorShellCallbacks, onSizeChanged: (Float) -> Unit = {}) {
    val sizeNow = remember(s.activeTool, s.openPopover, s.undoDescription) { cb.getToolSize() }
    if (sizeNow == null) return
    val opacityNow = remember(s.activeTool, s.openPopover, s.undoDescription) { cb.getToolOpacity() }
    val maxSize = cb.getToolSizeMax()
    var size by remember(sizeNow, s.activeTool) { mutableStateOf(sizeNow.toFloat()) }
    val theme = AppUiThemePalette.activeTheme
    Column(Modifier.fillMaxWidth().background(if (theme.matteLayout) theme.colors.rail else IbisPanel).padding(horizontal = if (theme.matteLayout) 16.dp else 10.dp, vertical = if (theme.matteLayout) 8.dp else 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SliderRow(String.format(java.util.Locale.US, "%.1f", size), size, 1f..maxSize, { v -> size = v; onSizeChanged(v); cb.setToolSize(v) }, IbisSizeFill, false)
        if (opacityNow != null) {
            var opacity by remember(opacityNow, s.activeTool) { mutableStateOf(opacityNow.toFloat()) }
            SliderRow(opacity.toInt().toString(), opacity, 1f..100f, { v -> opacity = v; cb.setToolOpacity(v.toInt()) }, null, true)
        }
    }
}

@Composable private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, fill: Color?, checker: Boolean, step: Float = 1f, labelColor: Color = AppUiThemePalette.textPrimary, labelWidth: Dp = 48.dp, onStart: () -> Unit = {}, onEnd: () -> Unit = {}) {
    fun nudge(d: Float) { onStart(); onChange((value + d).coerceIn(range.start, range.endInclusive)); onEnd() }
    Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(labelWidth), color = labelColor, fontSize = 15.sp, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.End)
        StepButton(plus = false) { nudge(-step) }
        IbisSlider(value, range, onChange, fill, checker, Modifier.weight(1f).padding(horizontal = 4.dp), onStart, onEnd)
        StepButton(plus = true) { nudge(step) }
    }
}

@Composable internal fun StepButton(plus: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(24.dp).background(if (AppUiThemePalette.activeTheme.matteLayout) AppUiThemePalette.buttonSurface else Color.Black, CircleShape), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(11.dp)) {
                val sw = 2.dp.toPx()
                drawLine(AppUiThemePalette.icon, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), sw)
                if (plus) drawLine(AppUiThemePalette.icon, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), sw)
            }
        }
    }
}

@Composable internal fun IbisSlider(value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, fill: Color?, checker: Boolean, modifier: Modifier = Modifier, onStart: () -> Unit = {}, onEnd: () -> Unit = {}) {
    val currentOnChange by rememberUpdatedState(onChange)
    val curStart by rememberUpdatedState(onStart)
    val curEnd by rememberUpdatedState(onEnd)
    BoxWithConstraints(modifier.height(32.dp)) {
        val thumb = 22.dp
        val travel = maxWidth - thumb
        val frac = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        val density = LocalDensity.current
        val travelPx = with(density) { travel.toPx() }.coerceAtLeast(1f)
        val halfPx = with(density) { (thumb / 2).toPx() }
        fun fromX(x: Float): Float = range.start + ((x - halfPx) / travelPx).coerceIn(0f, 1f) * (range.endInclusive - range.start)
        Box(
            Modifier.fillMaxSize()
                .pointerInput(range, travelPx) { detectTapGestures { curStart(); currentOnChange(fromX(it.x)); curEnd() } }
                .pointerInput(range, travelPx) { detectHorizontalDragGestures(onDragStart = { curStart(); currentOnChange(fromX(it.x)) }, onDragEnd = { curEnd() }, onDragCancel = { curEnd() }) { change, _ -> change.consume(); currentOnChange(fromX(change.position.x)) } }
        ) {
            Box(Modifier.align(Alignment.CenterStart).fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(AppUiThemePalette.track)) {
                if (checker) Canvas(Modifier.matchParentSize()) {
                    val cell = 4.dp.toPx(); var row = 0; var y = 0f
                    while (y < size.height) {
                        var x = 0f; var col = 0
                        while (x < size.width) { drawRect(if ((row + col) % 2 == 0) Color.White else Color(0xFFCCCCCC), Offset(x, y), androidx.compose.ui.geometry.Size(cell, cell)); x += cell; col++ }
                        y += cell; row++
                    }
                    drawRect(brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black)))
                }
            }
            val fillColor = fill ?: if (checker) null else IbisSizeFill
            if (fillColor != null) Box(Modifier.align(Alignment.CenterStart).width(thumb / 2 + travel * frac).height(7.dp).clip(RoundedCornerShape(4.dp)).background(fillColor))
            Box(Modifier.align(Alignment.CenterStart).offset(x = travel * frac).size(thumb).shadow(2.dp, CircleShape).background(AppUiThemePalette.thumb, CircleShape))
        }
    }
}

@Composable fun BottomToolbar(s: EditorUiState, vm: EditorViewModel, cb: EditorShellCallbacks, liveSize: Float? = null) {
    val matteDock = AppUiThemePalette.activeTheme.matteLayout
    val theme = AppUiThemePalette.activeTheme
    Box(Modifier.fillMaxWidth().then(if (matteDock) Modifier.padding(horizontal = theme.metrics.chromeInset, vertical = 6.dp) else Modifier)) {
    val dockShape = RoundedCornerShape(if (matteDock) 24.dp else 0.dp)
    Row(
        Modifier.fillMaxWidth().height(if (matteDock) theme.metrics.railHeight else 48.dp)
            .clip(dockShape).background(IbisBar)
            .then(if (matteDock) Modifier.border(1.dp, theme.colors.hairline, dockShape).padding(horizontal = 5.dp, vertical = 5.dp) else Modifier)
            .then(if (matteDock) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (matteDock) Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally) else Arrangement.Start
    ) {
        val erasing = s.activeTool == "eraser"
        val switchTarget = if (erasing || s.activeTool == "smudge") "brush" else "eraser"
        if (s.activeTool != "eyedropper") BottomItem(erasing || s.activeTool == "smudge", "Switch to $switchTarget", { vm.setTool(switchTarget); cb.setTool(switchTarget) }) { MonoIcon("swap_eraser", Modifier.size(26.dp), 1.8.dp) }
        BottomItem(s.openPopover == EditorPopover.TOOL_SELECT, "Select tool", { vm.toggle(EditorPopover.TOOL_SELECT) }) { MonoIcon(s.activeTool, Modifier.size(26.dp), 1.8.dp) }
        val propertiesLabel = when (s.activeTool) {
            "brush" -> "Brush settings"
            "eraser" -> "Eraser settings"
            "smudge" -> "Smudge settings"
            "blur" -> "Blur settings"
            "bucket" -> "Bucket settings"
            "magic_wand" -> "Magic Wand settings"
            "lasso" -> "Lasso settings"
            "eyedropper" -> "Eyedropper settings"
            "filter" -> "Filter settings"
            "vector_pen" -> "Vector Pen settings"
            "vector_eraser" -> "Vector Eraser settings"
            "vector_select" -> "Vector Select settings"
            "vector_vertex_edit" -> "Vector Vertex Edit settings"
            "healing" -> "Healing settings"
            "clone" -> "Clone settings"
            "transform" -> "Transform settings"
            "shape" -> "Shape settings"
            "text" -> "Text settings"
            else -> "${s.activeTool.replace('_', ' ')} settings"
        }
        val shownSize = liveSize ?: cb.getToolSize()
        BottomItem(s.openPopover == EditorPopover.TOOL_PROPERTIES, propertiesLabel, { vm.toggle(EditorPopover.TOOL_PROPERTIES) }) {
            // ibis Paint style: a black dot showing the current size, instead of repeating the tool icon.
            if (shownSize != null) Box(Modifier.size(36.dp).background(if (AppUiThemePalette.activeTheme.matteLayout) AppUiThemePalette.recessedSurface else Color.Black, CircleShape).border(1.5.dp, AppUiThemePalette.popupBorder, CircleShape), contentAlignment = Alignment.Center) { Text(shownSize.toInt().toString(), color = AppUiThemePalette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
            else MonoIcon("settings", Modifier.size(26.dp), 1.8.dp)
        }
        BottomItem(s.openPopover == EditorPopover.COLOR, "Color", { vm.toggle(EditorPopover.COLOR) }) { Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(s.activeColor).border(1.5.dp, Color.White, RoundedCornerShape(6.dp))) }
        BottomItem(false, "Hide toolbars (fullscreen)", { vm.update { it.copy(isFullscreen = true, openPopover = null) } }) { MonoIcon("arrow_down", Modifier.size(28.dp), 2.dp) }
        BottomItem(s.openPopover == EditorPopover.LAYERS, "Layers", { vm.toggle(EditorPopover.LAYERS) }) {
            MonoIcon("layers", Modifier.size(26.dp), 1.8.dp)
            Text("${s.layers.size}", Modifier.align(Alignment.BottomEnd).offset(x = 2.dp, y = (-4).dp).background(if (AppUiThemePalette.activeTheme.matteLayout) AppUiThemePalette.recessedSurface else Color(0xFF202020), CircleShape).padding(horizontal = 4.dp), color = AppUiThemePalette.textPrimary, fontSize = 9.sp)
        }
        BottomItem(s.openPopover == EditorPopover.BACK_MENU, "Back / menu", { vm.toggle(EditorPopover.BACK_MENU) }) { MonoIcon("back", Modifier.size(26.dp), 1.8.dp) }
    }
    }
}

@Composable private fun RowScope.BottomItem(active: Boolean, description: String, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val matteDock = AppUiThemePalette.activeTheme.matteLayout
    if (matteDock) {
        AvaIconButton(selected = active, modifier = Modifier.size(48.dp).semantics { contentDescription = description }, onClick = onClick, content = content)
    } else {
        Box(Modifier.weight(1f).fillMaxHeight().background(if (active) Color(0x33FFFFFF) else Color.Transparent).semantics { contentDescription = description }.clickable(onClick = onClick), contentAlignment = Alignment.Center, content = content)
    }
}

@Composable fun ExitFullscreenButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val theme = AppUiThemePalette.activeTheme
    val matte = theme.matteLayout
    val shape = if (matte) RoundedCornerShape(theme.shapes.pill) else CircleShape
    Box(modifier.size(44.dp).clip(shape).background(if (matte) theme.colors.raised else Color(0xA6303030))
        .border(1.dp, if (matte) theme.colors.hairline else WhiteBorder, shape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        MonoIcon("exit_fullscreen", Modifier.size(24.dp), 1.6.dp)
    }
}

@Composable
fun FloatingHudBadge(text: String, modifier: Modifier = Modifier) {
    val theme = AppUiThemePalette.activeTheme
    val matte = theme.matteLayout
    Surface(
        modifier = modifier,
        color = if (matte) theme.colors.panel else Color(0xE02A2A2A),
        shape = RoundedCornerShape(if (matte) theme.shapes.control else 8.dp),
        border = BorderStroke(1.dp, if (matte) theme.colors.hairline else Color(0x40FFFFFF)),
        shadowElevation = if (matte) 0.dp else 8.dp
    ) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 7.dp), color = theme.colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable private fun ChromeButton(icon: String, active: Boolean = false, enabled: Boolean = true, description: String = icon, size: Dp = 40.dp, onClick: () -> Unit) {
    val theme = AppUiThemePalette.activeTheme
    val matte = theme.matteLayout
    val shape = if (matte) RoundedCornerShape(theme.shapes.pill) else CircleShape
    val bg = when {
        active && matte -> theme.colors.accentContainer
        active -> AppUiThemePalette.thumb
        enabled -> IbisCircle
        else -> IbisCircle.copy(alpha = 0.55f)
    }
    Box(Modifier.size(size).clip(shape).background(bg)
        .then(if (matte && active) Modifier.border(1.dp, theme.colors.accent, shape) else Modifier)
        .semantics { contentDescription = description }.clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        MonoIcon(icon, Modifier.size(size * (if (matte) 0.62f else 0.76f)), 1.8.dp, if (active && matte) theme.colors.accent else if (active) AppUiThemePalette.textPrimary else if (enabled) AppUiThemePalette.icon else AppUiThemePalette.textSecondary)
    }
}

@Composable internal fun MonoIcon(name: String, modifier: Modifier = Modifier, stroke: Dp = 1.6.dp, tint: Color = AppUiThemePalette.icon, styleOverride: Int? = null) {
    Canvas(modifier) {
        val name = when (name) { "vector" -> "vector_pen"; "vector_select" -> "transform"; "vector_eraser" -> "eraser"; else -> name }
        val w = size.width; val h = size.height
        val normalizedStroke = if (AppUiThemePalette.activeTheme.matteLayout) 1.8.dp else stroke
        val sw = normalizedStroke.toPx(); val p = Path()
        val iconStyle = styleOverride ?: AvaIconStyle.style
        if (iconStyle == AvaIconStyle.SOLID || iconStyle == AvaIconStyle.MODERNIZED_CLASSIC) {
            // Modernized Classic uses the app's dedicated vector tool glyphs, with a
            // slightly inset optical frame so the symbols read cleanly at toolbar size.
            val solid = solidIconPath(name)
            if (solid != null) {
                val inset = if (iconStyle == AvaIconStyle.MODERNIZED_CLASSIC) 0.055f else 0f
                val scaleFactor = 1f - inset * 2f
                scale(w / 24f * scaleFactor, h / 24f * scaleFactor, Offset(w * inset, h * inset)) { drawPath(solid, tint) }
                return@Canvas
            }
        }
        // Sketch style: the same outlines, jittered into a hand-drawn line.
        val sk = if (iconStyle == AvaIconStyle.SKETCH) PathEffect.dashPathEffect(floatArrayOf(w * 0.08f, w * 0.025f), 0f) else null
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(tint, Offset(x1*w,y1*h), Offset(x2*w,y2*h), sw, cap = StrokeCap.Round, pathEffect = sk)
        when (name) {
            "undo" -> { line(.78f,.30f,.42f,.30f); line(.42f,.30f,.57f,.15f); line(.42f,.30f,.57f,.45f); line(.44f,.30f,.30f,.42f); line(.30f,.42f,.30f,.68f); line(.30f,.68f,.72f,.68f); line(.72f,.68f,.72f,.50f) }
            "redo" -> { line(.22f,.30f,.58f,.30f); line(.58f,.30f,.43f,.15f); line(.58f,.30f,.43f,.45f); line(.56f,.30f,.70f,.42f); line(.70f,.42f,.70f,.68f); line(.70f,.68f,.28f,.68f); line(.28f,.68f,.28f,.50f) }
            "view" -> { val r = androidx.compose.ui.geometry.CornerRadius(h*.11f, h*.11f); drawRoundRect(tint, Offset(w*.12f,h*.18f), androidx.compose.ui.geometry.Size(w*.76f,h*.26f), r, style=Stroke(sw, pathEffect = sk)); drawRoundRect(tint, Offset(w*.12f,h*.56f), androidx.compose.ui.geometry.Size(w*.76f,h*.26f), r, style=Stroke(sw, pathEffect = sk)); drawCircle(tint, h*.08f, Offset(w*.30f,h*.31f)); drawCircle(tint, h*.08f, Offset(w*.70f,h*.69f)) }
            "selection" -> { p.moveTo(w*.2f,h*.25f); p.lineTo(w*.8f,h*.25f); p.lineTo(w*.8f,h*.75f); p.lineTo(w*.2f,h*.75f); p.close(); drawPath(p,tint,style=Stroke(sw,pathEffect=PathEffect.dashPathEffect(floatArrayOf(4f,3f)))) }
            "stabilizer" -> { p.moveTo(w*.10f,h*.62f); p.cubicTo(w*.22f,h*.20f,w*.34f,h*.84f,w*.50f,h*.50f); p.cubicTo(w*.62f,h*.26f,w*.76f,h*.50f,w*.90f,h*.36f); drawPath(p,tint,style=Stroke(sw,cap=StrokeCap.Round)); drawCircle(tint,w*.07f,Offset(w*.90f,h*.36f)) }
            "vector_pen" -> { p.moveTo(w*.14f,h*.78f); p.cubicTo(w*.30f,h*.10f,w*.62f,h*.10f,w*.86f,h*.62f); drawPath(p,tint,style=Stroke(sw,cap=StrokeCap.Round,pathEffect=sk)); drawCircle(tint,w*.07f,Offset(w*.14f,h*.78f)); drawCircle(tint,w*.07f,Offset(w*.86f,h*.62f)) }
            "vector_vertex_edit" -> { p.moveTo(w*.12f,h*.74f); p.cubicTo(w*.28f,h*.16f,w*.64f,h*.16f,w*.88f,h*.66f); drawPath(p,tint,style=Stroke(sw,cap=StrokeCap.Round,pathEffect=sk)); drawRect(tint,Offset(w*.40f,h*.28f),androidx.compose.ui.geometry.Size(w*.20f,h*.20f),style=Stroke(sw)); line(.50f,.28f,.50f,.12f); drawCircle(tint,w*.05f,Offset(w*.50f,h*.12f)) }
            "shape" -> { p.moveTo(w*.2f,h*.78f); p.lineTo(w*.5f,h*.18f); p.lineTo(w*.82f,h*.78f); p.close(); drawPath(p,tint,style=Stroke(sw, pathEffect = sk)) }
            "ruler" -> { line(.18f,.75f,.82f,.25f); for(i in 0..4) line(.25f+i*.12f,.68f-i*.094f,.30f+i*.12f,.75f-i*.094f) }
            "material" -> { drawRect(tint,Offset(w*.2f,h*.2f),androidx.compose.ui.geometry.Size(w*.6f,h*.6f),style=Stroke(sw, pathEffect = sk)); line(.2f,.38f,.8f,.38f); line(.2f,.55f,.8f,.55f) }
            "brush" -> { line(.50f,.50f,.82f,.18f); line(.40f,.60f,.58f,.42f); drawCircle(tint,w*.13f,Offset(w*.27f,h*.75f)); line(.27f,.75f,.42f,.60f) }
            "clone" -> { drawCircle(tint,w*.2f,Offset(w*.32f,h*.5f),style=Stroke(sw, pathEffect = sk)); drawCircle(tint,w*.2f,Offset(w*.68f,h*.5f),style=Stroke(sw,pathEffect=PathEffect.dashPathEffect(floatArrayOf(4f,3f)))) }
            "healing" -> { line(.5f,.2f,.5f,.8f); line(.2f,.5f,.8f,.5f); drawCircle(tint,w*.32f,Offset(w*.5f,h*.5f),style=Stroke(sw, pathEffect = sk)) }
            "brushes" -> { line(.2f,.3f,.8f,.3f); line(.2f,.5f,.8f,.5f); line(.2f,.7f,.8f,.7f); drawCircle(tint,w*.06f,Offset(w*.28f,h*.3f)); drawCircle(tint,w*.06f,Offset(w*.62f,h*.5f)); drawCircle(tint,w*.06f,Offset(w*.4f,h*.7f)) }
            "eraser" -> { p.moveTo(w*.25f,h*.58f); p.lineTo(w*.52f,h*.22f); p.lineTo(w*.82f,h*.48f); p.lineTo(w*.55f,h*.82f); p.close(); drawPath(p,tint,style=Stroke(sw, pathEffect = sk)); line(.42f,.70f,.68f,.70f) }
            "settings" -> { drawCircle(tint,w*.28f,Offset(w*.5f,h*.5f),style=Stroke(sw, pathEffect = sk)); drawCircle(tint,w*.08f,Offset(w*.5f,h*.5f)) }
            "layers" -> { for(i in 0..2) { val yy=.28f+i*.18f; p.moveTo(w*.5f,h*(yy-.12f)); p.lineTo(w*.84f,h*yy); p.lineTo(w*.5f,h*(yy+.12f)); p.lineTo(w*.16f,h*yy); p.close() }; drawPath(p,tint,style=Stroke(sw, pathEffect = sk)) }
            "bucket" -> { p.moveTo(w*.5f,h*.12f); p.cubicTo(w*.38f,h*.32f,w*.2f,h*.48f,w*.2f,h*.62f); p.cubicTo(w*.2f,h*.86f,w*.8f,h*.86f,w*.8f,h*.62f); p.cubicTo(w*.8f,h*.48f,w*.62f,h*.32f,w*.5f,h*.12f); drawPath(p,tint,style=Stroke(sw, pathEffect = sk)); line(.67f,.68f,.78f,.68f) }
            "transform" -> { line(.18f,.30f,.42f,.30f); line(.18f,.30f,.30f,.18f); line(.18f,.30f,.30f,.42f); line(.82f,.70f,.58f,.70f); line(.82f,.70f,.70f,.58f); line(.82f,.70f,.70f,.82f); line(.30f,.18f,.70f,.58f); line(.70f,.18f,.30f,.58f) }
            "magic_wand" -> { line(.25f,.75f,.68f,.32f); line(.18f,.18f,.18f,.34f); line(.10f,.26f,.26f,.26f); line(.78f,.12f,.78f,.28f); line(.70f,.20f,.86f,.20f); line(.78f,.70f,.78f,.86f); line(.70f,.78f,.86f,.78f) }
            "lasso" -> { p.moveTo(w*.22f,h*.72f); p.cubicTo(w*.08f,h*.22f,w*.9f,h*.08f,w*.78f,h*.55f); p.cubicTo(w*.72f,h*.82f,w*.35f,h*.9f,w*.22f,h*.72f); drawPath(p,tint,style=Stroke(sw, pathEffect = sk)); line(.48f,.78f,.48f,.92f) }
            "text" -> { line(.22f,.25f,.78f,.25f); line(.5f,.25f,.5f,.78f); line(.35f,.78f,.65f,.78f) }
            "smudge" -> { drawCircle(tint,w*.13f,Offset(w*.66f,h*.34f),style=Stroke(sw, pathEffect = sk)); line(.58f,.44f,.22f,.80f); line(.74f,.46f,.44f,.84f) }
            "blur" -> { drawCircle(tint,w*.28f,Offset(w*.5f,h*.5f),style=Stroke(sw, pathEffect = sk)); drawCircle(tint,w*.12f,Offset(w*.5f,h*.5f),style=Stroke(sw, pathEffect = sk)); line(.5f,.08f,.5f,.18f) }
            "filter" -> { line(.18f,.22f,.82f,.22f); line(.28f,.22f,.42f,.48f); line(.72f,.22f,.58f,.48f); line(.42f,.48f,.42f,.78f); line(.42f,.78f,.58f,.78f); line(.58f,.78f,.58f,.48f) }
            "special" -> { p.moveTo(w*.5f,h*.1f); p.lineTo(w*.6f,h*.4f); p.lineTo(w*.9f,h*.5f); p.lineTo(w*.6f,h*.6f); p.lineTo(w*.5f,h*.9f); p.lineTo(w*.4f,h*.6f); p.lineTo(w*.1f,h*.5f); p.lineTo(w*.4f,h*.4f); p.close(); drawPath(p,tint,style=Stroke(sw, pathEffect = sk)) }
            "frame_divider" -> { line(.2f,.2f,.8f,.2f); line(.2f,.8f,.8f,.8f); line(.2f,.2f,.2f,.8f); line(.8f,.2f,.8f,.8f); line(.5f,.2f,.5f,.8f) }
            "eyedropper" -> { line(.70f,.30f,.34f,.66f); line(.58f,.18f,.82f,.42f); line(.34f,.66f,.26f,.78f); drawCircle(tint,w*.05f,Offset(w*.22f,h*.82f)); drawCircle(tint,w*.10f,Offset(w*.73f,h*.27f),style=Stroke(sw, pathEffect = sk)) }
            "canvas" -> { drawRect(tint,Offset(w*.18f,h*.2f),androidx.compose.ui.geometry.Size(w*.64f,h*.6f),style=Stroke(sw, pathEffect = sk)); line(.28f,.35f,.72f,.35f); line(.28f,.5f,.62f,.5f) }
            "deselect" -> { drawRect(tint,Offset(w*.2f,h*.2f),androidx.compose.ui.geometry.Size(w*.6f,h*.6f),style=Stroke(sw,pathEffect=PathEffect.dashPathEffect(floatArrayOf(w*.09f,w*.07f),0f))); line(.12f,.12f,.88f,.88f) }
            "invert" -> { drawRect(tint,Offset(w*.2f,h*.2f),androidx.compose.ui.geometry.Size(w*.6f,h*.6f),style=Stroke(sw)); p.moveTo(w*.8f,h*.2f); p.lineTo(w*.8f,h*.8f); p.lineTo(w*.2f,h*.8f); p.close(); drawPath(p,tint) }
            "move" -> { line(.5f,.12f,.5f,.88f); line(.12f,.5f,.88f,.5f); line(.5f,.12f,.38f,.26f); line(.5f,.12f,.62f,.26f); line(.5f,.88f,.38f,.74f); line(.5f,.88f,.62f,.74f); line(.12f,.5f,.26f,.38f); line(.12f,.5f,.26f,.62f); line(.88f,.5f,.74f,.38f); line(.88f,.5f,.74f,.62f) }
            "more" -> { for (yy in listOf(.2f,.5f,.8f)) drawCircle(tint,w*.075f,Offset(w*.5f,h*yy)) }
            "plus" -> { line(.5f,.2f,.5f,.8f); line(.2f,.5f,.8f,.5f) }
            "duplicate" -> { drawRect(tint,Offset(w*.2f,h*.32f),androidx.compose.ui.geometry.Size(w*.5f,h*.5f),style=Stroke(sw, pathEffect = sk)); drawRect(tint,Offset(w*.32f,h*.16f),androidx.compose.ui.geometry.Size(w*.5f,h*.5f),style=Stroke(sw, pathEffect = sk)) }
            "merge" -> { line(.2f,.2f,.8f,.2f); line(.2f,.82f,.8f,.82f); line(.5f,.32f,.5f,.68f); line(.5f,.68f,.34f,.52f); line(.5f,.68f,.66f,.52f) }
            "camera" -> { drawRect(tint,Offset(w*.15f,h*.32f),androidx.compose.ui.geometry.Size(w*.7f,h*.5f),style=Stroke(sw, pathEffect = sk)); drawCircle(tint,w*.14f,Offset(w*.5f,h*.57f),style=Stroke(sw, pathEffect = sk)); line(.38f,.32f,.44f,.2f); line(.44f,.2f,.56f,.2f); line(.56f,.2f,.62f,.32f) }
            "trash" -> { line(.22f,.28f,.78f,.28f); line(.4f,.2f,.6f,.2f); drawRect(tint,Offset(w*.3f,h*.28f),androidx.compose.ui.geometry.Size(w*.4f,h*.55f),style=Stroke(sw, pathEffect = sk)); line(.45f,.4f,.45f,.72f); line(.55f,.4f,.55f,.72f) }
            "alpha_lock" -> { drawRect(tint,Offset(w*.26f,h*.46f),androidx.compose.ui.geometry.Size(w*.48f,h*.38f),style=Stroke(sw, pathEffect = sk)); line(.36f,.46f,.36f,.30f); line(.64f,.46f,.64f,.30f); line(.36f,.30f,.64f,.30f) }
            "invert_color" -> { drawCircle(tint,w*.31f,Offset(w*.5f,h*.5f),style=Stroke(sw)); p.moveTo(w*.5f,h*.19f); p.arcTo(androidx.compose.ui.geometry.Rect(w*.19f,h*.19f,w*.81f,h*.81f),-90f,180f,false); p.close(); drawPath(p,tint) }
            "clear" -> { drawRect(tint,Offset(w*.2f,h*.2f),androidx.compose.ui.geometry.Size(w*.6f,h*.6f),style=Stroke(sw, pathEffect = sk)); line(.2f,.8f,.8f,.2f) }
            "arrow_up" -> { line(.5f,.82f,.5f,.2f); line(.5f,.2f,.28f,.42f); line(.5f,.2f,.72f,.42f) }
            "arrow_down" -> { line(.5f,.18f,.5f,.8f); line(.5f,.8f,.28f,.58f); line(.5f,.8f,.72f,.58f) }
            "eye" -> { p.moveTo(w*.08f,h*.5f); p.cubicTo(w*.3f,h*.15f,w*.7f,h*.15f,w*.92f,h*.5f); p.cubicTo(w*.7f,h*.85f,w*.3f,h*.85f,w*.08f,h*.5f); drawPath(p,tint,style=Stroke(sw, pathEffect = sk)); drawCircle(tint,w*.13f,Offset(w*.5f,h*.5f)) }
            "eye_off" -> { p.moveTo(w*.08f,h*.5f); p.cubicTo(w*.3f,h*.15f,w*.7f,h*.15f,w*.92f,h*.5f); p.cubicTo(w*.7f,h*.85f,w*.3f,h*.85f,w*.08f,h*.5f); drawPath(p,tint,style=Stroke(sw, pathEffect = sk)); line(.15f,.88f,.85f,.12f) }
            "clip" -> { line(.75f,.28f,.75f,.55f); line(.75f,.55f,.30f,.55f); line(.30f,.55f,.30f,.82f); line(.30f,.82f,.18f,.68f); line(.30f,.82f,.42f,.68f) }
            "flip_h" -> { line(.5f,.12f,.5f,.88f); line(.2f,.3f,.2f,.7f); line(.2f,.3f,.42f,.5f); line(.2f,.7f,.42f,.5f); line(.8f,.3f,.8f,.7f); line(.8f,.3f,.58f,.5f); line(.8f,.7f,.58f,.5f) }
            "flip_v" -> { line(.12f,.5f,.88f,.5f); line(.3f,.2f,.7f,.2f); line(.3f,.2f,.5f,.42f); line(.7f,.2f,.5f,.42f); line(.3f,.8f,.7f,.8f); line(.3f,.8f,.5f,.58f); line(.7f,.8f,.5f,.58f) }
            "handle" -> { line(.2f,.34f,.8f,.34f); line(.2f,.5f,.8f,.5f); line(.2f,.66f,.8f,.66f) }
            "swap_eraser" -> { line(.10f,.20f,.42f,.20f); line(.42f,.20f,.32f,.12f); line(.42f,.20f,.32f,.28f); line(.42f,.42f,.10f,.42f); line(.10f,.42f,.20f,.34f); line(.10f,.42f,.20f,.50f); p.moveTo(w*.45f,h*.78f); p.lineTo(w*.62f,h*.52f); p.lineTo(w*.90f,h*.70f); p.lineTo(w*.72f,h*.92f); p.close(); drawPath(p,tint,style=Stroke(sw, pathEffect = sk)) }
            "back" -> { line(.82f,.5f,.18f,.5f); line(.18f,.5f,.43f,.25f); line(.18f,.5f,.43f,.75f) }
            "fullscreen" -> { line(.18f,.38f,.18f,.18f); line(.18f,.18f,.38f,.18f); line(.62f,.18f,.82f,.18f); line(.82f,.18f,.82f,.38f); line(.18f,.62f,.18f,.82f); line(.18f,.82f,.38f,.82f); line(.62f,.82f,.82f,.82f); line(.82f,.62f,.82f,.82f) }
            "exit_fullscreen" -> { line(.18f,.38f,.18f,.18f); line(.18f,.18f,.38f,.18f); line(.62f,.18f,.62f,.38f); line(.62f,.18f,.82f,.18f); line(.18f,.62f,.38f,.62f); line(.18f,.62f,.18f,.82f); line(.62f,.82f,.82f,.82f); line(.82f,.62f,.82f,.82f) }
            else -> { drawCircle(tint,w*.28f,Offset(w*.5f,h*.5f),style=Stroke(sw, pathEffect = sk)); line(.5f,.32f,.5f,.68f); line(.32f,.5f,.68f,.5f) }
        }
    }
}

@Composable
private fun CompactSelectionSlider(
    label: String,
    value: Float,
    valueLabel: String,
    range: ClosedFloatingPointRange<Float>,
    textColor: Color,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = textColor, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(valueLabel, color = textColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Canvas(
            Modifier.fillMaxWidth().height(28.dp)
                .pointerInput(range) {
                    fun update(x: Float) {
                        val fraction = (x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(range.start + (range.endInclusive - range.start) * fraction)
                    }
                    detectTapGestures { update(it.x) }
                }
                .pointerInput(range) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val fraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(range.start + (range.endInclusive - range.start) * fraction)
                    }
                }
        ) {
            val cy = size.height / 2f
            val startX = 12.dp.toPx()
            val endX = size.width - 12.dp.toPx()
            val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
            val thumbX = startX + (endX - startX) * fraction
            drawLine(AppUiThemePalette.track, Offset(startX, cy), Offset(endX, cy), strokeWidth = 7.dp.toPx(), cap = StrokeCap.Round)
            drawLine(IbisSizeFill, Offset(startX, cy), Offset(thumbX, cy), strokeWidth = 7.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color(0x33000000), radius = 11.5.dp.toPx(), center = Offset(thumbX, cy + 0.5.dp.toPx()))
            drawCircle(AppUiThemePalette.thumb, radius = 11.dp.toPx(), center = Offset(thumbX, cy))
        }
    }
}

@Composable
private fun IbisSelectionAction(
    label: String,
    modifier: Modifier = Modifier,
    secondary: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier.height(34.dp).clip(RoundedCornerShape(5.dp))
            .background(if (secondary) Color(0xFFE5E5E5) else Color(0xFF3978C5))
            .border(1.dp, if (secondary) Color(0xFF999999) else Color(0xFF2D65A5), RoundedCornerShape(5.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (secondary) Color(0xFF333333) else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MatChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = AppUiThemePalette.activeTheme.colors
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.height(30.dp).clip(shape)
            .background(if (selected) c.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.07f))
            .border(1.dp, if (selected) c.accent else c.hairline, shape)
            .clickable(onClick = onClick).padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) c.textPrimary else c.textSecondary, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
    }
}

/** Round icon button (framed-landscape glyph, same as the top-bar Material button). */
@Composable
private fun MatIconPill(description: String, onClick: () -> Unit) {
    val c = AppUiThemePalette.activeTheme.colors
    Box(
        Modifier.size(36.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, c.hairlineStrong, CircleShape)
            .clickable(onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        val tint = c.textPrimary
        androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
            val w = size.width; val h = size.height; val sw = 1.6.dp.toPx()
            drawRoundRect(tint, Offset(w * .05f, h * .15f), androidx.compose.ui.geometry.Size(w * .9f, h * .7f),
                androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = Stroke(sw))
            drawCircle(tint, w * .08f, Offset(w * .70f, h * .36f), style = Stroke(sw))
            val hill = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * .15f, h * .74f); lineTo(w * .38f, h * .50f); lineTo(w * .55f, h * .64f)
                lineTo(w * .68f, h * .54f); lineTo(w * .85f, h * .74f)
            }
            drawPath(hill, tint, style = Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

@Composable
private fun MatActionPill(label: String, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = AppUiThemePalette.activeTheme.colors
    val shape = RoundedCornerShape(50)
    Box(
        modifier.height(36.dp).clip(shape)
            .background(if (primary) c.accent else Color.White.copy(alpha = 0.08f))
            .border(1.dp, if (primary) c.accent else c.hairlineStrong, shape)
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (primary) Color(0xFF10141A) else c.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun MaterialPresetThumbnailCard(
    preset: MaterialPreset,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val c = AppUiThemePalette.activeTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val preview = remember(preset) {
        MaterialGenerator.generate(preset, 112, 76, tileSize = preset.thumbTile, opacity = 100).asImageBitmap()
    }
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) c.accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
            .border(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.hairline, shape)
            .clickable(onClick = onClick)
            .padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF6B7078))) {
            Image(
                bitmap = preview,
                contentDescription = "${preset.title} preview",
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop
            )
        }
        Text(
            text = preset.title,
            color = if (selected) c.textPrimary else c.textSecondary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 2,
            lineHeight = 13.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.heightIn(min = 26.dp)
        )
    }
}

@Composable
private fun MaterialImageThumbnailCard(
    item: MaterialItem,
    selected: Boolean,
    context: android.content.Context,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val c = AppUiThemePalette.activeTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val preview = remember(item.id) {
        runCatching { item.render(context, 112, 76, item.thumbTile(), item.defaultAngle, 100, 256).asImageBitmap() }.getOrNull()
    }
    Column(
        modifier = modifier.clip(shape)
            .background(if (selected) c.accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.06f))
            .border(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.hairline, shape)
            .clickable(onClick = onClick).padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF343943))) {
            if (preview != null) Image(preview, contentDescription = "${item.title} preview", modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        }
        Text(item.title, color = if (selected) c.textPrimary else c.textSecondary, fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 2, lineHeight = 13.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.heightIn(min = 26.dp))
    }
}

@Composable
private fun MaterialThumbnailStrip(s: EditorUiState, vm: EditorViewModel, cb: EditorShellCallbacks, modifier: Modifier = Modifier) {
    val theme = AppUiThemePalette.activeTheme
    val c = theme.colors
    val context = LocalContext.current
    val catalog = remember(context) { MaterialCatalog.load(context) }
    val groups = remember(catalog) { catalog.map { it.group }.distinct() }
    var category by remember { mutableStateOf(if (s.lastMaterialCategory == "All" || s.lastMaterialCategory in groups) s.lastMaterialCategory else "All") }
    val shown = remember(catalog, category) { catalog.filter { category == "All" || it.group == category } }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = (shown.indexOfFirst { it.id == s.lastMaterialId } - 1).coerceAtLeast(0)
    )
    // Changing folder chip: jump to the last pick if it is in that folder, otherwise start at the beginning.
    LaunchedEffect(category) {
        val idx = shown.indexOfFirst { it.id == s.lastMaterialId }
        listState.scrollToItem(if (idx >= 0) (idx - 1).coerceAtLeast(0) else 0)
    }
    Surface(
        modifier.pointerInput(Unit) {}, color = Chrome, shape = RoundedCornerShape(theme.shapes.sheet),
        border = BorderStroke(1.dp, c.hairline), shadowElevation = 12.dp
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Materials", color = c.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text("${shown.size} textures", color = c.textSecondary, fontSize = 11.sp)
                }
                MatActionPill("Import image", primary = false, onClick = cb.importMaterial)
                Box(Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).border(1.dp, c.hairlineStrong, CircleShape)
                    .clickable { vm.closePopover() }.semantics { contentDescription = "Close materials" }, contentAlignment = Alignment.Center) {
                    Text("✕", color = c.textPrimary, fontSize = 14.sp)
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                item { MatChip("All", category == "All") { category = "All" } }
                items(groups) { g -> MatChip(g, category == g) { category = g } }
            }
            LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.id }) { item ->
                    MaterialImageThumbnailCard(item, s.materialName == item.title || s.lastMaterialId == item.id, context, Modifier.width(84.dp)) {
                        vm.update { it.copy(lastMaterialId = item.id, lastMaterialCategory = category, materialName = item.title, transformRotationDegrees = item.defaultAngle, materialRotation = item.defaultAngle, openPopover = null, materialScale = 1f) }
                        cb.selectMaterialPreset(item.id)
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialValueRow(label: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>, step: Float, onChange: (Float) -> Unit) {
    val c = AppUiThemePalette.activeTheme.colors
    fun nudge(d: Float) = onChange((value + d).coerceIn(range.start, range.endInclusive))
    Row(Modifier.fillMaxWidth().height(38.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(58.dp), color = c.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        StepButton(plus = false) { nudge(-step) }
        IbisSlider(value, range, onChange, null, false, Modifier.weight(1f).padding(horizontal = 4.dp))
        StepButton(plus = true) { nudge(step) }
        Text(valueText, Modifier.width(54.dp), color = c.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1)
    }
}

@Composable
private fun MaterialPlacementDock(s: EditorUiState, vm: EditorViewModel, cb: EditorShellCallbacks, modifier: Modifier = Modifier) {
    val theme = AppUiThemePalette.activeTheme
    val c = theme.colors
    var expanded by remember { mutableStateOf(true) }
    Surface(
        modifier.pointerInput(Unit) {},
        color = Chrome,
        shape = RoundedCornerShape(theme.shapes.sheet),
        border = BorderStroke(1.dp, c.hairline),
        shadowElevation = 12.dp
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Header is always visible: collapse toggle + Cancel / Confirm
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { expanded = !expanded }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(if (expanded) "▾" else "▸", color = c.textSecondary, fontSize = 14.sp)
                    Column {
                        Text("Placement", color = c.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        s.materialName?.let { Text(it, color = c.textSecondary, fontSize = 11.sp, maxLines = 1) }
                    }
                }
                // Pick another texture without cancelling first: the pending preview stays on the canvas.
                MatIconPill("Choose another material") { vm.update { it.copy(openPopover = EditorPopover.MATERIAL) } }
                MatActionPill("Cancel", primary = false, onClick = cb.cancelMaterial)
                MatActionPill("Confirm", primary = true, onClick = cb.confirmMaterial)
            }
            if (expanded) {
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(c.hairline))
                MaterialValueRow("Scale", String.format(java.util.Locale.US, "%.2f×", s.materialScale), s.materialScale, .1f..4f, .05f) { v ->
                    vm.update { it.copy(materialScale = v) }
                    cb.updateMaterialPlacement(v, s.transformRotationDegrees, s.materialOpacity)
                }
                MaterialValueRow("Rotate", String.format(java.util.Locale.US, "%.1f°", s.transformRotationDegrees), s.transformRotationDegrees, -180f..180f, 1f) { v ->
                    vm.updateTransformRotation(v, true)
                    cb.updateMaterialPlacement(s.materialScale, vm.state.transformRotationDegrees, s.materialOpacity)
                    vm.endTransformRotation()
                }
                MaterialValueRow("Opacity", "${(s.materialOpacity * 100).toInt()}%", s.materialOpacity, 0f..1f, .01f) { v ->
                    vm.update { it.copy(materialOpacity = v) }
                    cb.updateMaterialPlacement(s.materialScale, s.transformRotationDegrees, v)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Text("Snap 0° / ±90° / 180°", color = c.textSecondary, fontSize = 12.sp)
                    Switch(checked = s.snapRotationToCardinal, onCheckedChange = vm::setSnapRotationToCardinal, modifier = Modifier.padding(start = 6.dp).then(Modifier.graphicsLayer(scaleX = 0.8f, scaleY = 0.8f)))
                    Spacer(Modifier.weight(1f))
                    MatActionPill("Reset 0°", primary = false, modifier = Modifier.height(32.dp)) { vm.resetTransformRotation(); cb.setTransformRotation(0f); cb.updateMaterialPlacement(s.materialScale, 0f, s.materialOpacity) }
                }
            }
        }
    }
}

@Composable private fun EditorPopoverContent(pop: EditorPopover, s: EditorUiState, vm: EditorViewModel, cb: EditorShellCallbacks) {
    val ibisBrushPanel = pop == EditorPopover.TOOL_PROPERTIES && s.activeTool == "brush"
    val ibisSelectionPanel = pop == EditorPopover.SELECTION
    val theme = AppUiThemePalette.activeTheme
    val matte = theme.matteLayout
    val ink = if (ibisBrushPanel || ibisSelectionPanel) Color(0xFF171717) else theme.colors.textPrimary
    val layerPanelColor = if (matte) theme.colors.panel else Color(0xFFE8E8E8)
    val layerRowColor = if (matte) theme.colors.raised else Color(0xFFE8E8E8)
    val layerSelectedColor = if (matte) theme.colors.accentContainer else Color(0xFFCCD6EE)
    val layerInk = if (matte) theme.colors.textPrimary else Color(0xFF222222)
    val layerDivider = if (matte) theme.colors.hairline else Color(0xFFBBBBBB)
    val layerToolbar = if (matte) theme.colors.rail else Color(0xFF555555)
    val layerCanvasBar = if (matte) theme.colors.raised else Color(0xFFDADADA)
    val popoverScroll = rememberScrollState()
    val screenH = LocalConfiguration.current.screenHeightDp
    val brushPanelH = (screenH * 0.72f).coerceAtMost(screenH - 200f).coerceIn(380f, 640f).dp
    Column(
        if (ibisBrushPanel) Modifier.padding(6.dp).fillMaxWidth().height(brushPanelH)
        else Modifier.padding(if (pop == EditorPopover.BACK_MENU) 8.dp else if (ibisSelectionPanel) 12.dp else 14.dp)
            .heightIn(max = if (ibisSelectionPanel) 430.dp else 520.dp)
            .verticalScroll(popoverScroll),
        verticalArrangement = Arrangement.spacedBy(if (pop == EditorPopover.BACK_MENU) 1.dp else if (ibisBrushPanel || ibisSelectionPanel) 7.dp else 10.dp)
    ) {
        val title = when(pop) { EditorPopover.VIEW->"View"; EditorPopover.SELECTION->"Selection"; EditorPopover.STABILIZER->"Stabilizer"; EditorPopover.SHAPE->"Shape"; EditorPopover.RULER->"Ruler"; EditorPopover.MATERIAL->"Material Browser"; EditorPopover.TOOL_SELECT->"Select Tool"; EditorPopover.TOOL_PROPERTIES->"Tool / Brush Properties"; EditorPopover.COLOR->"Color"; EditorPopover.LAYERS->"Layer"; EditorPopover.BACK_MENU->"Menu" }
        if (!ibisBrushPanel) Text(title, color=if (ibisSelectionPanel) Color(0xFF171717) else Color.White, fontWeight=FontWeight.SemiBold, fontSize=if (pop == EditorPopover.BACK_MENU) 15.sp else 18.sp, modifier = if (pop == EditorPopover.BACK_MENU) Modifier.padding(start = 10.dp, top = 2.dp, bottom = 2.dp) else Modifier)
        when(pop) {
            EditorPopover.VIEW -> { MenuRow("Flip Horizontal") { cb.flipHorizontal() }; MenuRow("Rotate Canvas −15°") { cb.rotateViewBy(-15f) }; MenuRow("Rotate Canvas +15°") { cb.rotateViewBy(15f) }; MenuRow("Reset Rotation (View + Layer)") { cb.resetViewRotation() }; MenuRow("Reset Zoom / Pan / Rotation") { cb.resetView() }; MenuRow("Grid  ${if(s.gridEnabled) "On" else "Off"}") { val enabled = !s.gridEnabled; vm.update { it.copy(gridEnabled=enabled) }; cb.toggleGrid(enabled) }
                WorkspaceBackgroundSelector(
                    current = s.workspaceColor,
                    onPick = { argb -> cb.setWorkspaceColor(argb) }
                ) }
            EditorPopover.SELECTION -> {
                val panelInk = Color(0xFF202020)
                val panelMuted = Color(0xFF555555)
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx -> cb.createToolPanel(pop) ?: android.view.View(ctx) },
                    modifier = Modifier.fillMaxWidth()
                )
                Divider(color = Color(0xFF999999), thickness = 1.dp)
                Text("SELECTION REFINEMENT", color = panelInk, fontWeight = FontWeight.Bold, fontSize = 12.sp)

                var expand by remember { mutableFloatStateOf(0f) }
                CompactSelectionSlider("Expand / Contract", expand, "${expand.toInt()} px", -24f..24f, panelInk) { expand = it }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IbisSelectionAction("Apply", Modifier.weight(1f)) { cb.expandSelection(expand.toInt()) }
                    IbisSelectionAction("Reset", Modifier.weight(1f), secondary = true) { expand = 0f }
                }

                var edge by remember { mutableFloatStateOf(3f) }
                CompactSelectionSlider("Edge softness", edge, "${edge.toInt()} px", 1f..12f, panelInk) { edge = it }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IbisSelectionAction("Feather", Modifier.weight(1f)) { cb.featherSelection(edge.toInt()) }
                    IbisSelectionAction("Smooth", Modifier.weight(1f)) { cb.smoothSelection(edge.toInt().coerceAtMost(6)) }
                }

                var border by remember { mutableFloatStateOf(4f) }
                CompactSelectionSlider("Border thickness", border, "${border.toInt()} px", 1f..24f, panelInk) { border = it }
                IbisSelectionAction("Create Border Selection", Modifier.fillMaxWidth()) { cb.createSelectionBorder(border.toInt()) }
            }
            EditorPopover.STABILIZER, EditorPopover.SHAPE, EditorPopover.RULER -> {
                androidx.compose.ui.viewinterop.AndroidView(factory = { ctx -> cb.createToolPanel(pop) ?: android.view.View(ctx) }, modifier = Modifier.fillMaxWidth())
            }
            EditorPopover.MATERIAL -> Unit // rendered by MaterialThumbnailStrip + MaterialPlacementDock
            EditorPopover.TOOL_SELECT -> listOf("brush","eraser","bucket","transform","magic_wand","lasso","text","smudge","blur","filter","special","frame_divider","eyedropper","canvas","settings").chunked(3).forEach { row -> Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) { row.forEach { tool -> TextButton(onClick={vm.setTool(tool);cb.setTool(tool)}) { Text(tool.replace('_',' '),color=AppUiThemePalette.textPrimary) } } } }
            EditorPopover.TOOL_PROPERTIES -> {
                if (s.activeTool == "brush") {
                    BrushSelectorPanel(s.activeColor, vm, cb, Modifier.fillMaxSize())
                } else if (s.activeTool == "eraser" || s.activeTool == "smudge" || s.activeTool == "bucket" || s.activeTool == "blur" || s.activeTool == "eyedropper" || s.activeTool == "filter" || s.activeTool == "vector_select" || s.activeTool == "vector_vertex_edit") {
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = { ctx -> cb.createToolPanel(pop) ?: android.view.View(ctx) },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text("${s.activeTool.replace('_',' ')} settings",color=AppUiThemePalette.textPrimary)
                    if (s.activeTool == "transform") {
                        Row(verticalAlignment=Alignment.CenterVertically) { Text("Rotation  ${String.format(java.util.Locale.US, "%.1f°", s.transformRotationDegrees)}",color=AppUiThemePalette.textPrimary,modifier=Modifier.weight(1f)); TextButton(onClick={ vm.resetTransformRotation(); cb.setTransformRotation(0f); cb.finishTransformRotation() }) { Text("Reset 0°", color=AppUiThemePalette.textPrimary) } }
                        CompactSelectionSlider("Rotation", s.transformRotationDegrees, String.format(java.util.Locale.US, "%.1f°", s.transformRotationDegrees), -180f..180f, AppUiThemePalette.textPrimary) { v -> vm.updateTransformRotation(v,true); cb.setTransformRotation(vm.state.transformRotationDegrees); vm.endTransformRotation(); cb.finishTransformRotation() }
                        Row(verticalAlignment=Alignment.CenterVertically) { Text("Snap to cardinal angles",color=AppUiThemePalette.textPrimary,modifier=Modifier.weight(1f)); Switch(checked=s.snapRotationToCardinal,onCheckedChange=vm::setSnapRotationToCardinal) }
                    } else {
                        var tick by remember { mutableIntStateOf(0) }
                        val sizeNow = remember(s.activeTool, tick) { cb.getToolSize() }
                        val opacityNow = remember(s.activeTool, tick) { cb.getToolOpacity() }
                        if (sizeNow == null) {
                            Text("This tool has no thickness or opacity setting.", color=AppUiThemePalette.textPrimary, fontSize=12.sp)
                        } else {
                            var size by remember(sizeNow, s.activeTool) { mutableStateOf(sizeNow.toFloat()) }
                            Text("Thickness  ${size.toInt()} px", color=AppUiThemePalette.textPrimary)
                            CompactSelectionSlider("Thickness", size, "${size.toInt()} px", 1f..cb.getToolSizeMax(), AppUiThemePalette.textPrimary) { v -> size = v; cb.setToolSize(v) }
                            if (opacityNow != null) {
                                var opacity by remember(opacityNow, s.activeTool) { mutableStateOf(opacityNow.toFloat()) }
                                Text("Opacity  ${opacity.toInt()}%", color=AppUiThemePalette.textPrimary)
                                CompactSelectionSlider("Opacity", opacity, "${opacity.toInt()}%", 1f..100f, AppUiThemePalette.textPrimary) { v -> opacity = v; cb.setToolOpacity(v.toInt()) }
                            }
                        }
                    }
                }
            }
            EditorPopover.COLOR -> IbisColorWindow(s, vm, cb)
            EditorPopover.LAYERS -> {
                val active = s.layers.firstOrNull { it.id == s.activeLayerId }
                var dragId by remember { mutableStateOf<String?>(null) }
                var dragY by remember { mutableFloatStateOf(0f) }
                var selMenu by remember { mutableStateOf(false) }
                val rowPx = with(LocalDensity.current) { 68.dp.toPx() }
                val panelHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.42f).dp.coerceIn(280.dp, 420.dp)
                Row(Modifier.fillMaxWidth().height(panelHeight), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Left: preview + layer actions
                    Column(Modifier.width(96.dp).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(if (matte) theme.colors.workspace else Color.Black)) {
                        Box(Modifier.weight(1f).fillMaxWidth().background(layerToolbar).padding(8.dp), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(3.dp))) { drawChecker(Color(0xFFF2F2F2), Color(0xFFD5D5D5), 8.dp.toPx()) }
                            val preview = remember(active?.id, s.thumbnailRevision, s.layers.size) { active?.let { a -> cb.layerThumbnail(a.id)?.asImageBitmap() } }
                            if (preview != null) Image(preview, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            PanelIcon("plus", "Add layer") { cb.addLayer() }
                            PanelIcon("duplicate", "Duplicate layer") { cb.duplicateLayer() }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            PanelIcon("merge", "Merge down") { cb.mergeDown() }
                            PanelIcon("camera", "Import photo as layer") { vm.closePopover(); cb.importImage() }
                        }
                        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            PanelIcon("clear", "Clear layer") { cb.clearLayer() }
                            PanelIcon("invert_color", "Invert layer colors") { cb.invertLayer() }
                        }
                    }
                    // Middle: selection layer + layers (top first) + background swatches — laid out like ibis Paint
                    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(layerPanelColor)) {
                        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                            Box {
                                Row(
                                    Modifier.fillMaxWidth().height(68.dp).background(if (s.selectionLayerActive) layerSelectedColor else layerRowColor)
                                        // Like ibis Paint: first tap makes it the active layer, tapping it again opens its menu.
                                        .clickable { if (s.selectionLayerActive) selMenu = true else cb.selectSelectionLayer() }.padding(5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.size(width = 48.dp, height = 58.dp).clip(RoundedCornerShape(4.dp)).border(if (s.selectionLayerActive) 2.dp else 1.dp, if (s.selectionLayerActive) theme.colors.accent else if (matte) theme.colors.hairlineStrong else Color(0xFF999999), RoundedCornerShape(4.dp))) {
                                        Canvas(Modifier.fillMaxSize()) { drawChecker(Color(0xFFFADFE8), Color.White, 8.dp.toPx()) }
                                    }
                                    // ibis: title, dotted-rectangle icon, then the status text at the right
                                    Column(Modifier.weight(1f).fillMaxHeight().padding(start = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
                                        Text("Selection Layer", color = layerInk, fontSize = 15.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        Canvas(Modifier.size(width = 22.dp, height = 15.dp)) {
                                            drawRect(layerInk, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f)))
                                        }
                                        Text(if (s.hasSelection) "Selection active" else "No Selection", Modifier.align(Alignment.End), color = layerInk, fontSize = 14.sp, maxLines = 1)
                                    }
                                }
                                DropdownMenu(selMenu, { selMenu = false }) {
                                    listOf("Show / hide overlay", "Invert selection", "Clear selection", "Selection undo", "Selection redo").forEachIndexed { i, label ->
                                        DropdownMenuItem(text = { Text(label) }, onClick = { cb.selectionAction(i); selMenu = false })
                                    }
                                }
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(layerDivider))
                            s.layers.asReversed().forEach { layer ->
                                val selected = layer.id == s.activeLayerId && !s.selectionLayerActive
                                val dragging = dragId == layer.id
                                Row(
                                    Modifier.fillMaxWidth().height(68.dp).zIndex(if (dragging) 1f else 0f).graphicsLayer { translationY = if (dragging) dragY else 0f }
                                        .background(if (selected) layerSelectedColor else layerRowColor).clickable { cb.selectLayer(layer.id) }
                                        .padding(start = if (layer.clipped) 14.dp else 5.dp, top = 5.dp, end = 4.dp, bottom = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val thumb = remember(layer.id, s.thumbnailRevision, s.layers.size) { cb.layerThumbnail(layer.id)?.asImageBitmap() }
                                    Box(Modifier.size(width = 48.dp, height = 58.dp).clip(RoundedCornerShape(4.dp)).border(if (selected) 2.dp else 1.dp, if (selected) theme.colors.accent else if (matte) theme.colors.hairlineStrong else Color(0xFFAAAAAA), RoundedCornerShape(4.dp))) {
                                        Canvas(Modifier.fillMaxSize()) { drawChecker(Color(0xFFF2F2F2), Color(0xFFD5D5D5), 7.dp.toPx()) }
                                        if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                                    }
                                    // ibis: name top-left, eye mid-left, opacity over blend mode in the middle, drag handle at the right
                                    Box(Modifier.weight(1f).fillMaxHeight().padding(start = 4.dp)) {
                                        Text(layer.name, Modifier.align(Alignment.TopStart), color = layerInk, fontSize = 16.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        Box(Modifier.align(Alignment.CenterStart).size(36.dp).clip(CircleShape).clickable { cb.layerVisibility(layer.id) }, contentAlignment = Alignment.Center) {
                                            MonoIcon(if (layer.visible) "eye" else "eye_off", Modifier.size(26.dp), 1.8.dp, AppUiThemePalette.icon)
                                        }
                                        Column(Modifier.align(Alignment.BottomCenter).padding(start = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("${(layer.opacity * 100).toInt()}%", color = layerInk, fontSize = 15.sp, maxLines = 1)
                                            Text(layer.blendMode, color = layerInk, fontSize = 15.sp, maxLines = 1, softWrap = false)
                                        }
                                    }
                                    // Drag handle: drag up/down to reorder; releases by whole rows.
                                    Box(
                                        Modifier.size(width = 28.dp, height = 54.dp).pointerInput(layer.id, rowPx) {
                                            detectDragGestures(
                                                onDragStart = { dragId = layer.id; dragY = 0f },
                                                onDrag = { change, amount -> change.consume(); dragY += amount.y },
                                                onDragEnd = {
                                                    val rows = kotlin.math.round(dragY / rowPx).toInt()
                                                    val id = layer.id
                                                    dragId = null; dragY = 0f
                                                    if (rows != 0) cb.moveLayer(id, -rows)
                                                },
                                                onDragCancel = { dragId = null; dragY = 0f }
                                            )
                                        },
                                        contentAlignment = Alignment.Center
                                    ) { MonoIcon("handle", Modifier.size(20.dp), 1.8.dp, AppUiThemePalette.textSecondary) }
                                }
                                Box(Modifier.fillMaxWidth().height(1.dp).background(layerDivider))
                            }
                        }
                        // Canvas preview controls; these never toggle or modify an artwork layer.
                        Row(Modifier.fillMaxWidth().background(layerCanvasBar).padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Canvas", color = layerInk, fontSize = 15.sp, maxLines = 1, softWrap = false)
                            Spacer(Modifier.weight(1f))
                            val sel = s.paperMode.coerceIn(0, 3)
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                (0..3).forEach { i ->
                                    Box(Modifier.size(26.dp).border(if (sel == i) 2.dp else 1.dp, if (sel == i) theme.colors.accent else if (matte) theme.colors.hairlineStrong else Color(0xFF777777)).clickable { vm.update { it.copy(paperMode = i) }; cb.setPaperMode(i) }) {
                                        when (i) {
                                            0 -> Box(Modifier.fillMaxSize().background(Color.White))
                                            1 -> Canvas(Modifier.fillMaxSize()) { drawChecker(Color.White, Color(0xFFD0D0D0), 6.dp.toPx()) }
                                            2 -> Canvas(Modifier.fillMaxSize()) { drawChecker(Color(0xFF5A5A5A), Color(0xFF3C3C3C), 6.dp.toPx()) }
                                            else -> Box(Modifier.fillMaxSize().background(Color.White)) { Canvas(Modifier.fillMaxSize()) { drawLine(Color.Black, Offset(0f, size.height), Offset(size.width, 0f), 2f) } }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Right: tool strip. With the Selection Layer active it switches to selection tools, like ibis.
                    var fxMenu by remember { mutableStateOf(false) }
                    var moreMenu by remember { mutableStateOf(false) }
                    var layerMenu by remember { mutableStateOf(false) }
                    Column(Modifier.width(46.dp).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(if (matte) theme.colors.workspace else Color.Black), verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally) {
                        if (s.selectionLayerActive) {
                            PanelIcon("deselect", "Deselect") { cb.selectionAction(2) }
                            PanelIcon("invert", "Invert selection") { cb.selectionAction(1) }
                            PanelIcon("move", "Move selection") { vm.closePopover(); cb.selectionExtra(1) }
                            PanelIcon("trash", "Clear pixels inside selection") { cb.selectionExtra(2) }
                            Box {
                                Text("FX", Modifier.clip(RoundedCornerShape(6.dp)).clickable { fxMenu = true }.padding(horizontal = 4.dp, vertical = 6.dp), color = AppUiThemePalette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                DropdownMenu(fxMenu, { fxMenu = false }) {
                                    DropdownMenuItem(text = { Text("Expand 3 px") }, onClick = { cb.expandSelection(3); fxMenu = false })
                                    DropdownMenuItem(text = { Text("Shrink 3 px") }, onClick = { cb.expandSelection(-3); fxMenu = false })
                                    DropdownMenuItem(text = { Text("Feather 5 px") }, onClick = { cb.featherSelection(5); fxMenu = false })
                                }
                            }
                            Box {
                                PanelIcon("more", "More selection options") { moreMenu = true }
                                DropdownMenu(moreMenu, { moreMenu = false }) {
                                    DropdownMenuItem(text = { Text("Select all") }, onClick = { cb.selectionExtra(0); moreMenu = false })
                                    DropdownMenuItem(text = { Text("Show / hide overlay") }, onClick = { cb.selectionAction(0); moreMenu = false })
                                    DropdownMenuItem(text = { Text("Selection undo") }, onClick = { cb.selectionAction(3); moreMenu = false })
                                    DropdownMenuItem(text = { Text("Selection redo") }, onClick = { cb.selectionAction(4); moreMenu = false })
                                }
                            }
                        } else {
                            PanelIcon("move", "Transform") { vm.closePopover(); cb.openTransformPanel() }
                            PanelIcon("flip_h", "Flip layer horizontally") { cb.flipLayer(true) }
                            PanelIcon("flip_v", "Flip layer vertically") { cb.flipLayer(false) }
                            PanelIcon("arrow_up", "Move layer up") { active?.let { cb.moveLayer(it.id, 1) } }
                            PanelIcon("arrow_down", "Move layer down") { active?.let { cb.moveLayer(it.id, -1) } }
                            PanelIcon("trash", "Delete layer") { cb.deleteLayer() }
                            Text("FX", Modifier.clip(RoundedCornerShape(6.dp)).clickable { vm.closePopover(); cb.openLayerPanel() }.padding(horizontal = 4.dp, vertical = 6.dp), color = AppUiThemePalette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            // ibis-style ⋮ : opens the layer function popup
                            Box {
                                PanelIcon("more", "More layer options") { layerMenu = true }
                                if (layerMenu) {
                                    val gapPx = with(LocalDensity.current) { 10.dp.roundToPx() }
                                    Popup(popupPositionProvider = remember(gapPx) { LayerMenuPositionProvider(gapPx) }, onDismissRequest = { layerMenu = false }, properties = PopupProperties(focusable = true)) {
                                        IbisLayerMenu(active, s.soloMode, cb) { layerMenu = false }
                                    }
                                }
                            }
                        }
                    }
                }
                // Clipping + alpha lock + blend mode
                var blendOpen by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (AppUiThemePalette.activeTheme.matteLayout) AppUiThemePalette.recessedSurface else Color.Black).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PanelIcon("clip", "Clipping", active = active?.clipped == true) { cb.toggleClipping() }
                    PanelIcon("alpha_lock", "Alpha lock", active = active?.alphaLocked == true) { cb.toggleLayerAlphaLock() }
                    Box(Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF8C8C8C)).clickable { blendOpen = true }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(blendLabel(active?.blendMode ?: "Normal"), Modifier.weight(1f), color = Color.White, fontSize = 16.sp)
                            Canvas(Modifier.size(14.dp, 9.dp)) {
                                drawLine(Color.White, Offset(0f, size.height), Offset(size.width / 2f, 0f), 2.dp.toPx(), cap = StrokeCap.Round)
                                drawLine(Color.White, Offset(size.width / 2f, 0f), Offset(size.width, size.height), 2.dp.toPx(), cap = StrokeCap.Round)
                            }
                        }
                        if (blendOpen) {
                            val gapPx = with(LocalDensity.current) { 8.dp.roundToPx() }
                            Popup(popupPositionProvider = remember(gapPx) { AboveAnchorPositionProvider(gapPx) }, onDismissRequest = { blendOpen = false }, properties = PopupProperties(focusable = true)) {
                                BlendModeSheet(current = active?.blendMode ?: "Normal", onPick = { cb.setLayerBlendMode(it); blendOpen = false }, onPickTone = { cb.setLayerScreenTone(it); blendOpen = false })
                            }
                        }
                    }
                }
                active?.let { a ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (AppUiThemePalette.activeTheme.matteLayout) AppUiThemePalette.recessedSurface else Color(0xFF3C3C3C)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        SliderRow("${(a.opacity * 100).toInt()}%", a.opacity, 0f..1f, { v -> cb.setLayerOpacity(v) }, null, true, step = 0.01f, labelColor = AppUiThemePalette.textPrimary, labelWidth = 46.dp, onStart = { cb.beginHistoryTransaction("Layer Opacity") }, onEnd = { cb.endHistoryTransaction() })
                    }
                }
            }
            EditorPopover.BACK_MENU -> {
                MenuRow("Add Photo (new layer)") { vm.closePopover(); cb.importImage() }
                MenuRow("New Canvas…") { vm.update { it.copy(openPopover = null, showNewCanvas = true) } }
                MenuRow("Save Project (.ava)") { vm.closePopover(); cb.saveProject() }
                MenuRow("Open Project (.ava)") { vm.closePopover(); cb.openProject() }
                MenuDivider()
                MenuRow("Save as PNG") { vm.closePopover(); cb.exportPng() }
                MenuRow("Transparent PNG") { vm.closePopover(); cb.exportTransparentPng() }
                MenuRow("Save as JPG") { vm.closePopover(); cb.exportJpg() }
                MenuDivider()
                MenuRow("Creative Studio Settings…") { vm.update { it.copy(openPopover = null, showIconStyle = true, showAppUiTheme = false, showNewCanvas = false) } }
                MenuRow("Back to Gallery") { vm.closePopover(); cb.backToGallery() }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawChecker(a: Color, b: Color, cell: Float) {
    var y = 0f; var r = 0
    while (y < size.height) {
        var x = 0f; var c = 0
        while (x < size.width) { drawRect(if ((r + c) % 2 == 0) a else b, Offset(x, y), androidx.compose.ui.geometry.Size(cell, cell)); x += cell; c++ }
        y += cell; r++
    }
}

private val IbisTools = listOf(
    "transform" to "Transform", "magic_wand" to "Magic Wand", "lasso" to "Lasso", "filter" to "Filter",
    "brush" to "Brush", "eraser" to "Eraser", "smudge" to "Smudge", "blur" to "Blur",
    "special" to "Special Pen", "bucket" to "Bucket", "text" to "Text", "frame_divider" to "Frame Divider",
    "vector" to "Vector", "eyedropper" to "Eyedropper", "canvas" to "Canvas", "healing" to "Healing", "clone" to "Clone", "settings" to "Settings"
)

/** Ibis-style tool menu: translucent gray bubble above the bottom bar, two columns, icon over label, pointer toward the tool button. */
@Composable private fun IbisToolPopup(selectedTool: String, anchorCenterX: Dp, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val bubble = AppUiThemePalette.popupSurface
    Column(modifier) {
        Box(Modifier.width(136.dp).heightIn(max = 420.dp).shadow(8.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(bubble)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 8.dp)) {
                IbisTools.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { (id, label) ->
                            val selected = id == selectedTool || (id == "vector" && selectedTool.startsWith("vector_"))
                            Column(
                                Modifier.weight(1f).padding(1.dp).clip(RoundedCornerShape(10.dp)).background(if (selected) Color(0x40FFFFFF) else Color.Transparent)
                                    .semantics { contentDescription = label }.clickable { onPick(id) }.padding(vertical = 5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                MonoIcon(id, Modifier.size(32.dp), 1.9.dp)
                                Text(label, color = AppUiThemePalette.textPrimary, fontSize = if (label.length > 9) 10.sp else 13.sp, maxLines = 1, softWrap = false)
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        Canvas(Modifier.padding(start = (anchorCenterX - 16.dp).coerceAtLeast(10.dp)).size(16.dp, 8.dp)) {
            val tri = Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2f, size.height); close() }
            drawPath(tri, bubble)
        }
    }
}

@Composable private fun PanelIcon(name: String, description: String, active: Boolean = false, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(if (active) Color(0x40FFFFFF) else Color.Transparent).semantics { contentDescription = description }.clickable(onClick = onClick), contentAlignment = Alignment.Center) { MonoIcon(name, Modifier.size(24.dp), 1.8.dp) }
}

@Composable private fun MenuDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).height(1.dp).background(AppUiThemePalette.activeTheme.colors.hairline))
}

@Composable private fun MenuSectionLabel(label: String) {
    Text(label, Modifier.padding(start = 10.dp, top = 6.dp, bottom = 1.dp), color = AppUiThemePalette.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
}

@Composable private fun MenuRow(label: String, onClick: () -> Unit) { Text(label, Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).clickable(onClick=onClick).padding(horizontal=10.dp, vertical=9.dp), color=AppUiThemePalette.textPrimary, fontSize=14.sp) }


private val CanvasPresets = listOf(
    "Square" to (1080 to 1080), "Portrait" to (1080 to 1350), "Story 9:16" to (1080 to 1920),
    "Landscape" to (1920 to 1080), "A4" to (2480 to 3508), "HD" to (1280 to 720),
    "Square 4K" to (4096 to 4096), "Wide 2:1" to (2048 to 1024)
)

/** Custom ibis-inspired New Canvas panel. Keeps the existing presets and creation callback. */
@Composable private fun NewCanvasDialog(hasUnsaved: Boolean, onDismiss: () -> Unit, onCreate: (Int, Int, Int) -> Unit) {
    var w by remember { mutableStateOf("1080") }
    var h by remember { mutableStateOf("1920") }
    var background by remember { mutableIntStateOf(android.graphics.Color.WHITE) }
    val wi = w.toIntOrNull(); val hi = h.toIntOrNull()
    val valid = wi != null && hi != null && wi in 64..8192 && hi in 64..8192
    val selectedPreset = CanvasPresets.firstOrNull { it.second.first == wi && it.second.second == hi }?.first
    val none = remember { MutableInteractionSource() }
    val theme = AppUiThemePalette.activeTheme
    val matte = theme.matteLayout
    val panel = theme.colors.panel
    val tile = if (matte) theme.colors.raised else Color(0xFF292929)
    val field = if (matte) theme.colors.workspace else Color(0xFF171717)
    val accent = theme.colors.accent

    Box(
        Modifier.fillMaxSize()
            .background(Color(0x99000000))
            .clickable(indication = null, interactionSource = none) { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            Modifier.padding(horizontal = 12.dp, vertical = 20.dp)
                .widthIn(max = 460.dp).fillMaxWidth()
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {},
            color = panel, shape = RoundedCornerShape(if (matte) theme.shapes.sheet else 20.dp), border = if (matte) BorderStroke(1.dp, theme.colors.hairline) else null, shadowElevation = if (matte) 0.dp else 18.dp
        ) {
            Column(
                Modifier.fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("CREATE CANVAS", color = AppUiThemePalette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                        Text("New Canvas", color = AppUiThemePalette.textPrimary, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.size(if (matte) 48.dp else 36.dp).clip(CircleShape).background(tile).clickable { onDismiss() }, contentAlignment = Alignment.Center) {
                        Text("×", color = AppUiThemePalette.textPrimary, fontSize = 24.sp)
                    }
                }

                // Live size preview and dimensions summary.
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(tile).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(Modifier.size(width = 82.dp, height = 76.dp), contentAlignment = Alignment.Center) {
                        val ratio = if (wi != null && hi != null && wi > 0 && hi > 0) wi.toFloat() / hi.toFloat() else 1f
                        val previewModifier = if (ratio >= 1f) Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(1f, 2.2f))
                            else Modifier.fillMaxHeight().aspectRatio(ratio.coerceIn(0.45f, 1f))
                        Box(previewModifier.clip(RoundedCornerShape(3.dp)).background(if (background == android.graphics.Color.TRANSPARENT) Color(0xFFE6E6E6) else Color(background)).border(1.dp, Color(0xFF888888), RoundedCornerShape(3.dp))) {
                            if (background == android.graphics.Color.TRANSPARENT) Canvas(Modifier.fillMaxSize()) {
                                val cell = 7.dp.toPx(); var y = 0f; var rowIndex = 0
                                while (y < size.height) { var x = 0f; var colIndex = 0; while (x < size.width) { if ((rowIndex + colIndex) % 2 == 0) drawRect(Color(0xFFBBBBBB), Offset(x, y), androidx.compose.ui.geometry.Size(cell, cell)); x += cell; colIndex++ }; y += cell; rowIndex++ }
                            }
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Canvas dimensions", color = AppUiThemePalette.textSecondary, fontSize = 12.sp)
                        Text(if (valid) "$wi × $hi px" else "Enter valid dimensions", color = AppUiThemePalette.textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(selectedPreset ?: "Custom size", color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("PRESETS", color = AppUiThemePalette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Spacer(Modifier.weight(1f))
                    Text("PIXELS", color = AppUiThemePalette.textSecondary, fontSize = if (matte) 12.sp else 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                }
                CanvasPresets.chunked(2).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        row.forEach { (name, size) ->
                            val picked = wi == size.first && hi == size.second
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                    .background(if (picked) accent.copy(alpha = 0.16f) else tile)
                                    .border(if (picked) 1.5.dp else 1.dp, if (picked) accent else AppUiThemePalette.popupBorder, RoundedCornerShape(12.dp))
                                    .clickable { w = size.first.toString(); h = size.second.toString() }
                                    .padding(horizontal = 11.dp, vertical = 11.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(name, Modifier.weight(1f), color = AppUiThemePalette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    if (picked) Text("✓", color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                }
                                Text("${size.first} × ${size.second}", color = AppUiThemePalette.textSecondary, fontSize = 11.sp)
                            }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                Text("CUSTOM SIZE", color = AppUiThemePalette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("WIDTH" to (w to { value: String -> w = value.filter { it.isDigit() }.take(4) }), "HEIGHT" to (h to { value: String -> h = value.filter { it.isDigit() }.take(4) })).forEachIndexed { index, item ->
                        if (index == 1) Text("×", color = AppUiThemePalette.textSecondary, fontSize = 20.sp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(item.first, color = AppUiThemePalette.textSecondary, fontSize = if (matte) 12.sp else 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(if (matte) theme.shapes.control else 10.dp)).background(field)
                                    .border(1.dp, AppUiThemePalette.popupBorder, RoundedCornerShape(if (matte) theme.shapes.control else 10.dp)).padding(horizontal = 12.dp, vertical = 12.dp).then(if (matte) Modifier.heightIn(min = 48.dp) else Modifier),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BasicTextField(item.second.first, item.second.second, singleLine = true,
                                    textStyle = TextStyle(color = AppUiThemePalette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                Text("CANVAS BACKGROUND", color = AppUiThemePalette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                val backgrounds = listOf(
                    "White" to android.graphics.Color.WHITE,
                    "Transparent" to android.graphics.Color.TRANSPARENT,
                    "Light gray" to android.graphics.Color.rgb(220, 220, 220),
                    "Dark gray" to android.graphics.Color.rgb(64, 64, 64)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    backgrounds.forEach { (name, colorValue) ->
                        val selected = background == colorValue
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                .background(tile)
                                .border(if (selected) 2.dp else 1.dp, if (selected) accent else AppUiThemePalette.popupBorder, RoundedCornerShape(10.dp))
                                .clickable { background = colorValue }
                                .padding(horizontal = 5.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(Modifier.size(26.dp).clip(RoundedCornerShape(5.dp)).background(
                                if (colorValue == android.graphics.Color.TRANSPARENT) Color(0xFFE6E6E6) else Color(colorValue)
                            ).border(1.dp, Color(0xFF888888), RoundedCornerShape(5.dp))) {
                                if (colorValue == android.graphics.Color.TRANSPARENT) Canvas(Modifier.fillMaxSize()) {
                                    val cell = 6.dp.toPx(); var y = 0f; var rowIndex = 0
                                    while (y < size.height) { var x = 0f; var colIndex = 0; while (x < size.width) { if ((rowIndex + colIndex) % 2 == 0) drawRect(Color(0xFFBBBBBB), Offset(x, y), androidx.compose.ui.geometry.Size(cell, cell)); x += cell; colIndex++ }; y += cell; rowIndex++ }
                                }
                            }
                            Text(name, color = AppUiThemePalette.textPrimary, fontSize = 10.sp, maxLines = 1)
                        }
                    }
                }
                Text("Minimum 64 px · Maximum 8192 px", color = AppUiThemePalette.textSecondary, fontSize = if (matte) 12.sp else 11.sp)
                if (!valid) Text("Enter a width and height between 64 and 8192 px.", color = Color(0xFFFF7777), fontSize = 12.sp)
                else if (hasUnsaved) Text("Creating a new canvas will replace the current document. Save your work first if needed.", color = Color(0xFFFFC86A), fontSize = 12.sp)

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(if (matte) theme.shapes.control else 12.dp)).background(tile).clickable { onDismiss() }.padding(vertical = if (matte) 16.dp else 13.dp).then(if (matte) Modifier.heightIn(min = 48.dp) else Modifier), contentAlignment = Alignment.Center) {
                        Text("Cancel", color = AppUiThemePalette.textPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    Box(Modifier.weight(1.35f).clip(RoundedCornerShape(if (matte) theme.shapes.control else 12.dp)).background(if (valid) accent else Color(0xFF777777)).clickable(enabled = valid) { onCreate(wi!!, hi!!, background) }.padding(vertical = if (matte) 16.dp else 13.dp).then(if (matte) Modifier.heightIn(min = 48.dp) else Modifier), contentAlignment = Alignment.Center) {
                        Text("Create Canvas", color = theme.colors.textPrimary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private val IconPreviewNames = listOf("brush", "eraser", "smudge", "eyedropper", "bucket", "lasso", "layers", "view")

@Composable
private fun StudioSectionTitle(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title.uppercase(), color = AppUiThemePalette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.15.sp)
        if (subtitle != null) Text(subtitle, color = AppUiThemePalette.textSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun StudioSelectionMark(selected: Boolean, accent: Color) {
    Box(Modifier.size(20.dp).clip(CircleShape).background(if (selected) accent else Color.Transparent)
        .border(1.3.dp, if (selected) accent else AppUiThemePalette.popupBorder, CircleShape), contentAlignment = Alignment.Center) {
        if (selected) Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** Compact appearance panel for icon style and workspace theme; canvas creation stays in its own workflow. */
@Composable
private fun CreativeStudioSettingsPanel(
    hasUnsaved: Boolean,
    selectedTheme: Int,
    onDismiss: () -> Unit,
    onIconStyle: (Int) -> Unit,
    onTheme: (Int) -> Unit
) {
    val active = AppUiThemePalette.activeTheme
    val accent = active.colors.accent
    val none = remember { MutableInteractionSource() }
    val themeOptions = listOf(ClassicTheme, MatteTheme, ObsidianTheme)
    val panelShape = RoundedCornerShape(active.shapes.sheet)

    Box(Modifier.fillMaxSize().background(Color(0x99000000))
        .clickable(indication = null, interactionSource = none) { onDismiss() }, contentAlignment = Alignment.Center) {
        Surface(
            Modifier.padding(horizontal = 12.dp, vertical = 14.dp).widthIn(max = 540.dp).fillMaxWidth()
                .heightIn(max = LocalConfiguration.current.screenHeightDp.dp - 28.dp)
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {},
            color = active.colors.panel, shape = panelShape,
            border = BorderStroke(1.dp, active.colors.hairline), shadowElevation = if (active.matteLayout) 0.dp else 20.dp
        ) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("CREATIVE STUDIO", color = active.colors.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.7.sp)
                        Text("Settings", color = active.colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.size(36.dp).clip(CircleShape).background(active.colors.raised).clickable { onDismiss() }, contentAlignment = Alignment.Center) {
                        Text("×", color = active.colors.textPrimary, fontSize = 23.sp)
                    }
                }

                // ICON APPEARANCE
                StudioSectionTitle("Icon style", "Preview the drawing tools in each icon language")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AvaIconStyle.names.forEachIndexed { index, name ->
                        val chosen = AvaIconStyle.style == index
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(active.shapes.control))
                            .background(if (chosen) active.colors.accentContainer.copy(alpha = 0.32f) else active.colors.raised)
                            .border(if (chosen) 1.6.dp else 1.dp, if (chosen) accent else active.colors.hairline, RoundedCornerShape(active.shapes.control))
                            .clickable { onIconStyle(index) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Text(name, color = active.colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    if (chosen) Text("ACTIVE", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                                }
                                Text(AvaIconStyle.descriptions[index], color = active.colors.textSecondary, fontSize = 10.sp)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                    IconPreviewNames.forEach { MonoIcon(it, Modifier.size(23.dp), 1.7.dp, active.colors.icon, styleOverride = index) }
                                }
                            }
                            StudioSelectionMark(chosen, accent)
                        }
                    }
                }

                AvaHairline(Modifier.fillMaxWidth())
                // THEME APPEARANCE
                StudioSectionTitle("Workspace theme", "Live color samples from each theme")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppUiTheme.names.forEachIndexed { index, name ->
                        val t = themeOptions.getOrElse(index) { ClassicTheme }
                        val chosen = selectedTheme == index
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(active.shapes.control))
                            .background(t.colors.panel).border(if (chosen) 1.7.dp else 1.dp, if (chosen) t.colors.accent else t.colors.hairline, RoundedCornerShape(active.shapes.control))
                            .clickable { onTheme(index) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(name, color = t.colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    listOf(t.colors.workspace, t.colors.rail, t.colors.panel, t.colors.raised, t.colors.accent, t.colors.textPrimary).forEach { swatch ->
                                        Box(Modifier.weight(1f).height(17.dp).clip(RoundedCornerShape(4.dp)).background(swatch).border(0.6.dp, t.colors.hairline, RoundedCornerShape(4.dp)))
                                    }
                                }
                                Text("Workspace  ·  Toolbar  ·  Panels  ·  Accent", color = t.colors.textSecondary, fontSize = 9.sp)
                            }
                            StudioSelectionMark(chosen, t.colors.accent)
                        }
                    }
                }

            }
        }
    }
}


// ── ibis-style blending mode popup ───────────────────────────────────────────

private val blendGroups: List<Pair<String?, List<LayerBlendMode>>> = listOf(
    null to listOf(LayerBlendMode.NORMAL),
    "Darken" to listOf(LayerBlendMode.DARKEN, LayerBlendMode.MULTIPLY, LayerBlendMode.COLOR_BURN),
    "Lighten" to listOf(LayerBlendMode.LIGHTEN, LayerBlendMode.SCREEN, LayerBlendMode.COLOR_DODGE, LayerBlendMode.ADD),
    "Contrast" to listOf(LayerBlendMode.OVERLAY, LayerBlendMode.SOFT_LIGHT, LayerBlendMode.HARD_LIGHT),
    "Comparative" to listOf(LayerBlendMode.DIFFERENCE),
    "Color" to listOf(LayerBlendMode.HUE, LayerBlendMode.COLOR, LayerBlendMode.LUMINOSITY)
)

/** "Color_burn" -> "Color Burn" */
private fun blendLabel(raw: String): String =
    raw.replace('_', ' ').lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { c -> c.uppercase() } }

/** Opens the popup above its anchor, right-aligned and kept inside the window. */
/** Anchors the ⋮ popup so its right edge lines up with the button and its bottom edge sits at the button, growing upward (like ibis). */
private class LayerMenuPositionProvider(private val marginPx: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(marginPx, maxX)
        // Sit fully ABOVE the ⋮ button (never over it), so the buttons underneath stay tappable and "Save as PNG" can't be hit by accident.
        val above = anchorBounds.top - popupContentSize.height - marginPx
        val y = if (above >= marginPx) above else marginPx
        return IntOffset(x, y)
    }
}

private data class MenuItemSpec(val label: String, val enabled: Boolean, val action: () -> Unit)

/** ibis Paint layer ⋮ menu: light rounded sheet, one full-width row per action, thin dividers, disabled rows greyed. */
@Composable private fun IbisLayerMenu(active: LayerItem?, solo: Boolean, cb: EditorShellCallbacks, dismiss: () -> Unit) {
    val theme = AppUiThemePalette.activeTheme
    val matte = theme.matteLayout
    val sheet = if (matte) theme.colors.panel else Color(0xFFE9E9E9)
    val ink = if (matte) theme.colors.textPrimary else Color(0xFF1E1E1E)
    val dim = if (matte) theme.colors.textPrimary.copy(alpha = 0.38f) else Color(0xFF8E8E8E)
    val divider = if (matte) theme.colors.hairline else Color(0xFFC9C9C9)
    val hasLayer = active != null
    val locked = active?.locked == true
    val rows = listOf(
        MenuItemSpec("White to Transparent (Grayscale)", hasLayer && !locked) { cb.whiteToTransparent(false) },
        MenuItemSpec("White to Transparent (Color)", hasLayer && !locked) { cb.whiteToTransparent(true) },
        MenuItemSpec("Select Opacity", hasLayer) { cb.selectLayerOpacity() },
        MenuItemSpec("Rename Layer", hasLayer) { cb.renameLayer() },
        MenuItemSpec(if (locked) "Unlock Layer" else "Lock Layer", hasLayer) { cb.toggleLayerLock() },
        MenuItemSpec(if (solo) "End Solo Mode" else "Start Solo Mode", hasLayer) { cb.toggleSoloMode() },
        MenuItemSpec("Rasterize", hasLayer && active?.rasterizable == true) { cb.rasterizeLayer() },
        MenuItemSpec("Save Layer as Transparent PNG", hasLayer) { cb.saveLayerTransparentPng() }
    )
    val width = (LocalConfiguration.current.screenWidthDp - 40).coerceAtMost(320).dp
    Column(Modifier.width(width).shadow(8.dp, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)).background(sheet)) {
        rows.forEachIndexed { i, row ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
            Text(
                row.label,
                Modifier.fillMaxWidth().heightIn(min = 46.dp)
                    .then(if (row.enabled) Modifier.clickable { dismiss(); row.action() } else Modifier)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                color = if (row.enabled) ink else dim, fontSize = 17.sp, maxLines = 1
            )
        }
    }
}

private class AboveAnchorPositionProvider(private val marginPx: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(marginPx, maxX)
        val y = (anchorBounds.top - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
        return IntOffset(x, y)
    }
}

@Composable private fun BlendModeSheet(current: String, onPick: (String) -> Unit, onPickTone: (String) -> Unit) {
    val available = remember { LayerBlendMode.availableModes().toSet() }
    val currentTone = remember(current) { ScreenTone.fromLabel(current) }
    var tab by remember(current) { mutableStateOf(if (currentTone != null) 1 else 0) }
    val ink = Color(0xFF1E1E1E)
    val tick = Color(0xFF3F7FD0)
    @Composable fun Tick(selected: Boolean) {
        Box(Modifier.width(42.dp), contentAlignment = Alignment.Center) {
            if (selected) Canvas(Modifier.size(18.dp, 13.dp)) {
                val w = 2.6.dp.toPx()
                drawLine(tick, Offset(0f, size.height * 0.55f), Offset(size.width * 0.38f, size.height), w, cap = StrokeCap.Round)
                drawLine(tick, Offset(size.width * 0.38f, size.height), Offset(size.width, 0f), w, cap = StrokeCap.Round)
            }
        }
    }
    Column(
        Modifier.width(260.dp).heightIn(max = 480.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF6B6B6B)).padding(8.dp)
    ) {
        // Blending Mode | Screen Tone switch
        Row(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).border(1.5.dp, Color(0xFF4A4A4A), RoundedCornerShape(10.dp))) {
            listOf("Blending Mode", "Screen Tone").forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .then(if (tab == i) Modifier.border(2.dp, Color(0xFF2E2E2E), RoundedCornerShape(10.dp)) else Modifier)
                        .clickable { tab = i },
                    contentAlignment = Alignment.Center
                ) { Text(label, color = ink, fontSize = 14.sp, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(Modifier.weight(1f, fill = false).clip(RoundedCornerShape(8.dp)).background(Color(0xFFE8E8E8)).verticalScroll(rememberScrollState())) {
            if (tab == 0) {
                blendGroups.forEach { group ->
                    val title = group.first
                    val shown = group.second.filter { it in available }
                    if (shown.isNotEmpty()) {
                        if (title != null) {
                            Text(title, Modifier.fillMaxWidth().background(Color(0xFF4A4A4A)).padding(horizontal = 12.dp, vertical = 6.dp), color = Color.White, fontSize = 15.sp)
                        }
                        shown.forEach { m ->
                            val name = m.name.lowercase().replaceFirstChar { c -> c.uppercase() }
                            val selected = currentTone == null && current.equals(name, ignoreCase = true)
                            Row(Modifier.fillMaxWidth().height(46.dp).clickable { onPick(name) }, verticalAlignment = Alignment.CenterVertically) {
                                Tick(selected)
                                Text(blendLabel(name), color = ink, fontSize = 18.sp)
                            }
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFD0D0D0)))
                        }
                    }
                }
            } else {
                ScreenTone.values().filter { it != ScreenTone.NONE }.forEach { t ->
                    Row(Modifier.fillMaxWidth().height(56.dp).clickable { onPickTone(t.label) }, verticalAlignment = Alignment.CenterVertically) {
                        Tick(currentTone == t)
                        ToneThumb(t)
                        Text(t.label, Modifier.padding(start = 14.dp), color = ink, fontSize = 18.sp)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFD0D0D0)))
                }
            }
        }
    }
}

/** Small preview of a tone pattern, drawn in code (no image assets). */
@Composable private fun ToneThumb(tone: ScreenTone) {
    Canvas(Modifier.size(48.dp, 36.dp).clip(RoundedCornerShape(2.dp)).background(Color.White).border(1.dp, Color(0xFFB0B0B0))) {
        val cell = (tone.size * 0.55f).coerceAtLeast(1f) * density
        when (tone.kind) {
            1 -> {
                var j = 0
                while (j * cell / 2f < size.height + cell) {
                    var x = if (j % 2 == 0) 0f else cell / 2f
                    val y = j * cell / 2f
                    while (x < size.width + cell) { drawCircle(Color.Black, cell * 0.28f, Offset(x, y)); x += cell }
                    j++
                }
            }
            2 -> {
                val rnd = kotlin.random.Random(7)
                repeat(220) { drawCircle(Color.Black, 0.8f * density, Offset(rnd.nextFloat() * size.width, rnd.nextFloat() * size.height)) }
            }
            3 -> { var y = cell / 2f; while (y < size.height + cell) { drawLine(Color.Black, Offset(0f, y), Offset(size.width, y), cell * 0.5f); y += cell } }
            else -> { var x = cell / 2f; while (x < size.width + cell) { drawLine(Color.Black, Offset(x, 0f), Offset(x, size.height), cell * 0.5f); x += cell } }
        }
    }
}
