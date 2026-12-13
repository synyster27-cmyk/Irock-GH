package com.memelab.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import java.util.IdentityHashMap

/** Hierarchical layer document model. Leaves retain the existing raster layer objects so
 * Stage 1/2 alpha-lock, clipping and merge code can continue to operate on the same data. */
sealed class LayerNode(open var visible: Boolean = true, open var opacity: Float = 1f,
                       open var clipToBelow: Boolean = false, open var referenceLayer: Boolean = false) {
    /** Optional grayscale/alpha mask. White/opaque reveals; black/transparent hides. */
    var maskEnabled: Boolean = true
    var maskBitmap: Bitmap? = null
}
enum class AdjustmentKind { CURVES, HUE_SATURATION }

/** Editable non-raster adjustment node. Curve LUTs contain 256 normalized output values. */
data class AdjustmentLayerNode(
    var name: String = "Curves",
    var kind: AdjustmentKind = AdjustmentKind.CURVES,
    var hue: Float = 0f,
    var saturation: Float = 0f,
    var masterCurve: FloatArray = identityCurve(),
    var redCurve: FloatArray = identityCurve(),
    var greenCurve: FloatArray = identityCurve(),
    var blueCurve: FloatArray = identityCurve(),
    override var visible: Boolean = true,
    override var opacity: Float = 1f
) : LayerNode(visible, opacity) {
    companion object { fun identityCurve() = FloatArray(256) { it / 255f } }
}

class LayerLeaf(val layer: CanvasElement) : LayerNode() {
    override var visible: Boolean
        get() = layer.visible
        set(value) { layer.visible = value }
    override var opacity: Float
        get() = layer.opacity
        set(value) { layer.opacity = value }
    override var clipToBelow: Boolean
        get() = layer.clipToBelow || ((layer as? PaintLayer)?.clipToBase == true)
        set(value) { layer.clipToBelow = value; if (layer is PaintLayer) layer.clipToBase = value }
}

enum class FolderBlendMode { PASS_THROUGH, NORMAL, MULTIPLY, SCREEN, ADD, DARKEN, LIGHTEN, OVERLAY }
class LayerFolder(
    var name: String = "Folder",
    val children: MutableList<LayerNode> = mutableListOf(),
    override var visible: Boolean = true,
    override var opacity: Float = 1f,
    var blendMode: FolderBlendMode = FolderBlendMode.PASS_THROUGH,
    override var clipToBelow: Boolean = false,
    var collapsed: Boolean = false,
    override var referenceLayer: Boolean = false
) : LayerNode(visible, opacity, clipToBelow, referenceLayer)

class LayerTree(val roots: MutableList<LayerNode> = mutableListOf()) {
    fun flattenedLayers(): List<CanvasElement> = buildList {
        fun visit(nodes: List<LayerNode>) { nodes.forEach { node -> when (node) {
            is LayerLeaf -> add(node.layer)
            is LayerFolder -> visit(node.children)
            is AdjustmentLayerNode -> Unit
        } } }
        visit(roots)
    }
    fun findParent(target: LayerNode): MutableList<LayerNode>? {
        fun search(nodes: MutableList<LayerNode>): MutableList<LayerNode>? {
            if (nodes.any { it === target }) return nodes
            nodes.forEach { if (it is LayerFolder) search(it.children)?.let { found -> return found } }
            return null
        }
        return search(roots)
    }
    fun createFolder(name: String = "Folder", nodes: List<LayerNode> = emptyList()): LayerFolder =
        LayerFolder(name = name, children = nodes.toMutableList()).also { roots.add(it) }
    fun wrap(nodes: List<LayerNode>, name: String = "Folder"): LayerFolder {
        require(nodes.isNotEmpty())
        val parent = findParent(nodes.first()) ?: roots
        require(nodes.all { findParent(it) === parent }) { "Folder children must be siblings" }
        val first = parent.indexOf(nodes.first())
        parent.removeAll { candidate -> nodes.any { it === candidate } }
        return LayerFolder(name, nodes.toMutableList()).also { parent.add(first.coerceAtMost(parent.size), it) }
    }
    fun remove(node: LayerNode): Boolean = findParent(node)?.remove(node) ?: false
    fun mergeFolder(folder: LayerFolder, width: Int, height: Int): PaintLayer? {
        if (width <= 0 || height <= 0 || folder !in (findParent(folder) ?: return null)) return null
        val flattened = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        LayerTreeRenderer.renderNodes(listOf(folder), Canvas(flattened), width, height)
        return PaintLayer(folder.name, flattened, visible = folder.visible, opacity = 1f).also {
            // Folder opacity and blend have been baked into the flattened pixels.
            it.blendMode = LayerBlendMode.NORMAL
            it.clipToBelow = folder.clipToBelow
        }
    }
    companion object { fun fromFlat(layers: List<CanvasElement>) = LayerTree(layers.map { LayerLeaf(it) as LayerNode }.toMutableList()) }
}

/** Pixel comparison summary returned by the opt-in small-document renderer diagnostic. */
data class RegionRenderValidation(
    val comparedPixels: Int,
    val directRegionMismatches: Int,
    val cachedRegionMismatches: Int,
    val maxChannelError: Int
) {
    val passed: Boolean get() = directRegionMismatches == 0 && cachedRegionMismatches == 0
}

/**
 * Hierarchical layer compositor.
 * renderNodes draws into the supplied Canvas and returns no bitmap: all temporary
 * bitmaps remain renderer-owned and are released before the call returns.
 */
data class RegionRasterBreakdown(
    val leafRasterNanos: Long,
    val folderNanos: Long,
    val adjustmentNanos: Long,
    val alphaCoverageNanos: Long,
    val maskNanos: Long,
    val compositeNanos: Long,
    val leafCount: Long,
    val folderCount: Long,
    val adjustmentCount: Long,
    val maskCount: Long,
    val compositeCount: Long
)

private class MutableRegionRasterBreakdown(val enabled: Boolean) {
    var leafRasterNanos = 0L
    var folderNanos = 0L
    var adjustmentNanos = 0L
    var alphaCoverageNanos = 0L
    var maskNanos = 0L
    var compositeNanos = 0L
    var leafCount = 0L
    var folderCount = 0L
    var adjustmentCount = 0L
    var maskCount = 0L
    var compositeCount = 0L
    fun add(value: RegionRasterBreakdown) {
        leafRasterNanos += value.leafRasterNanos
        folderNanos += value.folderNanos
        adjustmentNanos += value.adjustmentNanos
        alphaCoverageNanos += value.alphaCoverageNanos
        maskNanos += value.maskNanos
        compositeNanos += value.compositeNanos
        leafCount += value.leafCount
        folderCount += value.folderCount
        adjustmentCount += value.adjustmentCount
        maskCount += value.maskCount
        compositeCount += value.compositeCount
    }
    fun snapshot() = RegionRasterBreakdown(leafRasterNanos, folderNanos, adjustmentNanos,
        alphaCoverageNanos, maskNanos, compositeNanos, leafCount, folderCount,
        adjustmentCount, maskCount, compositeCount)
}

data class RegionRenderStats(
    val candidateTiles: Int,
    val polygonSkippedTiles: Int,
    val cacheHits: Int,
    val cacheMisses: Int,
    val tileRasterNanos: Long,
    val cacheLookupNanos: Long,
    val tileCompositeNanos: Long,
    val totalNanos: Long
)

/** Snapshot of renderer-owned bitmap memory; values exclude document/layer bitmaps. */
data class RegionRendererMemoryStats(
    val cachedTileBytes: Long,
    val cachedTileCount: Int,
    val freeTileBytes: Long,
    val freeTileCount: Int,
    val pooledCompositorBytes: Long,
    val activeCompositorBytes: Long
) {
    val retainedBytes: Long get() = cachedTileBytes + freeTileBytes + pooledCompositorBytes
    val rendererOwnedBytes: Long get() = retainedBytes + activeCompositorBytes
}

/** Cumulative counters for an on-device render stress session; reset explicitly between runs. */
data class RegionRendererDiagnostics(
    val renderCalls: Long,
    val failedRenderCalls: Long,
    val candidateTiles: Long,
    val polygonSkippedTiles: Long,
    val cacheHits: Long,
    val cacheMisses: Long,
    val tileRasterNanos: Long,
    val cacheLookupNanos: Long,
    val tileCompositeNanos: Long,
    val maxRenderNanos: Long,
    val maxTileRasterNanos: Long,
    val totalRenderNanos: Long,
    val tileBitmapAllocations: Long,
    val tilePoolReuses: Long,
    val tilePoolReturns: Long,
    val tileBitmapRecycles: Long,
    val lruEvictions: Long,
    val localizedInvalidations: Long,
    val treeInvalidations: Long,
    val memoryTrimCalls: Long,
    val memoryTrimEvictions: Long
)

object LayerTreeRenderer {
    /**
     * Per-region traversal snapshot. A pass-through folder needs both a color pass
     * and an alpha-coverage pass; both now reuse the same ordered visible-node lists
     * instead of repeatedly walking/filtering mutable child lists. The snapshot is
     * deliberately scoped to one region render so edits between frames cannot leave
     * stale visibility or hierarchy data cached.
     */
    private class RegionTraversalPlan(root: List<LayerNode>) {
        private val visibleByList = IdentityHashMap<List<LayerNode>, List<LayerNode>>()
        // A folder's alpha-source eligibility depends on its visible subtree shape,
        // not on rendered pixel values. Snapshot it alongside visible ordering so
        // repeated alpha-tree visits do not recursively rescan the same hierarchy.
        private val hasAlphaSourceByList = IdentityHashMap<List<LayerNode>, Boolean>()

        init { index(root) }

