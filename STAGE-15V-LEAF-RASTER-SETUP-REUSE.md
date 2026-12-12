# Stage 15V — Leaf Raster Setup Reuse

## Scope

Continues from Stage 15U. Changes are limited to `LayerTree.kt` and this note.

## Changes

1. Added one renderer-owned region leaf Canvas. `renderLeafRegionBitmap` rebinds it to the acquired region bitmap instead of allocating a new Canvas for every leaf raster operation.
2. Added one renderer-owned Paint for region leaf drawing instead of allocating a Paint for every leaf raster operation.
3. Normalizes mutable Paint state before every leaf draw (alpha, filtering, color filter, xfermode, shader, path/mask effects, typeface, and text alignment) so state from a previous leaf cannot leak into the next.
4. Detaches the shared Canvas from the bitmap in a `finally` block before the bitmap can be released to the scratch pool.
5. Synchronizes the public `renderLeafRegion` entry point because it uses the shared Paint. Region and cached viewport rendering already use the same reentrant renderer monitor.

## Semantics preserved

- Each leaf is still rasterized independently for the requested document-space region.
- The existing document translation, clipping, temporary opacity/blend normalization, and enclosing compositor behavior are unchanged.
- No leaf pixel cache is introduced; changing layer pixels, transforms, masks, or effects cannot return stale cached leaf pixels.
- Adjustment ordering, nested/pass-through folders, clipping, masks, opacity, and blend modes remain on their existing paths.
- Full-frame rendering/export is unchanged.

## Validation and limitations

Source-level checks confirm the reusable Canvas/Paint are used, Paint state is normalized for each draw, and Canvas detachment occurs in `finally` before scratch bitmap release. ZIP integrity and archive layout are checked.

A full Gradle/Android build, Android Canvas pixel-equivalence run, and on-device performance test were not available. This removes per-leaf Canvas/Paint object construction in the region path; no measured frame-time improvement is claimed.
