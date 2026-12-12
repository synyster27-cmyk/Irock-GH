# AVA Stage 27 — Professional Rulers 2.0

Stage 27 extends the Stage 21 guide system while retaining the existing ruler modes and brush pipeline.

## Implemented

- **Multi-axis Symmetry**: configurable 2, 3, 4, 5, 6, 8 or 12 axes. Each axis produces mirrored sectors, with matching live brush preview and committed-stroke transforms.
- **Two-point perspective**: two editable vanishing points with guide rays drawn to the document corners. Brush strokes are constrained to the closest vanishing-point direction from the stroke start.
- **Three-point perspective**: adds a third editable vanishing point, enabling vertical convergence as well as the two horizontal directions.
- **Direct guide editing**: enable “Edit perspective vanishing points” and drag the VP handles on the canvas. Disable editing before drawing.
- **Reset controls**: reset VP positions to sensible defaults for the current document dimensions.
- Existing Off, Symmetry, Radial, Parallel, one-point Perspective and Concentric modes are retained.

## How to use

1. Open Professional Rulers 2.0.
2. Select Multi-axis Symmetry and choose the axis count, or select Perspective 2-Point / Perspective 3-Point.
3. For perspective, enable Edit perspective vanishing points and drag VP1/VP2/VP3 to the desired locations.
4. Disable guide editing, then draw with the Brush. The guide overlay is visual-only; it is not painted into the artwork.
5. Use Reset perspective points to restore default VP positions.

## Behavior notes

- Multi-axis symmetry uses rotational sectors plus mirrored copies; the active brush stroke preview and committed stroke use the same transform family.
- Perspective snapping selects the closest vanishing-point direction relative to the stroke start. It is a drawing aid, not a full 3D camera/grid reconstruction system.
- Vanishing point positions and guide mode are runtime canvas settings; this stage does not add project-file serialization for ruler configuration.

## Validation limits

- ZIP integrity is checked.
- This source archive is a partial Android source snapshot and does not include the complete Gradle project, manifest, resources, and all referenced model/tool classes. A full Android Gradle build and device test cannot be claimed from this package.
- Stylus/finger interaction and rendering should be verified in the complete Android project on device.
