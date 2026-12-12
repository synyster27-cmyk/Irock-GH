# Stage 15L — Rendering Stress Diagnostics

## Scope
Continues Stage 15K. Adds bounded, aggregate diagnostics to the existing tiled renderer so repeated navigation and editing sessions can be measured on a real Android device. It does not add a logging history, background benchmark service, test UI, or automatic stress workload. It does not change brush engines, document pixels, layer behavior, editor UI, or full-resolution export.

## Changes
- Added `RegionRendererDiagnostics` and `LayerTreeRenderer.diagnosticsStats()` for cumulative render-call/failure counts, candidate and polygon-skipped tiles, cache hits/misses, raster and total render nanoseconds, tile bitmap allocations/reuse/returns/recycles, LRU evictions, localized/tree invalidations, and memory-trim activity.
- Added `LayerTreeRenderer.resetDiagnosticsStats()` to zero counters without clearing or modifying the live tile cache.
- Counters store only primitive totals. There is no per-frame list, per-tile record, bitmap reference, timer, thread, or persistent log.
- Existing `lastRegionRenderStats()` remains the most recent individual render pass; `memoryStats()` remains the current renderer-owned memory snapshot.
- Instrumented tile allocation/reuse/recycle paths, LRU eviction, invalidation, render success/failure, and low-memory trimming.
- Kept the Stage 15K limits: 32 MiB completed tile cache, 128 cached entries, 2 MiB free tile pool, and 48 MiB idle compositor pool; low-memory trimming still shrinks the completed tile cache to 16 MiB.

## On-device stress procedure
Use a debug build and the existing editor workflow. Capture `memoryStats()` and `diagnosticsStats()` before and after each run:

1. Call `resetDiagnosticsStats()` before the run.
2. Open a representative 3000 × 3000 document with 10–20 layers.
3. Pan and zoom repeatedly for about one minute, including rotating the canvas if enabled.
4. Draw several strokes across different visible areas; undo and redo them.
5. Repeat the same navigation path to distinguish first-pass cache misses from later cache hits.
6. Trigger Android memory pressure only through normal device use; do not force-recycle active render buffers.
7. Capture `memoryStats()` and `diagnosticsStats()` again and compare deltas.

Useful interpretation:
- High cache hits on a repeated path indicate useful tile reuse.
- High misses on every repeated pass can indicate revision churn, invalidation, or a navigation path that continually visits new tiles.
- High `tileRasterNanos` relative to `totalRenderNanos` means tile composition/rasterization dominates; low raster time with high total time points toward traversal, cache lookup, or bitmap compositing overhead.
- Increasing allocation counts with low pool reuse may indicate tile-size churn or insufficient reuse opportunities.
- `memoryStats().rendererOwnedBytes` reports current renderer-owned bitmap memory, not total app RAM.

## Validation and limitations
- Source checks verify all exposed counters have bounded primitive storage and are updated at their corresponding renderer paths.
- ZIP integrity and archive root layout are checked after packaging.
- This environment cannot run the Android app, a Gradle build, Android Canvas stress tests, or physical-device memory profiling. No measured frame-rate, RAM reduction, or crash-prevention claim is made. The stress procedure must be run on the target phone before drawing performance conclusions.
