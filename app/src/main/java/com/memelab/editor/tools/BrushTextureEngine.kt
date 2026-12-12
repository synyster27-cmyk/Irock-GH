package com.memelab.editor.tools

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.PointF
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import kotlin.random.Random

/** Applies a repeatable alpha texture to a completed brush-stroke bitmap. */
object BrushTextureEngine {
    val patterns = listOf("Solid", "Paper", "Canvas", "Grain", "Noise", "Crosshatch", "Dots", "Fibers", "Charcoal")

    fun apply(
        stroke: Bitmap,
        pattern: String,
        opacityPct: Int,
        scalePct: Int,
        angleDeg: Int,
        movesWithBrush: Boolean,
        antialias: Boolean,
        inverted: Boolean,
        anchorX: Float,
        anchorY: Float,
        fingerDynamics: Boolean = false,
        material: BrushResponseCurves.Material? = null,
        normalizedSpeed: Float = 0f,
        speedSamples: List<Float> = emptyList(),
        strokePoints: List<PointF> = emptyList(),
        brushWidth: Float = 1f
    ) {
        if (pattern == "Solid" || opacityPct <= 0) return
        val tile = makeTile(pattern, inverted)
        val materialStrength = if (fingerDynamics && material != null)
            BrushResponseCurves.textureStrength(material, normalizedSpeed) else 1f
        val effectiveOpacity = (opacityPct * materialStrength).toInt().coerceIn(0, 100)
        if (effectiveOpacity <= 0) { tile.recycle(); return }
        val matrix = Matrix()
        val scale = (scalePct.coerceIn(10, 400) / 100f).coerceAtLeast(0.1f)
        matrix.setScale(scale, scale)
        matrix.postRotate(angleDeg.toFloat())
        if (movesWithBrush) matrix.postTranslate(-anchorX * scale, -anchorY * scale)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            isAntiAlias = antialias
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        // Blend texture coverage with a solid mask so opacity 0 is untouched and 100 is full texture.
        val mask = Bitmap.createBitmap(tile.width, tile.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(tile.width * tile.height)
        tile.getPixels(pixels, 0, tile.width, 0, 0, tile.width, tile.height)
        for (i in pixels.indices) {
            val textureAlpha = Color.alpha(pixels[i])
            val mixed = 255 - ((255 - textureAlpha) * effectiveOpacity / 100)
            pixels[i] = Color.argb(mixed, 255, 255, 255)
        }
        mask.setPixels(pixels, 0, mask.width, 0, 0, mask.width, mask.height)
        val maskShader = BitmapShader(mask, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        maskShader.setLocalMatrix(matrix)
        // Build a quarter-resolution speed field along the actual finger path. This keeps
        // memory bounded on large canvases while allowing grain strength to change locally.
        val speedField = if (fingerDynamics && material != null && speedSamples.size >= 2 && strokePoints.size >= 2) {
            makeSpeedField(stroke.width, stroke.height, strokePoints, speedSamples, brushWidth, material)
        } else null
        val speedShader = speedField?.let {
            BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { setScale(4f, 4f) })
            }
        }
        paint.shader = if (speedShader != null) ComposeShader(maskShader, speedShader, PorterDuff.Mode.MULTIPLY) else maskShader
        Canvas(stroke).drawRect(0f, 0f, stroke.width.toFloat(), stroke.height.toFloat(), paint)
        paint.xfermode = null
        speedField?.recycle()
        mask.recycle(); tile.recycle()
    }

