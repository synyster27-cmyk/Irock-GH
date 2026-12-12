# Stage 37 — Procedural Gradient Layers & Persistent Editing

## Implemented

### Recipe-backed rendering
- Gradient recipes are now associated with the actual canvas layer using its stable layer ID, rather than relying only on a potentially duplicated display name.
- The recipe is the editable source of truth. The layer bitmap is treated as a disposable render cache for compatibility with the existing layer tree, compositing, thumbnails, transforms and export pipeline.
- The canvas checks recipe signatures and document dimensions before drawing. After a project is loaded, a changed recipe or missing cache is rendered again before the layer stack is drawn.
- Existing Stage 35/36 projects whose recipe entries do not contain a layer ID are supported through a legacy name match; the next edit upgrades the entry to stable-ID association.

### Non-destructive recipe editing
- Updating a gradient changes its saved recipe and regenerates its layer cache; it no longer applies a destructive raster filter to the selected layer.
- Recipe updates are included in layer-stack undo/redo snapshots together with the corresponding raster cache.
- Project settings continue to serialize gradient recipes, so a loaded AVA project can rebuild the gradient render from the saved recipe.
- Existing layer transform, visibility, opacity, blend and hierarchy behavior remains supplied by the canvas layer model.

### Expanded gradient controls
- Added radial radius control.
- Added X/Y gradient offsets so the gradient field can be repositioned independently of the whole layer.
- Added reverse direction control.
- Retained type, color stops, angle, opacity, center, scale and rotation controls with live canvas preview.

## Files changed
- `app/src/main/java/com/memelab/editor/EditableGradientLayer.kt`
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`
- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `README-37.md`

## Validation
- `ProfessionalFillEngine.kt` and `EditableGradientLayer.kt` compiled with `kotlinc` against minimal Android graphics/JSON stubs.
- Stage 37 smoke test passed for normalized recipe values, gradient render dimensions and non-contiguous fill regression.
- Source ZIP integrity was checked after packaging.
- A full Android Gradle build and physical-device test were not possible from this partial source snapshot, which does not include the complete Gradle project, all model/source dependencies, resources or external libraries.

## Limitations
- The existing layer model is raster-backed. Stage 37 makes the saved recipe authoritative and rebuilds its bitmap cache from that recipe; it does not replace the whole layer/compositor architecture with a vector/procedural GPU renderer.
- Whole-layer movement, scaling and rotation use the existing layer transform controls. Dedicated on-canvas gradient-stop drag handles and custom stop-position editing remain future work.
- Some layer operations outside the gradient edit/undo path (for example merging a gradient layer) naturally flatten it; the saved recipe may no longer correspond to a merged result.
