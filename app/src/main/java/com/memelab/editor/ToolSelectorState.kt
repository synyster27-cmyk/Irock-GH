package com.memelab.editor

/** UI state for the bottom Tool Selector; the canvas remains the source of truth for drawing modes. */
class ToolSelectorState {
    var activeTool: CanvasTool = CanvasTool.BRUSH
        private set
    var selectedToolId: String = "brush"
        private set
    var isToolDrawerOpen: Boolean = false
    private var lastCanvasTool: CanvasTool? = null
    private var lastEraserEnabled: Boolean? = null

    fun select(id: String, tool: CanvasTool? = null) {
        selectedToolId = id
        if (tool != null) activeTool = tool
    }

    /** Synchronize drawing tools without losing one-shot menu choices such as Text or Settings. */
    fun syncFromCanvas(canvas: MemeCanvasView) {
        activeTool = canvas.activeTool
        // Only replace a one-shot selection (Filter/Text/Canvas/Settings) when the actual
        // drawing tool changes. This prevents a passive UI refresh from snapping back to Brush.
        val changed = lastCanvasTool != canvas.activeTool || lastEraserEnabled != canvas.eraserEnabled
        lastCanvasTool = canvas.activeTool
        lastEraserEnabled = canvas.eraserEnabled
        if (!changed) return
        val id = when (canvas.activeTool) {
            CanvasTool.BRUSH -> if (canvas.eraserEnabled) "eraser" else "brush"
            CanvasTool.MAGIC_WAND -> "magic_wand"
            CanvasTool.LASSO -> "lasso"
            CanvasTool.SMUDGE -> "smudge"
            CanvasTool.SOFTEN -> "blur"
            CanvasTool.HEALING_CLONE -> if (selectedToolId == "healing") "healing" else "clone"
            CanvasTool.FILL, CanvasTool.SURROUNDING_FILL, CanvasTool.SURROUNDING_ERASER -> "bucket"
            CanvasTool.EYEDROPPER -> "eyedropper"
            CanvasTool.FRAME_DIVIDER -> "frame_divider"
            CanvasTool.VECTOR_SELECT, CanvasTool.VECTOR_SHAPE -> "transform"
            CanvasTool.VECTOR_ERASER -> "vector_eraser"
            CanvasTool.SPECIAL_LASSO_FILL, CanvasTool.SPECIAL_LASSO_ERASER,
            CanvasTool.SPECIAL_LIQUIFY, CanvasTool.SPECIAL_COPY, CanvasTool.SPECIAL_GRADATION -> "special"
            else -> null
        }
        if (id != null) selectedToolId = id
    }
}

data class ToolMetadata(
    val id: String,
    val label: String,
    val icon: String,
    val canvasTool: CanvasTool? = null
)

/** Ordered to match the requested ibis Paint X-style Tool Select grid. */
val TOOLS_LIST: List<ToolMetadata> = listOf(
    ToolMetadata("transform", "Transform", "transform"),
    ToolMetadata("magic_wand", "Magic Wand", "wand", CanvasTool.MAGIC_WAND),
    ToolMetadata("lasso", "Lasso", "lasso", CanvasTool.LASSO),
    ToolMetadata("filter", "Filter", "filter"),
    ToolMetadata("brush", "Brush", "brush", CanvasTool.BRUSH),
    ToolMetadata("eraser", "Eraser", "eraser", CanvasTool.BRUSH),
    ToolMetadata("smudge", "Smudge", "smudge", CanvasTool.SMUDGE),
    ToolMetadata("blur", "Blur", "blur", CanvasTool.SOFTEN),
    ToolMetadata("healing", "Healing", "healing", CanvasTool.HEALING_CLONE),
    ToolMetadata("clone", "Clone", "clone", CanvasTool.HEALING_CLONE),
    ToolMetadata("special", "Special", "special"),
    ToolMetadata("bucket", "Bucket", "bucket", CanvasTool.FILL),
    ToolMetadata("text", "Text", "text"),
    ToolMetadata("frame_divider", "Frame Divider", "frame", CanvasTool.FRAME_DIVIDER),
    ToolMetadata("vector", "Vector", "vector_pen"),
    ToolMetadata("eyedropper", "Eyedropper", "eyedropper", CanvasTool.EYEDROPPER),
    ToolMetadata("canvas", "Canvas", "canvas"),
    ToolMetadata("settings", "Settings", "settings")
)
