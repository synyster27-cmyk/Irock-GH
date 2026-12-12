# Stage 15S — Tile Rasterization Profiling

## Purpose

Add an opt-in breakdown of region/tile raster work so later performance changes can target measured costs instead of guessing. This stage does not change the rendering algorithms or layer order.

## Instrumentation

`LayerTreeRenderer.setDetailedProfilingEnabled(true)` enables the detailed breakdown. After a direct `renderRegion(...)` call, read `lastRegionRasterBreakdown()`. After `renderCachedRegion(...)`, the same accessor reports totals accumulated across the tiles rasterized on cache misses during that viewport render.

The breakdown reports:

- `leafRasterNanos` / `leafCount`: leaf-layer region rendering calls, including their own temporary layer bitmap work.
- `folderNanos` / `folderCount`: folder region rendering calls. Folder time is inclusive of child rendering and should not be added to the other categories as if the categories were disjoint.
- `adjustmentNanos` / `adjustmentCount`: adjustment-layer processing.
- `alphaCoverageNanos`: alpha-coverage drawing used by pass-through folders.
- `maskNanos` / `maskCount`: node-mask and clipping-coverage mask operations.
- `compositeNanos` / `compositeCount`: sibling-layer blend/composite operations.

Detailed `nanoTime` calls and counters are disabled by default. Enable them only for a short profiling session because timing instrumentation itself adds overhead. The existing coarse tile/cache diagnostics remain available independently.

## Behavior preservation

No layer traversal order, visibility rules, adjustment semantics, pass-through/isolated folder handling, clipping, mask sampling, opacity, blend mode, tile dimensions, cache policy, brush engine, finger input, UI, or export behavior was intentionally changed. The new accumulator is local to a render call; cached tiles do not retain references to layer nodes or profiling state.

## Suggested test

On the target Android device, use a representative 3000×3000 document with 10–20 layers. Enable detailed profiling, pan/zoom to cause cache misses, record `lastRegionRasterBreakdown()` and the existing `lastRegionRenderStats()`, then disable profiling. Repeat with adjustment layers, nested/pass-through folders, clipping, and masks. Compare equivalent cold-cache runs; do not compare a cold run with a warm-cache run.

## Verification limits

This environment does not have the Android SDK/Gradle build environment or the target phone. ZIP structure and source-level checks can be verified here, but Android compilation, pixel-equivalence, and performance improvements must be confirmed on-device. This stage adds measurement; it does not claim a measured speedup.
