# Stage 15T — Shared Viewport Traversal Plan

## Change

`renderCachedRegion()` previously called `renderRegion()` for each cache-miss tile. Each call rebuilt `RegionTraversalPlan`, walking the complete layer hierarchy and rebuilding visible-node lists even though all tiles in the same viewport render use the same layer tree.

The cached viewport path now creates a single `RegionTraversalPlan` lazily on the first tile cache miss and passes it to each subsequent tile rasterization in that same `renderCachedRegion()` call. A fully cached viewport creates no traversal plan and performs no plan-building tree walk. The direct `renderRegion()` API still creates a fresh plan for its own render.

The plan is not stored between viewport calls. This keeps visibility and hierarchy snapshots scoped to one render operation, avoiding stale plans after edits. The existing ordered visible-node lists are still used by both color rendering and pass-through folder alpha-coverage rendering, including nested folders.

## Preserved behavior

No layer processing was simplified or reordered. Leaf rendering, adjustment application, pass-through and isolated folder behavior, clipping-to-below, masks, opacity, blend modes, and the full-frame renderer remain on their existing paths. Cache keys, tile sizes, cache limits, and export behavior are unchanged.

## Expected benefit

For a viewport with multiple cache-miss tiles, the full layer hierarchy is indexed once per viewport render instead of once per miss tile. This reduces repeated CPU traversal and temporary visible-list allocations. The benefit depends on the number of cache misses and layer-tree size; no device timing claim is made without profiling on the target phone.

## Validation limits

Source-level assertions and ZIP integrity checks were performed. A full Android Gradle build, Android Canvas pixel-equivalence test, and physical-device benchmark were not available in this environment.
