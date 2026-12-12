# Stage 15D — Region Tile Cache

## Changes

- Added a document-space 256 × 256 pixel tile cache to `LayerTreeRenderer`.
- Added `renderCachedRegion(...)`, which assembles any requested document rectangle from cached tiles and renders only cache misses through the Stage 15C region compositor.
- Added a 32 MiB access-ordered LRU budget. Evicted tile bitmaps are recycled immediately; this cache is separate from the renderer's temporary bitmap pool.
- Cache keys use the actual `LayerTree` object identity, caller-supplied content revision, document dimensions and tile coordinates.
- Added `invalidateRegionCache(...)` for edits affecting a document rectangle and `invalidateTreeRegionCache(...)` for structural/global changes.
- `clearCache()` now also releases cached region tiles.

## Required integration contract

This stage provides the cache API; it does **not** silently switch the live editor to cached region rendering. The caller must:

1. Maintain a monotonically increasing `contentRevision` for each document and pass it to every `renderCachedRegion` call.
2. Increment the revision whenever any pixel-affecting state changes: raster content, layer order, visibility, opacity, blend mode, masks, adjustment parameters or folder structure. Alternatively, invalidate affected tiles with `invalidateRegionCache` for localized edits, while ensuring no stale revision is reused.
3. Call `invalidateTreeRegionCache` when a document is replaced/disposed or a structural change affects broad regions.
4. Keep the existing full-frame renderer as fallback until the live viewport path has been integrated and pixel-compared.

The explicit revision token is intentional: `LayerTree` and its nodes are mutable, and a deep content hash on every draw would be expensive and unreliable for mutable bitmap pixels.

## Memory characteristics

A 256 × 256 ARGB_8888 tile occupies approximately 256 KiB. The 32 MiB cache therefore retains at most approximately 128 full tiles (fewer for edge tiles or other bitmap allocation overhead). Temporary region-compositor buffers remain governed by the existing renderer pool. The cache does not make source layer bitmaps smaller and does not remove the full-resolution export path.

## Verification and limitations

- The ZIP was checked for archive integrity, nested archives and root layout.
- Source-level checks confirm the new API, revision-aware key, bounded LRU, localized invalidation and cache cleanup are present.
- A full Android Gradle build, Android Canvas pixel-equivalence tests and on-device performance tests were not available in this environment.
- The live `MemeCanvasView` still uses its existing full-frame rendering path. Stage 15E must integrate viewport tiles with dirty-region invalidation and compare results against the full-frame renderer before enabling it by default.