    /**
     * Creates a compact local grain-strength map from the stroke's recorded finger speeds.
     * A white value preserves texture; darker values soften it on faster segments.
     */
    private fun makeSpeedField(
        width: Int,
        height: Int,
        points: List<PointF>,
        speeds: List<Float>,
        brushWidth: Float,
        material: BrushResponseCurves.Material
    ): Bitmap {
        val divisor = 4
        val fieldWidth = ((width + divisor - 1) / divisor).coerceAtLeast(1)
        val fieldHeight = ((height + divisor - 1) / divisor).coerceAtLeast(1)
        val field = Bitmap.createBitmap(fieldWidth, fieldHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(field)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val count = minOf(points.size, speeds.size)
        for (i in 1 until count) {
            val strength = BrushResponseCurves.textureStrength(material, speeds[i].coerceIn(0f, 1f))
            // Keep neutral/slow segments intact; attenuate only locally weaker fast responses.
            val factor = strength.coerceIn(0.65f, 1f)
            val gray = (factor * 255f).toInt().coerceIn(0, 255)
            paint.color = Color.rgb(gray, gray, gray)
            paint.strokeWidth = (brushWidth / divisor).coerceAtLeast(1f)
            val a = points[i - 1]; val b = points[i]
            canvas.drawLine(a.x / divisor, a.y / divisor, b.x / divisor, b.y / divisor, paint)
        }
        return field
    }

    private fun makeTile(pattern: String, inverted: Boolean): Bitmap {
        val size = if (pattern == "Charcoal") 128 else 64
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }
        canvas.drawColor(Color.WHITE)
        when (pattern) {
            "Paper" -> {
                val r = Random(117)
                repeat(420) { val x=r.nextFloat()*size; val y=r.nextFloat()*size; val a=30+r.nextInt(100); p.alpha=a; canvas.drawCircle(x,y,0.35f+r.nextFloat()*0.7f,p) }
            }
            "Canvas" -> {
                p.alpha=95; p.strokeWidth=1f
                for (i in 0 until size step 4) { canvas.drawLine(i.toFloat(),0f,i.toFloat(),size.toFloat(),p); canvas.drawLine(0f,i.toFloat(),size.toFloat(),i.toFloat(),p) }
            }
            "Grain" -> {
                val r=Random(221); repeat(900) { p.alpha=80+r.nextInt(176); canvas.drawCircle(r.nextFloat()*size,r.nextFloat()*size,0.4f+r.nextFloat()*1.1f,p) }
            }
            "Noise" -> {
                val r=Random(991); val px=IntArray(size*size) { val v=80+r.nextInt(176); Color.rgb(v,v,v) }; bitmap.setPixels(px,0,size,0,0,size,size)
            }
            "Charcoal" -> {
                // Soft, clumpy, seamlessly tiling grain (ibis-style charcoal): blurred multi-scale value noise plus fine tooth,
                // pushed through a smoothstep so there are real gaps in the pigment instead of uniform per-pixel static.
                val coarse = valueNoise(size, 8, 1); val mid = valueNoise(size, 16, 2); val fine = valueNoise(size, 32, 3)
                val r = Random(4)
                val n = FloatArray(size * size) { 0.10f * coarse[it] + 0.25f * mid[it] + 0.30f * fine[it] + 0.35f * r.nextFloat() }
                var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
                for (v in n) { if (v < lo) lo = v; if (v > hi) hi = v }
                val px = IntArray(size * size) {
                    val t = ((((n[it] - lo) / (hi - lo)) - 0.28f) / (0.72f - 0.28f)).coerceIn(0f, 1f)
                    val g = (t * t * (3f - 2f * t) * 255f).toInt()
                    Color.rgb(g, g, g)
                }
                bitmap.setPixels(px, 0, size, 0, 0, size, size)
            }
            "Crosshatch" -> {
                p.alpha=155; p.style=Paint.Style.STROKE; p.strokeWidth=1.4f
                for (i in -size..size step 8) { canvas.drawLine(i.toFloat(),0f,(i+size).toFloat(),size.toFloat(),p); canvas.drawLine(i.toFloat(),size.toFloat(),(i+size).toFloat(),0f,p) }
            }
            "Dots" -> {
                p.alpha=190
                for (y in 4 until size step 8) for (x in 4 until size step 8) canvas.drawCircle(x.toFloat(),y.toFloat(),1.7f,p)
            }
            "Fibers" -> {
                val r=Random(71); p.style=Paint.Style.STROKE; p.strokeWidth=0.8f
                repeat(130) { p.alpha=45+r.nextInt(150); val x=r.nextFloat()*size; val y=r.nextFloat()*size; canvas.drawLine(x,y,x+(r.nextFloat()-0.5f)*5f,y+2f+r.nextFloat()*9f,p) }
            }
        }
        val pixels=IntArray(size*size); bitmap.getPixels(pixels,0,size,0,0,size,size)
        for (i in pixels.indices) { val a=(Color.red(pixels[i])*30+Color.green(pixels[i])*59+Color.blue(pixels[i])*11)/100; val out=if(inverted) 255-a else a; pixels[i]=Color.argb(out,255,255,255) }
        bitmap.setPixels(pixels,0,size,0,0,size,size)
        return bitmap
    }

    /** Seamlessly tiling value noise in 0..1: [cells] x [cells] random lattice, smoothstep-interpolated with wrap-around. */
    private fun valueNoise(size: Int, cells: Int, seed: Int): FloatArray {
        val r = Random(seed)
        val grid = FloatArray(cells * cells) { r.nextFloat() }
        val out = FloatArray(size * size)
        for (y in 0 until size) {
            val fy0 = y.toFloat() / size * cells; val y0 = fy0.toInt(); var ty = fy0 - y0; ty = ty * ty * (3f - 2f * ty)
            for (x in 0 until size) {
                val fx0 = x.toFloat() / size * cells; val x0 = fx0.toInt(); var tx = fx0 - x0; tx = tx * tx * (3f - 2f * tx)
                val xa = x0 % cells; val xb = (x0 + 1) % cells; val ya = y0 % cells; val yb = (y0 + 1) % cells
                val top = grid[ya * cells + xa] * (1f - tx) + grid[ya * cells + xb] * tx
                val bot = grid[yb * cells + xa] * (1f - tx) + grid[yb * cells + xb] * tx
                out[y * size + x] = top * (1f - ty) + bot * ty
            }
        }
        return out
    }
}
