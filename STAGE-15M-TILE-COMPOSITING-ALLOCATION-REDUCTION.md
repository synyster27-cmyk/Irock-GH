# Stage 15M — Tile Compositing Allocation Reduction

## Scope
Continues Stage 15L. Reduces short-lived Android graphics object creation in the existing viewport tile compositor. This is a focused allocation optimization; it does not change brush engines, document pixels, layer ordering/blending, editor UI, cache limits, or full-resolution export.

## Changes
- Reuses one `Paint` for cached-tile compositing and updates only its bitmap-filter flag for each render call.
- Reuses source and destination `Rect` instances for every tile drawn during a viewport pass.
- Reuses one software `Canvas` for tile rasterization on cache misses rather than constructing a new `Canvas` for each miss.
- Detaches the reusable raster canvas from the tile bitmap in a `finally` block before the bitmap can be cached, recycled, or returned to the tile pool. The renderer method is synchronized, so the scratch objects are not shared by concurrent tile-render calls.
- Keeps Stage 15L aggregate diagnostics and Stage 15K cache/memory limits unchanged.

## Expected effect
The cache-hit path no longer allocates two `Rect` objects and a `Paint` per render pass. Cache misses also reuse the tile raster `Canvas`. This should reduce Java/native graphics wrapper churn during repeated viewport rendering, but the actual frame-time and garbage-collection impact must be measured on the target Android device. It is not a claim of measured speedup.

## Validation and limitations
- Source-level checks verify the reusable scratch objects are declared once, used by the synchronized renderer, and the raster canvas is detached in `finally`.
- ZIP integrity and archive root layout are checked after packaging.
- No full Gradle build, Android Canvas pixel-equivalence test, or physical-device profiling is available in this environment. Stage 15L diagnostics should be used to compare equivalent navigation/drawing runs before and after this stage.
