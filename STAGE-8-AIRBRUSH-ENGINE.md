# Stage 8 — Airbrush Engine

## Changes
- Added `tools/AirbrushEngine.kt`, a deterministic particle-spray renderer for the existing Airbrush brush style.
- Integrates into the existing stroke-commit path in `MemeCanvasView`; does not add toolbar buttons or change the brush selector layout.
- Builds a soft central mist with individually distributed spray particles and radial opacity falloff.
- Uses recorded finger speed when finger dynamics are active and touch pressure otherwise.
- Bounds per-stamp particle count (14–72) and draws directly to the existing stroke canvas without allocating a canvas-sized bitmap or retaining a particle cloud.
- Existing Soft Brush remains unchanged; Stage 8 targets the dedicated Airbrush style only.

## Verification
- `AirbrushEngine.kt` compiled with `kotlinc` against minimal Android graphics stubs (syntax/type-shape check only).
- ZIP integrity checked after packaging.
- Full Android Gradle build and on-device visual/performance tests were not run in this environment.

## Update: spray now spreads like a spray can
Before: every particle stayed inside the brush radius, dots were about 0.5px at 3-25% opacity, and the "mist" was a hard-edged small disk, so
the stroke was a faint thin core with sparse specks and no soft spread. The live preview was also a different (plain blurred line) look.
Now (tools/AirbrushEngine.kt): a soft radial mist (gradient, reaches 1.35x the brush radius) that overlaps and builds up, plus droplets scattered
with a Gaussian radius (dense core, speckled halo that lands past the brush edge). Slower finger = denser and slightly wider. A tap gives a puff.
The live preview (MemeCanvasView.drawBrushSymmetryPreview) now calls the same renderer, so what you see while drawing is what is committed.
Tuning: mist alpha 0.24 and REACH 1.35 in AirbrushEngine. Not compiled or device-tested here.
