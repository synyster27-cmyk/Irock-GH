package com.memelab.editor

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import java.io.File
import java.io.FileOutputStream
import java.io.ByteArrayOutputStream
import android.view.View
import com.memelab.editor.tools.*
import java.nio.ByteBuffer
import kotlin.math.max
import android.os.Handler
import android.os.Looper

/** Slim artwork canvas plus an independent raster selection layer. */
class MemeCanvasView(context: Context) : View(context) {
    /** Portable color library snapshot saved with this editable project. */
    var projectColorLibraryJson: String = ""
    /** Editable gradient recipes keyed by their raster layer name; persisted with the AVA document. */
    private val gradientLayerRenderSignatures = mutableMapOf<String, String>()
    private var gradientCanvasEditLayerId: String? = null
    private var gradientCanvasEditRecipe: EditableGradientLayer? = null
    private var gradientCanvasEditHandle: Int = -1 // 0 center, 1 axis/radius, 2+ color stops
    private var gradientCanvasEditChanged = false
    private var gradientCanvasEditPreview: Bitmap? = null
    private val gradientGuidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f }
    private val gradientGuideAccent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40, 145, 255); style = Paint.Style.STROKE; strokeWidth = 2.5f }
    private val gradientGuideFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    var gradientLayerDocumentsJson: String = "[]"
        set(value) { field = value; gradientLayerRenderSignatures.clear(); invalidate() }
    val activeLayerDisplayName: String get() = layers.getOrNull(activeLayerIndex)?.name ?: ""

    companion object {
        const val ROLE_LINE_ART = "line_art"
        const val ROLE_SHADING = "shading"
        const val ROLE_HINTS = "color_hints"
        const val ROLE_BASE_FILL = "base_fill"
    }

    var fillTolerancePct: Int = 20
    var fillGrowPx: Int = 2
    var fillGapRecognitionPx: Int = 0
    var fillContinuous: Boolean = false
    /** Fills every matching color region on the sampled reference, not only the tapped connected region. */
    var fillNonContiguous: Boolean = false
    var magicWandContinuous: Boolean = false
    private var wandGestureStarted = false
    private var wandVisited = BooleanArray(0)
    var fillUnderLine: Boolean = true
    var fillBoundary: String = "Color"
    var fillReference: String = "Current Layer"
    /** Auto-defaults on when the active layer has any layers above it; user changes persist. */
    private var fillReferToUpperLayerOverride: Boolean? = null
    var fillReferToUpperLayer: Boolean
        get() = fillReferToUpperLayerOverride ?: (activeLayerIndex < layers.lastIndex)
        set(value) { fillReferToUpperLayerOverride = value }
    var fillUnpaintedRecognition: Boolean = false
    private var fillGestureSample: Bitmap? = null
    private val continuousFillVisited = HashSet<Int>()
    @Volatile private var autoFillBusy = false
    var onToolStateChanged: (() -> Unit)? = null
    var activeTool: CanvasTool = CanvasTool.BRUSH
        set(value) {
            // ibis-style: while the Selection Layer is the active layer, the normal brush/eraser edit the selection mask.
            field = if (selectionLayerActive && value == CanvasTool.BRUSH) selectionToolForEraser() else value
            onToolStateChanged?.invoke(); invalidate()
        }
    /** Eyedropper source: active layer pixels or the fully rendered visible document. */
    var eyedropperSampleMode: String = "Canvas"
    /** Automatically select the topmost contributing layer after Canvas sampling. */
    var eyedropperLayerIdentificationEnabled: Boolean = true
    /** Called when Canvas sampling identifies the topmost contributing raster/image layer. */
    var onEyedropperLayerIdentified: ((Int, String) -> Unit)? = null
    /** Notifies toolbar/context consumers whenever the raster selection or clipboard changes. */
    var onSelectionStateChanged: (() -> Unit)? = null
    /** Emits the absolute active-layer rotation and gesture-active state; return the snapped angle to apply. */
    var onTransformRotationChanged: ((Float, Boolean) -> Float)? = null
    var eyedropperLongPressDelayMs: Int = 350
        set(value) { field = value.coerceIn(150, 900) }
    var eyedropperMagnifierEnabled: Boolean = true
    /** 1 = exact pixel, 3 = 3x3 mean, 5 = 5x5 mean. */
    var eyedropperAverageSize: Int = 1
        set(value) { field = if (value == 3 || value == 5) value else 1 }
    /** Allow holding the primary stylus side button while tapping to sample, then resume Brush. */
    var eyedropperStylusButtonEnabled: Boolean = true
    /** Most recent sampled colors, newest first; kept for this editing session. */
    val eyedropperColorHistory: MutableList<Int> = mutableListOf()
    private var eyedropperLongPressed = false
    private var eyedropperPointerCancelled = false
    private var eyedropperQuickFromBrush = false
    private var eyedropperDocX = 0f
    private var eyedropperDocY = 0f
    private var eyedropperScreenX = 0f
    private var eyedropperScreenY = 0f
    private val eyedropperHandler = Handler(Looper.getMainLooper())
    private val eyedropperLongPress = Runnable {
        if (activeTool in setOf(CanvasTool.EYEDROPPER, CanvasTool.BRUSH) && !eyedropperPointerCancelled) {
            if (activeTool == CanvasTool.BRUSH) {
                eyedropperQuickFromBrush = true
                strokeBitmap?.recycle(); strokeBitmap = null; path = null; brushStrokePoints.clear()
                releaseStrokeBackup(); releaseStrokeStackCache()
                alphaLockMask?.recycle(); alphaLockMask = null
                activeTool = CanvasTool.EYEDROPPER
            }
            eyedropperLongPressed = true
            if (eyedropperMagnifierEnabled) invalidate()
        }
    }
    var brushSize: Float = 36f
        set(value) { val v = value.coerceIn(1f, 300f); if (v != field) { field = v; flashSizePreview() }; invalidate() }
    /** Independent eraser radius; brushSize remains the saved brush radius. */
    var eraserSize: Float = 36f
        set(value) { val v = value.coerceIn(1f, 300f); if (v != field) { field = v; flashSizePreview() }; invalidate() }
    private val activeBrushSize: Float get() = if (eraserEnabled) eraserSize else brushSize
    var brushOpacity: Int = 100
        set(value) { field = value.coerceIn(1, 100); invalidate() }
    var brushHardness: Int = 85
        set(value) { field = value.coerceIn(0, 100); invalidate() }
    /** ibisPaint-style Fade blur controls. Off disables the dedicated blur effect. */
    var brushBlurShape: String = "Normal"
        set(value) { field = value.takeIf { it in setOf("Off", "Normal", "Solid", "Outer", "Inner") } ?: "Normal"; invalidate() }
    var brushBlurDegree: Int = 0
        set(value) { field = value.coerceIn(0, 100); invalidate() }
    var brushBlurStart: Int = 100
        set(value) { field = value.coerceIn(0, 100) }
    var brushBlurMiddle: Int = 100
        set(value) { field = value.coerceIn(0, 100) }
    var brushBlurEnd: Int = 100
        set(value) { field = value.coerceIn(0, 100) }
    var brushBlurJitter: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    // Stage 14C: stamp-shape controls. Round preserves the existing continuous brush engine.
    var brushStampShape: String = "Round"
        set(value) { field = value.takeIf { it in setOf("Round", "Square", "Diamond", "Star") } ?: "Round"; invalidate() }
    var brushStampSpacingPct: Int = 25
        set(value) { field = value.coerceIn(5, 200) }
    var brushStampAspectPct: Int = 100
        set(value) { field = value.coerceIn(25, 200) }
    var brushStampAngleDeg: Int = 0
        set(value) { field = ((value % 360) + 360) % 360 }
    // Stage 14E: randomized stamp behavior and particle density. Zero jitter preserves deterministic stamps.
    var brushPositionJitterPct: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    var brushThicknessJitterPct: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    var brushOpacityJitterPct: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    var brushAngleJitterDeg: Int = 0
        set(value) { field = value.coerceIn(0, 180) }
    var brushParticleDensityPct: Int = 100
        set(value) { field = value.coerceIn(10, 300) }
    // Stage 14F: procedural alpha texture applied to completed brush strokes.
    // Stage 26: natural-media raster finishing controls. Defaults preserve legacy brush output.
    var naturalMediaMode: String = "None"
        set(value) { field = value.takeIf { it in NaturalMediaEngine.modes } ?: "None" }
    var naturalMediaWetnessPct: Int = 65
        set(value) { field = value.coerceIn(0, 100) }
    var naturalMediaPigmentPct: Int = 75
        set(value) { field = value.coerceIn(0, 100) }
    var naturalMediaPaperGrainPct: Int = 35
        set(value) { field = value.coerceIn(0, 100) }
    var naturalMediaColorPickupPct: Int = 20
        set(value) { field = value.coerceIn(0, 100) }
    var brushTexturePattern: String = "Solid"
        set(value) { field = value.takeIf { it in BrushTextureEngine.patterns } ?: "Solid" }
    var brushTextureOpacityPct: Int = 100
        set(value) { field = value.coerceIn(0, 100) }
    var brushTextureScalePct: Int = 100
        set(value) { field = value.coerceIn(10, 400) }
    var brushTextureAngleDeg: Int = 0
        set(value) { field = ((value % 360) + 360) % 360 }
    var brushTextureMovesWithBrush: Boolean = false
    var brushTextureAntialias: Boolean = true
    var brushTextureInverted: Boolean = false
    // Stage 14B: endpoint dynamics are applied along the completed stroke path.
    var brushStartThicknessPct: Int = 100
        set(value) { field = value.coerceIn(1, 200) }
    var brushEndThicknessPct: Int = 100
        set(value) { field = value.coerceIn(1, 200) }
    var brushStartOpacityPct: Int = 100
        set(value) { field = value.coerceIn(0, 100) }
    var brushEndOpacityPct: Int = 100
        set(value) { field = value.coerceIn(0, 100) }
    var brushStartFadePct: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    var brushEndFadePct: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    /** 0 = pointed linear taper, 1 = flatter eased taper. */
    var brushFadeShape: Int = 0
    // Stage 14D: input dynamics. Defaults are zero to preserve the earlier brush feel.
    var brushPressureThicknessSensitivity: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    var brushPressureOpacitySensitivity: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    // Stage 25: stylus calibration and tilt/azimuth dynamics. Defaults preserve finger/legacy behavior.
    var stylusTiltEnabled: Boolean = false
    var stylusTiltResponsePct: Int = 75
        set(value) { field = value.coerceIn(0, 100) }
    var stylusAzimuthEnabled: Boolean = false
    var stylusPressureMinimumPct: Int = 0
        set(value) { field = value.coerceIn(0, 95) }
    var stylusPressureMaximumPct: Int = 100
        set(value) { field = value.coerceIn(stylusPressureMinimumPct + 1, 100) }
    var stylusPressureCurve: Float = 1f
        set(value) { field = value.coerceIn(.35f, 2.5f) }
    var stylusRotationEnabled: Boolean = false
    private val brushStrokeTilts = mutableListOf<Float>()
    private val brushStrokeAzimuths = mutableListOf<Float>()
    private val brushStrokeRotations = mutableListOf<Float>()
    var brushSpeedThicknessSensitivity: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    var brushSpeedOpacitySensitivity: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    var strength: Int = 60
        set(value) { field = value.coerceIn(1, 100) }
    // Independent settings for Smudge and Soften; changing one tool never alters the other.
    var smudgeSize: Float = 36f
        set(value) { val v = value.coerceIn(2f, 200f); if (v != field) { field = v; flashSizePreview() }; invalidate() }
    var smudgeStrength: Int = 60
        set(value) { field = value.coerceIn(1, 100) }
    var smudgeHardness: Int = 55
        set(value) { field = value.coerceIn(0, 100) }
    var smudgeBrushOpacity: Int = 100
        set(value) { field = value.coerceIn(1, 100) }
    var smudgeTexture: SmudgeTexture = SmudgeTexture.SOLID
    var smudgeTextureOpacity: Int = 100
        set(value) { field = value.coerceIn(0, 100) }
    var smudgeTextureScale: Int = 100
        set(value) { field = value.coerceIn(10, 400) }
    var smudgeTextureAngle: Int = 0
        set(value) { field = value.coerceIn(0, 359) }
    var smudgeTextureMovement: Boolean = false
    var smudgeTextureAntialias: Boolean = true
    var smudgeTextureInverted: Boolean = false
    var smudgePressureSensitivity: Int = 65
        set(value) { field = value.coerceIn(0, 100) }
    var smudgeSpeedSensitivity: Int = 55
        set(value) { field = value.coerceIn(0, 100) }
    var softenSize: Float = 36f
        set(value) { val v = value.coerceIn(2f, 200f); if (v != field) { field = v; flashSizePreview() }; invalidate() }
    var softenStrength: Int = 60
        set(value) { field = value.coerceIn(1, 100) }
    var softenHardness: Int = 55
        set(value) { field = value.coerceIn(0, 100) }
    var softenBrushOpacity: Int = 100
        set(value) { field = value.coerceIn(1, 100) }
    var softenShape: SoftenBrushShape = SoftenBrushShape.ROUND
    var softenBlurDegree: Int = 60
        set(value) { field = value.coerceIn(1, 100) }
    var softenStartBlur: Int = 60
        set(value) { field = value.coerceIn(0, 100) }
    var softenMiddleBlur: Int = 60
        set(value) { field = value.coerceIn(0, 100) }
    var softenEndBlur: Int = 60
        set(value) { field = value.coerceIn(0, 100) }
    var softenJitter: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    var softenTexture: SmudgeTexture = SmudgeTexture.SOLID
    var softenTextureOpacity: Int = 100
        set(value) { field = value.coerceIn(0, 100) }
    var softenTextureScale: Int = 100
        set(value) { field = value.coerceIn(10, 400) }
    var softenTextureAngle: Int = 0
        set(value) { field = value.coerceIn(0, 359) }
    var softenTextureMovement: Boolean = false
    var softenTextureAntialias: Boolean = true
    var softenTextureInverted: Boolean = false
    var softenPressureSensitivity: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    var softenSpeedSensitivity: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    private val activeToolSize: Float get() = when (activeTool) {
        CanvasTool.BRUSH -> activeBrushSize
        CanvasTool.SMUDGE -> smudgeSize
        CanvasTool.SOFTEN -> softenSize
        CanvasTool.HEALING_CLONE -> healingCloneSize
        CanvasTool.SPECIAL_LIQUIFY, CanvasTool.SPECIAL_COPY -> specialSize
        else -> brushSize
    }
    var onColorChanged: ((Int) -> Unit)? = null
    var brushColor: Int = Color.BLACK
        set(value) { field = value; onColorChanged?.invoke(value); invalidate() }
    /** Shared active color used by brush, fill, vector and text creation. */
    var activeColor: Int
        get() = brushColor
        set(value) { brushColor = value; invalidate() }
    var brushStyle: BrushStyle = BrushStyle.PEN
    /** 0 = off, 100 = strongest stroke smoothing. */
    var stabilizer: Int = 0
        set(value) { field = value.coerceIn(0, 100) }
    /** Realtime filters incoming points; After stores raw points and smooths them on pointer-up. */
    var stabilizerMethod: String = "realtime"
        set(value) { field = if (value.equals("after", true)) "after" else "realtime" }
    private val afterStrokeStabilizer = StabilizerStrokeProcessor()
    var brushPrediction: Int = 25
        set(value) { field = value.coerceIn(0, 100) }
    private val brushStabilizationEngine = com.memelab.editor.tools.BrushStabilizationEngine()
    private var stabilizedX = 0f
    private var stabilizedY = 0f
    var eraserEnabled: Boolean = false
        set(value) {
            field = value
            if (selectionLayerActive && (activeTool == CanvasTool.SELECTION_BRUSH || activeTool == CanvasTool.SELECTION_ERASER)) activeTool = selectionToolForEraser()
            onToolStateChanged?.invoke(); invalidate()
        }
    var eraserOpacity: Int = 100
        set(value) { field = value.coerceIn(1, 100) }
    var eraserHardness: Int = 100
        set(value) { field = value.coerceIn(0, 100) }
    var eraserShape: String = "Round"
    var lassoEraserScope: String = "Current Layer"
    /** Soft edge radius in document pixels for Special Pen lasso operations. */
    var specialLassoFeatherPx: Int = 0
        set(value) { field = value.coerceIn(0, 40) }
    var specialLassoFillOpacityPct: Int = 100
        set(value) { field = value.coerceIn(1, 100) }
    var specialLassoAntialias: Boolean = true
    var onColorPicked: ((Int) -> Unit)? = null
    /** One-shot eyedropper returns to the tool active before sampling. */
    var eyedropperReturnTool: CanvasTool? = null
    var eyedropperReturnEraserEnabled: Boolean? = null
    private var gestureStartX = 0f
    private var rulerStrokeAnchor: PointF? = null
    private var gestureStartY = 0f
    private var lassoPoints = mutableListOf<PointF>()
    private var polygonLastTapTime = 0L
    private var polygonLastTapPoint = PointF()
    var magneticLassoRadiusPx: Int = 12
        set(value) { field = value.coerceIn(2, 40) }
    var selectByColorTolerancePct: Int = 18
        set(value) { field = value.coerceIn(0, 100) }

    // Stage 21 rulers are self-contained and do not depend on the optional legacy ruler UI classes.
    var stage21RulerMode: String = "Off"
        set(value) { field = value; invalidate() }
    var stage21RulerAngleDegrees: Float = 0f
        set(value) { field = value.coerceIn(-180f, 180f); invalidate() }
    var stage21RadialCount: Int = 8
        set(value) { field = value.coerceIn(2, 24); invalidate() }
    var stage21RulerCenterX: Float = 0f
    var stage21RulerCenterY: Float = 0f
    // Stage 27: configurable multi-axis and multi-vanishing-point drawing guides.
    var stage27SymmetryAxes: Int = 4
        set(value) { field = value.coerceIn(2, 12); invalidate() }
    var stage27GuideEditMode: Boolean = false
        set(value) { field = value; stage27DraggingGuide = false; invalidate() }
    var stage27VanishingPoints: MutableList<PointF> = mutableListOf()
    private var stage27ActiveVanishingPoint = -1
    private var stage27DraggingGuide = false
    private var vectorShape = "Rectangle"
    private val vectorPenPoints = mutableListOf<PointF>()
    /** Shared toolbar configuration; null keeps legacy Vector Tools behavior unchanged. */
    var shapeToolState: ShapeToolState? = null
        set(value) { field = value; invalidate() }
    /** Optional toolbar ruler configuration shared with the guide overlay. */
    var rulerState: RulerState? = null
        set(value) {
            field = value
            value?.let { state ->
                val w = artwork?.width ?: 0
                val h = artwork?.height ?: 0
                state.ensureLayout(w, h)
            }
            invalidate()
        }
    private var shapeGestureActive = false
    /** True while a finished shape outline is being replayed through the brush ('Draw Line by Brush'). */
    private var shapeBrushReplay = false
    private var shapeGestureStart = PointF()
    private var shapeGestureCurrent = PointF()
    private val shapeGesturePoints = mutableListOf<PointF>()
    private var shapeLastSignificantMoveTime = 0L
    private var shapePreviewResolvedName: String? = null
    private val shapeRecognitionHandler = Handler(Looper.getMainLooper())
    private val shapeRecognitionRunnable = Runnable {
        val config = shapeToolState
        if (shapeGestureActive && config != null && config.smartShapeEnabled && config.activeShape == "OFF") {
            val holdMs = (android.os.SystemClock.uptimeMillis() - shapeLastSignificantMoveTime).coerceAtLeast(0L)
            shapePreviewResolvedName = ShapeGeometryEngine.detectSmartShape(shapeGesturePoints, config.smartShapeConfig, holdMs)
            invalidate()
        }
    }
    var specialMode: String = "Liquify · Drag"
    var specialStrength: Int = 50
        set(value) { field = value.coerceIn(1, 100) }
    var specialSize: Float = 72f
        set(value) { val v = value.coerceIn(5f, 300f); if (v != field) { field = v; flashSizePreview() }; invalidate() }
    var specialHardness: Int = 35
        set(value) { field = value.coerceIn(0, 100); invalidate() }
    var specialCopyZoom: Float = 1f
        set(value) { field = value.coerceIn(0.25f, 4f); invalidate() }
    var specialCopyAngleJitter: Int = 0
        set(value) { field = value.coerceIn(0, 180); invalidate() }
    private var specialCopySnapshot: Bitmap? = null
    private var copySource: PointF? = null
    private var copyTargetStart: PointF? = null
    private var copyLastStamp: PointF? = null
    private var copyMoveSourceCleared = false
    var copyGuideVisible = true
        set(value) { field=value; invalidate() }
    private var specialPath: Path? = null
    var gradationOpacity: Int = 100
        set(value) { field = value.coerceIn(1, 100); invalidate() }
    var gradationReverse: Boolean = false
        set(value) { field = value; invalidate() }
    private var gradationStart: PointF? = null
    private var gradationEnd: PointF? = null

    // Gesture-based transform mode (ibis Paint-style: drag body, corner to scale, top handle to rotate).
    private var transformMode = false
    var showTransformFrame: Boolean = true
        set(value) { field = value; invalidate() }
    private enum class TransformGesture { NONE, MOVE, SCALE_X, SCALE_Y, SCALE_BOTH, ROTATE, PIVOT }
    private var transformActiveHandle = -1
    private var transformPivot = PointF()
    private var transformSessionStartPivot = PointF()
    private var transformStartPivot = PointF()
    private var transformStartPointerAngle = 0f
    private var transformUndoCheckpointed = false
    private var transformGesture = TransformGesture.NONE
    private var transformStartX = 0f
    private var transformStartY = 0f
    private var transformStartMatrix = Matrix()
    private var transformSessionStartMatrix = Matrix()
    private var transformStartDistance = 1f
    private var transformStartAngle = 0f
    private var transformCenter = PointF()
    private var transformOriginalBounds = RectF()
    // Four-corner perspective transform state (source rectangle mapped to editable destination quad).
    private var perspectiveMode = false
    private var perspectiveSourceBounds = RectF()
    private var perspectiveQuad = FloatArray(8)
    private var perspectiveStartQuad = FloatArray(8)
    private var perspectiveStartMatrix = Matrix()
    private var perspectiveActiveCorner = -1
    private var perspectiveGrabDx = 0f
    private var perspectiveGrabDy = 0f
    private var meshGrabDx = 0f
    private var meshGrabDy = 0f
    private val transformFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(55, 145, 255); style = Paint.Style.STROKE; strokeWidth = 2f }
    private val transformHandlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val transformHandleBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(45, 135, 245); style = Paint.Style.STROKE; strokeWidth = 2.5f }

    private var artwork: Bitmap? = null
    val layers: MutableList<CanvasElement> = mutableListOf()
    /** Editable vector document, kept separate from raster artwork layers. */
    val vectorDocument: VectorDocument = VectorDocument()
    val selectedVectorIds: LinkedHashSet<String> = linkedSetOf()
    var vectorMultiSelect: Boolean = false
    var vectorVertexEdit: Boolean = false
    /** ibisPaint-like vector handle behavior: SMOOTH, NORMAL, or ANGULAR. */
    var vectorHandleMode: String = "SMOOTH"
    var vectorEraserMode: String = "Entire Line"
    var vectorEraserSize: Float = 18f
    private var vectorDragStartX = 0f
    private var vectorDragStartY = 0f
    private var vectorDragCheckpointed = false
    private var vectorEraseCheckpointed = false
    private var vectorDragLastX = 0f
    private var vectorDragLastY = 0f
    private var vectorActiveVertex: Pair<String, Int>? = null
    var selectedVectorNodeIndex: Int? = null
        private set
    /** Active Bézier control handle: object id, command index, handle kind (1=quad, 2=cubic-1, 3=cubic-2). */
    private var vectorActiveHandle: Triple<String, Int, Int>? = null
    /** Null means legacy flat-stack rendering. Stage 3A can install a hierarchical tree while
     * keeping the flattened leaf list as the compatibility surface for existing tools. */
    var layerTreeModel: LayerTree? = null
        private set
    var activeLayerIndex: Int = 0
        private set
    private val activeBitmap: Bitmap? get() = (layers.getOrNull(activeLayerIndex) as? PaintLayer)?.bitmap
        ?: (layers.getOrNull(activeLayerIndex) as? ImageLayer)?.bitmap
    private var materialPreviewLayer: ImageLayer? = null
    private var materialPreviewPreviousActiveIndex: Int = 0
    /** Current document pixel dimensions used by procedural material rendering. */
    val documentWidth: Int get() = artwork?.width ?: layers.firstOrNull()?.let { if (it is PaintLayer) it.bitmap.width else (it as ImageLayer).bitmap.width } ?: width.coerceAtLeast(1)
    val documentHeight: Int get() = artwork?.height ?: layers.firstOrNull()?.let { if (it is PaintLayer) it.bitmap.height else (it as ImageLayer).bitmap.height } ?: height.coerceAtLeast(1)

    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    /** Smooth bitmap sampling when enabled; nearest-neighbor when disabled. */
    var zoomInterpolationEnabled: Boolean = true
        set(value) { field=value; bitmapPaint.isFilterBitmap=value; TransformRenderOptions.filterBitmap=value; invalidate() }
    // During active two-finger navigation, use nearest-neighbor sampling for the
    // transient preview. Restore the user's selected interpolation immediately when
    // the gesture ends; this does not alter stored pixels or export quality.
    private val viewportPreviewFilteringEnabled: Boolean
        get() = zoomInterpolationEnabled && !navActive

    fun documentWidth(): Int = artwork?.width ?: 0
    fun documentHeight(): Int = artwork?.height ?: 0
    fun viewportScale(): Float = canvasScale()
    fun viewportOffsetX(): Float = canvasOffsetX()
    fun viewportOffsetY(): Float = canvasOffsetY()
    private val brushPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.5f }
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(95, 35, 135, 255); style = Paint.Style.FILL }
    private val boundaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.5f; pathEffect = DashPathEffect(floatArrayOf(7f, 5f), 0f) }
    private var path: Path? = null
    private val brushStrokePoints = mutableListOf<PointF>()
    private val brushStrokePressures = mutableListOf<Float>()
    private val brushStrokeSpeeds = mutableListOf<Float>()
    private var brushStrokeInProgress = false
    /** Index of the last stroke point that existed before the current MOVE event (used for the live dirty rect). */
    private var brushMovePointStart = 0
    private var strokeBitmap: Bitmap? = null
    private var alphaLockMask: Bitmap? = null
    private var stroker: PixelStroker? = null
    var healingCloneMode: String = "Clone"
    var healingCloneSize: Float = 48f
        set(value) { val v = value.coerceIn(2f, 300f); if (v != field) { field = v; flashSizePreview() } }
    var healingCloneStrength: Int = 100
    var healingCloneFeather: Int = 65
    private var healingCloneSource: PointF? = null
    private var healingCloneDestination: PointF? = null
    private var healingCloneSnapshot: Bitmap? = null
    fun resetHealingCloneSource() {
        healingCloneSource = null
        healingCloneDestination = null
        healingCloneSnapshot?.takeIf { !it.isRecycled }?.recycle()
        healingCloneSnapshot = null
        invalidate()
    }
    private var lastX = 0f; private var lastY = 0f
    /** While a size slider is being dragged, a live brush-size ring is shown at the centre of the screen. */
    private var sizePreviewUntil = 0L
    private fun flashSizePreview() {
        sizePreviewUntil = android.os.SystemClock.uptimeMillis() + 1300L
        invalidate()
        postInvalidateDelayed(1350L)
    }
    /** Visible brush cursor for touch strokes and hovering stylus/mouse pointers. */
    private var brushCursorVisible = false
    private var lastTouchEventTime = 0L
    // Raw brush-input cursor/time are separate from the stabilized render path so batched Android samples retain correct velocity.
    private var lastBrushInputX = 0f
    private var lastBrushInputY = 0f
    private var lastBrushInputTime = 0L
    private var filteredFingerPressure = 1f
    // Stage 16A: smooth finger speed using elapsed sample time, not event count.
    private val fingerSpeedFilter = com.memelab.editor.tools.FingerSpeedFilter()
    private var brushStrokeUsesFingerInput = true
    /** Notifies toolbar controls whenever the unified document history changes. */
    var onHistoryChanged: ((canUndo: Boolean, canRedo: Boolean) -> Unit)? = null
    var onHistoryDetailsChanged: ((undoDescription: String?, redoDescription: String?) -> Unit)? = null
    val canUndo: Boolean get() = layerUndoStack.isNotEmpty()
    val canRedo: Boolean get() = layerRedoStack.isNotEmpty()
    private fun publishHistoryState() {
        onHistoryChanged?.invoke(canUndo, canRedo)
        onHistoryDetailsChanged?.invoke(undoDescription, redoDescription)
    }
    // Full layer-stack snapshots make structural operations (especially Merge Down) undoable.
    /** Before-pixels of one rectangle of one raster layer; a cheap history step for single-layer strokes. */
    /** A changed rectangle stored as PNG when that is smaller, otherwise as its raw bitmap. */
    private class PixelDelta(
        val layerId: String,
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int,
        val pixels: Bitmap? = null,
        val compressedPixels: ByteArray? = null
    )
    private data class LayerStackSnapshot(
        val layers: MutableList<CanvasElement>,
        val activeIndex: Int,
        val tree: LayerTree?,
        val vectors: VectorDocument,
        val label: String,
        val selectionMask: Bitmap?,
        val hasSelection: Boolean,
        val selectionMode: SelectionMode,
        val gradientDocumentsJson: String,
        val delta: PixelDelta? = null
    )
    private val layerUndoStack = ArrayDeque<LayerStackSnapshot>()
    private val layerRedoStack = ArrayDeque<LayerStackSnapshot>()
    private var historyTransactionOpen = false
    private var historyTransactionLabel = "Edit"
    private var historyTransactionCheckpointAttempted = false
    val undoDescription: String? get() = layerUndoStack.lastOrNull()?.label
    val redoDescription: String? get() = layerRedoStack.lastOrNull()?.label

    /** Groups continuous UI edits (for example an opacity slider drag) into one undo step. */
    fun beginHistoryTransaction(label: String) {
        if (historyTransactionOpen) return
        historyTransactionOpen = true
        historyTransactionLabel = label
        historyTransactionCheckpointAttempted = false
    }
    fun endHistoryTransaction() {
        if (!historyTransactionOpen) return
        historyTransactionOpen = false
        historyTransactionCheckpointAttempted = false
        publishHistoryState()
    }
    private fun checkpointFor(label: String): Boolean = soloSuspended { checkpointForImpl(label) }
    private fun checkpointForImpl(label: String): Boolean {
        if (historyTransactionOpen) {
            if (historyTransactionCheckpointAttempted) return false
            historyTransactionCheckpointAttempted = true
            val saved = checkpointLayerStack(layerUndoStack, historyTransactionLabel.ifBlank { label })
            clearLayerSnapshots(layerRedoStack)
            return saved
        }
        val saved = checkpointLayerStack(layerUndoStack, label)
        clearLayerSnapshots(layerRedoStack)
        return saved
    }

    // Selection is deliberately not a CanvasElement and is never exported as artwork.
    private var selectionMask: Bitmap? = null // ALPHA_8, one coverage value per canvas pixel
    private var selectionCanvas: Canvas? = null
    private var selectionEditing = false
    private var selectionErase = false
    private var selectionOverlayVisible = true
    private var selectionRestriction = false
    private var hasSelection = false
    var selectionMode: SelectionMode = SelectionMode.SET
        private set
    private val selectionUndo = ArrayDeque<ByteArray>()
    // Stage 8B: floating selection is cut from the active layer during preview and
    // composited back only when the user confirms the transform.
    private var selectionTransformMode = false
    private var selectionTransformCheckpointed = false
    private var floatingSelection: Bitmap? = null
    private var selectionTransformOriginal: Bitmap? = null
    private var selectionMaskOriginal: Bitmap? = null
    private var selectionClipboardPixels: Bitmap? = null
    private var selectionClipboardMask: Bitmap? = null
    private var selectionTransformEraseSource = true
    private var selectionTransformMatrix = Matrix()
    private var selectionGestureStartMatrix = Matrix()
    private var selectionGestureStartMid = PointF()
    private var selectionGestureStartDistance = 1f
    private var selectionGestureStartAngle = 0f
    private var selectionGestureStartX = 0f
    private var selectionGestureStartY = 0f
    private val selectionFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(45, 145, 255); style = Paint.Style.STROKE; strokeWidth = 2f; pathEffect = DashPathEffect(floatArrayOf(8f, 5f), 0f) }
    // Draw the translucent selection tint directly from the ALPHA_8 mask. Creating a
    // document-sized ARGB bitmap on every onDraw() caused repeated ~34 MiB allocations
    // for a 3000x3000 canvas while the selection overlay was visible.
    private val selectionOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = PorterDuffColorFilter(Color.argb(105, 35, 135, 255), PorterDuff.Mode.SRC_IN)
        isFilterBitmap = false
    }
    private val selectionRedo = ArrayDeque<ByteArray>()
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    private fun fitScale(): Float {
        val b = artwork ?: return 1f
        return minOf(width.toFloat() / b.width.coerceAtLeast(1), height.toFloat() / b.height.coerceAtLeast(1))
    }
    private fun canvasScale(): Float = fitScale() * viewZoom
    private fun canvasOffsetX(): Float = artwork?.let { (width - it.width * canvasScale()) / 2f + viewPanX } ?: 0f
    private fun canvasOffsetY(): Float = artwork?.let { (height - it.height * canvasScale()) / 2f + viewPanY } ?: 0f

    /** View-only rotation. Artwork pixels and layer transforms are never modified. */
    private var viewRotationDegrees = 0f
    val viewportRotation: Float get() = viewRotationDegrees

    private fun rotateScreenPoint(x: Float, y: Float, degrees: Float): PointF {
        val cx = width / 2f; val cy = height / 2f
        val r = Math.toRadians(degrees.toDouble())
        val dx = x - cx; val dy = y - cy
        val c = kotlin.math.cos(r).toFloat(); val sn = kotlin.math.sin(r).toFloat()
        return PointF(cx + dx*c - dy*sn, cy + dx*sn + dy*c)
    }

    private fun screenToDocument(x: Float, y: Float): PointF {
        val unrotated = rotateScreenPoint(x, y, -viewRotationDegrees)
        val scale = canvasScale().coerceAtLeast(0.0001f)
        return PointF((unrotated.x - canvasOffsetX()) / scale, (unrotated.y - canvasOffsetY()) / scale)
    }

    private fun documentToScreen(x: Float, y: Float): PointF {
        return rotateScreenPoint(canvasOffsetX() + x * canvasScale(), canvasOffsetY() + y * canvasScale(), viewRotationDegrees)
    }

    /**
     * Invalidates only the screen-space bounds affected by a live brush segment.
     * Android's draw canvas is clipped to this dirty rectangle, so cached layer-stack
     * draw commands do not rasterize the entire view for ordinary non-symmetry strokes.
     * Symmetry/ruler copies can appear far from the source segment; those retain a full
     * invalidation to avoid leaving stale mirrored pixels on screen.
     */
    private fun invalidateBrushSegment(x0: Float, y0: Float, x1: Float, y1: Float) {
        val activeSymmetry = rulerState?.activeSymmetry
        val hasSymmetryCopies =
            (activeSymmetry != null && activeSymmetry != "OFF") ||
            stage21RulerMode in setOf("Symmetry", "Radial", "Multi-axis Symmetry")
        if (hasSymmetryCopies) {
            invalidate()
            return
        }
        val pad = activeBrushSize.coerceAtLeast(1f) * 3f + 20f
        val left = minOf(x0, x1) - pad
        val top = minOf(y0, y1) - pad
        val right = maxOf(x0, x1) + pad
        val bottom = maxOf(y0, y1) + pad
        val corners = arrayOf(
            documentToScreen(left, top), documentToScreen(right, top),
            documentToScreen(right, bottom), documentToScreen(left, bottom)
        )
        val screenLeft = corners.minOf { it.x }.toInt().coerceAtLeast(0)
        val screenTop = corners.minOf { it.y }.toInt().coerceAtLeast(0)
        val screenRight = corners.maxOf { it.x }.toInt().coerceAtMost(width)
        val screenBottom = corners.maxOf { it.y }.toInt().coerceAtMost(height)
        if (screenRight > screenLeft && screenBottom > screenTop) {
            invalidate(screenLeft, screenTop, screenRight, screenBottom)
        }
    }

    var onViewportRotationChanged: ((Float, Boolean) -> Unit)? = null

    fun rotateViewportBy(degrees: Float) {
        viewRotationDegrees = CanvasAngleMath.normalizeDegrees(viewRotationDegrees + degrees)
        onViewportRotationChanged?.invoke(viewRotationDegrees, false)
        onViewportChanged?.invoke(); invalidate()
    }

    fun resetViewportRotation() {
        viewRotationDegrees = 0f
        onViewportRotationChanged?.invoke(0f, false)
        onViewportChanged?.invoke(); invalidate()
    }

    // ---- Viewport: pinch zoom, two-finger pan, two-finger tap = undo, three-finger tap = redo ----
    private var viewZoom = 1f
    private var viewPanX = 0f
    private var viewPanY = 0f
    // Reused document-space viewport quad; avoids four PointF and array allocations per frame.
    private val visibleViewportPolygon = FloatArray(8)
    var onViewportChanged: (() -> Unit)? = null
    /** Fired when the initial transparent document layer is created lazily once the view has a size. */
    var onLayersInitialized: (() -> Unit)? = null
    /** Fired when the canvas itself adds/removes a layer (e.g. a shape needing a fresh layer) so the layer panel can refresh. */
    var onLayerStackChanged: (() -> Unit)? = null
    private var navActive = false
    private var navSynthetic = false
    private var navTapCandidate = false
    private var navPeakPointers = 0
    private var navStartTime = 0L
    private var navStartMidX = 0f
    private var navStartMidY = 0f
    private var navStartDist = 1f
    private var navLastMidX = 0f
    private var navLastMidY = 0f
    private var navLastDist = 1f
    private var navLastAngle = 0f
    private var navStartAngle = 0f
    private var navRotationChanged = false
    private var brushUndoPushed = false

    val viewportZoom: Float get() = viewZoom

    fun resetViewport() {
        viewZoom = 1f; viewPanX = 0f; viewPanY = 0f; viewRotationDegrees = 0f
        navRotationChanged = false
        onViewportRotationChanged?.invoke(0f, false)
        onViewportChanged?.invoke(); invalidate()
    }

    /**
     * The view was resized/moved (editor toolbars shown or hidden) from [oldW]x[oldH] by ([dxScreen], [dyScreen]) on screen.
     * Adjusts zoom/pan so the artwork keeps exactly the same size, position and rotation on screen.
     */
    fun keepViewAcrossResize(oldW: Int, oldH: Int, dxScreen: Float, dyScreen: Float) {
        val b = artwork ?: return
        if (width <= 0 || height <= 0 || oldW <= 0 || oldH <= 0) return
        val oldFit = minOf(oldW.toFloat() / b.width.coerceAtLeast(1), oldH.toFloat() / b.height.coerceAtLeast(1))
        val newFit = fitScale().coerceAtLeast(0.0001f)
        viewZoom = viewZoom * oldFit / newFit
        val r = Math.toRadians(viewRotationDegrees.toDouble())
        val c = kotlin.math.cos(r).toFloat(); val sn = kotlin.math.sin(r).toFloat()
        // Artwork centre offset from the view centre, as it appears on screen (pan rotated about the view centre).
        val rx = viewPanX * c - viewPanY * sn
        val ry = viewPanX * sn + viewPanY * c
        val tx = rx + (oldW - width) / 2f - dxScreen
        val ty = ry + (oldH - height) / 2f - dyScreen
        viewPanX = tx * c + ty * sn
        viewPanY = -tx * sn + ty * c
        clampViewport()
        onViewportChanged?.invoke(); invalidate()
    }

    private fun clampViewport() {
        val doc = artwork ?: return
        val s = canvasScale()
        val keep = 96f
        val maxX = (width + doc.width * s) / 2f - keep
        val maxY = (height + doc.height * s) / 2f - keep
        viewPanX = viewPanX.coerceIn(-maxX, maxX)
        viewPanY = viewPanY.coerceIn(-maxY, maxY)
    }

    private fun navMetrics(event: MotionEvent, out: FloatArray) {
        var sx = 0f; var sy = 0f
        val n = event.pointerCount
        for (i in 0 until n) { sx += event.getX(i); sy += event.getY(i) }
        val mx = sx / n; val my = sy / n
        var d = 0f
        for (i in 0 until n) d += kotlin.math.hypot(event.getX(i) - mx, event.getY(i) - my)
        out[0] = mx; out[1] = my; out[2] = (d / n * 2f).coerceAtLeast(1f)
    }

    private val navTmp = FloatArray(3)

    /** Discards an unfinished brush stroke, or ends another tool's gesture cleanly, when a second finger lands. */
    private fun abortGestureForNavigation(event: MotionEvent) {
        eyedropperHandler.removeCallbacks(eyedropperLongPress)
        if (activeTool == CanvasTool.BRUSH && brushStrokeInProgress) {
            path = null
            brushStrokePoints.clear(); brushStrokePressures.clear(); brushStrokeSpeeds.clear(); brushStrokeTilts.clear(); brushStrokeAzimuths.clear(); brushStrokeRotations.clear()
            fingerSpeedFilter.reset()
            strokeBitmap?.takeUnless { it.isRecycled }?.recycle(); strokeBitmap = null
            brushStrokeInProgress = false
            releaseStrokeBackup(); releaseStrokeStackCache()
            alphaLockMask?.takeUnless { it.isRecycled }?.recycle(); alphaLockMask = null
            if (brushUndoPushed) {
                layerUndoStack.removeLastOrNull()?.let(::disposeLayerSnapshot)
                publishHistoryState()
            }
            brushUndoPushed = false
            invalidate()
        } else {
            // Other tools finish their gesture normally so no state is left half-open.
            val up = MotionEvent.obtain(event.downTime, event.eventTime, MotionEvent.ACTION_UP, event.getX(0), event.getY(0), 0)
            navSynthetic = true
            try { onTouchEvent(up) } finally { navSynthetic = false; up.recycle() }
        }
    }

    private fun handleViewportGesture(event: MotionEvent): Boolean {
        if (navSynthetic || selectionTransformMode || artwork == null) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { navActive = false; navTapCandidate = false; return false }
            MotionEvent.ACTION_POINTER_DOWN -> {
                // A stylus or palm contact must never start navigation.
                if ((0 until event.pointerCount).any { event.getToolType(it) != MotionEvent.TOOL_TYPE_FINGER }) return navActive
                if (!navActive) {
                    abortGestureForNavigation(event)
                    navActive = true; navTapCandidate = true; navStartTime = event.eventTime; navPeakPointers = event.pointerCount
                    navRotationChanged = false
                    navMetrics(event, navTmp)
                    navStartMidX = navTmp[0]; navStartMidY = navTmp[1]; navStartDist = navTmp[2]
                    navStartAngle = if (event.pointerCount >= 2) Math.toDegrees(kotlin.math.atan2((event.getY(1)-event.getY(0)).toDouble(), (event.getX(1)-event.getX(0)).toDouble())).toFloat() else 0f
                } else {
                    navPeakPointers = maxOf(navPeakPointers, event.pointerCount)
                    navMetrics(event, navTmp)
                }
                navLastMidX = navTmp[0]; navLastMidY = navTmp[1]; navLastDist = navTmp[2]
                navLastAngle = if (event.pointerCount >= 2) Math.toDegrees(kotlin.math.atan2((event.getY(1)-event.getY(0)).toDouble(), (event.getX(1)-event.getX(0)).toDouble())).toFloat() else 0f
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!navActive) return false
                if (event.pointerCount >= 2) {
                    navMetrics(event, navTmp)
                    val doc = artwork ?: return false
                    // Keep the artwork point beneath the gesture midpoint anchored while
                    // zooming, rotating and panning the viewport together.
                    val anchor = screenToDocument(navLastMidX, navLastMidY)
                    val factor = navTmp[2] / navLastDist
                    viewZoom = (viewZoom * factor).coerceIn(0.5f, 32f)
                    if (event.pointerCount == 2) {
                        val angle = Math.toDegrees(kotlin.math.atan2((event.getY(1)-event.getY(0)).toDouble(), (event.getX(1)-event.getX(0)).toDouble())).toFloat()
                        val rotationDelta = CanvasAngleMath.normalizeDegrees(angle - navLastAngle)
                        if (kotlin.math.abs(rotationDelta) > 0.01f) {
                            viewRotationDegrees = CanvasAngleMath.normalizeDegrees(viewRotationDegrees + rotationDelta)
                            navRotationChanged = true
                            onViewportRotationChanged?.invoke(viewRotationDegrees, true)
                        }
                        navLastAngle = angle
                    }
                    val projected = documentToScreen(anchor.x, anchor.y)
                    val errX = navTmp[0] - projected.x; val errY = navTmp[1] - projected.y
                    val r = Math.toRadians((-viewRotationDegrees).toDouble())
                    val c = kotlin.math.cos(r).toFloat(); val sn = kotlin.math.sin(r).toFloat()
                    viewPanX += errX*c - errY*sn
                    viewPanY += errX*sn + errY*c
                    clampViewport()
                    if (navTapCandidate) {
                        val travel = kotlin.math.hypot(navTmp[0] - navStartMidX, navTmp[1] - navStartMidY)
                        val spread = kotlin.math.abs(navTmp[2] - navStartDist) / navStartDist
                        if (travel > 28f || spread > 0.15f) navTapCandidate = false
                    }
                    navLastMidX = navTmp[0]; navLastMidY = navTmp[1]; navLastDist = navTmp[2]
                    onViewportChanged?.invoke(); invalidate()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (!navActive) return false
                if (event.pointerCount - 1 < 2 && navRotationChanged) {
                    onViewportRotationChanged?.invoke(viewRotationDegrees, false)
                    navRotationChanged = false
                }
                if (event.pointerCount - 1 >= 2) {
                    // Re-anchor on the fingers that remain so the view does not jump.
                    var sx = 0f; var sy = 0f; var n = 0
                    for (i in 0 until event.pointerCount) if (i != event.actionIndex) { sx += event.getX(i); sy += event.getY(i); n++ }
                    val mx = sx / n; val my = sy / n
                    var d = 0f
                    for (i in 0 until event.pointerCount) if (i != event.actionIndex) d += kotlin.math.hypot(event.getX(i) - mx, event.getY(i) - my)
                    navLastMidX = mx; navLastMidY = my; navLastDist = (d / n * 2f).coerceAtLeast(1f)
                    val remaining = (0 until event.pointerCount).filter { it != event.actionIndex }
                    if (remaining.size >= 2) {
                        val a = remaining[0]; val b = remaining[1]
                        navLastAngle = Math.toDegrees(kotlin.math.atan2((event.getY(b)-event.getY(a)).toDouble(), (event.getX(b)-event.getX(a)).toDouble())).toFloat()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!navActive) return false
                val quick = event.eventTime - navStartTime < 320L
                if (event.actionMasked == MotionEvent.ACTION_UP && navTapCandidate && quick) {
                    if (navPeakPointers >= 3) redo() else undo()
                } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                    // Gentle cardinal snapping makes straightening the canvas easy.
                    val nearest = (kotlin.math.round(viewRotationDegrees / 90f) * 90f)
                    if (kotlin.math.abs(CanvasAngleMath.normalizeDegrees(viewRotationDegrees - nearest)) <= 2.5f) viewRotationDegrees = CanvasAngleMath.normalizeDegrees(nearest)
                    onViewportChanged?.invoke(); invalidate()
                }
                if (navRotationChanged) onViewportRotationChanged?.invoke(viewRotationDegrees, false)
                navRotationChanged = false
                navActive = false; navTapCandidate = false
                invalidate() // restore the selected high-quality interpolation after navigation
                return true
            }
        }
        return navActive
    }


    /** Starts a fresh document at the chosen pixel dimensions. */
    @Suppress("UNUSED_PARAMETER")
    fun createNewCanvas(canvasWidth: Int, canvasHeight: Int, background: Int = Color.TRANSPARENT) {
        // Do not recycle a layer bitmap while Smudge/Soften still has queued writes to it.
        drainStrokeWorker()
        stroker?.dispose(); stroker = null
        viewZoom = 1f; viewPanX = 0f; viewPanY = 0f; viewRotationDegrees = 0f
        val w = canvasWidth.coerceIn(64, 8192); val h = canvasHeight.coerceIn(64, 8192)
        historyTransactionOpen = false
        historyTransactionCheckpointAttempted = false
        releaseStrokeBackup(); releaseStrokeStackCache()
        clearLayerSnapshots(layerUndoStack); clearLayerSnapshots(layerRedoStack)
        layers.forEach { layer -> when (layer) { is PaintLayer -> if (!layer.bitmap.isRecycled) layer.bitmap.recycle(); is ImageLayer -> if (!layer.bitmap.isRecycled) layer.bitmap.recycle() } }
        layers.clear(); layerTreeModel = null
        // The document bounds are represented by a normal transparent first layer,
        // not an opaque paper/background artwork layer. Canvas preview is drawn separately.
        artwork = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.TRANSPARENT) }
        artwork?.let { layers.add(PaintLayer("Layer 1", it)) } ?: return
        activeLayerIndex = 0
        if (background == Color.TRANSPARENT) {
            // Show transparent documents on a clean white editing matte, like a paper workspace.
            // This is view-only; no white pixels or background layer are added to the document.
            paperMode = 0
            canvasPaperPreviewColor = null
        } else {
            paperMode = 0
            canvasPaperPreviewColor = background
        }
        selectionMask?.takeUnless { it.isRecycled }?.recycle(); selectionMask = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        selectionMask?.let { selectionCanvas = Canvas(it) }; hasSelection = false
        selectionUndo.clear(); selectionRedo.clear(); invalidate(); onSelectionStateChanged?.invoke(); publishHistoryState()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Do not create an implicit full-viewport document. Until the user creates or
        // opens an artboard, this View stays transparent so the independent workspace
        // background supplied by the Compose shell remains visible.
        if (w <= 0 || h <= 0 || artwork == null) return
        ensureSelectionMask()
    }

    private fun ensureSelectionMask() {
        val w = width; val h = height
        if (w <= 0 || h <= 0) return
        if (selectionMask?.let { !it.isRecycled && it.width == w && it.height == h } == true) return
        selectionMask?.takeUnless { it.isRecycled }?.recycle()
        selectionMask = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        selectionMask?.let { selectionCanvas = Canvas(it) }; hasSelection = false
    }

    private fun snapshotSelection(): ByteArray {
        ensureSelectionMask(); val b = selectionMask ?: return ByteArray(0)
        val buffer = ByteBuffer.allocate(b.rowBytes * b.height); b.copyPixelsToBuffer(buffer); return buffer.array()
    }
    private fun saveSelectionUndo() { selectionUndo.addLast(snapshotSelection()); while (selectionUndo.size > 30) selectionUndo.removeFirst(); selectionRedo.clear() }
    private fun restoreSelection(bytes: ByteArray) {
        ensureSelectionMask(); val b = selectionMask ?: return
        if (bytes.size == b.rowBytes * b.height) { b.copyPixelsFromBuffer(ByteBuffer.wrap(bytes)); refreshSelectionState(); invalidate() }
    }
    fun undoSelection() { if (selectionUndo.isNotEmpty()) { selectionRedo.addLast(snapshotSelection()); restoreSelection(selectionUndo.removeLast()) } }
    fun redoSelection() { if (selectionRedo.isNotEmpty()) { selectionUndo.addLast(snapshotSelection()); restoreSelection(selectionRedo.removeLast()) } }
    private fun refreshSelectionState() {
        val b = selectionMask ?: return
        // Scan one row at a time. A full-document ByteBuffer here needlessly duplicates
        // the selection mask and is particularly costly on low-memory phones.
        val row = IntArray(b.width)
        var found = false
        loop@ for (y in 0 until b.height) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            for (x in row.indices) {
                if (((row[x] ushr 24) and 255) > 0 || (row[x] and 255) > 0) {
                    found = true
                    break@loop
                }
            }
        }
        hasSelection = found
        onSelectionStateChanged?.invoke()
    }
    /** True when the Selection Layer row (not a paint layer) is the active layer in the Layer panel. */
    var selectionLayerActive = false
        private set
    fun isSelectionLayerActive() = selectionLayerActive
    private fun selectionToolForEraser() = if (eraserEnabled) CanvasTool.SELECTION_ERASER else CanvasTool.SELECTION_BRUSH
    /** Makes the Selection Layer the active layer (like tapping it in ibis Paint) or hands control back to the paint layer. */
    fun setSelectionLayerActive(enabled: Boolean) {
        if (selectionLayerActive == enabled) return
        selectionLayerActive = enabled
        selectionEditing = enabled
        selectionErase = false
        if (enabled) {
            if (activeTool == CanvasTool.BRUSH || activeTool == CanvasTool.SELECTION_BRUSH || activeTool == CanvasTool.SELECTION_ERASER) activeTool = selectionToolForEraser()
        } else if (activeTool == CanvasTool.SELECTION_BRUSH || activeTool == CanvasTool.SELECTION_ERASER) {
            activeTool = CanvasTool.BRUSH
        }
        onToolStateChanged?.invoke(); onSelectionStateChanged?.invoke(); invalidate()
    }
    fun setSelectionEditing(enabled: Boolean) { selectionEditing = enabled; if (enabled) { activeTool = CanvasTool.SELECTION_BRUSH }; invalidate() }
    fun isSelectionEditing() = selectionEditing
    fun setSelectionEraseMode(enabled: Boolean) { selectionErase = enabled; activeTool = if (enabled) CanvasTool.SELECTION_ERASER else CanvasTool.SELECTION_BRUSH; selectionEditing = true; invalidate() }
    fun setSelectionOverlayVisible(visible: Boolean) { selectionOverlayVisible = visible; invalidate() }

    /** Canvas-only preview: 0 = white paper, 1 = light checker, 2 = dark checker, 3 = transparent/workspace.
     * White is a display-only matte; document pixels and transparent exports remain unchanged. */
    var paperMode: Int = 0
        set(value) { field = value.coerceIn(0, 3); canvasPaperPreviewColor = null; invalidate() }
    /** Optional canvas preview tint. This is display-only and is never rendered into exports. */
    private var canvasPaperPreviewColor: Int? = null
    private var paperCheckerBitmap: Bitmap? = null
    private var paperCheckerKey = -1
    private val paperCheckerPaint = Paint()
    private val paperFramePath = Path()
    private val paperFrameCorners = FloatArray(8)
    private val paperFrameMatrix = Matrix()
    private val paperFrameShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
        val density = resources.displayMetrics.density
        setShadowLayer(14f * density, 0f, 3f * density, 0x66000000)
    }
    private val paperFrameEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFB8B8B8.toInt()
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density.coerceAtLeast(1f)
    }
    private fun drawPaperChecker(target: Canvas, w: Int, h: Int) {
        if (paperMode !in 1..2) return
        val cell = (w / 40).coerceAtLeast(8)
        val key = paperMode * 100000 + cell
        if (paperCheckerBitmap == null || paperCheckerKey != key) {
            val dark = paperMode == 2
            val a = if (dark) Color.rgb(90, 90, 90) else Color.WHITE
            val b = if (dark) Color.rgb(60, 60, 60) else Color.rgb(208, 208, 208)
            val bmp = Bitmap.createBitmap(cell * 2, cell * 2, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp); val paint = Paint()
            paint.color = a; c.drawRect(0f, 0f, cell * 2f, cell * 2f, paint)
            paint.color = b; c.drawRect(cell.toFloat(), 0f, cell * 2f, cell.toFloat(), paint); c.drawRect(0f, cell.toFloat(), cell.toFloat(), cell * 2f, paint)
            paperCheckerBitmap = bmp; paperCheckerKey = key
            paperCheckerPaint.shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
        target.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paperCheckerPaint)
    }
    fun setSelectionMode(mode: SelectionMode) { selectionMode = mode; invalidate() }
    fun getSelectionModeLabel(): String = when (selectionMode) {
        SelectionMode.SET -> "Set"
        SelectionMode.ADD -> "Add"
        SelectionMode.SUBTRACT -> "Subtract"
    }

    /** Applies a newly generated selection mask using the active Set/Add/Subtract mode. */
    private fun compositeSelection(source: Bitmap) {
        ensureSelectionMask()
        val target = selectionMask ?: return
        saveSelectionUndo()
        val mode = when (selectionMode) {
            SelectionMode.SET -> PorterDuff.Mode.SRC
            SelectionMode.ADD -> PorterDuff.Mode.SRC_OVER
            SelectionMode.SUBTRACT -> PorterDuff.Mode.DST_OUT
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(mode)
        }
        Canvas(target).drawBitmap(source, 0f, 0f, paint)
        paint.xfermode = null
        refreshSelectionState()
        invalidate()
    }

    private fun compositeSelectionPath(path: Path) {
        ensureSelectionMask()
        val target = selectionMask ?: return
        saveSelectionUndo()
        if (selectionMode == SelectionMode.SET) target.eraseColor(Color.TRANSPARENT)
        val mode = when (selectionMode) {
            SelectionMode.SET, SelectionMode.ADD -> PorterDuff.Mode.SRC_OVER
            SelectionMode.SUBTRACT -> PorterDuff.Mode.DST_OUT
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            xfermode = PorterDuffXfermode(mode)
        }
        Canvas(target).drawPath(path, paint)
        paint.xfermode = null
        refreshSelectionState()
        invalidate()
    }
    fun setSelectionRestrictionEnabled(enabled: Boolean) { selectionRestriction = enabled; invalidate() }
    fun isSelectionRestrictionEnabled() = selectionRestriction
    fun hasActiveSelection() = hasSelection
    /** Returns an independent 0..255 coverage map for the current selection, or null when none exists. */
    fun activeSelectionCoverage(): ByteArray? {
        if (!hasSelection) return null
        val mask = selectionMask ?: return null
        val values = IntArray(mask.width * mask.height)
        mask.getPixels(values, 0, mask.width, 0, 0, mask.width, mask.height)
        return ByteArray(values.size) { i ->
            val value = values[i]
            (((value ushr 24) and 255).takeIf { it != 0 } ?: (value and 255)).coerceIn(0, 255).toByte()
        }
    }
    fun hasSelectionClipboardContent(): Boolean = selectionClipboardPixels?.let { !it.isRecycled } == true && selectionClipboardMask?.let { !it.isRecycled } == true
    /** Selection Area toolbar hook: clear only the mask, leaving artwork untouched. */
    fun clearSelection() = clearSelectionLayer()
    fun clearSelectionLayer() { if (hasSelection) saveSelectionUndo(); selectionMask?.eraseColor(Color.TRANSPARENT); hasSelection = false; invalidate(); onSelectionStateChanged?.invoke() }
    fun saveSelectionMask(file: File): Boolean {
        return try {
            ensureSelectionMask(); val b = selectionMask ?: return false
            FileOutputStream(file).use { out -> b.compress(Bitmap.CompressFormat.PNG, 100, out) }; true
        } catch (error: Exception) { AvaDiagnostics.record("SelectionMask", "Could not save or load selection mask", error); false }
    }
    fun loadSelectionMask(file: File): Boolean {
        return try {
            if (!file.exists()) return false
            val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return false
            ensureSelectionMask(); val target = selectionMask ?: run { decoded.recycle(); return false }
            target.eraseColor(Color.TRANSPARENT); Canvas(target).drawBitmap(decoded, null, Rect(0, 0, target.width, target.height), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            decoded.recycle(); selectionUndo.clear(); selectionRedo.clear(); refreshSelectionState(); invalidate(); true
        } catch (error: Exception) { AvaDiagnostics.record("SelectionMask", "Could not save or load selection mask", error); false }
    }
    /** Selects the visible (non-transparent) pixels on the active raster layer. */
    fun selectOpaquePixelsFromActiveLayer(): Boolean {
        val bitmap = activeBitmap ?: return false
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false
        ensureSelectionMask()
        val mask = selectionMask ?: return false
        if (mask.isRecycled || mask.width <= 0 || mask.height <= 0) return false

        // Never allocate a full-canvas pixel array here. On a 3000 x 3000 image the
        // previous implementation allocated two 36 MB IntArrays before taking the
        // selection undo snapshot. Process rows and map dimensions safely instead.
        val sourceWidth = bitmap.width
        val sourceHeight = bitmap.height
        val targetWidth = mask.width
        val targetHeight = mask.height
        val sourceRow = IntArray(sourceWidth)
        val targetRow = IntArray(targetWidth)
        var found = false

        // First pass: determine whether there is anything to select without changing
        // the existing selection if the active layer is fully transparent.
        for (y in 0 until targetHeight) {
            val sourceY = ((y.toLong() * sourceHeight) / targetHeight).toInt().coerceIn(0, sourceHeight - 1)
            bitmap.getPixels(sourceRow, 0, sourceWidth, 0, sourceY, sourceWidth, 1)
            for (x in 0 until targetWidth) {
                val sourceX = ((x.toLong() * sourceWidth) / targetWidth).toInt().coerceIn(0, sourceWidth - 1)
                if (((sourceRow[sourceX] ushr 24) and 255) > 0) {
                    found = true
                    break
                }
            }
            if (found) break
        }
        if (!found) return false

        saveSelectionUndo()
        // Second pass: stream alpha coverage directly into the existing mask.
        for (y in 0 until targetHeight) {
            val sourceY = ((y.toLong() * sourceHeight) / targetHeight).toInt().coerceIn(0, sourceHeight - 1)
            bitmap.getPixels(sourceRow, 0, sourceWidth, 0, sourceY, sourceWidth, 1)
            for (x in 0 until targetWidth) {
                val sourceX = ((x.toLong() * sourceWidth) / targetWidth).toInt().coerceIn(0, sourceWidth - 1)
                val alpha = (sourceRow[sourceX] ushr 24) and 255
                targetRow[x] = Color.argb(alpha, 255, 255, 255)
            }
            mask.setPixels(targetRow, 0, targetWidth, 0, y, targetWidth, 1)
        }
        hasSelection = true
        onSelectionStateChanged?.invoke()
        invalidate()
        return true
    }

    /** Selection Area toolbar hook: invert the current raster mask. */
    fun invertSelection() = invertSelectionLayer()
    fun invertSelectionLayer() {
        ensureSelectionMask(); val b = selectionMask ?: return; saveSelectionUndo()
        val bytes = snapshotSelection(); for (i in bytes.indices) bytes[i] = (255 - (bytes[i].toInt() and 255)).toByte()
        b.copyPixelsFromBuffer(ByteBuffer.wrap(bytes)); refreshSelectionState(); invalidate()
    }
    fun selectAll() {
        ensureSelectionMask(); val b = selectionMask ?: return; saveSelectionUndo()
        b.eraseColor(Color.WHITE); refreshSelectionState(); invalidate()
    }
    fun deselectAll() = clearSelectionLayer()
    /** Positive values grow the mask; negative values contract it. Values are document pixels. */
    fun adjustSelectionBounds(px: Int) {
        if (px == 0 || !hasSelection) return
        modifySelection(expand = px > 0, radius = kotlin.math.abs(px).coerceIn(1, 24))
    }
    fun modifySelection(expand: Boolean, radius: Int = 3) {
        ensureSelectionMask(); val b = selectionMask ?: return; if (!hasSelection) return
        saveSelectionUndo()
        val w = b.width; val h = b.height; val src = IntArray(w * h); b.getPixels(src, 0, w, 0, 0, w, h)
        val out = IntArray(src.size); val r = radius.coerceIn(1, 24)
        for (y in 0 until h) for (x in 0 until w) {
            var v = if (expand) 0 else 255
            loop@ for (dy in -r..r) for (dx in -r..r) {
                if (dx * dx + dy * dy > r * r) continue
                val xx = x + dx; val yy = y + dy
                val a = if (xx in 0 until w && yy in 0 until h) (src[yy * w + xx] ushr 24) and 255 else 0
                if (expand) v = max(v, a) else v = kotlin.math.min(v, a)
                if ((expand && v == 255) || (!expand && v == 0)) break@loop
            }
            out[y * w + x] = Color.argb(v, 255, 255, 255)
        }
        b.setPixels(out, 0, w, 0, 0, w, h); refreshSelectionState(); invalidate()
    }
    fun featherSelection(radius: Int = 5) {
        ensureSelectionMask(); val b = selectionMask ?: return; if (!hasSelection) return
        saveSelectionUndo()
        val w = b.width; val h = b.height; val src = IntArray(w * h); b.getPixels(src, 0, w, 0, 0, w, h)
        val temp = IntArray(src.size); val out = IntArray(src.size); val r = radius.coerceIn(1, 20)
        for (y in 0 until h) for (x in 0 until w) { var sum = 0; var n = 0; for (dx in -r..r) { val xx=x+dx; if(xx in 0 until w){sum += (src[y*w+xx] ushr 24) and 255; n++} }; temp[y*w+x]=Color.argb(sum/n,255,255,255) }
        for (y in 0 until h) for (x in 0 until w) { var sum=0; var n=0; for(dy in -r..r){val yy=y+dy;if(yy in 0 until h){sum += (temp[yy*w+x] ushr 24) and 255;n++}}; out[y*w+x]=Color.argb(sum/n,255,255,255) }
        b.setPixels(out,0,w,0,0,w,h); refreshSelectionState(); invalidate()
    }

    /** Replaces the current selection with a soft-edged border band around its boundary. */
    fun createSelectionBorder(width: Int = 4) {
        ensureSelectionMask(); val b = selectionMask ?: return
        if (!hasSelection) return
        saveSelectionUndo()
        val w = b.width; val h = b.height
        val src = IntArray(w * h); b.getPixels(src, 0, w, 0, 0, w, h)
        val radius = width.coerceIn(1, 32)
        val out = IntArray(src.size)
        for (y in 0 until h) for (x in 0 until w) {
            var outer = 0
            var inner = 255
            for (dy in -radius..radius) for (dx in -radius..radius) {
                if (dx * dx + dy * dy > radius * radius) continue
                val xx = x + dx; val yy = y + dy
                val alpha = if (xx in 0 until w && yy in 0 until h) (src[yy * w + xx] ushr 24) and 255 else 0
                outer = max(outer, alpha)
                inner = kotlin.math.min(inner, alpha)
            }
            val band = (outer - inner).coerceIn(0, 255)
            out[y * w + x] = Color.argb(band, 255, 255, 255)
        }
        b.setPixels(out, 0, w, 0, 0, w, h)
        refreshSelectionState(); invalidate()
    }

    /** Smooths jagged selection edges with a small separable box blur. */
    fun smoothSelection(radius: Int = 2) = featherSelection(radius.coerceIn(1, 6))
    /** Selection Area toolbar hook: erase selected pixels from the active layer. */
    fun removeSelectedArea() = clearArtworkInsideSelection()
    fun clearArtworkInsideSelection() {
        val bitmap = activeBitmap ?: return; if (!hasSelection) return
        saveUndo("Cut Selection"); val mask = selectionMask ?: return; val p = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
        Canvas(bitmap).drawBitmap(mask, 0f, 0f, p); p.xfermode = null; invalidate()
    }

    /** Starts direct manipulation of the selected procedural gradient layer on the canvas. */
    fun beginGradientCanvasEditing(): Boolean {
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        val docs = runCatching { org.json.JSONArray(gradientLayerDocumentsJson) }.getOrNull() ?: return false
        val json = (0 until docs.length()).mapNotNull { docs.optJSONObject(it) }.firstOrNull {
            it.optString("layerId") == layer.stableId || (it.optString("layerId").isBlank() && it.optString("name") == layer.name)
        } ?: return false
        val recipe = runCatching { EditableGradientLayer.fromJson(json) }.getOrNull() ?: return false
        gradientCanvasEditLayerId = layer.stableId
        gradientCanvasEditRecipe = recipe.copy(layerId = layer.stableId).normalized()
        gradientCanvasEditHandle = -1
        gradientCanvasEditChanged = false
        invalidate()
        return true
    }

    fun isGradientCanvasEditing(): Boolean = gradientCanvasEditLayerId != null

    /** Commits the last direct-manipulation gesture and exits canvas gradient editing. */
    fun finishGradientCanvasEditing(commit: Boolean = true) {
        val id = gradientCanvasEditLayerId
        val recipe = gradientCanvasEditRecipe
        if (commit && id != null && recipe != null && gradientCanvasEditChanged) updateProceduralGradientLayer(id, recipe)
        gradientCanvasEditPreview?.takeUnless { it.isRecycled }?.recycle()
        gradientCanvasEditPreview = null
        gradientCanvasEditLayerId = null
        gradientCanvasEditRecipe = null
        gradientCanvasEditHandle = -1
        gradientCanvasEditChanged = false
        invalidate()
    }

    private fun gradientHandlePoints(recipe: EditableGradientLayer): List<PointF> {
        val w = artwork?.width?.toFloat()?.coerceAtLeast(1f) ?: 1f
        val h = artwork?.height?.toFloat()?.coerceAtLeast(1f) ?: 1f
        val cx = (recipe.centerX + recipe.offsetX) * w
        val cy = (recipe.centerY + recipe.offsetY) * h
        val angle = Math.toRadians((recipe.angleDegrees + recipe.rotationDegrees).toDouble())
        val dx = kotlin.math.cos(angle).toFloat(); val dy = kotlin.math.sin(angle).toFloat()
        val denom = (kotlin.math.sqrt((w*dx)*(w*dx) + (h*dy)*(h*dy)) * recipe.scale).coerceAtLeast(1f)
        val points = mutableListOf(PointF(cx, cy))
        when (recipe.type) {
            ProfessionalFillEngine.GradientType.LINEAR -> points.add(PointF(cx + dx * denom * .25f, cy + dy * denom * .25f))
            ProfessionalFillEngine.GradientType.RADIAL -> points.add(PointF(cx + recipe.radius * recipe.scale * max(w,h), cy))
            ProfessionalFillEngine.GradientType.CONICAL -> points.add(PointF(cx + dx * max(w,h) * .32f, cy + dy * max(w,h) * .32f))
        }
        if (recipe.type == ProfessionalFillEngine.GradientType.LINEAR) {
            val positions = recipe.normalized().stopPositions
            positions.forEach { t -> points.add(PointF(cx + dx * denom * (t - .5f), cy + dy * denom * (t - .5f))) }
        }
        layers.firstOrNull { it.stableId == gradientCanvasEditLayerId }?.let { layer ->
            val mapped = FloatArray(points.size * 2)
            points.forEachIndexed { i, point -> mapped[i*2] = point.x; mapped[i*2+1] = point.y }
            layer.transform.mapPoints(mapped)
            points.indices.forEach { i -> points[i].set(mapped[i*2], mapped[i*2+1]) }
        }
        return points
    }

    private fun renderGradientCanvasPreview() {
        val recipe = gradientCanvasEditRecipe ?: return
        val w = artwork?.width ?: return; val h = artwork?.height ?: return
        val next = runCatching { recipe.render(w,h) }.getOrNull() ?: return
        gradientCanvasEditPreview?.takeUnless { it.isRecycled }?.recycle()
        gradientCanvasEditPreview = next
    }

    private fun drawGradientCanvasHandles(canvas: Canvas) {
        val recipe = gradientCanvasEditRecipe ?: return
        val points = gradientHandlePoints(recipe)
        if (points.size < 2) return
        if (recipe.type == ProfessionalFillEngine.GradientType.LINEAR && points.size >= 4)
            canvas.drawLine(points[2].x, points[2].y, points.last().x, points.last().y, gradientGuidePaint)
        else canvas.drawLine(points[0].x, points[0].y, points[1].x, points[1].y, gradientGuidePaint)
        points.forEachIndexed { index, point ->
            val radius = if (index < 2) 9f else 7f
            canvas.drawCircle(point.x, point.y, radius, gradientGuideFill)
            canvas.drawCircle(point.x, point.y, radius, if (index == gradientCanvasEditHandle) gradientGuideAccent else gradientGuidePaint)
            if (index >= 2) {
                val colorIndex = index - 2
                recipe.colors.getOrNull(colorIndex)?.let { color ->
                    val swatch = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
                    canvas.drawCircle(point.x, point.y, 4f, swatch)
                }
            }
        }
    }

    private fun handleGradientCanvasEdit(event: MotionEvent, docX: Float, docY: Float): Boolean {
        val recipe = gradientCanvasEditRecipe ?: return false
        val points = gradientHandlePoints(recipe)
        val layer = layers.firstOrNull { it.stableId == gradientCanvasEditLayerId }
        val inverse = Matrix()
        val hasInverse = layer?.transform?.invert(inverse) == true
        val local = floatArrayOf(docX, docY)
        if (hasInverse) inverse.mapPoints(local)
        val localX = local[0]; val localY = local[1]
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val threshold = 28f / canvasScale().coerceAtLeast(.05f)
                val nearest = points.indices.minByOrNull { i ->
                    val p = points[i]; val dx = p.x-docX; val dy = p.y-docY; dx*dx+dy*dy
                } ?: -1
                if (nearest < 0 || run { val p=points[nearest]; kotlin.math.hypot((p.x-docX).toDouble(),(p.y-docY).toDouble()) > threshold }) return true
                gradientCanvasEditHandle = nearest
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val handle = gradientCanvasEditHandle
                if (handle < 0) return true
                val w = artwork?.width?.toFloat()?.coerceAtLeast(1f) ?: 1f
                val h = artwork?.height?.toFloat()?.coerceAtLeast(1f) ?: 1f
                val cx = (recipe.centerX + recipe.offsetX) * w
                val cy = (recipe.centerY + recipe.offsetY) * h
                var updated = recipe
                when (handle) {
                    0 -> updated = recipe.copy(centerX = (localX / w - recipe.offsetX).coerceIn(-1f,2f), centerY = (localY / h - recipe.offsetY).coerceIn(-1f,2f))
                    1 -> when (recipe.type) {
                        ProfessionalFillEngine.GradientType.LINEAR, ProfessionalFillEngine.GradientType.CONICAL -> {
                            val deg = Math.toDegrees(kotlin.math.atan2((localY-cy).toDouble(),(localX-cx).toDouble())).toFloat()
                            updated = recipe.copy(angleDegrees = ((deg - recipe.rotationDegrees + 360f) % 360f))
                        }
                        ProfessionalFillEngine.GradientType.RADIAL -> updated = recipe.copy(radius = (kotlin.math.hypot((localX-cx).toDouble(),(localY-cy).toDouble()).toFloat() / (max(w,h)*recipe.scale).coerceAtLeast(1f)).coerceIn(.01f,1.5f))
                    }
                    else -> if (recipe.type == ProfessionalFillEngine.GradientType.LINEAR) {
                        val angle = Math.toRadians((recipe.angleDegrees + recipe.rotationDegrees).toDouble())
                        val dx = kotlin.math.cos(angle).toFloat(); val dy = kotlin.math.sin(angle).toFloat()
                        val denom = (kotlin.math.sqrt((w*dx)*(w*dx)+(h*dy)*(h*dy))*recipe.scale).coerceAtLeast(1f)
                        val t = (((localX-cx)*dx+(localY-cy)*dy)/denom + .5f).coerceIn(0f,1f)
                        val index = handle - 2
                        val positions = recipe.normalized().stopPositions.toMutableList()
                        val low = if (index > 0) positions[index-1] + .005f else 0f
                        val high = if (index < positions.lastIndex) positions[index+1] - .005f else 1f
                        if (index in positions.indices) { positions[index] = t.coerceIn(low.coerceAtMost(high), high.coerceAtLeast(low)); updated = recipe.copy(stopPositions = positions) }
                    }
                }
                gradientCanvasEditRecipe = updated.normalized()
                gradientCanvasEditChanged = true
                renderGradientCanvasPreview()
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (gradientCanvasEditChanged) {
                    val id = gradientCanvasEditLayerId
                    val latest = gradientCanvasEditRecipe
                    if (id != null && latest != null) updateProceduralGradientLayer(id, latest)
                    gradientCanvasEditChanged = false
                    gradientCanvasEditPreview?.takeUnless { it.isRecycled }?.recycle(); gradientCanvasEditPreview = null
                }
                gradientCanvasEditHandle = -1
                invalidate(); performClick(); return true
            }
        }
        return true
    }

    /**
     * Gradient recipes are the source of truth. Raster bitmaps on layer objects are disposable render
     * caches so the existing layer tree, transforms, blending, export and thumbnail paths keep working.
     * Rebuild a cache after project load or whenever its recipe/dimensions change.
     */
    private fun ensureProceduralGradientLayerCaches(docWidth: Int, docHeight: Int) {
        val docs = runCatching { org.json.JSONArray(gradientLayerDocumentsJson) }.getOrNull() ?: return
        if (docs.length() == 0) return
        for (i in 0 until docs.length()) {
            val json = docs.optJSONObject(i) ?: continue
            val recipe = runCatching { EditableGradientLayer.fromJson(json) }.getOrNull() ?: continue
            val layer = layers.firstOrNull { candidate ->
                (recipe.layerId.isNotBlank() && candidate.stableId == recipe.layerId) ||
                    (recipe.layerId.isBlank() && candidate.name == recipe.name)
            } ?: continue
            val bitmap = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }
            val key = layer.stableId
            val signature = recipe.toJson().toString() + "|${docWidth}x${docHeight}"
            if (gradientLayerRenderSignatures[key] == signature && bitmap.width == docWidth && bitmap.height == docHeight) continue
            val rendered = runCatching { recipe.render(docWidth, docHeight) }.getOrNull() ?: continue
            when (layer) {
                is PaintLayer -> { val old = layer.bitmap; layer.bitmap = rendered; if (old !== rendered && !old.isRecycled) old.recycle() }
                is ImageLayer -> { val old = layer.bitmap; layer.bitmap = rendered; if (old !== rendered && !old.isRecycled) old.recycle(); layer.bounds.set(0f, 0f, docWidth.toFloat(), docHeight.toFloat()) }
            }
            gradientLayerRenderSignatures[key] = signature
        }
    }

    /** Updates an editable recipe and its disposable render cache without flattening it into a filter. */
    fun updateProceduralGradientLayer(layerId: String, recipe: EditableGradientLayer): Boolean {
        val layer = layers.firstOrNull { it.stableId == layerId } ?: return false
        val width = when (layer) { is PaintLayer -> layer.bitmap.width; is ImageLayer -> layer.bitmap.width }
        val height = when (layer) { is PaintLayer -> layer.bitmap.height; is ImageLayer -> layer.bitmap.height }
        val normalized = recipe.copy(layerId = layerId, name = layer.name).normalized()
        val rendered = runCatching { normalized.render(width, height) }.getOrNull() ?: return false
        checkpointFor("Edit Gradient Layer")
        when (layer) {
            is PaintLayer -> { val old = layer.bitmap; layer.bitmap = rendered; if (old !== rendered && !old.isRecycled) old.recycle() }
            is ImageLayer -> { val old = layer.bitmap; layer.bitmap = rendered; if (old !== rendered && !old.isRecycled) old.recycle() }
        }
        val docs = runCatching { org.json.JSONArray(gradientLayerDocumentsJson) }.getOrDefault(org.json.JSONArray())
        var found = -1
        for (i in 0 until docs.length()) if (docs.optJSONObject(i)?.optString("layerId") == layerId ||
            (docs.optJSONObject(i)?.optString("layerId").isNullOrBlank() && docs.optJSONObject(i)?.optString("name") == layer.name)) { found = i; break }
        if (found >= 0) docs.put(found, normalized.toJson()) else docs.put(normalized.toJson())
        gradientLayerDocumentsJson = docs.toString()
        gradientLayerRenderSignatures[layerId] = normalized.toJson().toString() + "|${width}x${height}"
        invalidate(); publishHistoryState(); return true
    }

    /**
     * View-owned frame buffers used when the tree compositor has to draw into a hardware-accelerated canvas.
     * Two are alternated so a frame that the render thread is still reading is never the one being rewritten.
     * They are deliberately never pooled and never recycled (a replaced one is simply dropped for the GC).
     */
    private val hardwareFrameBuffers = arrayOfNulls<Bitmap>(2)
    private var hardwareFrameIndex = 0

    /**
     * Draws a layer-tree stack onto [target].
     *
     * LayerTreeRenderer composites into a POOLED working bitmap, draws that bitmap onto the target and
     * then immediately erases it and hands it back to the pool. A software Canvas (stroke caches,
     * thumbnails, export) consumes the pixels during drawBitmap(), so that is fine. A hardware-accelerated
     * View canvas only RECORDS a reference to a mutable bitmap and reads the pixels later on the render
     * thread, after onDraw() has returned and the pool buffer has already been erased - the document
     * (every project that has a layer tree, i.e. every reopened .ava) therefore rendered blank until a
     * brush touch built a private stroke cache. Composite into a bitmap owned by this view instead.
     */
    private fun renderTreeNodesForView(nodes: List<LayerNode>, target: Canvas, docWidth: Int, docHeight: Int) {
        if (!target.isHardwareAccelerated) {
            LayerTreeRenderer.renderNodes(nodes, target, docWidth, docHeight)
            return
        }
        hardwareFrameIndex = (hardwareFrameIndex + 1) % hardwareFrameBuffers.size
        val existing = hardwareFrameBuffers[hardwareFrameIndex]
        val frame: Bitmap = if (existing != null && !existing.isRecycled && existing.width == docWidth && existing.height == docHeight) {
            existing.eraseColor(Color.TRANSPARENT)
            existing
        } else {
            Bitmap.createBitmap(docWidth, docHeight, Bitmap.Config.ARGB_8888).also { hardwareFrameBuffers[hardwareFrameIndex] = it }
        }
        LayerTreeRenderer.renderNodes(nodes, Canvas(frame), docWidth, docHeight)
        target.drawBitmap(frame, 0f, 0f, null)
    }

    /**
     * Draw only the document-space bounding box currently visible in the viewport.
     * The target Canvas already has the zoom/pan/rotation transform and view clip, so
     * cached tiles can be composited directly without allocating a viewport/full-canvas
     * intermediate bitmap. Export and off-screen rendering continue through drawLayerStack.
     */
    private fun drawVisibleTreeTiles(target: Canvas, tree: LayerTree, docWidth: Int, docHeight: Int): Boolean {
        if (width <= 0 || height <= 0 || docWidth <= 0 || docHeight <= 0) return false
        // Invert the same center rotation + fit/zoom/pan transform as screenToDocument,
        // but write directly into reusable primitive storage. The four points form the
        // exact visible viewport quadrilateral in document coordinates.
        val polygon = visibleViewportPolygon
        val radians = Math.toRadians(-viewRotationDegrees.toDouble())
        val cosine = kotlin.math.cos(radians).toFloat()
        val sine = kotlin.math.sin(radians).toFloat()
        val centerX = width / 2f
        val centerY = height / 2f
        val scale = canvasScale().coerceAtLeast(0.0001f)
        val offsetX = canvasOffsetX()
        val offsetY = canvasOffsetY()
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (corner in 0 until 4) {
            val screenX = if (corner == 1 || corner == 2) width.toFloat() else 0f
            val screenY = if (corner >= 2) height.toFloat() else 0f
            val dx = screenX - centerX
            val dy = screenY - centerY
            val documentX = (centerX + dx * cosine - dy * sine - offsetX) / scale
            val documentY = (centerY + dx * sine + dy * cosine - offsetY) / scale
            polygon[corner * 2] = documentX
            polygon[corner * 2 + 1] = documentY
            minX = minOf(minX, documentX); minY = minOf(minY, documentY)
            maxX = maxOf(maxX, documentX); maxY = maxOf(maxY, documentY)
        }
        val left = kotlin.math.floor(minX.toDouble()).toInt().coerceIn(0, docWidth)
        val top = kotlin.math.floor(minY.toDouble()).toInt().coerceIn(0, docHeight)
        val right = kotlin.math.ceil(maxX.toDouble()).toInt().coerceIn(0, docWidth)
        val bottom = kotlin.math.ceil(maxY.toDouble()).toInt().coerceIn(0, docHeight)
        if (right <= left || bottom <= top) return true
        ensureProceduralGradientLayerCaches(docWidth, docHeight)
        val revision = LayerTreeRenderer.contentRevision(tree)
        val save = target.save()
        return try {
            target.translate(left.toFloat(), top.toFloat())
            LayerTreeRenderer.renderCachedRegion(tree, target, docWidth, docHeight,
                left, top, right - left, bottom - top, revision, polygon,
                filterBitmap = viewportPreviewFilteringEnabled)
        } finally { target.restoreToCount(save) }
    }

    /** Renders the hierarchical model when installed; otherwise retains the legacy flat renderer. */
    private fun drawLayerStack(target: Canvas, docWidth: Int, docHeight: Int) {
        ensureProceduralGradientLayerCaches(docWidth, docHeight)
        bitmapPaint.isFilterBitmap = viewportPreviewFilteringEnabled
        val tree = layerTreeModel
        if (tree != null) {
            renderTreeNodesForView(tree.roots, target, docWidth, docHeight)
            return
        }
        var previousEffectiveLayer: Bitmap? = null
        layers.forEachIndexed { index, layer ->
            val clipped = index > 0 && (layer.clipToBelow || ((layer as? PaintLayer)?.clipToBase == true))
            val nextLayer = layers.getOrNull(index + 1)
            val nextNeedsMask = nextLayer != null && (nextLayer.clipToBelow || ((nextLayer as? PaintLayer)?.clipToBase == true))
            var effectiveCurrent: Bitmap? = null
            if (clipped && previousEffectiveLayer != null) {
                val clippedPixels = Bitmap.createBitmap(docWidth, docHeight, Bitmap.Config.ARGB_8888)
                layer.draw(Canvas(clippedPixels), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
                previousEffectiveLayer?.let { Canvas(clippedPixels).drawBitmap(it, 0f, 0f, mask) }; mask.xfermode = null
                val composite = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { layer.blendMode.applyTo(this) }
                target.drawBitmap(clippedPixels, 0f, 0f, composite); composite.xfermode = null
                if (nextNeedsMask) effectiveCurrent = clippedPixels else clippedPixels.recycle()
            } else {
                layer.draw(target, bitmapPaint)
                if (nextNeedsMask) effectiveCurrent = Bitmap.createBitmap(docWidth, docHeight, Bitmap.Config.ARGB_8888).also { layer.draw(Canvas(it), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)) }
            }
            previousEffectiveLayer?.recycle(); previousEffectiveLayer = effectiveCurrent
        }
        previousEffectiveLayer?.recycle()
    }

    /**
     * Stage 15F: invalidate only tiles touched by a completed brush stroke.
     * Coordinates are document pixels; padding covers antialiasing, texture jitter,
     * stamp radius and the natural-media edge processing.
     */
    private fun invalidateBrushTiles(points: List<PointF>, size: Float, docWidth: Int, docHeight: Int) {
        val tree = layerTreeModel ?: return
        if (points.isEmpty()) return
        val symmetry = (rulerState?.activeSymmetry ?: "OFF") != "OFF" ||
            stage21RulerMode in setOf("Symmetry", "Radial", "Multi-axis Symmetry")
        if (symmetry) {
            LayerTreeRenderer.invalidateTreeRegionCache(tree)
            return
        }
        val pad = (size.coerceAtLeast(1f) * 3f + 24f).toInt()
        val left = (kotlin.math.floor(points.minOf { it.x }.toDouble()).toInt() - pad).coerceIn(0, docWidth)
        val top = (kotlin.math.floor(points.minOf { it.y }.toDouble()).toInt() - pad).coerceIn(0, docHeight)
        val right = (kotlin.math.ceil(points.maxOf { it.x }.toDouble()).toInt() + pad + 1).coerceIn(0, docWidth)
        val bottom = (kotlin.math.ceil(points.maxOf { it.y }.toDouble()).toInt() + pad + 1).coerceIn(0, docHeight)
        LayerTreeRenderer.invalidateRegionCache(tree, left, top, right, bottom)
    }

    /** Invalidate all cached composites after non-brush edits or history restoration. */
    private fun invalidateAllCanvasTiles() {
        layerTreeModel?.let { LayerTreeRenderer.invalidateTreeRegionCache(it) }
    }

    /** Installs a tree without changing the underlying raster layer objects. */
    fun installLayerTree(tree: LayerTree) {
        layerTreeModel?.let { LayerTreeRenderer.invalidateTreeRegionCache(it) }
        LayerTreeRenderer.invalidateTreeRegionCache(tree)
        layerTreeModel = tree
        layers.clear(); layers.addAll(tree.flattenedLayers())
        activeLayerIndex = activeLayerIndex.coerceIn(0, (layers.size - 1).coerceAtLeast(0))
        invalidate()
    }
    fun currentLayerTree(): LayerTree = layerTreeModel ?: LayerTree.fromFlat(layers)
    fun createFolderFromRange(firstFlatIndex: Int, lastFlatIndex: Int, name: String = "Folder"): Boolean {
        val tree = currentLayerTree()
        val flat = tree.flattenedLayers()
        if (firstFlatIndex !in flat.indices || lastFlatIndex !in flat.indices || firstFlatIndex > lastFlatIndex) return false
        val selected = flat.subList(firstFlatIndex, lastFlatIndex + 1).toSet()
        val leaves = mutableListOf<LayerNode>()
        fun collect(nodes: MutableList<LayerNode>) { nodes.toList().forEach { node -> when (node) {
            is LayerLeaf -> if (node.layer in selected) leaves.add(node)
            is LayerFolder -> collect(node.children)
            is AdjustmentLayerNode -> Unit
        } } }
        collect(tree.roots)
        if (leaves.size != selected.size) return false
        checkpointFor("Create Folder")
        tree.wrap(leaves, name)
        installLayerTree(tree)
        return true
    }

    fun addAdjustmentLayer(kind: AdjustmentKind): AdjustmentLayerNode {
        checkpointFor("Add ${if (kind == AdjustmentKind.CURVES) "Curves" else "Hue/Saturation"} Adjustment")
        val node = AdjustmentLayerNode(name = if (kind == AdjustmentKind.CURVES) "Curves" else "Hue/Saturation", kind = kind)
        currentLayerTree().roots.add(node)
        installLayerTree(currentLayerTree())
        invalidate()
        return node
    }

    fun updateAdjustmentLayer(node: AdjustmentLayerNode, updated: AdjustmentLayerNode) {
        checkpointFor("Edit ${node.name}")
        node.kind = updated.kind; node.hue = updated.hue; node.saturation = updated.saturation
        node.masterCurve = updated.masterCurve.copyOf(); node.redCurve = updated.redCurve.copyOf()
        node.greenCurve = updated.greenCurve.copyOf(); node.blueCurve = updated.blueCurve.copyOf()
        invalidate()
    }

    fun createFolder(name: String = "Folder"): Boolean {
        if (layers.isEmpty()) return false
        checkpointFor("Create Folder")
        val tree = currentLayerTree()
        val active = layers.getOrNull(activeLayerIndex) ?: return false
        val leaf = findTreeLeaf(tree.roots, active) ?: return false
        val parent = tree.findParent(leaf) ?: return false
        val index = parent.indexOf(leaf)
        val folder = LayerFolder(name = name, children = mutableListOf(leaf))
        parent[index] = folder
        installLayerTree(tree); return true
    }
    fun toggleFolderCollapsed(folder: LayerFolder) { checkpointFor("Collapse Folder"); folder.collapsed = !folder.collapsed; invalidate() }
    fun renameFolder(folder: LayerFolder, name: String) { checkpointFor("Rename Folder"); folder.name = name.ifBlank { "Folder" }; invalidate() }
    fun setFolderBlendMode(folder: LayerFolder, mode: FolderBlendMode) { checkpointFor("Folder Blend Mode"); folder.blendMode = mode; invalidate() }
    fun setFolderOpacity(folder: LayerFolder, opacity: Float) { checkpointFor("Folder Opacity"); folder.opacity = opacity.coerceIn(0f,1f); invalidate() }
    fun duplicateFolder(folder: LayerFolder): Boolean {
        val tree = currentLayerTree(); val parent = tree.findParent(folder) ?: return false
        checkpointFor("Duplicate Folder")
        fun duplicate(node: LayerNode): LayerNode {
            val copy: LayerNode = when (node) {
                is LayerLeaf -> LayerLeaf(cloneLayer(node.layer))
                is LayerFolder -> LayerFolder(node.name + " copy", node.children.map(::duplicate).toMutableList(), node.visible, node.opacity, node.blendMode, node.clipToBelow, node.collapsed, node.referenceLayer)
                is AdjustmentLayerNode -> node.copy(masterCurve=node.masterCurve.copyOf(), redCurve=node.redCurve.copyOf(), greenCurve=node.greenCurve.copyOf(), blueCurve=node.blueCurve.copyOf())
            }
            copy.maskEnabled = node.maskEnabled
            copy.maskBitmap = node.maskBitmap?.takeUnless { it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true)
            return copy
        }
        parent.add(parent.indexOf(folder) + 1, duplicate(folder)); installLayerTree(tree); return true
    }
    private fun disposeNodeMasks(node: LayerNode) {
        node.maskBitmap?.takeUnless { it.isRecycled }?.recycle()
        node.maskBitmap = null
        if (node is LayerFolder) node.children.forEach(::disposeNodeMasks)
    }

    fun deleteFolder(folder: LayerFolder): Boolean {
        val tree = currentLayerTree(); if (tree.findParent(folder) == null) return false
        checkpointFor("Delete Folder")
        tree.remove(folder); disposeNodeMasks(folder); installLayerTree(tree); return layers.isNotEmpty()
    }
    fun moveNode(node: LayerNode, destination: LayerFolder?, destinationIndex: Int): Boolean {
        val tree = currentLayerTree(); val source = tree.findParent(node) ?: return false
        if (node === destination || (node is LayerFolder && destination != null && containsNode(node, destination))) return false
        val target = destination?.children ?: tree.roots
        val originalIndex = source.indexOf(node)
        checkpointFor("Move Layer")
        source.remove(node)
        val adjustedIndex = if (source === target && destinationIndex > originalIndex) destinationIndex - 1 else destinationIndex
        target.add(adjustedIndex.coerceIn(0, target.size), node)
        installLayerTree(tree); return true
    }
    private fun containsNode(root: LayerFolder, target: LayerNode): Boolean = root.children.any { it === target || (it is LayerFolder && containsNode(it, target)) }
    fun mergeFolderWithHistory(folder: LayerFolder): Boolean {
        val checkpointed = checkpointFor("Merge Folder")
        if (mergeFolder(folder)) return true
        if (checkpointed) layerUndoStack.removeLastOrNull()?.let(::disposeLayerSnapshot)
        publishHistoryState()
        return false
    }

    fun mergeFolder(folder: LayerFolder): Boolean {
        val tree = currentLayerTree(); val parent = tree.findParent(folder) ?: return false
        val merged = tree.mergeFolder(folder, artwork?.width ?: return false, artwork?.height ?: return false) ?: return false
        val index = parent.indexOf(folder); parent[index] = LayerLeaf(merged)
        disposeNodeMasks(folder)
        installLayerTree(tree); activeLayerIndex = layers.indexOf(merged).coerceAtLeast(0); invalidate(); return true
    }

    /** Screen-space paper frame. Kept outside the document transform so its edge and shadow
     * remain crisp at every zoom level; it is strictly presentation and never enters exports. */
    private fun canvasPaperScreenPath(): Path? {
        val doc = artwork ?: return null
        val left = canvasOffsetX()
        val top = canvasOffsetY()
        val right = left + doc.width * canvasScale()
        val bottom = top + doc.height * canvasScale()
        val points = paperFrameCorners
        points[0] = left;  points[1] = top
        points[2] = right; points[3] = top
        points[4] = right; points[5] = bottom
        points[6] = left;  points[7] = bottom
        paperFrameMatrix.setRotate(viewRotationDegrees, width / 2f, height / 2f)
        paperFrameMatrix.mapPoints(points)
        return paperFramePath.apply {
            reset()
            moveTo(points[0], points[1])
            lineTo(points[2], points[3])
            lineTo(points[4], points[5])
            lineTo(points[6], points[7])
            close()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val doc = artwork ?: return
        val paperPath = canvasPaperScreenPath()
        if (paperPath != null && (paperMode != 3 || canvasPaperPreviewColor != null)) {
            // A restrained paper lift separates the canvas from the workspace without
            // changing the editor layout or adding a document/background layer.
            canvas.drawPath(paperPath, paperFrameShadowPaint)
        }
        val save = canvas.save()
        canvas.rotate(viewRotationDegrees, width / 2f, height / 2f)
        canvas.translate(canvasOffsetX(), canvasOffsetY())
        canvas.scale(canvasScale(), canvasScale())
        val docWidth = doc.width.coerceAtLeast(1)
        val docHeight = doc.height.coerceAtLeast(1)
        // Clip every layer/preview to the document bounds after applying the viewport transform.
        canvas.clipRect(0f, 0f, docWidth.toFloat(), docHeight.toFloat())
        when (val previewColor = canvasPaperPreviewColor) {
            null -> when (paperMode) {
                0 -> canvas.drawColor(Color.WHITE)
                1, 2 -> drawPaperChecker(canvas, docWidth, docHeight)
                // Mode 3 intentionally leaves the document preview transparent.
            }
            else -> canvas.drawColor(previewColor)
        }
        // Smudge/Soften update layer pixels on the worker. Serialize document reads
        // during compositing against those writes so a frame cannot sample a bitmap
        // halfway through a pixel operation.
        val layerReadLock = layerPixelLock.readLock()
        layerReadLock.lock()
        try {
            val stackCache = strokeStackCache
            val belowCache = strokeBelowCache
            val liveTree = layerTreeModel
            if (stackCache != null && !stackCache.isRecycled && stackCache.width == docWidth && stackCache.height == docHeight) {
                strokeCachePaint.isFilterBitmap = viewportPreviewFilteringEnabled
                canvas.drawBitmap(stackCache, 0f, 0f, strokeCachePaint)
            } else if (belowCache != null && !belowCache.isRecycled && liveTree != null &&
                strokeSplitIndex in 1 until liveTree.roots.size && belowCache.width == docWidth && belowCache.height == docHeight) {
                strokeCachePaint.isFilterBitmap = viewportPreviewFilteringEnabled
                canvas.drawBitmap(belowCache, 0f, 0f, strokeCachePaint)
                renderTreeNodesForView(liveTree.roots.subList(strokeSplitIndex, liveTree.roots.size), canvas, docWidth, docHeight)
            } else if (liveTree != null && drawVisibleTreeTiles(canvas, liveTree, docWidth, docHeight)) {
                // The visible document region was composited from the bounded tile cache.
            } else drawLayerStack(canvas, docWidth, docHeight)
        } finally {
            layerReadLock.unlock()
        }
        gradientCanvasEditPreview?.takeUnless { it.isRecycled }?.let { preview ->
            val matrix = layers.firstOrNull { it.stableId == gradientCanvasEditLayerId }?.transform ?: Matrix()
            canvas.drawBitmap(preview, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        if (gradientCanvasEditLayerId != null) drawGradientCanvasHandles(canvas)
        materialPreviewLayer?.let { preview ->
            if (!preview.bitmap.isRecycled) preview.draw(canvas, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        if (activeTool == CanvasTool.BRUSH && brushStrokeInProgress) drawBrushSymmetryPreview(canvas)
        drawStage21RulerOverlay(canvas, docWidth, docHeight)
        vectorDocument.render(canvas)
        if (shapeGestureActive) drawShapePreview(canvas)
        if (activeTool == CanvasTool.VECTOR_SELECT) drawVectorSelection(canvas)
        if (activeTool in setOf(CanvasTool.LASSO, CanvasTool.POLYGONAL_LASSO, CanvasTool.MAGNETIC_LASSO, CanvasTool.SURROUNDING_FILL, CanvasTool.SURROUNDING_ERASER) && lassoPoints.size > 1) { val lp = Path().apply { moveTo(lassoPoints.first().x, lassoPoints.first().y); lassoPoints.drop(1).forEach { lineTo(it.x, it.y) } }; canvas.drawPath(lp, boundaryPaint) }
        if (selectionOverlayVisible && hasSelection) {
            // ALPHA_8 already stores the selection coverage. A color filter can tint it
            // at draw time, so no full-canvas intermediate bitmap is necessary.
            selectionMask?.takeUnless { it.isRecycled }?.let { mask ->
                canvas.drawBitmap(mask, 0f, 0f, selectionOverlayPaint)
            }
        }
        if (selectionOverlayVisible && hasSelection && !selectionTransformMode) drawSelectionBoundary(canvas)
        if (selectionTransformMode) drawFloatingSelection(canvas)
        if (transformMode && showTransformFrame) drawTransformFrame(canvas)
        if (perspectiveMode) drawPerspectiveFrame(canvas)
        if (meshMode) drawMeshOverlay(canvas)
        if (activeTool == CanvasTool.SPECIAL_GRADATION) {
            val gs = gradationStart; val ge = gradationEnd
            if (gs != null && ge != null) {
                val previewPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = SpecialPenTool.gradationShaderForPreview(specialMode, gs, ge, brushColor, gradationOpacity, gradationReverse)
                    alpha = 150
                }
                canvas.drawRect(0f, 0f, docWidth.toFloat(), docHeight.toFloat(), previewPaint)
                val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f }
                canvas.drawLine(gs.x, gs.y, ge.x, ge.y, guide)
                canvas.drawCircle(gs.x, gs.y, 5f, guide)
                canvas.drawCircle(ge.x, ge.y, 5f, guide)
            }
        }
        if (activeTool == CanvasTool.SPECIAL_COPY && copyGuideVisible) {
            val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; color = Color.CYAN }
            copySource?.let { canvas.drawCircle(it.x, it.y, specialSize / 2f, guide); canvas.drawLine(it.x-7f,it.y,it.x+7f,it.y,guide); canvas.drawLine(it.x,it.y-7f,it.x,it.y+7f,guide) }
            copyTargetStart?.let { canvas.drawCircle(lastX,lastY,specialSize/2f,guide) }
        }
        if (!brushCursorVisible && !transformMode && sizePreviewUntil > android.os.SystemClock.uptimeMillis() &&
            activeTool in setOf(CanvasTool.BRUSH, CanvasTool.SMUDGE, CanvasTool.SOFTEN, CanvasTool.HEALING_CLONE, CanvasTool.SPECIAL_LIQUIFY, CanvasTool.SPECIAL_COPY)) {
            // Live size preview: true diameter in document pixels, shown at the middle of the screen.
            val zoom = canvasScale().coerceAtLeast(.05f)
            val c = screenToDocument(width / 2f, height / 2f)
            val radius = (activeToolSize / 2f).coerceAtLeast(1f)
            val outline = (1.8f / zoom).coerceIn(.9f, 4f)
            val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = outline + (2.2f / zoom).coerceIn(1f, 3.5f) }
            val light = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = outline }
            canvas.drawCircle(c.x, c.y, radius, dark)
            canvas.drawCircle(c.x, c.y, radius, light)
            val label = "${(radius * 2f).toInt()} px"
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f / zoom; textAlign = Paint.Align.CENTER }
            val ty = c.y + radius + 20f / zoom
            textPaint.style = Paint.Style.STROKE; textPaint.strokeWidth = 3f / zoom; textPaint.color = Color.BLACK
            canvas.drawText(label, c.x, ty, textPaint)
            textPaint.style = Paint.Style.FILL; textPaint.color = Color.WHITE
            canvas.drawText(label, c.x, ty, textPaint)
        }
        if (brushCursorVisible && activeTool in setOf(CanvasTool.BRUSH, CanvasTool.SMUDGE, CanvasTool.SOFTEN) && !transformMode) {
            // High-contrast Photoshop-style brush outline, visible over light and dark artwork.
            val zoom = canvasScale().coerceAtLeast(.05f)
            val radius = (activeToolSize / 2f).coerceAtLeast(1f)
            val outline = (1.8f / zoom).coerceIn(.9f, 4f)
            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK; style = Paint.Style.STROKE
                strokeWidth = outline + (2.2f / zoom).coerceIn(1f, 3.5f)
            }
            val white = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = outline
            }
            canvas.drawCircle(lastX, lastY, radius, shadow)
            canvas.drawCircle(lastX, lastY, radius, white)

            // Dashed inner guide previews the softer edge for Smudge, Blur and soft Eraser.
            val softness = when (activeTool) {
                CanvasTool.SMUDGE -> (100 - smudgeHardness) / 100f
                CanvasTool.SOFTEN -> softenBlurDegree / 100f
                else -> if (eraserEnabled) (100 - eraserHardness) / 100f else if (activeTool == CanvasTool.BRUSH && brushBlurShape != "Off") brushBlurDegree / 100f else 0f
            }.coerceIn(0f, 1f)
            if (softness > .03f) {
                val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(80, 190, 255); style = Paint.Style.STROKE
                    strokeWidth = (1.35f / zoom).coerceIn(.7f, 2.8f)
                    pathEffect = DashPathEffect(floatArrayOf(4f / zoom, 3f / zoom), 0f)
                }
                canvas.drawCircle(lastX, lastY, (radius * (1f - softness * .72f)).coerceAtLeast(0f), inner)
            }
            val darkCross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = (2.4f / zoom).coerceIn(1.2f, 3f)
            }
            val lightCross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = (1f / zoom).coerceIn(.6f, 1.4f)
            }
            val arm = (5f / zoom).coerceIn(2f, 7f)
            canvas.drawLine(lastX - arm, lastY, lastX + arm, lastY, darkCross)
            canvas.drawLine(lastX, lastY - arm, lastX, lastY + arm, darkCross)
            canvas.drawLine(lastX - arm, lastY, lastX + arm, lastY, lightCross)
            canvas.drawLine(lastX, lastY - arm, lastX, lastY + arm, lightCross)
        }
        if (activeTool !in setOf(CanvasTool.FILL, CanvasTool.MAGIC_WAND, CanvasTool.BRUSH, CanvasTool.SMUDGE, CanvasTool.SOFTEN) && isPressed && !transformMode) {
            if (activeTool == CanvasTool.BRUSH) {
                val radius = (activeBrushSize / 2f).coerceAtLeast(0.75f)
                val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = (1.35f / canvasScale().coerceAtLeast(.05f)).coerceIn(.6f, 3f) }
                val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(190, 20, 20, 20); style = Paint.Style.STROKE; strokeWidth = edge.strokeWidth + 1.4f }
                canvas.drawCircle(lastX, lastY, radius, shadow)
                canvas.drawCircle(lastX, lastY, radius, edge)
                if (brushBlurShape != "Off" && brushBlurDegree > 0) {
                    val softnessRadius = radius * (brushBlurDegree / 100f) * .72f
                    val softEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(175, 110, 190, 255); style = Paint.Style.STROKE; strokeWidth = (1f / canvasScale().coerceAtLeast(.05f)).coerceIn(.5f, 2.5f); pathEffect = DashPathEffect(floatArrayOf(3f / canvasScale().coerceAtLeast(.05f), 3f / canvasScale().coerceAtLeast(.05f)), 0f) }
                    canvas.drawCircle(lastX, lastY, (radius - softnessRadius).coerceAtLeast(0f), softEdge)
                }
                val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 255, 255, 255); strokeWidth = .8f / canvasScale().coerceAtLeast(.05f) }
                val arm = (4f / canvasScale().coerceAtLeast(.05f)).coerceAtMost(radius)
                canvas.drawLine(lastX - arm, lastY, lastX + arm, lastY, cross)
                canvas.drawLine(lastX, lastY - arm, lastX, lastY + arm, cross)
            } else if (activeTool == CanvasTool.SMUDGE) {
                val radius = (smudgeSize / 2f).coerceAtLeast(1f)
                val zoom = canvasScale().coerceAtLeast(.05f)
                val outlineWidth = (1.45f / zoom).coerceIn(.7f, 3.2f)
                val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(220, 12, 12, 12); style = Paint.Style.STROKE; strokeWidth = outlineWidth + (1.4f / zoom).coerceIn(.6f, 2.4f) }
                val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = outlineWidth }
                canvas.drawCircle(lastX, lastY, radius, dark)
                canvas.drawCircle(lastX, lastY, radius, white)
                // Inner dashed ring visualizes the soft edge; the outer ring remains the true smudge diameter.
                val softFraction = (100 - smudgeHardness) / 100f
                if (softFraction > .03f) {
                    val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(210, 110, 190, 255); style = Paint.Style.STROKE
                        strokeWidth = (1.1f / zoom).coerceIn(.6f, 2.4f)
                        pathEffect = DashPathEffect(floatArrayOf(4f / zoom, 3f / zoom), 0f)
                    }
                    canvas.drawCircle(lastX, lastY, (radius * (1f - softFraction * .72f)).coerceAtLeast(0f), inner)
                }
                val center = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
                val centerEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = (1f / zoom).coerceIn(.5f, 1.5f) }
                canvas.drawCircle(lastX, lastY, (1.8f / zoom).coerceIn(1f, 2.6f), centerEdge)
                canvas.drawCircle(lastX, lastY, (1.1f / zoom).coerceIn(.7f, 1.8f), center)
            } else canvas.drawCircle(lastX, lastY, activeToolSize / 2f, cursorPaint)
            if (activeTool == CanvasTool.SPECIAL_LIQUIFY) {
                val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 1.25f }
                canvas.drawLine(lastX - 6f, lastY, lastX + 6f, lastY, marker)
                canvas.drawLine(lastX, lastY - 6f, lastX, lastY + 6f, marker)
            }
        }
        canvas.restoreToCount(save)
        // Draw a fine screen-space edge after the document, keeping it sharp regardless
        // of bitmap interpolation or canvas zoom. It is only a visual boundary.
        paperPath?.let { frame ->
            canvas.drawPath(frame, paperFrameEdgePaint)
        }
        if (activeTool == CanvasTool.EYEDROPPER && eyedropperLongPressed && eyedropperMagnifierEnabled) {
            drawEyedropperMagnifier(canvas)
        }
    }

    private fun drawEyedropperMagnifier(target: Canvas) {
        val sample = if (eyedropperSampleMode == "Current Layer") activeBitmap else renderComposite()
        sample ?: return
        try {
            val radius = 7
            val cx = eyedropperDocX.toInt().coerceIn(0, sample.width - 1)
            val cy = eyedropperDocY.toInt().coerceIn(0, sample.height - 1)
            val src = Rect((cx-radius).coerceAtLeast(0), (cy-radius).coerceAtLeast(0), (cx+radius+1).coerceAtMost(sample.width), (cy+radius+1).coerceAtMost(sample.height))
            val size = 210f
            val centerX = eyedropperScreenX.coerceIn(size/2f+8f, (width-size/2f-8f).coerceAtLeast(size/2f+8f))
            val centerY = (eyedropperScreenY - 115f).coerceAtLeast(size/2f+8f)
            val dst = RectF(centerX-size/2f, centerY-size/2f, centerX+size/2f, centerY+size/2f)
            val save = target.save()
            val clip = Path().apply { addCircle(centerX, centerY, size/2f, Path.Direction.CW) }
            target.clipPath(clip)
            target.drawColor(Color.WHITE)
            target.drawBitmap(sample, src, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { isFilterBitmap = false })
            val cellW = dst.width()/src.width().coerceAtLeast(1); val cellH = dst.height()/src.height().coerceAtLeast(1)
            val gx = dst.left + (cx-src.left+0.5f)*cellW; val gy = dst.top + (cy-src.top+0.5f)*cellH
            val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55777777; style = Paint.Style.STROKE; strokeWidth = 1f }
            for (i in 0..src.width()) target.drawLine(dst.left+i*cellW,dst.top,dst.left+i*cellW,dst.bottom,grid)
            for (i in 0..src.height()) target.drawLine(dst.left,dst.top+i*cellH,dst.right,dst.top+i*cellH,grid)
            val avgRadius = eyedropperAverageSize / 2
            if (eyedropperAverageSize > 1) {
                val halfW = cellW * eyedropperAverageSize / 2f
                val halfH = cellH * eyedropperAverageSize / 2f
                target.drawRect(gx-halfW, gy-halfH, gx+halfW, gy+halfH,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x6633AADD; style = Paint.Style.FILL })
                target.drawRect(gx-halfW, gy-halfH, gx+halfW, gy+halfH,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.CYAN; style = Paint.Style.STROKE; strokeWidth = 2f })
            }
            target.drawRect(gx-cellW/2,gy-cellH/2,gx+cellW/2,gy+cellH/2,Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; style=Paint.Style.STROKE; strokeWidth=3f })
            target.drawRect(gx-cellW/2,gy-cellH/2,gx+cellW/2,gy+cellH/2,Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.BLACK; style=Paint.Style.STROKE; strokeWidth=1f })
            target.restoreToCount(save)
            target.drawCircle(centerX,centerY,size/2f,Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; style=Paint.Style.STROKE; strokeWidth=3f })
            target.drawCircle(centerX,centerY,size/2f,Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.DKGRAY; style=Paint.Style.STROKE; strokeWidth=1f })
        } finally { if (sample !== activeBitmap && !sample.isRecycled) sample.recycle() }
    }

    private val selectionMarchingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f; pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
    }
    private fun drawSelectionBoundary(canvas: Canvas) {
        val mask = selectionMask ?: return
        if (mask.width * mask.height > 4_000_000) return
        val pixels = IntArray(mask.width * mask.height)
        val expanded = Bitmap.createBitmap(mask.width, mask.height, Bitmap.Config.ARGB_8888)
        Canvas(expanded).drawBitmap(mask, 0f, 0f, Paint())
        expanded.getPixels(pixels, 0, mask.width, 0, 0, mask.width, mask.height); expanded.recycle()
        val path = Path()
        val w = mask.width; val h = mask.height
        for (y in 0 until h) for (x in 0 until w) {
            if (((pixels[y*w+x] ushr 24) and 255) < 128) continue
            if (x == 0 || ((pixels[y*w+x-1] ushr 24) and 255) < 128) { path.moveTo(x.toFloat(), y.toFloat()); path.lineTo(x.toFloat(), y+1f) }
            if (x == w-1 || ((pixels[y*w+x+1] ushr 24) and 255) < 128) { path.moveTo(x+1f, y.toFloat()); path.lineTo(x+1f, y+1f) }
            if (y == 0 || ((pixels[(y-1)*w+x] ushr 24) and 255) < 128) { path.moveTo(x.toFloat(), y.toFloat()); path.lineTo(x+1f, y.toFloat()) }
            if (y == h-1 || ((pixels[(y+1)*w+x] ushr 24) and 255) < 128) { path.moveTo(x.toFloat(), y+1f); path.lineTo(x+1f, y+1f) }
        }
        selectionMarchingPaint.color = Color.WHITE; canvas.drawPath(path, selectionMarchingPaint)
        selectionMarchingPaint.color = Color.rgb(35, 105, 210); selectionMarchingPaint.pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 4f)
        canvas.drawPath(path, selectionMarchingPaint)
        selectionMarchingPaint.pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
    }

    /** Copies selected pixels and their coverage mask without changing the artwork. */
    fun copySelection(): Boolean {
        val bitmap = activeBitmap ?: return false
        val mask = selectionMask ?: return false
        if (!hasSelection || mask.width != bitmap.width || mask.height != bitmap.height) return false
        selectionClipboardPixels?.takeUnless { it.isRecycled }?.recycle()
        selectionClipboardMask?.takeUnless { it.isRecycled }?.recycle()
        selectionClipboardPixels = bitmap.copy(Bitmap.Config.ARGB_8888, true).also { copy ->
            val keep = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
            Canvas(copy).drawBitmap(mask, 0f, 0f, keep)
        }
        selectionClipboardMask = mask.copy(Bitmap.Config.ARGB_8888, true)
        onSelectionStateChanged?.invoke()
        return true
    }

    /** Cut stores the selected pixels, removes them from the active layer, then deselects. */
    fun cutSelection(): Boolean {
        if (!copySelection()) return false
        val bitmap = activeBitmap ?: return false
        saveUndo()
        val erase = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
        selectionMask?.let { Canvas(bitmap).drawBitmap(it, 0f, 0f, erase) }
        erase.xfermode = null
        clearSelectionLayer()
        invalidate()
        onSelectionStateChanged?.invoke()
        return true
    }

    /** Pastes the clipboard as a floating selection; the source artwork stays untouched. */
    fun pasteSelection(): Boolean {
        val pixels = selectionClipboardPixels ?: return false
        val mask = selectionClipboardMask ?: return false
        val bitmap = activeBitmap ?: return false
        if (selectionTransformMode || pixels.isRecycled || mask.isRecycled) return false
        selectionTransformCheckpointed = checkpointFor("Paste Selection")
        selectionTransformEraseSource = true
        selectionTransformOriginal = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        selectionMaskOriginal = mask.copy(Bitmap.Config.ARGB_8888, true)
        floatingSelection = pixels.copy(Bitmap.Config.ARGB_8888, true)
        selectionTransformMatrix.reset()
        selectionTransformEraseSource = false
        selectionTransformMode = true
        invalidate()
        onSelectionStateChanged?.invoke()
        return true
    }

    fun beginSelectionTransform(): Boolean {
        if (!hasSelection || selectionTransformMode) return false
        val bitmap = activeBitmap ?: return false
        if (layers.getOrNull(activeLayerIndex)?.locked == true) return false
        val mask = selectionMask ?: return false
        if (mask.width != bitmap.width || mask.height != bitmap.height) return false
        selectionTransformCheckpointed = checkpointFor("Transform Selection")
        selectionTransformOriginal = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        selectionMaskOriginal = mask.copy(Bitmap.Config.ARGB_8888, true)
        floatingSelection = bitmap.copy(Bitmap.Config.ARGB_8888, true).also { floating ->
            val keep = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
            Canvas(floating).drawBitmap(mask, 0f, 0f, keep); keep.xfermode = null
        }
        val erase = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
        Canvas(bitmap).drawBitmap(mask, 0f, 0f, erase); erase.xfermode = null
        selectionTransformMatrix.reset(); selectionTransformMode = true; invalidate(); return true
    }

    private fun drawFloatingSelection(canvas: Canvas) {
        val floating = floatingSelection ?: return
        canvas.drawBitmap(floating, selectionTransformMatrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val bounds = RectF(0f, 0f, floating.width.toFloat(), floating.height.toFloat())
        selectionTransformMatrix.mapRect(bounds)
        canvas.drawRect(bounds, selectionFramePaint)
    }

    fun confirmSelectionTransform(): Boolean {
        if (!selectionTransformMode) return false
        val bitmap = activeBitmap ?: return false
        val floating = floatingSelection ?: return false
        Canvas(bitmap).drawBitmap(floating, selectionTransformMatrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val oldMask = selectionMask ?: return false
        val newMask = Bitmap.createBitmap(oldMask.width, oldMask.height, Bitmap.Config.ALPHA_8)
        Canvas(newMask).drawBitmap(oldMask, 0f, 0f, Paint())
        newMask.eraseColor(Color.TRANSPARENT)
        Canvas(newMask).drawBitmap(selectionMaskOriginal ?: oldMask, selectionTransformMatrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        oldMask.recycle(); selectionMask = newMask; selectionCanvas = Canvas(newMask)
        finishSelectionTransform(); selectionTransformCheckpointed = false; refreshSelectionState(); invalidate(); publishHistoryState(); return true
    }

    fun cancelSelectionTransform() {
        if (!selectionTransformMode) return
        val bitmap = activeBitmap
        selectionTransformOriginal?.let { original -> bitmap?.let { Canvas(it).drawBitmap(original, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }) } }
        selectionMaskOriginal?.let { original ->
            val old = selectionMask
            val restored = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ALPHA_8)
            Canvas(restored).drawBitmap(original, 0f, 0f, Paint())
            old?.takeUnless { it.isRecycled }?.recycle(); selectionMask = restored; selectionCanvas = Canvas(restored)
        }
        finishSelectionTransform()
        if (selectionTransformCheckpointed) layerUndoStack.removeLastOrNull()?.let(::disposeLayerSnapshot)
        selectionTransformCheckpointed = false
        refreshSelectionState(); invalidate(); publishHistoryState()
    }

    private fun finishSelectionTransform() {
        floatingSelection?.takeUnless { it.isRecycled }?.recycle(); floatingSelection = null
        selectionTransformOriginal?.takeUnless { it.isRecycled }?.recycle(); selectionTransformOriginal = null
        selectionMaskOriginal?.takeUnless { it.isRecycled }?.recycle(); selectionMaskOriginal = null
        selectionTransformMode = false; selectionTransformEraseSource = true; selectionTransformMatrix.reset()
    }

    fun isSelectionTransformActive() = selectionTransformMode

    private fun updateSelectionTransform(event: MotionEvent, scale: Float) {
        if (!selectionTransformMode) return
        val p0 = screenToDocument(event.getX(0), event.getY(0))
        val x0 = p0.x; val y0 = p0.y
        if (event.pointerCount >= 2) {
            val p1 = screenToDocument(event.getX(1), event.getY(1))
            val x1 = p1.x; val y1 = p1.y
            val mid = PointF((x0+x1)/2f, (y0+y1)/2f)
            val distance = kotlin.math.hypot(x1-x0, y1-y0).coerceAtLeast(1f)
            val angle = Math.toDegrees(kotlin.math.atan2((y1-y0).toDouble(), (x1-x0).toDouble())).toFloat()
            selectionTransformMatrix.set(selectionGestureStartMatrix)
            val factor = (distance / selectionGestureStartDistance).coerceIn(.05f, 20f)
            selectionTransformMatrix.postScale(factor, factor, selectionGestureStartMid.x, selectionGestureStartMid.y)
            selectionTransformMatrix.postRotate(angle-selectionGestureStartAngle, selectionGestureStartMid.x, selectionGestureStartMid.y)
            selectionTransformMatrix.postTranslate(mid.x-selectionGestureStartMid.x, mid.y-selectionGestureStartMid.y)
        } else {
            selectionTransformMatrix.set(selectionGestureStartMatrix)
            selectionTransformMatrix.postTranslate(x0-selectionGestureStartX, y0-selectionGestureStartY)
        }
        invalidate()
    }


    // ---- ibis-style Transform panel: Translate Scale, Perspective Form, Mesh Form ----
    // All three operate on the drawing inside (the layer's content), never on the canvas size.
    private var panelXform: List<Pair<CanvasElement, Matrix>>? = null
    private var panelXformCheckpointed = false
    private var panelXformFilterBefore = true
    private var perspectiveCheckpointed = false
    private var meshMode = false
    private var meshEngine: MeshTransformEngine? = null
    private var meshSource: Bitmap? = null
    private var meshActivePoint = -1
    private var meshLayerWasVisible = true
    private val meshGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(55, 145, 255); style = Paint.Style.STROKE; strokeWidth = 1.6f }

    fun documentSize(): IntArray = intArrayOf(artwork?.width ?: width, artwork?.height ?: height)
    fun isTransformPanelSessionActive() = panelXform != null || perspectiveMode || meshMode

    /** Cancels any open panel session. Used by Undo/Redo so history never meets half-finished transforms. Returns true if one was open. */
    fun abortTransformSessions(): Boolean {
        val any = isTransformPanelSessionActive()
        cancelPanelTransform(); cancelPerspectiveTransform(); cancelMeshTransform()
        return any
    }

    fun beginPanelTransform(): Boolean {
        val active = layers.getOrNull(activeLayerIndex) ?: return false
        if (active.locked) return false
        if (panelXform != null) cancelPanelTransform()
        panelXformCheckpointed = checkpointFor("Transform")
        panelXformFilterBefore = TransformRenderOptions.filterBitmap
        panelXform = layers.map { it to Matrix(it.transform) }
        return true
    }
    /** Live preview. Pivot is the layer's own centre (Current Layer) or the canvas centre (Canvas target). Scale is a percentage. */
    fun previewPanelTransform(tx: Float, ty: Float, scalePercent: Float, angleDegrees: Float, canvasTarget: Boolean) {
        val start = panelXform ?: return
        val active = layers.getOrNull(activeLayerIndex) ?: return
        val activeStart = start.firstOrNull { it.first === active }?.second ?: return
        val pivot: FloatArray = if (canvasTarget) {
            val size = documentSize(); floatArrayOf(size[0] / 2f, size[1] / 2f)
        } else {
            val b = transformLayerBounds(active)
            floatArrayOf(b.centerX(), b.centerY()).also { activeStart.mapPoints(it) }
        }
        val s = (scalePercent / 100f).coerceAtLeast(0.01f)
        val delta = Matrix().apply { postScale(s, s, pivot[0], pivot[1]); postRotate(angleDegrees, pivot[0], pivot[1]); postTranslate(tx, ty) }
        start.forEach { (layer, original) ->
            layer.transform.set(original)
            if (layer === active || (canvasTarget && !layer.locked)) layer.transform.postConcat(delta)
        }
        invalidateAllCanvasTiles(); invalidate()
    }
    fun confirmPanelTransform() {
        val session = panelXform ?: return
        panelXform = null; panelXformCheckpointed = false
        // Bake into pixels: brush strokes are written to the raw layer bitmap in canvas coordinates, so a leftover
        // layer matrix would make new strokes jump to a different place.
        session.forEach { (layer, original) -> if (layer.transform != original) bakeLayerTransform(layer) }
        invalidateAllCanvasTiles(); invalidate(); publishHistoryState()
    }
    fun cancelPanelTransform() {
        val start = panelXform ?: return
        start.forEach { (layer, original) -> layer.transform.set(original) }
        panelXform = null
        if (panelXformCheckpointed) layerUndoStack.removeLastOrNull()?.let(::disposeLayerSnapshot)
        panelXformCheckpointed = false
        TransformRenderOptions.filterBitmap = panelXformFilterBefore
        invalidateAllCanvasTiles(); invalidate(); publishHistoryState()
    }
    fun setActiveLayerRepeat(on: Boolean) {
        val r = layers.getOrNull(activeLayerIndex)?.repeatTransform ?: return
        r.mode = if (on) "Full" else "Off"; r.repeatX = on; r.repeatY = on
        invalidateAllCanvasTiles(); invalidate()
    }
    fun isActiveLayerRepeat(): Boolean = layers.getOrNull(activeLayerIndex)?.repeatTransform?.let { it.mode != "Off" } == true

    // Mesh Form: drag a grid of points to warp the active layer's drawing.
    fun isMeshTransformActive() = meshMode
    fun beginMeshTransform(): Boolean {
        if (meshMode) return true
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        if (layer.locked) return false
        val src = renderActiveLayerTransparent() ?: return false
        meshSource = src
        meshEngine = MeshTransformEngine(RectF(0f, 0f, src.width.toFloat(), src.height.toFloat()), 4, 4).also { it.smoothness = if (TransformRenderOptions.filterBitmap) 1f else 0f }
        meshLayerWasVisible = layer.visible
        layer.visible = false // the warped preview is drawn instead of the layer while editing
        meshMode = true; meshActivePoint = -1
        invalidateAllCanvasTiles(); invalidate()
        return true
    }
    fun setMeshDivisions(count: Int) { meshEngine?.setDivisions(count, count); invalidate() }
    private fun endMeshSession() {
        layers.getOrNull(activeLayerIndex)?.visible = meshLayerWasVisible
        meshSource?.takeUnless { it.isRecycled }?.recycle()
        meshSource = null; meshEngine = null; meshMode = false; meshActivePoint = -1
        invalidateAllCanvasTiles(); invalidate()
    }
    fun cancelMeshTransform() { if (meshMode) endMeshSession() }
    fun confirmMeshTransform(): Boolean {
        val engine = meshEngine; val src = meshSource; val layer = layers.getOrNull(activeLayerIndex)
        if (!meshMode || engine == null || src == null || layer == null) { cancelMeshTransform(); return false }
        layer.visible = meshLayerWasVisible
        val result = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        engine.draw(Canvas(result), src, paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        checkpointFor("Mesh Form")
        val oldBitmap = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }
        val replacement = PaintLayer(layer.name, result, layer.visible, layer.locked, layer.opacity, alphaLocked = layer.alphaLocked, referenceLayer = layer.referenceLayer, stableId = layer.stableId)
        replacement.blendMode = layer.blendMode; replacement.clipToBelow = layer.clipToBelow; replacement.fx = layer.fx; replacement.screenTone = layer.screenTone
        val tree = layerTreeModel
        if (tree != null) { val leaf = findTreeLeaf(tree.roots, layer); val parent = leaf?.let(tree::findParent); val at = parent?.indexOf(leaf) ?: -1; if (at >= 0) parent?.set(at, LayerLeaf(replacement)) }
        layers[activeLayerIndex] = replacement
        if (artwork === oldBitmap) artwork = result
        src.takeUnless { it.isRecycled }?.recycle()
        meshSource = null; meshEngine = null; meshMode = false; meshActivePoint = -1
        invalidateAllCanvasTiles(); invalidate(); publishHistoryState()
        return true
    }
    private fun drawMeshOverlay(canvas: Canvas) {
        val e = meshEngine ?: return; val src = meshSource ?: return
        if (src.isRecycled) return
        e.draw(canvas, src, paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val cols = e.columns; val rows = e.rows
        val invZoom = 1f / canvasScale().coerceAtLeast(.0001f)
        val dens = resources.displayMetrics.density
        meshGridPaint.strokeWidth = 1.5f * dens * invZoom
        transformHandleBorder.strokeWidth = 2f * dens * invZoom
        val dotRadius = 7.5f * dens * invZoom
        for (y in 0..rows) for (x in 0 until cols) {
            val a = y * (cols + 1) + x; val b = a + 1
            canvas.drawLine(e.pointX(a), e.pointY(a), e.pointX(b), e.pointY(b), meshGridPaint)
        }
        for (x in 0..cols) for (y in 0 until rows) {
            val a = y * (cols + 1) + x; val b = a + cols + 1
            canvas.drawLine(e.pointX(a), e.pointY(a), e.pointX(b), e.pointY(b), meshGridPaint)
        }
        for (i in 0 until e.pointCount) {
            canvas.drawCircle(e.pointX(i), e.pointY(i), dotRadius, transformHandlePaint)
            canvas.drawCircle(e.pointX(i), e.pointY(i), dotRadius, transformHandleBorder)
        }
    }

    /** Starts four-corner perspective editing for the active raster/image layer. */
    fun beginPerspectiveTransform(): Boolean {
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        if (layer.locked) return false
        perspectiveSourceBounds = when (layer) {
            is ImageLayer -> RectF(layer.bounds)
            is PaintLayer -> RectF(0f, 0f, layer.bitmap.width.toFloat(), layer.bitmap.height.toFloat())
        }
        perspectiveQuad = floatArrayOf(perspectiveSourceBounds.left, perspectiveSourceBounds.top,
            perspectiveSourceBounds.right, perspectiveSourceBounds.top,
            perspectiveSourceBounds.right, perspectiveSourceBounds.bottom,
            perspectiveSourceBounds.left, perspectiveSourceBounds.bottom)
        layer.transform.mapPoints(perspectiveQuad)
        perspectiveStartQuad = perspectiveQuad.copyOf()
        perspectiveStartMatrix = Matrix(layer.transform)
        perspectiveCheckpointed = checkpointFor("Perspective Form")
        perspectiveMode = true; perspectiveActiveCorner = -1; invalidate(); return true
    }
    fun isPerspectiveTransformActive() = perspectiveMode
    fun confirmPerspectiveTransform() {
        if (!perspectiveMode) return
        perspectiveMode = false; perspectiveActiveCorner = -1; perspectiveCheckpointed = false
        layers.getOrNull(activeLayerIndex)?.let { bakeLayerTransform(it) }
        invalidateAllCanvasTiles(); invalidate(); publishHistoryState()
    }

    /**
     * Renders a paint layer's transform matrix into its own pixels and resets the matrix to identity. The visible result is
     * identical, but the layer bitmap is again in canvas coordinates, which is what brush/eraser/fill strokes assume.
     * Image/text layers keep their matrix (their bounds are mapped separately). Content moved outside the canvas is cropped.
     */
    private fun bakeLayerTransform(layer: CanvasElement) {
        if (layer !is PaintLayer || layer.transform.isIdentity || layer.bitmap.isRecycled) return
        if (layer.repeatTransform.mode != "Off") return
        val bmp = layer.bitmap
        try {
            val rendered = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(rendered)
            c.concat(layer.transform)
            c.drawBitmap(bmp, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            if (bmp.isMutable) {
                bmp.eraseColor(Color.TRANSPARENT)
                Canvas(bmp).drawBitmap(rendered, 0f, 0f, null)
                rendered.recycle()
            } else {
                layer.bitmap = rendered
                if (artwork === bmp) artwork = rendered
            }
            layer.transform.reset()
        } catch (error: OutOfMemoryError) { AvaDiagnostics.record("MemeCanvasView", "Perspective transform preview skipped due to memory pressure", error) /* keep the matrix; the layer still renders correctly */ }
    }
    fun cancelPerspectiveTransform() {
        if (!perspectiveMode) return
        layers.getOrNull(activeLayerIndex)?.transform?.set(perspectiveStartMatrix)
        if (perspectiveCheckpointed) layerUndoStack.removeLastOrNull()?.let(::disposeLayerSnapshot)
        perspectiveCheckpointed = false
        perspectiveMode = false; perspectiveActiveCorner = -1; invalidate(); publishHistoryState()
    }
    private fun applyPerspectiveQuad() {
        val layer = layers.getOrNull(activeLayerIndex) ?: return
        val src = floatArrayOf(perspectiveSourceBounds.left, perspectiveSourceBounds.top,
            perspectiveSourceBounds.right, perspectiveSourceBounds.top,
            perspectiveSourceBounds.right, perspectiveSourceBounds.bottom,
            perspectiveSourceBounds.left, perspectiveSourceBounds.bottom)
        val matrix = Matrix()
        if (matrix.setPolyToPoly(src, 0, perspectiveQuad, 0, 4)) layer.transform.set(matrix)
    }
    private fun drawPerspectiveFrame(canvas: Canvas) {
        val invZoom = 1f / canvasScale().coerceAtLeast(.0001f)
        val dens = resources.displayMetrics.density
        val path = Path().apply { moveTo(perspectiveQuad[0], perspectiveQuad[1]); for (i in 1..3) lineTo(perspectiveQuad[i*2], perspectiveQuad[i*2+1]); close() }
        transformFramePaint.strokeWidth = 2f * dens * invZoom
        canvas.drawPath(path, transformFramePaint)
        val radius = 11f * dens * invZoom
        transformHandleBorder.strokeWidth = 2.5f * dens * invZoom
        for (i in 0..3) { val x=perspectiveQuad[i*2]; val y=perspectiveQuad[i*2+1]; canvas.drawCircle(x,y,radius,transformHandlePaint); canvas.drawCircle(x,y,radius,transformHandleBorder) }
    }
    private fun updatePerspectiveCorner(x: Float, y: Float) {
        if (perspectiveActiveCorner !in 0..3) return
        perspectiveQuad[perspectiveActiveCorner*2] = x + perspectiveGrabDx; perspectiveQuad[perspectiveActiveCorner*2+1] = y + perspectiveGrabDy
        applyPerspectiveQuad(); invalidate()
    }

    /** Enables the direct-manipulation transform frame for the selected layer. */
    fun beginGestureTransform() {
        val layer = layers.getOrNull(activeLayerIndex)
        transformSessionStartMatrix = layer?.let { Matrix(it.transform) } ?: Matrix()
        transformMode = true; transformGesture = TransformGesture.NONE
        val initialBounds = layer?.let { transformedFramePoints(it) }
        transformPivot = if (initialBounds != null) PointF(
            (initialBounds[0]+initialBounds[2]+initialBounds[4]+initialBounds[6])/4f,
            (initialBounds[1]+initialBounds[3]+initialBounds[5]+initialBounds[7])/4f
        ) else PointF(0f,0f)
        transformSessionStartPivot = PointF(transformPivot.x, transformPivot.y)
        transformUndoCheckpointed = false
        invalidate()
    }
    fun isGestureTransformActive() = transformMode
    fun setTransformInterpolation(filterBitmap: Boolean) {
        TransformRenderOptions.filterBitmap = filterBitmap
        invalidate()
    }
    fun adjustActiveLayerTransform(moveX: Float = 0f, moveY: Float = 0f, scaleFactor: Float = 1f, rotationDegrees: Float = 0f) {
        val layer = layers.getOrNull(activeLayerIndex) ?: return
        if (layer.locked) return
        if (!transformUndoCheckpointed) {
            transformUndoCheckpointed = checkpointFor("Transform Layer")
        }
        val bounds = when (layer) {
            is ImageLayer -> RectF(layer.bounds)
            is PaintLayer -> RectF(0f, 0f, layer.bitmap.width.toFloat(), layer.bitmap.height.toFloat())
        }
        val center = floatArrayOf(bounds.centerX(), bounds.centerY())
        layer.transform.mapPoints(center)
        layer.transform.postTranslate(moveX, moveY)
        if (scaleFactor != 1f) layer.transform.postScale(scaleFactor, scaleFactor, center[0] + moveX, center[1] + moveY)
        if (rotationDegrees != 0f) layer.transform.postRotate(rotationDegrees, center[0] + moveX, center[1] + moveY)
        invalidate()
    }
    fun getActiveTransformValues(): FloatArray {
        val values = FloatArray(9)
        layers.getOrNull(activeLayerIndex)?.transform?.getValues(values)
        val sx = kotlin.math.hypot(values[Matrix.MSCALE_X].toDouble(), values[Matrix.MSKEW_Y].toDouble()).toFloat().coerceAtLeast(.0001f)
        val angle = Math.toDegrees(kotlin.math.atan2(values[Matrix.MSKEW_Y].toDouble(), values[Matrix.MSCALE_X].toDouble())).toFloat()
        return floatArrayOf(values[Matrix.MTRANS_X], values[Matrix.MTRANS_Y], sx, angle)
    }
    /** Apply the transform and leave transform mode. */
    fun confirmGestureTransform() {
        val wasActive = transformMode
        transformMode = false; transformGesture = TransformGesture.NONE; transformActiveHandle = -1; transformUndoCheckpointed = false
        if (wasActive) { layers.getOrNull(activeLayerIndex)?.let { bakeLayerTransform(it) }; invalidateAllCanvasTiles() }
        invalidate()
    }
    /** Restore the matrix captured when transform mode began. */
    fun cancelGestureTransform() {
        val layer = layers.getOrNull(activeLayerIndex)
        layer?.transform?.set(transformSessionStartMatrix)
        if (transformUndoCheckpointed) layerUndoStack.removeLastOrNull()?.let(::disposeLayerSnapshot)
        transformPivot.set(transformSessionStartPivot.x, transformSessionStartPivot.y)
        transformUndoCheckpointed = false; transformActiveHandle = -1
        transformMode = false; transformGesture = TransformGesture.NONE; invalidate()
    }
    private fun activeTransformBounds(): RectF? {
        val layer = layers.getOrNull(activeLayerIndex) ?: return null
        val b = when (layer) {
            is ImageLayer -> RectF(layer.bounds)
            is PaintLayer -> RectF(0f, 0f, layer.bitmap.width.toFloat(), layer.bitmap.height.toFloat())
        }
        val pts = floatArrayOf(b.left,b.top,b.right,b.top,b.right,b.bottom,b.left,b.bottom)
        layer.transform.mapPoints(pts)
        return RectF(pts.minOf { it }, pts.filterIndexed { i, _ -> i % 2 == 1 }.minOrNull() ?: b.top,
            pts.filterIndexed { i, _ -> i % 2 == 0 }.maxOrNull() ?: b.right, pts.filterIndexed { i, _ -> i % 2 == 1 }.maxOrNull() ?: b.bottom)
    }
    private fun transformLayerBounds(layer: CanvasElement): RectF = when (layer) {
        is ImageLayer -> RectF(layer.bounds)
        is PaintLayer -> RectF(0f, 0f, layer.bitmap.width.toFloat(), layer.bitmap.height.toFloat())
    }

    private fun transformedFramePoints(layer: CanvasElement, matrix: Matrix = layer.transform): FloatArray {
        val b = transformLayerBounds(layer)
        return floatArrayOf(b.left,b.top,b.right,b.top,b.right,b.bottom,b.left,b.bottom).also { matrix.mapPoints(it) }
    }

    private fun frameHandlePoints(pts: FloatArray): List<PointF> = listOf(
        PointF(pts[0],pts[1]), PointF((pts[0]+pts[2])/2f,(pts[1]+pts[3])/2f),
        PointF(pts[2],pts[3]), PointF((pts[2]+pts[4])/2f,(pts[3]+pts[5])/2f),
        PointF(pts[4],pts[5]), PointF((pts[4]+pts[6])/2f,(pts[5]+pts[7])/2f),
        PointF(pts[6],pts[7]), PointF((pts[6]+pts[0])/2f,(pts[7]+pts[1])/2f)
    )

    private fun drawTransformFrame(canvas: Canvas) {
        val layer = layers.getOrNull(activeLayerIndex) ?: return
        val pts = transformedFramePoints(layer)
        val frame = Path().apply { moveTo(pts[0],pts[1]); for (i in 1..3) lineTo(pts[i*2],pts[i*2+1]); close() }
        val zoom = canvasScale().coerceAtLeast(.0001f)
        val invZoom = 1f / zoom
        transformFramePaint.strokeWidth = 2f * invZoom
        canvas.drawPath(frame, transformFramePaint)
        val cx=(pts[0]+pts[2]+pts[4]+pts[6])/4f; val cy=(pts[1]+pts[3]+pts[5]+pts[7])/4f
        val topX=(pts[0]+pts[2])/2f; val topY=(pts[1]+pts[3])/2f
        val vx=topX-cx; val vy=topY-cy; val len=kotlin.math.hypot(vx,vy).coerceAtLeast(1f)
        val rotX=topX+vx/len*34f*invZoom; val rotY=topY+vy/len*34f*invZoom
        canvas.drawLine(topX,topY,rotX,rotY,transformFramePaint)
        val radius=6.5f*invZoom
        frameHandlePoints(pts).forEach { q ->
            canvas.drawCircle(q.x,q.y,radius,transformHandlePaint); canvas.drawCircle(q.x,q.y,radius,transformHandleBorder)
        }
        canvas.drawCircle(rotX,rotY,radius*1.15f,transformHandlePaint)
        canvas.drawCircle(rotX,rotY,radius*1.15f,transformHandleBorder)
        val px=transformPivot.x; val py=transformPivot.y
        canvas.drawCircle(px,py,8f*invZoom,transformFramePaint)
        canvas.drawLine(px-11f*invZoom,py,px+11f*invZoom,py,transformFramePaint)
        canvas.drawLine(px,py-11f*invZoom,px,py+11f*invZoom,transformFramePaint)
        val labelPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; textSize=12f*invZoom; setShadowLayer(3f*invZoom,0f,1f*invZoom,Color.BLACK) }
        canvas.drawText("${transformLayerBounds(layer).width().toInt()} × ${transformLayerBounds(layer).height().toInt()}  ·  ${getActiveTransformValues()[3].toInt()}°", pts[6], pts[7]+22f*invZoom, labelPaint)
    }

    private fun beginTransformGesture(x: Float, y: Float): Boolean {
        val layer=layers.getOrNull(activeLayerIndex) ?: return false
        if (layer.locked || !layer.visible) return true
        val pts=transformedFramePoints(layer)
        val handles=frameHandlePoints(pts)
        val cx=(pts[0]+pts[2]+pts[4]+pts[6])/4f; val cy=(pts[1]+pts[3]+pts[5]+pts[7])/4f
        if (!transformPivot.x.isFinite() || !transformPivot.y.isFinite()) transformPivot.set(cx,cy)
        val topX=(pts[0]+pts[2])/2f; val topY=(pts[1]+pts[3])/2f
        val vx=topX-cx; val vy=topY-cy; val len=kotlin.math.hypot(vx,vy).coerceAtLeast(1f)
        val radius=24f/canvasScale().coerceAtLeast(.0001f)
        val rotX=topX+vx/len*34f/canvasScale().coerceAtLeast(.0001f)
        val rotY=topY+vy/len*34f/canvasScale().coerceAtLeast(.0001f)
        fun near(px:Float,py:Float)=kotlin.math.hypot(x-px,y-py)<radius
        transformActiveHandle = when {
            near(transformPivot.x,transformPivot.y) -> 9
            near(rotX,rotY) -> 8
            else -> handles.indexOfFirst { near(it.x,it.y) }
        }
        transformGesture = when (transformActiveHandle) {
            8 -> TransformGesture.ROTATE
            9 -> TransformGesture.PIVOT
            0,2,4,6 -> TransformGesture.SCALE_BOTH
            1,5 -> TransformGesture.SCALE_Y
            3,7 -> TransformGesture.SCALE_X
            else -> if (pointInFrame(x,y,pts)) TransformGesture.MOVE else TransformGesture.NONE
        }
        if (transformGesture == TransformGesture.NONE) return false
        transformStartX=x; transformStartY=y
        transformStartMatrix=Matrix(layer.transform)
        transformCenter=PointF(cx,cy)
        transformStartPivot=PointF(transformPivot.x,transformPivot.y)
        transformStartDistance=kotlin.math.hypot(x-transformPivot.x,y-transformPivot.y).coerceAtLeast(1f)
        transformStartPointerAngle=Math.toDegrees(kotlin.math.atan2((y-transformPivot.y).toDouble(),(x-transformPivot.x).toDouble())).toFloat()
        if (!transformUndoCheckpointed) {
            transformUndoCheckpointed = checkpointFor("Transform Layer")
        }
        return true
    }

    private fun pointInFrame(x:Float,y:Float,pts:FloatArray):Boolean {
        val inverse=Matrix(); val layer=layers.getOrNull(activeLayerIndex) ?: return false
        if (!layer.transform.invert(inverse)) return false
        val p=floatArrayOf(x,y); inverse.mapPoints(p); val b=transformLayerBounds(layer)
        return b.contains(p[0],p[1])
    }

    private fun updateTransformGesture(x:Float,y:Float) {
        val layer=layers.getOrNull(activeLayerIndex) ?: return
        layer.transform.set(transformStartMatrix)
        when(transformGesture) {
            TransformGesture.MOVE -> layer.transform.postTranslate(x-transformStartX,y-transformStartY)
            TransformGesture.PIVOT -> transformPivot.set(x,y)
            TransformGesture.ROTATE -> {
                val delta = Math.toDegrees(kotlin.math.atan2((y-transformPivot.y).toDouble(),(x-transformPivot.x).toDouble())).toFloat()-transformStartPointerAngle
                val startValues = FloatArray(9).also { transformStartMatrix.getValues(it) }
                val startAngle = Math.toDegrees(kotlin.math.atan2(startValues[Matrix.MSKEW_Y].toDouble(), startValues[Matrix.MSCALE_X].toDouble())).toFloat()
                val requested = CanvasAngleMath.normalizeDegrees(startAngle + delta)
                val applied = onTransformRotationChanged?.invoke(requested, true) ?: requested
                layer.transform.postRotate(CanvasAngleMath.normalizeDegrees(applied - startAngle),transformPivot.x,transformPivot.y)
            }
            TransformGesture.SCALE_X, TransformGesture.SCALE_Y, TransformGesture.SCALE_BOTH -> {
                val pts=transformedFramePoints(layer,transformStartMatrix)
                val handles=frameHandlePoints(pts)
                val moving=handles.getOrNull(transformActiveHandle) ?: return
                val anchor=when(transformActiveHandle) {
                    0 -> handles[4]; 1 -> handles[5]; 2 -> handles[6]; 3 -> handles[7]
                    4 -> handles[0]; 5 -> handles[1]; 6 -> handles[2]; 7 -> handles[3]; else -> return
                }
                val vx=pts[2]-pts[0]; val vy=pts[3]-pts[1]
                val wx=pts[6]-pts[0]; val wy=pts[7]-pts[1]
                val xLen=kotlin.math.hypot(vx,vy).coerceAtLeast(1f); val yLen=kotlin.math.hypot(wx,wy).coerceAtLeast(1f)
                val ux=vx/xLen; val uy=vy/xLen; val vx2=wx/yLen; val vy2=wy/yLen
                val dx=x-anchor.x; val dy=y-anchor.y
                val startDx=moving.x-anchor.x; val startDy=moving.y-anchor.y
                val sx=(((dx*ux+dy*uy)/(startDx*ux+startDy*uy).let { if(kotlin.math.abs(it)<1f) 1f else it })).coerceIn(.05f,20f)
                val sy=(((dx*vx2+dy*vy2)/(startDx*vx2+startDy*vy2).let { if(kotlin.math.abs(it)<1f) 1f else it })).coerceIn(.05f,20f)
                val scaleX=if(transformGesture==TransformGesture.SCALE_Y) 1f else sx
                val scaleY=if(transformGesture==TransformGesture.SCALE_X) 1f else sy
                val finalX=if(keepTransformAspect && transformGesture==TransformGesture.SCALE_BOTH) minOf(scaleX,scaleY) else scaleX
                val finalY=if(keepTransformAspect && transformGesture==TransformGesture.SCALE_BOTH) finalX else scaleY
                layer.transform.postScale(finalX,finalY,anchor.x,anchor.y)
            }
            TransformGesture.NONE -> Unit
        }
        invalidate()
    }

    var keepTransformAspect: Boolean = false
        set(value) { field=value; invalidate() }

    private fun drawVectorSelection(canvas: Canvas) {
        val boundsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(40,150,255); style = Paint.Style.STROKE; strokeWidth = 1.5f; pathEffect = DashPathEffect(floatArrayOf(6f,4f),0f) }
        val nodePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val nodeEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(25,120,240); style = Paint.Style.STROKE; strokeWidth = 1.5f }
        vectorDocument.layers.flatMap { it.objects }.filter { it.id in selectedVectorIds }.forEach { obj ->
            canvas.drawRect(obj.bounds(), boundsPaint)
            if (vectorVertexEdit) {
                val handleLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.rgb(80,170,255); style=Paint.Style.STROKE; strokeWidth=1.4f }
                val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.rgb(255,190,70); style=Paint.Style.FILL }
                obj.commands.forEachIndexed { index, command ->
                    val anchor = when(command) { is VectorCommand.Move -> PointF(command.x,command.y); is VectorCommand.Line -> PointF(command.x,command.y); is VectorCommand.Quad -> PointF(command.x,command.y); is VectorCommand.Cubic -> PointF(command.x,command.y); VectorCommand.Close -> null }
                    anchor?.let { canvas.drawCircle(it.x,it.y,5f,nodePaint); canvas.drawCircle(it.x,it.y,5f,nodeEdge) }
                    when(command) {
                        is VectorCommand.Quad -> { canvas.drawLine(command.cx,command.cy,command.x,command.y,handleLine); canvas.drawCircle(command.cx,command.cy,4f,handleFill) }
                        is VectorCommand.Cubic -> { canvas.drawLine(command.c1x,command.c1y,command.x,command.y,handleLine); canvas.drawLine(command.c2x,command.c2y,command.x,command.y,handleLine); canvas.drawCircle(command.c1x,command.c1y,4f,handleFill); canvas.drawCircle(command.c2x,command.c2y,4f,handleFill) }
                        else -> Unit
                    }
                }
            }
        }
    }
    private fun findVectorObject(x: Float, y: Float): VectorObject? {
        val all = vectorDocument.layers.asReversed().filter { it.visible }.flatMap { it.objects.asReversed() }.filter { it.visible }
        return all.firstOrNull { obj ->
            val b = obj.bounds(); b.inset(-maxOf(12f,obj.style.strokeWidth*2f),-maxOf(12f,obj.style.strokeWidth*2f)); b.contains(x,y)
        }
    }
    private fun nearestVectorVertex(obj: VectorObject, x: Float, y: Float): Int? {
        var best = -1; var distance = 18f
        obj.commands.forEachIndexed { index, c -> val p = when(c) { is VectorCommand.Move -> PointF(c.x,c.y); is VectorCommand.Line -> PointF(c.x,c.y); is VectorCommand.Quad -> PointF(c.x,c.y); is VectorCommand.Cubic -> PointF(c.x,c.y); VectorCommand.Close -> null }; if (p != null) { val d = kotlin.math.hypot(p.x-x,p.y-y); if (d < distance) { distance=d; best=index } } }
        return best.takeIf { it >= 0 }
    }

    private fun nearestVectorHandle(obj: VectorObject, x: Float, y: Float): Triple<Int,Int,Float>? {
        var best: Triple<Int,Int,Float>? = null
        obj.commands.forEachIndexed { index, command ->
            val handles = when(command) {
                is VectorCommand.Quad -> listOf(1 to PointF(command.cx,command.cy))
                is VectorCommand.Cubic -> listOf(2 to PointF(command.c1x,command.c1y), 3 to PointF(command.c2x,command.c2y))
                else -> emptyList()
            }
            handles.forEach { (kind,p) -> val d=kotlin.math.hypot(p.x-x,p.y-y); if(d < (best?.third ?: 20f)) best=Triple(index,kind,d) }
        }
        return best?.takeIf { it.third <= 20f }
    }
    private fun moveVectorHandle(obj: VectorObject, index: Int, kind: Int, dx: Float, dy: Float) {
        if(index !in obj.commands.indices) return
        val old = obj.commands[index]
        obj.commands[index] = when(old) {
            is VectorCommand.Quad -> if(kind==1) old.copy(cx=old.cx+dx,cy=old.cy+dy) else old
            is VectorCommand.Cubic -> {
                val ax = old.x; val ay = old.y
                val movedX = if(kind==2) old.c1x+dx else old.c2x+dx
                val movedY = if(kind==2) old.c1y+dy else old.c2y+dy
                if (vectorHandleMode == "ANGULAR") {
                    if(kind==2) old.copy(c1x=movedX,c1y=movedY) else old.copy(c2x=movedX,c2y=movedY)
                } else {
                    val otherX = if(kind==2) old.c2x else old.c1x
                    val otherY = if(kind==2) old.c2y else old.c1y
                    val vx=movedX-ax; val vy=movedY-ay
                    val len=kotlin.math.hypot(vx.toDouble(),vy.toDouble()).toFloat().coerceAtLeast(0.001f)
                    val oldLen=kotlin.math.hypot((otherX-ax).toDouble(),(otherY-ay).toDouble()).toFloat()
                    val ux=vx/len; val uy=vy/len
                    val oppositeLen=if(vectorHandleMode=="SMOOTH") len else oldLen
                    if(kind==2) old.copy(c1x=movedX,c1y=movedY,c2x=ax-ux*oppositeLen,c2y=ay-uy*oppositeLen)
                    else old.copy(c2x=movedX,c2y=movedY,c1x=ax-ux*oppositeLen,c1y=ay-uy*oppositeLen)
                }
            }
            else -> old
        }
        invalidate()
    }

    private fun moveVectorObjects(dx: Float, dy: Float) {
        vectorDocument.layers.forEach { layer -> if (!layer.locked) layer.objects.filter { it.id in selectedVectorIds }.forEach { obj ->
            obj.commands.indices.forEach { i -> obj.commands[i] = when(val c=obj.commands[i]) {
                is VectorCommand.Move -> c.copy(x=c.x+dx,y=c.y+dy)
                is VectorCommand.Line -> c.copy(x=c.x+dx,y=c.y+dy)
                is VectorCommand.Quad -> c.copy(cx=c.cx+dx,cy=c.cy+dy,x=c.x+dx,y=c.y+dy)
                is VectorCommand.Cubic -> c.copy(c1x=c.c1x+dx,c1y=c.c1y+dy,c2x=c.c2x+dx,c2y=c.c2y+dy,x=c.x+dx,y=c.y+dy)
                VectorCommand.Close -> c
            } }
        } }; invalidate()
    }
    private fun moveVectorVertex(obj: VectorObject, index: Int, dx: Float, dy: Float) {
        if (index !in obj.commands.indices) return
        obj.commands[index] = when(val c=obj.commands[index]) {
            is VectorCommand.Move -> c.copy(x=c.x+dx,y=c.y+dy)
            is VectorCommand.Line -> c.copy(x=c.x+dx,y=c.y+dy)
            is VectorCommand.Quad -> c.copy(x=c.x+dx,y=c.y+dy)
            is VectorCommand.Cubic -> c.copy(x=c.x+dx,y=c.y+dy)
            VectorCommand.Close -> c
        }; invalidate()
    }
    fun addAnchorToSelectedVector(): Boolean {
        val obj = vectorDocument.layers.asSequence().filter { !it.locked }.flatMap { it.objects.asSequence() }.firstOrNull { it.id in selectedVectorIds } ?: return false
        checkpointFor("Add Vector Anchor")
        val index = obj.addAnchorOnLongestLine() ?: return false
        selectedVectorNodeIndex = index; vectorVertexEdit = true; invalidate(); return true
    }
    fun deleteSelectedVectorAnchor(): Boolean {
        val obj = vectorDocument.layers.asSequence().filter { !it.locked }.flatMap { it.objects.asSequence() }.firstOrNull { it.id in selectedVectorIds } ?: return false
        val index = selectedVectorNodeIndex ?: return false
        checkpointFor("Delete Vector Anchor")
        val changed = obj.deleteAnchor(index)
        if (changed) { selectedVectorNodeIndex = null; invalidate() }
        return changed
    }
    fun convertSelectedVectorAnchorToSmooth(): Boolean = convertSelectedVectorAnchor(true)
    fun convertSelectedVectorAnchorToCorner(): Boolean = convertSelectedVectorAnchor(false)
    private fun convertSelectedVectorAnchor(smooth: Boolean): Boolean {
        val obj = vectorDocument.layers.asSequence().filter { !it.locked }.flatMap { it.objects.asSequence() }.firstOrNull { it.id in selectedVectorIds } ?: return false
        val index = selectedVectorNodeIndex ?: return false
        checkpointFor(if (smooth) "Smooth Vector Node" else "Corner Vector Node")
        val changed = if (smooth) obj.convertAnchorToSmooth(index) else obj.convertAnchorToCorner(index)
        if (changed) invalidate()
        return changed
    }
    fun updateVectorHandleMode(mode: String) { vectorHandleMode = mode.uppercase().let { if(it in listOf("SMOOTH","NORMAL","ANGULAR")) it else "SMOOTH" }; invalidate() }
    fun simplifySelectedVector(tolerance: Float = 2.5f): Int {
        var removed=0
        vectorDocument.layers.filter { !it.locked }.flatMap { it.objects }.filter { it.id in selectedVectorIds }.forEach { obj ->
            val cmds=obj.commands.toList(); if(cmds.size<4) return@forEach
            val keep=BooleanArray(cmds.size) { true }
            // Simplify only runs of line anchors; curve commands and contour boundaries are preserved.
            var start=0
            while(start<cmds.size){
                if(cmds[start] !is VectorCommand.Move && cmds[start] !is VectorCommand.Line){start++;continue}
                var end=start+1
                while(end<cmds.size && cmds[end] is VectorCommand.Line) end++
                if(end-start>2){
                    val a=cmds[start]; val b=cmds[end-1]
                    fun pt(c:VectorCommand)=when(c){is VectorCommand.Move->PointF(c.x,c.y);is VectorCommand.Line->PointF(c.x,c.y);else->PointF(0f,0f)}
                    val p0=pt(a); val p1=pt(b)
                    for(i in start+1 until end-1){val q=pt(cmds[i]); val (d,_)=segmentDistance(q.x,q.y,p0,p1); if(d<=tolerance) keep[i]=false}
                }
                start=end
            }
            val reduced=cmds.filterIndexed { i, _ -> keep[i] }
            removed += cmds.size-reduced.size
            if(reduced.size<cmds.size){ checkpointFor("Simplify Vector Path"); obj.commands.clear(); obj.commands.addAll(reduced) }
        }
        invalidate(); return removed
    }
    fun updateSelectedVectorStyle(color: Int? = null, width: Float? = null, alpha: Int? = null): Boolean {
        val objects=vectorDocument.layers.filter { !it.locked }.flatMap { it.objects }.filter { it.id in selectedVectorIds }
        if(objects.isEmpty()) return false
        checkpointFor("Change Vector Brush Properties")
        objects.forEach { o -> color?.let { o.style.strokeColor=it }; width?.let { o.style.strokeWidth=it.coerceIn(0.25f,256f) }; alpha?.let { o.style.alpha=it.coerceIn(0,255) } }
        invalidate(); return true
    }
    fun clearVectorSelection() { selectedVectorIds.clear(); vectorActiveVertex=null; vectorActiveHandle=null; selectedVectorNodeIndex=null; invalidate() }
    fun selectAllVectorObjects() { selectedVectorIds.clear(); vectorDocument.layers.forEach { l -> l.objects.filter { it.visible }.forEach { selectedVectorIds.add(it.id) } }; invalidate() }
    fun deleteSelectedVectorObjects(): Boolean { if (selectedVectorIds.isEmpty()) return false; checkpointFor("Delete Vector Objects"); vectorDocument.layers.forEach { it.objects.removeAll { o -> o.id in selectedVectorIds } }; clearVectorSelection(); return true }
    fun duplicateSelectedVectorObjects(): Int { if (selectedVectorIds.isEmpty()) return 0; checkpointFor("Duplicate Vector Objects"); var count=0; vectorDocument.layers.forEach { layer -> if (!layer.locked) layer.objects.filter { it.id in selectedVectorIds }.toList().forEach { original -> val copy=VectorObject(name=original.name+" copy",commands=original.commands.toMutableList(),style=original.style.copy(),visible=original.visible); copy.commands.indices.forEach { i -> val c=copy.commands[i]; copy.commands[i]=when(c){ is VectorCommand.Move -> c.copy(x=c.x+12,y=c.y+12); is VectorCommand.Line -> c.copy(x=c.x+12,y=c.y+12); is VectorCommand.Quad -> c.copy(cx=c.cx+12,cy=c.cy+12,x=c.x+12,y=c.y+12); is VectorCommand.Cubic -> c.copy(c1x=c.c1x+12,c1y=c.c1y+12,c2x=c.c2x+12,c2y=c.c2y+12,x=c.x+12,y=c.y+12); VectorCommand.Close -> c } }; layer.objects.add(copy); count++ } }; invalidate(); return count }
    fun moveSelectedVectorToFront() { if (selectedVectorIds.isEmpty()) return; checkpointFor("Move Vector Forward"); vectorDocument.layers.forEach { l -> val picked=l.objects.filter { it.id in selectedVectorIds }; l.objects.removeAll { it.id in selectedVectorIds }; l.objects.addAll(picked) }; invalidate() }
    fun moveSelectedVectorToBack() { if (selectedVectorIds.isEmpty()) return; checkpointFor("Move Vector Backward"); vectorDocument.layers.forEach { l -> val picked=l.objects.filter { it.id in selectedVectorIds }; l.objects.removeAll { it.id in selectedVectorIds }; l.objects.addAll(0,picked) }; invalidate() }
    fun transformSelectedVector(scaleFactor: Float = 1f, rotationDegrees: Float = 0f) {
        val objects=vectorDocument.layers.flatMap { it.objects }.filter { it.id in selectedVectorIds }
        if(objects.isEmpty()) return
        checkpointFor("Transform Vector Objects")
        val left=objects.minOf { it.bounds().left }; val right=objects.maxOf { it.bounds().right }; val top=objects.minOf { it.bounds().top }; val bottom=objects.maxOf { it.bounds().bottom }
        val cx=(left+right)/2f; val cy=(top+bottom)/2f; val radians=Math.toRadians(rotationDegrees.toDouble()); val co=kotlin.math.cos(radians).toFloat(); val si=kotlin.math.sin(radians).toFloat()
        fun point(x:Float,y:Float):Pair<Float,Float> { val sx=(x-cx)*scaleFactor; val sy=(y-cy)*scaleFactor; return Pair(cx+sx*co-sy*si,cy+sx*si+sy*co) }
        objects.forEach { obj -> obj.commands.indices.forEach { i -> obj.commands[i]=when(val c=obj.commands[i]) {
            is VectorCommand.Move -> point(c.x,c.y).let { c.copy(x=it.first,y=it.second) }
            is VectorCommand.Line -> point(c.x,c.y).let { c.copy(x=it.first,y=it.second) }
            is VectorCommand.Quad -> { val a=point(c.cx,c.cy); val b=point(c.x,c.y); c.copy(cx=a.first,cy=a.second,x=b.first,y=b.second) }
            is VectorCommand.Cubic -> { val a=point(c.c1x,c.c1y); val b=point(c.c2x,c.c2y); val d=point(c.x,c.y); c.copy(c1x=a.first,c1y=a.second,c2x=b.first,c2y=b.second,x=d.first,y=d.second) }
            VectorCommand.Close -> c
        } } }; invalidate()
    }
    fun flipSelectedVector(horizontal: Boolean) {
        if (selectedVectorIds.isEmpty()) return
        checkpointFor("Flip Vector Objects")
        vectorDocument.layers.forEach { layer ->
            val objects = layer.objects.filter { it.id in selectedVectorIds }
            if (objects.isEmpty()) return@forEach
            val left = objects.minOf { it.bounds().left }
            val right = objects.maxOf { it.bounds().right }
            val top = objects.minOf { it.bounds().top }
            val bottom = objects.maxOf { it.bounds().bottom }
            val centerX = (left + right) / 2f
            val centerY = (top + bottom) / 2f
            objects.forEach { obj ->
                obj.commands.indices.forEach { index ->
                    val command = obj.commands[index]
                    fun flipX(x: Float) = if (horizontal) 2f * centerX - x else x
                    fun flipY(y: Float) = if (!horizontal) 2f * centerY - y else y
                    obj.commands[index] = when (command) {
                        is VectorCommand.Move -> command.copy(x = flipX(command.x), y = flipY(command.y))
                        is VectorCommand.Line -> command.copy(x = flipX(command.x), y = flipY(command.y))
                        is VectorCommand.Quad -> command.copy(cx = flipX(command.cx), cy = flipY(command.cy), x = flipX(command.x), y = flipY(command.y))
                        is VectorCommand.Cubic -> command.copy(c1x = flipX(command.c1x), c1y = flipY(command.c1y), c2x = flipX(command.c2x), c2y = flipY(command.c2y), x = flipX(command.x), y = flipY(command.y))
                        VectorCommand.Close -> command
                    }
                }
            }
        }
        invalidate()
    }

    private fun vectorPolyline(obj: VectorObject): List<PointF> {
        val path = obj.toPath()
        val measure = android.graphics.PathMeasure(path, false)
        val points = mutableListOf<PointF>()
        do {
            val length = measure.length
            val steps = kotlin.math.ceil(length / 4f).toInt().coerceAtLeast(1)
            val pos = FloatArray(2)
            for (i in 0..steps) {
                if (measure.getPosTan(length * i / steps, pos, null)) {
                    val point = PointF(pos[0], pos[1])
                    if (points.isEmpty() || kotlin.math.hypot(points.last().x-point.x, points.last().y-point.y) > 0.5f) points.add(point)
                }
            }
        } while (measure.nextContour())
        return points
    }
    private fun segmentDistance(px:Float, py:Float, a:PointF, b:PointF): Pair<Float,Float> {
        val dx=b.x-a.x; val dy=b.y-a.y; val den=dx*dx+dy*dy
        val t=if(den<=0.0001f) 0f else (((px-a.x)*dx+(py-a.y)*dy)/den).coerceIn(0f,1f)
        return Pair(kotlin.math.hypot(px-(a.x+t*dx),py-(a.y+t*dy)),t)
    }
    private fun segmentIntersection(a:PointF,b:PointF,c:PointF,d:PointF): PointF? {
        val rx=b.x-a.x; val ry=b.y-a.y; val sx=d.x-c.x; val sy=d.y-c.y
        val den=rx*sy-ry*sx
        if(kotlin.math.abs(den)<0.0001f) return null
        val qx=c.x-a.x; val qy=c.y-a.y
        val t=(qx*sy-qy*sx)/den; val u=(qx*ry-qy*rx)/den
        return if(t in 0f..1f && u in 0f..1f) PointF(a.x+t*rx,a.y+t*ry) else null
    }
    /** Entire Line removes the hit object. Up to Intersection cuts the nearest intersecting span. */
    fun eraseVectorAt(x:Float,y:Float): Boolean {
        val target = findVectorObject(x,y) ?: return false
        val layer = vectorDocument.layers.firstOrNull { it.objects.any { o -> o.id==target.id } } ?: return false
        if(layer.locked) return false
        if(vectorEraserMode == "Entire Line") {
            if (!vectorEraseCheckpointed) { checkpointFor("Erase Vector"); vectorEraseCheckpointed = true }
            layer.objects.removeAll { it.id==target.id }; selectedVectorIds.remove(target.id); invalidate(); return true
        }
        if(vectorEraserMode == "Partial Erasing") {
            if (!vectorEraseCheckpointed) { checkpointFor("Partial Vector Erase"); vectorEraseCheckpointed = true }
            val changed=target.eraseAlong(listOf(PointF(x,y)),vectorEraserSize.coerceAtLeast(1f))
            if(changed){ if(target.commands.isEmpty()) layer.objects.remove(target); invalidate() }
            return changed
        }
        val pts=vectorPolyline(target)
        if(pts.size<2) return false
        var hitSeg=-1; var hitT=0f; var hitDist=vectorEraserSize.coerceAtLeast(4f)
        for(i in 0 until pts.lastIndex) { val (d,t)=segmentDistance(x,y,pts[i],pts[i+1]); if(d<hitDist){hitDist=d;hitSeg=i;hitT=t} }
        if(hitSeg<0) return false
        val hitAlong=hitSeg+hitT
        var bestAlong=Float.POSITIVE_INFINITY; var bestPoint:PointF?=null
        val others=vectorDocument.layers.filter { it.visible }.flatMap { it.objects }.filter { it.id!=target.id && it.visible }
        for(other in others) {
            val op=vectorPolyline(other)
            for(i in 0 until pts.lastIndex) for(j in 0 until op.lastIndex) {
                val cross=segmentIntersection(pts[i],pts[i+1],op[j],op[j+1]) ?: continue
                val along=i+segmentDistance(cross.x,cross.y,pts[i],pts[i+1]).second
                val delta=kotlin.math.abs(along-hitAlong)
                if(delta>0.25f && delta<bestAlong){bestAlong=delta;bestPoint=cross}
            }
        }
        val cross=bestPoint ?: return false
        if (!vectorEraseCheckpointed) { checkpointFor("Erase Vector"); vectorEraseCheckpointed = true }
        var crossAlong=0f; var minD=Float.POSITIVE_INFINITY
        for(i in 0 until pts.lastIndex){val(d,t)=segmentDistance(cross.x,cross.y,pts[i],pts[i+1]);if(d<minD){minD=d;crossAlong=i+t}}
        val lo=minOf(hitAlong,crossAlong); val hi=maxOf(hitAlong,crossAlong)
        val kept=mutableListOf<VectorCommand>(); var active=false
        for(i in 0..pts.lastIndex){ val at=i.toFloat(); val keep=at<lo || at>hi
            if(keep){ if(!active){kept.add(VectorCommand.Move(pts[i].x,pts[i].y));active=true}else kept.add(VectorCommand.Line(pts[i].x,pts[i].y)) }
            else active=false
        }
        if(kept.none { it is VectorCommand.Line }) return false
        target.commands.clear(); target.commands.addAll(kept); invalidate(); return true
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (activeTool in setOf(CanvasTool.BRUSH, CanvasTool.SMUDGE, CanvasTool.SOFTEN) &&
            (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS || event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE)) {
            when (event.actionMasked) {
                MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                    val point = screenToDocument(event.x, event.y)
                    lastX = point.x; lastY = point.y
                    brushCursorVisible = true
                    invalidate()
                }
                MotionEvent.ACTION_HOVER_EXIT -> { brushCursorVisible = false; invalidate() }
            }
        }
        return super.onHoverEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (gradientCanvasEditLayerId == null && handleViewportGesture(event)) return true
        val scale = canvasScale().coerceAtLeast(0.0001f)
        val docPoint = screenToDocument(event.x, event.y)
        val docX = docPoint.x
        val docY = docPoint.y
        if (gradientCanvasEditLayerId != null) return handleGradientCanvasEdit(event, docX, docY)
        if (handleStage27GuideEdit(event.actionMasked, docX, docY)) return true
        if (!shapeBrushReplay && activeTool == CanvasTool.VECTOR_SHAPE && shapeToolState?.let { it.activeShape != "OFF" || it.smartShapeEnabled } == true) {
            return handleShapeToolTouch(event, docX, docY)
        }
        if (activeTool == CanvasTool.VECTOR_PEN) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    vectorPenPoints.clear()
                    vectorPenPoints.add(PointF(docX, docY))
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val last = vectorPenPoints.lastOrNull()
                    if (last == null || kotlin.math.hypot(docX-last.x, docY-last.y) >= 1.5f) {
                        vectorPenPoints.add(PointF(docX, docY))
                        invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (vectorPenPoints.isNotEmpty()) {
                        checkpointFor("Draw Vector Pen")
                        val points = vectorPenPoints.toList()
                        val commands = mutableListOf<VectorCommand>(VectorCommand.Move(points.first().x, points.first().y))
                        if (points.size == 2) commands.add(VectorCommand.Line(points.last().x, points.last().y))
                        else if (points.size > 2) {
                            // Catmull-Rom to cubic Bézier conversion creates smooth editable segments.
                            for (i in 0 until points.lastIndex) {
                                val p0=points[(i-1).coerceAtLeast(0)]; val p1=points[i]
                                val p2=points[i+1]; val p3=points[(i+2).coerceAtMost(points.lastIndex)]
                                val c1x=p1.x+(p2.x-p0.x)/6f; val c1y=p1.y+(p2.y-p0.y)/6f
                                val c2x=p2.x-(p3.x-p1.x)/6f; val c2y=p2.y-(p3.y-p1.y)/6f
                                commands.add(VectorCommand.Cubic(c1x,c1y,c2x,c2y,p2.x,p2.y))
                            }
                        }
                        addVectorPath(commands, VectorStyle(strokeColor=brushColor, fillColor=null, strokeWidth=brushSize, cap=Paint.Cap.ROUND, join=Paint.Join.ROUND), "Vector Pen")
                    }
                    vectorPenPoints.clear()
                    performClick(); invalidate(); return true
                }
                MotionEvent.ACTION_CANCEL -> { vectorPenPoints.clear(); invalidate(); return true }
            }
            return true
        }
        if (activeTool == CanvasTool.VECTOR_ERASER) {
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { vectorEraseCheckpointed = false; eraseVectorAt(docX,docY); return true }
                MotionEvent.ACTION_MOVE -> { eraseVectorAt(docX,docY); return true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { vectorEraseCheckpointed = false; performClick(); invalidate(); return true }
            }
            return true
        }
        if (activeTool == CanvasTool.VECTOR_SELECT) {
            when(event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    vectorDragStartX=docX; vectorDragStartY=docY; vectorDragLastX=docX; vectorDragLastY=docY
                    vectorDragCheckpointed = false
                    val obj = if (vectorVertexEdit) vectorDocument.layers.flatMap { it.objects }.firstOrNull { it.id in selectedVectorIds } else null
                    if (obj != null) { val handle=nearestVectorHandle(obj,docX,docY); if(handle!=null) vectorActiveHandle=Triple(obj.id,handle.first,handle.second) else { val vertex=nearestVectorVertex(obj,docX,docY); vectorActiveVertex=vertex?.let { obj.id to it }; if (vertex != null) selectedVectorNodeIndex = vertex } }
                    if (vectorActiveVertex == null) {
                        val hit=findVectorObject(docX,docY)
                        if (hit != null) { if (!vectorMultiSelect) selectedVectorIds.clear(); if (vectorMultiSelect && hit.id in selectedVectorIds) selectedVectorIds.remove(hit.id) else selectedVectorIds.add(hit.id) }
                        else if (!vectorMultiSelect) selectedVectorIds.clear()
                    }
                    invalidate(); return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx=docX-vectorDragLastX; val dy=docY-vectorDragLastY
                    val vertex=vectorActiveVertex
                    val handle=vectorActiveHandle
                    val willMove = (vectorVertexEdit && (vertex != null || handle != null)) || selectedVectorIds.isNotEmpty()
                    if (willMove && (kotlin.math.abs(dx) > 0.001f || kotlin.math.abs(dy) > 0.001f) && !vectorDragCheckpointed) {
                        checkpointFor("Move Vector Objects")
                        vectorDragCheckpointed = true
                    }
                    if (vectorVertexEdit && handle != null) vectorDocument.layers.asSequence().flatMap { it.objects.asSequence() }.firstOrNull { it.id==handle.first }?.let { moveVectorHandle(it,handle.second,handle.third,dx,dy) }
                    else if (vectorVertexEdit && vertex != null) vectorDocument.layers.asSequence().flatMap { it.objects.asSequence() }.firstOrNull { it.id==vertex.first }?.let { moveVectorVertex(it,vertex.second,dx,dy) }
                    else if (selectedVectorIds.isNotEmpty()) moveVectorObjects(dx,dy)
                    vectorDragLastX=docX; vectorDragLastY=docY; return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { vectorDragCheckpointed = false; vectorActiveVertex=null; vectorActiveHandle=null; performClick(); invalidate(); return true }
            }
            return true
        }
        if (selectionTransformMode) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { selectionGestureStartMatrix.set(selectionTransformMatrix); selectionGestureStartX=docX; selectionGestureStartY=docY; return true }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount >= 2) {
                        val p0 = screenToDocument(event.getX(0), event.getY(0)); val x0=p0.x; val y0=p0.y
                        val p1 = screenToDocument(event.getX(1), event.getY(1)); val x1=p1.x; val y1=p1.y
                        selectionGestureStartMatrix.set(selectionTransformMatrix); selectionGestureStartMid=PointF((x0+x1)/2f,(y0+y1)/2f)
                        selectionGestureStartDistance=kotlin.math.hypot(x1-x0,y1-y0).coerceAtLeast(1f)
                        selectionGestureStartAngle=Math.toDegrees(kotlin.math.atan2((y1-y0).toDouble(),(x1-x0).toDouble())).toFloat()
                    }; return true
                }
                MotionEvent.ACTION_MOVE -> { updateSelectionTransform(event,scale); return true }
                MotionEvent.ACTION_POINTER_UP -> { selectionGestureStartMatrix.set(selectionTransformMatrix); selectionGestureStartX=docX; selectionGestureStartY=docY; return true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { performClick(); return true }
            }
            return true
        }
        if (meshMode) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val e = meshEngine; var best = 24f * resources.displayMetrics.density / scale; meshActivePoint = -1
                    if (e != null) for (i in 0 until e.pointCount) { val d = kotlin.math.hypot(docX - e.pointX(i), docY - e.pointY(i)); if (d < best) { best = d; meshActivePoint = i } }
                    if (e != null && meshActivePoint >= 0) { meshGrabDx = e.pointX(meshActivePoint) - docX; meshGrabDy = e.pointY(meshActivePoint) - docY }
                    return true
                }
                MotionEvent.ACTION_MOVE -> { if (meshActivePoint >= 0) { meshEngine?.movePoint(meshActivePoint, docX + meshGrabDx, docY + meshGrabDy); invalidate() }; return true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { meshActivePoint = -1; performClick(); return true }
            }
            return true
        }
        if (perspectiveMode) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    // Finger-sized grab zone (about 28dp on screen whatever the zoom) instead of a fixed 28 document pixels.
                    var best = 28f * resources.displayMetrics.density / scale; perspectiveActiveCorner = -1
                    for (i in 0..3) { val d=kotlin.math.hypot(docX-perspectiveQuad[i*2], docY-perspectiveQuad[i*2+1]); if (d < best) { best=d; perspectiveActiveCorner=i } }
                    if (perspectiveActiveCorner >= 0) { perspectiveGrabDx = perspectiveQuad[perspectiveActiveCorner*2] - docX; perspectiveGrabDy = perspectiveQuad[perspectiveActiveCorner*2+1] - docY }
                    return true
                }
                MotionEvent.ACTION_MOVE -> { updatePerspectiveCorner(docX, docY); return true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { perspectiveActiveCorner=-1; performClick(); return true }
            }
            return true
        }
        if (transformMode) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); return beginTransformGesture(docX,docY) }
                MotionEvent.ACTION_MOVE -> { if (transformGesture != TransformGesture.NONE) updateTransformGesture(docX,docY); return true }
                MotionEvent.ACTION_UP -> {
                    if (transformGesture == TransformGesture.ROTATE) {
                        val values = FloatArray(9).also { layers.getOrNull(activeLayerIndex)?.transform?.getValues(it) }
                        val angle = Math.toDegrees(kotlin.math.atan2(values[Matrix.MSKEW_Y].toDouble(), values[Matrix.MSCALE_X].toDouble())).toFloat()
                        onTransformRotationChanged?.invoke(CanvasAngleMath.normalizeDegrees(angle), false)
                    }
                    if (transformGesture != TransformGesture.NONE) { transformGesture=TransformGesture.NONE; transformActiveHandle=-1; transformUndoCheckpointed=false; performClick(); invalidate(); publishHistoryState() }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (transformGesture == TransformGesture.ROTATE) {
                        val startValues = FloatArray(9).also { transformStartMatrix.getValues(it) }
                        val startAngle = Math.toDegrees(kotlin.math.atan2(startValues[Matrix.MSKEW_Y].toDouble(), startValues[Matrix.MSCALE_X].toDouble())).toFloat()
                        onTransformRotationChanged?.invoke(CanvasAngleMath.normalizeDegrees(startAngle), false)
                    }
                    if (transformUndoCheckpointed) {
                        layers.getOrNull(activeLayerIndex)?.transform?.set(transformStartMatrix)
                        layerUndoStack.removeLastOrNull()?.let(::disposeLayerSnapshot)
                        transformPivot.set(transformStartPivot.x, transformStartPivot.y)
                    }
                    transformGesture=TransformGesture.NONE; transformActiveHandle=-1; transformUndoCheckpointed=false; invalidate(); return true
                }
            }
            return true
        }
        val bitmap = activeBitmap ?: artwork ?: return true
        if (activeTool == CanvasTool.POLYGONAL_LASSO) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                val now = event.eventTime
                val closeToStart = lassoPoints.size >= 3 && lassoPoints.firstOrNull()?.let { kotlin.math.hypot(docX-it.x, docY-it.y) < 18f } == true
                val doubleTap = lassoPoints.size >= 3 && now - polygonLastTapTime < 360L && kotlin.math.hypot(docX-polygonLastTapPoint.x, docY-polygonLastTapPoint.y) < 24f
                if (closeToStart || doubleTap) finishPolygonalLasso()
                else {
                    if (lassoPoints.isEmpty()) lassoPoints = mutableListOf(PointF(docX, docY)) else lassoPoints.add(PointF(docX, docY))
                    polygonLastTapTime = now; polygonLastTapPoint = PointF(docX, docY)
                }
                invalidate(); return true
            }
            if (event.actionMasked == MotionEvent.ACTION_MOVE) return true
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) return true
        }
        val selectionOnlyTool = activeTool in setOf(CanvasTool.MAGIC_WAND, CanvasTool.LASSO, CanvasTool.POLYGONAL_LASSO, CanvasTool.MAGNETIC_LASSO, CanvasTool.SELECT_BY_COLOR, CanvasTool.SELECTION_BRUSH, CanvasTool.SELECTION_ERASER)
        if (event.actionMasked == MotionEvent.ACTION_DOWN && activeTool in setOf(CanvasTool.BRUSH, CanvasTool.FILL, CanvasTool.SMUDGE, CanvasTool.SOFTEN)) {
            // Never fail silently: tell the user why a stroke would leave no visible ink.
            val target = layers.getOrNull(activeLayerIndex)
            val reason = when {
                target == null -> "No layer to draw on"
                target.locked -> "This layer is locked"
                !target.visible -> "This layer is hidden - tap its eye in the Layer panel"
                target.opacity <= 0.01f -> "This layer's opacity is 0%"
                activeTool == CanvasTool.BRUSH && !eraserEnabled && brushOpacity <= 0 -> "Brush opacity is 0%"
                else -> null
            }
            if (reason != null) android.widget.Toast.makeText(context, reason, android.widget.Toast.LENGTH_SHORT).show()
        }
        if (activeTool != CanvasTool.EYEDROPPER && !selectionOnlyTool && layers.getOrNull(activeLayerIndex)?.locked == true) return true
        var x = docX.coerceIn(0f, (bitmap.width - 1).toFloat()); var y = docY.coerceIn(0f, (bitmap.height - 1).toFloat())
        if (activeTool == CanvasTool.BRUSH && event.actionMasked != MotionEvent.ACTION_DOWN) {
            val cx=if(stage21RulerCenterX==0f) bitmap.width/2f else stage21RulerCenterX
            val cy=if(stage21RulerCenterY==0f) bitmap.height/2f else stage21RulerCenterY
            when(stage21RulerMode) {
                "Parallel" -> { val a=Math.toRadians(stage21RulerAngleDegrees.toDouble()); val dx=kotlin.math.cos(a).toFloat(); val dy=kotlin.math.sin(a).toFloat(); val t=(x-gestureStartX)*dx+(y-gestureStartY)*dy; x=gestureStartX+dx*t; y=gestureStartY+dy*t }
                "Perspective" -> { val a=Math.toRadians(stage21RulerAngleDegrees.toDouble()); val dx=kotlin.math.cos(a).toFloat(); val dy=kotlin.math.sin(a).toFloat(); val t=(x-cx)*dx+(y-cy)*dy; x=cx+dx*t; y=cy+dy*t }
                "Perspective 2-Point", "Perspective 3-Point" -> {
                    ensureStage27VanishingPoints(bitmap.width, bitmap.height)
                    val startX = gestureStartX; val startY = gestureStartY
                    val vp = stage27VanishingPoints.minByOrNull { point -> kotlin.math.abs((x-startX)*(point.y-startY) - (y-startY)*(point.x-startX)) / kotlin.math.hypot(point.x-startX, point.y-startY).coerceAtLeast(1f) }
                    if (vp != null) { val dx=vp.x-startX; val dy=vp.y-startY; val len=(dx*dx+dy*dy).coerceAtLeast(1f); val t=((x-startX)*dx+(y-startY)*dy)/len; x=startX+dx*t; y=startY+dy*t }
                }
                "Concentric" -> { val dx=x-cx; val dy=y-cy; val r=kotlin.math.hypot(gestureStartX-cx,gestureStartY-cy).coerceAtLeast(1f); val d=kotlin.math.hypot(dx,dy).coerceAtLeast(0.001f); x=cx+dx/d*r; y=cy+dy/d*r }
            }
        }
        if (activeTool == CanvasTool.BRUSH) {
            val symmetryRuler = rulerState
            if (symmetryRuler != null && symmetryRuler.activeSymmetry in setOf("Perspective") && event.actionMasked == MotionEvent.ACTION_DOWN) {
                symmetryRuler.ensureLayout(bitmap.width, bitmap.height)
                symmetryRuler.symmetryAnchor = PointF(x, y)
            }
            val ruler = rulerState
            if (ruler != null && ruler.activeRuler in setOf("Straight", "Circular", "Elliptical", "Radial")) {
                ruler.ensureLayout(bitmap.width, bitmap.height)
                if (event.actionMasked == MotionEvent.ACTION_DOWN || rulerStrokeAnchor == null) rulerStrokeAnchor = PointF(x, y)
                val snapped = snapPointToRuler(PointF(x, y), ruler, rulerStrokeAnchor); x = snapped.x.coerceIn(0f, (bitmap.width - 1).toFloat()); y = snapped.y.coerceIn(0f, (bitmap.height - 1).toFloat())
            }
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val stylusQuick = eyedropperStylusButtonEnabled && activeTool == CanvasTool.BRUSH &&
                    event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS &&
                    (event.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
                if (stylusQuick) {
                    eyedropperQuickFromBrush = true
                    activeTool = CanvasTool.EYEDROPPER
                    eyedropperLongPressed = true
                    eyedropperPointerCancelled = false
                    eyedropperDocX = x; eyedropperDocY = y
                    eyedropperScreenX = event.x; eyedropperScreenY = event.y
                }
                lastX = x; lastY = y; lastTouchEventTime = event.eventTime; stabilizedX = x; stabilizedY = y; brushStabilizationEngine.reset(x, y); lastBrushInputX = x; lastBrushInputY = y; lastBrushInputTime = event.eventTime; filteredFingerPressure = calibratedPressure(event); fingerSpeedFilter.reset(); gestureStartX = x; gestureStartY = y; specialUndoSaved = false
                brushStrokeUsesFingerInput = event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                brushCursorVisible = activeTool in setOf(CanvasTool.BRUSH, CanvasTool.SMUDGE, CanvasTool.SOFTEN)
                when (activeTool) {
                    CanvasTool.EYEDROPPER -> {
                        eyedropperLongPressed = false
                        eyedropperPointerCancelled = false
                        eyedropperQuickFromBrush = false
                        eyedropperDocX = x
                        eyedropperDocY = y
                        eyedropperScreenX = event.x
                        eyedropperScreenY = event.y
                        eyedropperHandler.removeCallbacks(eyedropperLongPress)
                        if (!stylusQuick) {
                            eyedropperHandler.postDelayed(
                                eyedropperLongPress,
                                eyedropperLongPressDelayMs.toLong()
                            )
                        }
                    }
                    CanvasTool.LASSO, CanvasTool.MAGNETIC_LASSO, CanvasTool.SPECIAL_LASSO_FILL, CanvasTool.SPECIAL_LASSO_ERASER -> {
                        val startPoint = if (activeTool == CanvasTool.MAGNETIC_LASSO) magneticLassoEdgePoint(x, y) else PointF(x, y)
                        lassoPoints = mutableListOf(startPoint); specialPath = Path().apply { moveTo(startPoint.x, startPoint.y) }
                    }
                    CanvasTool.SELECT_BY_COLOR -> { selectByColor(x.toInt(), y.toInt(), selectByColorTolerancePct); performClick(); return true }
                    CanvasTool.SURROUNDING_FILL, CanvasTool.SURROUNDING_ERASER -> {
                        saveUndo(); alphaLockMask = if (layers.getOrNull(activeLayerIndex)?.alphaLocked == true) captureAlphaMask(bitmap) else null
                        lassoPoints = mutableListOf(PointF(x, y)); specialPath = Path().apply { moveTo(x, y) }
                    }
                    CanvasTool.SPECIAL_COPY -> {
                        if (copySource == null || specialCopySnapshot == null) {
                            setCopySource(bitmap, x, y)
                        } else {
                            saveSpecialUndoOnce()
                            copyTargetStart = PointF(x, y); copyLastStamp = PointF(x, y)
                            if (specialMode.contains("Move") && !copyMoveSourceCleared) {
                                val src=copySource ?: return true; val r=(specialSize/2f).toInt().coerceAtLeast(1)
                                Canvas(bitmap).drawRect(src.x-r, src.y-r, src.x+r, src.y+r, Paint().apply { xfermode=PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
                                copyMoveSourceCleared=true
                            }
                            if (!specialMode.contains("Move")) stampCopy(bitmap, PointF(x,y), PointF(x,y))
                        }
                    }
                    CanvasTool.SPECIAL_LIQUIFY -> Unit
                    CanvasTool.SPECIAL_GRADATION -> { gradationStart = PointF(x, y); gradationEnd = PointF(x, y) }
                    CanvasTool.FRAME_DIVIDER -> { saveUndo() }
                    CanvasTool.VECTOR_SHAPE -> Unit
                    CanvasTool.SELECTION_BRUSH, CanvasTool.SELECTION_ERASER -> { saveSelectionUndo(); path = Path().apply { moveTo(x, y) }; stampSelection(x, y) }
                    CanvasTool.MAGIC_WAND -> {
                        wandGestureStarted = true
                        wandVisited = BooleanArray((artwork?.width ?: 0) * (artwork?.height ?: 0))
                        applyMagicWand(x.toInt(), y.toInt())
                    }
                    else -> {
                        val undoLastBefore = layerUndoStack.lastOrNull()
                        val historyLabel = if (activeTool == CanvasTool.FILL) "Bucket Fill" else "Drawing / Tool Edit"
                        val usesPixelHistory = activeTool in pixelHistoryTools && beginStrokeBackup(historyLabel)
                        if (!usesPixelHistory) saveUndo(historyLabel)
                        brushUndoPushed = layerUndoStack.lastOrNull() !== undoLastBefore
                        if (activeTool == CanvasTool.BRUSH) beginStrokeStackCache(artwork?.width ?: bitmap.width, artwork?.height ?: bitmap.height)
                        else if (activeTool == CanvasTool.SMUDGE || activeTool == CanvasTool.SOFTEN || activeTool == CanvasTool.HEALING_CLONE) beginStrokeBelowCache(artwork?.width ?: bitmap.width, artwork?.height ?: bitmap.height)
                        alphaLockMask = if (layers.getOrNull(activeLayerIndex)?.alphaLocked == true) captureAlphaMask(bitmap) else null
                        pendingStrokeMove.set(null)
                        val maskBytes = if (selectionRestriction && hasSelection) selectionBytesForArtwork(bitmap) else null
                        when (activeTool) {
                            CanvasTool.BRUSH -> {
                                // Keep the brush's long-press eyedropper shortcut, but do not
                                // let it intercept ACTION_DOWN before the brush stroke is created.
                                eyedropperLongPressed = false
                                eyedropperPointerCancelled = false
                                eyedropperQuickFromBrush = false
                                eyedropperDocX = x
                                eyedropperDocY = y
                                eyedropperScreenX = event.x
                                eyedropperScreenY = event.y
                                eyedropperHandler.removeCallbacks(eyedropperLongPress)
                                eyedropperHandler.postDelayed(
                                    eyedropperLongPress,
                                    eyedropperLongPressDelayMs.toLong()
                                )
                                ensureRulerTransformCenter(bitmap)
                                path = Path().apply { moveTo(x, y) }
                                livePreviewPath.rewind(); livePreviewPath.moveTo(x, y)
                                brushStrokePoints.clear(); brushStrokePressures.clear(); brushStrokeSpeeds.clear(); brushStrokeTilts.clear(); brushStrokeAzimuths.clear(); brushStrokeRotations.clear()
                                brushStrokePoints.add(PointF(x, y))
                                brushStrokePressures.add(filteredFingerPressure)
                                brushStrokeTilts.add(stylusTilt(event)); brushStrokeAzimuths.add(stylusAzimuth(event)); brushStrokeRotations.add(stylusRotation(event))
                                brushStrokeSpeeds.add(0f)
                                configureBrush()
                                brushStrokeInProgress = true
                                strokeBitmap = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                                strokeBitmap?.let { Canvas(it).drawPoint(x, y, brushPaint) }
                            }
                            CanvasTool.HEALING_CLONE -> {
                                val anchor = healingCloneSource
                                if (anchor == null) {
                                    healingCloneSource = PointF(x, y)
                                    healingCloneDestination = null
                                } else {
                                    healingCloneDestination = PointF(x, y)
                                    healingCloneSnapshot?.takeIf { !it.isRecycled }?.recycle()
                                    healingCloneSnapshot = bitmap.copy(Bitmap.Config.ARGB_8888, false)
                                    healingCloneSnapshot?.let { HealingCloneEngine.dab(bitmap, it, x, y, anchor.x, anchor.y,
                                        healingCloneSize, healingCloneStrength, healingCloneFeather, healingCloneMode == "Healing") }
                                }
                            }
                            CanvasTool.SMUDGE -> stroker = SmudgeStroker(bitmap, SmudgeSettings(
                                size = smudgeSize, strength = smudgeStrength, hardness = smudgeHardness,
                                brushOpacity = smudgeBrushOpacity, texture = smudgeTexture,
                                textureOpacity = smudgeTextureOpacity, textureScale = smudgeTextureScale,
                                textureAngle = smudgeTextureAngle, textureMovement = smudgeTextureMovement,
                                textureAntialias = smudgeTextureAntialias, textureInverted = smudgeTextureInverted,
                                pressureSensitivity = smudgePressureSensitivity, speedSensitivity = smudgeSpeedSensitivity
                            ), 1f, 1f, maskBytes).also { it.begin(x, y, event.pressure.coerceIn(0f, 1f)) }
                            CanvasTool.SOFTEN -> stroker = SoftenStroker(bitmap, SoftenSettings(
                                size = softenSize, strength = softenStrength, hardness = softenHardness,
                                brushOpacity = softenBrushOpacity, shape = softenShape,
                                blurDegree = softenBlurDegree, startBlur = softenStartBlur,
                                middleBlur = softenMiddleBlur, endBlur = softenEndBlur, jitter = softenJitter,
                                texture = softenTexture, textureOpacity = softenTextureOpacity,
                                textureScale = softenTextureScale, textureAngle = softenTextureAngle,
                                textureMovement = softenTextureMovement, textureAntialias = softenTextureAntialias,
                                textureInverted = softenTextureInverted,
                                pressureSensitivity = softenPressureSensitivity, speedSensitivity = softenSpeedSensitivity
                            ), 1f, 1f, maskBytes).also { it.begin(x, y, event.pressure.coerceIn(0f, 1f)) }
                            CanvasTool.FILL -> {
                                continuousFillVisited.clear()
                                fillGestureSample?.recycle(); fillGestureSample = if (fillContinuous) {
                                    val raw = samplingBitmap(bitmap)
                                    val frozen = raw.copy(Bitmap.Config.ARGB_8888, false)
                                    if (raw !== bitmap && raw !== frozen) raw.recycle()
                                    frozen
                                } else null
                                applyBucketFill(bitmap, x.toInt(), y.toInt(), combineBucketCoverage(maskBytes, alphaLockMask), fillGestureSample)
                            }
                            CanvasTool.SURROUNDING_FILL, CanvasTool.SURROUNDING_ERASER -> Unit
                            else -> Unit
                        }
                    }
                }
                if (stylusQuick) {
                    eyedropperQuickFromBrush = true
                    eyedropperLongPressed = true
                    eyedropperPointerCancelled = false
                }
                invalidate(); return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (activeTool == CanvasTool.EYEDROPPER) {
                    eyedropperDocX = x; eyedropperDocY = y; eyedropperScreenX = event.x; eyedropperScreenY = event.y
                    if (eyedropperLongPressed) invalidate()
                    return true
                }
                if (activeTool == CanvasTool.BRUSH && !eyedropperLongPressed && kotlin.math.hypot(x-gestureStartX,y-gestureStartY) > 12f) eyedropperHandler.removeCallbacks(eyedropperLongPress)
                when (activeTool) {
                    CanvasTool.MAGIC_WAND -> if (magicWandContinuous && wandGestureStarted) applyMagicWand(x.toInt(), y.toInt(), true)
                    CanvasTool.SELECTION_BRUSH, CanvasTool.SELECTION_ERASER -> { path?.lineTo(x, y); stampSelection(x, y) }
                    CanvasTool.LASSO, CanvasTool.SPECIAL_LASSO_FILL, CanvasTool.SPECIAL_LASSO_ERASER,
                    CanvasTool.SURROUNDING_FILL, CanvasTool.SURROUNDING_ERASER -> { lassoPoints.add(PointF(x, y)); specialPath?.lineTo(x,y) }
                    CanvasTool.MAGNETIC_LASSO -> {
                        val edge = magneticLassoEdgePoint(x, y)
                        val last = lassoPoints.lastOrNull()
                        if (last == null || kotlin.math.hypot(edge.x-last.x, edge.y-last.y) >= 3f) { lassoPoints.add(edge); specialPath?.lineTo(edge.x, edge.y) }
                    }
                    CanvasTool.FILL -> if (fillContinuous) {
                        val maskBytes = combineBucketCoverage(if (selectionRestriction && hasSelection) selectionBytesForArtwork(bitmap) else null, alphaLockMask)
                        applyBucketFill(bitmap, x.toInt(), y.toInt(), maskBytes, fillGestureSample)
                    }
                    CanvasTool.SPECIAL_LIQUIFY -> { saveSpecialUndoOnce(); SpecialPenTool.liquify(bitmap, lastX, lastY, x, y, specialSize, specialStrength, specialMode.substringAfter("·").trim(), specialHardness) }
                    CanvasTool.SPECIAL_GRADATION -> { gradationEnd = PointF(x, y); invalidate() }
                    CanvasTool.SPECIAL_COPY -> {
                        val start = copyTargetStart
                        if (start != null) {
                            val previous = copyLastStamp ?: PointF(lastX,lastY)
                            val distance = kotlin.math.hypot(x-previous.x,y-previous.y)
                            val spacing = (specialSize * 0.18f).coerceAtLeast(2f)
                            val steps = (distance / spacing).toInt().coerceIn(1, 24)
                            if (specialMode.contains("Move")) {
                                copyLastStamp=PointF(x,y)
                            } else {
                                for (i in 1..steps) {
                                    val t=i.toFloat()/steps
                                    val dest=PointF(previous.x+(x-previous.x)*t, previous.y+(y-previous.y)*t)
                                    stampCopy(bitmap, dest, start)
                                }
                                copyLastStamp=PointF(x,y)
                            }
                        }
                    }
                    CanvasTool.BRUSH -> {
                        // Android batches touch samples between UI frames. Consume them in
                        // timestamp order so finger speed and stroke curvature are not lost.
                        val rulerSnappingActive = stage21RulerMode != "Off" ||
                            rulerState?.activeRuler in setOf("Straight", "Circular", "Elliptical", "Radial")
                        // The stabilized pen trails the finger, so the ink is NOT where the finger is. Remember where this
                        // event started adding points so the dirty rect below can cover the pen's real segment.
                        brushMovePointStart = (brushStrokePoints.size - 1).coerceAtLeast(0)
                        if (!rulerSnappingActive) {
                            for (historyIndex in 0 until event.historySize) {
                                val historicalScreenX = event.getHistoricalX(0, historyIndex)
                                val historicalScreenY = event.getHistoricalY(0, historyIndex)
                                val historicalDoc = screenToDocument(historicalScreenX, historicalScreenY)
                                val hx = historicalDoc.x.coerceIn(0f, (bitmap.width - 1).toFloat())
                                val hy = historicalDoc.y.coerceIn(0f, (bitmap.height - 1).toFloat())
                                val historicalPressure = event.getHistoricalPressure(0, historyIndex).takeIf { it > 0f } ?: 1f
                                val historicalCalibratedPressure = if (event.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS || event.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER)
                                    StylusInputEngine.calibratePressure(historicalPressure, stylusPressureMinimumPct / 100f, stylusPressureMaximumPct / 100f, stylusPressureCurve)
                                else historicalPressure.coerceIn(0f, 1f)
                                appendBrushInputSample(hx, hy, historicalCalibratedPressure, event.getHistoricalEventTime(historyIndex), event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER)
                            }
                        }
                        appendBrushInputSample(x, y, calibratedPressure(event), event.eventTime, event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER)
                        brushStrokeTilts[brushStrokeTilts.lastIndex] = stylusTilt(event)
                        brushStrokeAzimuths[brushStrokeAzimuths.lastIndex] = stylusAzimuth(event)
                        brushStrokeRotations[brushStrokeRotations.lastIndex] = stylusRotation(event)
                    }
                    CanvasTool.HEALING_CLONE -> {
                        val source = healingCloneSource
                        val destination = healingCloneDestination
                        val snapshot = healingCloneSnapshot
                        if (source != null && destination != null && snapshot != null && !snapshot.isRecycled) {
                            val sx = source.x + (x - destination.x)
                            val sy = source.y + (y - destination.y)
                            HealingCloneEngine.dab(bitmap, snapshot, x, y, sx, sy, healingCloneSize,
                                healingCloneStrength, healingCloneFeather, healingCloneMode == "Healing")
                        }
                    }
                    CanvasTool.SMUDGE -> {
                        val dt = (event.eventTime - lastTouchEventTime).coerceAtLeast(1L).toFloat()
                        val distance = kotlin.math.hypot(x - lastX, y - lastY)
                        val speed = (distance / dt / (smudgeSize.coerceAtLeast(2f) * 0.012f)).coerceIn(0f, 1f)
                        stroker?.let { s ->
                            val moveX = x; val moveY = y; val movePressure = event.pressure.coerceIn(0f, 1f)
                            queueStrokeMove(s, moveX, moveY, movePressure, speed)
                        }
                    }
                    CanvasTool.SOFTEN -> {
                        val dt = (event.eventTime - lastTouchEventTime).coerceAtLeast(1L).toFloat()
                        val distance = kotlin.math.hypot(x - lastX, y - lastY)
                        val speed = (distance / dt / (softenSize.coerceAtLeast(2f) * 0.012f)).coerceIn(0f, 1f)
                        stroker?.let { s ->
                            val moveX = x; val moveY = y; val movePressure = event.pressure.coerceIn(0f, 1f)
                            queueStrokeMove(s, moveX, moveY, movePressure, speed)
                        }
                    }
                    else -> Unit
                }
                val previousX = lastX
                val previousY = lastY
                lastX = x; lastY = y; lastTouchEventTime = event.eventTime
                if (activeTool == CanvasTool.BRUSH) {
                    // Invalidate around BOTH the finger and the stabilized pen. Before, only the finger segment was
                    // invalidated; with a long stabilizer string the new ink was outside the dirty rect, so it stayed
                    // invisible until the finger lifted and the whole view was redrawn.
                    var dirtyMinX = minOf(previousX, x); var dirtyMaxX = maxOf(previousX, x)
                    var dirtyMinY = minOf(previousY, y); var dirtyMaxY = maxOf(previousY, y)
                    for (i in brushMovePointStart.coerceAtLeast(0) until brushStrokePoints.size) {
                        val pt = brushStrokePoints[i]
                        if (pt.x < dirtyMinX) dirtyMinX = pt.x; if (pt.x > dirtyMaxX) dirtyMaxX = pt.x
                        if (pt.y < dirtyMinY) dirtyMinY = pt.y; if (pt.y > dirtyMaxY) dirtyMaxY = pt.y
                    }
                    invalidateBrushSegment(dirtyMinX, dirtyMinY, dirtyMaxX, dirtyMaxY)
                } else {
                    // Smudge/Soften worker tasks currently request their own full redraw;
                    // retain the existing invalidation behavior for those asynchronous tools.
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (activeTool == CanvasTool.EYEDROPPER || activeTool == CanvasTool.BRUSH) {
                    eyedropperPointerCancelled = true; eyedropperHandler.removeCallbacks(eyedropperLongPress)
                    eyedropperLongPressed = false; invalidate()
                    if (activeTool == CanvasTool.EYEDROPPER) return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                // Smudge/Soften mutate the active layer on the stroke worker. Drain it and
                // apply the last coalesced pointer sample BEFORE alpha-lock, history commit,
                // or releasing the stroker. Otherwise a fast finger-up can save an incomplete
                // stroke and leave a queued mutation racing the next gesture.
                if (activeTool == CanvasTool.SMUDGE || activeTool == CanvasTool.SOFTEN) {
                    drainStrokeWorker()
                    flushPendingStrokeMove()
                }
                eyedropperHandler.removeCallbacks(eyedropperLongPress)
                drainStrokeWorker()
                flushPendingStrokeMove()
                if (activeTool == CanvasTool.EYEDROPPER) {
                    eyedropperHandler.removeCallbacks(eyedropperLongPress)
                    if (event.actionMasked == MotionEvent.ACTION_UP && !eyedropperPointerCancelled) pickColor(x.toInt(), y.toInt())
                    eyedropperLongPressed = false
                    if (eyedropperQuickFromBrush) { activeTool = CanvasTool.BRUSH; eyedropperQuickFromBrush = false }
                    invalidate(); performClick(); return true
                }
                if (activeTool == CanvasTool.MAGIC_WAND) { wandGestureStarted = false; wandVisited = BooleanArray(0) }
                when (activeTool) {
                    CanvasTool.LASSO, CanvasTool.MAGNETIC_LASSO -> finishLasso(bitmap.width, bitmap.height)
                    CanvasTool.SURROUNDING_FILL -> finishSurrounding(bitmap, false)
                    CanvasTool.SURROUNDING_ERASER -> finishSurrounding(bitmap, true)
                    CanvasTool.SPECIAL_LASSO_FILL -> finishSpecialLasso(bitmap, false)
                    CanvasTool.SPECIAL_LASSO_ERASER -> finishSpecialLasso(bitmap, true)
                    CanvasTool.FRAME_DIVIDER -> drawFrameDivider(bitmap, gestureStartX, gestureStartY, x, y)
                    CanvasTool.SPECIAL_GRADATION -> {
                        val gs = gradationStart ?: PointF(gestureStartX, gestureStartY)
                        val ge = gradationEnd ?: PointF(x, y)
                        if (kotlin.math.hypot(ge.x - gs.x, ge.y - gs.y) >= 2f) {
                            saveUndo()
                            SpecialPenTool.applyGradation(bitmap, specialMode, gs, ge, brushColor, gradationOpacity, gradationReverse)
                        }
                        gradationStart = null; gradationEnd = null
                    }
                    CanvasTool.VECTOR_SHAPE -> finishVectorShape(gestureStartX, gestureStartY, x, y)
                    else -> Unit
                }
                if (activeTool == CanvasTool.HEALING_CLONE) {
                    healingCloneSnapshot?.takeIf { !it.isRecycled }?.recycle()
                    healingCloneSnapshot = null
                }
                if (activeTool == CanvasTool.BRUSH) {
                    // Include the final pointer location (ACTION_UP may arrive without a
                    // preceding MOVE at that exact coordinate), then smooth the raw samples.
                    if (brushStrokePoints.isNotEmpty()) {
                        val lastPoint = brushStrokePoints.last()
                        if (stabilizerMethod != "after" && stabilizer > 0) {
                            // String stabilizer: the pen trails the finger, so carry the stroke on to the exact lift point.
                            val isFingerUp = event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                            brushStabilizationEngine.flushTo(x, y).forEachIndexed { i, p ->
                                appendBrushInputSample(p.x, p.y, calibratedPressure(event), event.eventTime + (i + 1) * 8L, isFingerUp, prefiltered = true)
                            }
                            if (brushStrokeTilts.isNotEmpty()) {
                                brushStrokeTilts[brushStrokeTilts.lastIndex] = stylusTilt(event)
                                brushStrokeAzimuths[brushStrokeAzimuths.lastIndex] = stylusAzimuth(event)
                                brushStrokeRotations[brushStrokeRotations.lastIndex] = stylusRotation(event)
                            }
                        } else if (kotlin.math.hypot(x - lastPoint.x, y - lastPoint.y) >= 0.5f) {
                            appendBrushInputSample(x, y, calibratedPressure(event), event.eventTime, event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER)
                            brushStrokeTilts[brushStrokeTilts.lastIndex] = stylusTilt(event)
                            brushStrokeAzimuths[brushStrokeAzimuths.lastIndex] = stylusAzimuth(event)
                            brushStrokeRotations[brushStrokeRotations.lastIndex] = stylusRotation(event)
                        }
                        if (stabilizerMethod == "after" && stabilizer > 0) finalizeAfterStrokeSmoothing()
                    }
                    commitBrushStroke(bitmap)
                    brushStrokeInProgress = false
                }
                else if (activeTool == CanvasTool.SPECIAL_COPY) {
                    if (specialMode.contains("Move")) copyLastStamp?.let { stampCopy(bitmap, it, it) }
                    copyTargetStart = null; copyLastStamp = null
                }
                else if (alphaLockMask != null && activeTool in setOf(CanvasTool.SMUDGE, CanvasTool.SOFTEN)) alphaLockMask?.let { applyAlphaLockPreserveAlpha(bitmap, it) }
                alphaLockMask?.recycle(); alphaLockMask = null
                fillGestureSample?.takeIf { it !== bitmap }?.recycle(); fillGestureSample = null; continuousFillVisited.clear()
                brushStrokeInProgress = false
                path = null; brushStrokePoints.clear(); brushStrokePressures.clear(); brushStrokeSpeeds.clear(); brushStrokeTilts.clear(); brushStrokeAzimuths.clear(); brushStrokeRotations.clear(); lastBrushInputTime = 0L; fingerSpeedFilter.reset(); stroker?.dispose(); stroker = null; strokeBitmap?.recycle(); strokeBitmap = null
                commitStrokeBackupAsHistory(); releaseStrokeStackCache()
                if (activeTool != CanvasTool.BRUSH) invalidateAllCanvasTiles()
                refreshSelectionState(); specialUndoSaved = false; brushCursorVisible = false; invalidate(); performClick(); return true
            }
        }
        return true
    }

    private var specialUndoSaved = false
    private fun saveSpecialUndoOnce() { if (!specialUndoSaved) { saveUndo(); specialUndoSaved = true } }
    private fun finishSpecialLasso(bitmap: Bitmap, erase: Boolean) {
        if (lassoPoints.size < 3) { lassoPoints.clear(); specialPath = null; return }
        saveUndo()
        val region = Path().apply { moveTo(lassoPoints.first().x, lassoPoints.first().y); lassoPoints.drop(1).forEach { lineTo(it.x,it.y) }; close() }
        val operationPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            isAntiAlias = specialLassoAntialias
            if (specialLassoFeatherPx > 0) maskFilter = BlurMaskFilter(specialLassoFeatherPx.toFloat(), BlurMaskFilter.Blur.NORMAL)
        }
        if (erase) {
            operationPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            if (lassoEraserScope == "All Visible Layers") eraseLassoFromAllVisibleLayers(region, operationPaint)
            else Canvas(bitmap).drawPath(region, operationPaint)
        } else {
            operationPaint.color = brushColor
            operationPaint.alpha = (255 * specialLassoFillOpacityPct / 100f).toInt().coerceIn(1, 255)
            Canvas(bitmap).drawPath(region, operationPaint)
        }
        operationPaint.maskFilter = null
        operationPaint.xfermode = null
        lassoPoints.clear(); specialPath = null; specialUndoSaved = false; invalidate()
    }
    /** Erases the lasso region from every visible, unlocked raster/image layer. */
    private fun eraseLassoFromAllVisibleLayers(canvasPath: Path, erasePaint: Paint) {
        layers.forEach { layer ->
            if (!layer.visible || layer.locked) return@forEach
            when (layer) {
                is PaintLayer -> {
                    val inverse = Matrix()
                    if (layer.transform.invert(inverse)) {
                        val localPath = Path().also { canvasPath.transform(inverse, it) }
                        Canvas(layer.bitmap).drawPath(localPath, erasePaint)
                    }
                }
                is ImageLayer -> {
                    val inverse = Matrix()
                    if (layer.transform.invert(inverse)) {
                        val local = Path().also { canvasPath.transform(inverse, it) }
                        val b = layer.bounds
                        if (b.width() > 0f && b.height() > 0f) {
                            val toPixels = Matrix().apply {
                                setValues(floatArrayOf(layer.bitmap.width / b.width(), 0f, -b.left * layer.bitmap.width / b.width(), 0f, layer.bitmap.height / b.height(), -b.top * layer.bitmap.height / b.height(), 0f, 0f, 1f))
                            }
                            val pixelPath = Path().also { local.transform(toPixels, it) }
                            Canvas(layer.bitmap).drawPath(pixelPath, erasePaint)
                        }
                    }
                }
            }
        }
    }

    fun clearCopySource() {
        specialCopySnapshot?.takeIf { !it.isRecycled }?.recycle()
        specialCopySnapshot=null; copySource=null; copyTargetStart=null; copyLastStamp=null; copyMoveSourceCleared=false; invalidate()
    }

    private fun setCopySource(bitmap: Bitmap, x: Float, y: Float) {
        specialCopySnapshot?.takeIf { !it.isRecycled }?.recycle()
        val radius = (specialSize / 2f).toInt().coerceAtLeast(1)
        val left=(x.toInt()-radius).coerceAtLeast(0); val top=(y.toInt()-radius).coerceAtLeast(0)
        val right=(x.toInt()+radius+1).coerceAtMost(bitmap.width); val bottom=(y.toInt()+radius+1).coerceAtMost(bitmap.height)
        if (right<=left || bottom<=top) return
        specialCopySnapshot=bitmap.copy(Bitmap.Config.ARGB_8888, false)
        copySource=PointF(x,y); copyTargetStart=null; copyLastStamp=null; copyMoveSourceCleared=false; invalidate()
    }

    private fun stampCopy(bitmap: Bitmap, target: PointF, strokeStart: PointF) {
        val patch = specialCopySnapshot ?: return
        if (patch.isRecycled) return
        val mode = specialMode.substringAfter("(").substringBefore(")").trim()
        val source = copySource ?: return
        val shiftX = if (mode == "Relative") target.x - strokeStart.x else 0f
        val shiftY = if (mode == "Relative") target.y - strokeStart.y else 0f
        val sourceX = (source.x + shiftX).coerceIn(0f, (patch.width-1).toFloat())
        val sourceY = (source.y + shiftY).coerceIn(0f, (patch.height-1).toFloat())
        val half = (specialSize/2f).coerceAtLeast(1f)
        val src = Rect((sourceX-half).toInt().coerceAtLeast(0), (sourceY-half).toInt().coerceAtLeast(0),
            (sourceX+half).toInt().coerceAtMost(patch.width), (sourceY+half).toInt().coerceAtMost(patch.height))
        if (src.width()<=0 || src.height()<=0) return
        val centerX = target.x; val centerY = target.y
        val scale = specialCopyZoom.coerceIn(0.25f,4f)
        val angle = if (specialCopyAngleJitter == 0) 0f else (kotlin.random.Random.nextFloat()*2f-1f)*specialCopyAngleJitter
        val out = Canvas(bitmap); val save = out.save()
        out.rotate(angle, centerX, centerY)
        val dst = RectF(centerX-src.width()*scale/2f, centerY-src.height()*scale/2f, centerX+src.width()*scale/2f, centerY+src.height()*scale/2f)
        out.drawBitmap(patch, src, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        out.restoreToCount(save)
    }

    private fun pickColor(x: Int, y: Int) {
        val active = activeBitmap
        val sample = if (eyedropperSampleMode == "Current Layer") active else renderComposite()
        if (sample == null) return
        try {
            if (x in 0 until sample.width && y in 0 until sample.height) {
                brushColor = sampleEyedropperColor(sample, x, y)
                eyedropperColorHistory.remove(brushColor)
                eyedropperColorHistory.add(0, brushColor)
                while (eyedropperColorHistory.size > 20) eyedropperColorHistory.removeAt(eyedropperColorHistory.lastIndex)
                onColorPicked?.invoke(brushColor)
                eyedropperReturnTool?.let { returnTool ->
                    eyedropperReturnTool = null
                    activeTool = returnTool
                    eyedropperReturnEraserEnabled?.let { eraserEnabled = it }
                    eyedropperReturnEraserEnabled = null
                    onToolStateChanged?.invoke()
                }
                if (eyedropperLayerIdentificationEnabled && eyedropperSampleMode != "Current Layer") {
                    val hit = findTopmostRasterLayerAt(x, y, sample.width, sample.height)
                    if (hit != null) {
                        selectLayer(hit)
                        onEyedropperLayerIdentified?.invoke(hit, layers[hit].name)
                    }
                }
            }
        } finally {
            if (sample !== active && !sample.isRecycled) sample.recycle()
        }
    }

    /** Exact pixel or arithmetic mean of a 3x3 / 5x5 neighborhood, including alpha. */
    private fun sampleEyedropperColor(bitmap: Bitmap, x: Int, y: Int): Int {
        val size = eyedropperAverageSize.coerceIn(1, 5)
        if (size == 1) return bitmap.getPixel(x, y)
        val radius = size / 2
        var a = 0L; var r = 0L; var g = 0L; var b = 0L; var count = 0L
        for (py in (y-radius).coerceAtLeast(0)..(y+radius).coerceAtMost(bitmap.height-1)) {
            for (px in (x-radius).coerceAtLeast(0)..(x+radius).coerceAtMost(bitmap.width-1)) {
                val color = bitmap.getPixel(px, py)
                a += Color.alpha(color); r += Color.red(color); g += Color.green(color); b += Color.blue(color); count++
            }
        }
        if (count == 0L) return bitmap.getPixel(x, y)
        return Color.argb((a/count).toInt(), (r/count).toInt(), (g/count).toInt(), (b/count).toInt())
    }

    /** Finds the uppermost visible raster/image layer contributing alpha at a canvas pixel. */
    private fun findTopmostRasterLayerAt(x: Int, y: Int, docWidth: Int, docHeight: Int): Int? {
        if (x !in 0 until docWidth || y !in 0 until docHeight) return null
        for (i in layers.indices.reversed()) {
            val layer = layers[i]
            if (!layer.visible || layer.opacity <= 0f) continue
            val inverse = Matrix()
            if (!layer.transform.invert(inverse)) continue
            val point = floatArrayOf(x + 0.5f, y + 0.5f)
            inverse.mapPoints(point)
            val bitmap = when (layer) {
                is PaintLayer -> layer.bitmap
                is ImageLayer -> layer.bitmap
            }
            if (bitmap.isRecycled) continue
            val bx: Int
            val by: Int
            when (layer) {
                is PaintLayer -> { bx = point[0].toInt(); by = point[1].toInt() }
                is ImageLayer -> {
                    val b = layer.bounds
                    if (b.width() <= 0f || b.height() <= 0f || point[0] < b.left || point[0] >= b.right || point[1] < b.top || point[1] >= b.bottom) continue
                    bx = ((point[0] - b.left) / b.width() * bitmap.width).toInt()
                    by = ((point[1] - b.top) / b.height() * bitmap.height).toInt()
                }
            }
            if (bx in 0 until bitmap.width && by in 0 until bitmap.height) {
                val alpha = (bitmap.getPixel(bx, by) ushr 24) * layer.opacity
                if (alpha > 8f) return i
            }
        }
        return null
    }
    /** Completes a tap-to-place polygonal lasso. Can also be called by an explicit Finish button. */
    fun finishPolygonalLasso(): Boolean {
        if (lassoPoints.size < 3) { lassoPoints.clear(); invalidate(); return false }
        val polygon = Path().apply { moveTo(lassoPoints.first().x, lassoPoints.first().y); lassoPoints.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        compositeSelectionPath(polygon)
        lassoPoints.clear(); polygonLastTapTime = 0L; invalidate(); return true
    }

    fun cancelPolygonalLasso() { lassoPoints.clear(); polygonLastTapTime = 0L; invalidate() }

    /** Finds a strong local luminance edge near the pointer for magnetic-lasso attraction. */
    private fun magneticLassoEdgePoint(x: Float, y: Float): PointF {
        val source = artwork ?: return PointF(x, y)
        val sample = samplingBitmap(source)
        val radius = magneticLassoRadiusPx
        val cx = x.toInt().coerceIn(1, sample.width-2)
        val cy = y.toInt().coerceIn(1, sample.height-2)
        val left = (cx-radius).coerceAtLeast(1); val right = (cx+radius).coerceAtMost(sample.width-2)
        val top = (cy-radius).coerceAtLeast(1); val bottom = (cy+radius).coerceAtMost(sample.height-2)
        val regionLeft = left - 1; val regionTop = top - 1
        val regionWidth = (right - left + 3).coerceAtLeast(3)
        val regionHeight = (bottom - top + 3).coerceAtLeast(3)
        val pixels = IntArray(regionWidth * regionHeight)
        sample.getPixels(pixels, 0, regionWidth, regionLeft, regionTop, regionWidth, regionHeight)
        if (sample !== source) sample.recycle()
        fun lum(c: Int): Int = (((c shr 16) and 255)*299 + ((c shr 8) and 255)*587 + (c and 255)*114)/1000
        var bestX = cx; var bestY = cy; var bestScore = -1
        for (yy in top..bottom) for (xx in left..right) {
            val i = (yy-regionTop)*regionWidth+(xx-regionLeft)
            val gx = kotlin.math.abs(lum(pixels[i+1])-lum(pixels[i-1]))
            val gy = kotlin.math.abs(lum(pixels[i+regionWidth])-lum(pixels[i-regionWidth]))
            val score = gx+gy
            val distancePenalty = (kotlin.math.hypot((xx-cx).toDouble(), (yy-cy).toDouble())*1.5).toInt()
            val weighted = score-distancePenalty
            if (weighted > bestScore) { bestScore=weighted; bestX=xx; bestY=yy }
        }
        return PointF(bestX.toFloat(), bestY.toFloat())
    }

    /** Selects pixels in the sampled color range across the configured reference composite. */
    fun selectByColor(x: Int, y: Int, tolerancePct: Int = selectByColorTolerancePct) {
        val base = artwork ?: return
        val sample = samplingBitmap(base)
        try {
            val mask = ColorRangeSelectionEngine.createMask(sample, x, y, tolerancePct) ?: return
            try {
                compositeSelection(mask)
            } finally {
                if (!mask.isRecycled) mask.recycle()
            }
        } finally {
            if (sample !== base && !sample.isRecycled) sample.recycle()
        }
        invalidate()
    }

    /** Configure editable vanishing points in document coordinates. */
    fun resetStage27VanishingPoints() {
        val w = (artwork?.width ?: width).coerceAtLeast(1).toFloat()
        val h = (artwork?.height ?: height).coerceAtLeast(1).toFloat()
        stage27VanishingPoints = when (stage21RulerMode) {
            "Perspective 3-Point" -> mutableListOf(PointF(w * 0.22f, h * 0.58f), PointF(w * 0.78f, h * 0.58f), PointF(w * 0.5f, h * 0.08f))
            else -> mutableListOf(PointF(w * 0.22f, h * 0.56f), PointF(w * 0.78f, h * 0.56f))
        }
        invalidate()
    }

    private fun ensureStage27VanishingPoints(w: Int, h: Int) {
        val needed = if (stage21RulerMode == "Perspective 3-Point") 3 else 2
        if (stage27VanishingPoints.size != needed) {
            val widthF = w.coerceAtLeast(1).toFloat(); val heightF = h.coerceAtLeast(1).toFloat()
            stage27VanishingPoints = if (needed == 3) mutableListOf(
                PointF(widthF * .22f, heightF * .58f), PointF(widthF * .78f, heightF * .58f), PointF(widthF * .5f, heightF * .08f)
            ) else mutableListOf(PointF(widthF * .22f, heightF * .56f), PointF(widthF * .78f, heightF * .56f))
        }
    }

    private fun handleStage27GuideEdit(action: Int, x: Float, y: Float): Boolean {
        if (!stage27GuideEditMode || stage21RulerMode !in setOf("Perspective 2-Point", "Perspective 3-Point")) return false
        val w = artwork?.width ?: width; val h = artwork?.height ?: height
        ensureStage27VanishingPoints(w, h)
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                stage27ActiveVanishingPoint = -1
                var best = 34f
                stage27VanishingPoints.forEachIndexed { index, point ->
                    val distance = kotlin.math.hypot(x - point.x, y - point.y)
                    if (distance < best) { best = distance; stage27ActiveVanishingPoint = index }
                }
                stage27DraggingGuide = stage27ActiveVanishingPoint >= 0
                return stage27DraggingGuide
            }
            MotionEvent.ACTION_MOVE -> if (stage27DraggingGuide && stage27ActiveVanishingPoint in stage27VanishingPoints.indices) {
                stage27VanishingPoints[stage27ActiveVanishingPoint].set(x.coerceIn(-w.toFloat(), w * 2f), y.coerceIn(-h.toFloat(), h * 2f))
                invalidate(); return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (stage27DraggingGuide) {
                stage27DraggingGuide = false; stage27ActiveVanishingPoint = -1; performClick(); invalidate(); return true
            }
        }
        return stage27DraggingGuide
    }

    /** Sets the independent Stage 21/27 guide mode and initializes its pivot at the document center. */
    fun setStage21Ruler(mode: String) {
        stage21RulerMode = mode
        val b = artwork
        if (b != null) { if (stage21RulerCenterX == 0f) stage21RulerCenterX=b.width/2f; if (stage21RulerCenterY == 0f) stage21RulerCenterY=b.height/2f }
        invalidate()
    }

    private fun drawStage21RulerOverlay(target: Canvas, w: Int, h: Int) {
        val mode = stage21RulerMode
        if (mode == "Off") return
        val cx = if (stage21RulerCenterX == 0f) w/2f else stage21RulerCenterX
        val cy = if (stage21RulerCenterY == 0f) h/2f else stage21RulerCenterY
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.argb(170, 40, 190, 255); style=Paint.Style.STROKE; strokeWidth=1.5f; pathEffect=DashPathEffect(floatArrayOf(8f,6f),0f) }
        val radius = kotlin.math.hypot(w.toDouble(),h.toDouble()).toFloat()
        when(mode) {
            "Symmetry" -> target.drawLine(cx,0f,cx,h.toFloat(),paint)
            "Multi-axis Symmetry" -> for (i in 0 until stage27SymmetryAxes) {
                val a = Math.toRadians(i * 180.0 / stage27SymmetryAxes)
                val dx = kotlin.math.cos(a).toFloat() * radius; val dy = kotlin.math.sin(a).toFloat() * radius
                target.drawLine(cx-dx, cy-dy, cx+dx, cy+dy, paint)
            }
            "Radial" -> for(i in 0 until stage21RadialCount) { val a=Math.toRadians(i*360.0/stage21RadialCount); target.drawLine(cx,cy,cx+kotlin.math.cos(a).toFloat()*radius,cy+kotlin.math.sin(a).toFloat()*radius,paint) }
            "Parallel" -> { val a=Math.toRadians(stage21RulerAngleDegrees.toDouble()); val dx=kotlin.math.cos(a).toFloat()*radius; val dy=kotlin.math.sin(a).toFloat()*radius; target.drawLine(cx-dx,cy-dy,cx+dx,cy+dy,paint); target.drawLine(cx-dx,cy-dy+40,cx+dx,cy+dy+40,paint); target.drawLine(cx-dx,cy-dy-40,cx+dx,cy+dy-40,paint) }
            "Perspective" -> { target.drawCircle(cx,cy,5f,paint); for(i in -2..2) { val a=Math.toRadians(stage21RulerAngleDegrees.toDouble()+i*18.0); target.drawLine(cx,cy,cx+kotlin.math.cos(a).toFloat()*radius,cy+kotlin.math.sin(a).toFloat()*radius,paint) } }
            "Perspective 2-Point", "Perspective 3-Point" -> {
                ensureStage27VanishingPoints(w, h)
                val vpPaint = Paint(paint).apply { color = Color.argb(190, 255, 190, 55); pathEffect = DashPathEffect(floatArrayOf(10f, 7f), 0f) }
                val edge = arrayOf(PointF(0f,0f), PointF(w.toFloat(),0f), PointF(w.toFloat(),h.toFloat()), PointF(0f,h.toFloat()))
                stage27VanishingPoints.forEachIndexed { index, vp ->
                    edge.forEach { corner -> target.drawLine(vp.x, vp.y, corner.x, corner.y, vpPaint) }
                    val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (index == 2) Color.MAGENTA else Color.YELLOW; style = Paint.Style.FILL }
                    target.drawCircle(vp.x, vp.y, 9f, handle)
                    target.drawCircle(vp.x, vp.y, 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f })
                    target.drawText("VP${index + 1}", vp.x + 12f, vp.y - 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 18f; style = Paint.Style.FILL })
                }
                if (stage27GuideEditMode) target.drawText("Drag vanishing point handles", 12f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.YELLOW; textSize=18f })
            }
            "Concentric" -> { var r=40f; while(r<radius) { target.drawCircle(cx,cy,r,paint); r+=40f } }
        }
    }

    private fun applyStage21RulerCopies(source: Bitmap): Bitmap {
        val mode=stage21RulerMode
        if (mode != "Symmetry" && mode != "Radial" && mode != "Multi-axis Symmetry") return source
        val output=Bitmap.createBitmap(source.width,source.height,Bitmap.Config.ARGB_8888)
        val c=Canvas(output); val cx=if(stage21RulerCenterX==0f) source.width/2f else stage21RulerCenterX; val cy=if(stage21RulerCenterY==0f) source.height/2f else stage21RulerCenterY
        val count=when(mode) { "Symmetry" -> 2; "Multi-axis Symmetry" -> stage27SymmetryAxes * 2; else -> stage21RadialCount }
        val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for(i in 0 until count) {
            val save=c.save()
            if (mode == "Symmetry" && i == 1) c.scale(-1f,1f,cx,cy)
            else if (mode == "Radial") c.rotate(i*360f/count,cx,cy)
            else if (mode == "Multi-axis Symmetry") {
                val sector = i / 2
                c.rotate(sector * 180f / stage27SymmetryAxes, cx, cy)
                if (i % 2 == 1) c.scale(-1f, 1f, cx, cy)
            }
            c.drawBitmap(source,0f,0f,paint); c.restoreToCount(save)
        }
        source.recycle(); return output
    }

    private fun finishLasso(w: Int, h: Int) {
        if (lassoPoints.size < 3) { lassoPoints.clear(); return }
        val polygon = Path().apply { moveTo(lassoPoints[0].x, lassoPoints[0].y); lassoPoints.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        compositeSelectionPath(polygon)
        lassoPoints.clear()
    }
    private fun drawFrameDivider(bitmap: Bitmap, x1: Float, y1: Float, x2: Float, y2: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = brushSize.coerceAtLeast(4f); style = Paint.Style.STROKE; strokeCap = Paint.Cap.SQUARE }
        Canvas(bitmap).drawLine(x1, y1, x2, y2, p); invalidate()
    }
    private fun handleShapeToolTouch(event: MotionEvent, x: Float, y: Float): Boolean {
        val config = shapeToolState ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                shapeRecognitionHandler.removeCallbacks(shapeRecognitionRunnable)
                shapeGestureActive = true
                shapeGestureStart = PointF(x, y); shapeGestureCurrent = PointF(x, y)
                shapeGesturePoints.clear(); shapeGesturePoints.add(PointF(x, y))
                shapeLastSignificantMoveTime = event.eventTime
                shapePreviewResolvedName = config.activeShape.takeIf { it != "OFF" }
                invalidate(); return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!shapeGestureActive) return true
                val previous = shapeGestureCurrent
                shapeGestureCurrent = PointF(x, y)
                val significantMove = kotlin.math.hypot(x-previous.x, y-previous.y) >= 1.5f
                if (significantMove) {
                    shapeLastSignificantMoveTime = event.eventTime
                    shapePreviewResolvedName = config.activeShape.takeIf { it != "OFF" }
                    shapeRecognitionHandler.removeCallbacks(shapeRecognitionRunnable)
                }
                if (shapeGesturePoints.size < 4096) shapeGesturePoints.add(PointF(x, y))
                if (significantMove && config.smartShapeEnabled && config.activeShape == "OFF" && shapeGesturePoints.size >= 4) {
                    shapeRecognitionHandler.postDelayed(shapeRecognitionRunnable, config.smartShapeConfig.holdDelayMs.toLong())
                }
                invalidate(); return true
            }
            MotionEvent.ACTION_UP -> {
                if (!shapeGestureActive) return true
                shapeRecognitionHandler.removeCallbacks(shapeRecognitionRunnable)
                if (kotlin.math.hypot(x-shapeGestureCurrent.x, y-shapeGestureCurrent.y) >= 1.5f) shapeLastSignificantMoveTime = event.eventTime
                shapeGestureCurrent = PointF(x, y)
                if (shapeGesturePoints.isEmpty() || kotlin.math.hypot(x-shapeGesturePoints.last().x,y-shapeGesturePoints.last().y) > 0.5f) shapeGesturePoints.add(PointF(x,y))
                val hold = (event.eventTime-shapeLastSignificantMoveTime).coerceAtLeast(0L)
                val smartName = if (config.smartShapeEnabled) ShapeGeometryEngine.detectSmartShape(shapeGesturePoints, config.smartShapeConfig, hold) else null
                val requested = config.activeShape.takeIf { it != "OFF" }
                val resolved = requested ?: smartName
                if (resolved != null) commitShapeGesture(resolved, config)
                shapeGestureActive = false; shapeGesturePoints.clear(); shapePreviewResolvedName = null
                invalidate(); performClick(); return true
            }
            MotionEvent.ACTION_CANCEL -> {
                shapeRecognitionHandler.removeCallbacks(shapeRecognitionRunnable)
                shapeGestureActive = false; shapeGesturePoints.clear(); shapePreviewResolvedName = null; invalidate(); return true
            }
        }
        return true
    }

    private fun resolvedSmartShapeName(name: String): String = when (name) {
        "Triangle" -> "Polygon"
        else -> name
    }

    private fun commitShapeGesture(recognizedName: String, config: ShapeToolState) {
        val shape = resolvedSmartShapeName(recognizedName)
        val commitState = ShapeToolState().also {
            it.activeShape = shape
            it.polygonSides = when {
                recognizedName == "Triangle" -> 3
                recognizedName == "Polygon" && config.activeShape == "OFF" -> ShapeGeometryEngine.estimatePolygonSides(shapeGesturePoints)
                else -> config.polygonSides
            }
            it.cornerRadius = config.cornerRadius
        }
        val (geometryStart, geometryEnd) = shapeGeometryBounds(shape, config)
        val commands = ShapeGeometryEngine.buildCommands(shape, geometryStart, geometryEnd, commitState, shapeGesturePoints)
        if (commands.isEmpty()) return
        // Per-shape switches from the ibis panel (Draw Line by Brush, Fill, Anti-aliasing, Fill with Current Color, Fill Color).
        val options = config.optionsFor(shape)
        val fillEnabled = options.fill && ShapeToolState.supportsFill(shape)
        val fillColor = if (options.fillWithCurrentColor) brushColor else options.fillColor
        val style = VectorStyle(
            strokeColor = brushColor,
            fillColor = if (fillEnabled) fillColor else null,
            strokeWidth = brushSize.coerceAtLeast(0.5f)
        )
        if (!options.drawLineByBrush) {
            rasterizeShapeToActiveLayer(commands, style, shape, drawStroke = true, fillAntiAlias = options.antiAlias)
            return
        }
        // Draw Line by Brush: the fill is painted first, then the outline is stroked with the current brush.
        if (fillEnabled || !shapeBrushTargetUsable()) {
            rasterizeShapeToActiveLayer(commands, style, shape, drawStroke = false, fillAntiAlias = options.antiAlias)
        }
        replayShapeWithBrush(commands)
    }

    private fun shapeBrushTargetUsable(): Boolean {
        val layer = layers.getOrNull(activeLayerIndex) as? PaintLayer ?: return false
        return layer.bitmap.width == documentWidth && layer.bitmap.height == documentHeight && layer.transform.isIdentity
    }

    /**
     * "Draw Line by Brush": walks the finished shape outline and feeds it through the normal brush pipeline as
     * synthetic touch events, so the active brush, size, opacity, symmetry rulers, selection restriction and
     * Alpha Lock behave exactly as for a hand-drawn stroke. Each sub-path (an arrow has two) is its own stroke.
     * Stabilizer is bypassed because the outline is already exact.
     */
    private fun replayShapeWithBrush(commands: List<VectorCommand>) {
        if (layers.getOrNull(activeLayerIndex)?.locked == true) return
        val path = VectorObject(commands = commands.toMutableList()).toPath()
        val measure = android.graphics.PathMeasure(path, false)
        val contours = mutableListOf<List<PointF>>()
        val pos = FloatArray(2)
        val baseStep = (brushSize / 5f).coerceIn(1.5f, 12f)
        do {
            val length = measure.length
            if (length <= 0.01f) continue
            val step = maxOf(baseStep, length / 2500f)
            val points = ArrayList<PointF>()
            var d = 0f
            while (d < length) { measure.getPosTan(d, pos, null); points.add(PointF(pos[0], pos[1])); d += step }
            measure.getPosTan(length, pos, null); points.add(PointF(pos[0], pos[1]))
            contours.add(points)
        } while (measure.nextContour())
        if (contours.isEmpty()) return

        val savedTool = activeTool
        val savedStabilizer = stabilizer
        val savedToolCallback = onToolStateChanged
        shapeBrushReplay = true
        onToolStateChanged = null
        try {
            activeTool = CanvasTool.BRUSH
            stabilizer = 0
            var t = android.os.SystemClock.uptimeMillis()
            for (points in contours) {
                if (points.size < 2) continue
                val downTime = t
                fun send(action: Int, p: PointF) {
                    val sp = documentToScreen(p.x, p.y)
                    val ev = MotionEvent.obtain(downTime, t, action, sp.x, sp.y, 1f, 1f, 0, 1f, 1f, 0, 0)
                    try { onTouchEvent(ev) } finally { ev.recycle() }
                    t += 4
                }
                send(MotionEvent.ACTION_DOWN, points.first())
                for (i in 1 until points.lastIndex) send(MotionEvent.ACTION_MOVE, points[i])
                send(MotionEvent.ACTION_MOVE, points.last())
                send(MotionEvent.ACTION_UP, points.last())
            }
        } finally {
            stabilizer = savedStabilizer
            activeTool = savedTool
            onToolStateChanged = savedToolCallback
            shapeBrushReplay = false
        }
    }

    /**
     * ibis Paint behaviour: a finished shape is painted into the currently selected layer (pixels, not a floating
     * vector overlay), so it shows in that layer's thumbnail, follows layer order/blend/clipping, and can be textured
     * with Alpha Lock or a clipped layer above. If the selected layer cannot take pixels directly (image/text layer,
     * moved/transformed layer, wrong size) a new paint layer is created for the shape instead.
     * Selection restriction and Alpha Lock are honoured like any other brush stroke.
     */
    private fun rasterizeShapeToActiveLayer(commands: List<VectorCommand>, style: VectorStyle, name: String, drawStroke: Boolean = true, fillAntiAlias: Boolean = true) {
        val current = layers.getOrNull(activeLayerIndex)
        if (current?.locked == true) return
        val dw = documentWidth; val dh = documentHeight
        var target = current as? PaintLayer
        if (target != null && (target.bitmap.width != dw || target.bitmap.height != dh || !target.transform.isIdentity)) target = null
        saveUndo("Draw Shape")
        var created = false
        if (target == null) {
            target = PaintLayer(name, Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888))
            layers.add(target); layerTreeModel?.roots?.add(LayerLeaf(target))
            activeLayerIndex = layers.lastIndex
            created = true
        }
        val bmp = target.bitmap
        val shapeBmp = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        val sc = Canvas(shapeBmp)
        val path = VectorObject(commands = commands.toMutableList(), style = style).toPath()
        style.fillColor?.let { fill ->
            sc.drawPath(path, Paint(if (fillAntiAlias) Paint.ANTI_ALIAS_FLAG else 0).apply { this.style = Paint.Style.FILL; color = fill; alpha = style.alpha.coerceIn(0, 255) })
        }
        if (drawStroke) sc.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE; color = style.strokeColor; alpha = style.alpha.coerceIn(0, 255)
            strokeWidth = style.strokeWidth.coerceAtLeast(0.1f); strokeCap = style.cap; strokeJoin = style.join
        })
        val alphaMask = if (!created && target.alphaLocked) captureAlphaMask(bmp) else null
        val maskBytes = combineCoverage(if (selectionRestriction && hasSelection) selectionBytesForArtwork(bmp) else null, alphaMask)
        if (maskBytes != null) {
            val maskPixels = IntArray(maskBytes.size) { (maskBytes[it].toInt() and 255) shl 24 }
            val mask = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
            mask.setPixels(maskPixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            sc.drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
            mask.recycle()
        }
        alphaMask?.recycle()
        Canvas(bmp).drawBitmap(shapeBmp, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG))
        shapeBmp.recycle()
        invalidate(); publishHistoryState()
        if (created) onLayerStackChanged?.invoke()
    }

    /** Smart-recognized closed geometry is fitted to the freehand gesture's full bounds. */
    private fun shapeGeometryBounds(shape: String, config: ShapeToolState): Pair<PointF, PointF> {
        val smartRecognition = config.activeShape == "OFF" && config.smartShapeEnabled && shape !in setOf("Line", "Polyline")
        if (!smartRecognition || shapeGesturePoints.isEmpty()) return shapeGestureStart to shapeGestureCurrent
        val left = shapeGesturePoints.minOf { it.x }; val right = shapeGesturePoints.maxOf { it.x }
        val top = shapeGesturePoints.minOf { it.y }; val bottom = shapeGesturePoints.maxOf { it.y }
        return PointF(left, top) to PointF(right, bottom)
    }

    private fun drawShapePreview(canvas: Canvas) {
        val config = shapeToolState ?: return
        val shape = shapePreviewResolvedName ?: config.activeShape.takeIf { it != "OFF" }
        val previewShape = when (shape) { "Triangle" -> "Polygon"; null -> "Polyline"; else -> shape }
        val previewState = ShapeToolState().also {
            it.activeShape = previewShape
            it.polygonSides = when {
                shape == "Triangle" -> 3
                shape == "Polygon" && config.activeShape == "OFF" -> ShapeGeometryEngine.estimatePolygonSides(shapeGesturePoints)
                else -> config.polygonSides
            }
            it.cornerRadius = config.cornerRadius
        }
        val (geometryStart, geometryEnd) = shapeGeometryBounds(previewShape, config)
        val commands = ShapeGeometryEngine.buildCommands(previewShape, geometryStart, geometryEnd, previewState, shapeGesturePoints)
        if (commands.isEmpty()) return
        val path = VectorObject(commands = commands.toMutableList()).toPath()
        val options = config.optionsFor(previewShape)
        if (options.fill && ShapeToolState.supportsFill(previewShape)) {
            val fill = Paint(if (options.antiAlias) Paint.ANTI_ALIAS_FLAG else 0).apply {
                color = if (options.fillWithCurrentColor) brushColor else options.fillColor; style = Paint.Style.FILL; alpha = 65
            }
            canvas.drawPath(path, fill)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = brushColor; style = Paint.Style.STROKE; strokeWidth = brushSize.coerceAtLeast(0.5f)
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; alpha = 210
        }
        canvas.drawPath(path, paint)
    }

    private fun finishVectorShape(x1: Float, y1: Float, x2: Float, y2: Float) {
        if (vectorDocument.activeLayer() == null) vectorDocument.addLayer()
        val left=minOf(x1,x2); val right=maxOf(x1,x2); val top=minOf(y1,y2); val bottom=maxOf(y1,y2)
        val commands = when(vectorShape) {
            "Line" -> listOf(VectorCommand.Move(x1,y1),VectorCommand.Line(x2,y2))
            "Ellipse" -> { val k=0.5522848f; val rx=(right-left)/2f; val ry=(bottom-top)/2f; val cx=(left+right)/2f; val cy=(top+bottom)/2f; listOf(VectorCommand.Move(cx+rx,cy),VectorCommand.Cubic(cx+rx,cy+k*ry,cx+k*rx,cy+ry,cx,cy+ry),VectorCommand.Cubic(cx-k*rx,cy+ry,cx-rx,cy+k*ry,cx-rx,cy),VectorCommand.Cubic(cx-rx,cy-k*ry,cx-k*rx,cy-ry,cx,cy-ry),VectorCommand.Cubic(cx+k*rx,cy-ry,cx+rx,cy-k*ry,cx+rx,cy),VectorCommand.Close) }
            else -> listOf(VectorCommand.Move(left,top),VectorCommand.Line(right,top),VectorCommand.Line(right,bottom),VectorCommand.Line(left,bottom),VectorCommand.Close)
        }
        addVectorPath(commands, VectorStyle(strokeColor=brushColor,fillColor=null,strokeWidth=brushSize), vectorShape)
    }
    fun setVectorShape(shape: String) { vectorShape = shape }
    private fun drawShape(bitmap: Bitmap, x1: Float, y1: Float, x2: Float, y2: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = brushColor; strokeWidth = brushSize.coerceAtLeast(2f); style = Paint.Style.STROKE }
        val rect = RectF(x1, y1, x2, y2).apply { sort() }; val c = Canvas(bitmap)
        when (vectorShape) { "Ellipse" -> c.drawOval(rect, p); "Line" -> c.drawLine(x1, y1, x2, y2, p); else -> c.drawRect(rect, p) }; invalidate()
    }
    fun addTextLayer(
        text: String,
        color: Int = brushColor,
        textSize: Float = 64f,
        fontFamily: String = "sans-serif",
        bold: Boolean = true,
        italic: Boolean = false,
        align: Paint.Align = Paint.Align.LEFT,
        outlineColor: Int? = null,
        outlineWidth: Float = 0f,
        shadow: Boolean = false,
        lineSpacing: Float = 1.2f
    ): ImageLayer {
        val w = documentWidth.coerceAtLeast(1)
        val h = documentHeight.coerceAtLeast(1)
        val bitmap = renderTextBitmap(w, h, text, color, textSize, fontFamily, bold, italic, align, outlineColor, outlineWidth, shadow, lineSpacing)
        val data = org.json.JSONObject().put("text", text).put("color", color).put("textSize", textSize)
            .put("fontFamily", fontFamily).put("bold", bold).put("italic", italic).put("align", align.name)
            .put("outlineColor", outlineColor ?: org.json.JSONObject.NULL).put("outlineWidth", outlineWidth)
            .put("shadow", shadow).put("lineSpacing", lineSpacing).toString()
        val left = (w - bitmap.width) / 2f
        val top = (h - bitmap.height) / 2f
        val layer = ImageLayer("Text: ${text.take(18)}", bitmap, RectF(left, top, left + bitmap.width, top + bitmap.height), textData = data)
        checkpointFor("Add Text")
        val tree = currentLayerTree()
        tree.roots.add(LayerLeaf(layer))
        installLayerTree(tree)
        activeLayerIndex = layers.indexOf(layer)
        invalidate(); publishHistoryState()
        return layer
    }

    fun updateTextLayer(
        layer: ImageLayer, text: String, color: Int, textSize: Float, fontFamily: String,
        bold: Boolean, italic: Boolean, align: Paint.Align, outlineColor: Int?,
        outlineWidth: Float, shadow: Boolean, lineSpacing: Float
    ): Boolean {
        if (layer !in layers || layer.textData == null || layer.locked) return false
        val w = documentWidth.coerceAtLeast(1); val h = documentHeight.coerceAtLeast(1)
        val replacement = renderTextBitmap(w, h, text, color, textSize, fontFamily, bold, italic, align, outlineColor, outlineWidth, shadow, lineSpacing)
        checkpointFor("Edit Text")
        val old = layer.bitmap
        val centerX = layer.bounds.centerX(); val centerY = layer.bounds.centerY()
        layer.bounds.set(centerX - replacement.width / 2f, centerY - replacement.height / 2f, centerX + replacement.width / 2f, centerY + replacement.height / 2f)
        layer.bitmap = replacement
        layer.name = "Text: ${text.take(18)}"
        layer.textData = org.json.JSONObject().put("text", text).put("color", color).put("textSize", textSize)
            .put("fontFamily", fontFamily).put("bold", bold).put("italic", italic).put("align", align.name)
            .put("outlineColor", outlineColor ?: org.json.JSONObject.NULL).put("outlineWidth", outlineWidth)
            .put("shadow", shadow).put("lineSpacing", lineSpacing).toString()
        if (old !== replacement && !old.isRecycled) old.recycle()
        invalidate(); publishHistoryState(); return true
    }

    private fun renderTextBitmap(
        documentW: Int, documentH: Int, text: String, color: Int, textSize: Float, fontFamily: String,
        bold: Boolean, italic: Boolean, align: Paint.Align, outlineColor: Int?,
        outlineWidth: Float, shadow: Boolean, lineSpacing: Float
    ): Bitmap {
        val typeStyle = when { bold && italic -> Typeface.BOLD_ITALIC; bold -> Typeface.BOLD; italic -> Typeface.ITALIC; else -> Typeface.NORMAL }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.color = color; this.textSize = textSize.coerceIn(8f, 512f)
            typeface = Typeface.create(fontFamily, typeStyle); textAlign = align
            if (shadow) setShadowLayer(this.textSize * .10f, this.textSize * .035f, this.textSize * .045f, android.graphics.Color.BLACK)
        }
        val lines = text.split("\n")
        val strokePad = if (outlineColor != null) outlineWidth.coerceIn(0f, 32f) else 0f
        val shadowPad = if (shadow) paint.textSize * .2f else 0f
        val pad = kotlin.math.ceil(strokePad + shadowPad + paint.textSize * .12f).toInt().coerceAtLeast(4)
        val maxWidth = lines.maxOfOrNull { paint.measureText(it) } ?: 1f
        val fm = paint.fontMetrics
        val lineAdvance = paint.textSize * lineSpacing.coerceIn(.8f, 2.5f)
        val contentHeight = (fm.bottom - fm.top) + (lines.size - 1) * lineAdvance
        val bitmapW = kotlin.math.ceil(maxWidth + pad * 2f).toInt().coerceAtLeast(1)
        val bitmapH = kotlin.math.ceil(contentHeight + pad * 2f).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(bitmapW, bitmapH, Bitmap.Config.ARGB_8888)
        val x = when (align) { Paint.Align.LEFT -> pad.toFloat(); Paint.Align.RIGHT -> bitmapW - pad.toFloat(); else -> bitmapW / 2f }
        var y = pad - fm.top
        val target = Canvas(bitmap)
        lines.forEach { line ->
            if (outlineColor != null && outlineWidth > 0f) {
                val stroke = Paint(paint).apply { this.color = outlineColor; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeWidth = outlineWidth.coerceIn(0f, 32f); clearShadowLayer() }
                target.drawText(line, x, y, stroke)
            }
            target.drawText(line, x, y, Paint(paint).apply { style = Paint.Style.FILL })
            y += lineAdvance
        }
        return bitmap
    }

    /** Changes only the on-screen canvas preview. It never alters layers or exported pixels. */
    fun setCanvasBackground(color: Int) {
        if (color == Color.TRANSPARENT) {
            canvasPaperPreviewColor = null
            paperMode = 3
        } else {
            canvasPaperPreviewColor = color
        }
        invalidate()
    }

    private fun stampSelection(x: Float, y: Float) {
        ensureSelectionMask(); val c = selectionCanvas ?: return
        val selectionSize = if (selectionLayerActive && activeTool == CanvasTool.SELECTION_ERASER) eraserSize else brushSize
        selectionPaint.strokeWidth = selectionSize
        selectionPaint.xfermode = if (activeTool == CanvasTool.SELECTION_ERASER || selectionErase) PorterDuffXfermode(PorterDuff.Mode.DST_OUT) else null
        path?.let { c.drawPath(it, selectionPaint) }
        c.drawCircle(x, y, selectionSize / 2f, selectionPaint)
        selectionPaint.xfermode = null
    }
    private fun samplingBitmap(fallback: Bitmap): Bitmap {
        // When coloring on a layer beneath lineart, sample only the visible stack above
        // the active layer. A white backing makes transparent ink layers behave like
        // ordinary black-on-white lineart for the RGB flood-fill boundary test.
        if (fillReferToUpperLayer && activeLayerIndex < layers.lastIndex) {
            upperLayerComposite(fallback.width, fallback.height)?.let { return it }
        }
        return when (fillReference) {
            "Current Layer" -> fallback
            "Specific Layer" -> referenceComposite(fallback.width, fallback.height) ?: fallback
            else -> canvasComposite(fallback.width, fallback.height)
        }
    }

    /** Composite visible raster/image layers strictly above the active layer, preserving
     * folder effects and clipping. The active coloring layer is intentionally excluded. */
    private fun upperLayerComposite(width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0 || activeLayerIndex >= layers.lastIndex) return null
        val tree = layerTreeModel ?: LayerTree.fromFlat(layers)
        var flatIndex = 0
        fun selectAbove(nodes: List<LayerNode>): MutableList<LayerNode> {
            val selected = mutableListOf<LayerNode>()
            nodes.forEach { node ->
                when (node) {
                    is LayerLeaf -> {
                        val index = flatIndex++
                        if (index > activeLayerIndex) selected.add(LayerLeaf(node.layer))
                    }
                    is AdjustmentLayerNode -> Unit
                    is LayerFolder -> {
                        val children = selectAbove(node.children)
                        if (children.isNotEmpty()) selected.add(LayerFolder(
                            name = node.name, children = children, visible = node.visible,
                            opacity = node.opacity, blendMode = node.blendMode,
                            clipToBelow = node.clipToBelow, collapsed = node.collapsed,
                            referenceLayer = node.referenceLayer
                        ))
                    }
                }
            }
            return selected
        }
        val nodes = selectAbove(tree.roots)
        if (nodes.isEmpty()) return null
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // White backing ensures transparent black lineart is interpreted as black ink
        // against white paper by the existing color-boundary flood-fill engine.
        output.eraseColor(Color.WHITE)
        LayerTreeRenderer.renderNodes(nodes, Canvas(output), width, height)
        return output
    }

    private fun canvasComposite(width: Int, height: Int): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawLayerStack(Canvas(out), width, height)
        vectorDocument.render(Canvas(out))
        return out
    }

    /** Builds a composite from only layers/folders marked as Reference Layer. A marked folder
     * contributes its complete rendered subtree; unmarked folders are traversed so individually
     * marked descendants remain usable. Returns null when no reference node is enabled. */
    private fun referenceComposite(width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val tree = layerTreeModel ?: LayerTree.fromFlat(layers)
        fun selected(nodes: List<LayerNode>): MutableList<LayerNode> {
            val out = mutableListOf<LayerNode>()
            nodes.forEach { node ->
                when (node) {
                    is LayerLeaf -> if (node.layer.referenceLayer) out.add(LayerLeaf(node.layer))
                    is AdjustmentLayerNode -> Unit
                    is LayerFolder -> {
                        if (node.referenceLayer) {
                            out.add(LayerFolder(node.name, node.children.toMutableList(), node.visible,
                                node.opacity, node.blendMode, node.clipToBelow, node.collapsed, true))
                        } else {
                            val children = selected(node.children)
                            if (children.isNotEmpty()) out.add(LayerFolder(node.name, children, node.visible,
                                node.opacity, node.blendMode, node.clipToBelow, node.collapsed, false))
                        }
                    }
                }
            }
            return out
        }
        val nodes = selected(tree.roots)
        if (nodes.isEmpty()) return null
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        LayerTreeRenderer.renderNodes(nodes, Canvas(output), width, height)
        return output
    }

    private fun applyMagicWand(x: Int, y: Int, gestureContinuation: Boolean = false) {
        val b = artwork ?: return; val sample = samplingBitmap(b); val pixels = IntArray(sample.width * sample.height); sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
        if (sample !== b) sample.recycle()
        val region = findConfiguredFillRegion(pixels, b.width, b.height, x, y) ?: return
        if (magicWandContinuous) {
            if (wandVisited.size != b.width * b.height) wandVisited = BooleanArray(b.width * b.height)
            val sx = x.coerceIn(0, b.width - 1); val sy = y.coerceIn(0, b.height - 1)
            if (wandVisited[sy * b.width + sx]) return
            for (ry in 0 until minOf(region.h, b.height)) for (rx in 0 until minOf(region.w, b.width)) {
                val ri = ry * region.w + rx
                if (ri < region.mask.size && region.mask[ri].toInt() != 0) wandVisited[ry * b.width + rx] = true
            }
        }
        ensureSelectionMask()
        val mask = selectionMask ?: return
        val added = Bitmap.createBitmap(mask.width, mask.height, Bitmap.Config.ARGB_8888)
        val colors = IntArray(mask.width * mask.height)
        val copyWidth = minOf(region.w, mask.width)
        val copyHeight = minOf(region.h, mask.height)
        for (y in 0 until copyHeight) for (x in 0 until copyWidth) {
            val i = y * region.w + x
            if (i < region.mask.size && region.mask[i].toInt() != 0) colors[y * mask.width + x] = Color.WHITE
        }
        added.setPixels(colors, 0, mask.width, 0, 0, mask.width, mask.height)
        val originalMode = selectionMode
        if (gestureContinuation && originalMode == SelectionMode.SET) selectionMode = SelectionMode.ADD
        compositeSelection(added)
        selectionMode = originalMode
        added.recycle()
    }
    private fun selectionBytesForArtwork(bitmap: Bitmap): ByteArray? {
        val mask = selectionMask ?: return null
        if (mask.width != bitmap.width || mask.height != bitmap.height) return null
        val argb = IntArray(mask.width * mask.height)
        mask.getPixels(argb, 0, mask.width, 0, 0, mask.width, mask.height)
        return ByteArray(argb.size) { i -> ((argb[i] ushr 24) and 255).toByte() }
    }
    private fun captureAlphaMask(bitmap: Bitmap): Bitmap {
        val pixels = IntArray(bitmap.width * bitmap.height); bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val mask = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val alphaPixels = IntArray(pixels.size) { (pixels[it] ushr 24) shl 24 }
        mask.setPixels(alphaPixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return mask
    }
    private fun applyAlphaLockPreserveAlpha(bitmap: Bitmap, alphaMask: Bitmap) {
        if (bitmap.width != alphaMask.width || bitmap.height != alphaMask.height) return
        val colors = IntArray(bitmap.width * bitmap.height); val original = IntArray(colors.size)
        bitmap.getPixels(colors, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        alphaMask.getPixels(original, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        for (i in colors.indices) colors[i] = (colors[i] and 0x00FFFFFF) or (original[i] and -0x1000000)
        bitmap.setPixels(colors, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    }
    /** Bucket Alpha Lock is an eligibility mask: every existing pixel may be recolored fully,
     * while its original alpha is retained by BucketFill.paint(preserveAlpha = true). */
    private fun combineBucketCoverage(selection: ByteArray?, alphaMask: Bitmap?): ByteArray? {
        if (selection == null && alphaMask == null) return null
        val alpha = alphaMask?.let { m -> IntArray(m.width * m.height).also { m.getPixels(it, 0, m.width, 0, 0, m.width, m.height) } }
        val count = selection?.size ?: alpha?.size ?: 0
        return ByteArray(count) { i ->
            val a = alpha?.getOrNull(i)?.let { if ((it ushr 24) > 0) 255 else 0 } ?: 255
            val b = selection?.getOrNull(i)?.toInt()?.and(255) ?: 255
            ((a * b) / 255).toByte()
        }
    }

    private fun combineCoverage(selection: ByteArray?, alphaMask: Bitmap?): ByteArray? {
        if (selection == null && alphaMask == null) return null
        val alpha = alphaMask?.let { m -> IntArray(m.width * m.height).also { m.getPixels(it, 0, m.width, 0, 0, m.width, m.height) } }
        val count = selection?.size ?: alpha?.size ?: 0
        return ByteArray(count) { i ->
            val a = alpha?.getOrNull(i)?.let { (it ushr 24) and 255 } ?: 255
            val b = selection?.getOrNull(i)?.toInt()?.and(255) ?: 255
            ((a * b) / 255).toByte()
        }
    }

    private fun calibratedPressure(event: MotionEvent, pointerIndex: Int = 0): Float {
        val raw = event.getPressure(pointerIndex).takeIf { it > 0f } ?: 1f
        if (event.getToolType(pointerIndex) != MotionEvent.TOOL_TYPE_STYLUS && event.getToolType(pointerIndex) != MotionEvent.TOOL_TYPE_ERASER) return raw.coerceIn(0f, 1f)
        return StylusInputEngine.calibratePressure(raw, stylusPressureMinimumPct / 100f, stylusPressureMaximumPct / 100f, stylusPressureCurve)
    }

    /**
     * Adds one chronological finger/stylus sample to the brush pipeline.
     * Velocity is calculated between raw input samples (not between UI frames),
     * while position stabilization remains a separate rendering concern.
     */
    private fun appendBrushInputSample(sampleX: Float, sampleY: Float, pressure: Float, sampleTime: Long, isFinger: Boolean, prefiltered: Boolean = false) {
        val dt = (sampleTime - lastBrushInputTime).coerceAtLeast(1L).toFloat()
        val distance = kotlin.math.hypot(sampleX - lastBrushInputX, sampleY - lastBrushInputY)
        // Normalize finger velocity over a wider, human drawing-speed range. The previous
        // 0.012 factor saturated ordinary finger movement near 1.0 on small brushes, which
        // removed useful speed variation before the graphite renderer could use it.
        val rawSpeed = if (lastBrushInputTime == 0L) 0f else
            (distance / dt / (activeBrushSize.coerceAtLeast(2f) * 0.06f)).coerceIn(0f, 1f)
        // Finger speed is a pressure surrogate. Smooth noisy batched touch samples while
        // retaining fast response to deliberate changes in drawing pace. Stylus input is
        // left untouched because its calibrated pressure remains the primary signal.
        val speed = if (isFinger) fingerSpeedFilter.update(rawSpeed, dt) else rawSpeed

        val pressureAlpha = if (isFinger) 0.42f else 0.65f
        filteredFingerPressure += (pressure.coerceIn(0f, 1f) - filteredFingerPressure) * pressureAlpha

        val filtered = if (stabilizerMethod == "after" || prefiltered) {
            sampleX to sampleY
        } else {
            val point = brushStabilizationEngine.update(
                sampleX, sampleY, dt, stabilizer, brushPrediction, activeBrushSize,
                1f / canvasScale().coerceAtLeast(0.0001f), resources.displayMetrics.density
            )
            point.x to point.y
        }
        if (stabilizerMethod == "after" && !prefiltered) {
            brushStrokePoints.add(PointF(sampleX, sampleY))
            path?.lineTo(sampleX, sampleY)
            livePreviewPath.lineTo(sampleX, sampleY)
        } else {
            stabilizedX = filtered.first
            stabilizedY = filtered.second
            brushStrokePoints.add(PointF(stabilizedX, stabilizedY))
            path?.lineTo(stabilizedX, stabilizedY)
            livePreviewPath.lineTo(stabilizedX, stabilizedY)
        }
        brushStrokePressures.add(filteredFingerPressure)
        brushStrokeTilts.add(0f)
        brushStrokeAzimuths.add(0f)
        brushStrokeRotations.add(0f)
        brushStrokeSpeeds.add(speed)

        lastBrushInputX = sampleX
        lastBrushInputY = sampleY
        lastBrushInputTime = sampleTime
    }

    private fun stylusTilt(event: MotionEvent, pointerIndex: Int = 0): Float =
        if (event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS || event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_ERASER)
            (event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex) / (Math.PI.toFloat() / 2f)).coerceIn(0f, 1f) else 0f

    private fun stylusAzimuth(event: MotionEvent, pointerIndex: Int = 0): Float =
        if (event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS || event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_ERASER)
            event.getOrientation(pointerIndex) else 0f

    private fun stylusRotation(event: MotionEvent, pointerIndex: Int = 0): Float =
        if (event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS || event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_ERASER)
            event.getAxisValue(MotionEvent.AXIS_RZ, pointerIndex) else 0f

    private fun drawBrushStamp(target: Canvas, x: Float, y: Float, width: Float, alpha: Int, angleDeg: Float = brushStampAngleDeg.toFloat(), tilt: Float = 0f, azimuth: Float = 0f) {
        val shape = brushStampShape
        val tiltAspect = if (stylusTiltEnabled) StylusInputEngine.tiltAspect(tilt, stylusTiltResponsePct) else 1f
        val h = width * brushStampAspectPct / 100f * tiltAspect
        val p = Paint(brushPaint).apply {
            style = Paint.Style.FILL
            strokeWidth = 0f
            this.alpha = alpha.coerceIn(0, 255)
            pathEffect = null
        }
        target.save()
        val stylusAngle = if (stylusAzimuthEnabled) Math.toDegrees(azimuth.toDouble()).toFloat() else 0f
        target.rotate(angleDeg + stylusAngle, x, y)
        if (shape == "Round") {
            target.drawOval(x - width / 2f, y - h / 2f, x + width / 2f, y + h / 2f, p)
        } else when (shape) {
            "Square" -> target.drawRect(x - width / 2f, y - h / 2f, x + width / 2f, y + h / 2f, p)
            "Diamond" -> {
                val path = Path().apply { moveTo(x, y - h / 2f); lineTo(x + width / 2f, y); lineTo(x, y + h / 2f); lineTo(x - width / 2f, y); close() }
                target.drawPath(path, p)
            }
            "Star" -> {
                val path = Path()
                for (i in 0 until 10) {
                    val radius = if (i % 2 == 0) 0.5f else 0.22f
                    val a = Math.toRadians((-90.0 + i * 36.0))
                    val px = x + kotlin.math.cos(a).toFloat() * width * radius
                    val py = y + kotlin.math.sin(a).toFloat() * h * radius
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close(); target.drawPath(path, p)
            }
        }
        target.restore()
    }

    /** Smooths the captured raw stroke after pointer-up when Method=After is selected. */
    private fun finalizeAfterStrokeSmoothing() {
        if (stabilizerMethod != "after" || stabilizer <= 0 || brushStrokePoints.size < 3) return
        val config = StabilizerStrokeConfig(
            level = (stabilizer / 10).coerceIn(0, 10),
            method = "after",
            forceFade = brushStartFadePct > 0 || brushEndFadePct > 0,
            startLength = brushStartFadePct,
            endLength = brushEndFadePct,
            prediction = brushPrediction,
            brushSize = activeBrushSize,
            // Same on-screen reach as the realtime string; sigma is about half of it.
            smoothingLength = brushStabilizationEngine.stringLengthDp(stabilizer) * resources.displayMetrics.density / canvasScale().coerceAtLeast(0.0001f) * 0.5f
        )
        val samples = brushStrokePoints.mapIndexed { index, point ->
            StabilizerStrokePoint(
                point.x, point.y,
                brushStrokePressures.getOrElse(index) { 1f },
                index.toLong()
            )
        }
        val smoothed = afterStrokeStabilizer.finalizeStrokeSmoothing(samples, config)
        brushStrokePoints.clear()
        brushStrokePoints.addAll(smoothed.map { PointF(it.x, it.y) })
        // Pressure/speed arrays retain their original sample alignment and remain unchanged.
    }

    /**
     * Builds all Mirror/Kaleidoscope copies of a finished brush pass in document space.
     * The transform list includes identity, so the user's original stroke is retained.
     * Android Canvas clips copies naturally at the document bitmap edges.
     */
    private fun renderRulerSymmetryCopies(source: Bitmap, state: RulerState): Bitmap {
        val transforms = getRulerSymmetryTransforms(state)
        if (transforms.size <= 1) return source

        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val target = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isFilterBitmap = false
            isDither = false
        }
        val matrix = Matrix()
        transforms.forEach { transform ->
            matrix.setValues(transform.values())
            target.drawBitmap(source, matrix, paint)
        }
        if (!source.isRecycled) source.recycle()
        return output
    }

    /** Initialize the symmetry origin at the document center until the user moves the guide. */
    private fun ensureRulerTransformCenter(bitmap: Bitmap) {
        val ruler = rulerState ?: return
        ruler.ensureLayout(bitmap.width, bitmap.height)
    }

    /**
     * Draw the source stroke and its Mirror/Kaleidoscope copies while the pointer is down.
     * The final commit re-renders the full-fidelity brush dynamics and applies the same
     * symmetry matrices to that finished bitmap.
     */
    private fun drawBrushSymmetryPreview(target: Canvas) {
        if (brushStrokePoints.isEmpty()) return
        val previewPath = livePreviewPath
        val previewPaint = livePreviewPaint.apply {
            set(brushPaint)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        fun drawSource() {
            // Render the in-progress stroke with the same pressure response as commit, plus
            // a short moving tail taper. This makes width/pressure changes visible before lift.
            val points = brushStrokePoints
            if (brushStyle == BrushStyle.CALLIGRAPHY && !eraserEnabled) {
                CalligraphyEngine.draw(
                    canvas = target, points = points, pressures = brushStrokePressures, speeds = brushStrokeSpeeds,
                    size = activeBrushSize, color = brushColor,
                    alpha = (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255),
                    pressureSensitivity = brushPressureThicknessSensitivity, fingerDynamics = brushStrokeUsesFingerInput,
                    nibAngleDeg = CalligraphyEngine.DEFAULT_NIB_ANGLE_DEG + brushStampAngleDeg
                )
                return
            }
            if (brushStyle == BrushStyle.AIRBRUSH && !eraserEnabled) {
                // Live spray uses the exact renderer the commit uses, so the cloud is visible and identical while drawing.
                AirbrushEngine.draw(
                    canvas = target, points = points, pressures = brushStrokePressures, speeds = brushStrokeSpeeds,
                    size = activeBrushSize, color = brushColor,
                    alpha = (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255),
                    fingerDynamics = brushStrokeUsesFingerInput, pressureSensitivity = brushPressureThicknessSensitivity
                )
                return
            }
            if (points.size == 1) {
                val p = Paint(previewPaint)
                val pressure = brushStrokePressures.firstOrNull() ?: 1f
                val pressureWidth = 1f - (brushPressureThicknessSensitivity / 100f) * (1f - pressure)
                p.strokeWidth = (activeBrushSize * brushStartThicknessPct / 100f * pressureWidth).coerceAtLeast(0.5f)
                p.alpha = (p.alpha * (1f - (brushPressureOpacitySensitivity / 100f) * (1f - pressure))).toInt().coerceIn(0,255)
                target.drawPoint(points[0].x, points[0].y, p)
                return
            }
            val lengths = FloatArray(points.size)
            for (i in 1 until points.size) lengths[i] = lengths[i-1] + kotlin.math.hypot(points[i].x-points[i-1].x, points[i].y-points[i-1].y)
            val total = lengths.last().coerceAtLeast(0.001f)
            val startFade = total * brushStartFadePct / 100f
            val endFade = total * brushEndFadePct / 100f
            // Draw the whole live stroke into one offscreen layer (bounded to the stroke) so
            // overlapping segment caps replace each other instead of stacking opacity, then
            // composite the layer once. Matches the committed result.
            var bMinX = points[0].x; var bMaxX = bMinX; var bMinY = points[0].y; var bMaxY = bMinY
            for (pt in points) { if (pt.x < bMinX) bMinX = pt.x; if (pt.x > bMaxX) bMaxX = pt.x; if (pt.y < bMinY) bMinY = pt.y; if (pt.y > bMaxY) bMaxY = pt.y }
            val layerPad = activeBrushSize * 3f + 16f
            val layerToken = target.saveLayer(RectF(bMinX - layerPad, bMinY - layerPad, bMaxX + layerPad, bMaxY + layerPad), null)
            for (i in 1 until points.size) {
                val a = points[i-1]; val b = points[i]
                val progress = lengths[i] / total
                val pressure = ((brushStrokePressures.getOrElse(i-1) { 1f }) + (brushStrokePressures.getOrElse(i) { 1f })) * 0.5f
                val speed = ((brushStrokeSpeeds.getOrElse(i-1) { 0f }) + (brushStrokeSpeeds.getOrElse(i) { 0f })) * 0.5f
                val pressureWidth = 1f - (brushPressureThicknessSensitivity / 100f) * (1f-pressure)
                val pressureAlpha = 1f - (brushPressureOpacitySensitivity / 100f) * (1f-pressure)
                val speedWidth = 1f - (brushSpeedThicknessSensitivity / 100f) * speed * 0.75f
                val speedAlpha = 1f - (brushSpeedOpacitySensitivity / 100f) * speed * 0.75f
                val endpointWidth = (brushStartThicknessPct + (brushEndThicknessPct - brushStartThicknessPct) * progress) / 100f
                val startFactor = if (startFade > 0f) (lengths[i] / startFade).coerceIn(0f, 1f) else 1f
                val endFactor = if (endFade > 0f) ((total - lengths[i]) / endFade).coerceIn(0f, 1f) else 1f
                val rawFade = minOf(startFactor, endFactor)
                val fade = if (brushFadeShape == 1) rawFade * rawFade * (3f - 2f * rawFade) else rawFade
                val endpointOpacity = (brushStartOpacityPct + (brushEndOpacityPct - brushStartOpacityPct) * progress) / 100f
                val p = Paint(previewPaint).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
                    strokeWidth = (activeBrushSize * endpointWidth * fade * pressureWidth * speedWidth).coerceAtLeast(0.45f)
                    alpha = (alpha * endpointOpacity * fade * pressureAlpha * speedAlpha).toInt().coerceIn(0,255)
                }
                target.drawLine(a.x, a.y, b.x, b.y, p)
            }
            target.restoreToCount(layerToken)
        }
        drawSource()
        val ruler = rulerState
        if (ruler != null && ruler.activeSymmetry != "OFF") {
            getRulerSymmetryTransforms(ruler).drop(1).forEach { transform ->
                val matrix = Matrix().apply {
                    setValues(transform.values())
                }
                val save = target.save()
                target.concat(matrix)
                drawSource()
                target.restoreToCount(save)
            }
        }
        if (stage21RulerMode == "Symmetry" || stage21RulerMode == "Radial" || stage21RulerMode == "Multi-axis Symmetry") {
            val cx = if (stage21RulerCenterX == 0f) (artwork?.width ?: width) / 2f else stage21RulerCenterX
            val cy = if (stage21RulerCenterY == 0f) (artwork?.height ?: height) / 2f else stage21RulerCenterY
            val count = when (stage21RulerMode) { "Symmetry" -> 2; "Multi-axis Symmetry" -> stage27SymmetryAxes * 2; else -> stage21RadialCount }
            for (i in 1 until count) {
                val save = target.save()
                when (stage21RulerMode) {
                    "Symmetry" -> target.scale(-1f, 1f, cx, cy)
                    "Radial" -> target.rotate(i * 360f / count, cx, cy)
                    "Multi-axis Symmetry" -> { target.rotate((i / 2) * 180f / stage27SymmetryAxes, cx, cy); if (i % 2 == 1) target.scale(-1f, 1f, cx, cy) }
                }
                drawSource(); target.restoreToCount(save)
            }
        }
    }

    private fun commitBrushStroke(bitmap: Bitmap) {
        var stroke = strokeBitmap ?: return
        // Re-render the stroke as short round-capped segments so thickness and opacity can
        // vary smoothly from its beginning to its end without changing the live path workflow.
        if (brushStrokePoints.isNotEmpty()) {
            // Reuse the in-progress stroke bitmap for the final quality render.
            // Allocating a second full-canvas ARGB bitmap here doubled transient stroke
            // memory (about 36 MB per 3000x3000 bitmap) on top of the layer and history.
            // The preview pixels are disposable: rebuild the committed stroke from the
            // recorded points after clearing the existing buffer.
            val dynamicStroke = stroke
            val dc = Canvas(dynamicStroke)
            dc.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            val pts = brushStrokePoints
            var total = 0f
            for (i in 1 until pts.size) total += kotlin.math.hypot(pts[i].x - pts[i-1].x, pts[i].y - pts[i-1].y)
            if (brushStyle == BrushStyle.CALLIGRAPHY && !eraserEnabled) {
                // Broad-edge nib: thick across the nib, hairline along it (see CalligraphyEngine).
                CalligraphyEngine.draw(
                    canvas = dc,
                    points = pts,
                    pressures = brushStrokePressures,
                    speeds = brushStrokeSpeeds,
                    size = activeBrushSize,
                    color = brushColor,
                    alpha = (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255),
                    pressureSensitivity = brushPressureThicknessSensitivity,
                    fingerDynamics = brushStrokeUsesFingerInput,
                    nibAngleDeg = CalligraphyEngine.DEFAULT_NIB_ANGLE_DEG + brushStampAngleDeg
                )
            } else if (total < 0.5f || pts.size == 1) {
                val p = Paint(brushPaint)
                val widthScale = brushStartThicknessPct / 100f
                val pressure = brushStrokePressures.firstOrNull() ?: 1f
                val pressureWidth = 1f - (brushPressureThicknessSensitivity / 100f) * (1f - pressure)
                val pressureAlpha = 1f - (brushPressureOpacitySensitivity / 100f) * (1f - pressure)
                p.strokeWidth = (activeBrushSize * widthScale * pressureWidth).coerceAtLeast(1f)
                p.alpha = (p.alpha * brushStartOpacityPct / 100f * pressureAlpha).toInt().coerceIn(0,255)
                dc.drawPoint(pts.first().x, pts.first().y, p)
            } else if (brushStyle == BrushStyle.SLICED_LINE && !eraserEnabled) {
                SlicedLineEngine.draw(dc, pts, brushStrokePressures, activeBrushSize, brushColor,
                    (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255), brushPressureThicknessSensitivity)
            } else if (brushStyle in setOf(BrushStyle.PENCIL, BrushStyle.SOFT_PENCIL, BrushStyle.SKETCH_PENCIL, BrushStyle.COARSE_PENCIL) && !eraserEnabled) {
                val pencilKind = when (brushStyle) {
                    BrushStyle.PENCIL -> PencilEngine.Kind.PENCIL
                    BrushStyle.SOFT_PENCIL -> PencilEngine.Kind.SOFT_PENCIL
                    BrushStyle.COARSE_PENCIL -> PencilEngine.Kind.COARSE
                    else -> PencilEngine.Kind.SKETCH
                }
                PencilEngine.draw(
                    canvas = dc,
                    input = pts,
                    pressures = brushStrokePressures,
                    speeds = brushStrokeSpeeds,
                    size = activeBrushSize,
                    color = brushColor,
                    alpha = (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255),
                    pressureThicknessPct = brushPressureThicknessSensitivity,
                    kind = pencilKind,
                    fingerDynamics = brushStrokeUsesFingerInput
                )
            } else if (brushStyle == BrushStyle.AIRBRUSH && !eraserEnabled) {
                AirbrushEngine.draw(
                    canvas = dc,
                    points = pts,
                    pressures = brushStrokePressures,
                    speeds = brushStrokeSpeeds,
                    size = activeBrushSize,
                    color = brushColor,
                    alpha = (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255),
                    fingerDynamics = brushStrokeUsesFingerInput,
                    pressureSensitivity = brushPressureThicknessSensitivity
                )
            } else if ((brushStyle == BrushStyle.MARKER || brushStyle == BrushStyle.BLURRING_MARKER) && !eraserEnabled) {
                MarkerEngine.draw(
                    canvas = dc,
                    points = pts,
                    pressures = brushStrokePressures,
                    speeds = brushStrokeSpeeds,
                    size = activeBrushSize,
                    color = brushColor,
                    alpha = (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255),
                    kind = if (brushStyle == BrushStyle.MARKER) MarkerEngine.Kind.FELT_MARKER else MarkerEngine.Kind.BLURRING_MARKER,
                    fingerDynamics = brushStrokeUsesFingerInput,
                    pressureSensitivity = brushPressureThicknessSensitivity
                )
            } else if (brushStyle == BrushStyle.COLORED_PENCIL || brushStyle == BrushStyle.CHARCOAL) {
                PigmentEngine.draw(
                    canvas = dc,
                    points = pts,
                    pressures = brushStrokePressures,
                    speeds = brushStrokeSpeeds,
                    size = activeBrushSize,
                    color = brushColor,
                    alpha = (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255),
                    kind = if (brushStyle == BrushStyle.COLORED_PENCIL) PigmentEngine.Kind.COLORED_PENCIL else PigmentEngine.Kind.CHARCOAL,
                    fingerDynamics = brushStrokeUsesFingerInput,
                    pressureSensitivity = brushPressureThicknessSensitivity
                )
            } else if (brushStyle in setOf(BrushStyle.G_PEN, BrushStyle.MAPPING_PEN, BrushStyle.SOFT_MAPPING_PEN_BLEED, BrushStyle.DIP_PEN, BrushStyle.TECHNICAL_PEN, BrushStyle.FELT_TIP) && !eraserEnabled) {
                val inkKind = when (brushStyle) {
                    BrushStyle.G_PEN -> InkEngine.Kind.G_PEN
                    BrushStyle.MAPPING_PEN -> InkEngine.Kind.MAPPING_PEN
                    BrushStyle.SOFT_MAPPING_PEN_BLEED -> InkEngine.Kind.MAPPING_PEN_BLEED
                    BrushStyle.DIP_PEN -> InkEngine.Kind.DIP_PEN
                    BrushStyle.TECHNICAL_PEN -> InkEngine.Kind.TECHNICAL_PEN
                    else -> InkEngine.Kind.FELT_TIP
                }
                InkEngine.draw(
                    canvas = dc,
                    points = pts,
                    pressures = brushStrokePressures,
                    speeds = brushStrokeSpeeds,
                    size = activeBrushSize,
                    color = brushColor,
                    alpha = (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255),
                    pressureThicknessPct = brushPressureThicknessSensitivity,
                    kind = inkKind,
                    fingerDynamics = brushStrokeUsesFingerInput
                )
            } else if (brushStyle in setOf(BrushStyle.OIL_PAINT, BrushStyle.ACRYLIC, BrushStyle.GOUACHE, BrushStyle.FLAT_BRUSH, BrushStyle.DRY_BRUSH) && !eraserEnabled) {
                val paintKind = when (brushStyle) {
                    BrushStyle.OIL_PAINT -> PaintMediaEngine.Kind.OIL
                    BrushStyle.ACRYLIC -> PaintMediaEngine.Kind.ACRYLIC
                    BrushStyle.GOUACHE -> PaintMediaEngine.Kind.GOUACHE
                    BrushStyle.FLAT_BRUSH -> PaintMediaEngine.Kind.FLAT
                    else -> PaintMediaEngine.Kind.DRY
                }
                PaintMediaEngine.draw(
                    canvas = dc,
                    points = pts,
                    pressures = brushStrokePressures,
                    speeds = brushStrokeSpeeds,
                    size = activeBrushSize,
                    color = brushColor,
                    alpha = (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255),
                    kind = paintKind,
                    fingerDynamics = brushStrokeUsesFingerInput,
                    pressureSensitivity = brushPressureThicknessSensitivity
                )
            } else if (brushStyle == BrushStyle.WATERCOLOR && !eraserEnabled) {
                WatercolorEngine.draw(
                    canvas = dc,
                    points = pts,
                    pressures = brushStrokePressures,
                    speeds = brushStrokeSpeeds,
                    size = activeBrushSize,
                    color = brushColor,
                    alpha = (brushPaint.alpha * brushStartOpacityPct / 100f).toInt().coerceIn(0, 255),
                    fingerDynamics = brushStrokeUsesFingerInput,
                    pressureSensitivity = brushPressureThicknessSensitivity
                )
            } else {
                val startFade = total * brushStartFadePct / 100f
                val endFade = total * brushEndFadePct / 100f
                var travelled = 0f
                var nextStampAt = 0f
                val densityAdjustedSpacing = activeBrushSize * brushStampSpacingPct / 100f * (100f / brushParticleDensityPct)
                val stampSpacing = densityAdjustedSpacing.coerceAtLeast(1f)
                for (i in 1 until pts.size) {
                    val a = pts[i-1]; val b = pts[i]
                    val len = kotlin.math.hypot(b.x-a.x, b.y-a.y)
                    if (len < 0.01f) continue
                    val t = ((travelled + len * 0.5f) / total).coerceIn(0f,1f)
                    val startT = if (startFade > 0f) (travelled + len * 0.5f) / startFade else 1f
                    val endT = if (endFade > 0f) (total - travelled - len * 0.5f) / endFade else 1f
                    val startFactor = if (startFade > 0f) startT.coerceIn(0f,1f) else 1f
                    val endFactor = if (endFade > 0f) endT.coerceIn(0f,1f) else 1f
                    val rawFadeFactor = minOf(startFactor, endFactor)
                    val fadeFactor = if (brushFadeShape == 1) rawFadeFactor * rawFadeFactor * (3f - 2f * rawFadeFactor) else rawFadeFactor
                    val thicknessEndpoint = brushStartThicknessPct + (brushEndThicknessPct - brushStartThicknessPct) * t
                    val thicknessFade = if (brushStartFadePct > 0 || brushEndFadePct > 0) fadeFactor else 1f
                    val opacityEndpoint = brushStartOpacityPct + (brushEndOpacityPct - brushStartOpacityPct) * t
                    val pressureA = brushStrokePressures.getOrElse(i-1) { 1f }
                    val pressureB = brushStrokePressures.getOrElse(i) { pressureA }
                    val pressure = pressureA + (pressureB - pressureA) * 0.5f
                    val speedA = brushStrokeSpeeds.getOrElse(i-1) { 0f }
                    val speedB = brushStrokeSpeeds.getOrElse(i) { speedA }
                    val speed = speedA + (speedB - speedA) * 0.5f
                    val pressureWidth = 1f - (brushPressureThicknessSensitivity / 100f) * (1f - pressure)
                    val pressureAlpha = 1f - (brushPressureOpacitySensitivity / 100f) * (1f - pressure)
                    // Faster movement can produce a finer/lighter stroke when enabled.
                    val speedWidth = 1f - (brushSpeedThicknessSensitivity / 100f) * speed * 0.75f
                    val speedAlpha = 1f - (brushSpeedOpacitySensitivity / 100f) * speed * 0.75f
                    val blurJitterFactor = if (brushBlurJitter > 0) {
                        val noise = (kotlin.math.sin((i * 12.9898f + 78.233f).toDouble()).toFloat() * 43758.5453f).let { it - kotlin.math.floor(it) }
                        1f - (brushBlurJitter / 100f) * .5f + noise * (brushBlurJitter / 100f)
                    } else 1f
                    val blurEnvelope = when {
                        t < .5f -> (brushBlurStart + (brushBlurMiddle - brushBlurStart) * (t * 2f)) / 100f
                        else -> (brushBlurMiddle + (brushBlurEnd - brushBlurMiddle) * ((t - .5f) * 2f)) / 100f
                    }.coerceIn(0f, 1f)
                    val dynamicBlurRadius = activeBrushSize * (brushBlurDegree / 100f) * .5f * blurEnvelope * blurJitterFactor
                    val blurMode = when (brushBlurShape) {
                        "Solid" -> android.graphics.BlurMaskFilter.Blur.SOLID
                        "Outer" -> android.graphics.BlurMaskFilter.Blur.OUTER
                        "Inner" -> android.graphics.BlurMaskFilter.Blur.INNER
                        else -> android.graphics.BlurMaskFilter.Blur.NORMAL
                    }
                    val p = Paint(brushPaint).apply {
                        strokeCap = Paint.Cap.ROUND
                        // SRC (replace) instead of SRC_OVER: where two neighbouring segments' round caps
                        // overlap, the pixel keeps the stroke's own alpha instead of being painted twice.
                        // This removes the "chain of circles" on semi-transparent brushes.
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
                        strokeWidth = (activeBrushSize * thicknessEndpoint / 100f * thicknessFade * pressureWidth * speedWidth).coerceAtLeast(0.5f)
                        alpha = (alpha * (opacityEndpoint / 100f) * fadeFactor * pressureAlpha * speedAlpha).toInt().coerceIn(0,255)
                        if (brushBlurShape != "Off" && dynamicBlurRadius > .5f) maskFilter = android.graphics.BlurMaskFilter(dynamicBlurRadius, blurMode)
                    }
                    if (brushStampShape == "Round" && !stylusTiltEnabled && !stylusAzimuthEnabled && !stylusRotationEnabled) {
                        dc.drawLine(a.x, a.y, b.x, b.y, p)
                    } else {
                        var local = (nextStampAt - travelled).coerceAtLeast(0f)
                        while (local <= len) {
                            val f = (local / len).coerceIn(0f, 1f)
                            val stampT = ((travelled + local) / total).coerceIn(0f, 1f)
                            val st = brushStartThicknessPct + (brushEndThicknessPct - brushStartThicknessPct) * stampT
                            val sf = if (startFade > 0f) ((travelled + local) / startFade).coerceIn(0f,1f) else 1f
                            val ef = if (endFade > 0f) ((total - travelled - local) / endFade).coerceIn(0f,1f) else 1f
                            val rawFade = minOf(sf, ef)
                            val fade = if (brushFadeShape == 1) rawFade * rawFade * (3f - 2f * rawFade) else rawFade
                            val op = brushStartOpacityPct + (brushEndOpacityPct - brushStartOpacityPct) * stampT
                            val pr = brushStrokePressures.getOrElse(i-1) { 1f } + (brushStrokePressures.getOrElse(i) { 1f } - brushStrokePressures.getOrElse(i-1) { 1f }) * f
                            val sp = brushStrokeSpeeds.getOrElse(i-1) { 0f } + (brushStrokeSpeeds.getOrElse(i) { 0f } - brushStrokeSpeeds.getOrElse(i-1) { 0f }) * f
                            val pw = 1f - (brushPressureThicknessSensitivity / 100f) * (1f-pr)
                            val pa = 1f - (brushPressureOpacitySensitivity / 100f) * (1f-pr)
                            val sw = 1f - (brushSpeedThicknessSensitivity / 100f) * sp * 0.75f
                            val sa = 1f - (brushSpeedOpacitySensitivity / 100f) * sp * 0.75f
                            val baseX = a.x + (b.x-a.x)*f
                            val baseY = a.y + (b.y-a.y)*f
                            val positionRadius = activeBrushSize * brushPositionJitterPct / 100f
                            val randomX = if (positionRadius > 0f) (kotlin.random.Random.nextFloat()*2f-1f)*positionRadius else 0f
                            val randomY = if (positionRadius > 0f) (kotlin.random.Random.nextFloat()*2f-1f)*positionRadius else 0f
                            val thicknessRandom = 1f + (kotlin.random.Random.nextFloat()*2f-1f) * brushThicknessJitterPct / 100f
                            val opacityRandom = 1f + (kotlin.random.Random.nextFloat()*2f-1f) * brushOpacityJitterPct / 100f
                            val angleRandom = (kotlin.random.Random.nextFloat()*2f-1f) * brushAngleJitterDeg
                            val stampWidth = (activeBrushSize * st / 100f * fade * pw * sw * thicknessRandom).coerceAtLeast(0.5f)
                            val stampAlpha = (brushPaint.alpha * op / 100f * fade * pa * sa * opacityRandom).toInt().coerceIn(0,255)
                            val tiltA = brushStrokeTilts.getOrElse(i-1) { 0f }; val tiltB = brushStrokeTilts.getOrElse(i) { tiltA }
                            val azA = brushStrokeAzimuths.getOrElse(i-1) { 0f }; val azB = brushStrokeAzimuths.getOrElse(i) { azA }
                            val tilt = tiltA + (tiltB - tiltA) * f
                            val azimuth = azA + (azB - azA) * f
                            val rotA = brushStrokeRotations.getOrElse(i-1) { 0f }; val rotB = brushStrokeRotations.getOrElse(i) { rotA }
                            val rotation = rotA + (rotB - rotA) * f
                            val rotationDegrees = if (stylusRotationEnabled) rotation * 180f else 0f
                            drawBrushStamp(dc, baseX + randomX, baseY + randomY, stampWidth, stampAlpha, brushStampAngleDeg + angleRandom + rotationDegrees, tilt, azimuth)
                            nextStampAt += stampSpacing
                            local = nextStampAt - travelled
                        }
                    }
                    travelled += len
                }
            }
            // dynamicStroke is the existing strokeBitmap; keep its ownership and avoid
            // recycling/replacing it while the rest of the commit pipeline uses it.
            stroke = dynamicStroke
        }
        if (brushTexturePattern != "Solid" && brushTextureOpacityPct > 0 && !eraserEnabled && !(brushStyle == BrushStyle.CHARCOAL && brushTexturePattern == "Charcoal")) {
            val anchor = brushStrokePoints.firstOrNull()
            BrushTextureEngine.apply(
                stroke = stroke,
                pattern = brushTexturePattern,
                opacityPct = brushTextureOpacityPct,
                scalePct = brushTextureScalePct,
                angleDeg = brushTextureAngleDeg,
                movesWithBrush = brushTextureMovesWithBrush,
                antialias = brushTextureAntialias,
                inverted = brushTextureInverted,
                anchorX = anchor?.x ?: 0f,
                anchorY = anchor?.y ?: 0f,
                fingerDynamics = brushStrokeUsesFingerInput,
                material = when (brushStyle) {
                    BrushStyle.PENCIL, BrushStyle.SOFT_PENCIL, BrushStyle.SKETCH_PENCIL, BrushStyle.COARSE_PENCIL, BrushStyle.CHALK -> BrushResponseCurves.Material.GRAPHITE
                    BrushStyle.COLORED_PENCIL, BrushStyle.CHARCOAL -> BrushResponseCurves.Material.PIGMENT
                    BrushStyle.PRO_PEN, BrushStyle.PEN, BrushStyle.DIP_PEN, BrushStyle.G_PEN, BrushStyle.MAPPING_PEN, BrushStyle.SOFT_MAPPING_PEN_BLEED, BrushStyle.TECHNICAL_PEN, BrushStyle.FELT_TIP, BrushStyle.BRUSH_PEN, BrushStyle.REALISTIC_INK, BrushStyle.MONOLINE, BrushStyle.CALLIGRAPHY -> BrushResponseCurves.Material.INK
                    BrushStyle.MARKER, BrushStyle.BLURRING_MARKER -> BrushResponseCurves.Material.MARKER
                    BrushStyle.AIRBRUSH -> BrushResponseCurves.Material.AIRBRUSH
                    BrushStyle.OIL_PAINT, BrushStyle.ACRYLIC, BrushStyle.GOUACHE, BrushStyle.FLAT_BRUSH, BrushStyle.DRY_BRUSH -> BrushResponseCurves.Material.PAINT
                    BrushStyle.WATERCOLOR -> BrushResponseCurves.Material.WATERCOLOR
                    else -> null
                },
                normalizedSpeed = 0f,
                speedSamples = brushStrokeSpeeds,
                strokePoints = brushStrokePoints,
                brushWidth = activeBrushSize
            )
        }
        if (!eraserEnabled && naturalMediaMode != "None") {
            NaturalMediaEngine.apply(
                stroke = stroke, destination = bitmap, mode = naturalMediaMode,
                wetnessPct = naturalMediaWetnessPct, pigmentPct = naturalMediaPigmentPct,
                paperGrainPct = naturalMediaPaperGrainPct, colorPickupPct = naturalMediaColorPickupPct
            )
        }
        // Apply symmetry once, after brush dynamics and texture, so every reflected
        // copy receives identical stamp shape, pressure, taper, jitter and texture.
        val symmetryState = rulerState
        if (symmetryState != null && symmetryState.activeSymmetry != "OFF") {
            val symmetricStroke = renderRulerSymmetryCopies(stroke, symmetryState)
            if (symmetricStroke !== stroke) {
                strokeBitmap = symmetricStroke
                stroke = symmetricStroke
            }
        }
        val stage21Stroke = applyStage21RulerCopies(stroke)
        val rulerCopiesApplied = stage21Stroke !== stroke
        if (rulerCopiesApplied) { strokeBitmap = stage21Stroke; stroke = stage21Stroke }
        val maskBytes = combineCoverage(if (selectionRestriction && hasSelection) selectionBytesForArtwork(bitmap) else null, alphaLockMask)
        if (maskBytes != null) {
            val maskPixels = IntArray(maskBytes.size) { (maskBytes[it].toInt() and 255) shl 24 }
            val mask = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            mask.setPixels(maskPixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val c = Canvas(stroke); val p = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
            c.drawBitmap(mask, 0f, 0f, p); p.xfermode = null; mask.recycle()
        }
        val compositePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            if (eraserEnabled) xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        }
        Canvas(bitmap).drawBitmap(stroke, 0f, 0f, compositePaint)
        compositePaint.xfermode = null
        // Stage 15F: the cache signature deliberately ignores bitmap generation IDs,
        // so evict the tiles intersecting this stroke. This MUST run before the point list is
        // cleared: invalidateBrushTiles() returns early for an empty list, which left stale tiles
        // on screen so strokes on reopened (layer-tree) projects never appeared.
        // Ruler copies (stage 21) can land outside the finger path, so they drop the whole cache.
        if (rulerCopiesApplied || brushStrokePoints.isEmpty()) invalidateAllCanvasTiles()
        else invalidateBrushTiles(brushStrokePoints, activeBrushSize, bitmap.width, bitmap.height)
        brushStrokePoints.clear(); brushStrokePressures.clear(); brushStrokeSpeeds.clear()
        // A pixel-history backup can be unavailable under memory pressure. In that case
        // the stroke is still committed to the live layer, so explicitly publish the
        // document change; Gallery autosave listens to this callback to mark the project dirty.
        publishHistoryState()
    }
    /** Uses the same core settings for Bucket Fill and Magic Wand so their region boundaries agree. */
    private fun findConfiguredFillRegion(pixels: IntArray, width: Int, height: Int, x: Int, y: Int): BucketFill.Region? =
        BucketFill.findRegion(
            pixels, width, height, x, y,
            (fillTolerancePct * 2).coerceIn(0, 100),
            fillGrowPx.coerceIn(-BucketFill.MAX_GROW, BucketFill.MAX_GROW),
            boundary = fillBoundary,
            gapRecognitionPx = fillGapRecognitionPx.coerceIn(0, BucketFill.MAX_GAP),
            unpaintedRecognition = fillUnpaintedRecognition
        )

    private fun applyBucketFill(bitmap: Bitmap, x: Int, y: Int, coverage: ByteArray?, fixedSample: Bitmap? = null) {
        val sample = fixedSample ?: samplingBitmap(bitmap)
        val ownsSample = fixedSample == null && sample !== bitmap
        val key = y.coerceIn(0, bitmap.height - 1) * bitmap.width + x.coerceIn(0, bitmap.width - 1)
        if (fillContinuous && continuousFillVisited.contains(key)) { if (ownsSample) sample.recycle(); return }
        val pixels = IntArray(sample.width * sample.height); sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
        if (fillNonContiguous) {
            val region = ProfessionalFillEngine.floodRegion(
                pixels, sample.width, sample.height, x, y,
                (fillTolerancePct * 2).coerceIn(0, 255), contiguous = false,
                gapCloseRadius = 0, compareAlpha = false
            )
            if (ownsSample) sample.recycle()
            if (region.pixelCount == 0) return
            if (fillContinuous) for (i in region.coverage.indices) if (region.coverage[i].toInt() != 0) continuousFillVisited.add(i)
            val targetPixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(targetPixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val fillCoverage = coverage
            val locked = alphaLockMask != null || layers.getOrNull(activeLayerIndex)?.alphaLocked == true
            for (i in targetPixels.indices) {
                val selected = region.coverage[i].toInt() and 255
                if (selected == 0) continue
                val external = fillCoverage?.get(i)?.toInt()?.and(255) ?: 255
                if (external == 0) continue
                val old = targetPixels[i]
                val oldAlpha = Color.alpha(old)
                if (locked && (oldAlpha == 0 || eraserEnabled)) continue
                // Preserve active pixels only when a separate upper line-art stack is the fill boundary.
                if (!eraserEnabled && fillUnderLine && fillReferToUpperLayer && activeLayerIndex < layers.lastIndex && oldAlpha > 0) continue
                val a = external / 255f
                fun blend(from: Int, to: Int) = (from + (to - from) * a).toInt().coerceIn(0, 255)
                if (eraserEnabled) {
                    targetPixels[i] = Color.argb((oldAlpha * (1f - a)).toInt().coerceIn(0, 255),
                        Color.red(old), Color.green(old), Color.blue(old))
                } else {
                    val outAlpha = if (locked) oldAlpha else blend(oldAlpha, Color.alpha(brushColor))
                    val red = if (oldAlpha == 0) Color.red(brushColor) else blend(Color.red(old), Color.red(brushColor))
                    val green = if (oldAlpha == 0) Color.green(brushColor) else blend(Color.green(old), Color.green(brushColor))
                    val blue = if (oldAlpha == 0) Color.blue(brushColor) else blend(Color.blue(old), Color.blue(brushColor))
                    targetPixels[i] = Color.argb(outAlpha, red, green, blue)
                }
            }
            bitmap.setPixels(targetPixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            invalidate()
            return
        }
        val region = findConfiguredFillRegion(pixels, sample.width, sample.height, x, y)
        if (ownsSample) sample.recycle()
        region ?: return
        if (fillContinuous) for (i in region.mask.indices) if (region.mask[i].toInt() != 0) continuousFillVisited.add(i)
        if (coverage != null && !region.mask.indices.any { region.mask[it].toInt() != 0 && (coverage[it].toInt() and 255) > 0 }) return
        val alphaLocked = alphaLockMask != null || layers.getOrNull(activeLayerIndex)?.alphaLocked == true
        BucketFill.paint(bitmap, region, brushColor, 255, coverage,
            erase = eraserEnabled,
            underExistingPixels = fillUnderLine && !eraserEnabled && !alphaLocked,
            preserveAlpha = alphaLocked)
    }

    /** Surrounding Fill/Eraser: the user's closed trace becomes the exact area mask. */
    private fun finishSurrounding(bitmap: Bitmap, erase: Boolean) {
        if (lassoPoints.size < 3) { lassoPoints.clear(); specialPath = null; return }
        val path = Path().apply { moveTo(lassoPoints.first().x, lassoPoints.first().y); lassoPoints.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        val area = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(area)
        maskCanvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL })
        val maskPixels = IntArray(bitmap.width * bitmap.height); area.getPixels(maskPixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val pixels = IntArray(maskPixels.size) { (maskPixels[it] ushr 24).coerceAtLeast(maskPixels[it] and 255) }
        val colors = IntArray(pixels.size); bitmap.getPixels(colors, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val selection = if (selectionRestriction && hasSelection) selectionBytesForArtwork(bitmap) else null
        val alpha = alphaLockMask?.let { a -> IntArray(a.width * a.height).also { a.getPixels(it, 0, a.width, 0, 0, a.width, a.height) } }
        for (i in colors.indices) {
            var cov = pixels[i].coerceIn(0, 255)
            cov = cov * (selection?.getOrNull(i)?.toInt()?.and(255) ?: 255) / 255
            cov = cov * (alpha?.getOrNull(i)?.let { it ushr 24 }?.coerceIn(0,255) ?: 255) / 255
            if (cov == 0) continue
            val old = colors[i]
            val oldAlpha = old ushr 24
            val alphaLocked = alphaLockMask != null
            if (erase) {
                if (!alphaLocked) {
                    val a = oldAlpha * (255 - cov) / 255
                    colors[i] = (old and 0x00FFFFFF) or (a shl 24)
                }
            } else if (alphaLocked) {
                // Alpha Lock: recolor existing pixels while preserving their exact alpha.
                val inv = 255 - cov
                val r = ((((brushColor shr 16) and 255) * cov) + (((old shr 16) and 255) * inv)) / 255
                val g = ((((brushColor shr 8) and 255) * cov) + (((old shr 8) and 255) * inv)) / 255
                val b = (((brushColor and 255) * cov) + ((old and 255) * inv)) / 255
                colors[i] = (oldAlpha shl 24) or (r shl 16) or (g shl 8) or b
            } else if (fillUnderLine) {
                // Preserve existing pixels on top of the fill (old over new fill).
                val srcA = cov
                val behind = srcA * (255 - oldAlpha) / 255
                val outA = oldAlpha + behind
                if (outA > 0) {
                    val r = ((((old shr 16) and 255) * oldAlpha) + (((brushColor shr 16) and 255) * behind)) / outA
                    val g = ((((old shr 8) and 255) * oldAlpha) + (((brushColor shr 8) and 255) * behind)) / outA
                    val b = (((old and 255) * oldAlpha) + ((brushColor and 255) * behind)) / outA
                    colors[i] = (outA.coerceIn(0,255) shl 24) or (r.coerceIn(0,255) shl 16) or (g.coerceIn(0,255) shl 8) or b.coerceIn(0,255)
                }
            } else colors[i] = (cov shl 24) or (brushColor and 0x00FFFFFF)
        }
        bitmap.setPixels(colors, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        area.recycle(); lassoPoints.clear(); specialPath = null
    }
    private fun configureBrush() {
        BrushTool.configure(brushPaint, brushStyle, brushColor, activeBrushSize, eraserEnabled,
            eraserOpacity = eraserOpacity, eraserHardness = eraserHardness,
            brushOpacity = brushOpacity, brushHardness = brushHardness,
            eraserShape = eraserShape, particleDensityPct = brushParticleDensityPct,
            blurShape = brushBlurShape, blurDegree = brushBlurDegree)
    }
    private fun saveUndo(label: String = "Drawing / Tool Edit") {
        // One full-document checkpoint is the chronological source for raster, vector,
        // layer structure, selection-mask state and transform edits.
        checkpointFor(label)
        publishHistoryState()
    }
    fun undo() {
        drainStrokeWorker()
        if (abortTransformSessions()) return
        if (layerUndoStack.isEmpty()) return
        endSoloMode()
        historyTransactionOpen = false
        historyTransactionCheckpointAttempted = false
        restoreLayerStack(layerUndoStack, layerRedoStack)
        invalidateAllCanvasTiles()
        publishHistoryState()
    }
    fun redo() {
        drainStrokeWorker()
        if (abortTransformSessions()) return
        if (layerRedoStack.isEmpty()) return
        endSoloMode()
        historyTransactionOpen = false
        historyTransactionCheckpointAttempted = false
        restoreLayerStack(layerRedoStack, layerUndoStack)
        invalidateAllCanvasTiles()
        publishHistoryState()
    }
    private fun cloneLayer(source: CanvasElement): CanvasElement {
        val bitmap = when (source) { is PaintLayer -> source.bitmap; is ImageLayer -> source.bitmap }.copy(Bitmap.Config.ARGB_8888, true)
        return when (source) {
            is PaintLayer -> PaintLayer(source.name, bitmap, source.visible, source.locked, source.opacity, source.role, source.clipToBase, source.alphaLocked, source.referenceLayer, source.stableId)
            is ImageLayer -> ImageLayer(source.name, bitmap, RectF(source.bounds), source.visible, source.locked, source.opacity, source.alphaLocked, source.referenceLayer, source.stableId, source.textData)
        }.also { copy ->
            copy.blendMode = source.blendMode; copy.fx = source.fx; copy.screenTone = source.screenTone; copy.transform.set(source.transform)
            copy.clipToBelow = source.clipToBelow; copy.referenceLayer = source.referenceLayer
            copy.repeatTransform.mode = source.repeatTransform.mode
            copy.repeatTransform.repeatX = source.repeatTransform.repeatX
            copy.repeatTransform.repeatY = source.repeatTransform.repeatY
            copy.repeatTransform.phaseX = source.repeatTransform.phaseX
            copy.repeatTransform.phaseY = source.repeatTransform.phaseY
        }
    }
    /** Deep document copy for recovery serialization. Refuse the temporary duplicate if heap headroom is unsafe. */
    fun createProjectSnapshot(): AvaProjectIO.Snapshot? = soloSuspended { createProjectSnapshotImpl() }
    private fun createProjectSnapshotImpl(): AvaProjectIO.Snapshot? {
        drainStrokeWorker()
        val runtime = Runtime.getRuntime()
        val availableHeap = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory()
        val documentBytes = layers.sumOf { layer ->
            when (layer) { is PaintLayer -> layer.bitmap.byteCount.toLong(); is ImageLayer -> layer.bitmap.byteCount.toLong() }
        } + treeMaskBytes(layerTreeModel) + (selectionMask?.takeUnless { it.isRecycled }?.byteCount?.toLong() ?: 0L)
        val reserve = maxOf(24L * 1024L * 1024L, runtime.maxMemory() / 6L)
        if (documentBytes > (availableHeap - reserve).coerceAtLeast(0L)) return null
        val copies = mutableListOf<CanvasElement>()
        try {
            layers.forEach { copies.add(cloneLayer(it)) }
            return AvaProjectIO.Snapshot(
                layers = copies,
                activeIndex = activeLayerIndex,
                tree = cloneTreeForSnapshot(layerTreeModel, layers, copies),
                toolSettings = softenProjectSettings(),
                vectorDocument = cloneVectorDocument()
            )
        } catch (error: Throwable) {
            copies.forEach { layer ->
                val bitmap = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }
                if (!bitmap.isRecycled) bitmap.recycle()
            }
            throw error
        }
    }
    private fun cloneTreeForSnapshot(source: LayerTree?, originals: List<CanvasElement>, copies: List<CanvasElement>): LayerTree? {
        if (source == null) return null
        val mapped = java.util.IdentityHashMap<CanvasElement, CanvasElement>()
        originals.forEachIndexed { i, layer -> if (i < copies.size) mapped[layer] = copies[i] }
        fun cloneNodes(nodes: List<LayerNode>): MutableList<LayerNode> {
            val result = mutableListOf<LayerNode>()
            nodes.forEach { node ->
                val copied: LayerNode? = when (node) {
                    is LayerLeaf -> mapped[node.layer]?.let { LayerLeaf(it) }
                    is LayerFolder -> LayerFolder(node.name, cloneNodes(node.children), node.visible, node.opacity, node.blendMode, node.clipToBelow, node.collapsed, node.referenceLayer)
                    is AdjustmentLayerNode -> node.copy(masterCurve=node.masterCurve.copyOf(), redCurve=node.redCurve.copyOf(), greenCurve=node.greenCurve.copyOf(), blueCurve=node.blueCurve.copyOf())
                }
                if (copied != null) {
                    copied.maskEnabled = node.maskEnabled
                    copied.maskBitmap = node.maskBitmap?.takeUnless { it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true)
                    result.add(copied)
                }
            }
            return result
        }
        return LayerTree(cloneNodes(source.roots))
    }
    private fun cloneVectorDocument(source: VectorDocument = vectorDocument): VectorDocument = VectorDocument().also { copy ->
        source.layers.forEach { layer ->
            val cloned = VectorLayer(layer.name, layer.visible, layer.locked, layer.opacity)
            layer.objects.forEach { obj -> cloned.objects.add(VectorObject(obj.id, obj.name, obj.commands.toMutableList(), obj.style.copy(), obj.visible)) }
            copy.layers.add(cloned)
        }
        copy.activeLayerIndex = source.activeLayerIndex
    }

    private fun checkpointLayerStack(stack: ArrayDeque<LayerStackSnapshot>, label: String = "Edit"): Boolean {
        val runtime = Runtime.getRuntime()
        val availableHeap = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory()
        val estimatedBytes = layers.sumOf { layer ->
            when (layer) { is PaintLayer -> layer.bitmap.byteCount.toLong(); is ImageLayer -> layer.bitmap.byteCount.toLong() }
        } + treeMaskBytes(layerTreeModel) + (selectionMask?.takeUnless { it.isRecycled }?.byteCount?.toLong() ?: 0L)
        val reserve = maxOf(24L * 1024L * 1024L, runtime.maxMemory() / 6L)
        val checkpointBudget = minOf(historyMemoryBudgetBytes(), (availableHeap - reserve).coerceAtLeast(0L))
        if (estimatedBytes > checkpointBudget) {
            publishHistoryState()
            return false
        }
        val copies = mutableListOf<CanvasElement>()
        var selectionCopy: Bitmap? = null
        try {
            layers.forEach { copies.add(cloneLayer(it)) }
            selectionCopy = selectionMask?.takeUnless { it.isRecycled }?.copy(Bitmap.Config.ALPHA_8, true)
            stack.addLast(LayerStackSnapshot(
                copies, activeLayerIndex, cloneTreeForSnapshot(layerTreeModel, layers, copies),
                cloneVectorDocument(), label, selectionCopy, hasSelection, selectionMode, gradientLayerDocumentsJson
            ))
            pruneHistorySnapshots()
            publishHistoryState()
            return true
        } catch (oom: OutOfMemoryError) {
            copies.forEach { layer ->
                val bitmap = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }
                if (!bitmap.isRecycled) bitmap.recycle()
            }
            selectionCopy?.takeUnless { it.isRecycled }?.recycle()
            // Large documents may exceed the available memory budget. Keep editing alive
            // rather than crashing; the current operation proceeds without a new checkpoint.
        }
        publishHistoryState()
        return false
    }

    private fun treeMaskBytes(tree: LayerTree?): Long {
        if (tree == null) return 0L
        fun sum(nodes: List<LayerNode>): Long = nodes.sumOf { node ->
            (node.maskBitmap?.takeUnless { it.isRecycled }?.byteCount?.toLong() ?: 0L) +
                if (node is LayerFolder) sum(node.children) else 0L
        }
        return sum(tree.roots)
    }

    private fun disposeTreeMasks(tree: LayerTree?) {
        if (tree == null) return
        fun dispose(nodes: List<LayerNode>) {
            nodes.forEach { node ->
                node.maskBitmap?.takeUnless { it.isRecycled }?.recycle()
                node.maskBitmap = null
                if (node is LayerFolder) dispose(node.children)
            }
        }
        dispose(tree.roots)
    }

    private fun snapshotBytes(snapshot: LayerStackSnapshot): Long {
        val layerBytes = snapshot.layers.sumOf { layer ->
            when (layer) { is PaintLayer -> layer.bitmap.byteCount.toLong(); is ImageLayer -> layer.bitmap.byteCount.toLong() }
        }
        val deltaBytes = snapshot.delta?.let { delta ->
            delta.compressedPixels?.size?.toLong()
                ?: delta.pixels?.takeUnless { it.isRecycled }?.byteCount?.toLong()
                ?: 0L
        } ?: 0L
        return layerBytes + treeMaskBytes(snapshot.tree) + (snapshot.selectionMask?.byteCount?.toLong() ?: 0L) + deltaBytes
    }

    /** Bounds memory across undo and redo while always retaining the newest available step. */
    private fun historyMemoryBudgetBytes(): Long {
        val runtime = Runtime.getRuntime()
        return CanvasMemoryPolicy.historyBudgetBytes(runtime.maxMemory(), runtime.totalMemory(), runtime.freeMemory())
    }

    private fun pruneHistorySnapshots() {
        val maxEntries = 40
        val maxBytes = historyMemoryBudgetBytes()
        fun totalBytes() = (layerUndoStack.asSequence() + layerRedoStack.asSequence()).sumOf(::snapshotBytes)
        while (layerUndoStack.size + layerRedoStack.size > maxEntries || totalBytes() > maxBytes) {
            val oldest = when {
                layerUndoStack.size > 1 -> layerUndoStack.removeFirst()
                layerRedoStack.size > 1 -> layerRedoStack.removeFirst()
                layerUndoStack.isNotEmpty() && layerRedoStack.isNotEmpty() -> layerRedoStack.removeFirst()
                else -> null
            } ?: break
            disposeLayerSnapshot(oldest)
        }
    }
    private fun restoreLayerStack(source: ArrayDeque<LayerStackSnapshot>, destination: ArrayDeque<LayerStackSnapshot>) {
        if (source.isEmpty()) return
        if (source.lastOrNull()?.delta != null) { applyPixelDelta(source, destination); return }
        // A restore is a two-sided history operation: do not consume the requested
        // undo/redo state unless the current document can first be captured on the
        // opposite stack. Otherwise the operation would appear to succeed but make
        // the reverse action impossible (commonly after memory pressure/OOM).
        val restored = source.removeLast()
        // Prepare every allocation that can fail before changing the live document.
        // In particular, selection restoration used to copy its bitmap after the layer
        // swap, which could leave a half-restored document on OutOfMemoryError.
        val restoredSelection: Bitmap? = try {
            restored.selectionMask?.takeUnless { it.isRecycled }?.copy(Bitmap.Config.ALPHA_8, true)
        } catch (oom: OutOfMemoryError) {
            source.addLast(restored)
            publishHistoryState()
            return
        }
        if (!checkpointLayerStack(destination, restored.label)) {
            restoredSelection?.takeUnless { it.isRecycled }?.recycle()
            source.addLast(restored)
            publishHistoryState()
            return
        }
        layers.forEach { layer -> val b = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }; if (!b.isRecycled) b.recycle() }
        disposeTreeMasks(layerTreeModel)
        layers.clear(); layers.addAll(restored.layers)
        layerTreeModel = restored.tree
        activeLayerIndex = restored.activeIndex.coerceIn(layers.indices)
        vectorDocument.layers.clear(); vectorDocument.layers.addAll(restored.vectors.layers); vectorDocument.activeLayerIndex = restored.vectors.activeLayerIndex
        selectionMask?.takeUnless { it.isRecycled }?.recycle()
        selectionMask = restoredSelection
        selectionCanvas = selectionMask?.let { Canvas(it) }
        hasSelection = restored.hasSelection
        selectionMode = restored.selectionMode
        gradientLayerDocumentsJson = restored.gradientDocumentsJson
        gradientLayerRenderSignatures.clear()
        restored.selectionMask?.takeUnless { it.isRecycled }?.recycle()
        artwork = layers.firstOrNull()?.let { layer ->
            when (layer) {
                is PaintLayer -> layer.bitmap
                is ImageLayer -> layer.bitmap
            }
        }?.takeUnless { it.isRecycled }
        historyTransactionOpen = false
        historyTransactionCheckpointAttempted = false
        invalidate()
        publishHistoryState()
    }

    // ---- Per-stroke pixel history ------------------------------------------------------------
    // Brush, Smudge, Soften, Bucket Fill and Healing/Clone only change the active raster layer.
    // Instead of cloning every layer before each stroke, we keep ONE copy of that layer while the
    // stroke runs, and afterwards store only the rectangle that actually changed.
    private val pixelHistoryTools = setOf(CanvasTool.BRUSH, CanvasTool.SMUDGE, CanvasTool.SOFTEN, CanvasTool.FILL, CanvasTool.HEALING_CLONE)
    private var strokeBackup: Bitmap? = null
    private var strokeBackupLayerId: String? = null
    private var strokeBackupLabel: String = "Drawing / Tool Edit"
    private val deltaSrcPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }

    private fun releaseStrokeBackup() {
        strokeBackup?.takeUnless { it.isRecycled }?.recycle()
        strokeBackup = null; strokeBackupLayerId = null
    }

    /** Returns false when no backup could be made, so the caller falls back to a full checkpoint. */
    private fun beginStrokeBackup(label: String): Boolean {
        releaseStrokeBackup()
        val layer = layers.getOrNull(activeLayerIndex) as? PaintLayer ?: return false
        if (layer.bitmap.isRecycled) return false
        val runtime = Runtime.getRuntime()
        val availableHeap = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory()
        val reserve = maxOf(24L * 1024L * 1024L, runtime.maxMemory() / 6L)
        val backupBudget = minOf(historyMemoryBudgetBytes(), (availableHeap - reserve).coerceAtLeast(0L))
        if (layer.bitmap.byteCount.toLong() > backupBudget) return false
        return try {
            strokeBackup = layer.bitmap.copy(Bitmap.Config.ARGB_8888, false)
            strokeBackupLayerId = layer.stableId
            strokeBackupLabel = label
            strokeBackup != null
        } catch (oom: OutOfMemoryError) { strokeBackup = null; false }
    }

    /** Diffs the layer against the pre-stroke copy and pushes a small history step if anything changed. */
    private fun commitStrokeBackupAsHistory() {
        val backup = strokeBackup ?: return
        val layerId = strokeBackupLayerId
        val label = strokeBackupLabel
        strokeBackup = null; strokeBackupLayerId = null
        try {
            val layer = layers.firstOrNull { it.stableId == layerId } as? PaintLayer ?: return
            val current = layer.bitmap
            if (current.isRecycled || backup.isRecycled || current.width != backup.width || current.height != backup.height) return
            val w = current.width; val h = current.height
            val band = 32
            val before = IntArray(w * band); val after = IntArray(w * band)
            var minX = w; var minY = h; var maxX = -1; var maxY = -1
            var y = 0
            while (y < h) {
                val rows = minOf(band, h - y)
                backup.getPixels(before, 0, w, 0, y, w, rows)
                current.getPixels(after, 0, w, 0, y, w, rows)
                for (r in 0 until rows) {
                    val base = r * w
                    var first = -1; var last = -1
                    for (x in 0 until w) {
                        if (before[base + x] != after[base + x]) { if (first < 0) first = x; last = x }
                    }
                    if (first >= 0) {
                        if (first < minX) minX = first
                        if (last > maxX) maxX = last
                        if (y + r < minY) minY = y + r
                        if (y + r > maxY) maxY = y + r
                    }
                }
                y += rows
            }
            if (maxX < 0) return // nothing changed: no empty undo step
            val crop = Bitmap.createBitmap(maxX - minX + 1, maxY - minY + 1, Bitmap.Config.ARGB_8888)
            Canvas(crop).drawBitmap(backup, -minX.toFloat(), -minY.toFloat(), deltaSrcPaint)
            layerUndoStack.addLast(LayerStackSnapshot(
                layers = mutableListOf(), activeIndex = activeLayerIndex, tree = null, vectors = VectorDocument(),
                label = label, selectionMask = null, hasSelection = false, selectionMode = selectionMode,
                gradientDocumentsJson = gradientLayerDocumentsJson,
                delta = createPixelDelta(layer.stableId, minX, minY, crop)
            ))
            clearLayerSnapshots(layerRedoStack)
            pruneHistorySnapshots()
            publishHistoryState()
        } catch (oom: OutOfMemoryError) {
            // Keep drawing alive; this one stroke just has no undo step.
        } finally {
            if (!backup.isRecycled) backup.recycle()
        }
    }

    private fun applyPixelDelta(source: ArrayDeque<LayerStackSnapshot>, destination: ArrayDeque<LayerStackSnapshot>) {
        val entry = source.lastOrNull() ?: return
        // Keep the source entry intact unless the opposite pixels have been captured
        // successfully. This makes undo/redo atomic under memory pressure.
        if (!applyPixelDeltaEntry(entry, destination)) {
            publishHistoryState()
            return
        }
        source.removeLast()
        disposeLayerSnapshot(entry)
        historyTransactionOpen = false
        historyTransactionCheckpointAttempted = false
        invalidate()
        publishHistoryState()
    }

    private fun createPixelDelta(layerId: String, left: Int, top: Int, bitmap: Bitmap): PixelDelta {
        val width = bitmap.width
        val height = bitmap.height
        // PNG is lossless. Keep it only when it saves memory; noisy brush textures often
        // compress poorly, so those retain the raw bitmap instead of wasting CPU/heap.
        return try {
            val output = ByteArrayOutputStream()
            if (bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                val bytes = output.toByteArray()
                if (bytes.size < bitmap.byteCount) {
                    bitmap.takeUnless { it.isRecycled }?.recycle()
                    PixelDelta(layerId, left, top, width, height, compressedPixels = bytes)
                } else {
                    PixelDelta(layerId, left, top, width, height, pixels = bitmap)
                }
            } else {
                PixelDelta(layerId, left, top, width, height, pixels = bitmap)
            }
        } catch (oom: OutOfMemoryError) {
            PixelDelta(layerId, left, top, width, height, pixels = bitmap)
        } catch (error: Exception) {
            PixelDelta(layerId, left, top, width, height, pixels = bitmap)
        }
    }

    private fun materializePixelDelta(delta: PixelDelta): Bitmap? {
        val raw = delta.pixels
        if (raw != null) return raw.takeUnless { it.isRecycled }
        val bytes = delta.compressedPixels ?: return null
        return try {
            val decoded = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            if (decoded.isRecycled || decoded.width != delta.width || decoded.height != delta.height) {
                decoded.takeUnless { it.isRecycled }?.recycle()
                null
            } else decoded
        } catch (oom: OutOfMemoryError) { null }
    }

    private fun applyPixelDeltaEntry(entry: LayerStackSnapshot, destination: ArrayDeque<LayerStackSnapshot>): Boolean {
        val delta = entry.delta ?: return false
        val layerIndex = layers.indexOfFirst { it.stableId == delta.layerId }
        val layer = layers.getOrNull(layerIndex) as? PaintLayer ?: return false
        val target = layer.bitmap
        if (target.isRecycled || delta.width <= 0 || delta.height <= 0 ||
            delta.left < 0 || delta.top < 0 || delta.left + delta.width > target.width || delta.top + delta.height > target.height) return false

        val requestedPixels = materializePixelDelta(delta) ?: return false
        val decodedTemporary = delta.pixels == null
        try {
            // Capture and encode the opposite state before touching the live layer.
            val oppositeBitmap = try {
                Bitmap.createBitmap(delta.width, delta.height, Bitmap.Config.ARGB_8888).also {
                    Canvas(it).drawBitmap(target, -delta.left.toFloat(), -delta.top.toFloat(), deltaSrcPaint)
                }
            } catch (oom: OutOfMemoryError) { null } ?: return false
            val opposite = try {
                createPixelDelta(delta.layerId, delta.left, delta.top, oppositeBitmap)
            } catch (error: Throwable) {
                oppositeBitmap.takeUnless { it.isRecycled }?.recycle()
                return false
            }
            destination.addLast(LayerStackSnapshot(
                layers = mutableListOf(), activeIndex = layerIndex, tree = null, vectors = VectorDocument(),
                label = entry.label, selectionMask = null, hasSelection = false, selectionMode = selectionMode,
                gradientDocumentsJson = gradientLayerDocumentsJson,
                delta = opposite
            ))
            // Store the reverse step first, then enforce the shared bounded history policy.
            pruneHistorySnapshots()
            Canvas(target).drawBitmap(requestedPixels, delta.left.toFloat(), delta.top.toFloat(), deltaSrcPaint)
            activeLayerIndex = layerIndex
            return true
        } finally {
            if (decodedTemporary) requestedPixels.takeUnless { it.isRecycled }?.recycle()
        }
    }

    // ---- Brush stroke display cache ------------------------------------------------------------
    // While a brush stroke is being drawn the layers do not change (the stroke is only a preview
    // until finger-up). Compositing the whole stack on every frame was the main cost, so the stack
    // is rendered once at touch-down and that single bitmap is drawn for every frame of the stroke.
    private var strokeStackCache: Bitmap? = null
    private val strokeCachePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val livePreviewPath = Path()
    private val livePreviewPaint = Paint()

    private fun releaseStrokeStackCache() {
        strokeStackCache?.takeUnless { it.isRecycled }?.recycle()
        strokeStackCache = null
        strokeBelowCache?.takeUnless { it.isRecycled }?.recycle()
        strokeBelowCache = null
        strokeSplitIndex = -1
    }

    // ---- Smudge / Soften / Healing: split display cache -----------------------------------------
    // These tools edit the active layer in place, so the active layer and everything above it must be
    // drawn live. Everything BELOW the active top-level node cannot change during the stroke, so it is
    // composited once into a bitmap and reused for every frame.
    private var strokeBelowCache: Bitmap? = null
    private var strokeSplitIndex = -1

    private fun nodeContainsLayer(node: LayerNode, layer: CanvasElement): Boolean = when (node) {
        is LayerLeaf -> node.layer === layer
        is LayerFolder -> node.children.any { nodeContainsLayer(it, layer) }
        is AdjustmentLayerNode -> false
    }

    /**
     * Optional full-document preview bitmaps must not consume the heap reserve needed by
     * the active document, history, and editor UI. Returning false is safe: callers simply
     * use the existing uncached/live rendering path.
     */
    private fun hasTransientBitmapBudget(width: Int, height: Int): Boolean {
        val runtime = Runtime.getRuntime()
        return CanvasMemoryPolicy.hasTransientBitmapBudget(
            width, height, runtime.maxMemory(), runtime.totalMemory(), runtime.freeMemory()
        )
    }

    private fun beginStrokeBelowCache(docWidth: Int, docHeight: Int) {
        releaseStrokeStackCache()
        if (docWidth <= 0 || docHeight <= 0) return
        val tree = layerTreeModel ?: return
        val active = layers.getOrNull(activeLayerIndex) ?: return
        var split = tree.roots.indexOfFirst { nodeContainsLayer(it, active) }
        if (split < 0) return
        // A clipped node needs the layer it clips to, so include that base in the live part.
        while (split > 0 && tree.roots[split].clipToBelow) split--
        if (split == 0) return // nothing below worth caching
        // This is an optional full-document bitmap. Skip it when the editor needs the memory;
        // the stack is then drawn live, which is slower but avoids this extra allocation.
        if (!hasTransientBitmapBudget(docWidth, docHeight)) return
        try {
            ensureProceduralGradientLayerCaches(docWidth, docHeight)
            val cache = Bitmap.createBitmap(docWidth, docHeight, Bitmap.Config.ARGB_8888)
            LayerTreeRenderer.renderNodes(tree.roots.subList(0, split), Canvas(cache), docWidth, docHeight)
            strokeBelowCache = cache
            strokeSplitIndex = split
        } catch (oom: OutOfMemoryError) { strokeBelowCache = null; strokeSplitIndex = -1 }
    }

    // ---- Smudge / Soften: background stamping ----------------------------------------------------
    // The pixel work for each touch move runs on one worker thread, in order, so the screen keeps
    // responding while a large brush is still being applied. Finger-up (and undo/redo) wait for the
    // queue to finish before touching the layer.
    private var strokeExecutor: java.util.concurrent.ExecutorService? = null
    private val strokeExecutorLock = Any()
    // Protect the active layer bitmap while background Smudge/Soften stamps mutate it.
    // The view compositor takes the read lock; worker pixel operations take the write lock.
    private val layerPixelLock = java.util.concurrent.locks.ReentrantReadWriteLock()
    private val pendingStrokeTasks = java.util.concurrent.atomic.AtomicInteger(0)

    private fun getStrokeExecutor(): java.util.concurrent.ExecutorService = synchronized(strokeExecutorLock) {
        strokeExecutor ?: java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "ava-stroke").apply { isDaemon = true }
        }.also { strokeExecutor = it }
    }

    private fun runStrokeTask(task: () -> Unit) {
        val executor = getStrokeExecutor()
        pendingStrokeTasks.incrementAndGet()
        try {
            executor.execute {
                val writeLock = layerPixelLock.writeLock()
                writeLock.lock()
                try {
                    task()
                } catch (t: Throwable) {
                    android.util.Log.e("AvaStroke", "stroke step failed", t)
                } finally {
                    writeLock.unlock()
                    pendingStrokeTasks.decrementAndGet()
                    postInvalidate()
                }
            }
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            pendingStrokeTasks.decrementAndGet()
            // Never fall back to doing pixel work on the UI thread. Rejection means the
            // worker is no longer accepting work; running this task inline could freeze
            // the editor or race a document reset. Keep the failure visible in Logcat.
            android.util.Log.e("AvaStroke", "stroke worker rejected a pixel task", e)
        }
    }

    /**
     * Smudge / Soften moves are coalesced: the worker is never more than two tasks behind, and each task
     * applies the NEWEST finger position (dragTo interpolates the stamps in between). Without this a big
     * brush on a large canvas queues stamp work faster than it can run, the backlog grows without limit
     * and finger-up blocks the UI thread until it drains (ANR -> "app stopped working").
     */
    private val pendingStrokeMove = java.util.concurrent.atomic.AtomicReference<FloatArray?>(null)

    private fun queueStrokeMove(s: PixelStroker, x: Float, y: Float, pressure: Float, speed: Float) {
        pendingStrokeMove.set(floatArrayOf(x, y, pressure, speed))
        if (pendingStrokeTasks.get() >= 2) return // a queued task will pick up the newest point
        runStrokeTask { pendingStrokeMove.getAndSet(null)?.let { m -> s.dragTo(m[0], m[1], m[2], m[3]) } }
    }

    /** Applies a point that was coalesced but never picked up. Call only after the worker is drained. */
    private fun flushPendingStrokeMove() {
        val m = pendingStrokeMove.getAndSet(null) ?: return
        val writeLock = layerPixelLock.writeLock()
        writeLock.lock()
        try { stroker?.dragTo(m[0], m[1], m[2], m[3]) }
        catch (t: Throwable) { android.util.Log.e("AvaStroke", "flush failed", t) }
        finally { writeLock.unlock() }
    }

    private fun drainStrokeWorker() {
        val executor = strokeExecutor ?: return
        try {
            // The barrier runs after every queued stamp. It also consumes the newest
            // coalesced pointer sample, which may be waiting without its own queued task
            // when the two-task limit was reached. This keeps save/reset/undo boundaries
            // from silently omitting the tail of a Smudge/Soften stroke.
            executor.submit {
                val writeLock = layerPixelLock.writeLock()
                writeLock.lock()
                try {
                    pendingStrokeMove.getAndSet(null)?.let { move ->
                        stroker?.dragTo(move[0], move[1], move[2], move[3])
                    }
                } finally {
                    writeLock.unlock()
                }
            }.get()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            android.util.Log.w("AvaStroke", "interrupted while waiting for stroke worker", e)
        } catch (e: java.util.concurrent.ExecutionException) {
            android.util.Log.e("AvaStroke", "stroke worker drain failed", e.cause ?: e)
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            android.util.Log.e("AvaStroke", "stroke worker rejected drain barrier", e)
        }
    }

    private fun beginStrokeStackCache(docWidth: Int, docHeight: Int) {
        releaseStrokeStackCache()
        // Brush stack cache is only a speed optimization. If there is not enough heap
        // headroom, onDraw() already has a correct uncached rendering fallback.
        if (!hasTransientBitmapBudget(docWidth, docHeight)) return
        try {
            val cache = Bitmap.createBitmap(docWidth, docHeight, Bitmap.Config.ARGB_8888)
            drawLayerStack(Canvas(cache), docWidth, docHeight)
            strokeStackCache = cache
        } catch (oom: OutOfMemoryError) {
            strokeStackCache = null
            android.util.Log.w("AvaMemory", "Skipping brush stack preview cache after allocation failure", oom)
        }
    }

    private fun disposeLayerSnapshot(snapshot: LayerStackSnapshot) {
        snapshot.layers.forEach { layer -> val b = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }; if (!b.isRecycled) b.recycle() }
        disposeTreeMasks(snapshot.tree)
        snapshot.selectionMask?.takeUnless { it.isRecycled }?.recycle()
        snapshot.delta?.pixels?.takeUnless { it.isRecycled }?.recycle()
    }
    private fun clearLayerSnapshots(stack: ArrayDeque<LayerStackSnapshot>) {
        while (stack.isNotEmpty()) disposeLayerSnapshot(stack.removeLast())
        publishHistoryState()
    }
    private fun syncBaseLayer(bitmap: Bitmap) { if (layers.isEmpty()) layers.add(PaintLayer("Layer 1", bitmap)) else layers[0] = PaintLayer("Layer 1", bitmap) }
    /** Adds a photo without resampling its pixels. Only its on-canvas display bounds are fitted. */
    fun addImageLayerFitToCanvas(bitmap: Bitmap, name: String = "Photo") {
        checkpointFor("Import Image")
        val canvasWidth = (layers.firstOrNull()?.let { layer ->
            when (layer) { is PaintLayer -> layer.bitmap.width; is ImageLayer -> layer.bitmap.width }
        } ?: width).coerceAtLeast(1)
        val canvasHeight = (layers.firstOrNull()?.let { layer ->
            when (layer) { is PaintLayer -> layer.bitmap.height; is ImageLayer -> layer.bitmap.height }
        } ?: height).coerceAtLeast(1)
        // Fit inside the canvas with a small margin, preserving the source bitmap resolution/aspect ratio.
        val fitScale = minOf((canvasWidth * 0.90f) / bitmap.width, (canvasHeight * 0.90f) / bitmap.height)
        val displayWidth = bitmap.width * fitScale
        val displayHeight = bitmap.height * fitScale
        val left = (canvasWidth - displayWidth) / 2f
        val top = (canvasHeight - displayHeight) / 2f
        val layer = ImageLayer(name = name, bitmap = bitmap,
            bounds = RectF(left, top, left + displayWidth, top + displayHeight))
        val tree = currentLayerTree()
        tree.roots.add(LayerLeaf(layer))
        installLayerTree(tree)
        activeLayerIndex = layers.indexOf(layer)
        invalidate(); publishHistoryState()
    }

    /** Legacy placement keeps the source pixel dimensions as its canvas bounds. */
    fun addImageLayer(bitmap: Bitmap, name: String = "Image layer") {
        checkpointFor(if (name.startsWith("Text:")) "Add Text" else "Add Image Layer")
        val layer = ImageLayer(name = name, bitmap = bitmap)
        val tree = currentLayerTree()
        tree.roots.add(LayerLeaf(layer))
        installLayerTree(tree)
        activeLayerIndex = layers.indexOf(layer); invalidate(); publishHistoryState()
    }

    /** Starts a non-destructive full-canvas material preview above the current layer stack. */
    fun beginMaterialPreview(bitmap: Bitmap, name: String = "Material Preview", fitInside: Boolean = false) {
        cancelMaterialPreview()
        materialPreviewPreviousActiveIndex = activeLayerIndex
        val bounds = if (fitInside) {
            val fit = minOf((documentWidth * 0.90f) / bitmap.width.coerceAtLeast(1), (documentHeight * 0.90f) / bitmap.height.coerceAtLeast(1))
            val w = bitmap.width * fit
            val h = bitmap.height * fit
            val left = (documentWidth - w) / 2f
            val top = (documentHeight - h) / 2f
            RectF(left, top, left + w, top + h)
        } else RectF(0f, 0f, documentWidth.toFloat(), documentHeight.toFloat())
        materialPreviewLayer = ImageLayer(name, bitmap, bounds)
        invalidate()
    }

    /** Replaces the temporary preview bitmap while retaining the live canvas overlay. */
    fun updateMaterialPreview(bitmap: Bitmap) {
        val layer = materialPreviewLayer ?: return
        val old = layer.bitmap
        layer.bitmap = bitmap
        if (old !== bitmap && !old.isRecycled) old.recycle()
        invalidate()
    }

    /** Applies non-destructive placement scale and rotation to the temporary material preview. */
    fun setMaterialPreviewTransform(scale: Float, rotationDegrees: Float, opacity: Float) {
        val preview = materialPreviewLayer ?: return
        val cx = documentWidth / 2f
        val cy = documentHeight / 2f
        preview.transform.reset()
        preview.transform.postScale(scale.coerceIn(0.1f, 4f), scale.coerceIn(0.1f, 4f), cx, cy)
        preview.transform.postRotate(rotationDegrees, cx, cy)
        preview.opacity = opacity.coerceIn(0f, 1f)
        invalidate()
    }

    /** Commits a procedural raster layer, or preserves an imported image as an editable ImageLayer. */
    fun confirmMaterialPreview(preserveImage: Boolean = false) {
        val preview = materialPreviewLayer ?: return
        checkpointFor("Place Material")
        val layer: CanvasElement = if (preserveImage) {
            ImageLayer(
                name = preview.name.removeSuffix(" Preview"),
                bitmap = preview.bitmap,
                bounds = RectF(preview.bounds),
                visible = preview.visible,
                opacity = preview.opacity,
                alphaLocked = preview.alphaLocked
            ).also { it.transform.set(preview.transform) }
        } else {
            val flattened = Bitmap.createBitmap(documentWidth.coerceAtLeast(1), documentHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            Canvas(flattened).also { preview.draw(it, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)) }
            if (!preview.bitmap.isRecycled) preview.bitmap.recycle()
            PaintLayer(preview.name.removeSuffix(" Preview"), flattened)
        }
        layers.add(layer); layerTreeModel?.roots?.add(LayerLeaf(layer))
        activeLayerIndex = layers.lastIndex
        materialPreviewLayer = null
        invalidate(); publishHistoryState()
    }

    /** Discards the live preview without changing the document or its history. */
    fun cancelMaterialPreview() {
        val preview = materialPreviewLayer ?: return
        if (!preview.bitmap.isRecycled) preview.bitmap.recycle()
        materialPreviewLayer = null
        activeLayerIndex = materialPreviewPreviousActiveIndex.coerceIn(0, (layers.size - 1).coerceAtLeast(0))
        invalidate()
    }

    /** Adds a full-document raster material as a new undoable artwork layer. */
    fun addMaterialLayer(bitmap: Bitmap, name: String = "Material") {
        require(bitmap.width == documentWidth && bitmap.height == documentHeight) { "Material bitmap must match document dimensions" }
        checkpointFor("Add Material Layer")
        val layer = PaintLayer(name, bitmap)
        layers.add(layer); layerTreeModel?.roots?.add(LayerLeaf(layer))
        activeLayerIndex = layers.lastIndex; invalidate(); publishHistoryState()
    }

    private fun roleLayer(role: String): PaintLayer? = layers.filterIsInstance<PaintLayer>().firstOrNull { it.role == role }

    /** Creates the four dedicated colouring layers used by Auto-Fill from Hints. */
    fun autoLayerSetup(): Boolean {
        val existing = roleLayer(ROLE_LINE_ART)
        if (layers.filterIsInstance<PaintLayer>().any { it.role != null }) {
            existing?.let { selectLayer(layers.indexOf(it)) }
            return false
        }
        val w = (artwork?.width ?: width).coerceAtLeast(1)
        val h = (artwork?.height ?: height).coerceAtLeast(1)
        fun make(label: String, role: String, multiply: Boolean = false, clip: Boolean = false): PaintLayer {
            val layer = PaintLayer(label, Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888), role = role, clipToBase = clip)
            if (multiply) layer.blendMode = LayerBlendMode.MULTIPLY
            return layer
        }
        // Preserve the existing background/artwork and add the workflow stack above it.
        layers.add(make("Base Fill", ROLE_BASE_FILL))
        layers.add(make("Color Hints", ROLE_HINTS))
        layers.add(make("Shading", ROLE_SHADING, multiply = true, clip = true))
        layers.add(make("Line Art", ROLE_LINE_ART))
        activeLayerIndex = layers.lastIndex
        invalidate()
        return true
    }

    enum class AutoFillStatus { OK, NEEDS_SETUP, NO_HINTS, BUSY, CHANGED, FAILED }
    data class AutoFillResult(val status: AutoFillStatus, val filled: Int = 0, val skipped: Int = 0)

    /** Finds hint-colour blobs, flood-fills the enclosed line-art regions on Base Fill, then hides Color Hints. */
    fun autoFillFromHints(onResult: (AutoFillResult) -> Unit) {
        if (autoFillBusy) { onResult(AutoFillResult(AutoFillStatus.BUSY)); return }
        val line = roleLayer(ROLE_LINE_ART); val hints = roleLayer(ROLE_HINTS); val base = roleLayer(ROLE_BASE_FILL)
        if (line == null || hints == null || base == null) { onResult(AutoFillResult(AutoFillStatus.NEEDS_SETUP)); return }
        val w = line.bitmap.width; val h = line.bitmap.height
        if (hints.bitmap.width != w || hints.bitmap.height != h || base.bitmap.width != w || base.bitmap.height != h) {
            onResult(AutoFillResult(AutoFillStatus.NEEDS_SETUP)); return
        }
        val linePx = IntArray(w * h); val hintPx = IntArray(w * h)
        line.bitmap.getPixels(linePx, 0, w, 0, 0, w, h); hints.bitmap.getPixels(hintPx, 0, w, 0, 0, w, h)
        val tolerance = fillTolerancePct.coerceIn(0, 100) * 2
        val grow = fillGrowPx.coerceIn(2, com.memelab.editor.tools.BucketFill.MAX_GROW)
        autoFillBusy = true
        val main = Handler(Looper.getMainLooper())
        Thread {
            var resultBitmap: Bitmap? = null
            try {
                val scan = com.memelab.editor.tools.BucketFill.findHintSeeds(hintPx, linePx, w, h)
                if (scan.seeds.isEmpty()) {
                    main.post { autoFillBusy = false; onResult(AutoFillResult(AutoFillStatus.NO_HINTS, 0, scan.rejected)) }
                    return@Thread
                }
                val output = base.bitmap.copy(Bitmap.Config.ARGB_8888, true); resultBitmap = output
                val painted = ByteArray(w * h); var filled = 0; var skipped = scan.rejected
                for (seed in scan.seeds) {
                    if (painted[seed.y * w + seed.x].toInt() != 0) { skipped++; continue }
                    val region = com.memelab.editor.tools.BucketFill.findRegion(linePx, w, h, seed.x, seed.y, tolerance, grow)
                    if (region == null) { skipped++; continue }
                    com.memelab.editor.tools.BucketFill.paint(output, region, seed.color, 255)
                    for (y in region.top..region.bottom) for (x in region.left..region.right) {
                        val pos = y * w + x
                        if (region.mask[pos].toInt() != 0) painted[pos] = 1
                    }
                    filled++
                }
                main.post {
                    autoFillBusy = false
                    if (!layers.contains(base) || !layers.contains(hints) || !layers.contains(line) || base.bitmap.width != w || base.bitmap.height != h) {
                        output.recycle(); onResult(AutoFillResult(AutoFillStatus.CHANGED)); return@post
                    }
                    // Snapshot the complete document before Auto-Fill, then select the
                    // Base Fill layer for the operation. This keeps Auto-Fill in the same
                    // chronological Undo/Redo stack as strokes and layer operations.
                    checkpointFor("Auto Fill")
                    activeLayerIndex = layers.indexOf(base)
                    val replace = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
                    Canvas(base.bitmap).drawBitmap(output, 0f, 0f, replace); output.recycle()
                    base.visible = true; hints.visible = false
                    invalidate(); onResult(AutoFillResult(AutoFillStatus.OK, filled, skipped))
                }
            } catch (error: Throwable) {
                AvaDiagnostics.record("MemeCanvasView", "Canvas operation failed; using existing fallback", error)
                resultBitmap?.takeUnless { it.isRecycled }?.recycle()
                main.post { autoFillBusy = false; onResult(AutoFillResult(AutoFillStatus.FAILED)) }
            }
        }.start()
    }

    fun addVectorLayer(name: String = "Vector layer"): VectorLayer {
        checkpointFor("Add Vector Layer")
        val layer = vectorDocument.addLayer(name); invalidate(); return layer
    }
    fun addVectorPath(commands: List<VectorCommand>, style: VectorStyle = VectorStyle(), name: String = "Vector path"): VectorObject? {
        checkpointFor("Add Vector Object")
        val result = vectorDocument.addObject(commands, style, name); invalidate(); return result
    }
    fun rasterizeVectorLayer(index: Int = vectorDocument.activeLayerIndex): Boolean {
        val vectorLayer = vectorDocument.layers.getOrNull(index) ?: return false
        val w = artwork?.width ?: return false; val h = artwork?.height ?: return false
        checkpointFor("Rasterize Vector Layer")
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val single = VectorDocument().apply { layers.add(VectorLayer(vectorLayer.name, vectorLayer.visible, vectorLayer.locked, vectorLayer.opacity, vectorLayer.objects.toMutableList())) }
        single.render(Canvas(bitmap)); val raster = PaintLayer(vectorLayer.name, bitmap)
        layers.add(raster); activeLayerIndex = layers.lastIndex; vectorDocument.layers.removeAt(index)
        vectorDocument.activeLayerIndex = vectorDocument.activeLayerIndex.coerceAtMost(vectorDocument.layers.lastIndex)
        invalidate(); return true
    }

    fun addPaintLayer(name: String = "Layer ${layers.size + 1}"): Int {
        checkpointFor("Add Layer")
        val w = (artwork?.width ?: width).coerceAtLeast(1); val h = (artwork?.height ?: height).coerceAtLeast(1)
        val layer = PaintLayer(name, Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888))
        layers.add(layer); layerTreeModel?.roots?.add(LayerLeaf(layer)); activeLayerIndex = layers.lastIndex
        invalidate(); publishHistoryState(); return activeLayerIndex
    }
    /** Creates a blank raster layer immediately above the requested layer. */
    fun addPaintLayerAbove(index: Int): Int {
        checkpointFor("Add Layer")
        val w = (artwork?.width ?: width).coerceAtLeast(1); val h = (artwork?.height ?: height).coerceAtLeast(1)
        val insertAt = (index + 1).coerceIn(0, layers.size)
        val layer = PaintLayer("Layer ${layers.size + 1}", Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888))
        layers.add(insertAt, layer)
        layerTreeModel?.let { tree ->
            val below = layers.getOrNull(insertAt - 1)
            val belowNode = below?.let { findTreeLeaf(tree.roots, it) }
            val parent = belowNode?.let { tree.findParent(it) } ?: tree.roots
            val position = belowNode?.let { parent.indexOf(it) + 1 } ?: parent.size
            parent.add(position.coerceIn(0, parent.size), LayerLeaf(layer))
        }
        activeLayerIndex = insertAt
        invalidate()
        // Structural edits must mark Gallery projects dirty even when no pixel stroke follows.
        publishHistoryState()
        return activeLayerIndex
    }
    fun selectLayer(index: Int) { if (index in layers.indices) { if (selectionLayerActive) setSelectionLayerActive(false); activeLayerIndex = index; if (soloMode) { applySoloVisibility(); refreshSoloCaches() }; invalidate() } }
    fun toggleReferenceLayer(index: Int): Boolean {
        val layer = layers.getOrNull(index) ?: return false
        saveUndo("Reference Layer"); layer.referenceLayer = !layer.referenceLayer; invalidate(); return layer.referenceLayer
    }
    fun toggleFolderReference(folder: LayerFolder): Boolean {
        checkpointFor("Folder Reference")
        folder.referenceLayer = !folder.referenceLayer; invalidate(); return folder.referenceLayer
    }
    fun clearActiveLayer(): Boolean {
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        // Alpha Lock protects the existing coverage; clearing would necessarily destroy it.
        if (layer.locked || layer.alphaLocked) return false
        val bitmap = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }
        saveUndo("Clear Layer"); bitmap.eraseColor(Color.TRANSPARENT); invalidateAllCanvasTiles(); invalidate(); return true
    }
    fun invertActiveLayerColors(): Boolean {
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        if (layer.locked) return false
        val bitmap = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }
        saveUndo("Invert Layer"); val px = IntArray(bitmap.width * bitmap.height); bitmap.getPixels(px, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        for (i in px.indices) { val c = px[i]; px[i] = (c and -0x1000000) or ((255-(c ushr 16 and 255)) shl 16) or ((255-(c ushr 8 and 255)) shl 8) or (255-(c and 255)) }
        bitmap.setPixels(px, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height); invalidateAllCanvasTiles(); invalidate(); return true
    }
    fun flipActiveLayer(horizontal: Boolean): Boolean {
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        if (layer.locked) return false
        val bitmap = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }
        saveUndo("Flip Layer"); val m = Matrix().apply { if (horizontal) setScale(-1f,1f,bitmap.width/2f,bitmap.height/2f) else setScale(1f,-1f,bitmap.width/2f,bitmap.height/2f) }
        val flipped = Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,m,true)
        bitmap.eraseColor(Color.TRANSPARENT); Canvas(bitmap).drawBitmap(flipped,0f,0f,Paint(Paint.FILTER_BITMAP_FLAG)); flipped.recycle(); invalidateAllCanvasTiles(); invalidate(); return true
    }
    fun rasterizeActiveLayer(): Boolean {
        val old = layers.getOrNull(activeLayerIndex) ?: return false
        if (old.locked) return false
        val oldBitmap = when (old) { is PaintLayer -> old.bitmap; is ImageLayer -> old.bitmap }
        val w = artwork?.width ?: return false; val h = artwork?.height ?: return false
        saveUndo("Rasterize Layer"); val rendered = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val opacity=old.opacity; val blend=old.blendMode
        try { old.opacity=1f; old.blendMode=LayerBlendMode.NORMAL; old.draw(Canvas(rendered),Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)) }
        finally { old.opacity=opacity; old.blendMode=blend }
        val replacement = PaintLayer(old.name,rendered,old.visible,old.locked,old.opacity,alphaLocked=old.alphaLocked,referenceLayer=old.referenceLayer)
        replacement.blendMode=old.blendMode; replacement.clipToBelow=old.clipToBelow
        val tree=layerTreeModel
        if(tree!=null){ val leaf=findTreeLeaf(tree.roots,old); val parent=leaf?.let(tree::findParent); val at=parent?.indexOf(leaf) ?: -1; if(at>=0) parent?.set(at, LayerLeaf(replacement)) }
        layers[activeLayerIndex]=replacement
        if (artwork === oldBitmap) artwork = rendered
        invalidate(); return true
    }

    fun setLayerVisibility(index: Int, visible: Boolean) {
        endSoloMode()
        val layer = layers.getOrNull(index) ?: return
        if (layer.visible == visible) return
        checkpointFor("Layer Visibility"); layer.visible = visible; invalidate()
    }
    fun setLayerOpacity(index: Int, opacity: Float) {
        val layer = layers.getOrNull(index) ?: return
        val value = opacity.coerceIn(0f, 1f)
        if (kotlin.math.abs(layer.opacity - value) < 0.0001f) return
        checkpointFor("Layer Opacity")
        layer.opacity = value; invalidate()
    }
    fun setLayerLocked(index: Int, locked: Boolean) {
        val layer = layers.getOrNull(index) ?: return
        if (layer.locked == locked) return
        checkpointFor("Layer Lock"); layer.locked = locked; invalidate()
    }
    fun toggleAlphaLock(index: Int): Boolean {
        val layer = layers.getOrNull(index) ?: return false
        checkpointFor("Alpha Lock")
        layer.alphaLocked = !layer.alphaLocked; invalidate(); return layer.alphaLocked
    }
    fun toggleClipping(index: Int): Boolean {
        val layer = layers.getOrNull(index) ?: return false
        if (index <= 0) return false
        checkpointFor("Layer Clipping")
        layer.clipToBelow = !layer.clipToBelow
        if (layer is PaintLayer) layer.clipToBase = layer.clipToBelow
        invalidate(); return layer.clipToBelow
    }
    /** Returns the tree node associated with a raster/image layer index. */
    private fun layerNodeAt(index: Int): LayerNode? {
        val layer = layers.getOrNull(index) ?: return null
        // Promote the legacy flat stack into the tree model before attaching node-owned masks.
        val tree = layerTreeModel ?: LayerTree.fromFlat(layers).also { layerTreeModel = it }
        return findTreeLeaf(tree.roots, layer)
    }

    /** Creates a non-destructive node mask. White/opaque reveals; transparent hides. */
    fun createLayerMask(index: Int, revealAll: Boolean = true): Boolean {
        val node = layerNodeAt(index) ?: return false
        if (node.maskBitmap?.isRecycled == false) return false
        val width = artwork?.width ?: return false
        val height = artwork?.height ?: return false
        checkpointFor("Add Layer Mask")
        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        mask.eraseColor(if (revealAll) Color.WHITE else Color.TRANSPARENT)
        node.maskBitmap = mask
        node.maskEnabled = true
        invalidate()
        return true
    }

    /** Enables/disables an existing mask without deleting its pixels. */
    fun setLayerMaskEnabled(index: Int, enabled: Boolean): Boolean {
        val node = layerNodeAt(index) ?: return false
        if (node.maskBitmap?.isRecycled != false) return false
        if (node.maskEnabled == enabled) return true
        checkpointFor("Toggle Layer Mask")
        node.maskEnabled = enabled
        invalidate()
        return true
    }

    /** Inverts mask alpha while preserving a white mask color for predictable compositing. */
    fun invertLayerMask(index: Int): Boolean {
        val node = layerNodeAt(index) ?: return false
        val mask = node.maskBitmap?.takeUnless { it.isRecycled } ?: return false
        checkpointFor("Invert Layer Mask")
        val pixels = IntArray(mask.width * mask.height)
        mask.getPixels(pixels, 0, mask.width, 0, 0, mask.width, mask.height)
        for (i in pixels.indices) {
            val alpha = 255 - Color.alpha(pixels[i])
            pixels[i] = Color.argb(alpha, 255, 255, 255)
        }
        mask.setPixels(pixels, 0, mask.width, 0, 0, mask.width, mask.height)
        node.maskEnabled = true
        invalidate()
        return true
    }

    /** Fills an existing mask to reveal all or hide all of its associated node. */
    fun fillLayerMask(index: Int, revealAll: Boolean): Boolean {
        val node = layerNodeAt(index) ?: return false
        val mask = node.maskBitmap?.takeUnless { it.isRecycled } ?: return false
        checkpointFor(if (revealAll) "Reveal All Layer Mask" else "Hide All Layer Mask")
        mask.eraseColor(if (revealAll) Color.WHITE else Color.TRANSPARENT)
        node.maskEnabled = true
        invalidate()
        return true
    }

    fun deleteLayerMask(index: Int): Boolean {
        val node = layerNodeAt(index) ?: return false
        val mask = node.maskBitmap?.takeUnless { it.isRecycled } ?: return false
        checkpointFor("Delete Layer Mask")
        node.maskBitmap = null
        node.maskEnabled = false
        if (!mask.isRecycled) mask.recycle()
        invalidate()
        return true
    }

    /** Folder masks use the same reveal/hide alpha convention as raster-layer masks. */
    fun createFolderMask(folder: LayerFolder, revealAll: Boolean = true): Boolean {
        if (folder.maskBitmap?.isRecycled == false) return false
        val width = artwork?.width ?: return false
        val height = artwork?.height ?: return false
        checkpointFor("Add Folder Mask")
        folder.maskBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(if (revealAll) Color.WHITE else Color.TRANSPARENT)
        }
        folder.maskEnabled = true
        invalidate()
        return true
    }

    fun setFolderMaskEnabled(folder: LayerFolder, enabled: Boolean): Boolean {
        if (folder.maskBitmap?.isRecycled != false) return false
        if (folder.maskEnabled == enabled) return true
        checkpointFor("Toggle Folder Mask")
        folder.maskEnabled = enabled
        invalidate()
        return true
    }

    fun invertFolderMask(folder: LayerFolder): Boolean = editFolderMask(folder, "Invert Folder Mask") { mask ->
        val pixels = IntArray(mask.width * mask.height)
        mask.getPixels(pixels, 0, mask.width, 0, 0, mask.width, mask.height)
        for (i in pixels.indices) pixels[i] = Color.argb(255 - Color.alpha(pixels[i]), 255, 255, 255)
        mask.setPixels(pixels, 0, mask.width, 0, 0, mask.width, mask.height)
    }

    fun fillFolderMask(folder: LayerFolder, revealAll: Boolean): Boolean = editFolderMask(folder, if (revealAll) "Reveal All Folder Mask" else "Hide All Folder Mask") { mask ->
        mask.eraseColor(if (revealAll) Color.WHITE else Color.TRANSPARENT)
    }

    fun deleteFolderMask(folder: LayerFolder): Boolean {
        val mask = folder.maskBitmap?.takeUnless { it.isRecycled } ?: return false
        checkpointFor("Delete Folder Mask")
        folder.maskBitmap = null
        folder.maskEnabled = false
        if (!mask.isRecycled) mask.recycle()
        invalidate()
        return true
    }

    private inline fun editFolderMask(folder: LayerFolder, label: String, edit: (Bitmap) -> Unit): Boolean {
        val mask = folder.maskBitmap?.takeUnless { it.isRecycled } ?: return false
        checkpointFor(label)
        edit(mask)
        folder.maskEnabled = true
        invalidate()
        return true
    }

    fun setLayerBlendMode(index: Int, mode: LayerBlendMode) {
        val layer = layers.getOrNull(index) ?: return
        if (layer.blendMode == mode && layer.screenTone == ScreenTone.NONE) return
        checkpointFor("Layer Blend Mode"); layer.blendMode = mode; layer.screenTone = ScreenTone.NONE; invalidate()
    }
    fun setLayerScreenTone(index: Int, tone: ScreenTone) {
        val layer = layers.getOrNull(index) ?: return
        if (layer.screenTone == tone) return
        checkpointFor("Screen Tone")
        layer.screenTone = tone
        if (tone != ScreenTone.NONE) layer.blendMode = LayerBlendMode.NORMAL // tone and blend mode are exclusive, like ibis
        invalidate()
    }
    fun setLayerFx(index: Int, fx: LayerFx) {
        val layer = layers.getOrNull(index) ?: return
        if (layer.fx == fx) return
        checkpointFor("Layer Effect"); layer.fx = fx; invalidate()
    }
    // Stage 15G: transactional advanced-transform preview for the selected raster/image layer.
    private var advancedTransformOriginal: Matrix? = null
    private var advancedTransformCheckpointed: Boolean = false
    private var rotationControlCheckpointed: Boolean = false
    fun beginAdvancedTransform(): RectF? {
        val layer = layers.getOrNull(activeLayerIndex) ?: return null
        if (layer.locked) return null
        if (advancedTransformOriginal != null) cancelAdvancedTransform()
        advancedTransformCheckpointed = checkpointFor("Advanced Transform")
        advancedTransformOriginal = Matrix(layer.transform)
        val bounds = when (layer) {
            is PaintLayer -> RectF(0f, 0f, layer.bitmap.width.toFloat(), layer.bitmap.height.toFloat())
            is ImageLayer -> RectF(layer.bounds)
        }
        return bounds
    }
    fun previewAdvancedTransform(delta: Matrix) {
        val layer = layers.getOrNull(activeLayerIndex) ?: return
        val original = advancedTransformOriginal ?: return
        layer.transform.set(original)
        layer.transform.postConcat(delta)
        invalidate()
    }
    fun confirmAdvancedTransform(): Boolean {
        if (advancedTransformOriginal == null) return false
        advancedTransformOriginal = null
        advancedTransformCheckpointed = false
        layers.getOrNull(activeLayerIndex)?.let { bakeLayerTransform(it) }
        invalidateAllCanvasTiles(); invalidate(); publishHistoryState()
        return true
    }
    fun cancelAdvancedTransform() {
        val original = advancedTransformOriginal ?: return
        layers.getOrNull(activeLayerIndex)?.transform?.set(original)
        advancedTransformOriginal = null
        if (advancedTransformCheckpointed) layerUndoStack.removeLastOrNull()?.let(::disposeLayerSnapshot)
        advancedTransformCheckpointed = false
        invalidate(); publishHistoryState()
    }

    /** Sets the active raster/image layer's absolute rotation while preserving its current scale and translation. */
    fun setActiveLayerRotationDegrees(degrees: Float) {
        val layer = layers.getOrNull(activeLayerIndex) ?: return
        if (layer.locked) return
        if (!rotationControlCheckpointed) {
            rotationControlCheckpointed = checkpointFor("Rotate Layer")
        }
        val values = FloatArray(9).also { layer.transform.getValues(it) }
        val current = Math.toDegrees(kotlin.math.atan2(values[Matrix.MSKEW_Y].toDouble(), values[Matrix.MSCALE_X].toDouble())).toFloat()
        val bounds = transformLayerBounds(layer)
        val center = floatArrayOf(bounds.centerX(), bounds.centerY()).also { layer.transform.mapPoints(it) }
        layer.transform.postRotate(degrees - current, center[0], center[1])
        invalidate()
    }

    /** One-tap "make it level": sets the active layer's rotation back to 0° around its center. Returns true if anything changed. */
    fun resetActiveLayerRotation(): Boolean {
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        if (layer.locked) return false
        val values = FloatArray(9).also { layer.transform.getValues(it) }
        val current = Math.toDegrees(kotlin.math.atan2(values[Matrix.MSKEW_Y].toDouble(), values[Matrix.MSCALE_X].toDouble())).toFloat()
        if (kotlin.math.abs(current) < 0.01f) return false
        setActiveLayerRotationDegrees(0f)
        finishActiveLayerRotationEdit()
        return true
    }

    fun finishActiveLayerRotationEdit() {
        if (rotationControlCheckpointed) {
            rotationControlCheckpointed = false
            publishHistoryState()
        }
    }

    fun transformActiveLayer(operation: String) {
        val layer = layers.getOrNull(activeLayerIndex) ?: return
        if (layer.locked) return
        checkpointFor("Transform Layer")
        val b = when (layer) { is PaintLayer -> RectF(0f, 0f, layer.bitmap.width.toFloat(), layer.bitmap.height.toFloat()); is ImageLayer -> RectF(layer.bounds) }
        val cx = b.centerX(); val cy = b.centerY()
        when (operation) {
            "left" -> layer.transform.postTranslate(-20f, 0f); "right" -> layer.transform.postTranslate(20f, 0f)
            "up" -> layer.transform.postTranslate(0f, -20f); "down" -> layer.transform.postTranslate(0f, 20f)
            "rotate" -> layer.transform.postRotate(90f, cx, cy)
            "flipH" -> layer.transform.postScale(-1f, 1f, cx, cy)
            "flipV" -> layer.transform.postScale(1f, -1f, cx, cy)
            "scaleUp" -> layer.transform.postScale(1.1f, 1.1f, cx, cy)
            "scaleDown" -> layer.transform.postScale(.9f, .9f, cx, cy)
            "reset" -> layer.transform.reset()
        }
        invalidate()
    }
    private fun findTreeLeaf(nodes: List<LayerNode>, layer: CanvasElement): LayerLeaf? {
        nodes.forEach { node -> when (node) {
            is LayerLeaf -> if (node.layer === layer) return node
            is LayerFolder -> findTreeLeaf(node.children, layer)?.let { return it }
            is AdjustmentLayerNode -> Unit
        } }
        return null
    }

    /** Merge the active layer into the one beneath it, baking top opacity/blend and clipping. */
    /** Human-readable reason the last Merge Down did not happen (empty after a success). */
    var lastLayerOperationError: String = ""

    fun mergeActiveLayerDown(): Boolean {
        lastLayerOperationError = ""
        val i = activeLayerIndex
        if (i !in layers.indices) { lastLayerOperationError = "Select a layer to merge."; return false }
        val upper = layers[i]
        // The layer to merge into is the tree sibling directly beneath the active layer (same folder),
        // not simply the previous entry of the flat layer list; the two orders can differ with folders.
        var lowerIndex = i - 1
        layerTreeModel?.let { tree ->
            val upperNode = findTreeLeaf(tree.roots, upper)
            val parent = upperNode?.let { tree.findParent(it) }
            if (upperNode == null || parent == null) { lastLayerOperationError = "The selected layer is not in the layer tree."; return false }
            val pos = parent.indexOf(upperNode)
            if (pos <= 0) { lastLayerOperationError = "There is no layer beneath this one in its folder."; return false }
            val below = parent[pos - 1] as? LayerLeaf
            if (below == null) { lastLayerOperationError = "The item beneath is a folder or adjustment layer. Merge Down needs a normal layer directly below."; return false }
            lowerIndex = layers.indexOf(below.layer)
        }
        if (lowerIndex < 0 || lowerIndex >= layers.size || lowerIndex == i) { lastLayerOperationError = "There is no layer beneath the selected layer."; return false }
        val lower = layers[lowerIndex]
        val lowerBitmap = when (lower) { is PaintLayer -> lower.bitmap; is ImageLayer -> lower.bitmap }
        val upperBitmap = when (upper) { is PaintLayer -> upper.bitmap; is ImageLayer -> upper.bitmap }
        if (lowerBitmap.isRecycled || upperBitmap.isRecycled) { lastLayerOperationError = "A layer's image data is unavailable."; return false }
        // Layers of different sizes (imported photos, text, extracted line art) are baked into a document-sized
        // bitmap; layer.draw() already applies each layer's own bounds and transform.
        val sameSize = upperBitmap.width == lowerBitmap.width && upperBitmap.height == lowerBitmap.height
        val w = if (sameSize) lowerBitmap.width else documentWidth.coerceAtLeast(1)
        val h = if (sameSize) lowerBitmap.height else documentHeight.coerceAtLeast(1)

        // Save the complete stack before changing its structure so Undo can restore both layers.
        checkpointFor("Merge Down")

        val merged = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val lowerRendered = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val lowerPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val savedLowerBlend = lower.blendMode
        try {
            // Bake the lower layer's pixel appearance, opacity, effects and transform. Its blend
            // mode is retained on the resulting layer so it still blends with layers below it.
            lower.blendMode = LayerBlendMode.NORMAL
            lower.draw(Canvas(lowerRendered), lowerPaint)
            Canvas(merged).drawBitmap(lowerRendered, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

            val topRendered = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val savedUpperBlend = upper.blendMode
            upper.blendMode = LayerBlendMode.NORMAL
            try { upper.draw(Canvas(topRendered), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)) }
            finally { upper.blendMode = savedUpperBlend }
            val isClipped = upper.clipToBelow || ((upper as? PaintLayer)?.clipToBase == true)
            if (isClipped) {
                val mask = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
                Canvas(topRendered).drawBitmap(lowerRendered, 0f, 0f, mask)
                mask.xfermode = null
            }
            val composite = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                upper.blendMode.applyTo(this)
            }
            Canvas(merged).drawBitmap(topRendered, 0f, 0f, composite)
            composite.xfermode = null
            topRendered.recycle()
        } catch (t: Throwable) {
            lastLayerOperationError = "Merge Down failed: ${t.message ?: "not enough memory to combine these layers"}"
            if (!merged.isRecycled) merged.recycle()
            return false
        } finally {
            lower.blendMode = savedLowerBlend
            if (!lowerRendered.isRecycled) lowerRendered.recycle()
        }

        val replacement = PaintLayer(
            name = lower.name,
            bitmap = merged,
            visible = lower.visible || upper.visible,
            locked = lower.locked && upper.locked,
            opacity = 1f,
            role = (lower as? PaintLayer)?.role,
            clipToBase = (lower as? PaintLayer)?.clipToBase ?: false,
            alphaLocked = lower.alphaLocked
        ).also {
            it.blendMode = savedLowerBlend
            it.fx = LayerFx.NONE // effects are baked into the merged pixels
            it.screenTone = ScreenTone.NONE
            it.transform.reset() // transforms are baked into the merged pixels
            it.clipToBelow = lower.clipToBelow // retain clipping of the lower layer to its own base
        }

        val priorLower = lower
        layers[lowerIndex] = replacement
        layers.removeAt(i)
        layerTreeModel?.let { tree ->
            fun replace(nodes: MutableList<LayerNode>) {
                for (n in nodes.indices) when (val node = nodes[n]) {
                    is LayerLeaf -> if (node.layer === priorLower) nodes[n] = LayerLeaf(replacement)
                    is LayerFolder -> replace(node.children)
                    is AdjustmentLayerNode -> Unit
                }
                nodes.removeAll { it is LayerLeaf && it.layer === upper }
            }
            replace(tree.roots)
        }
        if (lowerBitmap !== merged && !lowerBitmap.isRecycled) lowerBitmap.recycle()
        if (upperBitmap !== lowerBitmap && !upperBitmap.isRecycled) upperBitmap.recycle()
        activeLayerIndex = if (lowerIndex > i) lowerIndex - 1 else lowerIndex
        if (activeLayerIndex == 0) artwork = merged
        invalidate()
        return true
    }
    private fun softenProjectSettings(): org.json.JSONObject = org.json.JSONObject()
        .put("brushColor", brushColor).put("brushSize", brushSize).put("eraserSize", eraserSize)
        .put("editorBrushOpacity", brushOpacity).put("brushHardness", brushHardness)
        .put("brushBlurShape", brushBlurShape).put("brushBlurDegree", brushBlurDegree)
        .put("brushBlurStart", brushBlurStart).put("brushBlurMiddle", brushBlurMiddle)
        .put("brushBlurEnd", brushBlurEnd).put("brushBlurJitter", brushBlurJitter)
        .put("brushStyle", brushStyle.name).put("activeTool", activeTool.name).put("eraserEnabled", eraserEnabled)
        .put("stabilizer", stabilizer).put("stabilizerMethod", stabilizerMethod).put("brushPrediction", brushPrediction)
        .put("brushStampShape", brushStampShape).put("brushStampSpacingPct", brushStampSpacingPct)
        .put("brushStampAspectPct", brushStampAspectPct).put("brushStampAngleDeg", brushStampAngleDeg)
        .put("naturalMediaMode", naturalMediaMode).put("naturalMediaWetness", naturalMediaWetnessPct)
        .put("naturalMediaPigment", naturalMediaPigmentPct).put("naturalMediaGrain", naturalMediaPaperGrainPct)
        .put("naturalMediaPickup", naturalMediaColorPickupPct)
        .put("size", softenSize).put("strength", softenStrength).put("hardness", softenHardness)
        .put("softenBrushOpacity", softenBrushOpacity).put("shape", softenShape.name)
        .put("blurDegree", softenBlurDegree).put("startBlur", softenStartBlur)
        .put("middleBlur", softenMiddleBlur).put("endBlur", softenEndBlur).put("jitter", softenJitter)
        .put("texture", softenTexture.name).put("textureOpacity", softenTextureOpacity)
        .put("textureScale", softenTextureScale).put("textureAngle", softenTextureAngle)
        .put("textureMovement", softenTextureMovement).put("textureAntialias", softenTextureAntialias)
        .put("textureInverted", softenTextureInverted)
        .put("pressureSensitivity", softenPressureSensitivity).put("speedSensitivity", softenSpeedSensitivity)
        .put("projectColorLibrary", projectColorLibraryJson)
        .put("gradientLayerDocuments", gradientLayerDocumentsJson)
        .put("fillNonContiguous", fillNonContiguous)
        .put("paperMode", paperMode)
        .put("paperColor", canvasPaperPreviewColor ?: 0)
        .put("hasPaperColor", canvasPaperPreviewColor != null)

    /** Wait until queued brush work has finished before a project or recovery snapshot reads layer pixels. */
    fun prepareForProjectSave() { drainStrokeWorker() }

    fun saveEditableProject(file: File): Boolean {
        drainStrokeWorker()
        return soloSuspended { AvaProjectIO.save(file, layers, activeLayerIndex, layerTreeModel, softenProjectSettings(), vectorDocument) }
    }
    fun loadEditableProject(file: File): Boolean {
        val loaded = AvaProjectIO.load(file) ?: return false
        // The decoded project is independent; now finish any writes to the old document
        // before its bitmaps are recycled and replaced.
        drainStrokeWorker()
        // Same reset createNewCanvas does: stale stroke caches / viewport made reopened projects look blank and crash on first touch.
        releaseStrokeBackup(); releaseStrokeStackCache()
        // Drop anything left from an interrupted gesture / previous document before swapping bitmaps.
        eyedropperHandler.removeCallbacks(eyedropperLongPress)
        brushStrokeInProgress = false
        strokeBitmap?.takeUnless { it.isRecycled }?.recycle(); strokeBitmap = null
        alphaLockMask?.takeUnless { it.isRecycled }?.recycle(); alphaLockMask = null
        stroker?.dispose(); stroker = null; path = null
        gradientLayerRenderSignatures.clear()
        viewZoom = 1f; viewPanX = 0f; viewPanY = 0f; viewRotationDegrees = 0f
        historyTransactionOpen = false
        historyTransactionCheckpointAttempted = false
        clearLayerSnapshots(layerUndoStack); clearLayerSnapshots(layerRedoStack)
        layers.forEach { val b = when (it) { is PaintLayer -> it.bitmap; is ImageLayer -> it.bitmap }; if (!b.isRecycled) b.recycle() }
        disposeTreeMasks(layerTreeModel)
        // The loaded layers are always mutable ARGB_8888 (see AvaProjectIO.decodeMutableBitmap); keep the
        // old document's pooled compositor buffers from lingering at a different size.
        LayerTreeRenderer.clearCache()
        hardwareFrameBuffers.fill(null)
        layers.clear(); layers.addAll(loaded.layers); layerTreeModel = loaded.tree; activeLayerIndex = loaded.activeIndex
        loaded.vectorDocument?.let { vectorDocument.layers.clear(); vectorDocument.layers.addAll(it.layers); vectorDocument.activeLayerIndex = it.activeLayerIndex }
        publishHistoryState()
        loaded.toolSettings?.let { settings ->
            brushColor = settings.optInt("brushColor", brushColor)
            projectColorLibraryJson = settings.optString("projectColorLibrary", projectColorLibraryJson)
            gradientLayerDocumentsJson = settings.optString("gradientLayerDocuments", "[]")
            fillNonContiguous = settings.optBoolean("fillNonContiguous", false)
            brushSize = settings.optDouble("brushSize", brushSize.toDouble()).toFloat()
            eraserSize = settings.optDouble("eraserSize", eraserSize.toDouble()).toFloat()
            brushOpacity = settings.optInt("editorBrushOpacity", brushOpacity).coerceIn(1, 100)
            brushHardness = settings.optInt("brushHardness", brushHardness).coerceIn(0, 100)
            brushBlurShape = settings.optString("brushBlurShape", brushBlurShape).takeIf { it in setOf("Off", "Normal", "Solid", "Outer", "Inner") } ?: "Normal"
            brushBlurDegree = settings.optInt("brushBlurDegree", brushBlurDegree).coerceIn(0, 100)
            brushBlurStart = settings.optInt("brushBlurStart", brushBlurStart).coerceIn(0, 100)
            brushBlurMiddle = settings.optInt("brushBlurMiddle", brushBlurMiddle).coerceIn(0, 100)
            brushBlurEnd = settings.optInt("brushBlurEnd", brushBlurEnd).coerceIn(0, 100)
            brushBlurJitter = settings.optInt("brushBlurJitter", brushBlurJitter).coerceIn(0, 100)
            brushStyle = runCatching { BrushStyle.valueOf(settings.optString("brushStyle", brushStyle.name)) }.getOrDefault(brushStyle)
            activeTool = runCatching { CanvasTool.valueOf(settings.optString("activeTool", activeTool.name)) }.getOrDefault(activeTool)
            eraserEnabled = settings.optBoolean("eraserEnabled", eraserEnabled)
            stabilizer = settings.optInt("stabilizer", stabilizer)
            stabilizerMethod = settings.optString("stabilizerMethod", stabilizerMethod)
            brushPrediction = settings.optInt("brushPrediction", brushPrediction)
            brushStampShape = settings.optString("brushStampShape", brushStampShape)
            brushStampSpacingPct = settings.optInt("brushStampSpacingPct", brushStampSpacingPct)
            brushStampAspectPct = settings.optInt("brushStampAspectPct", brushStampAspectPct)
            brushStampAngleDeg = settings.optInt("brushStampAngleDeg", brushStampAngleDeg)
            naturalMediaMode = settings.optString("naturalMediaMode", naturalMediaMode)
            naturalMediaWetnessPct = settings.optInt("naturalMediaWetness", naturalMediaWetnessPct)
            naturalMediaPigmentPct = settings.optInt("naturalMediaPigment", naturalMediaPigmentPct)
            naturalMediaPaperGrainPct = settings.optInt("naturalMediaGrain", naturalMediaPaperGrainPct)
            naturalMediaColorPickupPct = settings.optInt("naturalMediaPickup", naturalMediaColorPickupPct)
            softenSize = settings.optDouble("size", softenSize.toDouble()).toFloat()
            softenStrength = settings.optInt("strength", softenStrength)
            softenHardness = settings.optInt("hardness", softenHardness)
            softenBrushOpacity = settings.optInt("softenBrushOpacity", settings.optInt("brushOpacity", softenBrushOpacity))
            softenShape = runCatching { SoftenBrushShape.valueOf(settings.optString("shape", softenShape.name)) }.getOrDefault(softenShape)
            softenBlurDegree = settings.optInt("blurDegree", softenBlurDegree)
            softenStartBlur = settings.optInt("startBlur", softenStartBlur)
            softenMiddleBlur = settings.optInt("middleBlur", softenMiddleBlur)
            softenEndBlur = settings.optInt("endBlur", softenEndBlur)
            softenJitter = settings.optInt("jitter", softenJitter)
            softenTexture = runCatching { SmudgeTexture.valueOf(settings.optString("texture", softenTexture.name)) }.getOrDefault(softenTexture)
            softenTextureOpacity = settings.optInt("textureOpacity", softenTextureOpacity)
            softenTextureScale = settings.optInt("textureScale", softenTextureScale)
            softenTextureAngle = settings.optInt("textureAngle", softenTextureAngle)
            softenTextureMovement = settings.optBoolean("textureMovement", softenTextureMovement)
            softenTextureAntialias = settings.optBoolean("textureAntialias", softenTextureAntialias)
            softenTextureInverted = settings.optBoolean("textureInverted", softenTextureInverted)
            softenPressureSensitivity = settings.optInt("pressureSensitivity", 0)
            softenSpeedSensitivity = settings.optInt("speedSensitivity", 0)
            // Paper (white / transparent / texture) is part of the document, so gallery projects reopen as they were.
            if (settings.has("paperMode")) {
                paperMode = settings.optInt("paperMode", paperMode)
                canvasPaperPreviewColor = if (settings.optBoolean("hasPaperColor", false)) settings.optInt("paperColor", Color.WHITE) else null
            }
        }
        // A document's first raster layer is not necessarily a PaintLayer. Imported artwork
        // commonly starts with an ImageLayer; using a PaintLayer-only cast leaves `artwork`
        // null, which makes onDraw(), viewport mapping and touch handling behave as if the
        // document were empty even though the layer stack was restored successfully.
        activeLayerIndex = activeLayerIndex.coerceIn(0, (layers.size - 1).coerceAtLeast(0))
        artwork = layers.firstNotNullOfOrNull { layer ->
            val bitmap = when (layer) {
                is PaintLayer -> layer.bitmap
                is ImageLayer -> layer.bitmap
            }
            bitmap.takeUnless { it.isRecycled }
        }
        // Reopened documents must never inherit a stroke cache or gesture state from the
        // previous canvas. These are transient and are not part of the .ava file.
        releaseStrokeBackup(); releaseStrokeStackCache()
        strokeSplitIndex = -1
        selectionMask?.takeUnless { it.isRecycled }?.recycle(); selectionMask = null
        selectionCanvas = null; hasSelection = false
        ensureSelectionMask()
        resetViewport()
        invalidate(); post { invalidate() }; return artwork != null
    }
    fun renameLayer(index: Int, name: String) {
        val layer = layers.getOrNull(index) ?: return
        if (layer.name == name) return
        checkpointFor("Rename Layer"); layer.name = name; invalidate()
    }
    fun moveLayer(index: Int, direction: Int) {
        val target = index + direction
        if (index !in layers.indices || target !in layers.indices) return
        layerTreeModel?.let { tree ->
            val node = findTreeLeaf(tree.roots, layers[index]) ?: return
            val parent = tree.findParent(node) ?: return
            val siblingTarget = parent.indexOf(node) + direction
            if (siblingTarget !in parent.indices) return
            checkpointFor("Move Layer")
            parent.removeAt(parent.indexOf(node)); parent.add(siblingTarget, node)
            installLayerTree(tree); activeLayerIndex = layers.indexOf(node.layer); invalidate(); return
        }
        checkpointFor("Reorder Layers")
        val item = layers.removeAt(index); layers.add(target, item)
        activeLayerIndex = target; invalidate()
    }
    fun duplicateLayer(index: Int): Int? {
        val source = layers.getOrNull(index) ?: return null
        checkpointFor("Duplicate Layer")
        val copy = when (source) {
            is PaintLayer -> PaintLayer("${source.name} copy", source.bitmap.copy(Bitmap.Config.ARGB_8888, true), source.visible, source.locked, source.opacity, source.role, source.clipToBase, source.alphaLocked)
            is ImageLayer -> ImageLayer("${source.name} copy", source.bitmap.copy(Bitmap.Config.ARGB_8888, true), RectF(source.bounds), source.visible, source.locked, source.opacity, source.alphaLocked, textData = source.textData)
        }.also { it.blendMode = source.blendMode; it.fx = source.fx; it.screenTone = source.screenTone; it.transform.set(source.transform); it.clipToBelow = source.clipToBelow }
        layers.add(index + 1, copy)
        layerTreeModel?.let { tree ->
            val sourceNode = findTreeLeaf(tree.roots, source)
            val parent = sourceNode?.let { tree.findParent(it) }
            if (sourceNode != null && parent != null) {
                val copiedNode = LayerLeaf(copy)
                copiedNode.maskEnabled = sourceNode.maskEnabled
                copiedNode.maskBitmap = sourceNode.maskBitmap?.takeUnless { it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true)
                parent.add(parent.indexOf(sourceNode) + 1, copiedNode)
            }
        }
        activeLayerIndex = index + 1; invalidate(); return activeLayerIndex
    }
    fun deleteLayer(index: Int): Boolean {
        if (index !in layers.indices || layers.size <= 1) return false
        checkpointFor("Delete Layer")
        val removed = layers.removeAt(index)
        layerTreeModel?.let { tree -> findTreeLeaf(tree.roots, removed)?.let { node -> tree.remove(node); disposeNodeMasks(node) } }
        val b = when (removed) { is PaintLayer -> removed.bitmap; is ImageLayer -> removed.bitmap }
        if (!b.isRecycled) b.recycle()
        activeLayerIndex = (index - 1).coerceAtLeast(0)
        if (index == 0) artwork = layers.firstOrNull()?.let { layer ->
            when (layer) {
                is PaintLayer -> layer.bitmap
                is ImageLayer -> layer.bitmap
            }
        }?.takeUnless { it.isRecycled }
        invalidate(); return true
    }
    /** Renders a fresh thumbnail for a tree node. Folder previews include their complete
     * visible subtree, masks, clipping, opacity and blend mode; returned bitmaps are caller-owned. */
    fun layerNodeThumbnail(node: LayerNode, size: Int = 96): Bitmap? {
        if (size <= 0) return null
        if (node is LayerLeaf) {
            val index = layers.indexOf(node.layer)
            return if (index >= 0) layerThumbnail(index, size) else null
        }
        val folder = node as? LayerFolder ?: return null
        val doc = artwork
        val width = doc?.width ?: layers.firstOrNull()?.let { layer ->
            when (layer) { is PaintLayer -> layer.bitmap.width; is ImageLayer -> layer.bitmap.width }
        } ?: return null
        val height = doc?.height ?: layers.firstOrNull()?.let { layer ->
            when (layer) { is PaintLayer -> layer.bitmap.height; is ImageLayer -> layer.bitmap.height }
        } ?: return null
        if (width <= 0 || height <= 0) return null
        return try {
            val rendered = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            LayerTreeRenderer.renderNodes(listOf(folder), Canvas(rendered), width, height)
            val thumb = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(thumb)
            // Keep transparent pixels transparent; the UI draws a checkerboard beneath the thumbnail.
            val scale = minOf(size.toFloat() / width, size.toFloat() / height)
            val w = width * scale; val h = height * scale
            c.drawBitmap(rendered, null, RectF((size-w)/2f, (size-h)/2f, (size+w)/2f, (size+h)/2f), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            rendered.recycle()
            thumb
        } catch (error: Throwable) { AvaDiagnostics.record("MemeCanvasView", "Canvas snapshot operation failed", error); null }
    }

    fun layerThumbnail(index: Int, size: Int = 96): Bitmap? {
        val element = layers.getOrNull(index) ?: return null
        val source = when (element) { is PaintLayer -> element.bitmap; is ImageLayer -> element.bitmap }
        if (source.isRecycled) return null
        val dw = documentWidth.coerceAtLeast(1).toFloat(); val dh = documentHeight.coerceAtLeast(1).toFloat()
        val thumb = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        // Transparent pixels stay transparent; the layer UI supplies a checkerboard backdrop.
        val c = Canvas(thumb)
        val s = minOf(size / dw, size / dh)
        c.translate((size - dw * s) / 2f, (size - dh * s) / 2f); c.scale(s, s)
        c.clipRect(0f, 0f, dw, dh)
        // Draw through the layer itself so the thumbnail shows what the canvas shows (position, scale, rotation,
        // opacity, effects) instead of the raw un-transformed bitmap. A hidden layer still gets a real preview.
        val wasVisible = element.visible
        element.visible = true
        try { element.draw(c, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)) } finally { element.visible = wasVisible }
        return thumb
    }
    /**
     * ibis Paint "White to Transparent". White becomes transparent and the remaining pixels keep their ink.
     * [keepColor] = false: result is black ink whose opacity follows darkness (Grayscale).
     * [keepColor] = true: the colour is recovered by "removing" a white backing, so coloured line art stays coloured.
     * One Undo step. Returns false when nothing changes or the layer is locked / alpha-locked.
     */
    fun whiteToTransparent(keepColor: Boolean): Boolean {
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        if (layer.locked || layer.alphaLocked) return false
        val source = when (layer) { is PaintLayer -> layer.bitmap; is ImageLayer -> layer.bitmap }
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return false
        return try {
            val target = if (source.isMutable && source.config == Bitmap.Config.ARGB_8888) source
                else source.copy(Bitmap.Config.ARGB_8888, true) ?: return false
            val w = target.width; val h = target.height
            val pixels = IntArray(w * h)
            target.getPixels(pixels, 0, w, 0, 0, w, h)
            var changed = false
            for (i in pixels.indices) {
                val c = pixels[i]
                val a0 = Color.alpha(c)
                if (a0 == 0) continue
                val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                val out: Int
                if (keepColor) {
                    val minC = minOf(r, minOf(g, b))
                    val k = (255 - minC) / 255f // coverage of the non-white part
                    if (k <= 0f) {
                        out = 0
                    } else {
                        val nr = ((r - 255 * (1f - k)) / k).toInt().coerceIn(0, 255)
                        val ng = ((g - 255 * (1f - k)) / k).toInt().coerceIn(0, 255)
                        val nb = ((b - 255 * (1f - k)) / k).toInt().coerceIn(0, 255)
                        out = Color.argb((a0 * k).toInt().coerceIn(0, 255), nr, ng, nb)
                    }
                } else {
                    val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
                    out = Color.argb((a0 * (1f - lum)).toInt().coerceIn(0, 255), 0, 0, 0)
                }
                if (out != c) { pixels[i] = out; changed = true }
            }
            if (!changed) {
                if (target !== source && !target.isRecycled) target.recycle()
                return false
            }
            checkpointFor(if (keepColor) "White to Transparent (Color)" else "White to Transparent (Grayscale)")
            target.setPixels(pixels, 0, w, 0, 0, w, h)
            if (target !== source) {
                when (layer) { is PaintLayer -> layer.bitmap = target; is ImageLayer -> layer.bitmap = target }
                if (!source.isRecycled) source.recycle()
            }
            invalidateAllCanvasTiles()
            invalidate()
            true
        } catch (error: Throwable) { AvaDiagnostics.record("MemeCanvasView", "Canvas operation could not complete", error); false }
    }

    /** True when "Rasterize" has something to do: photo/text/transformed layers, not a plain paint layer. */
    fun canRasterizeActiveLayer(): Boolean {
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        if (layer.locked) return false
        return layer is ImageLayer || !layer.transform.isIdentity
    }

    /** Active layer alone, full canvas size, transparent background, opacity/blend ignored. For "Save Layer as Transparent PNG". */
    fun renderActiveLayerTransparent(): Bitmap? {
        val layer = layers.getOrNull(activeLayerIndex) ?: return null
        val w = artwork?.width ?: return null; val h = artwork?.height ?: return null
        if (w <= 0 || h <= 0) return null
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val wasVisible = layer.visible; val opacity = layer.opacity; val blend = layer.blendMode
        layer.visible = true; layer.opacity = 1f; layer.blendMode = LayerBlendMode.NORMAL
        try { layer.draw(Canvas(out), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)) }
        finally { layer.visible = wasVisible; layer.opacity = opacity; layer.blendMode = blend }
        return out
    }

    // ---- Solo mode (ibis "Start Solo Mode"): show only the active layer. ----
    // Implemented by temporarily hiding the other layers. Undo history, project saves, autosave and
    // exports all run through soloSuspended(), so hidden layers never leak into saved data.
    var soloMode: Boolean = false
        private set
    private val soloSavedVisibility = java.util.IdentityHashMap<Any, Boolean>()
    private var soloSuspendDepth = 0

    private fun collectSoloFolders(nodes: List<LayerNode>, out: MutableList<LayerFolder>) {
        for (n in nodes) if (n is LayerFolder) { out.add(n); collectSoloFolders(n.children, out) }
    }
    private fun soloAncestors(nodes: List<LayerNode>, target: CanvasElement, trail: ArrayList<LayerFolder>): List<LayerFolder>? {
        for (n in nodes) {
            if (n is LayerLeaf) { if (n.layer === target) return trail.toList() }
            else if (n is LayerFolder) {
                trail.add(n)
                soloAncestors(n.children, target, trail)?.let { return it }
                trail.removeAt(trail.lastIndex)
            }
        }
        return null
    }
    private fun applySoloVisibility() {
        val active = layers.getOrNull(activeLayerIndex) ?: return
        layers.forEach { l -> if (!soloSavedVisibility.containsKey(l)) soloSavedVisibility[l] = l.visible; l.visible = (l === active) }
        layerTreeModel?.let { tree ->
            val folders = ArrayList<LayerFolder>(); collectSoloFolders(tree.roots, folders)
            folders.forEach { f -> if (!soloSavedVisibility.containsKey(f)) soloSavedVisibility[f] = f.visible }
            soloAncestors(tree.roots, active, ArrayList())?.forEach { it.visible = true }
        }
    }
    private fun restoreSoloVisibility() {
        layers.forEach { l -> soloSavedVisibility[l]?.let { l.visible = it } }
        layerTreeModel?.let { tree ->
            val folders = ArrayList<LayerFolder>(); collectSoloFolders(tree.roots, folders)
            folders.forEach { f -> soloSavedVisibility[f]?.let { f.visible = it } }
        }
    }
    private fun refreshSoloCaches() { invalidateAllCanvasTiles(); invalidate() }
    private inline fun <T> soloSuspended(block: () -> T): T {
        if (!soloMode || soloSuspendDepth > 0) return block()
        soloSuspendDepth++
        restoreSoloVisibility()
        try { return block() } finally { applySoloVisibility(); soloSuspendDepth-- }
    }
    fun startSoloMode(): Boolean {
        if (soloMode) return true
        if (layers.getOrNull(activeLayerIndex) == null) return false
        soloSavedVisibility.clear()
        soloMode = true
        applySoloVisibility(); refreshSoloCaches()
        return true
    }
    /** Re-applies solo after layers were added/removed/merged so the active layer is always the visible one. */
    fun resyncSolo() { if (soloMode) { applySoloVisibility(); refreshSoloCaches() } }
    fun endSoloMode() {
        if (!soloMode) return
        restoreSoloVisibility()
        soloMode = false; soloSavedVisibility.clear()
        refreshSoloCaches()
    }

    /** Removes white paper from the active raster layer while preserving anti-aliased ink edges. */
    fun extractLineartRemoveWhite(): Boolean {
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        if (layer.locked || layer.alphaLocked) return false
        val source = when (layer) {
            is PaintLayer -> layer.bitmap
            is ImageLayer -> layer.bitmap
        }
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return false
        return try {
            val target = if (source.isMutable && source.config == Bitmap.Config.ARGB_8888) source
                else source.copy(Bitmap.Config.ARGB_8888, true) ?: return false
            val width = target.width
            val height = target.height
            val pixels = IntArray(width * height)
            target.getPixels(pixels, 0, width, 0, 0, width, height)
            var changed = false
            for (i in pixels.indices) {
                val color = pixels[i]
                val originalAlpha = Color.alpha(color)
                if (originalAlpha == 0) continue
                // Rec. 709 luminance; use a smooth transition to avoid hard halos on antialiased strokes.
                val luminance = (0.2126f * Color.red(color) + 0.7152f * Color.green(color) + 0.0722f * Color.blue(color)) / 255f
                val t = ((luminance - 0.72f) / (0.97f - 0.72f)).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                val newAlpha = (originalAlpha * (1f - smooth)).toInt().coerceIn(0, 255)
                if (newAlpha != originalAlpha) {
                    pixels[i] = Color.argb(newAlpha, Color.red(color), Color.green(color), Color.blue(color))
                    changed = true
                }
            }
            if (!changed) {
                if (target !== source && !target.isRecycled) target.recycle()
                return false
            }
            // Snapshot the complete document before the first pixel is changed, making this one Undo step.
            checkpointFor("Extract Lineart (Remove White)")
            target.setPixels(pixels, 0, width, 0, 0, width, height)
            if (target !== source) {
                when (layer) {
                    is PaintLayer -> layer.bitmap = target
                    is ImageLayer -> layer.bitmap = target
                }
                if (!source.isRecycled) source.recycle()
            }
            invalidate()
            true
        } catch (error: Throwable) {
                AvaDiagnostics.record("MemeCanvasView", "Canvas operation failed; using existing fallback", error)
            false
        }
    }

    /** Applies a completed raster filter to the active unlocked paint/image layer. */
    fun applyRasterFilter(filtered: Bitmap): Boolean {
        val target = activeBitmap ?: return false
        val layer = layers.getOrNull(activeLayerIndex) ?: return false
        if (layer.locked || filtered.width != target.width || filtered.height != target.height) return false
        saveUndo("Apply Filter")
        val pixels = IntArray(filtered.width * filtered.height)
        filtered.getPixels(pixels, 0, filtered.width, 0, 0, filtered.width, filtered.height)
        target.setPixels(pixels, 0, target.width, 0, 0, target.width, target.height)
        invalidateAllCanvasTiles()
        invalidate()
        return true
    }

    /** Live filter preview: snapshot of the active layer's pixels so the preview can be undone without history entries. */
    fun filterPreviewSnapshot(): IntArray? {
        val b = activeBitmap ?: return null
        return IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    }
    /** Writes [pixels] (same size as the layer) into the active layer WITHOUT touching undo history. */
    fun setFilterPreviewPixels(pixels: IntArray): Boolean {
        val b = activeBitmap ?: return false
        if (pixels.size != b.width * b.height) return false
        b.setPixels(pixels, 0, b.width, 0, 0, b.width, b.height)
        invalidateAllCanvasTiles(); invalidate()
        return true
    }
    fun activeLayerFilterSource(): Bitmap? = activeBitmap?.copy(Bitmap.Config.ARGB_8888, false)
    fun canFilterActiveLayer(): Boolean = activeBitmap != null && layers.getOrNull(activeLayerIndex)?.locked == false

    /** [includePaper] = false leaves the canvas background transparent (stickers / "Transparent PNG"). */
    fun renderComposite(includePaper: Boolean = true): Bitmap? {
        val w = artwork?.width ?: width; val h = artwork?.height ?: height
        if (w <= 0 || h <= 0 || artwork == null) return null
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { out ->
            val target = Canvas(out)
            if (includePaper) when (val paper = canvasPaperPreviewColor) {
                null -> if (paperMode == 0) target.drawColor(Color.WHITE)
                else -> target.drawColor(paper)
            }
            soloSuspended { drawLayerStack(target, w, h) }
            vectorDocument.render(target)
        }
    }
    fun clearCanvas() { val b = artwork ?: return; saveUndo("Clear Canvas"); b.eraseColor(Color.TRANSPARENT); invalidateAllCanvasTiles(); invalidate() }
    override fun performClick(): Boolean { super.performClick(); return true }
}
