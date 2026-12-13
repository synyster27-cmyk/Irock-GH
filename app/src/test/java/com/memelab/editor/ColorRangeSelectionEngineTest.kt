package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ColorRangeSelectionEngineTest {
    @Test fun exactSampleMatchesAtZeroFuzziness() {
        assertTrue(ColorRangeSelectionEngine.matchesColor(Color.rgb(20, 80, 140), Color.rgb(20, 80, 140), 0))
        assertFalse(ColorRangeSelectionEngine.matchesColor(Color.rgb(21, 80, 140), Color.rgb(20, 80, 140), 0))
    }

    @Test fun fuzzinessExpandsTheRgbRangeAndIsClamped() {
        val target = Color.rgb(100, 100, 100)
        val nearby = Color.rgb(110, 100, 100)
        assertFalse(ColorRangeSelectionEngine.matchesColor(nearby, target, 0))
        assertTrue(ColorRangeSelectionEngine.matchesColor(nearby, target, 10))
        assertTrue(ColorRangeSelectionEngine.matchesColor(nearby, target, 500))
    }

    @Test fun transparentPixelsAreNeverSelected() {
        val transparent = Color.argb(0, 100, 100, 100)
        assertFalse(ColorRangeSelectionEngine.matchesColor(transparent, Color.rgb(100, 100, 100), 100))
    }

    @Test fun maskUsesSampledColorAcrossTheWholeReferenceBitmap() {
        val source = Bitmap.createBitmap(3, 2, Bitmap.Config.ARGB_8888)
        source.setPixels(
            intArrayOf(
                Color.RED, Color.BLUE, Color.RED,
                Color.TRANSPARENT, Color.RED, Color.BLUE
            ), 0, 3, 0, 0, 3, 2
        )
        val mask = ColorRangeSelectionEngine.createMask(source, 0, 0, 0)
        assertNotNull(mask)
        mask!!
        assertEquals(Color.WHITE, mask.getPixel(0, 0))
        assertEquals(Color.TRANSPARENT, mask.getPixel(1, 0))
        assertEquals(Color.WHITE, mask.getPixel(2, 0))
        assertEquals(Color.TRANSPARENT, mask.getPixel(0, 1))
        assertEquals(Color.WHITE, mask.getPixel(1, 1))
        assertEquals(Color.TRANSPARENT, mask.getPixel(2, 1))
        mask.recycle()
        source.recycle()
    }

    @Test fun sampleCoordinatesAreClampedToTheBitmap() {
        val source = Bitmap.createBitmap(2, 1, Bitmap.Config.ARGB_8888)
        source.setPixels(intArrayOf(Color.RED, Color.BLUE), 0, 2, 0, 0, 2, 1)
        val mask = ColorRangeSelectionEngine.createMask(source, 99, -10, 0)
        assertNotNull(mask)
        assertEquals(Color.TRANSPARENT, mask!!.getPixel(0, 0))
        assertEquals(Color.WHITE, mask.getPixel(1, 0))
        mask.recycle()
        source.recycle()
    }
}
