# Stage 58 — ibisPaint-inspired Vector Workflow

Built on Stage 57. This stage extends the existing editable VectorDocument/VectorLayer/VectorObject system; it does not replace the raster layer engine.

## Added
- Three vector handle behaviors: Smooth (aligned, equal opposing handle lengths), Normal (aligned, independent lengths), and Angular (independent directions).
- Simplify Selected Paths: removes redundant points only from straight-line runs within a configurable fixed 2.5 canvas-unit tolerance; preserves Move, Quad, Cubic, and Close commands.
- Selected vector stroke property editing for width and opacity.
- Apply current editor color to selected vector strokes.
- Menu entries in the existing Vector Tools dialog.

## Existing functionality retained
- Separate vector layers and objects.
- Vector Pen and shape creation.
- Object selection, transform, duplicate, reorder, and delete.
- Vertex and Bézier handle editing.
- Whole-line and up-to-intersection vector eraser modes.
- JSON persistence of vector paths and styles.

## Known limitations
- This is an ibisPaint-inspired implementation, not a pixel-identical copy of ibisPaint's proprietary code/UI.
- Smooth/Normal/Angular behavior is applied when dragging cubic handles; quadratic segments still have one control point.
- Simplification is deliberately conservative and only simplifies straight-line command runs. It does not flatten or simplify Bézier curves.
- Up-to-intersection erasing operates on a sampled polyline approximation of paths; it is not yet a fully analytic curve split.
- Add Anchor remains the existing straight-segment insertion behavior; exact De Casteljau insertion on arbitrary Bézier curves is not yet included.
- Gradle build could not be run because Gradle is not installed in this environment.
