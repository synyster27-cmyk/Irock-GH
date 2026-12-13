package com.memelab.editor

/** Pure heap-budget calculations used by optional canvas caches and undo history. */
internal object CanvasMemoryPolicy {
    private const val MIB = 1024L * 1024L

    fun hasTransientBitmapBudget(
        width: Int, height: Int, maxMemory: Long, totalMemory: Long, freeMemory: Long
    ): Boolean {
        if (width <= 0 || height <= 0) return false
        val requiredBytes = width.toLong() * height.toLong() * 4L
        val availableHeap = maxMemory - totalMemory + freeMemory
        val reserveBytes = maxOf(24L * MIB, maxMemory / 6L)
        val usableBytes = (availableHeap - reserveBytes).coerceAtLeast(0L)
        return requiredBytes <= usableBytes
    }

    fun historyBudgetBytes(maxMemory: Long, totalMemory: Long, freeMemory: Long): Long {
        val availableHeap = maxMemory - totalMemory + freeMemory
        return minOf(64L * MIB, maxMemory / 8L, (availableHeap / 3L).coerceAtLeast(8L * MIB))
    }
}
