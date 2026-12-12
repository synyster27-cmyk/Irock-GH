package com.memelab.editor

import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.RectF
import kotlin.math.max

/**
 * Stage 15F: framework-neutral advanced transform control state.
 * Values are document/canvas units unless explicitly degrees or percentages.
 * UI owns widgets; the host converts this state into its preview matrix and history transaction.
 */
class AdvancedTransformControls(bounds: RectF) {
    data class Snapshot(
        val pivotX: Float, val pivotY: Float,
        val offsetX: Float, val offsetY: Float,
        val width: Float, val height: Float,
        val rotationDeg: Float, val skewXDeg: Float, val skewYDeg: Float,
        val flipX: Boolean, val flipY: Boolean, val keepAspect: Boolean
    )

    private val original = RectF(bounds)
    var pivotX: Float = bounds.centerX(); private set
    var pivotY: Float = bounds.centerY(); private set
    var offsetX: Float = 0f; private set
    var offsetY: Float = 0f; private set
    var width: Float = max(1f, bounds.width()); private set
    var height: Float = max(1f, bounds.height()); private set
    var rotationDeg: Float = 0f; private set
    var skewXDeg: Float = 0f; private set
    var skewYDeg: Float = 0f; private set
    var flipX: Boolean = false; private set
    var flipY: Boolean = false; private set
    var keepAspect: Boolean = false

    val aspectRatio: Float get() = original.width() / original.height().coerceAtLeast(0.001f)

    fun setPosition(x: Float, y: Float) { offsetX = x; offsetY = y }
    fun setSize(newWidth: Float, newHeight: Float) {
        width = newWidth.coerceAtLeast(1f)
        height = (if (keepAspect) width / aspectRatio.coerceAtLeast(0.001f) else newHeight).coerceAtLeast(1f)
    }
    fun setWidth(newWidth: Float) { setSize(newWidth, if (keepAspect) newWidth / aspectRatio.coerceAtLeast(0.001f) else height) }
    fun setHeight(newHeight: Float) { setSize(if (keepAspect) newHeight * aspectRatio else width, newHeight) }
    fun setRotation(degrees: Float) { rotationDeg = normalize(degrees) }
    fun setSkew(xDegrees: Float, yDegrees: Float) {
        skewXDeg = xDegrees.coerceIn(-80f, 80f); skewYDeg = yDegrees.coerceIn(-80f, 80f)
    }
    fun setPivot(x: Float, y: Float) { pivotX = x; pivotY = y }
    fun toggleFlipX() { flipX = !flipX }
    fun toggleFlipY() { flipY = !flipY }

    /** Matrix suitable for concatenating onto a layer's original transform. */
    fun buildDeltaMatrix(): Matrix = Matrix().apply {
        val sx = (width / original.width().coerceAtLeast(0.001f)) * if (flipX) -1f else 1f
        val sy = (height / original.height().coerceAtLeast(0.001f)) * if (flipY) -1f else 1f
        postTranslate(-pivotX, -pivotY)
        postScale(sx, sy)
        postSkew(kotlin.math.tan(Math.toRadians(skewXDeg.toDouble())).toFloat(), kotlin.math.tan(Math.toRadians(skewYDeg.toDouble())).toFloat())
        postRotate(rotationDeg)
        postTranslate(pivotX + offsetX, pivotY + offsetY)
    }

    fun snapshot() = Snapshot(pivotX,pivotY,offsetX,offsetY,width,height,rotationDeg,skewXDeg,skewYDeg,flipX,flipY,keepAspect)
    fun restore(s: Snapshot) {
        pivotX=s.pivotX; pivotY=s.pivotY; offsetX=s.offsetX; offsetY=s.offsetY
        width=s.width.coerceAtLeast(1f); height=s.height.coerceAtLeast(1f)
        rotationDeg=normalize(s.rotationDeg); skewXDeg=s.skewXDeg.coerceIn(-80f,80f); skewYDeg=s.skewYDeg.coerceIn(-80f,80f)
        flipX=s.flipX; flipY=s.flipY; keepAspect=s.keepAspect
    }
    fun reset() {
        pivotX=original.centerX(); pivotY=original.centerY(); offsetX=0f; offsetY=0f
        width=max(1f,original.width()); height=max(1f,original.height())
        rotationDeg=0f; skewXDeg=0f; skewYDeg=0f; flipX=false; flipY=false; keepAspect=false
    }
    private fun normalize(value: Float): Float { var v=value % 360f; if (v > 180f) v-=360f; if (v <= -180f) v+=360f; return v }
}