        private fun index(nodes: List<LayerNode>): Boolean {
            val visible = ArrayList<LayerNode>(nodes.size)
            var hasAlphaSource = false
            for (i in nodes.indices) {
                val node = nodes[i]
                if (!node.visible) continue
                visible.add(node)
                when (node) {
                    is LayerLeaf -> hasAlphaSource = true
                    is LayerFolder -> if (index(node.children)) hasAlphaSource = true
                    is AdjustmentLayerNode -> Unit
                }
            }
            visibleByList[nodes] = visible
            hasAlphaSourceByList[nodes] = hasAlphaSource
            return hasAlphaSource
        }

        fun nodes(source: List<LayerNode>): List<LayerNode> =
            visibleByList[source] ?: emptyList()

        fun hasAlphaSource(source: List<LayerNode>): Boolean =
            hasAlphaSourceByList[source] == true
    }
    @Volatile private var latestRegionRenderStats = RegionRenderStats(0, 0, 0, 0, 0L, 0L, 0L, 0L)
    @Volatile private var latestRasterBreakdown = RegionRasterBreakdown(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L)
    fun lastRegionRasterBreakdown(): RegionRasterBreakdown = latestRasterBreakdown
    fun lastRegionRenderStats(): RegionRenderStats = latestRegionRenderStats

    // Fine-grained timing is opt-in because nanoTime calls inside the tile loop
    // can perturb the very workload being measured. Aggregate counters remain cheap.
    @Volatile private var detailedProfilingEnabled = false
    fun setDetailedProfilingEnabled(enabled: Boolean) { detailedProfilingEnabled = enabled }

    // Aggregate-only counters: no per-frame history, bitmap references, or unbounded logs.
    private var diagnosticRenderCalls = 0L
    private var diagnosticFailedRenderCalls = 0L
    private var diagnosticCandidateTiles = 0L
    private var diagnosticPolygonSkippedTiles = 0L
    private var diagnosticCacheHits = 0L
    private var diagnosticCacheMisses = 0L
    private var diagnosticTileRasterNanos = 0L
    private var diagnosticCacheLookupNanos = 0L
    private var diagnosticTileCompositeNanos = 0L
    private var diagnosticMaxRenderNanos = 0L
    private var diagnosticMaxTileRasterNanos = 0L
    private var diagnosticTotalRenderNanos = 0L
    private var diagnosticTileBitmapAllocations = 0L
    private var diagnosticTilePoolReuses = 0L
    private var diagnosticTilePoolReturns = 0L
    private var diagnosticTileBitmapRecycles = 0L
    private var diagnosticLruEvictions = 0L
    private var diagnosticLocalizedInvalidations = 0L
    private var diagnosticTreeInvalidations = 0L
    private var diagnosticMemoryTrimCalls = 0L
    private var diagnosticMemoryTrimEvictions = 0L

    @Synchronized
    fun diagnosticsStats(): RegionRendererDiagnostics = RegionRendererDiagnostics(
        diagnosticRenderCalls, diagnosticFailedRenderCalls, diagnosticCandidateTiles,
        diagnosticPolygonSkippedTiles, diagnosticCacheHits, diagnosticCacheMisses,
        diagnosticTileRasterNanos, diagnosticCacheLookupNanos, diagnosticTileCompositeNanos,
        diagnosticMaxRenderNanos, diagnosticMaxTileRasterNanos, diagnosticTotalRenderNanos,
        diagnosticTileBitmapAllocations, diagnosticTilePoolReuses,
        diagnosticTilePoolReturns, diagnosticTileBitmapRecycles, diagnosticLruEvictions,
        diagnosticLocalizedInvalidations, diagnosticTreeInvalidations,
        diagnosticMemoryTrimCalls, diagnosticMemoryTrimEvictions
    )

    /** Reset counters before a repeatable manual stress run; cache contents are not changed. */
    @Synchronized
    fun resetDiagnosticsStats() {
        diagnosticRenderCalls = 0L; diagnosticFailedRenderCalls = 0L
        diagnosticCandidateTiles = 0L; diagnosticPolygonSkippedTiles = 0L
        diagnosticCacheHits = 0L; diagnosticCacheMisses = 0L
        diagnosticTileRasterNanos = 0L; diagnosticCacheLookupNanos = 0L
        diagnosticTileCompositeNanos = 0L; diagnosticMaxRenderNanos = 0L
        diagnosticMaxTileRasterNanos = 0L; diagnosticTotalRenderNanos = 0L
        diagnosticTileBitmapAllocations = 0L; diagnosticTilePoolReuses = 0L
        diagnosticTilePoolReturns = 0L; diagnosticTileBitmapRecycles = 0L
        diagnosticLruEvictions = 0L; diagnosticLocalizedInvalidations = 0L
        diagnosticTreeInvalidations = 0L; diagnosticMemoryTrimCalls = 0L
        diagnosticMemoryTrimEvictions = 0L
    }

    // Full-document ARGB buffers are expensive on mobile devices. Keep a small,
    // byte-bounded reuse pool rather than retaining a dozen 3000x3000 surfaces.
    private const val MAX_BUFFERS_PER_SIZE = 2
    private const val MAX_POOLED_BYTES = 48L * 1024L * 1024L
    private var pooledBytes = 0L
    private data class BufferKey(val width: Int, val height: Int)
    private val pools = mutableMapOf<BufferKey, ArrayDeque<Bitmap>>()
    private val active = java.util.Collections.newSetFromMap(
        java.util.IdentityHashMap<Bitmap, Boolean>()
    )

    // Stage 15D: bounded LRU of completed document-space tiles. Cache identity is
    // the actual LayerTree instance (not its hash alone) plus the caller's content
    // revision, document dimensions and tile coordinates.
    private const val REGION_TILE_SIZE = 256
    private const val MAX_REGION_CACHE_BYTES = 32L * 1024L * 1024L
    // A second guard protects against unexpectedly tiny/odd-sized tiles creating
    // excessive map/key overhead while still respecting the byte ceiling.
    private const val MAX_REGION_CACHE_ENTRIES = 128
    private class RegionTileKey(
        var tree: LayerTree?, var revision: Long, var documentWidth: Int, var documentHeight: Int,
        var tileX: Int, var tileY: Int
    ) {
        fun set(tree: LayerTree, revision: Long, documentWidth: Int, documentHeight: Int, tileX: Int, tileY: Int) {
            this.tree = tree
            this.revision = revision
            this.documentWidth = documentWidth
            this.documentHeight = documentHeight
            this.tileX = tileX
            this.tileY = tileY
        }
        override fun equals(other: Any?): Boolean = other is RegionTileKey &&
            tree === other.tree && revision == other.revision &&
            documentWidth == other.documentWidth && documentHeight == other.documentHeight &&
            tileX == other.tileX && tileY == other.tileY
        override fun hashCode(): Int {
            var result = System.identityHashCode(tree)
            result = 31 * result + revision.hashCode()
            result = 31 * result + documentWidth
            result = 31 * result + documentHeight
            result = 31 * result + tileX
            result = 31 * result + tileY
            return result
        }
    }
    private val regionTiles = LinkedHashMap<RegionTileKey, Bitmap>(16, .75f, true)
    // Used only as a temporary lookup key by the synchronized viewport renderer.
    // It is never inserted into the map; cache entries always receive immutable-in-use snapshots.
    private val regionTileLookupKey = RegionTileKey(null, 0L, 0, 0, 0, 0)
    private var regionTileBytes = 0L
    // Shared transform scratch avoids allocating a 9-float array on every frame.
    // contentRevision() is synchronized because this array is reused.
    private val revisionTransformValues = FloatArray(9)

    // renderCachedRegion() is synchronized, so these scratch objects are safely
    // reused across frames instead of allocating Paint/Rect/Canvas objects per tile.
    // No anti-aliasing: with a fractional zoom the feathered tile edges let the paper show through as thin
    // horizontal / vertical hairlines every 256 document pixels. Tiles instead overlap by a sub-pixel (see below).
    private val tileCompositePaint = Paint()
    private val tileSeamDestination = android.graphics.RectF()
    private val tileSeamMatrix = android.graphics.Matrix()
    private val tileSeamValues = FloatArray(9)
    private val tileSourceRect = android.graphics.Rect()
    private val tileDestinationRect = android.graphics.Rect()
    private val tileRasterCanvas = Canvas()

    // Region-only scratch state. The viewport renderer serializes tile rasterization;
    // these Paint/Canvas objects are reused only by its sequential region operations.
    private val regionCompositePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val regionMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val regionDstInXfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    private val regionMaskCanvas = Canvas()
    private val regionMaskDestination = android.graphics.Rect()
    private val regionAlphaPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val regionAlphaCanvas = Canvas()
    private val regionOpacityPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val regionOpacityCanvas = Canvas()
    private val regionTargetPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    // Leaf rasterization is the innermost repeated operation on cache misses.
    // Reuse its Canvas and Paint rather than allocating one pair for every leaf/tile.
    private val regionLeafCanvas = Canvas()
    private val regionLeafPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    // Small reuse pool for evicted/invalidated tile surfaces. This avoids repeated
    // native bitmap allocation while panning across the document without retaining
    // an unbounded number of tiles on low-memory devices.
    private const val MAX_FREE_REGION_TILE_BYTES = 2L * 1024L * 1024L
    private val freeRegionTiles = ArrayDeque<Bitmap>()
    private var freeRegionTileBytes = 0L

    private fun obtainRegionTile(width: Int, height: Int): Bitmap {
        val iterator = freeRegionTiles.iterator()
        while (iterator.hasNext()) {
            val candidate = iterator.next()
            if (candidate.isRecycled) {
                iterator.remove()
                continue
            }
            if (candidate.width == width && candidate.height == height) {
                iterator.remove()
                freeRegionTileBytes = (freeRegionTileBytes - candidate.allocationByteCount.toLong()).coerceAtLeast(0L)
                candidate.eraseColor(android.graphics.Color.TRANSPARENT)
                diagnosticTilePoolReuses++
                return candidate
            }
        }
        diagnosticTileBitmapAllocations++
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    }

