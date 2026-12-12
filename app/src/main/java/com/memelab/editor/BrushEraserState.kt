package com.memelab.editor

/** Last-used settings are kept independently so switching modes never overwrites the other tool. */
data class BrushToolSettings(
    var size: Float = 36f,
    var opacity: Int = 100,
    var hardness: Int = 85,
    var preset: BrushStyle = BrushStyle.PEN
)

data class EraserToolSettings(
    var size: Float = 36f,
    var opacity: Int = 100,
    var hardness: Int = 100,
    var preset: String = "Round"
)

/** Session state/controller shared by the bottom quick-switch button and Tool Selector. */
class BrushEraserState {
    val brushSettings = BrushToolSettings()
    val eraserSettings = EraserToolSettings()

    fun syncFromCanvas(canvas: MemeCanvasView, selectedBrushPreset: BrushStyle) {
        if (canvas.activeTool != CanvasTool.BRUSH) return
        if (canvas.eraserEnabled) {
            eraserSettings.size = canvas.eraserSize
            eraserSettings.opacity = canvas.eraserOpacity
            eraserSettings.hardness = canvas.eraserHardness
            eraserSettings.preset = canvas.eraserShape
        } else {
            brushSettings.size = canvas.brushSize
            brushSettings.opacity = canvas.brushOpacity
            brushSettings.hardness = canvas.brushHardness
            brushSettings.preset = selectedBrushPreset
        }
    }

    /** Brush -> Eraser; Eraser -> Brush; any other active tool -> Eraser. */
    fun toggleBrushEraser(canvas: MemeCanvasView, selectedBrushPreset: BrushStyle, onBrushPreset: (BrushStyle) -> Unit) {
        syncFromCanvas(canvas, selectedBrushPreset)
        val switchToBrush = canvas.activeTool == CanvasTool.BRUSH && canvas.eraserEnabled
        if (switchToBrush) activateBrush(canvas, onBrushPreset) else activateEraser(canvas)
    }

    fun activateBrush(canvas: MemeCanvasView, onBrushPreset: (BrushStyle) -> Unit) {
        canvas.activeTool = CanvasTool.BRUSH
        canvas.eraserEnabled = false
        canvas.brushSize = brushSettings.size.coerceIn(1f, 300f)
        canvas.brushOpacity = brushSettings.opacity.coerceIn(1, 100)
        canvas.brushHardness = brushSettings.hardness.coerceIn(0, 100)
        onBrushPreset(brushSettings.preset)
        canvas.invalidate()
    }

    fun activateEraser(canvas: MemeCanvasView) {
        canvas.activeTool = CanvasTool.BRUSH
        canvas.eraserEnabled = true
        canvas.eraserSize = eraserSettings.size.coerceIn(1f, 300f)
        canvas.eraserOpacity = eraserSettings.opacity.coerceIn(1, 100)
        canvas.eraserHardness = eraserSettings.hardness.coerceIn(0, 100)
        canvas.eraserShape = eraserSettings.preset
        canvas.invalidate()
    }
}
