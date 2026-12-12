# Stage 1 — Alpha Lock and Clipping

Implemented in the layer workspace:

- Alpha Lock is available for the selected raster Paint or Image layer. Brush strokes are masked by the layer's pre-stroke alpha; Bucket Fill uses the same alpha coverage; Smudge and Soften retain the original alpha channel after their color operation.
- Clipping is available on any layer above the bottom layer. The layer is composited through the effective alpha of the immediately lower layer. A clipped layer can itself provide the effective alpha mask for the next clipped layer.
- Both flags are stored in editable `.ava` project metadata and copied when duplicating layers.
- The canvas renderer and `renderComposite()` export path use the clipping result.

This is Stage 1 only. No layer groups or merge changes were added.

Build status: not verified in an Android Gradle build in this environment. ZIP integrity is checked separately.
