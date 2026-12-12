package com.memelab.editor

/** UI-facing snapshot/store for the Selection Area toolbar and popover. */
class SelectionState {
    var hasSelection: Boolean = false
        private set
    var hasClipboardContent: Boolean = false
        private set
    var selectionMode: String = "replace"
        private set
    var expandContractPx: Int = 0
        set(value) { field = value.coerceIn(-20, 20) }
    var isPopoverOpen: Boolean = false
        internal set

    fun sync(canvas: MemeCanvasView) {
        hasSelection = canvas.hasActiveSelection()
        hasClipboardContent = canvas.hasSelectionClipboardContent()
        selectionMode = when (canvas.selectionMode) {
            SelectionMode.ADD -> "add"
            SelectionMode.SUBTRACT -> "subtract"
            else -> "replace"
        }
    }

    fun setMode(canvas: MemeCanvasView, mode: String) {
        val normalized = mode.lowercase().takeIf { it in setOf("replace", "add", "subtract") } ?: "replace"
        selectionMode = normalized
        canvas.setSelectionMode(when (normalized) {
            "add" -> SelectionMode.ADD
            "subtract" -> SelectionMode.SUBTRACT
            else -> SelectionMode.SET
        })
    }
}
