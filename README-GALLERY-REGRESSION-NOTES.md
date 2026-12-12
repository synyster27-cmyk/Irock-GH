# Gallery reopen bug: history and regression notes

This bug has now come back more than once. The symptom is always the same: an artwork reopened from
My Gallery shows its old pixels, but new strokes / Clear Layer / new layers do not appear. New canvases are fine.

## Why it keeps returning
Reopened projects always have a layer tree, so they are drawn through a different path than new canvases
(new canvas = flat renderer; reopened = layer-tree renderer + 256px tile cache). Several independent
defects can break that path, and a fix in one place does not cover the others:

1. Immutable layer bitmaps after load (fixed earlier, AvaProjectIO.decodeMutableBitmap).
2. Pooled compositor buffer read after erase (fixed earlier, renderTreeNodesForView in drawLayerStack).
3. Tile cache (LayerTreeRenderer.renderCachedRegion) not told about pixel edits (this fix):
   - commitBrushStroke cleared brushStrokePoints before invalidateBrushTiles(), so nothing was evicted.
   - clearActiveLayer / clearCanvas / invert / flip never evicted tiles.
   - contentRevision() now also hashes bitmap.generationId as a safety net.
4. Gallery index losing rows -> artworks listed as "Recovered" (GalleryStore.writeAll made atomic + .bak).

Fix 2 only covers drawLayerStack(); onDraw() prefers the tile path (drawVisibleTreeTiles) first, so it never
protected that path. The tile cache / invalidateBrushTiles code (Stage 15D/15F) may also have been added or
edited after the earlier fix; I cannot tell from the zip which edit reintroduced it (no git history included).

## Rules to avoid a repeat
- Any code that changes layer pixels must call invalidateAllCanvasTiles() or invalidateBrushTiles() BEFORE
  it clears any data those functions read.
- Do not remove addPixelGeneration() from LayerTreeRenderer.contentRevision().
- Do not delete index.json before writing the new one in GalleryStore.
- After ANY change to MemeCanvasView / LayerTree / AvaProjectIO / GalleryStore, run the checklist:
  1. New canvas, draw, Back to Gallery, reopen -> draw, erase, Clear Layer, add layer + draw.
  2. Close the app from recents, reopen the artwork -> same checks.
  3. Gallery name/size unchanged, never "Recovered".
- Keep the project in git so a regression can be bisected.

Not built or run in the editing environment (no Android SDK).
