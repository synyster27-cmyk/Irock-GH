# Gallery reopen: strokes not appearing (tile-cache fix)

Symptom: after reopening an artwork from My Gallery, brush strokes (and Clear Layer / new layers)
do not show on the canvas. Only a brand-new canvas works.

Root cause: reopened projects always have a layer tree, so onDraw() renders through the 256px tile
cache (LayerTreeRenderer.renderCachedRegion). The cache key deliberately ignores bitmap pixel changes,
so every pixel edit must evict its tiles. commitBrushStroke() cleared `brushStrokePoints` BEFORE calling
invalidateBrushTiles(brushStrokePoints, ...), which returns early on an empty list, so nothing was evicted
and the stale (stroke-less) tiles stayed on screen. clearActiveLayer(), clearCanvas() and invert/flip
layer also never evicted tiles. New canvases have no tree and skip the cache, so they looked fine.

Fix (MemeCanvasView.kt):
- commitBrushStroke: invalidate tiles before clearing the points; evict the whole cache when ruler
  copies were applied or no points are available.
- clearActiveLayer, clearCanvas, invertActiveLayerColors, flipActiveLayer: invalidateAllCanvasTiles().

Not built/run here (no Android SDK). Verify on device: reopen an artwork -> draw, erase, Clear Layer,
add layer, draw, Back to Gallery, reopen.

## Follow-up: "Recovered" artworks
- GalleryStore.writeAll deleted index.json before renaming the new one in; a kill in between lost every
  name and size, so artworks reappeared as "Recovered" (1080x1920). It now renames atomically and keeps
  index.json.bak, which readAll() falls back to.
- Recovered entries read their real canvas size from the .ava file.
- Gallery and Editor now share one GalleryStore (GalleryStore.shared) so the locks actually work.
- LayerTreeRenderer.contentRevision now includes bitmap generation ids, so a missed tile invalidation can
  no longer hide strokes.
