package com.memelab.editor.tools

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Stage 6 ink deposition engine.
 *
 * Produces variable-width ink strokes from the touch stream rather than applying one
 * generic Paint stroke. Finger input uses velocity as a pressure surrogate; stylus input
 * retains its pressure response. Rendering is streamed as short segments and does not
 * allocate a canvas-sized bitmap or per-pixel buffers.
 */
object InkEngine {
    enum class Kind { G_PEN, MAPPING_PEN, MAPPING_PEN_BLEED, DIP_PEN, TECHNICAL_PEN, FELT_TIP }

    private data class Profile(
        val width: Float,
        val pressureRange: Float,
        val speedRange: Float,
        val alpha: Float,
        val taper: Float,
        val edge: Float
    )

    private fun profile(kind: Kind) = when (kind) {
        Kind.G_PEN -> Profile(1.00f, 0.78f, 0.30f, 1.00f, 0.12f, 1.00f)
        Kind.MAPPING_PEN -> Profile(0.48f, 0.20f, 0.08f, 0.96f, 0.18f, 1.00f)
        Kind.MAPPING_PEN_BLEED -> Profile(0.55f, 0.30f, 0.10f, 1.00f, 0.22f, 1.00f)
        Kind.DIP_PEN -> Profile(0.92f, 1.05f, 0.42f, 1.00f, 0.16f, 0.98f)
        Kind.TECHNICAL_PEN -> Profile(0.68f, 0.04f, 0.02f, 1.00f, 0.04f, 1.00f)
        Kind.FELT_TIP -> Profile(1.18f, 0.32f, 0.12f, 0.94f, 0.10f, 0.94f)
    }

    fun draw(
        canvas: Canvas,
        points: List<PointF>,
        pressures: List<Float>,
        speeds: List<Float>,
        size: Float,
        color: Int,
        alpha: Int,
        pressureThicknessPct: Int,
        kind: Kind,
        fingerDynamics: Boolean
    ) {
        if (points.isEmpty() || size <= 0f || alpha <= 0) return
        val p = profile(kind)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = (alpha * p.alpha).toInt().coerceIn(0, 255)
            style = Paint.Style.STROKE
            strokeCap = if (kind == Kind.FELT_TIP) Paint.Cap.SQUARE else Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            isDither = true
        }
        val pressureFactor = pressureThicknessPct.coerceIn(0, 100) / 100f
        val base = size * p.width
        val step = max(0.65f, min(size * 0.10f, 3.0f))

        fun sampleWidth(index: Int, t: Float, along: Float): Float {
            val rawPressure = (pressures.getOrElse(index) { 1f } * (1f - t) + pressures.getOrElse(index + 1) { 1f } * t).coerceIn(0f, 1f)
            val rawSpeed = (speeds.getOrElse(index) { 0.35f } * (1f - t) + speeds.getOrElse(index + 1) { 0.35f } * t).coerceIn(0f, 1f)
            val pressure = if (fingerDynamics) (0.30f + (1f - rawSpeed) * 0.70f) else 1f - pressureFactor * (1f - rawPressure)
            val speed = if (fingerDynamics) BrushResponseCurves.speed(BrushResponseCurves.Material.INK, rawSpeed) else 0.35f
            var factor = 1f + (pressure - 0.55f) * p.pressureRange
            factor *= 1f - speed * p.speedRange
            if (fingerDynamics) factor *= BrushResponseCurves.thickness(BrushResponseCurves.Material.INK, rawSpeed)
            if (kind == Kind.TECHNICAL_PEN || kind == Kind.MAPPING_PEN) factor = 1f + (factor - 1f) * 0.20f
            else if (kind == Kind.MAPPING_PEN_BLEED) factor = 1f + (factor - 1f) * 0.32f
            val start = if (p.taper > 0f) (along / p.taper).coerceIn(0f, 1f) else 1f
            val end = if (p.taper > 0f) ((1f - along) / p.taper).coerceIn(0f, 1f) else 1f
            val taper = min(1f, min(start, end))
            return (base * factor * (0.58f + 0.42f * taper)).coerceAtLeast(if (kind == Kind.MAPPING_PEN || kind == Kind.MAPPING_PEN_BLEED) 0.55f else 0.8f)
        }

        var totalLength = 0f
        for (i in 1 until points.size) totalLength += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        if (totalLength < 0.01f) {
            val q = Paint(paint).apply { style = Paint.Style.FILL }
            val pressure = pressures.firstOrNull()?.coerceIn(0f, 1f) ?: 1f
            val width = base * (1f - pressureFactor * (1f - pressure)).coerceAtLeast(0.2f)
            canvas.drawCircle(points[0].x, points[0].y, width * 0.5f, q)
            return
        }

