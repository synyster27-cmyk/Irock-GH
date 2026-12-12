package com.memelab.editor.tools

import android.graphics.BlurMaskFilter
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathDashPathEffect
import android.graphics.DiscretePathEffect
import android.graphics.DashPathEffect
import com.memelab.editor.BrushStyle

object BrushTool {

    data class StrokeAppearance(
        val alpha: Int,
        val blurRadius: Float
    )

    fun configure(
        paint: Paint,
        style: BrushStyle,
        color: Int,
        baseWidth: Float,
        eraser: Boolean,
        eraserOpacity: Int = 100,
        eraserHardness: Int = 100,
        brushOpacity: Int = 100,
        brushHardness: Int = 85,
        eraserShape: String = "Round",
        particleDensityPct: Int = 100,
        blurShape: String = "Normal",
        blurDegree: Int = 0
    ): StrokeAppearance {

        paint.reset()
        paint.isAntiAlias = true
        paint.isDither = true
        paint.strokeCap = if (eraser && eraserShape.equals("Square", true)) Paint.Cap.SQUARE else Paint.Cap.ROUND
        paint.strokeJoin = if (eraser && eraserShape.equals("Square", true)) Paint.Join.MITER else Paint.Join.ROUND
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = baseWidth.coerceAtLeast(1f)
        paint.xfermode = null

        if (eraser) {
            val alpha = (eraserOpacity.coerceIn(0, 100) * 255) / 100
            val softness = 100 - eraserHardness.coerceIn(0, 100)
            val blur = baseWidth * softness / 100f * 0.5f

            paint.color = Color.WHITE
            paint.alpha = alpha

            paint.maskFilter = if (blur > 0.5f) {
                BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            } else {
                null
            }

            return StrokeAppearance(alpha, blur)
        }

        var alpha: Int
        var blur: Float

        when (style) {
            BrushStyle.PEN -> { alpha = 255; blur = 0f }
            // Line-art pen: fully hard, fixed width, never softened by the Hardness slider (see the blur rule below).
            BrushStyle.PRO_PEN -> { alpha = 255; blur = 0f }
            // Marker ink is deposited by MarkerEngine at commit; retain a light, fast live preview.
            BrushStyle.MARKER -> { alpha = 145; blur = baseWidth * 0.04f; paint.strokeWidth = baseWidth * 1.06f }
            BrushStyle.AIRBRUSH, BrushStyle.SOFT -> { alpha = 110; blur = baseWidth * (if (style == BrushStyle.AIRBRUSH) 0.65f else 0.35f); paint.strokeWidth = baseWidth * 1.4f }
            BrushStyle.PENCIL -> { alpha = 185; blur = 0f; paint.strokeWidth = baseWidth * 0.78f }
            // Colored Pencil: the committed stroke is deposited by PigmentEngine; this is its lightweight live preview.
            BrushStyle.COLORED_PENCIL -> { alpha = 175; blur = 0f; paint.strokeWidth = baseWidth * 0.82f }
            BrushStyle.NEON -> { alpha = 230; blur = baseWidth * 0.42f; paint.strokeWidth = baseWidth * 1.15f }
            // Soft pencil (6B-style graphite): wider and softer than Pencil, lighter per pass so shading builds up; paper-tooth texture is its default.
            BrushStyle.SOFT_PENCIL -> { alpha = 150; blur = baseWidth * 0.05f; paint.strokeWidth = baseWidth * 1.25f; paint.pathEffect = DiscretePathEffect((baseWidth * 0.22f).coerceAtLeast(1.5f), (baseWidth * 0.04f).coerceAtLeast(0.5f)) }
            // Charcoal (ibis-style): about the nominal size, feathered edge, a ragged outline; the "Charcoal" texture (its default)
            // carves the soft clumpy grain. Previously 1.45x wide with a hard edge and per-pixel static.
            BrushStyle.CHARCOAL -> { alpha = 190; blur = baseWidth * 0.12f; paint.strokeWidth = baseWidth * 1.0f; paint.pathEffect = DiscretePathEffect((baseWidth * 0.30f).coerceAtLeast(2f), (baseWidth * 0.06f).coerceAtLeast(0.8f)) }
            BrushStyle.OIL_PAINT -> { alpha = 245; blur = 0f; paint.strokeWidth = baseWidth * 1.22f; paint.strokeCap = Paint.Cap.ROUND }
            BrushStyle.ACRYLIC -> { alpha = 255; blur = 0f; paint.strokeWidth = baseWidth * 1.12f; paint.strokeCap = Paint.Cap.ROUND }
            BrushStyle.GOUACHE -> { alpha = 245; blur = 0f; paint.strokeWidth = baseWidth * 1.08f; paint.strokeCap = Paint.Cap.ROUND }
            BrushStyle.FLAT_BRUSH -> { alpha = 245; blur = 0f; paint.strokeWidth = baseWidth * 1.45f; paint.strokeCap = Paint.Cap.SQUARE }
            BrushStyle.DRY_BRUSH -> { alpha = 190; blur = 0f; paint.strokeWidth = baseWidth * 1.05f; paint.pathEffect = DiscretePathEffect((baseWidth * 0.24f).coerceAtLeast(1.5f), (baseWidth * 0.10f).coerceAtLeast(0.7f)) }
            BrushStyle.CHALK -> { alpha = 175; blur = 0f; paint.strokeWidth = baseWidth * 1.05f }
            BrushStyle.CALLIGRAPHY -> { alpha = 235; blur = 0f; paint.strokeWidth = baseWidth * 1.65f; paint.strokeCap = Paint.Cap.SQUARE }
            BrushStyle.GRAIN -> { alpha = 205; blur = 0f; paint.strokeWidth = baseWidth * 1.15f; paint.pathEffect = DiscretePathEffect((baseWidth * 0.55f).coerceAtLeast(2f), (baseWidth * 0.12f).coerceAtLeast(1f)) }
            BrushStyle.DOTS -> { alpha = 245; blur = 0f; paint.strokeWidth = (baseWidth * 0.42f).coerceAtLeast(2f); paint.pathEffect = DashPathEffect(floatArrayOf(1f, (baseWidth * 1.25f).coerceAtLeast(3f)), 0f) }
            BrushStyle.PARTICLES -> {
                alpha = 225; blur = 0f
                val particle = Path().apply { addCircle(0f, 0f, (baseWidth * 0.22f).coerceAtLeast(1.5f), Path.Direction.CW) }
                paint.strokeWidth = baseWidth
                val interval = baseWidth * 0.8f * (100f / particleDensityPct.coerceIn(10, 300))
                paint.pathEffect = PathDashPathEffect(particle, interval.coerceAtLeast(1f), 0f, PathDashPathEffect.Style.ROTATE)
            }
            BrushStyle.TRIANGLE_STAMP -> {
                alpha = 235; blur = 0f
                val stamp = Path().apply { moveTo(0f, -baseWidth * 0.32f); lineTo(baseWidth * 0.3f, baseWidth * 0.28f); lineTo(-baseWidth * 0.3f, baseWidth * 0.28f); close() }
                val interval = baseWidth * 1.15f * (100f / particleDensityPct.coerceIn(10, 300))
                paint.pathEffect = PathDashPathEffect(stamp, interval.coerceAtLeast(1f), 0f, PathDashPathEffect.Style.ROTATE)
            }
            BrushStyle.ROUGH -> { alpha = 190; blur = 0f; paint.strokeWidth = baseWidth * 1.08f; paint.pathEffect = DiscretePathEffect((baseWidth * 0.9f).coerceAtLeast(3f), (baseWidth * 0.28f).coerceAtLeast(1.5f)) }
            BrushStyle.DIP_PEN -> { alpha = 255; blur = 0f; paint.strokeWidth = baseWidth * 0.9f; paint.strokeCap = Paint.Cap.SQUARE }
            BrushStyle.G_PEN -> { alpha = 255; blur = 0f; paint.strokeWidth = baseWidth * 1.12f; paint.strokeCap = Paint.Cap.ROUND }
            BrushStyle.MAPPING_PEN -> { alpha = 255; blur = 0f; paint.strokeWidth = baseWidth * 0.48f; paint.strokeCap = Paint.Cap.ROUND }
            BrushStyle.SOFT_MAPPING_PEN_BLEED -> { alpha = 255; blur = 0f; paint.strokeWidth = baseWidth * 0.55f; paint.strokeCap = Paint.Cap.ROUND }
            BrushStyle.TECHNICAL_PEN -> { alpha = 255; blur = 0f; paint.strokeWidth = baseWidth * 0.72f; paint.strokeCap = Paint.Cap.BUTT; paint.strokeJoin = Paint.Join.MITER }
            BrushStyle.FELT_TIP -> { alpha = 225; blur = 0f; paint.strokeWidth = baseWidth * 1.25f; paint.strokeCap = Paint.Cap.SQUARE }
            BrushStyle.BRUSH_PEN -> { alpha = 245; blur = 0f; paint.strokeWidth = baseWidth * 1.55f; paint.strokeCap = Paint.Cap.ROUND }
            BrushStyle.REALISTIC_INK -> { alpha = 235; blur = 0f; paint.strokeWidth = baseWidth * 1.08f; paint.pathEffect = DiscretePathEffect((baseWidth * 0.22f).coerceAtLeast(1.5f), (baseWidth * 0.045f).coerceAtLeast(0.5f)) }
            BrushStyle.MONOLINE -> { alpha = 255; blur = 0f; paint.strokeWidth = baseWidth; paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND }
            BrushStyle.WATERCOLOR -> { alpha = 105; blur = baseWidth * 0.22f; paint.strokeWidth = baseWidth * 1.55f }
            BrushStyle.SPLATTER -> { alpha = 215; blur = 0f; paint.strokeWidth = baseWidth * 0.8f; paint.pathEffect = DiscretePathEffect((baseWidth * 1.2f).coerceAtLeast(3f), (baseWidth * 0.65f).coerceAtLeast(2f)) }
            // Sliced Line: geometry is drawn by SlicedLineEngine at commit; these values drive the live path preview only.
            BrushStyle.SLICED_LINE -> { alpha = 255; blur = 0f; paint.strokeWidth = baseWidth * 0.55f }
            // Sketch / Coarse Pencil: grain is built by PencilEngine at commit; these drive the live preview only (thin line).
            BrushStyle.SKETCH_PENCIL -> { alpha = 255; blur = 0f; paint.strokeWidth = baseWidth * 0.5f }
            BrushStyle.COARSE_PENCIL -> { alpha = 255; blur = 0f; paint.strokeWidth = baseWidth * 0.5f }
            // Vintage Tilt Mesh: a soft, dense stippled mesh rather than a plain solid stroke.
            BrushStyle.VINTAGE_TILT_MESH -> {
                alpha = 205; blur = baseWidth * 0.10f
                paint.strokeWidth = baseWidth * 1.05f
                val mesh = Path().apply {
                    addCircle(-baseWidth * .22f, -baseWidth * .10f, baseWidth * .075f, Path.Direction.CW)
                    addCircle(baseWidth * .04f, -baseWidth * .24f, baseWidth * .085f, Path.Direction.CW)
                    addCircle(baseWidth * .27f, -baseWidth * .03f, baseWidth * .07f, Path.Direction.CW)
                    addCircle(-baseWidth * .08f, baseWidth * .20f, baseWidth * .09f, Path.Direction.CW)
                    addCircle(baseWidth * .20f, baseWidth * .22f, baseWidth * .065f, Path.Direction.CW)
                }
                paint.pathEffect = PathDashPathEffect(mesh, (baseWidth * .42f).coerceAtLeast(2f), 0f, PathDashPathEffect.Style.TRANSLATE)
            }
            // Blurring Marker: broad translucent marker with a deliberately feathered edge.
            // Blurring Marker uses the same deposition path with a wider, softer ink footprint.
            BrushStyle.BLURRING_MARKER -> { alpha = 165; blur = baseWidth * 0.12f; paint.strokeWidth = baseWidth * 1.12f }
            BrushStyle.PIXEL_BRUSH -> { alpha = 255; blur = 0f; paint.isAntiAlias = false; paint.strokeWidth = baseWidth.coerceAtLeast(1f); paint.strokeCap = Paint.Cap.SQUARE; paint.strokeJoin = Paint.Join.MITER }
        }

        paint.color = color
        paint.alpha = (alpha * brushOpacity.coerceIn(0, 100)) / 100
        val softness = (100 - brushHardness.coerceIn(0, 100)) / 100f
        if (style != BrushStyle.AIRBRUSH && style != BrushStyle.SOFT && style != BrushStyle.PRO_PEN && softness > 0.15f) {
            blur = maxOf(blur, baseWidth * softness * 0.25f)
        }
        if (blurShape != "Off" && blurDegree > 0) blur = maxOf(blur, baseWidth * (blurDegree.coerceIn(0, 100) / 100f) * 0.5f)
        val blurMode = when (blurShape) {
            "Solid" -> BlurMaskFilter.Blur.SOLID
            "Outer" -> BlurMaskFilter.Blur.OUTER
            "Inner" -> BlurMaskFilter.Blur.INNER
            else -> BlurMaskFilter.Blur.NORMAL
        }
        paint.maskFilter = if (blur > 0.5f) {
            BlurMaskFilter(blur, if (blurShape == "Off") BlurMaskFilter.Blur.NORMAL else blurMode)
        } else {
            null
        }

        return StrokeAppearance(alpha, blur)
    }
}