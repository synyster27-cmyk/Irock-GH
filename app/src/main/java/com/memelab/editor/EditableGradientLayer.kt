package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** Serializable procedural recipe for a gradient layer. The layer bitmap is a disposable render cache;
 * this document remains the editable source of truth and is stored in the AVA project settings. */
data class EditableGradientLayer(
    val name: String = "Gradient Layer",
    val colors: List<Int>,
    val stopPositions: List<Float> = emptyList(),
    val layerId: String = "",
    val type: ProfessionalFillEngine.GradientType = ProfessionalFillEngine.GradientType.LINEAR,
    val angleDegrees: Float = 0f,
    val centerX: Float = .5f,
    val centerY: Float = .5f,
    val radius: Float = .5f,
    val opacity: Int = 100,
    val reverse: Boolean = false,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
    val selectionCoverage: ByteArray? = null
) {
    fun normalized(): EditableGradientLayer {
        val safeColors = colors.take(16).ifEmpty { listOf(Color.BLACK, Color.WHITE) }
        val positions = if (stopPositions.size == safeColors.size && stopPositions.zipWithNext().all { it.first <= it.second })
            stopPositions.map { it.coerceIn(0f, 1f) }
        else safeColors.indices.map { it.toFloat() / (safeColors.size - 1).coerceAtLeast(1) }
        return copy(colors = safeColors, stopPositions = positions,
        angleDegrees = ((angleDegrees % 360f) + 360f) % 360f,
        centerX = centerX.coerceIn(-1f, 2f), centerY = centerY.coerceIn(-1f, 2f),
        radius = radius.coerceIn(.01f, 1.5f), opacity = opacity.coerceIn(0,100),
        scale = scale.coerceIn(.05f, 20f), rotationDegrees = ((rotationDegrees % 360f) + 360f) % 360f)
    }

    fun render(width: Int, height: Int): Bitmap {
        require(width > 0 && height > 0)
        val d = normalized()
        val base = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        base.eraseColor(Color.WHITE)
        val spec = ProfessionalFillEngine.GradientSpec(colors = d.colors,
            type = d.type, positions = d.stopPositions, angleDegrees = d.angleDegrees + d.rotationDegrees,
            centerX = d.centerX + d.offsetX, centerY = d.centerY + d.offsetY,
            radius = d.radius, opacity = 100, reverse = d.reverse, scale = d.scale)
        val rendered = ProfessionalFillEngine.renderGradient(base, spec)
        base.recycle()
        val pixels = IntArray(width * height)
        rendered.getPixels(pixels, 0, width, 0, 0, width, height)
        rendered.recycle()
        val mask = d.selectionCoverage
        require(mask == null || mask.size == pixels.size) { "Selection coverage dimensions do not match gradient layer" }
        for (i in pixels.indices) {
            val coverage = (mask?.get(i)?.toInt()?.and(255) ?: 255) / 255f
            val alpha = (d.opacity * 2.55f * coverage).roundToInt().coerceIn(0,255)
            pixels[i] = (pixels[i] and 0x00FFFFFF) or (alpha shl 24)
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { it.setPixels(pixels,0,width,0,0,width,height) }
    }

    fun toJson(): JSONObject = JSONObject().put("name", name).put("layerId", layerId).put("colors", JSONArray(colors.map { String.format("#%08X", it) }))
        .put("stopPositions", JSONArray(normalized().stopPositions.map { it.toDouble() })).put("type", type.name).put("angle", angleDegrees.toDouble()).put("centerX", centerX.toDouble())
        .put("centerY", centerY.toDouble()).put("radius", radius.toDouble()).put("opacity", opacity)
        .put("reverse", reverse).put("offsetX", offsetX.toDouble()).put("offsetY", offsetY.toDouble())
        .put("scale", scale.toDouble()).put("rotation", rotationDegrees.toDouble())

    companion object {
        fun fromJson(json: JSONObject): EditableGradientLayer {
            val colorsJson = json.optJSONArray("colors") ?: JSONArray()
            val colors = (0 until colorsJson.length()).mapNotNull { i ->
                runCatching { Color.parseColor(colorsJson.getString(i)) }.getOrNull()
            }
            val positionJson = json.optJSONArray("stopPositions")
            val positions = if (positionJson == null) emptyList() else (0 until positionJson.length()).map { positionJson.optDouble(it, 0.0).toFloat() }
            return EditableGradientLayer(name = json.optString("name", "Gradient Layer"), colors = colors, stopPositions = positions, layerId = json.optString("layerId", ""),
                type = runCatching { ProfessionalFillEngine.GradientType.valueOf(json.optString("type", "LINEAR")) }.getOrDefault(ProfessionalFillEngine.GradientType.LINEAR),
                angleDegrees = json.optDouble("angle", 0.0).toFloat(), centerX = json.optDouble("centerX", .5).toFloat(),
                centerY = json.optDouble("centerY", .5).toFloat(), radius = json.optDouble("radius", .5).toFloat(),
                opacity = json.optInt("opacity", 100), reverse = json.optBoolean("reverse", false),
                offsetX = json.optDouble("offsetX", 0.0).toFloat(), offsetY = json.optDouble("offsetY", 0.0).toFloat(),
                scale = json.optDouble("scale", 1.0).toFloat(), rotationDegrees = json.optDouble("rotation", 0.0).toFloat()).normalized()
        }
    }
}

/** Applies a flood-region mask with soft coverage at antialiased edges. */
object AdvancedBucketFill {
    data class Settings(val tolerance: Int = 20, val contiguous: Boolean = true, val gapCloseRadius: Int = 0,
                        val opacity: Int = 100, val antialias: Boolean = true, val compareAlpha: Boolean = false)

    fun apply(source: Bitmap, seedX: Int, seedY: Int, color: Int, settings: Settings = Settings()): Bitmap {
        val w = source.width; val h = source.height
        val pixels = IntArray(w*h); source.getPixels(pixels,0,w,0,0,w,h)
        val region = ProfessionalFillEngine.floodRegion(pixels,w,h,seedX,seedY,settings.tolerance,
            settings.contiguous,settings.gapCloseRadius,settings.compareAlpha)
        val out = pixels.copyOf()
        for (i in out.indices) {
            val raw = region.coverage[i].toInt() and 255
            if (raw == 0) continue
            val coverage = if (settings.antialias) raw / 255f else 1f
            val a = (settings.opacity.coerceIn(0,100) / 100f) * coverage
            val old = pixels[i]
            val alpha = Color.alpha(old)
            fun mix(x:Int,y:Int) = (x + (y-x)*a).toInt().coerceIn(0,255)
            out[i] = Color.argb(alpha,mix(Color.red(old),Color.red(color)),mix(Color.green(old),Color.green(color)),mix(Color.blue(old),Color.blue(color)))
        }
        return Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also { it.setPixels(out,0,w,0,0,w,h) }
    }
}