    private fun recycleOrPoolRegionTile(bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        val bytes = bitmap.allocationByteCount.toLong()
        if (bytes <= MAX_FREE_REGION_TILE_BYTES && freeRegionTileBytes + bytes <= MAX_FREE_REGION_TILE_BYTES) {
            bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
            freeRegionTiles.add(bitmap)
            freeRegionTileBytes += bytes
            diagnosticTilePoolReturns++
        } else {
            bitmap.recycle()
            diagnosticTileBitmapRecycles++
        }
    }

    @Synchronized
    private fun acquire(width: Int, height: Int): Bitmap {
        require(width > 0 && height > 0) { "Invalid render dimensions: ${width}x$height" }
        val key = BufferKey(width, height)
        val pool = pools[key]
        while (pool != null && pool.isNotEmpty()) {
            val bitmap = pool.removeLast()
            if (!bitmap.isRecycled && bitmap.width == width && bitmap.height == height && active.add(bitmap)) {
                pooledBytes = (pooledBytes - bitmap.allocationByteCount.toLong()).coerceAtLeast(0L)
                bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
                return bitmap
            }
            if (!bitmap.isRecycled) bitmap.recycle()
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { active.add(it) }
    }

    @Synchronized
    private fun release(bitmap: Bitmap) {
        if (bitmap.isRecycled || !active.remove(bitmap)) return
        val key = BufferKey(bitmap.width, bitmap.height)
        val pool = pools.getOrPut(key) { ArrayDeque() }
        val bytes = bitmap.allocationByteCount.toLong()
        if (pool.size < MAX_BUFFERS_PER_SIZE && pooledBytes + bytes <= MAX_POOLED_BYTES) {
            bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
            pool.add(bitmap)
            pooledBytes += bytes
        } else bitmap.recycle()
    }

    /** Call when the editor/document is being disposed. Only idle pooled buffers are recycled. */
    @Synchronized
    fun clearCache() {
        pools.values.forEach { pool -> pool.forEach { if (!it.isRecycled) it.recycle() } }
        pools.clear()
        pooledBytes = 0L
        regionTiles.values.forEach { if (!it.isRecycled) { it.recycle(); diagnosticTileBitmapRecycles++ } }
        regionTiles.clear()
        regionTileBytes = 0L
        freeRegionTiles.forEach { if (!it.isRecycled) { it.recycle(); diagnosticTileBitmapRecycles++ } }
        freeRegionTiles.clear()
        freeRegionTileBytes = 0L
    }

    /**
     * Android low-memory callback: discard reusable compositor surfaces and idle
     * tile buffers immediately, then shrink the tile LRU to 16 MiB. Active render
     * surfaces are not recycled while a render call may still be using them.
     */
    @Synchronized
    fun trimMemory() {
        diagnosticMemoryTrimCalls++
        pools.values.forEach { pool -> pool.forEach { if (!it.isRecycled) it.recycle() } }
        pools.clear()
        pooledBytes = 0L
        freeRegionTiles.forEach { if (!it.isRecycled) { it.recycle(); diagnosticTileBitmapRecycles++ } }
        freeRegionTiles.clear()
        freeRegionTileBytes = 0L
        val targetBytes = MAX_REGION_CACHE_BYTES / 2L
        val iterator = regionTiles.entries.iterator()
        while (regionTileBytes > targetBytes && iterator.hasNext()) {
            val bitmap = iterator.next().value
            iterator.remove()
            regionTileBytes = (regionTileBytes - bitmap.allocationByteCount.toLong()).coerceAtLeast(0L)
            diagnosticMemoryTrimEvictions++
            if (!bitmap.isRecycled) { bitmap.recycle(); diagnosticTileBitmapRecycles++ }
        }
    }

    @Synchronized
    fun memoryStats(): RegionRendererMemoryStats {
        val activeBytes = active.sumOf { if (it.isRecycled) 0L else it.allocationByteCount.toLong() }
        return RegionRendererMemoryStats(
            cachedTileBytes = regionTileBytes,
            cachedTileCount = regionTiles.size,
            freeTileBytes = freeRegionTileBytes,
            freeTileCount = freeRegionTiles.size,
            pooledCompositorBytes = pooledBytes,
            activeCompositorBytes = activeBytes
        )
    }

    /**
     * Stage 15D: render a document-space rectangle from a bounded 256px tile LRU.
     * `contentRevision` MUST change whenever any visible pixel-affecting property
     * changes (layer pixels/order/visibility/opacity/blend, masks, adjustments or
     * folder structure). This explicit token avoids unreliable deep hashing of a
     * mutable layer tree. Call invalidateRegionCache() for localized edits when a
     * revision-wide invalidation would discard too much useful cache.
     *
     * The destination canvas is region-sized: its (0,0) is documentLeft/documentTop.
     * Returns false only if a tile could not be rendered; callers should then use
     * the established full-frame renderer rather than show a partial result.
     */
    @Synchronized
    fun renderCachedRegion(
        tree: LayerTree, target: Canvas, documentWidth: Int, documentHeight: Int,
        documentLeft: Int, documentTop: Int, regionWidth: Int, regionHeight: Int,
        contentRevision: Long, visiblePolygon: FloatArray? = null,
        filterBitmap: Boolean = true
    ): Boolean {
        require(documentWidth > 0 && documentHeight > 0)
        require(documentLeft >= 0 && documentTop >= 0 && regionWidth > 0 && regionHeight > 0)
        require(documentLeft + regionWidth <= documentWidth && documentTop + regionHeight <= documentHeight)
        tileCompositePaint.isFilterBitmap = filterBitmap
        var candidateTiles = 0
        var polygonSkippedTiles = 0
        var cacheHits = 0
        var cacheMisses = 0
        var tileRasterNanos = 0L
        var cacheLookupNanos = 0L
        var tileCompositeNanos = 0L
        val profileDetails = detailedProfilingEnabled
        val rasterBreakdownTotal = MutableRegionRasterBreakdown(profileDetails)
        // A viewport can contain many cache-miss tiles. Build the visibility/order
        // snapshot once and share it across every tile rasterized in this call.
        // Keep it lazy so a fully cached viewport pays no tree-walk cost.
        var traversalPlan: RegionTraversalPlan? = null
        val renderStart = System.nanoTime()
        var completed = false
        val save = target.save()
        try {
            target.clipRect(0f, 0f, regionWidth.toFloat(), regionHeight.toFloat())
            val right = documentLeft + regionWidth
            val bottom = documentTop + regionHeight
            var tileY = documentTop / REGION_TILE_SIZE
            while (tileY * REGION_TILE_SIZE < bottom) {
                var tileX = documentLeft / REGION_TILE_SIZE
                while (tileX * REGION_TILE_SIZE < right) {
                    val tileLeft = tileX * REGION_TILE_SIZE
                    val tileTop = tileY * REGION_TILE_SIZE
                    val tileWidth = minOf(REGION_TILE_SIZE, documentWidth - tileLeft)
                    val tileHeight = minOf(REGION_TILE_SIZE, documentHeight - tileTop)
                    candidateTiles++
                    // A rotated viewport's axis-aligned bounds include empty corner
                    // regions. Skip those tiles before cache lookup or rasterization.
                    if (visiblePolygon != null && !tileIntersectsPolygon(
                            visiblePolygon, tileLeft.toFloat(), tileTop.toFloat(),
                            (tileLeft + tileWidth).toFloat(), (tileTop + tileHeight).toFloat())) {
                        polygonSkippedTiles++
                        tileX++
                        continue
                    }
                    val lookupStart = if (profileDetails) System.nanoTime() else 0L
                    regionTileLookupKey.set(tree, contentRevision, documentWidth, documentHeight, tileX, tileY)
                    var tile = regionTiles[regionTileLookupKey]
                    if (profileDetails) cacheLookupNanos += System.nanoTime() - lookupStart
                    if (tile == null || tile.isRecycled || tile.width != tileWidth || tile.height != tileHeight) {
                        cacheMisses++
                        if (tile != null) {
                            regionTileBytes = (regionTileBytes - tile.allocationByteCount.toLong()).coerceAtLeast(0L)
                            recycleOrPoolRegionTile(tile)
                            regionTiles.remove(regionTileLookupKey)
                        }
                        val rendered = obtainRegionTile(tileWidth, tileHeight)
                        val rasterStart = System.nanoTime()
                        val success = try {
                            tileRasterCanvas.setBitmap(rendered)
                            try {
                                val plan = traversalPlan ?: RegionTraversalPlan(tree.roots).also { traversalPlan = it }
                                val renderedOk = renderRegionWithPlan(tree, tileRasterCanvas, documentWidth, documentHeight,
                                    tileLeft, tileTop, tileWidth, tileHeight, plan)
                                rasterBreakdownTotal.add(latestRasterBreakdown)
                                renderedOk
                            } finally {
                                // Detach before a tile can be recycled or returned to the pool.
                                tileRasterCanvas.setBitmap(null)
                            }
                        } catch (t: Throwable) {
                            tileRasterNanos += System.nanoTime() - rasterStart
                            rendered.recycle()
                            diagnosticTileBitmapRecycles++
                            throw t
                        }
                        val rasterElapsed = System.nanoTime() - rasterStart
                        tileRasterNanos += rasterElapsed
                        if (rasterElapsed > diagnosticMaxTileRasterNanos) diagnosticMaxTileRasterNanos = rasterElapsed
                        if (!success) {
                            rendered.recycle()
                            diagnosticTileBitmapRecycles++
                            return false
                        }
                        tile = rendered
                        // Store a distinct key: the reusable lookup key must never be
                        // mutated while it is resident in the LinkedHashMap.
                        regionTiles[RegionTileKey(tree, contentRevision, documentWidth, documentHeight, tileX, tileY)] = tile
                        regionTileBytes += tile.allocationByteCount.toLong()
                        val iterator = regionTiles.entries.iterator()
                        while ((regionTileBytes > MAX_REGION_CACHE_BYTES || regionTiles.size > MAX_REGION_CACHE_ENTRIES) && iterator.hasNext()) {
                            val eldest = iterator.next().value
                            iterator.remove()
                            regionTileBytes = (regionTileBytes - eldest.allocationByteCount.toLong()).coerceAtLeast(0L)
                            diagnosticLruEvictions++
                            recycleOrPoolRegionTile(eldest)
                        }
                    } else {
                        cacheHits++
                    }
                    val srcLeft = maxOf(documentLeft, tileLeft)
                    val srcTop = maxOf(documentTop, tileTop)
                    val srcRight = minOf(right, tileLeft + tileWidth)
                    val srcBottom = minOf(bottom, tileTop + tileHeight)
                    tileSourceRect.set(srcLeft - tileLeft, srcTop - tileTop,
                        srcRight - tileLeft, srcBottom - tileTop)
                    tileDestinationRect.set(srcLeft - documentLeft, srcTop - documentTop,
                        srcRight - documentLeft, srcBottom - documentTop)
                    val compositeStart = if (profileDetails) System.nanoTime() else 0L
                    // Most viewport tiles are wholly inside the requested region.
                    // Use Canvas' point overload for those tiles: it avoids source /
                    // destination rectangle mapping and lets the renderer use the
                    // simplest bitmap-composite path. Keep the rectangle overload
                    // for edge tiles and partially visible tiles.
                    // Seam fix: grow each tile by ~0.6 screen pixel to the right/bottom so the next tile overlaps the
                    // fractional edge pixel (the region clip keeps it inside the viewport). Opaque pixels are unchanged.
                    @Suppress("DEPRECATION")
                    target.getMatrix(tileSeamMatrix)
                    tileSeamMatrix.getValues(tileSeamValues)
                    val zoom = kotlin.math.hypot(tileSeamValues[android.graphics.Matrix.MSCALE_X].toDouble(),
                        tileSeamValues[android.graphics.Matrix.MSKEW_Y].toDouble()).toFloat().coerceAtLeast(0.0001f)
                    val overlap = (0.6f / zoom).coerceIn(0.05f, 1f)
                    tileSeamDestination.set(
                        (srcLeft - documentLeft).toFloat(), (srcTop - documentTop).toFloat(),
                        (srcRight - documentLeft).toFloat() + if (srcRight < right) overlap else 0f,
                        (srcBottom - documentTop).toFloat() + if (srcBottom < bottom) overlap else 0f)
                    target.drawBitmap(tile, tileSourceRect, tileSeamDestination, tileCompositePaint)
                    if (profileDetails) tileCompositeNanos += System.nanoTime() - compositeStart
                    tileX++
                }
                tileY++
            }
            completed = true
            return true
        } finally {
            target.restoreToCount(save)
            val elapsed = System.nanoTime() - renderStart
            latestRasterBreakdown = rasterBreakdownTotal.snapshot()
            latestRegionRenderStats = RegionRenderStats(candidateTiles, polygonSkippedTiles,
                cacheHits, cacheMisses, tileRasterNanos, cacheLookupNanos, tileCompositeNanos, elapsed)
            diagnosticRenderCalls++
            if (!completed) diagnosticFailedRenderCalls++
            diagnosticCandidateTiles += candidateTiles.toLong()
            diagnosticPolygonSkippedTiles += polygonSkippedTiles.toLong()
            diagnosticCacheHits += cacheHits.toLong()
            diagnosticCacheMisses += cacheMisses.toLong()
            diagnosticTileRasterNanos += tileRasterNanos
            diagnosticCacheLookupNanos += cacheLookupNanos
            diagnosticTileCompositeNanos += tileCompositeNanos
            if (elapsed > diagnosticMaxRenderNanos) diagnosticMaxRenderNanos = elapsed
            diagnosticTotalRenderNanos += elapsed
        }
    }

    /** Allocation-free separating-axis test for a convex viewport quad and tile rectangle. */
    private fun tileIntersectsPolygon(polygon: FloatArray, left: Float, top: Float, right: Float, bottom: Float): Boolean {
        if (polygon.size < 8) return true
        // Rectangle axes.
        var polygonMin = Float.POSITIVE_INFINITY
        var polygonMax = Float.NEGATIVE_INFINITY
        for (i in 0 until 4) { val v = polygon[i * 2]; polygonMin = minOf(polygonMin, v); polygonMax = maxOf(polygonMax, v) }
        if (polygonMax < left || polygonMin > right) return false
        polygonMin = Float.POSITIVE_INFINITY; polygonMax = Float.NEGATIVE_INFINITY
        for (i in 0 until 4) { val v = polygon[i * 2 + 1]; polygonMin = minOf(polygonMin, v); polygonMax = maxOf(polygonMax, v) }
        if (polygonMax < top || polygonMin > bottom) return false

        // Normals of the four polygon edges are the remaining SAT axes.
        for (i in 0 until 4) {
            val j = (i + 1) and 3
            val dx = polygon[j * 2] - polygon[i * 2]
            val dy = polygon[j * 2 + 1] - polygon[i * 2 + 1]
            val axisX = -dy
            val axisY = dx
            var pMin = Float.POSITIVE_INFINITY
            var pMax = Float.NEGATIVE_INFINITY
            for (v in 0 until 4) {
                val projection = polygon[v * 2] * axisX + polygon[v * 2 + 1] * axisY
                pMin = minOf(pMin, projection); pMax = maxOf(pMax, projection)
            }
            val r0 = left * axisX + top * axisY
            val r1 = right * axisX + top * axisY
            val r2 = right * axisX + bottom * axisY
            val r3 = left * axisX + bottom * axisY
            val rMin = minOf(minOf(r0, r1), minOf(r2, r3))
            val rMax = maxOf(maxOf(r0, r1), maxOf(r2, r3))
            if (pMax < rMin || rMax < pMin) return false
        }
        return true
    }

    /** Invalidate cached tiles intersecting a changed document-space rectangle. */
    @Synchronized
    fun invalidateRegionCache(tree: LayerTree, left: Int, top: Int, right: Int, bottom: Int) {
        if (right <= left || bottom <= top) return
        val firstX = left.coerceAtLeast(0) / REGION_TILE_SIZE
        val firstY = top.coerceAtLeast(0) / REGION_TILE_SIZE
        val lastX = (right - 1).coerceAtLeast(0) / REGION_TILE_SIZE
        val lastY = (bottom - 1).coerceAtLeast(0) / REGION_TILE_SIZE
        val iterator = regionTiles.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            val key = entry.key
            if (key.tree === tree && key.tileX in firstX..lastX && key.tileY in firstY..lastY) {
                val bitmap = entry.value
                iterator.remove()
                regionTileBytes = (regionTileBytes - bitmap.allocationByteCount.toLong()).coerceAtLeast(0L)
                diagnosticLocalizedInvalidations++
                recycleOrPoolRegionTile(bitmap)
            }
        }
    }

