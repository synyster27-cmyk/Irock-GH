package com.memelab.editor

import org.junit.Assert.*
import org.junit.Test

class CanvasMemoryPolicyTest {
    @Test fun invalidBitmapDimensionsAreRejected() {
        assertFalse(CanvasMemoryPolicy.hasTransientBitmapBudget(0, 100, 256L shl 20, 128L shl 20, 32L shl 20))
        assertFalse(CanvasMemoryPolicy.hasTransientBitmapBudget(100, -1, 256L shl 20, 128L shl 20, 32L shl 20))
    }

    @Test fun transientCacheKeepsTheExistingHeapReserve() {
        val max = 256L shl 20
        // available = 128 MiB; reserve = max(24 MiB, max/6); usable = 85 1/3 MiB.
        assertTrue(CanvasMemoryPolicy.hasTransientBitmapBudget(4000, 4000, max, 160L shl 20, 32L shl 20))
        assertFalse(CanvasMemoryPolicy.hasTransientBitmapBudget(5000, 5000, max, 160L shl 20, 32L shl 20))
    }

    @Test fun historyBudgetRetainsTheExistingCaps() {
        val max = 512L shl 20
        assertEquals(64L shl 20, CanvasMemoryPolicy.historyBudgetBytes(max, 256L shl 20, 128L shl 20))
        assertEquals(32L shl 20, CanvasMemoryPolicy.historyBudgetBytes(256L shl 20, 200L shl 20, 48L shl 20))
    }
}
