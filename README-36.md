# Stage 36 — Live Gradient Editing & Bucket Fill Integration

## Implemented

### Live gradient editing preview
- Editing a saved gradient layer now opens a live canvas preview overlay.
- Changing the gradient type, color stops, angle, opacity, center X/Y, scale or rotation updates the preview immediately.
- The preview is temporary and does not alter the artwork while editing.
- Cancel/dismiss discards the preview; Update removes the preview, applies the new render to the selected gradient raster layer through the existing undoable filter path, and updates its saved recipe.
- The preview uses the existing material-preview lifecycle, so the temporary bitmap is replaced/released as controls change.

### Bucket fill integration
- Added a **Non-contiguous: fill all matching colors** setting to the actual Bucket Fill properties panel.
- The setting is wired into `MemeCanvasView.applyBucketFill`, not just a standalone demo engine.
- Non-contiguous mode compares every pixel in the active fill reference against the tapped seed color using the existing fill tolerance setting and fills disconnected matching areas.
- The mode respects the supplied selection/alpha-lock coverage mask, keeps alpha-lock behavior, supports the bucket eraser, and preserves existing pixels above the fill when a separate upper line-art stack is being used with Fill Under Line Art enabled.
- Existing contiguous fill continues to use the project's established `BucketFill.findRegion` / `BucketFill.paint` path, preserving boundary mode, grow/inset, gap recognition, reference-layer sampling and line-art-aware behavior.
- The new mode setting is saved and restored in AVA project tool settings. Default remains off to preserve existing projects' behavior.

## Files changed
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`
- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `README-36.md`

## Validation
- `ProfessionalFillEngine.kt` and `EditableGradientLayer.kt` compiled with `kotlinc` against minimal Android graphics/JSON stubs.
- Smoke tests passed for contiguous region selection, non-contiguous disconnected-color selection, and tolerance matching.
- ZIP integrity checked after packaging.
- Full Android Gradle build and device testing were not performed because the supplied archive is a partial source snapshot without the complete Gradle wrapper, resources, and external editor dependencies.

## Limitations
- Gradient layers remain recipe-backed raster layers. Stage 36 adds an immediate on-canvas edit preview, but the final layer is still rasterized when Update is pressed; it is not yet a procedural layer rendered from its recipe on every canvas redraw.
- Non-contiguous mode intentionally compares seed-color similarity across the selected sample and does not apply contiguous line-art boundary/gap recognition. Switch it off to retain the existing line-art-aware contiguous fill workflow.
- The non-contiguous fill path is CPU-based and scans the sampled bitmap; very large canvases may take longer than the optimized contiguous path.
