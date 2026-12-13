package com.memelab.editor

import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.FileOutputStream

/** Same-directory, atomic file replacement for editable projects and their small metadata files. */
internal object AtomicProjectFile {
    /** Flush file contents before publishing a completed temporary file. */
    fun sync(file: File): Boolean = try {
        FileOutputStream(file, true).use { it.fd.sync() }
        true
    } catch (error: Exception) { AvaDiagnostics.record("AtomicProjectFile", "File sync failed", error); false }

    /**
     * Atomically publishes [source] at [destination]. Both must be in the same directory/filesystem.
     * Crucially, the destination is never deleted first: a failed rename leaves the previous file intact.
     */
    fun replace(source: File, destination: File): Boolean {
        val sourceParent = source.absoluteFile.parentFile?.canonicalFile ?: return false
        val destinationParent = destination.absoluteFile.parentFile?.canonicalFile ?: return false
        if (sourceParent != destinationParent || !source.isFile || source.length() <= 0L) return false
        return try {
            Os.rename(source.absolutePath, destination.absolutePath)
            check(!source.exists()) { "Rename left the source in place" }
            syncDirectory(destinationParent)
            true
        } catch (error: Exception) {
            AvaDiagnostics.record("AtomicProjectFile", "Atomic rename failed; trying safe fallback", error)
            // File.renameTo maps to the same same-filesystem rename on Android. Never delete destination
            // as a fallback; if replacement is unsupported, keep the old project and the temp for recovery.
            runCatching { source.renameTo(destination) }.getOrDefault(false).also {
                if (it) syncDirectory(destinationParent)
            }
        }
    }

    private fun syncDirectory(directory: File) {
        runCatching {
            val fd = Os.open(directory.absolutePath, OsConstants.O_RDONLY, 0)
            try { Os.fsync(fd) } finally { Os.close(fd) }
        }
    }
}
