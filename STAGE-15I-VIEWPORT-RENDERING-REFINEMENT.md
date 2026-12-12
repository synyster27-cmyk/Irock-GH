# Stage 15I — Viewport Rendering Refinement

## Scope
Continues Stage 15H. This stage refines only the live hierarchical-layer viewport renderer. It does not change brush input, tool behavior, layer UI, document pixels, or full-resolution export.

## Changes
- Replaced the four `PointF` allocations and temporary corner array in visible-viewport bounds calculation with one reusable 8-float viewport polygon.
- Computes the inverse view rotation/scale/pan transform once per frame and writes the four document-space viewport corners directly into that buffer.
- Passes the exact viewport quadrilateral to the tile renderer while retaining its conservative axis-aligned document bounds for iteration.
- Added an allocation-free separating-axis intersection test between the viewport quadrilateral and each candidate tile rectangle.
- Candidate tiles that only occupy the empty corners of a rotated viewport's bounding box are skipped before cache lookup, tile rendering, and bitmap compositing.
- Existing target-canvas clipping remains authoritative for final visible pixels. Unrotated rendering and calls that omit the optional polygon retain the prior rectangular-region behavior.
- Tile size, 32 MiB completed-tile cache, 2 MiB free-tile pool, 48 MiB temporary compositor pool, dirty invalidation, and export path are unchanged.

## Validation
- Verified the inverse transform geometry for 0°, 15°, 45°, 90°, 135°, and 270° rotations using independent numeric checks.
- Verified ZIP integrity and archive layout after packaging.
- Full Gradle build, Android Canvas pixel comparison, and on-device frame-time profiling are not available in this environment. Actual performance gains must be measured on-device.
