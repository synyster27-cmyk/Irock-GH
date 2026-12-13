package com.memelab.editor

/** Result of trying to load the last known-good Gallery project version. */
data class ProjectLoadResult(
    val loaded: Boolean,
    val restoredFromBackup: Boolean = false,
    val primaryExists: Boolean = false,
    val backupExists: Boolean = false
)

/** Storage boundary used by the editor; UI code does not manipulate project archive files directly. */
interface EditableProjectRepository {
    fun hasSavedVersion(id: String): Boolean
    fun loadSavedVersion(id: String, canvas: MemeCanvasView): ProjectLoadResult
    fun save(id: String, canvas: MemeCanvasView, beforeSave: () -> Unit = {}): Boolean
}
