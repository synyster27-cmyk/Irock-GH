# Stage 15O — Rendering Profiling Breakdown

## Base
Continues directly from Stage 15N — Viewport Cache Lookup Overhead.

## Changes
- Extends the last-render snapshot with separate cache-lookup and tile-compositing durations.
- Extends cumulative renderer diagnostics with total cache-lookup time, total tile-compositing time, maximum observed render-call duration, and maximum successfully rasterized tile duration.
- Adds `LayerTreeRenderer.setDetailedProfilingEnabled(Boolean)`. Fine-grained `System.nanoTime()` measurements inside the tile loop are disabled by default because instrumentation itself can perturb frame timing. Enable only for a profiling session, then disable it afterward.
- Keeps the existing aggregate counters, reset API, memory limits, tile size, cache behavior, and rendering path.
- No per-frame history, bitmap references, logs, or new UI are added.

## Reading results
- High `tileRasterNanos` with many misses suggests tile rendering/layer composition is the dominant cost.
- High `tileCompositeNanos` with many hits suggests drawing cached tiles to the viewport is dominant.
- High `cacheLookupNanos` suggests map lookup/validation overhead is material.
- `maxRenderNanos` helps reveal occasional long render calls; it is not a frame-time percentile.
- Fine-grained timings are only populated while detailed profiling is enabled. The regular render and memory counters remain available when it is disabled.

## Test procedure
1. Disable detailed profiling and reset counters.
2. Repeat a fixed zoom/pan path to collect baseline aggregate counters.
3. Enable detailed profiling, reset counters, and repeat the same path.
4. Read `diagnosticsStats()` and `lastRegionRenderStats()`, then disable detailed profiling.
5. Compare cache hits/misses, raster time, lookup time, compositing time, and max render duration. Use identical canvas/layer content and gestures.

## Scope and limitations
- No brush engine, pencil dynamics, layer model, toolbar, or export behavior is changed.
- Profiling results must be collected on the target Android device; this environment cannot provide Nokia 3.4 runtime measurements.
- Detailed timing adds measurement overhead while enabled. Compare it with the disabled baseline and do not treat profiled frame times as uninstrumented performance.
- No full Android Gradle build or device test is claimed.
