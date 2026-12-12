# AVA Stage 22 — Professional Image Adjustments

## What this stage adds

Stage 22 builds on the existing Stage 17Q adjustment entry point instead of adding a duplicate Adjust tool. The previous source already exposed brightness, contrast, saturation, hue, exposure, temperature, tint and vibrance controls, but the supplied Stage 21 snapshot did not include the referenced `ColorAdjustmentValues` / `BitmapColorAdjustments` implementation. This package supplies that engine and expands the dialog.

### Adjustment controls

- Brightness
- Contrast
- Saturation
- Hue
- Exposure
- Temperature
- Tint
- Vibrance
- Black point and white point (input-level remapping)
- Shadows, midtones and highlights (tonal-range controls)
- Red, green and blue balance

### Preview and apply behavior

- Preview is generated from a downscaled copy (maximum dimension 640 px) for responsive interaction.
- Cancel discards the preview and does not modify the active layer.
- Reset returns every adjustment to zero.
- Apply processes the full-resolution active raster layer and uses the existing `applyRasterFilter` undo transaction.
- Pixel alpha is preserved; fully transparent pixels are passed through unchanged.
- Source bitmaps are not modified by the adjustment engine.

## Integration files

Replace the following in the complete Android Studio project:

- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `app/src/main/java/com/memelab/editor/ColorAdjustmentEngine.kt` (new file)

Other Stage 21 source files and README history are included unchanged for continuity.

## Scope and limitations

- These are raster adjustments applied to the currently active unlocked raster layer, not a full-composite adjustment layer.
- Apply is destructive to that layer's pixels, but undoable through the existing layer undo system.
- Non-destructive adjustment layers, editable per-channel spline curves, gradient maps, selective masks and full-document adjustment stacks are not implemented in this stage. They require layer-model, renderer and project-serialization changes and should be developed as a separate architectural stage.
- Tonal-range controls use smooth luminance-weighted channel adjustments; they are not a parametric curves editor.
- Preview quality is reduced while adjusting large images; Apply always uses the original layer resolution.

## Verification

The ZIP archive is integrity-checked. The supplied project snapshot does not include Gradle wrapper/build files, Android manifest/resources, and multiple supporting source classes referenced by the four-file editor snapshot. Therefore a complete Android Gradle build and device test cannot be performed from this package alone. Integrate into the complete project and run the checklist below before treating this as a release.

## Test checklist

1. Open Adjust on an unlocked raster layer.
2. Change each control and confirm the preview updates.
3. Confirm transparent pixels remain transparent.
4. Cancel and verify the original layer is unchanged.
5. Reset and verify all values return to zero.
6. Apply and verify the full-resolution result is committed.
7. Undo and redo the adjustment.
8. Confirm locked layers and non-raster layers are rejected gracefully.
9. Test large images for memory pressure and preview responsiveness.
10. Confirm Stage 18 canvas rotation, Stage 19 brush library, Stage 20 masks and Stage 21 selection/rulers remain intact.
