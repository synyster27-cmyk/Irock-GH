# Stage 10 — Automated Test Expansion

## Scope
Stage 10 expands regression coverage on top of Stage 9. It adds tests only; production drawing, rendering, layer, history, persistence, and UI behavior are unchanged.

## New suites

### LayerTreeRegressionTest
- Flattening preserves raster order and excludes non-raster adjustment nodes.
- Wrapping sibling nodes preserves their order and insertion position.
- Nested parent lookup and removal behave consistently.

### ShapeGeometryRegressionTest
- Rectangle geometry normalizes reverse-direction drags and closes the path.
- Circle geometry uses equal radii for non-square drag bounds.
- Polygon side counts stay within the supported range.
- Smart-shape recognition respects hold delay and recognizes a straight line.
- Unknown shape names return no commands.

### AvaProjectIORoundTripTest
- Saves and reloads a nested layer tree with a folder, adjustment node, layer mask, tool settings, and vector object.
- Verifies decoded layer and mask bitmaps are mutable ARGB bitmaps and preserve sample pixels.
- Verifies invalid/truncated archives fail safely.

## Existing coverage retained
- Atomic project replacement.
- Project archive validation.
- Gallery metadata lifecycle and fallback.
- Bucket Fill regressions.
- Stage 7 large-canvas / multi-layer tile-cache profiling.

## Explicit limitations
- This stage does not add direct tests for the private stroke-history implementation inside `MemeCanvasView`; exposing that implementation solely for tests would risk changing production architecture. Undo/redo remains a follow-up test target after a stable public history boundary is available.
- Robolectric tests are JVM-side Android simulations, not stylus/device/GPU tests.
- Android compilation and test execution must be confirmed by Codemagic; this environment has no Gradle wrapper or installed Gradle executable.
