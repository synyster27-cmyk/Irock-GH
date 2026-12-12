# Stage 2 — Realistic Graphite Pencil Engine

Implemented in:
- `app/src/main/java/com/memelab/editor/tools/PencilEngine.kt`
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`

## Changes
- Replaced the previous two-profile pencil rasterizer with four dedicated graphite profiles: Pencil, Soft Pencil, Sketch Pencil, and Coarse Pencil.
- Routed the existing `PENCIL` and `SOFT_PENCIL` brush styles through the graphite renderer; Sketch Pencil and Coarse Pencil retain their own profiles.
- Recalibrated Stage 1 speed normalization: the earlier scale saturated ordinary finger movement on small brushes, so the revised scale preserves useful slow/medium/fast distinctions.
- Added finger-only speed response using sampled movement-speed data. Slower finger movement deposits denser/darker graphite; faster movement deposits lighter and slightly narrower marks.
- Preserved calibrated pressure response for stylus input. Finger speed simulation is not applied to stylus strokes.
- Kept paper grain anchored to document coordinates, so repeated and crossing strokes share a consistent paper-tooth field rather than receiving a fresh random texture.
- Added tiled rasterization (192 x 192 pixels) to bound temporary coverage and pixel buffers on large canvases.
- Retained the existing brush selector and settings UI; no toolbar or panel relocation was made.

## Scope and limitations
- This stage upgrades the four existing graphite/pencil brush styles. Colored Pencil, charcoal powder deposition, and marker pigment behavior remain separate future work.
- The committed stroke uses the graphite rasterizer. The in-progress live preview remains the existing lightweight path preview to avoid expensive per-frame texture rasterization.
- Finger speed is a simulation, not true physical pressure. Its response is deliberately limited to avoid extreme variation from noisy touch samples.

## Verification
- Source-level integration checked: the only `PencilEngine.draw` call now supplies the Stage 1 speed samples and finger/stylus modality.
- Android Gradle build not run: this project archive has no Gradle wrapper, and no system Gradle / Android SDK is installed in this environment.
