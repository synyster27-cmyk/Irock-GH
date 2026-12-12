package com.memelab.editor.tools

import android.graphics.Bitmap
import kotlin.math.*

/** High-quality localized liquify operations. Coordinates and diameter are bitmap pixels. */
object SpecialPenTool {
    /**
     * Applies one continuous brush segment using inverse mapping and bilinear sampling.
     * mode: Drag, Shrink, Expand, Smoothen. hardness controls the edge falloff (0..100).
     */
    fun liquify(
        bitmap: Bitmap, fromX: Float, fromY: Float, toX: Float, toY: Float,
        diameter: Float, strengthPct: Int, mode: String, hardness: Int = 35
    ) {
        if (bitmap.isRecycled || bitmap.width < 2 || bitmap.height < 2) return
        val radius = (diameter.coerceIn(2f, 1000f) / 2f).coerceAtLeast(1f)
        val dxMove = toX - fromX
        val dyMove = toY - fromY
        val travel = hypot(dxMove, dyMove)
        val pad = (radius + min(travel, radius * 2f) + 3f).roundToInt()
        val left = (min(fromX, toX).roundToInt() - pad).coerceAtLeast(0)
        val top = (min(fromY, toY).roundToInt() - pad).coerceAtLeast(0)
        val right = (max(fromX, toX).roundToInt() + pad).coerceAtMost(bitmap.width - 1)
        val bottom = (max(fromY, toY).roundToInt() + pad).coerceAtMost(bitmap.height - 1)
        if (right <= left || bottom <= top) return
        val w = right - left + 1
        val h = bottom - top + 1
        val src = IntArray(w * h)
        bitmap.getPixels(src, 0, w, left, top, w, h)
        val out = src.copyOf()
        val strength = strengthPct.coerceIn(1, 100) / 100f
        val hard = hardness.coerceIn(0, 100) / 100f
        val modeKey = mode.lowercase()
        val centerX = toX
        val centerY = toY
        // A smooth, controllable falloff: hardness 100 keeps most of the brush flat;
        // hardness 0 gives a very soft edge.
        val exponent = 1.2f + hard * 5.8f
        for (py in 0 until h) {
            val gy = (top + py).toFloat()
            for (px in 0 until w) {
                val gx = (left + px).toFloat()
                val vx = gx - centerX
                val vy = gy - centerY
                val distance = hypot(vx, vy)
                if (distance >= radius) continue
                val normalized = (1f - distance / radius).coerceIn(0f, 1f)
                val falloff = normalized.pow(exponent) * strength
                val index = py * w + px
                when (modeKey) {
                    "smoothen" -> {
                        val blur = neighborhoodBlur(src, w, h, px, py)
                        out[index] = blend(src[index], blur, falloff * 0.85f)
                    }
                    "shrink", "expand" -> {
                        val direction = if (modeKey == "shrink") -1f else 1f
                        // Shrink pulls samples toward the brush center; Expand pushes them outward.
                        val offset = direction * falloff * radius * 0.28f
                        val sampleX = gx - (vx / max(distance, 0.001f)) * offset
                        val sampleY = gy - (vy / max(distance, 0.001f)) * offset
                        out[index] = bilinear(src, w, h, sampleX - left, sampleY - top)
                    }
                    else -> {
                        // Drag moves image content with the stroke while keeping the brush edge soft.
                        val maxStep = radius * 0.75f
                        val scale = if (travel > maxStep && travel > 0f) maxStep / travel else 1f
                        val sampleX = gx - dxMove * scale * falloff
                        val sampleY = gy - dyMove * scale * falloff
                        out[index] = bilinear(src, w, h, sampleX - left, sampleY - top)
                    }
                }
            }
        }
        bitmap.setPixels(out, 0, w, left, top, w, h)
    }


