package com.memelab.editor

import java.io.File

/**
 * Owns Gallery .ava persistence: validation, last-known-good backup rotation, atomic replacement,
 * and thumbnail refresh. Activity/UI lifecycle decisions remain outside this class.
 */
class GalleryProjectRepository(private val store: GalleryStore) : EditableProjectRepository {

    override fun hasSavedVersion(id: String): Boolean =
        store.projectFile(id).isFile || store.projectBackupFile(id).isFile

    override fun loadSavedVersion(id: String, canvas: MemeCanvasView): ProjectLoadResult {
        val primary = store.projectFile(id)
        val backup = store.projectBackupFile(id)
        val primaryExists = primary.isFile
        val backupExists = backup.isFile

        if (primaryExists && runCatching { canvas.loadEditableProject(primary) }.getOrDefault(false)) {
            return ProjectLoadResult(
                loaded = true,
                primaryExists = true,
                backupExists = backupExists
            )
        }
        if (backupExists && runCatching { canvas.loadEditableProject(backup) }.getOrDefault(false)) {
            return ProjectLoadResult(
                loaded = true,
                restoredFromBackup = true,
                primaryExists = primaryExists,
                backupExists = true
            )
        }
        return ProjectLoadResult(
            loaded = false,
            primaryExists = primaryExists,
            backupExists = backupExists
        )
    }

    override fun save(id: String, canvas: MemeCanvasView, beforeSave: () -> Unit): Boolean {
        if (canvas.layers.isEmpty()) return true
        canvas.prepareForProjectSave()
        val target = store.projectFile(id)
        return try {
            beforeSave()
            val temp = File(target.parentFile, "$id.ava.tmp")
            val ok = canvas.saveEditableProject(temp)
            if (!ok || !temp.isFile || temp.length() <= 0L || !AvaProjectIO.isValidProjectFile(temp)) {
                temp.delete()
                return false
            }

            // Only rotate a verified primary into the backup slot; never destroy the existing backup
            // when the current primary is missing, truncated, or invalid.
            if (target.isFile && target.length() > 0L && AvaProjectIO.isValidProjectFile(target)) {
                val backup = store.projectBackupFile(id)
                val backupTemp = File(target.parentFile, "$id.ava.bak.tmp")
                backupTemp.delete()
                target.copyTo(backupTemp, overwrite = true)
                if (!AtomicProjectFile.sync(backupTemp) || !AtomicProjectFile.replace(backupTemp, backup)) {
                    backupTemp.delete()
                    temp.delete()
                    return false
                }
            }

            if (!AtomicProjectFile.replace(temp, target)) {
                temp.delete()
                return false
            }

            val composite = runCatching { canvas.renderComposite() }.getOrNull()
            try {
                runCatching { store.finishSave(id, composite) }
            } finally {
                composite?.takeUnless { it.isRecycled }?.recycle()
            }
            true
        } catch (error: Throwable) {
            AvaDiagnostics.record("GalleryProjectRepository", "Repository operation failed", error)
            false
        }
    }
}
