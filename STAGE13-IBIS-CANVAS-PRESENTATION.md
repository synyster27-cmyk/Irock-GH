# Stage 13 — ibisPaint-like Canvas Presentation

## Scope

Improve the on-screen document presentation without replacing the raster drawing engine, changing brush rendering, or redesigning the editor UI.

## Changes

- New transparent documents open on a clean white editing matte by default.
- The white matte is drawn only by `MemeCanvasView` during display; it is not added to the layer tree or document pixels.
- Added a subtle screen-space paper shadow and a fine canvas boundary. Both follow pan, zoom, and rotation while remaining screen-sharp.
- Reused the paper-frame path, coordinate array, matrix, and paint objects to avoid creating those objects on every canvas frame.
- Kept checkerboard and transparent/workspace paper modes available. The transparent/workspace mode does not receive the white paper shadow.
- No changes to brush, pressure, taper, texture, stroke rasterization, layer compositing, document dimensions, or export code.

## Transparency guarantee

The white editing matte is a preview only. The initial paint layer remains transparent, and PNG export continues to use document pixels rather than the display-only paper matte.

## Verification

- Source diff limited to `MemeCanvasView.kt` plus this stage note.
- Archive integrity and root layout checked.
- Full Android Gradle build and device rendering test still require Codemagic and an Android device; they are not claimed as passed here.
