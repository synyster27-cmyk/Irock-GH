# Stage 4 — Marker Engine

## What changed

- Added `tools/MarkerEngine.kt`, a commit-time marker ink rasterizer.
- Routed the existing `MARKER` and `BLURRING_MARKER` brush styles through the new engine.
- Preserved the existing brush names, selector, tool-properties UI, and settings workflow.
- Kept the live stroke preview lightweight; the textured ink deposition is applied when the stroke is committed.

## Marker behavior

- Broad nib footprint aligned to the direction of travel.
- Closely spaced stamps overlap to create a continuous stroke rather than a dotted texture.
- Semi-transparent first-pass coverage, with additional density where a stroke is retraced or crossed.
- `MARKER` uses a firmer edge; `BLURRING_MARKER` uses a wider, softer edge.
- Uses the existing finger speed/pressure samples, with conservative speed influence so finger-only drawing remains predictable.
- Scratch coverage is processed in 192 × 192 pixel tiles to limit temporary memory on large canvases.

## Verification limits

- Source integration and archive integrity are checked.
- A full Android Gradle build and on-device drawing/performance test were not run in this environment. Do not treat this ZIP as a confirmed successful Android build until it is compiled and tested on the project toolchain/device.
