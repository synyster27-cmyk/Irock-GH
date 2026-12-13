package com.memelab.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasAngleMathTest {
    @Test fun preservesAnglesInsideTheExistingRange() {
        assertEquals(45f, CanvasAngleMath.normalizeDegrees(45f), 0.0001f)
        assertEquals(-90f, CanvasAngleMath.normalizeDegrees(-90f), 0.0001f)
    }

    @Test fun wrapsPositiveAndNegativeTurns() {
        assertEquals(10f, CanvasAngleMath.normalizeDegrees(370f), 0.0001f)
        assertEquals(-10f, CanvasAngleMath.normalizeDegrees(-370f), 0.0001f)
    }

    @Test fun retainsTheExistingBoundaryConvention() {
        assertEquals(180f, CanvasAngleMath.normalizeDegrees(180f), 0.0001f)
        assertEquals(-180f, CanvasAngleMath.normalizeDegrees(-180f), 0.0001f)
        assertEquals(-179f, CanvasAngleMath.normalizeDegrees(181f), 0.0001f)
    }
}
