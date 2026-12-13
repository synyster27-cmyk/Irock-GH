package com.memelab.editor.tools

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BucketFillRegressionTest {
    @Test fun floodFillRespectsClosedOutlineAndToleranceGrowth() {
        val width = 7
        val height = 7
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val pixels = IntArray(width * height) { white }
        for (i in 1..5) {
            pixels[1 * width + i] = black
            pixels[5 * width + i] = black
            pixels[i * width + 1] = black
            pixels[i * width + 5] = black
        }
        val base = BucketFill.findRegion(pixels, width, height, 3, 3, 0, 0)
        assertNotNull(base)
        assertEquals(9, base!!.pixelCount)
        assertTrue(BucketFill.findRegion(pixels, width, height, 3, 3, 0, 1)!!.pixelCount > base.pixelCount)
        assertTrue(BucketFill.findRegion(pixels, width, height, 3, 3, 0, -1)!!.pixelCount < base.pixelCount)
        assertNull(BucketFill.findRegion(pixels, width, height, -1, 3, 0, 0))
    }

    @Test fun gapRecognitionClosesSmallOutlineBreak() {
        val width = 7
        val pixels = IntArray(width * width) { -1 }
        for (i in 1..5) {
            pixels[1 * width + i] = 0xFF000000.toInt()
            pixels[5 * width + i] = 0xFF000000.toInt()
            pixels[i * width + 1] = 0xFF000000.toInt()
            pixels[i * width + 5] = 0xFF000000.toInt()
        }
        pixels[1 * width + 3] = -1
        val leaked = BucketFill.findRegion(pixels, width, width, 3, 3, 0, 0, "Color", 0, false)!!
        val bridged = BucketFill.findRegion(pixels, width, width, 3, 3, 0, 0, "Color", 1, false)!!
        assertTrue(bridged.pixelCount < leaked.pixelCount)
    }

    @Test fun alphaLockPreservesAlphaAndPreventsEraser() {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        try {
            bitmap.setPixel(0, 0, 0x40808080)
            val region = BucketFill.Region(byteArrayOf(1), 1, 1, 0, 0, 0, 0, 1)
            BucketFill.paint(bitmap, region, 0xFFFF0000.toInt(), 255, preserveAlpha = true)
            val recolored = bitmap.getPixel(0, 0)
            assertEquals(0x40, recolored ushr 24)
            assertEquals(255, (recolored ushr 16) and 255)

            BucketFill.paint(bitmap, region, 0, 255, erase = true, preserveAlpha = true)
            assertEquals(recolored, bitmap.getPixel(0, 0))
        } finally { bitmap.recycle() }
    }

    @Test fun fillUnderDoesNotOverwriteExistingForeground() {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        try {
            bitmap.setPixel(0, 0, 0xFFFF0000.toInt())
            val region = BucketFill.Region(byteArrayOf(1), 1, 1, 0, 0, 0, 0, 1)
            BucketFill.paint(bitmap, region, 0xFF0000FF.toInt(), 255, underExistingPixels = true)
            assertEquals(0xFFFF0000.toInt(), bitmap.getPixel(0, 0))
        } finally { bitmap.recycle() }
    }
}
