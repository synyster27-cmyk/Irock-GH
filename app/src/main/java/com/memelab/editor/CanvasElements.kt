package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** Rendering quality shared by layer bitmap drawing during transform previews. */
object TransformRenderOptions {
    @Volatile var filterBitmap: Boolean = true
}

/** Base type for independently renderable editor layers. Coordinates are canvas pixels. */
sealed class CanvasElement(
    open var name: String,
    open var visible: Boolean = true,
    open var locked: Boolean = false,
    open var opacity: Float = 1f,
    open var blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    open var fx: LayerFx = LayerFx.NONE,
    open var transform: Matrix = Matrix(),
    open var clipToBelow: Boolean = false,
    open var alphaLocked: Boolean = false,
    open var referenceLayer: Boolean = false,
    val stableId: String = java.util.UUID.randomUUID().toString()
) {
    val repeatTransform: RepeatTransformSettings = RepeatTransformSettings()
    /** Screen tone (replaces the blend mode while set). The baked pattern bitmap is cached here. */
    var screenTone: ScreenTone = ScreenTone.NONE
    internal var toneCache: Bitmap? = null
    internal var toneCacheStamp: String = ""
    protected fun toneSource(src: Bitmap): Bitmap = if (screenTone == ScreenTone.NONE) src else ScreenToneRenderer.bake(this, src)
    abstract fun draw(canvas: Canvas, paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG))
}

/** Per-layer repeat-transform preview settings. Phase is expressed as a percentage of one tile. */
data class RepeatTransformSettings(
    var mode: String = "Off", var repeatX: Boolean = false, var repeatY: Boolean = false,
    var phaseX: Int = 0, var phaseY: Int = 0
)

private fun drawRepeatedBitmap(canvas: Canvas, bitmap: Bitmap, dst: RectF, transform: Matrix, paint: Paint, settings: RepeatTransformSettings) {
    val save = canvas.save(); canvas.concat(transform)
    val w = dst.width().coerceAtLeast(1f); val h = dst.height().coerceAtLeast(1f)
    val dx = w * settings.phaseX.coerceIn(-100, 100) / 100f
    val dy = h * settings.phaseY.coerceIn(-100, 100) / 100f
    val xs = when { settings.mode == "Off" || !settings.repeatX -> listOf(0f); settings.mode == "Inner" -> listOf(0f, w); else -> listOf(-w, 0f, w) }
    val ys = when { settings.mode == "Off" || !settings.repeatY -> listOf(0f); settings.mode == "Inner" -> listOf(0f, h); else -> listOf(-h, 0f, h) }
    // Inner repeats toward positive X/Y; Horizon repeats horizontally; Full repeats in all directions.
    for (oy in ys) for (ox in xs) {
        val tile = RectF(dst).apply { offset(ox + dx, oy + dy) }
        canvas.drawBitmap(bitmap, null, tile, paint)
    }
    canvas.restoreToCount(save)
}

/** Raster paint layer. Owns its bitmap; callers should recycle it when permanently removed. */
class PaintLayer(
    override var name: String = "Paint layer",
    var bitmap: Bitmap,
    override var visible: Boolean = true,
    override var locked: Boolean = false,
    override var opacity: Float = 1f,
    var role: String? = null,
    var clipToBase: Boolean = false,
    override var alphaLocked: Boolean = false,
    override var referenceLayer: Boolean = false,
    stableId: String = java.util.UUID.randomUUID().toString()
) : CanvasElement(name, visible, locked, opacity, referenceLayer = referenceLayer, stableId = stableId) {
    override fun draw(canvas: Canvas, paint: Paint) {
        if (!visible || bitmap.isRecycled) return
        paint.isFilterBitmap = TransformRenderOptions.filterBitmap
        paint.alpha = (opacity.coerceIn(0f, 1f) * 255).toInt()
        blendMode.applyTo(paint)
        paint.colorFilter = layerFxFilter(fx)
        drawRepeatedBitmap(canvas, toneSource(bitmap), RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()), transform, paint, repeatTransform)
        LayerBlendMode.clearFrom(paint); paint.colorFilter = null
    }
}

/** Image layer with movable/scalable destination bounds. */
class ImageLayer(
    override var name: String = "Image layer",
    var bitmap: Bitmap,
    var bounds: RectF = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()),
    override var visible: Boolean = true,
    override var locked: Boolean = false,
    override var opacity: Float = 1f,
    override var alphaLocked: Boolean = false,
    override var referenceLayer: Boolean = false,
    stableId: String = java.util.UUID.randomUUID().toString(),
    /** JSON style/content payload for editable text layers; null for ordinary images. */
    var textData: String? = null
) : CanvasElement(name, visible, locked, opacity, referenceLayer = referenceLayer, stableId = stableId) {
    override fun draw(canvas: Canvas, paint: Paint) {
        if (!visible || bitmap.isRecycled) return
        paint.isFilterBitmap = TransformRenderOptions.filterBitmap
        paint.alpha = (opacity.coerceIn(0f, 1f) * 255).toInt()
        blendMode.applyTo(paint)
        paint.colorFilter = layerFxFilter(fx)
        drawRepeatedBitmap(canvas, toneSource(bitmap), bounds, transform, paint, repeatTransform)
        LayerBlendMode.clearFrom(paint); paint.colorFilter = null
    }
}
