package com.memelab.editor

import androidx.compose.ui.graphics.Color

/** Typed events emitted by the canvas engine and mirrored into the Compose editor state. */
sealed interface CanvasEditorEvent {
    data class ToolChanged(val toolId: String) : CanvasEditorEvent
    data class ColorChanged(val argb: Int) : CanvasEditorEvent
    data class HistoryChanged(val canUndo: Boolean, val canRedo: Boolean, val undoDescription: String? = null, val redoDescription: String? = null) : CanvasEditorEvent
    data class DocumentChanged(val layerIds: List<String>, val activeLayerId: String?) : CanvasEditorEvent
    data class SelectionChanged(val hasSelection: Boolean) : CanvasEditorEvent
    data class TransformRotationChanged(val degrees: Float, val isActive: Boolean) : CanvasEditorEvent
}

data class CanvasOperationResult(val success: Boolean, val message: String? = null)

/**
 * Single bridge between the imperative canvas engine and the declarative Compose state.
 * Canvas/document data is authoritative; UI state is refreshed from it after operations.
 */
class CanvasEditorBridge(
    private val canvas: MemeCanvasView,
    private val stateHolder: EditorViewModel
) {
    var onEvent: ((CanvasEditorEvent) -> Unit)? = null

    fun attach() {
        val oldColor = canvas.onColorChanged
        canvas.onColorChanged = { argb ->
            oldColor?.invoke(argb)
            publishColor(argb)
        }

        val oldTool = canvas.onToolStateChanged
        canvas.onToolStateChanged = {
            oldTool?.invoke()
            publishTool()
        }

        val oldHistory = canvas.onHistoryChanged
        canvas.onHistoryChanged = { undo, redo ->
            oldHistory?.invoke(undo, redo)
            publishHistory(undo, redo)
        }
        canvas.onLayerStackChanged = { publishDocument() }
        val oldHistoryDetails = canvas.onHistoryDetailsChanged
        canvas.onHistoryDetailsChanged = { undoLabel, redoLabel ->
            oldHistoryDetails?.invoke(undoLabel, redoLabel)
            publishHistory(canvas.canUndo, canvas.canRedo)
        }

        val oldSelection = canvas.onSelectionStateChanged
        canvas.onSelectionStateChanged = {
            oldSelection?.invoke()
            stateHolder.update { it.copy(hasSelection = canvas.hasActiveSelection()) }
            onEvent?.invoke(CanvasEditorEvent.SelectionChanged(canvas.hasActiveSelection()))
        }
        publishDocument()
        publishTool()
        publishHistory(canvas.canUndo, canvas.canRedo)
        publishColor(canvas.brushColor)
    }

    fun publishColor(argb: Int) {
        val color = Color(argb)
        stateHolder.update { current ->
            if (current.activeColor == color) current
            else current.copy(
                previousColor = current.activeColor,
                activeColor = color,
                recentColors = (listOf(color) + current.recentColors.filterNot { it == color }).take(12)
            )
        }
        onEvent?.invoke(CanvasEditorEvent.ColorChanged(argb))
    }

    fun publishTool() {
        val toolId = when {
            canvas.eraserEnabled -> "eraser"
            canvas.activeTool == CanvasTool.SMUDGE -> "smudge"
            canvas.activeTool == CanvasTool.SOFTEN -> "blur"
            canvas.activeTool == CanvasTool.FILL -> "bucket"
            canvas.activeTool == CanvasTool.MAGIC_WAND -> "magic_wand"
            canvas.activeTool == CanvasTool.LASSO -> "lasso"
            canvas.activeTool == CanvasTool.EYEDROPPER -> "eyedropper"
            canvas.activeTool == CanvasTool.FRAME_DIVIDER -> "frame_divider"
            canvas.activeTool == CanvasTool.VECTOR_SHAPE -> "shape"
            canvas.activeTool == CanvasTool.VECTOR_SELECT -> "transform"
            canvas.activeTool == CanvasTool.HEALING_CLONE -> if (canvas.healingCloneMode == "Healing") "healing" else "clone"
            canvas.activeTool == CanvasTool.SURROUNDING_FILL || canvas.activeTool == CanvasTool.SURROUNDING_ERASER -> "bucket"
            canvas.activeTool == CanvasTool.SPECIAL_LASSO_FILL || canvas.activeTool == CanvasTool.SPECIAL_LASSO_ERASER ||
                canvas.activeTool == CanvasTool.SPECIAL_LIQUIFY || canvas.activeTool == CanvasTool.SPECIAL_COPY ||
                canvas.activeTool == CanvasTool.SPECIAL_GRADATION -> "special"
            else -> "brush"
        }
        stateHolder.update { it.copy(activeTool = toolId, selectionLayerActive = canvas.isSelectionLayerActive()) }
        onEvent?.invoke(CanvasEditorEvent.ToolChanged(toolId))
    }

    fun publishTransformRotation(degrees: Float, isActive: Boolean): Float {
        val applied = if (isActive) stateHolder.updateTransformRotation(degrees, true) else {
            stateHolder.endTransformRotation()
            stateHolder.state.transformRotationDegrees
        }
        onEvent?.invoke(CanvasEditorEvent.TransformRotationChanged(applied, isActive))
        return applied
    }

    fun publishHistory(canUndo: Boolean = canvas.canUndo, canRedo: Boolean = canvas.canRedo) {
        val undoLabel = canvas.undoDescription
        val redoLabel = canvas.redoDescription
        stateHolder.update { it.copy(canUndo = canUndo, canRedo = canRedo, undoDescription = undoLabel, redoDescription = redoLabel, thumbnailRevision = it.thumbnailRevision + 1L) }
        onEvent?.invoke(CanvasEditorEvent.HistoryChanged(canUndo, canRedo, undoLabel, redoLabel))
    }

    fun publishDocument() {
        val items = canvas.layers.map { layer ->
            LayerItem(
                id = layer.stableId,
                name = layer.name,
                visible = layer.visible,
                opacity = layer.opacity,
                blendMode = layer.uiBlendName(),
                alphaLocked = layer.alphaLocked,
                clipped = layer.clipToBelow,
                locked = layer.locked,
                rasterizable = layer is ImageLayer || !layer.transform.isIdentity
            )
        }
        val activeId = canvas.layers.getOrNull(canvas.activeLayerIndex)?.stableId
        stateHolder.update {
            it.copy(
                layers = items,
                soloMode = canvas.soloMode,
                hasSelection = canvas.hasActiveSelection(),
                activeLayerId = activeId ?: "",
                canUndo = canvas.canUndo,
                canRedo = canvas.canRedo,
                undoDescription = canvas.undoDescription,
                redoDescription = canvas.redoDescription,
                thumbnailRevision = it.thumbnailRevision + 1L
            )
        }
        onEvent?.invoke(CanvasEditorEvent.DocumentChanged(items.map { it.id }, activeId))
    }

    fun layerIndex(stableId: String): Int = canvas.layers.indexOfFirst { it.stableId == stableId }

    fun runDocumentOperation(operation: () -> Boolean, failureMessage: String? = null): CanvasOperationResult {
        val success = runCatching(operation).getOrDefault(false)
        publishDocument()
        return CanvasOperationResult(success, if (success) null else failureMessage)
    }
}
