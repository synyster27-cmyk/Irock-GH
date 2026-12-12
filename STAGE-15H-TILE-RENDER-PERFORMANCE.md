# Stage 15H — Tile Rendering Performance

## Scope
Continues Stage 15G. This is a bounded allocation/reuse improvement for the existing visible-region tile renderer. It does not change the document renderer's compositing semantics or export path.

## Changes
- Added a small free-tile bitmap pool for region tiles that are evicted or explicitly invalidated.
- The free pool is capped at **2 MiB** independently of the existing **32 MiB** completed-tile LRU. It reuses only exact-size matches, clears reused bitmaps before rendering, and recycles excess surfaces.
- Cache eviction, per-region invalidation, tree invalidation and cache clearing now account for the free pool. `clearCache()` recycles both cached and free tile bitmaps.
- Reused one 3×3 transform-value scratch array during `contentRevision()` traversal instead of allocating a new array for every raster layer.
- The full-document renderer, direct region renderer, tile size, LRU policy and existing 32 MiB cache budget remain unchanged.

## Memory bounds
- Completed tile cache: up to 32 MiB.
- Free tile reuse pool: up to 2 MiB.
- These are separate bounds; the pool does not count as completed cached content.
- The temporary region compositor still uses the existing bounded bitmap pool.

## Limitations / validation
- This reduces repeated native bitmap allocation when the user pans and tiles are invalidated/evicted, but does not guarantee a frame-rate improvement on every device.
- It does not make the entire document resident in memory and does not change full-resolution export behavior.
- Full Android Gradle build and device profiling are not available in this environment. A minimal-stub Kotlin compile, ZIP integrity check and packaging checks are performed separately where available.
