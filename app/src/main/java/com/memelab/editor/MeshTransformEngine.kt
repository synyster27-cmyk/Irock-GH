package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Editable regular-grid warp model. Coordinates are in the layer's local pixel space. */
class MeshTransformEngine(
    val sourceBounds: RectF,
    columns: Int = 4,
    rows: Int = 4
) {
    var columns: Int = columns.coerceIn(2, 20); private set
    var rows: Int = rows.coerceIn(2, 20); private set
    /** 0 = crisp interpolation, 1 = smooth bitmap filtering. */
    var smoothness: Float = 1f
        set(value) { field = value.coerceIn(0f, 1f) }
    private var original = FloatArray(0)
    private var points = FloatArray(0)

    init { resetGrid() }

    val pointCount get() = (columns + 1) * (rows + 1)
    fun pointX(index: Int) = points[index * 2]
    fun pointY(index: Int) = points[index * 2 + 1]
    fun pointsCopy() = points.copyOf()

    fun resetGrid() {
        original = FloatArray((columns + 1) * (rows + 1) * 2)
        for (y in 0..rows) for (x in 0..columns) {
            val i = (y * (columns + 1) + x) * 2
            original[i] = sourceBounds.left + sourceBounds.width() * x / columns
            original[i + 1] = sourceBounds.top + sourceBounds.height() * y / rows
        }
        points = original.copyOf()
    }

    fun setDivisions(newColumns: Int, newRows: Int) {
        columns = newColumns.coerceIn(2, 20); rows = newRows.coerceIn(2, 20); resetGrid()
    }

    fun movePoint(index: Int, x: Float, y: Float): Boolean {
        if (index !in 0 until pointCount) return false
        points[index * 2] = x; points[index * 2 + 1] = y
        return true
    }

    fun resetPoint(index: Int): Boolean {
        if (index !in 0 until pointCount) return false
        points[index * 2] = original[index * 2]
        points[index * 2 + 1] = original[index * 2 + 1]
        return true
    }

    /** Renders the source bitmap through the editable mesh. Caller owns the canvas save/restore. */
    fun draw(canvas: Canvas, bitmap: Bitmap, destination: RectF = sourceBounds, paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)) {
        if (bitmap.isRecycled) return
        val src = FloatArray(pointCount * 2)
        val dst = points.copyOf()
        for (y in 0..rows) for (x in 0..columns) {
            val i = (y * (columns + 1) + x) * 2
            src[i] = bitmap.width * x.toFloat() / columns
            src[i + 1] = bitmap.height * y.toFloat() / rows
            // Scale the editable grid from sourceBounds into the requested draw bounds.
            val nx = (dst[i] - sourceBounds.left) / sourceBounds.width().coerceAtLeast(0.001f)
            val ny = (dst[i + 1] - sourceBounds.top) / sourceBounds.height().coerceAtLeast(0.001f)
            dst[i] = destination.left + nx * destination.width()
            dst[i + 1] = destination.top + ny * destination.height()
        }
        paint.isFilterBitmap = smoothness > 0.5f
        canvas.drawBitmapMesh(bitmap, columns, rows, dst, 0, null, 0, paint)
    }
}
