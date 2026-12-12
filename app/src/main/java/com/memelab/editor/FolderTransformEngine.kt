package com.memelab.editor

import android.graphics.Matrix
import android.graphics.RectF
import kotlin.math.max

/**
 * Non-destructive group transform preview for a LayerFolder.
 *
 * The engine snapshots each descendant layer's Matrix, computes one shared transform around
 * the visible group's combined bounds, and applies that delta to every descendant. It never
 * rasterizes or reparents children. The host should call begin() when transform mode opens,
 * preview() as the user moves handles, commit() on Apply, and cancel() on Cancel/back.
 * Callers should create their normal document-history checkpoint before begin().
 */
class FolderTransformEngine {
    data class State(
        val centerX: Float,
        val centerY: Float,
        val width: Float,
        val height: Float,
        val rotationDeg: Float = 0f,
        val scaleX: Float = 1f,
        val scaleY: Float = 1f,
        val translateX: Float = 0f,
        val translateY: Float = 0f
    )

    private data class Entry(val layer: CanvasElement, val original: Matrix)
    private var entries: List<Entry> = emptyList()
    private var initial: State? = null
    private var active = false

    val isActive: Boolean get() = active

    /** Starts a preview using the union of descendant layer bounds in canvas coordinates. */
    fun begin(folder: LayerFolder): State? {
        cancel()
        val layers = descendants(folder).filter { it.visible && !it.locked }
        if (layers.isEmpty()) return null
        entries = layers.map { Entry(it, Matrix(it.transform)) }
        val bounds = RectF()
        var hasBounds = false
        layers.forEach { layer ->
            val rect = localBounds(layer) ?: return@forEach
            layer.transform.mapRect(rect)
            if (!hasBounds) { bounds.set(rect); hasBounds = true } else bounds.union(rect)
        }
        if (!hasBounds || bounds.isEmpty) { entries = emptyList(); return null }
        val state = State(bounds.centerX(), bounds.centerY(), max(1f, bounds.width()), max(1f, bounds.height()))
        initial = state
        active = true
        return state
    }

    /** Applies a live group transform relative to the original snapshot (not cumulatively). */
    fun preview(state: State): Boolean {
        if (!active || entries.isEmpty()) return false
        val sx = state.scaleX.coerceIn(0.02f, 50f)
        val sy = state.scaleY.coerceIn(0.02f, 50f)
        val delta = Matrix().apply {
            postTranslate(-state.centerX, -state.centerY)
            postScale(sx, sy)
            postRotate(state.rotationDeg)
            postTranslate(state.centerX + state.translateX, state.centerY + state.translateY)
        }
        entries.forEach { entry ->
            entry.layer.transform = Matrix().apply { setConcat(delta, entry.original) }
        }
        return true
    }

    /** Keeps the currently previewed matrices. */
    fun commit(): Boolean {
        if (!active) return false
        active = false
        entries = emptyList()
        initial = null
        return true
    }

    /** Restores every descendant to its exact pre-preview matrix. */
    fun cancel(): Boolean {
        if (!active) { entries = emptyList(); initial = null; return false }
        entries.forEach { it.layer.transform = Matrix(it.original) }
        active = false
        entries = emptyList()
        initial = null
        return true
    }

    fun initialState(): State? = initial

    private fun descendants(folder: LayerFolder): List<CanvasElement> = buildList {
        fun visit(nodes: List<LayerNode>): Unit {
            for (node in nodes) {
                when (node) {
                    is LayerLeaf -> add(node.layer)
                    is LayerFolder -> visit(node.children)
                    is AdjustmentLayerNode -> Unit
                }
            }
        }
        visit(folder.children)
    }

    private fun localBounds(layer: CanvasElement): RectF? = when (layer) {
        is ImageLayer -> RectF(layer.bounds)
        is PaintLayer -> if (layer.bitmap.isRecycled) null else RectF(0f, 0f, layer.bitmap.width.toFloat(), layer.bitmap.height.toFloat())
        else -> null
    }
}
