# Stage 15F — Dirty-Tile Invalidation

## Purpose
Stage 15E connected the 256 px region tile cache to the live viewport. Stage 15F reduces unnecessary cache misses after raster edits by separating bitmap pixel changes from layer-tree/property changes.

## Changes
- `LayerTreeRenderer.contentRevision()` no longer mixes Android bitmap generation IDs into the tree signature. It still includes bitmap dimensions and the visible layer tree's pixel-affecting metadata (visibility, opacity, blend/effect settings, transforms, masks, folder structure, adjustment parameters, etc.).
- Completed ordinary brush strokes invalidate only the 256 px cache tiles intersecting the stroke bounds. The bounds include generous padding for stamp radius, antialiasing, texture jitter and natural-media edge processing.
- Brush strokes using mirror/kaleidoscope or symmetry/radial/multi-axis ruler copies invalidate the whole document cache, because reflected marks may be far from the source path.
- Non-brush pointer edits invalidate the document's cached tiles at gesture completion. This covers tools such as smudge/soften, fill, eraser-like special tools and selection-driven raster edits that may touch a broader area.
- Undo/redo and layer-tree installation invalidate the affected tree cache.
- Existing 32 MiB tile LRU budget and full-document export renderer are unchanged.

## Correctness boundary
Because bitmap generation IDs are excluded, any future programmatic raster mutation that bypasses the canvas gesture completion path must explicitly call `LayerTreeRenderer.invalidateRegionCache(tree, left, top, right, bottom)` when its affected bounds are known, or `LayerTreeRenderer.invalidateTreeRegionCache(tree)` when they are not. Metadata changes continue to produce a new content signature automatically. This is documented rather than pretending every external mutation path has been intercepted.

## Verification
- Source inspection confirms the brush cache invalidation runs after the brush has been composited into the active bitmap and before stroke points are cleared.
- ZIP integrity and archive layout are checked after packaging.
- No full Android Gradle build or physical-device performance test is claimed; this environment does not have the project's Android build toolchain/device runtime.
