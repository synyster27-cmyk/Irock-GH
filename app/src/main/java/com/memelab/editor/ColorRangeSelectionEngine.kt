package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Builds a full-canvas color-range mask without allocating a second full-canvas pixel array.
 * Matching intentionally uses the editor's established Euclidean RGB distance and tolerance
 * scale so the existing Select By Color tool keeps its previous selection semantics.
 */
internal object ColorRangeSelectionEngine {
    fun matchesColor(color: Int, target: Int, tolerancePct: Int): Boolean {
        val scaledTolerance = tolerancePct.coerceIn(0, 100) / 100f * 441f
        return matchesColorWithinThreshold(color, target, scaledTolerance * scaledTolerance)
    }

    private fun matchesColorWithinThreshold(color: Int, target: Int, thresholdSquared: Float): Boolean {
        if (Color.alpha(color) == 0) return false
        val dr = Color.red(color) - Color.red(target)
        val dg = Color.green(color) - Color.green(target)
        val db = Color.blue(color) - Color.blue(target)
        return (dr * dr + dg * dg + db * db).toFloat() <= thresholdSquared
    }

    fun createMask(source: Bitmap, sampleX: Int, sampleY: Int, tolerancePct: Int): Bitmap? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        val width = source.width
        val height = source.height
        val sx = sampleX.coerceIn(0, width - 1)
        val sy = sampleY.coerceIn(0, height - 1)
        val target = source.getPixel(sx, sy)
        val scaledTolerance = tolerancePct.coerceIn(0, 100) / 100f * 441f
        val thresholdSquared = scaledTolerance * scaledTolerance
        val mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val sourceRow = IntArray(width)
            val maskRow = IntArray(width)
            for (y in 0 until height) {
                source.getPixels(sourceRow, 0, width, 0, y, width, 1)
                java.util.Arrays.fill(maskRow, Color.TRANSPARENT)
                for (x in 0 until width) {
                    if (matchesColorWithinThreshold(sourceRow[x], target, thresholdSquared)) {
                        maskRow[x] = Color.WHITE
                    }
                }
                mask.setPixels(maskRow, 0, width, 0, y, width, 1)
            }
            return mask
        } catch (error: Throwable) {
            if (!mask.isRecycled) mask.recycle()
            throw error
        }
    }
}
