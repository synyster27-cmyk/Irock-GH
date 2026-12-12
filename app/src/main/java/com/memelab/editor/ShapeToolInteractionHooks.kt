package com.memelab.editor

import android.graphics.PointF
import kotlin.math.hypot

/** Normalized document-space pointer sample used by the Shape Tool gesture engine. */
data class ShapePointerSample(val x: Float, val y: Float, val pressure: Float = 1f, val timeMs: Long = 0L)

/** Final, ready-to-commit result produced by the typed Shape Tool interaction adapter. */
data class ShapeGestureResult(val shapeName: String, val commands: List<VectorCommand>)

/**
 * Reusable pointer/geometry adapter for hosts other than MemeCanvasView. The live canvas
 * uses the same ShapeGeometryEngine directly so it can draw its transient preview every frame.
 */
class ShapeToolInteractionHooks(private val state: ShapeToolState) {
    private val points = mutableListOf<ShapePointerSample>()
    private var lastSignificantMoveTime = 0L

    fun onShapePointerDown(point: ShapePointerSample) {
        points.clear()
        points.add(point)
        lastSignificantMoveTime = point.timeMs
    }

    fun onShapePointerMove(point: ShapePointerSample) {
        val previous = points.lastOrNull() ?: return
        if (hypot(point.x - previous.x, point.y - previous.y) >= 1.5f) lastSignificantMoveTime = point.timeMs
        if (points.size < 4096) points.add(point)
    }

    /** Returns generated vector commands when a selected or recognized shape is complete. */
    fun onShapePointerUp(point: ShapePointerSample): ShapeGestureResult? {
        if (points.isEmpty()) return null
        val last = points.last()
        if (hypot(point.x - last.x, point.y - last.y) > 0.5f) points.add(point)
        val holdMs = (point.timeMs - lastSignificantMoveTime).coerceAtLeast(0L)
        val requested = state.activeShape.takeIf { it != "OFF" }
        val recognized = if (requested == null && state.smartShapeEnabled) detectSmartShape(currentStrokePoints(), holdMs) else null
        val detected = requested ?: recognized ?: run { points.clear(); return null }
        val resolved = if (detected == "Triangle") "Polygon" else detected
        val geometryState = ShapeToolState().also {
            it.activeShape = resolved
            it.fillShape = state.fillShape
            it.polygonSides = if (detected == "Triangle") 3 else state.polygonSides
            it.cornerRadius = state.cornerRadius
        }
        val samples = currentStrokePoints()
        val usesGestureBounds = requested == null && detected !in setOf("Line", "Polyline")
        val geometryStart = if (usesGestureBounds) PointF(samples.minOf { it.x }, samples.minOf { it.y }) else samples.first()
        val geometryEnd = if (usesGestureBounds) PointF(samples.maxOf { it.x }, samples.maxOf { it.y }) else samples.last()
        val commands = ShapeGeometryEngine.buildCommands(
            resolved, geometryStart, geometryEnd, geometryState, samples
        )
        points.clear()
        return commands.takeIf { it.isNotEmpty() }?.let { ShapeGestureResult(detected, it) }
    }

    /** Detects a configured smart shape after the user's hold delay. */
    fun detectSmartShape(samples: List<PointF>, holdMs: Long): String? =
        ShapeGeometryEngine.detectSmartShape(samples, state.smartShapeConfig.copySafe(), holdMs)

    fun currentStrokePoints(): List<PointF> = points.map { PointF(it.x, it.y) }
}
