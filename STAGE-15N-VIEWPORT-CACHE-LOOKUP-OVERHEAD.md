# Stage 15N — Viewport Cache Lookup Overhead

## Scope
Continues Stage 15M. Reduces short-lived key and transform-array allocations in the existing visible-tile renderer. It does not change brush engines, document pixels, layer ordering/blending, editor UI, cache limits, or full-resolution export.

## Changes
- Reuses one temporary `RegionTileKey` for cache lookups. The temporary key is used only by the synchronized `LinkedHashMap` lookup and is never inserted into the map.
- Creates a separate key snapshot only when a cache miss produces a tile that must be stored. Stored keys are never mutated while resident in the LRU map.
- Reuses a renderer-owned 9-float transform scratch array for `contentRevision()` rather than allocating a new array for every viewport frame.
- Synchronizes `contentRevision()` so concurrent callers cannot overwrite the shared transform scratch while a revision is being calculated.
- Preserves cache key dimensions, tree identity, content revision, tile coordinates, LRU ordering, and all existing byte/entry caps.

## Expected effect
Cache-hit tiles no longer require a newly allocated key object for each lookup, and each revision calculation no longer allocates a transform array. Cache misses still allocate a stable key snapshot for the map. This is an allocation reduction, not a measured frame-rate claim; Stage 15L counters and on-device profiling are needed to quantify its impact.

## Validation and limitations
- Source checks confirm the reusable lookup key is not inserted into the map, stored keys are distinct snapshots, and revision scratch access is synchronized.
- ZIP integrity and root layout are checked after packaging.
- No full Gradle build, Android Canvas pixel-equivalence test, or physical-device profiling is available in this environment.
