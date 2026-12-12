# Stage 15P — Full-Tile Compositing Fast Path

## Base
Continues directly from Stage 15O — Rendering Profiling Breakdown.

## Change
- In `renderCachedRegion`, fully visible tiles now use `Canvas.drawBitmap(bitmap, left, top, paint)` rather than the source/destination-rectangle overload.
- Partially visible edge tiles continue to use the existing source/destination rectangle path, preserving cropping behavior.
- The existing optional compositing profiler measures both paths through the same timing counter.

## Why
Most tiles wholly inside the viewport region do not need source cropping or destination scaling. The point overload expresses a 1:1 bitmap placement and avoids rectangle mapping for those tiles. The optimization is allocation-free and does not alter tile rasterization, cache keys, cache limits, or pixel content intentionally.

## Scope
- No brush engine, finger input, pencil dynamics, layer behavior, toolbar, or export changes.
- No new bitmap cache, retained history, or UI.

## Verification and limitations
- Source-level branch checks and ZIP integrity checks are performed for this package.
- Full Android Gradle build, Android Canvas pixel-equivalence test, and Nokia 3.4 performance measurements are not available here. The actual speed benefit must be measured on-device with Stage 15O profiling enabled for a short controlled run.
