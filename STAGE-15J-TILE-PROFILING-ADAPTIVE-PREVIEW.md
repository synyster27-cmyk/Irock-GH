# Stage 15J — Tile Rendering Profiling and Adaptive Preview

## Scope
Continues Stage 15I. Changes are limited to live viewport tile compositing and its diagnostics. Brush engines, document pixels, layer structure/UI, and full-resolution export are unchanged.

## Changes
- Added `RegionRenderStats` and `LayerTreeRenderer.lastRegionRenderStats()` to expose the most recent cached-region pass: candidate tiles, tiles rejected by the rotated-viewport polygon test, cache hits, cache misses, time spent rasterizing missing tiles, and total region-render time. The counters are lightweight and do not retain bitmaps or per-tile records.
- Added an opt-in `filterBitmap` argument to `renderCachedRegion`, defaulting to `true` so existing callers and validation diagnostics preserve their prior sampling behavior.
- During active two-finger viewport navigation only, live viewport bitmap compositing temporarily uses nearest-neighbor sampling. This reduces filtering work while the user is actively panning/zooming/rotating.
- Restores the user's `zoomInterpolationEnabled` preference immediately when the navigation gesture ends or is cancelled, and invalidates the view so the settled frame is rendered at the selected quality.
- Applied the same temporary preview sampling choice to the live legacy stack-cache path. The setting itself is not modified.

## Memory and correctness boundaries
- No additional bitmap cache, full-canvas buffer, or retained profiling history was introduced.
- Existing 32 MiB tile LRU, 2 MiB free tile pool, and 48 MiB compositor buffer pool remain unchanged.
- Tile rasterization remains full tile resolution during navigation; only the transient bitmap sampling filter changes. Stored document pixels and export quality are unaffected.
- `renderCachedRegion` defaults to filtered sampling, preserving prior behavior for callers that do not opt in.

## Validation
- Source-level checks confirm the profiling counters are updated for candidate, skipped, hit, and miss paths, including elapsed raster and total render time.
- ZIP integrity and root layout are checked after packaging.
- Full Gradle build, Android Canvas pixel comparison, and on-device frame-time profiling are not available in this environment. The exposed stats should be sampled on-device before making quantitative performance claims.
