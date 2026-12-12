package com.memelab.editor

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.os.Build
import android.provider.MediaStore
import java.io.IOException

/** Saves a rendered editor bitmap to the user's Pictures/AVA collection. */
object ExportManager {
    @Throws(IOException::class)
    fun exportPng(context: Context, bitmap: Bitmap, displayName: String = "Ava-${System.currentTimeMillis()}.png"): android.net.Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, if (displayName.endsWith(".png", true)) displayName else "$displayName.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AVA")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Unable to create image in MediaStore")
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IOException("Unable to open image output stream")
            stream.use { if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("PNG encoding failed") }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            return uri
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            if (error is IOException) throw error
            throw IOException("Image export failed", error)
        }
    }
    @Throws(IOException::class)
    fun exportJpg(context: Context, bitmap: Bitmap, quality: Int = 95): android.net.Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Ava-${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AVA")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Unable to create image in MediaStore")
        try {
            val stream = resolver.openOutputStream(uri) ?: throw IOException("Unable to open image output stream")
            // JPEG has no alpha channel. Composite transparency over white instead of
            // allowing transparent pixels to become unexpectedly black.
            val flattened = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(flattened)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                stream.use { if (!flattened.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), it)) throw IOException("JPG encoding failed") }
            } finally { flattened.recycle() }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            return uri
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            if (error is IOException) throw error
            throw IOException("JPG export failed", error)
        }
    }

}
