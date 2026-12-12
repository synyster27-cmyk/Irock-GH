# Stage 23P — Freehand Mask Painting & Animated Mask Keyframes

## Implemented
- Added a touch-driven, normalized-coordinate mask painter (`AnimationMaskPaintView`). White strokes add reveal area; red/erase-mode strokes subtract it.
- Added round-capped brush strokes with adjustable width, undo-last-stroke and clear controls.
- Added the `MASK_PAINTED` per-layer effect. Painted mask geometry is rasterized independently for each layer bitmap and composited into that layer only.
- Added mask reveal keyframes storing timeline time and reveal fraction. Smoothstep interpolation evaluates the reveal amount at each frame time.
- Added a reveal slider and “Add keyframe at current frame” action to the per-layer mask editor.
- Persisted normalized strokes and mask keyframes in the existing per-layer SharedPreferences JSON settings. Existing Stage 23O settings remain backward compatible because the new arrays are optional.
- Painted masks participate in the same timeline preview and GIF/MP4 export effect processing used by earlier stages.

## Source changes
- `AnimationMaskPainting.kt` — normalized stroke/keyframe models, painter view, keyframe interpolation.
- `AnimationLayerEffects.kt` — painted-mask rasterization and per-frame reveal evaluation.
- `MainActivity.kt` — painter controls, keyframe capture, settings serialization and effect selection.

## How to use
1. Open the animation timeline and choose **Mask Editor**.
2. Select a layer and choose **Freehand painted mask**.
3. Paint white areas to reveal; enable **Erase** to subtract areas. Use Undo stroke or Clear as needed.
4. Set reveal to 0% and add a keyframe at the start of the animation, then move to a later frame, set reveal to 100%, and add another keyframe.
5. Preview, then Save. The mask is stored for that layer and is used in timeline preview and export.

## Validation and limitations
- `AnimationMaskPainting.kt` and `AnimationLayerEffects.kt` compiled with Kotlin/JVM against lightweight Android/model stubs.
- ZIP integrity was checked after packaging.
- No full Android Gradle build or device test was possible because the supplied source archive does not include the complete Android project configuration (Gradle wrapper/build files, manifest/resources and all dependencies).
- The painter is a basic single-view mask canvas: no pressure sensitivity, multi-touch, lasso/Bézier tools, mask transform handles, or GPU acceleration yet.
- Mask keyframes animate reveal progress through painted strokes; they do not yet animate individual stroke geometry, brush size, or mask position/rotation.
