# Stage 13 — Dirty-Region Canvas Invalidation

## Changes

- Added `invalidateBrushSegment`, which converts a document-space segment bounding box into a screen-space dirty rectangle, including viewport zoom, pan, and rotation.
- Ordinary live brush moves now invalidate only the affected segment bounds rather than the whole View. Android clips `onDraw` to that dirty rectangle, reducing raster work for cached layer-stack drawing.
- The dirty area includes generous brush/preview padding so round caps, pressure width, and the brush cursor are not clipped.
- Mirror, Kaleidoscope, Symmetry, Radial, and Multi-axis Symmetry retain full invalidation because their copies may be far from the source segment.
- Smudge and Soften retain full invalidation because their asynchronous worker currently posts its own redraw; changing that safely requires tracking the actual worker-mutated region.

## Preserved

- No changes to brush engines, stroke samples, stabilizer, symmetry geometry, layers, undo/redo, or tool UI.
- No changes to the rendering cache ownership or bitmap lifecycle.

## Verification / limitations

- Source-level anchor checks confirm the dirty-region path is used only for live `BRUSH` move events and that symmetry modes fall back to full invalidation.
- Full Android Gradle build and device testing were not available in this environment.
- Dirty rectangles reduce raster work only where Android honors the View invalidation clip; `onDraw` still issues the same layer draw commands. This stage does not claim to make all layer compositing incremental.
