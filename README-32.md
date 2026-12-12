# AVA Stage 32 — Professional Gradient Editor

Stage 32 extends the existing Gradient & Color Studio with spatially editable gradients, stop-position editing, and reusable built-in presets.

## Implemented

- **Draggable gradient handles:** touch the preview to position the selected start, end, or radial-center handle. The handle selector switches between the three control points. Linear gradients now project pixel coordinates onto the user-defined start-to-end vector instead of always running horizontally.
- **Editable gradient stop positions:** choose a stop index and adjust its normalized location from 0–100%. Stop positions are kept in order and constrained by adjacent stops to prevent crossing. Existing 2–8 stop parsing remains supported; when positions are not supplied, stops remain evenly spaced.
- **Radial gradient geometry:** the radial center is configurable, and the radial radius is exposed in the engine settings for future UI expansion.
- **Built-in presets:** Sunset, Ocean, Neon, Sepia, and Pastel populate the stop editor and update the preview.
- **Non-destructive preview workflow:** preview remains scaled; Apply continues to process the full-resolution active raster layer through the existing undoable filter operation. Cancel does not apply changes.
- Existing gradient-map, RGB curve, opacity, and reverse-direction behavior is retained.

## Validation

- `GradientColorStudio.kt` compiled successfully with `kotlinc` against minimal Android Bitmap/Color API stubs.
- Stage 31 ZIP passed `unzip -t` before modification.
- Final archive passed `unzip -t` after packaging.
- Full Android Gradle build and physical-device testing were not performed because the provided source snapshot does not include the complete Android project, manifest, resources, Gradle wrapper, or dependencies.

## Limitations

- The preview touch target currently maps the full ImageView bounds to normalized canvas coordinates; FIT_CENTER letterboxing may make the handle position slightly offset when the preview aspect ratio differs from the view bounds.
- Gradient stop colors are still edited through the existing HEX stop input; this stage adds position editing, not an individual color dialog for every stop.
- Radial radius is available in the processing engine but does not yet have a dedicated on-screen slider or second radius handle.
- Presets are built-in starting points; a user-managed persistent gradient preset library and import/export are future work.
