# AVA Stage 21 — Advanced Selection & Professional Rulers (Completion Update)

This package completes the remaining Stage 21 items against the supplied Stage 20/21 partial Kotlin source snapshot. Existing selection, layer, brush, canvas-navigation and legacy ruler hooks are retained.

## Selection tools completed

- **Polygonal Lasso**: tap to place polygon vertices; tap near the first vertex or double-tap to close; the Selection toolbar also includes Finish Poly.
- **Magnetic Lasso**: follows local high-contrast edges using a configurable attraction radius (4–32 px). The edge search samples only a small neighborhood around the pointer to avoid repeatedly copying the full canvas during a drag.
- **Select by Color**: tap a pixel to select matching visible/reference pixels across the sampled image using an adjustable RGB tolerance. The current Set/Add/Subtract selection mode is respected.
- New selection tools work independently of whether the active artwork layer is locked.
- Existing freehand Lasso, Magic Wand, Selection Brush/Eraser, selection refinement, selection history, copy/cut/paste and selection-mask workflows are retained.

## Professional rulers completed

A self-contained Stage 21 guide system was added so it does not depend on the omitted legacy ruler implementation files:

- **Symmetry**: live vertical mirror guide and mirrored brush-stroke rendering.
- **Radial**: configurable 2–24 radial copies with live guide spokes.
- **Parallel**: configurable-angle parallel guide lines and stroke constraint.
- **Perspective**: one-point perspective guide fan and stroke constraint along the selected guide angle.
- **Concentric**: concentric circular guides and stroke constraint to the radius established at stroke start.
- **Off**: disables Stage 21 guide behavior.
- Guide center defaults to the document center. Existing legacy Straight/Circular/Elliptical/Radial and Mirror/Kaleidoscope ruler hooks remain available.

The new ruler settings are exposed through the Stage 21 Professional Rulers control in the editor toolbar.

## Integration files

Replace these files in the complete Android Studio project:

- `app/src/main/java/com/memelab/editor/EditorComposeShell.kt`
- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`
- `app/src/main/java/com/memelab/editor/CanvasEditorBridge.kt` (included unchanged for consistency)

## Test checklist

1. Polygonal Lasso: place 3+ points, finish by tapping near the first point, double-tapping, or using Finish Poly; verify Set/Add/Subtract and undo/redo.
2. Magnetic Lasso: trace a high-contrast object edge; compare attraction radius settings; verify selection remains independent of artwork pixels.
3. Select by Color: choose exact and higher tolerance; verify distant matching colors are included and transparent pixels are excluded.
4. Locked active layer: verify all selection-only tools remain usable.
5. Symmetry: draw a stroke and confirm its mirror preview and committed result.
6. Radial: test 4, 8 and 12 copies and verify preview matches the committed result.
7. Parallel: draw at several angles and verify the stroke follows the selected guide direction.
8. Perspective: verify the one-point guide fan and guide-angle constraint.
9. Concentric: verify the stroke follows the circle radius established at stroke start.
10. Confirm the existing Stage 18 rotated canvas, Stage 19 brushes, Stage 20 masks and legacy ruler tools still behave as before.

## Verification limits

The ZIP archive is integrity-checked. The supplied source snapshot is partial: it omits Gradle configuration, Android resources/manifest and several referenced model, tool-panel and legacy ruler implementation files. Therefore a complete Android Gradle build and device test cannot be performed from this package alone. This is an integration candidate, not a verified release APK.

## Known scope notes

- Magnetic Lasso uses local luminance-gradient attraction, not a trained object-segmentation model; it may need manual correction around low-contrast edges.
- Select by Color uses RGB distance, not perceptual Lab color distance.
- Perspective mode is a one-point guide fan; it is not a full multi-vanishing-point perspective ruler.
- Concentric guide spacing is fixed at 40 document pixels in this implementation.