    /** Applies a canvas-wide foreground-to-transparent gradient to the active raster layer. */
    fun applyGradation(
        bitmap: Bitmap, mode: String, start: android.graphics.PointF, end: android.graphics.PointF,
        color: Int, opacityPct: Int = 100, reverse: Boolean = false
    ) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        val shader = gradationShader(mode, start, end, color, opacityPct, reverse)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        android.graphics.Canvas(bitmap).drawRect(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), paint)
    }

    /** Shared shader for the live guide and committed result. */
    fun gradationShader(
        mode: String, start: android.graphics.PointF, end: android.graphics.PointF,
        color: Int, opacityPct: Int = 100, reverse: Boolean = false
    ): android.graphics.Shader {
        val alpha = (android.graphics.Color.alpha(color) * opacityPct.coerceIn(1, 100) / 100f).roundToInt()
        val rgb = color and 0x00FFFFFF
        val solid = (alpha shl 24) or rgb
        val clear = rgb
        val colors = if (reverse) intArrayOf(clear, solid) else intArrayOf(solid, clear)
        return if (mode.contains("Concentric", ignoreCase = true)) {
            val radius = hypot(end.x - start.x, end.y - start.y).coerceAtLeast(1f)
            android.graphics.RadialGradient(start.x, start.y, radius, colors, null, android.graphics.Shader.TileMode.CLAMP)
        } else {
            var x0 = start.x; var y0 = start.y; var x1 = end.x; var y1 = end.y
            if (hypot(x1 - x0, y1 - y0) < 1f) x1 += 1f
            android.graphics.LinearGradient(x0, y0, x1, y1, colors, null, android.graphics.Shader.TileMode.CLAMP)
        }
    }

    fun gradationShaderForPreview(
        mode: String, start: android.graphics.PointF, end: android.graphics.PointF,
        color: Int, opacityPct: Int = 100, reverse: Boolean = false
    ): android.graphics.Shader = gradationShader(mode, start, end, color, opacityPct, reverse)

    private fun neighborhoodBlur(pixels: IntArray, w: Int, h: Int, x: Int, y: Int): Int {
        // 3x3 Gaussian-like kernel, clipped at the local image boundary.
        val weights = intArrayOf(1, 2, 1, 2, 4, 2, 1, 2, 1)
        var a = 0; var r = 0; var g = 0; var b = 0; var total = 0
        var k = 0
        for (oy in -1..1) for (ox in -1..1) {
            val sx = (x + ox).coerceIn(0, w - 1)
            val sy = (y + oy).coerceIn(0, h - 1)
            val c = pixels[sy * w + sx]
            val wt = weights[k++]
            a += ((c ushr 24) and 255) * wt
            r += ((c ushr 16) and 255) * wt
            g += ((c ushr 8) and 255) * wt
            b += (c and 255) * wt
            total += wt
        }
        return ((a / total) shl 24) or ((r / total) shl 16) or ((g / total) shl 8) or (b / total)
    }

    private fun bilinear(p: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        val fx = x.coerceIn(0f, (w - 1).toFloat())
        val fy = y.coerceIn(0f, (h - 1).toFloat())
        val x0 = fx.toInt(); val y0 = fy.toInt()
        val x1 = (x0 + 1).coerceAtMost(w - 1); val y1 = (y0 + 1).coerceAtMost(h - 1)
        val tx = fx - x0; val ty = fy - y0
        val c00 = p[y0 * w + x0]; val c10 = p[y0 * w + x1]
        val c01 = p[y1 * w + x0]; val c11 = p[y1 * w + x1]
        var result = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
            val a = ((c00 ushr shift) and 255) * (1f - tx) + ((c10 ushr shift) and 255) * tx
            val b = ((c01 ushr shift) and 255) * (1f - tx) + ((c11 ushr shift) and 255) * tx
            val value = (a * (1f - ty) + b * ty).roundToInt().coerceIn(0, 255)
            result = result or (value shl shift)
        }
        return result
    }

    private fun blend(a: Int, b: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        var result = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
            val av = (a ushr shift) and 255
            val bv = (b ushr shift) and 255
            result = result or ((av + (bv - av) * t).roundToInt().coerceIn(0, 255) shl shift)
        }
        return result
    }
}
