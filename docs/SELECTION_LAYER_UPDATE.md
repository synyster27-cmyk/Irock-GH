# Selection Layer update

Independent selection data is kept separate from artwork layers and excluded from artwork export.

Implemented in this update:
- Selection brush creates/extends a filled selection mask.
- Selection eraser subtracts from the mask without touching artwork.
- Overlay visibility toggle.
- Restriction toggle gates editor touch points and clips committed brush/eraser pixels to the selection mask in the target layer bitmap space.
- Invert and confirmed Clear actions.
- Independent selection Undo/Redo history (up to 30 operations), separate from artwork history.

Limitations:
- Selection persistence in saved project files is not implemented.
- Brush/eraser stroke commits and standard Bucket Fill now respect the selection mask at pixel level.
- Smudge and Soften still need mask-aware per-pixel processing.
- The Android build could not be run here because this archive has no Gradle wrapper and Gradle is not installed in the environment.

## Follow-up: Bucket Fill restriction

When Selection Restriction is enabled, Bucket Fill now intersects its flood-fill region with the independent selection mask in source-bitmap coordinates before committing. A fill with no selected pixels is ignored. This does not modify the selection mask or artwork outside the selected region.


## Follow-up: Smudge and Soften restriction

- When Selection Restriction is enabled and a non-empty selection exists, Smudge writes pixels only inside the rasterized selection mask and does not pick up pixels from outside it.
- Soften writes its softened result only inside the selection mask. Its blur sampling window can still read neighboring pixels outside the selection, so edge blending is not a fully isolated masked blur yet.
- Selection masks are still in-memory only. This repository currently has image export but no editable-project save/load format to attach the mask to; project persistence requires adding that project format first.
- Android compilation remains unverified in this environment.

## Follow-up: selection session recovery

- The current editor has no editable-project save/load format. To avoid claiming project-file support, this update adds session recovery instead: the independent selection mask is saved as a private PNG when the activity pauses and restored when the canvas is laid out again.
- The mask is stored separately from artwork and is not included in exported PNGs.
- The saved mask is scaled to the current canvas viewport on restore. Selection undo/redo history is not persisted.
- This is not per-project persistence; opening a different image in the same app session can still restore the previous session mask. A real editable-project format remains a separate required feature.

## Raster Alpha-Mask refactor
- Replaced the vector `Path` selection store with a canvas-sized `Bitmap.Config.ALPHA_8` mask. Alpha represents selection coverage; drawing uses anti-aliased brush strokes, optional blur, and `DST_OUT` erasing.
- Added `hasActiveSelection`, independent compressed Deflate snapshots (30 steps), alpha inversion, PNG mask session persistence, and a connected-region fill path for Selection Layer editing.
- Magic Wand writes connected-region pixels into the raster mask. Bucket fill restriction carries per-pixel selection coverage so soft mask alpha is retained.
- Normal brush/eraser stroke buffers are composited against a transformed selection mask with `DST_IN`; the normal-layer overlay is a dashed boundary while the Selection Layer is active it uses a blue tint.
- The existing smudge/soften path still uses its legacy boolean mask interface (thresholded at alpha 128); fully fractional alpha compositing for those tools is not yet implemented. Selection mask dimensions follow the editor view dimensions. Android compilation/device testing is still required.

## Fractional-alpha Smudge / Soften restriction
- Smudge and Soften now receive a per-layer `ByteArray` mask sampled from the ALPHA_8 selection bitmap without thresholding it to boolean values.
- Each Smudge output pixel blends its original value toward the smudged value by the selection alpha (combined with the brush stamp/strength weight).
- Each Soften output pixel blends its original value toward the blurred value by the selection alpha (combined with the brush stamp/strength weight).
- Smudge pickup is also attenuated by fractional selection coverage to reduce colour transfer across feathered edges.
- A zero-alpha mask pixel remains untouched; a 255-alpha pixel receives the full tool effect.

## Slim canvas integration
The slim `MemeCanvasView` now owns the independent ALPHA_8 selection mask and exposes Select Brush, Selection Eraser, Magic Wand, Invert, Clear, overlay visibility, restriction, and separate selection undo/redo controls in `MainActivity`.

When restriction is enabled, brush strokes are composited through the mask, Bucket Fill receives per-pixel coverage, and Smudge/Soften receive the fractional-alpha mask supported by their stroker implementations. The selection mask is excluded from PNG artwork export and is saved privately as `selection-session.png` when the activity pauses, then restored when the canvas is laid out. This is session recovery, not per-project persistence; the mask can carry over when a different image is opened. Selection undo/redo history is in-memory only.

The Magic Wand currently samples the canvas's base artwork bitmap (not a merged composite of every image layer). Device compilation and runtime testing are still required.

## Expanded ibis-style selection controls
- Added Select All and Deselect.
- Added selection expansion and contraction (3 px default radius).
- Added feathering (5 px default box-blur radius).
- Added confirmed Clear Pixels action, which erases only the active artwork layer within the selection mask.
- Added a direct Lasso button alongside Selection Brush, Selection Eraser, and Magic Wand.
- Selection edits are checkpointed in the independent selection undo/redo stack; artwork clearing uses artwork history.