        /**
         * Streams the stroke as short variable-width segments. [widthScale] widens the pass, [jitter] adds a deterministic,
         * distance-based width wobble (stable while the stroke grows, so a re-rendered stroke never shimmers).
         */
        fun pass(target: Canvas, p2: Paint, widthScale: Float, jitter: Float, seed: Int) {
            fun jw(w: Float, distance: Float): Float =
                if (jitter <= 0f) w * widthScale
                else w * widthScale * (1f + (smoothNoise(distance, max(1.6f, size * 0.55f), seed) - 0.5f) * 2f * jitter)
            var travelled = 0f
            for (i in 1 until points.size) {
                val a = points[i - 1]
                val b = points[i]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val length = hypot(dx, dy)
                if (length < 0.001f) continue
                val count = max(1, kotlin.math.ceil(length / step).toInt())
                var previousX = a.x
                var previousY = a.y
                var previousWidth = jw(sampleWidth(i - 1, 0f, travelled / totalLength), travelled)
                for (s in 1..count) {
                    val t = s.toFloat() / count
                    val x = a.x + dx * t
                    val y = a.y + dy * t
                    val width = jw(sampleWidth(i - 1, t, (travelled + length * t) / totalLength), travelled + length * t)
                    p2.strokeWidth = (previousWidth + width) * 0.5f
                    target.drawLine(previousX, previousY, x, y, p2)
                    previousX = x
                    previousY = y
                    previousWidth = width
                }
                travelled += length
            }
            // Ensure round, fully covered endpoints even for very short input segments.
            val capPaint = Paint(p2).apply { style = Paint.Style.FILL }
            val firstWidth = jw(sampleWidth(0, 0f, 0f), 0f)
            val lastIndex = max(0, points.lastIndex - 1)
            val lastWidth = jw(sampleWidth(lastIndex, 1f, 1f), totalLength)
            target.drawCircle(points.first().x, points.first().y, firstWidth * 0.5f, capPaint)
            target.drawCircle(points.last().x, points.last().y, lastWidth * 0.5f, capPaint)
        }

        if (kind == Kind.MAPPING_PEN_BLEED) {
            // Soft Mapping Pen (Bleed): a fine mapping-pen line whose edge is not razor straight. Ink "bleeds" into the
            // paper as a faint halo with a few specks, and the line itself wobbles slightly in width.
            // Each layer is drawn fully opaque and composited once, so overlapping segments never build up darker beads.
            val total = (alpha * p.alpha).toInt().coerceIn(0, 255)
            var minX = points[0].x; var maxX = minX; var minY = points[0].y; var maxY = minY
            for (pt in points) { minX = min(minX, pt.x); maxX = max(maxX, pt.x); minY = min(minY, pt.y); maxY = max(maxY, pt.y) }
            val pad = base * 2.5f + 8f
            val bounds = android.graphics.RectF(minX - pad, minY - pad, maxX + pad, maxY + pad)
            val solid = Paint(paint).apply { this.alpha = 255 }

            val halo = canvas.saveLayerAlpha(bounds, (total * 0.34f).toInt().coerceIn(0, 255))
            pass(canvas, solid, 1.55f, 0.22f, 11)
            // faint specks hugging the edge
            val speckPaint = Paint(solid).apply { style = Paint.Style.FILL }
            val spacing = max(1.8f, size * 0.7f)
            var walked = 0f; var nextSpeck = spacing * 0.5f; var idx = 0
            for (i in 1 until points.size) {
                val a = points[i - 1]; val b = points[i]
                val seg = hypot(b.x - a.x, b.y - a.y)
                if (seg < 0.001f) continue
                while (nextSpeck <= walked + seg) {
                    val t = (nextSpeck - walked) / seg
                    val nx = -(b.y - a.y) / seg; val ny = (b.x - a.x) / seg
                    val h1 = hash(idx * 3 + 1); val h2 = hash(idx * 3 + 2); val h3 = hash(idx * 3 + 3)
                    if (h1 > 0.45f) {
                        val side = if (h2 > 0.5f) 1f else -1f
                        val off = base * (0.55f + 0.55f * h3) * side
                        val r = max(0.35f, base * (0.05f + 0.07f * h3))
                        canvas.drawCircle(a.x + (b.x - a.x) * t + nx * off, a.y + (b.y - a.y) * t + ny * off, r, speckPaint)
                    }
                    idx++
                    nextSpeck += spacing * (0.6f + 0.8f * hash(idx * 7 + 5))
                }
                walked += seg
            }
            canvas.restoreToCount(halo)

            val bodyLayer = canvas.saveLayerAlpha(bounds, total)
            pass(canvas, solid, 1f, 0.10f, 3)
            canvas.restoreToCount(bodyLayer)
            return
        }

        pass(canvas, paint, 1f, 0f, 0)
    }

    private fun hash(n: Int): Float {
        var x = n * 374761393 + 668265263
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return (x and 0xFFFF) / 65535f
    }

    /** Smooth 1-D value noise in 0..1; [distance] and [cell] are in pixels so the pattern is stable along the stroke. */
    private fun smoothNoise(distance: Float, cell: Float, seed: Int): Float {
        val g = distance / cell
        val i = kotlin.math.floor(g).toInt()
        val f = g - i
        val s = f * f * (3f - 2f * f)
        return hash(i + seed * 977) * (1f - s) + hash(i + 1 + seed * 977) * s
    }
}
