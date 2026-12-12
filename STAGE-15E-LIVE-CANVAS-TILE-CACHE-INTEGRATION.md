# Stage 15E — Live Canvas Tile Cache Integration

## What changed

- Connected `MemeCanvasView.onDraw()` to `LayerTreeRenderer.renderCachedRegion()` when a hierarchical layer tree is installed and no stroke-stack preview is taking precedence.
- The viewport's four screen corners are mapped back into document coordinates (including zoom, pan, and view rotation). The resulting document-space bounding rectangle is clipped to document bounds and only the intersecting 256px tiles are requested.
- Cached tiles are composited directly onto the already transformed/clipped view canvas. This avoids allocating a second viewport-sized bitmap and avoids creating a full-document frame just to display the visible area.
- Added `LayerTreeRenderer.contentRevision(tree)`. It fingerprints layer order/tree structure, visibility, opacity, blend/effect settings, masks, bitmap generation IDs, transforms, image bounds/text payloads, repeat settings, folder settings, and adjustment curves. A changed signature uses a new cache revision, preventing stale tile reuse even where older mutation paths do not explicitly call a cache invalidator.
- Existing off-screen rendering, flattening and export paths continue using the original full-document renderer. Stroke-stack and smudge/soften live-preview paths remain on their existing safe rendering paths.

## Cache behavior and limits

- Uses the Stage 15D 256×256 tile LRU with a 32 MiB bitmap budget.
- Panning/zooming/rotating can reuse already-rendered tiles while their content signature remains unchanged.
- Any detected document-content change changes the revision, so tiles from the prior revision are not reused. Old revisions remain subject to the existing LRU memory cap.
- The cache is used for hierarchical `LayerTree` rendering. The legacy flat-layer fallback remains unchanged.

## Verification

- `LayerTree.kt` compiled with `kotlinc` against minimal Android graphics/model stubs, including the new content-signature implementation.
- ZIP integrity checked after packaging.
- Confirmed no nested ZIP/RAR and no extra enclosing project folder.
- Full Android Gradle build and on-device visual/performance testing were not available in this environment.

## Important limitations

- This is viewport tile caching, not yet dirty-tile incremental recomposition. A content change changes the tree revision, so the next draw regenerates tiles as they are requested; localized invalidation can be added later for edits with reliable document-space bounds.
- The full-frame export path is intentionally unchanged. Compare exported pixels and on-screen pixels on a real Android build before enabling any future export-side tiling.
- Tile-cache benefits depend on the project using its hierarchical `LayerTree` path. The legacy flat renderer does not use this cache.
