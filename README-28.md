# AVA Stage 28 — Gradient & Color Studio

Stage 28 adds a dedicated destructive color-finishing workflow for the active unlocked raster layer. It is exposed as **Gradient Studio** in the editor's quick tool palette, alongside the existing Adjust tool.

## Implemented

- **Multi-stop gradients**: enter 2–8 ordered hexadecimal color stops (comma, semicolon, or whitespace separated). Stops are interpolated evenly.
- **Gradient Map**: maps source-pixel luminance to the selected gradient, preserving source alpha and blending by Gradient Strength.
- **Linear Gradient Overlay**: applies the selected stops from left to right across the layer.
- **Radial Gradient Overlay**: applies the stops from the layer center outward.
- **Reverse direction**: reverses the gradient progression.
- **Master and RGB curve controls**: independent parametric S-curve strength controls for master, red, green, and blue channels.
- **Scaled live preview**: previews at up to 640 px on the longest side for responsiveness.
- **Full-resolution Apply**: applies the selected settings to the full active layer through the existing raster-filter commit path, which participates in the canvas undo history.
- **Cancel and Reset**: Cancel leaves the document unchanged; Reset restores the sample four-stop gradient and neutral curves.

## How to use

1. Open the quick tool palette and choose **Gradient Studio**.
2. Select Gradient Map, Linear Overlay, or Radial Overlay.
3. Enter 2–8 hex colors, for example `#10102F, #3156A8, #F2A65A, #FFF4D6`.
4. Adjust Gradient Strength and the master/R/G/B curve controls. Tap Update Preview after changing the stop text or mode.
5. Choose Apply to commit the full-resolution result, or Cancel to discard it.

## Technical notes and limitations

- The gradient map uses Rec. 709-style luminance weighting of the curve-adjusted RGB source.
- The curve controls are compact parametric S-curve-strength controls, not a freehand Bézier/node curve editor. Per-channel curves are independently adjustable, but arbitrary curve-point placement is not yet supported.
- Linear and radial overlays use fixed layer-relative geometry; draggable gradient handles and arbitrary gradient angles are not included in this stage.
- Gradient Studio currently processes the active unlocked raster layer destructively. It is not a live non-destructive adjustment layer and does not target vector objects or the full merged document.
- Gradient stop colors are entered as hex text; a dedicated stop-strip/color-picker editor is a future refinement.
- Preview is scaled for speed; Apply runs on the full-resolution active layer.

## Validation

- `GradientColorStudio.kt` compiled successfully with `kotlinc` against minimal Android Bitmap/Color API stubs.
- ZIP integrity was checked after packaging.
- The supplied source bundle is a partial Android source snapshot without the complete Gradle wrapper, manifest, resources, and all project dependencies. A full Android Gradle build and physical-device test were not possible here.
