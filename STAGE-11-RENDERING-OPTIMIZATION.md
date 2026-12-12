# Stage 11 — Rendering Pipeline Optimization

## Change
- Selection overlay tint is now drawn directly from the existing ALPHA_8 selection mask using a reusable Paint with a PorterDuffColorFilter.
- Removed the per-frame document-sized ARGB_8888 tint bitmap, its extra Canvas, and its immediate recycle from `MemeCanvasView.onDraw()`.
- The selection mask remains separate from artwork and export; only its display path changed.

## Memory impact
For a 3000 × 3000 document, the removed temporary ARGB_8888 bitmap represented approximately 34.3 MiB of allocation per redraw while a selection was visible. The new path uses the existing ALPHA_8 mask and a reusable Paint.

## Scope and limitations
- No toolbar, brush selector, brush engine, smudge settings, or layer workflow changes.
- This does not eliminate the two persistent hardware frame buffers, adjustment-layer pixel arrays, or other full-document compositing costs. Those require separate, carefully tested renderer work.
- The tint now relies on Android's bitmap color-filter rendering path; visual parity should be checked on-device, especially at fractional zoom.
- Full Gradle build and device testing were not available in this environment.
