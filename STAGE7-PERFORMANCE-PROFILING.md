# Stage 7 — Performance Profiling

## Goal
Exercise Ava's existing tiled region renderer with large document dimensions and many raster layers, and collect repeatable CPU/cache/memory measurements before an APK is assembled.

## What is profiled
The new `Stage7LargeCanvasPerformanceTest` uses the production `LayerTreeRenderer.renderCachedRegion()` path. It deliberately renders only viewport-sized targets; it does not allocate a full 8K/16K document bitmap. Small source images are scaled over large document bounds so the test can stress tile traversal and multi-layer compositing without requiring hundreds of megabytes of fixture bitmaps.

### Scenario A — large canvas / many layers
- Document: 8192 × 8192 pixels.
- Raster layers: 24.
- Viewport: 1024 × 1024 pixels (16 tiles at 256 × 256).
- Measures cold tile creation and a repeated warm viewport render.
- Checks visible output, expected cache misses/hits, zero failed renders, layer traversal, and the 32 MiB tile-cache budget.

### Scenario B — wide canvas / LRU pressure
- Document: 16384 × 8192 pixels.
- Raster layers: 12.
- Sweeps 15 non-overlapping 768 × 768 viewports.
- Requests 135 unique tiles, exceeding the renderer's 128-entry LRU limit.
- Checks successful output, LRU eviction, the 128-tile limit, and the 32 MiB cached-tile byte limit.

## Measurements
Each scenario prints an `AVA_STAGE7_PROFILE` line containing document size, layer count, render time, cache hits/misses, eviction count, and retained tile-cache bytes. Gradle is configured to show test standard output in Codemagic logs. JUnit XML/HTML reports remain collected as build artifacts.

Timings are diagnostic, not pass/fail thresholds: CI machines vary, and Robolectric/software Canvas timing is not a substitute for GPU frame-time measurements on the target Android device. The tests assert functional rendering and bounded cache behavior rather than brittle millisecond limits.

## APK gate
The existing CI script still runs `:app:testDebugUnitTest` before `:app:assembleDebug`. Stage 7 profiling tests are part of that test task, so a failed large-canvas or multi-layer test blocks APK assembly.

## Preserved
- No changes to brush, pressure, taper, texture, Smudge, Soften, Fill, or stylus algorithms.
- No changes to layer/project serialization, Gallery, or save/recovery behavior.
- No changes to renderer tile size or cache budgets; this stage measures the existing implementation rather than tuning it blindly.

## Validation status
ZIP integrity and source-level checks can be performed in this environment. Android compilation and execution of Robolectric tests require Gradle, Android SDK/dependency resolution, and must be confirmed by Codemagic. These tests profile the software rendering path; physical-device GPU, stylus latency, and sustained thermal/memory behavior still require device profiling.