    /** Drop all cached tiles for one document, e.g. after a structural layer edit. */
    @Synchronized
    fun invalidateTreeRegionCache(tree: LayerTree) {
        val iterator = regionTiles.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key.tree === tree) {
                val bitmap = entry.value
                iterator.remove()
                regionTileBytes = (regionTileBytes - bitmap.allocationByteCount.toLong()).coerceAtLeast(0L)
                diagnosticTreeInvalidations++
                recycleOrPoolRegionTile(bitmap)
            }
        }
    }

    /**
     * Stable-enough 64-bit signature for visible tree content. Bitmap generation IDs
     * change when Android drawing APIs mutate pixels; model properties and adjustment
     * curves are mixed in as well. This lets the viewport cache detect edits without
     * requiring every existing editor mutation path to remember a manual revision bump.
     */
    @Synchronized
    fun contentRevision(tree: LayerTree): Long {
        var hash = -0x340d631b7bdddcdbL // FNV-1a offset basis
        fun add(value: Long) { hash = (hash xor value) * 0x100000001b3L }
        fun addString(value: String?) { add(value?.hashCode()?.toLong() ?: 0L) }
        fun addBitmap(bitmap: Bitmap?) {
            if (bitmap == null || bitmap.isRecycled) { add(0L); return }
            // Pixel generations are intentionally excluded: Stage 15F invalidates
            // the touched tiles explicitly after raster edits. Keeping dimensions here
            // still detects layer replacement/resizing without forcing a global cache miss
            // after every brush stroke.
            add(bitmap.width.toLong()); add(bitmap.height.toLong())
        }
        // Safety net: any pixel mutation changes the generation id, so a tool that forgets to evict its
        // tiles can no longer leave a stale picture on screen (reopened projects looked un-editable).
        fun addPixelGeneration(bitmap: Bitmap?) { if (bitmap != null && !bitmap.isRecycled) add(bitmap.generationId.toLong()) }
        val transformValues = revisionTransformValues
        fun visit(nodes: List<LayerNode>) {
            add(nodes.size.toLong())
            nodes.forEach { node ->
                add(node.javaClass.name.hashCode().toLong())
                add(if (node.visible) 1L else 0L); add(node.opacity.toBits().toLong())
                add(if (node.clipToBelow) 1L else 0L); add(if (node.referenceLayer) 1L else 0L)
                add(if (node.maskEnabled) 1L else 0L); addBitmap(node.maskBitmap)
                when (node) {
                    is LayerLeaf -> {
                        val layer = node.layer
                        addString(layer.stableId); addString(layer.name); addString(layer.blendMode.name)
                        addString(layer.fx.name); addString(layer.screenTone.name)
                        add(if (layer.locked) 1L else 0L); add(if (layer.alphaLocked) 1L else 0L)
                        layer.transform.getValues(transformValues)
                        transformValues.forEach { add(it.toBits().toLong()) }
                        val repeat = layer.repeatTransform
                        addString(repeat.mode); add(if (repeat.repeatX) 1L else 0L); add(if (repeat.repeatY) 1L else 0L)
                        add(repeat.phaseX.toLong()); add(repeat.phaseY.toLong())
                        when (layer) {
                            is PaintLayer -> { addBitmap(layer.bitmap); addPixelGeneration(layer.bitmap); addString(layer.role); add(if (layer.clipToBase) 1L else 0L) }
                            is ImageLayer -> {
                                addBitmap(layer.bitmap); addPixelGeneration(layer.bitmap)
                                add(layer.bounds.left.toBits().toLong()); add(layer.bounds.top.toBits().toLong())
                                add(layer.bounds.right.toBits().toLong()); add(layer.bounds.bottom.toBits().toLong())
                                addString(layer.textData)
                            }
                        }
                    }
                    is LayerFolder -> { addString(node.name); addString(node.blendMode.name); add(if (node.collapsed) 1L else 0L); visit(node.children) }
                    is AdjustmentLayerNode -> {
                        addString(node.name); addString(node.kind.name); add(node.hue.toBits().toLong()); add(node.saturation.toBits().toLong())
                        add(node.masterCurve.contentHashCode().toLong()); add(node.redCurve.contentHashCode().toLong())
                        add(node.greenCurve.contentHashCode().toLong()); add(node.blueCurve.contentHashCode().toLong())
                    }
                }
            }
        }
        visit(tree.roots)
        return hash
    }

    fun render(tree: LayerTree, target: Canvas, width: Int, height: Int) {
        renderNodes(tree.roots, target, width, height)
    }

    /**
     * Stage 15A region-rendering foundation. Coordinates are in document pixels;
     * target is a tile-sized Canvas whose (0,0) represents documentLeft/documentTop.
     * The existing layer is drawn directly through a translated/clipped Canvas, so
     * no document-sized intermediate bitmap is created for this leaf operation.
     *
     * This deliberately handles one leaf only. Folder stacks, clipping coverage and
     * adjustment nodes are wired in later Stage 15 steps after region semantics are
     * established and can be compared against the full-frame renderer.
     */
    @Synchronized
    fun renderLeafRegion(
        layer: CanvasElement,
        target: Canvas,
        documentLeft: Int,
        documentTop: Int,
        regionWidth: Int,
        regionHeight: Int
    ) {
        require(documentLeft >= 0 && documentTop >= 0) { "Region origin must be inside the document" }
        require(regionWidth > 0 && regionHeight > 0) { "Region dimensions must be positive" }
        val oldOpacity = layer.opacity
        val oldBlend = layer.blendMode
        val saveCount = target.save()
        try {
            target.clipRect(0f, 0f, regionWidth.toFloat(), regionHeight.toFloat())
            target.translate(-documentLeft.toFloat(), -documentTop.toFloat())
            // Match renderLeaf(): node opacity and blend mode are applied by the
            // enclosing compositor, not baked into the leaf's source pixels.
            layer.opacity = 1f
            layer.blendMode = LayerBlendMode.NORMAL
            // CanvasElement.draw may set alpha/filter/blend state on the supplied
            // Paint. Normalize the state before every leaf so reuse cannot leak a
            // previous layer's settings into this layer.
            regionLeafPaint.alpha = 255
            regionLeafPaint.isFilterBitmap = true
            regionLeafPaint.colorFilter = null
            regionLeafPaint.xfermode = null
            regionLeafPaint.shader = null
            regionLeafPaint.pathEffect = null
            regionLeafPaint.maskFilter = null
            regionLeafPaint.typeface = null
            regionLeafPaint.textAlign = android.graphics.Paint.Align.LEFT
            layer.draw(target, regionLeafPaint)
        } finally {
            layer.opacity = oldOpacity
            layer.blendMode = oldBlend
            target.restoreToCount(saveCount)
        }
    }

    /**
     * Stage 15B: render a region of a layer tree, including nested folders, folder
     * opacity/blend, masks and clipping-to-below. The target canvas is tile-sized and
     * its origin (0,0) represents documentLeft/documentTop in document pixel space.
     *
     * Adjustment nodes are applied to the accumulated pixels in this region, matching
     * the full-frame renderer's sibling-stack semantics.
     */
    @Synchronized
    fun renderRegion(
        tree: LayerTree,
        target: Canvas,
        documentWidth: Int,
        documentHeight: Int,
        documentLeft: Int,
        documentTop: Int,
        regionWidth: Int,
        regionHeight: Int
    ): Boolean {
        require(documentWidth > 0 && documentHeight > 0)
        require(documentLeft >= 0 && documentTop >= 0 && regionWidth > 0 && regionHeight > 0)
        require(documentLeft + regionWidth <= documentWidth && documentTop + regionHeight <= documentHeight) {
            "Requested region exceeds document bounds"
        }
        return renderRegionWithPlan(tree, target, documentWidth, documentHeight,
            documentLeft, documentTop, regionWidth, regionHeight, RegionTraversalPlan(tree.roots))
    }

    /** Internal entry point used by cached viewport rendering to share one plan across tile misses. */
    private fun renderRegionWithPlan(
        tree: LayerTree, target: Canvas, documentWidth: Int, documentHeight: Int,
        documentLeft: Int, documentTop: Int, regionWidth: Int, regionHeight: Int,
        traversalPlan: RegionTraversalPlan
    ): Boolean {
        val breakdown = MutableRegionRasterBreakdown(detailedProfilingEnabled)
        renderNodesRegion(tree.roots, target, documentWidth, documentHeight,
            documentLeft, documentTop, regionWidth, regionHeight, traversalPlan, breakdown)
        latestRasterBreakdown = breakdown.snapshot()
        return true
    }

    /**
     * Stage 15G diagnostic: compare the full-frame renderer with direct and cached
     * region rendering. Intended only for small test fixtures (maximum 1024px per
     * document dimension); it deliberately allocates a full reference bitmap.
     * Use regions crossing 255/256px tile boundaries and fixtures containing masks,
     * nested folders, clipping and adjustment nodes.
     */
    @Synchronized
    fun validateRegionAgainstFullFrame(
        tree: LayerTree, documentWidth: Int, documentHeight: Int,
        documentLeft: Int, documentTop: Int, regionWidth: Int, regionHeight: Int,
        tolerancePerChannel: Int = 0
    ): RegionRenderValidation {
        require(documentWidth in 1..1024 && documentHeight in 1..1024) {
            "Validation is restricted to small fixtures (maximum 1024x1024)"
        }
        require(documentLeft >= 0 && documentTop >= 0 && regionWidth > 0 && regionHeight > 0 &&
            documentLeft + regionWidth <= documentWidth && documentTop + regionHeight <= documentHeight)
        require(tolerancePerChannel in 0..255)

        val full = Bitmap.createBitmap(documentWidth, documentHeight, Bitmap.Config.ARGB_8888)
        val direct = Bitmap.createBitmap(regionWidth, regionHeight, Bitmap.Config.ARGB_8888)
        val cached = Bitmap.createBitmap(regionWidth, regionHeight, Bitmap.Config.ARGB_8888)
        try {
            invalidateTreeRegionCache(tree)
            renderNodes(tree.roots, Canvas(full), documentWidth, documentHeight)
            check(renderRegion(tree, Canvas(direct), documentWidth, documentHeight,
                documentLeft, documentTop, regionWidth, regionHeight))
            check(renderCachedRegion(tree, Canvas(cached), documentWidth, documentHeight,
                documentLeft, documentTop, regionWidth, regionHeight, Long.MIN_VALUE))

            val expected = IntArray(regionWidth * regionHeight)
            val directPixels = IntArray(expected.size)
            val cachedPixels = IntArray(expected.size)
            full.getPixels(expected, 0, regionWidth, documentLeft, documentTop, regionWidth, regionHeight)
            direct.getPixels(directPixels, 0, regionWidth, 0, 0, regionWidth, regionHeight)
            cached.getPixels(cachedPixels, 0, regionWidth, 0, 0, regionWidth, regionHeight)
            var directMismatch = 0
            var cachedMismatch = 0
            var maxError = 0
            fun error(a: Int, b: Int): Int {
                val alpha = kotlin.math.abs(((a ushr 24) and 255) - ((b ushr 24) and 255))
                val red = kotlin.math.abs(((a ushr 16) and 255) - ((b ushr 16) and 255))
                val green = kotlin.math.abs(((a ushr 8) and 255) - ((b ushr 8) and 255))
                val blue = kotlin.math.abs((a and 255) - (b and 255))
                return maxOf(alpha, red, green, blue)
            }
            for (i in expected.indices) {
                val directError = error(expected[i], directPixels[i])
                val cachedError = error(expected[i], cachedPixels[i])
                maxError = maxOf(maxError, directError, cachedError)
                if (directError > tolerancePerChannel) directMismatch++
                if (cachedError > tolerancePerChannel) cachedMismatch++
            }
            return RegionRenderValidation(expected.size, directMismatch, cachedMismatch, maxError)
        } finally {
            invalidateTreeRegionCache(tree)
            if (!full.isRecycled) full.recycle()
            if (!direct.isRecycled) direct.recycle()
            if (!cached.isRecycled) cached.recycle()
        }
    }

    private fun renderLeafRegionBitmap(
        layer: CanvasElement, documentLeft: Int, documentTop: Int, regionWidth: Int, regionHeight: Int
    ): Bitmap = acquire(regionWidth, regionHeight).also { bitmap ->
        try {
            // One renderer-owned Canvas is rebound to each scratch bitmap. Always
            // detach it before the bitmap can return to the pool or be recycled.
            regionLeafCanvas.setBitmap(bitmap)
            try {
                renderLeafRegion(layer, regionLeafCanvas, documentLeft, documentTop, regionWidth, regionHeight)
            } finally {
                regionLeafCanvas.setBitmap(null)
            }
        } catch (t: Throwable) {
            release(bitmap)
            throw t
        }
    }

    /** Apply a node mask using the same document-space sampling transform as full-frame rendering. */
    private fun applyNodeMaskRegion(
        node: LayerNode, content: Bitmap, documentWidth: Int, documentHeight: Int,
        documentLeft: Int, documentTop: Int
    ) {
        if (!node.maskEnabled) return
        val mask = node.maskBitmap?.takeUnless { it.isRecycled } ?: return

        // Use the exact same document-wide mask mapping as applyNodeMask(). Cropping
        // and independently scaling a mask per tile changes the sampling ratio at
        // tile edges and can create visible seams. Drawing the full mask into the
        // tile's document-space destination preserves one global sampling transform.
        regionMaskPaint.xfermode = regionDstInXfermode
        regionMaskDestination.set(0, 0, documentWidth, documentHeight)
        try {
            regionMaskCanvas.setBitmap(content)
            val save = regionMaskCanvas.save()
            try {
                regionMaskCanvas.translate(-documentLeft.toFloat(), -documentTop.toFloat())
                regionMaskCanvas.drawBitmap(mask, null, regionMaskDestination, regionMaskPaint)
            } finally {
                regionMaskCanvas.restoreToCount(save)
            }
        } finally {
            regionMaskCanvas.setBitmap(null)
            regionMaskPaint.xfermode = null
        }
    }

    /** Region-only mask helper reuses the mask Paint/Canvas and always detaches the bitmap. */
    private fun applyRegionMask(content: Bitmap, mask: Bitmap) {
        regionMaskPaint.xfermode = regionDstInXfermode
        regionMaskDestination.set(0, 0, content.width, content.height)
        try {
            regionMaskCanvas.setBitmap(content)
            regionMaskCanvas.drawBitmap(mask, null, regionMaskDestination, regionMaskPaint)
        } finally {
            regionMaskCanvas.setBitmap(null)
            regionMaskPaint.xfermode = null
        }
    }

    /** Region sibling compositing reuses one Paint while preserving blend and opacity. */
    private fun compositeRegion(target: Canvas, bitmap: Bitmap, mode: LayerBlendMode, opacity: Float) {
        regionCompositePaint.alpha = (opacity.coerceIn(0f, 1f) * 255f).toInt()
        LayerBlendMode.clearFrom(regionCompositePaint)
        mode.applyTo(regionCompositePaint)
        try {
            target.drawBitmap(bitmap, 0f, 0f, regionCompositePaint)
        } finally {
            LayerBlendMode.clearFrom(regionCompositePaint)
        }
    }

    /** Region-only opacity copy reuses one Paint and Canvas instead of allocating them per layer. */
    private fun copyWithOpacityRegion(source: Bitmap, opacity: Float): Bitmap {
        val copy = acquire(source.width, source.height)
        regionOpacityPaint.alpha = (opacity.coerceIn(0f, 1f) * 255f).toInt()
        try {
            regionOpacityCanvas.setBitmap(copy)
            try {
                regionOpacityCanvas.drawBitmap(source, 0f, 0f, regionOpacityPaint)
            } finally {
                regionOpacityCanvas.setBitmap(null)
                regionOpacityPaint.alpha = 255
            }
            return copy
        } catch (t: Throwable) {
            release(copy)
            throw t
        }
    }

    private fun renderNodesRegion(
        nodes: List<LayerNode>, target: Canvas?, documentWidth: Int, documentHeight: Int,
        documentLeft: Int, documentTop: Int, regionWidth: Int, regionHeight: Int,
        traversalPlan: RegionTraversalPlan, breakdown: MutableRegionRasterBreakdown,
        outputBitmap: Bitmap? = null
    ) {
        // An isolated folder already owns a tile-sized content surface. Use that
        // surface as this sibling stack's working target instead of acquiring a
        // second bitmap and copying the finished stack back into the folder surface.
        val ownsWorking = outputBitmap == null
        val working = outputBitmap ?: acquire(regionWidth, regionHeight)
        if (outputBitmap != null) outputBitmap.eraseColor(android.graphics.Color.TRANSPARENT)
        try {
            val workingCanvas = Canvas(working)
            var clipBase: Bitmap? = null
            try {
                val orderedNodes = traversalPlan.nodes(nodes)
                for (nodeIndex in orderedNodes.indices) {
                    val node = orderedNodes[nodeIndex]
                    if (node is AdjustmentLayerNode) {
                        val started = if (breakdown.enabled) System.nanoTime() else 0L
                        applyAdjustmentRegionInPlace(working, node, documentWidth, documentHeight,
                            documentLeft, documentTop)
                        if (breakdown.enabled) breakdown.adjustmentNanos += System.nanoTime() - started
                        if (breakdown.enabled) breakdown.adjustmentCount++
                        continue
                    }
                    val current = when (node) {
                        is LayerLeaf -> {
                            val started = if (breakdown.enabled) System.nanoTime() else 0L
                            val bitmap = renderLeafRegionBitmap(node.layer, documentLeft, documentTop, regionWidth, regionHeight)
                            if (breakdown.enabled) breakdown.leafRasterNanos += System.nanoTime() - started
                            if (breakdown.enabled) breakdown.leafCount++
                            bitmap
                        }
                        is LayerFolder -> {
                            val started = if (breakdown.enabled) System.nanoTime() else 0L
                            val bitmap = renderFolderRegion(node, workingCanvas, documentWidth, documentHeight,
                                documentLeft, documentTop, regionWidth, regionHeight, traversalPlan, breakdown)
                            if (breakdown.enabled) breakdown.folderNanos += System.nanoTime() - started
                            if (breakdown.enabled) breakdown.folderCount++
                            bitmap
                        }
                        is AdjustmentLayerNode -> working // handled above
                    }
                    if (node is LayerFolder && node.blendMode == FolderBlendMode.PASS_THROUGH &&
                        node.opacity >= .999f && !node.clipToBelow && !(node.maskEnabled && node.maskBitmap != null)) {
                        clipBase?.let(::release)
                        // A fully opaque pass-through folder's coverage is already
                        // represented by this bitmap. Transfer ownership instead of
                        // allocating and copying another tile-sized surface.
                        if (node.opacity >= 1f) clipBase = current
                        else {
                            clipBase = copyWithOpacityRegion(current, node.opacity)
                            release(current)
                        }
                        continue
                    }
                    var currentRetainedAsClipBase = false
                    try {
                        var maskStarted = if (breakdown.enabled) System.nanoTime() else 0L
                        applyNodeMaskRegion(node, current, documentWidth, documentHeight, documentLeft, documentTop)
                        if (node.maskEnabled && node.maskBitmap != null) {
                            if (breakdown.enabled) breakdown.maskNanos += System.nanoTime() - maskStarted
                            if (breakdown.enabled) breakdown.maskCount++
                        }
                        if (node.clipToBelow) {
                            val base = clipBase
                            if (base == null) current.eraseColor(android.graphics.Color.TRANSPARENT)
                            else {
                                maskStarted = if (breakdown.enabled) System.nanoTime() else 0L
                                applyRegionMask(current, base)
                                if (breakdown.enabled) breakdown.maskNanos += System.nanoTime() - maskStarted
                                if (breakdown.enabled) breakdown.maskCount++
                            }
                        } else {
                            clipBase?.let(::release)
                            if (node.opacity >= 1f) {
                                // The compositing draw does not mutate its source. Keep
                                // this opaque tile as the next clipping base and transfer
                                // its ownership out of the per-node finally block.
                                clipBase = current
                                currentRetainedAsClipBase = true
                            } else {
                                clipBase = copyWithOpacityRegion(current, node.opacity)
                            }
                        }
                        val compositeStarted = if (breakdown.enabled) System.nanoTime() else 0L
                        compositeRegion(workingCanvas, current,
                            if (node is LayerLeaf) node.layer.blendMode else folderBlend((node as LayerFolder).blendMode),
                            node.opacity)
                        if (breakdown.enabled) breakdown.compositeNanos += System.nanoTime() - compositeStarted
                        if (breakdown.enabled) breakdown.compositeCount++
                    } finally {
                        if (!currentRetainedAsClipBase) release(current)
                    }
                }
            } finally { clipBase?.let(::release) }
            if (ownsWorking) {
                regionTargetPaint.alpha = 255
                regionTargetPaint.xfermode = null
                target?.drawBitmap(working, 0f, 0f, regionTargetPaint)
            }
        } finally {
            if (ownsWorking) release(working)
        }
    }

    private fun renderFolderRegion(
        folder: LayerFolder, parentTarget: Canvas, documentWidth: Int, documentHeight: Int,
        documentLeft: Int, documentTop: Int, regionWidth: Int, regionHeight: Int,
        traversalPlan: RegionTraversalPlan, breakdown: MutableRegionRasterBreakdown
    ): Bitmap {
        val content = acquire(regionWidth, regionHeight)
        try {
            val passThrough = folder.blendMode == FolderBlendMode.PASS_THROUGH &&
                folder.opacity >= .999f && !folder.clipToBelow &&
                !(folder.maskEnabled && folder.maskBitmap != null)
            if (passThrough) {
                renderNodesRegion(folder.children, parentTarget, documentWidth, documentHeight,
                    documentLeft, documentTop, regionWidth, regionHeight, traversalPlan, breakdown)
                renderAlphaTreeRegion(folder.children, content, documentWidth, documentHeight,
                    documentLeft, documentTop, regionWidth, regionHeight, traversalPlan, breakdown)
            } else {
                renderNodesRegion(folder.children, null, documentWidth, documentHeight,
                    documentLeft, documentTop, regionWidth, regionHeight, traversalPlan, breakdown,
                    outputBitmap = content)
            }
            return content
        } catch (t: Throwable) {
            release(content)
            throw t
        }
    }

    /**
     * Alpha-source eligibility is precomputed by RegionTraversalPlan. Adjustment-only
     * and empty subtrees are transparent in this coverage pass, so they can be skipped
     * without repeatedly walking their descendants or changing clipping-base semantics.
     */
    /** Region counterpart of renderAlphaTree; computes clipping coverage without color blending. */
    private fun renderAlphaTreeRegion(
        nodes: List<LayerNode>, output: Bitmap, documentWidth: Int, documentHeight: Int,
        documentLeft: Int, documentTop: Int, regionWidth: Int, regionHeight: Int,
        traversalPlan: RegionTraversalPlan, breakdown: MutableRegionRasterBreakdown
    ) {
        output.eraseColor(android.graphics.Color.TRANSPARENT)
        var clipBase: Bitmap? = null
        var adjustmentCoverageScratch: Bitmap? = null
        try {
            val orderedNodes = traversalPlan.nodes(nodes)
            for (nodeIndex in orderedNodes.indices) {
                val node = orderedNodes[nodeIndex]
                if (node is LayerFolder && !traversalPlan.hasAlphaSource(node.children)) {
                    // Empty and adjustment-only folders have transparent alpha coverage.
                    // Avoid allocating a nested tile bitmap just to render transparent pixels.
                    // A non-clipped transparent node still resets the clipping base; a clipped
                    // transparent node leaves the previous base untouched.
                    if (!node.clipToBelow) {
                        clipBase?.let(::release)
                        clipBase = null
                    }
                    continue
                }
                val coverage = when (node) {
                    is LayerLeaf -> {
                        val started = if (breakdown.enabled) System.nanoTime() else 0L
                        val bitmap = renderLeafRegionBitmap(node.layer, documentLeft, documentTop, regionWidth, regionHeight)
                        if (breakdown.enabled) breakdown.leafRasterNanos += System.nanoTime() - started
                        if (breakdown.enabled) breakdown.leafCount++
                        bitmap
                    }
                    // Adjustment nodes contribute transparent coverage. Reuse one
                    // cleared surface for every adjustment in this sibling stack.
                    is AdjustmentLayerNode -> (adjustmentCoverageScratch
                        ?: acquire(regionWidth, regionHeight).also { adjustmentCoverageScratch = it })
                        .also { it.eraseColor(android.graphics.Color.TRANSPARENT) }
                    is LayerFolder -> acquire(regionWidth, regionHeight).also { nested ->
                        try { renderAlphaTreeRegion(node.children, nested, documentWidth, documentHeight,
                            documentLeft, documentTop, regionWidth, regionHeight, traversalPlan, breakdown) }
                        catch (t: Throwable) { release(nested); throw t }
                    }
                }
                var coverageRetainedAsClipBase = false
                try {
                    val maskStarted = if (breakdown.enabled) System.nanoTime() else 0L
                    applyNodeMaskRegion(node, coverage, documentWidth, documentHeight, documentLeft, documentTop)
                    if (node.maskEnabled && node.maskBitmap != null) {
                        if (breakdown.enabled) breakdown.maskNanos += System.nanoTime() - maskStarted
                        if (breakdown.enabled) breakdown.maskCount++
                    }
                    if (node.clipToBelow) {
                        val base = clipBase
                        if (base == null) coverage.eraseColor(android.graphics.Color.TRANSPARENT)
                        else {
                            applyRegionMask(coverage, base)
                            if (breakdown.enabled) breakdown.maskCount++
                        }
                    } else {
                        clipBase?.let(::release)
                        if (node.opacity >= 1f && node !is AdjustmentLayerNode) {
                            // Coverage is composited read-only, so an opaque leaf or
                            // folder surface can itself remain the clipping base.
                            // Adjustment coverage is shared scratch and must not escape.
                            clipBase = coverage
                            coverageRetainedAsClipBase = true
                        } else {
                            clipBase = copyWithOpacityRegion(coverage, node.opacity)
                        }
                    }
                    regionAlphaPaint.alpha = (node.opacity.coerceIn(0f, 1f) * 255f).toInt()
                    regionAlphaPaint.xfermode = null
                    regionAlphaCanvas.setBitmap(output)
                    val alphaCompositeStarted = if (breakdown.enabled) System.nanoTime() else 0L
                    try {
                        regionAlphaCanvas.drawBitmap(coverage, 0f, 0f, regionAlphaPaint)
                        if (breakdown.enabled) breakdown.alphaCoverageNanos += System.nanoTime() - alphaCompositeStarted
                    } finally {
                        regionAlphaCanvas.setBitmap(null)
                    }
                } finally {
                    if (node !is AdjustmentLayerNode && !coverageRetainedAsClipBase) release(coverage)
                }
            }
        } finally {
            clipBase?.let(::release)
            adjustmentCoverageScratch?.let(::release)
        }
    }

    internal fun renderNodes(nodes: List<LayerNode>, target: Canvas, width: Int, height: Int) {
        // Render this sibling stack into a transparent working surface. Adjustment nodes
        // can therefore modify the accumulated pixels below them without touching sources.
        val working = acquire(width, height)
        try {
            val workingCanvas = Canvas(working)
            var clipBase: Bitmap? = null
            try {
                nodes.forEach { node ->
                    if (!node.visible) return@forEach
                    if (node is AdjustmentLayerNode) {
                        // One reusable-sized pixel array handles transform, mask and opacity.
                        applyAdjustmentInPlace(working, node)
                        return@forEach
                    }
                    val current = when (node) {
                        is LayerLeaf -> renderLeaf(node.layer, width, height)
                        is LayerFolder -> renderFolder(node, workingCanvas, width, height)
                        is AdjustmentLayerNode -> working
                    }
                    if (node is LayerFolder && node.blendMode == FolderBlendMode.PASS_THROUGH &&
                        node.opacity >= .999f && !node.clipToBelow && !(node.maskEnabled && node.maskBitmap != null)) {
                        // renderFolder already drew pass-through children into working;
                        // retain its alpha coverage for following clipped siblings.
                        clipBase?.let(::release)
                        clipBase = copyWithOpacity(current, node.opacity)
                        release(current)
                        return@forEach
                    }
                    try {
                        applyNodeMask(node, current)
                        if (node.clipToBelow) {
                            val base = clipBase
                            if (base == null) current.eraseColor(android.graphics.Color.TRANSPARENT)
                            else applyMask(current, base)
                        } else {
                            clipBase?.let(::release)
                            clipBase = copyWithOpacity(current, node.opacity)
                        }
                        composite(workingCanvas, current,
                            if (node is LayerLeaf) node.layer.blendMode else folderBlend((node as LayerFolder).blendMode),
                            node.opacity)
                    } finally { release(current) }
                }
            } finally { clipBase?.let(::release) }
            target.drawBitmap(working, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } finally { release(working) }
    }

    /**
     * Applies an adjustment to a tile-sized accumulated surface while sampling its
     * mask in document coordinates. Scratch pixel and mask arrays are bounded to
     * 128 output rows; no full-document pixel array is allocated.
     */
    private fun applyAdjustmentRegionInPlace(
        bitmap: Bitmap, adjustment: AdjustmentLayerNode,
        documentWidth: Int, documentHeight: Int, documentLeft: Int, documentTop: Int
    ) {
        val w = bitmap.width
        val h = bitmap.height
        val tileRows = 128
        val mask = if (adjustment.maskEnabled) adjustment.maskBitmap?.takeUnless { it.isRecycled } else null
        val amount = adjustment.opacity.coerceIn(0f, 1f)
        val master = adjustment.masterCurve
        val red = adjustment.redCurve
        val green = adjustment.greenCurve
        val blue = adjustment.blueCurve
        val hsv = FloatArray(3)
        fun sample(curve: FloatArray, value: Float): Float =
            curve[(value.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)].coerceIn(0f, 1f)

        val maskLeft = if (mask == null) 0 else
            (documentLeft.toLong() * mask.width / documentWidth).toInt().coerceIn(0, mask.width - 1)
        val maskRight = if (mask == null) 0 else
            (((documentLeft + w).toLong() * mask.width + documentWidth - 1) / documentWidth)
                .toInt().coerceIn(maskLeft + 1, mask.width)
        val maskWidth = (maskRight - maskLeft).coerceAtLeast(1)

        var top = 0
        while (top < h) {
            val rows = minOf(tileRows, h - top)
            val pixels = IntArray(w * rows)
            bitmap.getPixels(pixels, 0, w, 0, top, w, rows)

            val globalTop = documentTop + top
            val maskTop = if (mask == null) 0 else
                (globalTop.toLong() * mask.height / documentHeight).toInt().coerceIn(0, mask.height - 1)
            val maskBottom = if (mask == null) 0 else
                (((globalTop + rows).toLong() * mask.height + documentHeight - 1) / documentHeight)
                    .toInt().coerceIn(maskTop + 1, mask.height)
            val maskRows = (maskBottom - maskTop).coerceAtLeast(1)
            val maskPixels = if (mask != null) IntArray(maskWidth * maskRows).also {
                mask.getPixels(it, 0, maskWidth, maskLeft, maskTop, maskWidth, maskRows)
            } else null

            for (localY in 0 until rows) {
                val documentY = globalTop + localY
                val maskY = if (mask == null || maskPixels == null) 0 else
                    ((documentY.toLong() * mask.height / documentHeight).toInt() - maskTop)
                        .coerceIn(0, maskRows - 1)
                for (localX in 0 until w) {
                    val i = localY * w + localX
                    val original = pixels[i]
                    val alpha = android.graphics.Color.alpha(original)
                    if (alpha == 0) continue
                    var r = android.graphics.Color.red(original) / 255f
                    var g = android.graphics.Color.green(original) / 255f
                    var b = android.graphics.Color.blue(original) / 255f
                    if (adjustment.kind == AdjustmentKind.CURVES) {
                        r = sample(red, sample(master, r))
                        g = sample(green, sample(master, g))
                        b = sample(blue, sample(master, b))
                    } else {
                        android.graphics.Color.RGBToHSV((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt(), hsv)
                        hsv[0] = (hsv[0] + adjustment.hue + 360f) % 360f
                        hsv[1] = (hsv[1] * (1f + adjustment.saturation / 100f)).coerceIn(0f, 1f)
                        val transformed = android.graphics.Color.HSVToColor(alpha, hsv)
                        r = android.graphics.Color.red(transformed) / 255f
                        g = android.graphics.Color.green(transformed) / 255f
                        b = android.graphics.Color.blue(transformed) / 255f
                    }
                    val transformed = android.graphics.Color.argb(alpha,
                        (r * 255).toInt().coerceIn(0, 255),
                        (g * 255).toInt().coerceIn(0, 255),
                        (b * 255).toInt().coerceIn(0, 255))
                    val maskAmount = if (mask == null || maskPixels == null) 1f else {
                        val documentX = documentLeft + localX
                        val maskX = ((documentX.toLong() * mask.width / documentWidth).toInt() - maskLeft)
                            .coerceIn(0, maskWidth - 1)
                        android.graphics.Color.alpha(maskPixels[maskY * maskWidth + maskX]) / 255f
                    }
                    pixels[i] = blendArgb(original, transformed, amount * maskAmount)
                }
            }
            bitmap.setPixels(pixels, 0, w, 0, top, w, rows)
            top += rows
        }
    }

    private fun applyAdjustmentInPlace(bitmap: Bitmap, adjustment: AdjustmentLayerNode) {
        val w = bitmap.width
        val h = bitmap.height
        // Process a bounded horizontal tile instead of allocating an IntArray for the
        // entire document. At 3000px wide, 128 rows use ~1.5 MiB rather than ~34 MiB.
        // Keep the tile height fixed so peak scratch memory is predictable on low-RAM phones.
        val tileRows = 128
        val mask = if (adjustment.maskEnabled) adjustment.maskBitmap?.takeUnless { it.isRecycled } else null
        val amount = adjustment.opacity.coerceIn(0f, 1f)
        val master = adjustment.masterCurve
        val red = adjustment.redCurve
        val green = adjustment.greenCurve
        val blue = adjustment.blueCurve
        val hsv = FloatArray(3)
        fun sample(curve: FloatArray, value: Float): Float =
            curve[(value.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)].coerceIn(0f, 1f)

        var top = 0
        while (top < h) {
            val rows = minOf(tileRows, h - top)
            val pixels = IntArray(w * rows)
            bitmap.getPixels(pixels, 0, w, 0, top, w, rows)

            // Read only the mask rows that correspond to this output tile. This avoids
            // holding a second full-resolution mask array alongside the pixel tile.
            val maskTop = if (mask == null) 0 else (top.toLong() * mask.height / h).toInt()
            val maskBottom = if (mask == null) 0 else (((top + rows).toLong() * mask.height + h - 1) / h).toInt().coerceAtMost(mask.height)
            val maskRows = (maskBottom - maskTop).coerceAtLeast(0)
            val maskPixels = if (mask != null && maskRows > 0)
                IntArray(mask.width * maskRows).also { mask.getPixels(it, 0, mask.width, 0, maskTop, mask.width, maskRows) }
            else null

            for (localY in 0 until rows) {
                val documentY = top + localY
                val maskY = if (mask == null || maskPixels == null) 0 else
                    ((documentY.toLong() * mask.height / h).toInt() - maskTop).coerceIn(0, maskRows - 1)
                for (x in 0 until w) {
                    val i = localY * w + x
                    val original = pixels[i]
                    val alpha = android.graphics.Color.alpha(original)
                    if (alpha == 0) continue
                    var r = android.graphics.Color.red(original) / 255f
                    var g = android.graphics.Color.green(original) / 255f
                    var b = android.graphics.Color.blue(original) / 255f
                    if (adjustment.kind == AdjustmentKind.CURVES) {
                        r = sample(red, sample(master, r))
                        g = sample(green, sample(master, g))
                        b = sample(blue, sample(master, b))
                    } else {
                        android.graphics.Color.RGBToHSV((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt(), hsv)
                        hsv[0] = (hsv[0] + adjustment.hue + 360f) % 360f
                        hsv[1] = (hsv[1] * (1f + adjustment.saturation / 100f)).coerceIn(0f, 1f)
                        val transformed = android.graphics.Color.HSVToColor(alpha, hsv)
                        r = android.graphics.Color.red(transformed) / 255f
                        g = android.graphics.Color.green(transformed) / 255f
                        b = android.graphics.Color.blue(transformed) / 255f
                    }
                    val transformed = android.graphics.Color.argb(alpha,
                        (r * 255).toInt().coerceIn(0, 255),
                        (g * 255).toInt().coerceIn(0, 255),
                        (b * 255).toInt().coerceIn(0, 255))
                    val maskAmount = if (mask == null || maskPixels == null) 1f else {
                        val mx = (x.toLong() * mask.width / w).toInt().coerceIn(0, mask.width - 1)
                        android.graphics.Color.alpha(maskPixels[maskY * mask.width + mx]) / 255f
                    }
                    pixels[i] = blendArgb(original, transformed, amount * maskAmount)
                }
            }
            bitmap.setPixels(pixels, 0, w, 0, top, w, rows)
            top += rows
        }
    }

    private fun blendArgb(a: Int, b: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        fun c(shift: Int) = (((a ushr shift) and 255) * (1f - t) + ((b ushr shift) and 255) * t).toInt().coerceIn(0,255)
        return (c(24) shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    private fun renderFolder(folder: LayerFolder, parentTarget: Canvas, width: Int, height: Int): Bitmap {
        val content = acquire(width, height)
        try {
            val passThrough = folder.blendMode == FolderBlendMode.PASS_THROUGH &&
                folder.opacity >= .999f && !folder.clipToBelow &&
                !(folder.maskEnabled && folder.maskBitmap != null)
            if (passThrough) {
                // Draw children once into the real parent. Build coverage separately below.
                renderNodes(folder.children, parentTarget, width, height)
                renderAlphaTree(folder.children, content, width, height)
            } else {
                renderNodes(folder.children, Canvas(content), width, height)
            }
            return content
        } catch (t: Throwable) {
            release(content)
            throw t
        }
    }

    /** Builds alpha coverage only; it never draws to the document/parent target. */
    private fun renderAlphaTree(nodes: List<LayerNode>, output: Bitmap, width: Int, height: Int) {
        output.eraseColor(android.graphics.Color.TRANSPARENT)
        var clipBase: Bitmap? = null
        try {
            nodes.forEach { node ->
                if (!node.visible) return@forEach
                val coverage = when (node) {
                    is LayerLeaf -> renderLeaf(node.layer, width, height)
                    is AdjustmentLayerNode -> acquire(width, height)
                    is LayerFolder -> acquire(width, height).also { nested ->
                        try { renderAlphaTree(node.children, nested, width, height) }
                        catch (t: Throwable) { release(nested); throw t }
                    }
                }
                try {
                    applyNodeMask(node, coverage)
                    if (node.clipToBelow) {
                        val base = clipBase
                        if (base == null) coverage.eraseColor(android.graphics.Color.TRANSPARENT)
                        else applyMask(coverage, base)
                    } else {
                        clipBase?.let(::release)
                        clipBase = copyWithOpacity(coverage, node.opacity)
                    }
                    // Coverage combines by source-over; blend color modes are deliberately ignored.
                    val alphaPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = (node.opacity.coerceIn(0f, 1f) * 255f).toInt()
                    }
                    Canvas(output).drawBitmap(coverage, 0f, 0f, alphaPaint)
                } finally { release(coverage) }
            }
        } finally { clipBase?.let(::release) }
    }

    private fun renderLeaf(layer: CanvasElement, width: Int, height: Int): Bitmap {
        val output = acquire(width, height)
        val oldOpacity = layer.opacity
        val oldBlend = layer.blendMode
        try {
            layer.opacity = 1f
            layer.blendMode = LayerBlendMode.NORMAL
            layer.draw(Canvas(output), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            return output
        } catch (t: Throwable) {
            release(output)
            throw t
        } finally {
            layer.opacity = oldOpacity
            layer.blendMode = oldBlend
        }
    }

    private fun applyNodeMask(node: LayerNode, content: Bitmap) {
        if (!node.maskEnabled) return
        val mask = node.maskBitmap ?: return
        if (mask.isRecycled) return
        // drawBitmap scales a differently-sized mask to the document bounds.
        applyMask(content, mask)
    }

    private fun copyWithOpacity(source: Bitmap, opacity: Float): Bitmap {
        val copy = acquire(source.width, source.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (opacity.coerceIn(0f, 1f) * 255f).toInt()
        }
        Canvas(copy).drawBitmap(source, 0f, 0f, paint)
        return copy
    }

    private fun applyMask(content: Bitmap, mask: Bitmap) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        try { Canvas(content).drawBitmap(mask, null, android.graphics.Rect(0, 0, content.width, content.height), paint) }
        finally { paint.xfermode = null }
    }

    private fun composite(target: Canvas, bitmap: Bitmap, mode: LayerBlendMode, opacity: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (opacity.coerceIn(0f, 1f) * 255f).toInt()
            mode.applyTo(this)
        }
        try { target.drawBitmap(bitmap, 0f, 0f, paint) }
        finally { paint.xfermode = null }
    }

    private fun folderBlend(mode: FolderBlendMode) = when (mode) {
        FolderBlendMode.PASS_THROUGH, FolderBlendMode.NORMAL -> LayerBlendMode.NORMAL
        FolderBlendMode.MULTIPLY -> LayerBlendMode.MULTIPLY
        FolderBlendMode.SCREEN -> LayerBlendMode.SCREEN
        FolderBlendMode.ADD -> LayerBlendMode.ADD
        FolderBlendMode.DARKEN -> LayerBlendMode.DARKEN
        FolderBlendMode.LIGHTEN -> LayerBlendMode.LIGHTEN
        FolderBlendMode.OVERLAY -> LayerBlendMode.OVERLAY
    }
}
