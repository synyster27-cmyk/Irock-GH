# Stage 41 - Smoother Smudge, Soften and fill

Changed files:
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`
- `app/src/main/java/com/memelab/editor/tools/BucketFill.kt`

## Smudge / Soften / Healing display
- At touch-down the layers BELOW the active top-level layer (or folder) are composited once into a cached bitmap.
  Each frame draws that bitmap and then renders only the active layer and the layers above it.
- Clipped layers keep their base layer in the live part so clipping still renders the same.
- Falls back to the normal full render when there is no layer tree, or nothing is below the active layer.

## Smudge / Soften background stamping
- The pixel work for each touch move now runs, in order, on one background thread. The touch handler returns
  immediately, so a big brush no longer stalls the screen or drops touch events.
- Finger-up, undo and redo wait for queued work to finish before touching the layer or history.
- A failed step is logged and skipped instead of crashing the app.

## Bucket fill
- Shrink (negative Grow) no longer boxes every edge pixel into an ArrayList each pass; it uses a plain int array.

## Not changed
- Bucket fill, magic wand and select-by-color still run on the main thread. Moving them off it needs the undo
  step and the fill result to be committed together, which is a separate, riskier change.
- Healing/Clone dabs still run on the main thread (one dab per move).

## Validation
- Not compiled or run: no Android SDK or Kotlin compiler here. Brackets were checked and every edit was applied
  against exact text matches. Build and test on a device.

## Stage 42
See `docs-stage42-more-blend-modes.md` for the eight additional blend modes and Android 10+ compatibility behavior.
