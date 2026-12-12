package com.memelab.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import java.io.File
import java.io.InputStream
import kotlin.math.hypot
import kotlin.math.max

/**
 * One entry in the material browser. It is either a procedural preset (zero storage) or an image tile that
 * lives in `assets/materials/<Folder>/` (bundled) or `files/materials/<Folder>/` (added on the device).
 */
class MaterialItem(
    val id: String,
    val title: String,
    val group: String,
    val defaultAngle: Float,
    val preset: MaterialPreset?,
    private val assetPath: String?,
    private val filePath: String?,
    /** Non-null for neon stickers: a single object (not a repeating tile), drawn in code. */
    val sticker: NeonStickerSpec? = null
) {
    val isSticker: Boolean get() = sticker != null

    private fun open(context: Context): InputStream? = when {
        assetPath != null -> context.assets.open(assetPath)
        filePath != null -> File(filePath).inputStream()
        else -> null
    }

    /** Starting tile size for the Scale slider (image tiles open near their native size). */
    fun defaultTile(context: Context): Int {
        if (sticker != null) return 100
        if (preset != null) return preset.defaultTile
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { open(context)?.use { BitmapFactory.decodeStream(it, null, o) } }
        return max(o.outWidth, o.outHeight).takeIf { it > 0 }?.coerceIn(32, 256) ?: 64
    }

    /** Tile size used for browser thumbnails: big-tile presets (clouds) preview at a size that shows the whole look. */
    fun thumbTile(): Int = if (sticker != null) 100 else preset?.thumbTile ?: 48

    /** Fills a `w` x `h` bitmap with this material. `decodeMax` caps how large an image tile is decoded (thumbnails stay cheap). */
    fun render(context: Context, w: Int, h: Int, tile: Int, rotation: Float, opacity: Int, decodeMax: Int = 1024): Bitmap {
        if (sticker != null) return NeonStickerGenerator.renderCentered(sticker, w, h, minOf(w, h) * 0.9f * (tile / 100f), rotation, opacity)
        if (preset != null) return MaterialGenerator.generate(preset, w, h, tile, rotation, opacity)
        val out = Bitmap.createBitmap(w.coerceIn(1, 8192), h.coerceIn(1, 8192), Bitmap.Config.ARGB_8888)
        val src = decode(context, decodeMax) ?: return out
        val side = max(src.width, src.height).toFloat()
        val scale = tile.coerceIn(8, 1024) / side
        val shader = BitmapShader(src, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        shader.setLocalMatrix(Matrix().apply { setScale(scale, scale) })
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            alpha = opacity.coerceIn(0, 100) * 255 / 100
            isFilterBitmap = scale < 1f || side > 96f   // keep pixel-art tiles crisp when enlarged
        }
        val c = Canvas(out)
        c.rotate(rotation, out.width / 2f, out.height / 2f)
        val half = hypot(out.width.toDouble(), out.height.toDouble()).toFloat() / 2f + tile
        c.drawRect(out.width / 2f - half, out.height / 2f - half, out.width / 2f + half, out.height / 2f + half, paint)
        return out
    }

    private fun decode(context: Context, decodeMax: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open(context)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= decodeMax) sample *= 2
        open(context)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
    }.getOrNull()
}

object MaterialCatalog {
    private val imageExt = setOf("png", "webp", "jpg", "jpeg")

    /**
     * Folder order: built-in procedural folders first, then bundled image folders, then folders added on the device.
     * To add a pack, drop its PNG/WebP files into `app/src/main/assets/materials/<Folder Name>/`. No code changes needed.
     */
    fun load(context: Context): List<MaterialItem> {
        val items = ArrayList<MaterialItem>()
        MaterialPreset.values().forEach { items += MaterialItem(it.name, it.title, it.group, it.defaultAngle, it, null, null) }
        listOf(false to "Neon Stickers (Outline)", true to "Neon Stickers (Filled)").forEach { (filled, group) ->
            NeonShape.values().forEach { shape ->
                NeonStickerGenerator.palette.forEachIndexed { i, color ->
                    val title = "Neon ${shape.title} ${if (filled) "02" else "01"}${'a' + i}"
                    items += MaterialItem("neon:${shape.name}:${if (filled) "f" else "o"}:$i", title, group, 0f, null, null, null, NeonStickerSpec(shape, filled, color))
                }
            }
        }
        runCatching {
            context.assets.list("materials")?.sorted()?.forEach { folder ->
                context.assets.list("materials/$folder")?.sorted()?.filter { isImage(it) }?.forEach { file ->
                    items += MaterialItem("asset:$folder/$file", pretty(file.substringBeforeLast('.')), pretty(folder), 0f, null, "materials/$folder/$file", null)
                }
            }
        }
        runCatching {
            File(context.filesDir, "materials").listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }?.forEach { dir ->
                dir.listFiles()?.filter { isImage(it.name) }?.sortedBy { it.name }?.forEach { f ->
                    items += MaterialItem("user:${dir.name}/${f.name}", pretty(f.nameWithoutExtension), pretty(dir.name), 0f, null, null, f.absolutePath)
                }
            }
        }
        return items
    }

    private fun isImage(name: String) = name.substringAfterLast('.', "").lowercase() in imageExt
    private fun pretty(raw: String) = raw.replace('_', ' ').replace('-', ' ').trim().replaceFirstChar { it.uppercase() }
}
