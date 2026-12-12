package com.memelab.editor

import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Debounced internal .ava recovery copy. The supplied directory must be unique to the document. */
class ProjectAutosaveManager(directory: File) {
    private val directory = directory.apply { mkdirs() }
    private val recoveryFile = File(directory, "recovery.ava")
    private val temporaryFile = File(directory, "recovery.ava.tmp")
    private val pendingMarker = File(directory, "recovery.pending")
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AvaProjectAutosave").apply { isDaemon = true }
    }
    private val lock = Any()
    private var pendingTask: Runnable? = null
    private var latestProvider: (() -> AvaProjectIO.Snapshot?)? = null
    private var saving = false
    private var dirtyDuringSave = false
    @Volatile private var closed = false

    fun schedule(snapshotProvider: () -> AvaProjectIO.Snapshot?) {
        synchronized(lock) {
            if (closed) return
            latestProvider = snapshotProvider
            if (saving) {
                dirtyDuringSave = true
                return
            }
            pendingTask?.let(handler::removeCallbacks)
            val task = Runnable {
                val shouldStart = synchronized(lock) {
                    pendingTask = null
                    if (closed || saving) {
                        if (saving) dirtyDuringSave = true
                        false
                    } else {
                        saving = true
                        dirtyDuringSave = false
                        true
                    }
                }
                if (!shouldStart) return@Runnable
                val snapshot = runCatching { snapshotProvider() }.getOrNull()
                if (snapshot == null) {
                    finishSave()
                    return@Runnable
                }
                try {
                    worker.execute {
                        try { writeSnapshot(snapshot) }
                        finally { handler.post { finishSave() } }
                    }
                } catch (_: Exception) {
                    snapshot.dispose()
                    finishSave()
                }
            }
            pendingTask = task
            handler.postDelayed(task, DEBOUNCE_MS)
        }
    }

    /** Flushes recovery on pause without creating a second snapshot while a save is already running. */
    fun flush(snapshotProvider: () -> AvaProjectIO.Snapshot?, timeoutSeconds: Long = 7): Boolean {
        synchronized(lock) {
            pendingTask?.let(handler::removeCallbacks)
            pendingTask = null
            if (closed) return false
            latestProvider = snapshotProvider
            if (saving) {
                dirtyDuringSave = true
                return true
            }
            saving = true
            dirtyDuringSave = false
        }
        val snapshot = runCatching { snapshotProvider() }.getOrNull()
        if (snapshot == null) {
            finishSave()
            return false
        }
        val done = CountDownLatch(1)
        var saved = false
        try {
            worker.execute {
                try { saved = writeSnapshot(snapshot) }
                finally {
                    done.countDown()
                    handler.post { finishSave() }
                }
            }
        } catch (_: Exception) {
            snapshot.dispose()
            finishSave()
            return false
        }
        // If this times out, the worker still owns the snapshot and will release the in-flight flag.
        done.await(timeoutSeconds, TimeUnit.SECONDS)
        return saved
    }

    private fun finishSave() {
        val retryProvider = synchronized(lock) {
            saving = false
            if (!closed && dirtyDuringSave) latestProvider.also { dirtyDuringSave = false } else null
        }
        if (retryProvider != null) schedule(retryProvider)
    }

    private fun writeSnapshot(snapshot: AvaProjectIO.Snapshot): Boolean {
        return try {
            if (temporaryFile.exists()) temporaryFile.delete()
            val saved = AvaProjectIO.saveSnapshot(temporaryFile, snapshot)
            if (!saved || !temporaryFile.exists() || temporaryFile.length() <= 0L) {
                temporaryFile.delete()
                return false
            }
            if (recoveryFile.exists() && !recoveryFile.delete()) return false
            val committed = temporaryFile.renameTo(recoveryFile)
            if (committed) {
                pendingMarker.writeText(System.currentTimeMillis().toString())
                true
            } else {
                temporaryFile.delete()
                false
            }
        } catch (_: Exception) {
            temporaryFile.delete()
            false
        } catch (_: OutOfMemoryError) {
            temporaryFile.delete()
            false
        }
    }

    fun hasPendingRecovery(): Boolean = pendingMarker.exists() && recoveryFile.exists() && recoveryFile.length() > 0L
    fun recoveryTimestamp(): Long = if (hasPendingRecovery()) pendingMarker.readText().trim().toLongOrNull() ?: recoveryFile.lastModified() else 0L
    fun recoveryFile(): File = recoveryFile
    fun markRecovered() {
        cancelPendingDebounce()
        pendingMarker.delete()
    }
    fun discardRecovery() {
        cancelPendingDebounce()
        pendingMarker.delete(); recoveryFile.delete(); temporaryFile.delete()
    }
    /** Wait for any in-flight checkpoint write before deleting it, so an older worker cannot recreate it. */
    fun markProjectSaved() {
        cancelPendingDebounce()
        try { worker.submit { }.get(7, TimeUnit.SECONDS) } catch (_: Exception) { /* cleanup below is still best-effort */ }
        pendingMarker.delete()
        recoveryFile.delete()
        temporaryFile.delete()
    }

    private fun cancelPendingDebounce() {
        synchronized(lock) {
            pendingTask?.let(handler::removeCallbacks)
            pendingTask = null
            dirtyDuringSave = false
        }
    }

    fun close() {
        synchronized(lock) {
            closed = true
            pendingTask?.let(handler::removeCallbacks)
            pendingTask = null
            dirtyDuringSave = false
        }
        worker.shutdown()
    }

    companion object { private const val DEBOUNCE_MS = 900L }
}
