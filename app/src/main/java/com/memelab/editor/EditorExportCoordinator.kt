package com.memelab.editor

import android.content.Context
import android.graphics.Bitmap

/**
 * Owns the existing image-export flow while leaving canvas rendering and UI feedback
 * with the Activity through narrow callbacks. Export formats and user-facing messages
 * intentionally match the pre-extraction MainActivity implementation.
 */
internal class EditorExportCoordinator(
    private val context: Context,
    private val renderComposite: (includePaper: Boolean) -> Bitmap?,
    private val activeLayerName: () -> String?,
    private val renderActiveLayerTransparent: () -> Bitmap?,
    private val showMessage: (message: String, longDuration: Boolean) -> Unit
) {
    fun exportCurrentImage(format: String) {
        // "transparent_png" leaves the canvas background (paper colour) out so only the drawing remains.
        val composite = renderComposite(format != "transparent_png")
        if (composite == null) {
            showMessage("Canvas is not ready", false)
            return
        }
        try {
            when (format) {
                "jpg" -> ExportManager.exportJpg(context, composite)
                else -> ExportManager.exportPng(context, composite)
            }
            showMessage("Saved to Pictures/AVA", false)
        } catch (error: Exception) {
            showMessage("Export failed: ${error.message}", true)
        } finally {
            composite.recycle()
        }
    }

    /** Saves the active layer alone, at full canvas size, with transparency preserved. */
    fun saveActiveLayerAsTransparentPng() {
        val layerName = activeLayerName()
        val bitmap = renderActiveLayerTransparent()
        if (layerName == null || bitmap == null) {
            showMessage("Canvas is not ready", false)
            return
        }
        try {
            val safe = layerName.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").trim().ifBlank { "Layer" }
            ExportManager.exportPng(context, bitmap, "Ava-$safe-${System.currentTimeMillis()}.png")
            showMessage("Layer saved to Pictures/AVA", false)
        } catch (error: Exception) {
            showMessage("Export failed: ${error.message}", true)
        } finally {
            bitmap.recycle()
        }
    }
}
