# Stage 5 — Watercolor Engine

## What changed

- Added `app/src/main/java/com/memelab/editor/tools/WatercolorEngine.kt`.
- Connected the existing `BrushStyle.WATERCOLOR` style to the new renderer in `MemeCanvasView.commitBrushStroke`.
- Kept the existing Watercolor brush entry, selector, and settings workflow. No new toolbar item or alternate settings panel was introduced.

## Rendering behavior

- Resamples the input path into overlapping soft wash deposits.
- Builds translucent coverage instead of using only a blurred solid line.
- Accumulates a darker tide-line/pigment rim near deposit boundaries to suggest watercolor pooling.
- Uses a stable document-space paper-grain pattern to gently break up the wash.
- Uses captured pressure and finger-speed samples to vary deposit size and density where available.
- Processes the stroke in 192 × 192 pixel tiles and recycles each temporary tile bitmap after compositing.

## Verification

- `WatercolorEngine.kt` compiled with `kotlinc` against minimal Android graphics stubs. This verifies Kotlin syntax and the engine's expected graphics API shape only.
- ZIP integrity and archive layout are checked after packaging.
- A full Android Gradle build and on-device visual, touch, and memory testing were not performed in this environment.
