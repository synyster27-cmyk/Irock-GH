# Stage 35 — Editable Gradient Layers & Advanced Fill Engine

## Implemented

- Added `EditableGradientLayer`, a serializable gradient recipe with color stops, linear/radial/conical mode, angle, center, radius, opacity, reverse, offset, scale and rotation parameters.
- Added full-canvas transparent gradient rendering. The rendered bitmap is a raster cache; the recipe is stored separately so it can be re-rendered by a future layer-properties editor.
- Added a **Create as a separate editable gradient layer** option to Professional Gradient Fill. With no active selection it creates a new transparent image layer rather than overwriting the selected raster layer.
- Added **Edit Gradient Layer** to reopen a selected recipe and update its color stops, type, angle, opacity, center X/Y, scale and rotation offset, then re-render the selected layer in place.
- Gradient recipes are serialized into `gradientLayerDocumentsJson`, included in AVA editable-project tool settings, and restored when the project is opened.
- Selection-restricted gradient fills continue to use the existing raster/undo path, avoiding a false claim that the selection mask is persisted with the recipe.
- Added `AdvancedBucketFill.apply` with contiguous/non-contiguous flood regions, tolerance, gap closing, opacity and antialias-coverage handling. This is a reusable application engine for the bucket pipeline.

## Files changed

- `app/src/main/java/com/memelab/editor/EditableGradientLayer.kt` (new)
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`
- `app/src/main/java/com/memelab/editor/MainActivity.kt`

## Validation

- `ProfessionalFillEngine.kt` and `EditableGradientLayer.kt` compiled with `kotlinc` against minimal Android graphics/JSON stubs.
- Smoke tests passed for editable gradient bitmap rendering, contiguous region selection and bucket-color application.
- ZIP integrity check passed.
- Full Android Gradle build/device testing not performed because the supplied archive is a partial source snapshot without the complete Gradle wrapper, project resources and all imported editor dependencies.

## Limitations

- Gradient recipe edits re-render the raster cache in place. The layer is recipe-backed and can be edited again, but the displayed pixels are still rasterized; this is not a live vector/procedural layer evaluated on every canvas redraw. Offset values are stored in the recipe model; the current editor exposes center position, scale and rotation controls.
- Existing bucket tool provider is external to this source bundle. `AdvancedBucketFill` is implemented as a reusable engine, but cannot be safely wired into the absent provider in this archive. Existing bucket behavior is unchanged.
- Selection-restricted gradient fills are intentionally rasterized; the selection coverage mask is not yet serialized alongside editable gradient recipes.
