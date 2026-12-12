# Gallery reopen: root-cause fix

Symptoms: reopened artwork blank on the canvas (Layers panel fine), appears on first touch, app dies shortly after.

## Root causes (two independent defects)

1. **Immutable layer bitmaps (the crash).** `AvaProjectIO.load()` decoded every layer PNG with a plain
   `BitmapFactory.decodeByteArray()`, which returns *immutable* bitmaps. All tools wrap the active layer in
   `Canvas(bitmap)` (e.g. `commitBrushStroke`, `MemeCanvasView.kt` ~L3966), which throws
   `IllegalStateException: Immutable bitmap passed to Canvas constructor` when the first stroke is committed.
   Fix: decode with `inMutable = true`, ARGB_8888, with a mutable-copy fallback (`decodeMutableBitmap`).

2. **Pooled compositor buffer read after it was erased (the blank canvas).** Reopened projects always have a
   layer tree, so `onDraw()` goes through `LayerTreeRenderer`, which draws a *pooled* working bitmap into the
   canvas and immediately erases it / returns it to the pool. A hardware-accelerated View canvas only records a
   reference to the bitmap and reads pixels later on the render thread, so it saw an erased bitmap. A new
   canvas has no tree (flat renderer draws the layer bitmaps directly), so it was unaffected. The first brush
   touch builds a private, non-pooled stroke cache, which is why the artwork "reappeared" on touch.
   Fix: `renderTreeNodesForView()` composites into two view-owned, never-pooled frame buffers when the target
   canvas is hardware accelerated.

## Also fixed while tracing the load path

- Masks on layers / folders / adjustment nodes were never written to `.ava`; they are now saved (`masks/N.png`)
  and restored. Old files without masks still load.
- A layer missing from the saved tree is appended instead of being lost/leaked.
- A failed or out-of-memory load releases every bitmap it had decoded.
- `loadEditableProject` now disposes the old tree's masks, clears pooled compositor buffers and any
  half-finished stroke state.

Files changed: AvaProjectIO.kt, MemeCanvasView.kt.

Build/device verification: NOT run in the editing environment (no Android SDK / no network for the Android
Gradle Plugin). Verify with GitHub Actions and the device checklist in the chat summary.
