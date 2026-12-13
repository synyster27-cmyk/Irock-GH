package com.memelab.editor.performance

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import com.memelab.editor.ImageLayer
import com.memelab.editor.LayerLeaf
import com.memelab.editor.LayerTree
import com.memelab.editor.LayerTreeRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Stage 7 profiling fixtures exercise the real region compositor without allocating
 * full-document bitmaps. Small source bitmaps are scaled across large document bounds,
 * matching the renderer's viewport/tile workload while keeping CI memory predictable.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class Stage7LargeCanvasPerformanceTest {
    private data class Fixture(val tree: LayerTree, val sourceBitmaps: List<Bitmap>)

    private fun layeredDocument(width: Int, height: Int, layerCount: Int): Fixture {
        val sources = ArrayList<Bitmap>(layerCount)
        val roots = ArrayList<com.memelab.editor.LayerNode>(layerCount)
        repeat(layerCount) { index ->
            val source = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
            source.eraseColor(Color.rgb((index * 37 + 40) % 256, (index * 61 + 70) % 256, (index * 83 + 90) % 256))
            sources += source
            val layer = ImageLayer(
                name = "Profile layer ${index + 1}",
                bitmap = source,
                bounds = RectF(0f, 0f, width.toFloat(), height.toFloat()),
                opacity = 1f
            )
            roots += LayerLeaf(layer)
        }
        return Fixture(LayerTree(roots), sources)
    }

    @Test
    fun largeCanvasWithManyLayersProfilesColdAndWarmViewportRenders() {
        val width = 8192
        val height = 8192
        val layerCount = 24
        val fixture = layeredDocument(width, height, layerCount)
        val output = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val revision = 7001L

        try {
            LayerTreeRenderer.invalidateTreeRegionCache(fixture.tree)
            LayerTreeRenderer.resetDiagnosticsStats()
            LayerTreeRenderer.setDetailedProfilingEnabled(true)

            val coldStart = System.nanoTime()
            assertTrue(LayerTreeRenderer.renderCachedRegion(
                fixture.tree, canvas, width, height, 1024, 1024, 1024, 1024, revision
            ))
            val coldNanos = System.nanoTime() - coldStart
            assertTrue("cold viewport should produce visible pixels", Color.alpha(output.getPixel(512, 512)) > 0)
            val coldStats = LayerTreeRenderer.lastRegionRenderStats()
            val coldBreakdown = LayerTreeRenderer.lastRegionRasterBreakdown()
            assertEquals("1024px viewport should cover sixteen 256px tiles", 16, coldStats.candidateTiles)
            assertEquals(16, coldStats.cacheMisses)

            output.eraseColor(Color.TRANSPARENT)
            val warmStart = System.nanoTime()
            assertTrue(LayerTreeRenderer.renderCachedRegion(
                fixture.tree, canvas, width, height, 1024, 1024, 1024, 1024, revision
            ))
            val warmNanos = System.nanoTime() - warmStart
            val warmStats = LayerTreeRenderer.lastRegionRenderStats()
            assertEquals(16, warmStats.cacheHits)
            assertEquals(0, warmStats.cacheMisses)
            assertTrue("warm viewport should remain visually populated", Color.alpha(output.getPixel(512, 512)) > 0)

            val diagnostics = LayerTreeRenderer.diagnosticsStats()
            val memory = LayerTreeRenderer.memoryStats()
            assertEquals(2L, diagnostics.renderCalls)
            assertEquals(0L, diagnostics.failedRenderCalls)
            assertTrue("the profiled tile should traverse all raster layers",
                coldBreakdown.leafCount >= layerCount)
            assertTrue("tile cache must stay within its 32 MiB production budget",
                memory.cachedTileBytes <= 32L * 1024L * 1024L)

            println(
                "AVA_STAGE7_PROFILE scenario=8192x8192 layers=$layerCount viewport=1024x1024 " +
                    "coldMs=${coldNanos / 1_000_000.0} warmMs=${warmNanos / 1_000_000.0} " +
                    "coldMisses=${coldStats.cacheMisses} warmHits=${warmStats.cacheHits} " +
                    "tileCacheBytes=${memory.cachedTileBytes}"
            )
        } finally {
            LayerTreeRenderer.setDetailedProfilingEnabled(false)
            LayerTreeRenderer.invalidateTreeRegionCache(fixture.tree)
            if (!output.isRecycled) output.recycle()
            fixture.sourceBitmaps.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    @Test
    fun wideCanvasViewportSweepKeepsLayerTileCacheBounded() {
        val width = 16384
        val height = 8192
        val layerCount = 12
        val fixture = layeredDocument(width, height, layerCount)
        val revision = 7002L
        var renderedViewports = 0

        try {
            LayerTreeRenderer.invalidateTreeRegionCache(fixture.tree)
            LayerTreeRenderer.resetDiagnosticsStats()
            LayerTreeRenderer.setDetailedProfilingEnabled(true)

            // Fifteen non-overlapping 768px viewports create 135 unique 256px tiles,
            // exceeding the renderer's 128-entry LRU cap without a full 16K bitmap.
            repeat(15) { index ->
                val output = Bitmap.createBitmap(768, 768, Bitmap.Config.ARGB_8888)
                try {
                    val x = index * 1024
                    assertTrue(LayerTreeRenderer.renderCachedRegion(
                        fixture.tree, Canvas(output), width, height, x, 512, 768, 768, revision
                    ))
                    assertTrue("viewport $index should contain rendered content", Color.alpha(output.getPixel(384, 384)) > 0)
                    renderedViewports++
                } finally {
                    if (!output.isRecycled) output.recycle()
                }
            }

            val diagnostics = LayerTreeRenderer.diagnosticsStats()
            val memory = LayerTreeRenderer.memoryStats()
            assertEquals(15, renderedViewports)
            assertEquals(15L, diagnostics.renderCalls)
            assertEquals(0L, diagnostics.failedRenderCalls)
            assertTrue("viewport sweep should exercise LRU eviction", diagnostics.lruEvictions > 0L)
            assertTrue("tile count must respect the 128-entry cap", memory.cachedTileCount <= 128)
            assertTrue("cached tile bytes must respect the 32 MiB cap",
                memory.cachedTileBytes <= 32L * 1024L * 1024L)

            println(
                "AVA_STAGE7_PROFILE scenario=16384x8192 layers=$layerCount viewports=$renderedViewports " +
                    "renders=${diagnostics.renderCalls} tileMisses=${diagnostics.cacheMisses} " +
                    "lruEvictions=${diagnostics.lruEvictions} cachedTiles=${memory.cachedTileCount} " +
                    "cachedBytes=${memory.cachedTileBytes} maxRenderMs=${diagnostics.maxRenderNanos / 1_000_000.0}"
            )
        } finally {
            LayerTreeRenderer.setDetailedProfilingEnabled(false)
            LayerTreeRenderer.invalidateTreeRegionCache(fixture.tree)
            fixture.sourceBitmaps.forEach { if (!it.isRecycled) it.recycle() }
        }
    }
}
