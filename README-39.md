# Stage 39 - Lightweight per-stroke undo and faster live brush

Only `app/src/main/java/com/memelab/editor/MemeCanvasView.kt` changed.

## Undo / redo
- Brush, Eraser, Smudge, Soften, Bucket Fill and Healing/Clone no longer clone every layer before each stroke.
- The active layer is copied once at touch-down. At finger-up the copy is compared with the layer and only the
  changed rectangle is stored as one history step.
- A stroke that changes nothing (for example setting the healing source) now creates no undo step.
- Redo works the same way: undoing swaps the stored rectangle with the current pixels.
- History limit raised from 20 to 100 steps. The 96 MB memory budget still applies, but small strokes are now
  tiny, so far more steps fit.
- Layer operations, transforms, merges, vector edits and similar still use the full snapshot system, mixed in
  the same undo order.
- If memory runs out while taking the one-layer copy, that stroke falls back to the old full snapshot.

## Live brush
- Removed a per-move redraw of the whole stroke into a full-canvas bitmap that was thrown away at commit
  (this made long strokes slower and slower).
- The live preview path is now built incrementally instead of rebuilt from every point on every frame, and
  the preview Paint is reused.
- While a brush stroke is in progress the layer stack is composited once at touch-down and that single bitmap is
  drawn each frame, instead of re-compositing every layer on every frame.
- The cache is released on finger-up, cancel, two-finger navigation and eyedropper long-press.

## Not changed
- Smudge/Soften still composite all layers each frame while dragging (they edit the layer in place).
- The final stroke is still rendered at finger-up with the existing pressure/taper logic.
- The selection overlay still builds a tinted bitmap each frame.

## Validation
- Not compiled: this environment has no Android SDK or Kotlin compiler. Brackets were checked and every edit was
  applied against exact text matches, but the build and device behavior need to be tested.
