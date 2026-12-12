package com.memelab.editor

import android.graphics.Bitmap

sealed interface CanvasElement {
    var visible: Boolean
    var opacity: Float
    var locked: Boolean
    var blendMode: String
    fun cloneItem(): CanvasElement
}

internal data class ShapeLayerSpec(
    var shape: String,
    var color: Int,
    var sizePercent: Int,
    var opacityPercent: Int,
    var fill: Boolean,
    var strokeWidthPercent: Int = 1
)

internal data class ImageLayer(
    var bitmap: Bitmap,
    var originalBitmap: Bitmap,
    var xRatio: Float,
    var yRatio: Float,
    var userScale: Float = 1.0f,
    var userScaleX: Float = 1.0f,
    var userScaleY: Float = 1.0f,
    var rotationDeg: Float = 0f,
    override var visible: Boolean = true,
    override var opacity: Float = 1.0f,
    var label: String = "Photo",
    override var locked: Boolean = false,
    var shapeSpec: ShapeLayerSpec? = null,
    /** Non-destructive colour filter (PhotoFilters id) and its amount, 0..1. */
    var filterId: String = "none",
    var filterStrength: Float = 1f,
    /** User film-grain amount 0..1, on top of any filter (works with "none" too). */
    var grainAmount: Float = 0f,
    override var blendMode: String = "NORMAL"
) : CanvasElement {
    override fun cloneItem(): CanvasElement {
        val bitmapCopy = bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val originalCopy = if (originalBitmap === bitmap) bitmapCopy
            else originalBitmap.copy(Bitmap.Config.ARGB_8888, true)
        return copy(
            bitmap = bitmapCopy,
            originalBitmap = originalCopy,
            shapeSpec = shapeSpec?.copy()
        )
    }
}

internal data class PaintLayer(
    var bitmap: Bitmap,
    override var visible: Boolean = true,
    override var opacity: Float = 1.0f,
    var label: String = "Draw",
    override var locked: Boolean = false,
    /** True only for an untouched layer created by the Layers panel's Add Layer button. */
    var isEmptyPlaceholder: Boolean = false,
    /** Multiply blend: the layer darkens what is below it (used by the Shading layer). */
    var multiply: Boolean = false,
    /** Clipped to the Base Fill layer: only shows where Base Fill has colour. */
    var clipToBase: Boolean = false,
    /** Auto Layer Setup role (survives renaming): "line_art", "shading", "color_hints" or "base_fill". */
    var role: String? = null,
    override var blendMode: String = "NORMAL"
) : CanvasElement {
    override fun cloneItem(): CanvasElement = copy(
        bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, true)
    )
}

data class CaptionItem(
    var text: String,
    var color: Int,
    var xRatio: Float,
    var yRatio: Float,
    var scale: Float = 1.0f,
    var scaleX: Float = 1.0f,
    var scaleY: Float = 1.0f,
    override var visible: Boolean = true,
    override var opacity: Float = 1.0f,
    var rotationDeg: Float = 0f,
    var label: String = "Text",
    override var locked: Boolean = false,

    var fontFamily: String = "sans-serif-black",
    var fontSizeSp: Float = 30f,
    var bold: Boolean = true,
    var italic: Boolean = false,

    var outlineEnabled: Boolean = true,
    var outlineColor: Int = android.graphics.Color.BLACK,
    var outlineWidth: Float = 0.14f,
    var fillEnabled: Boolean = true,

    // Transparent areas in this bitmap erase the corresponding caption pixels.
    var eraserMask: Bitmap? = null,
    override var blendMode: String = "NORMAL"
) : CanvasElement {

    override fun cloneItem(): CanvasElement = copy(
        eraserMask = eraserMask?.copy(Bitmap.Config.ARGB_8888, true)
    )
}