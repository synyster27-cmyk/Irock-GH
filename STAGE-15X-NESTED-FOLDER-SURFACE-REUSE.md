# Stage 15X — Nested Folder Surface Reuse

## Goal
Reduce temporary tile-sized bitmap allocation during region rendering of isolated (non-pass-through) folders.

## Change
`renderNodesRegion` now accepts an optional caller-owned output bitmap. When supplied, that bitmap is cleared and used directly as the sibling stack's working surface. The renderer does not acquire a second working bitmap, does not copy the completed stack back into the folder surface, and does not release the caller-owned bitmap.

`renderFolderRegion` uses this path for isolated folders. The folder's already-acquired `content` surface becomes the child stack's working bitmap. The normal path remains unchanged for the document root and pass-through folders, where the stack must still be composited into its parent target.

## Preserved behavior
- Child order and traversal plan reuse.
- Adjustment layers applied to the accumulated sibling stack.
- Clipping-base ownership and release behavior.
- Child leaf/folder masks, opacity, blend modes, and folder compositing.
- Pass-through folder rendering and alpha-coverage generation.
- Full-frame renderer and export path.

## Ownership
The caller owns `outputBitmap`. `renderNodesRegion` only clears and draws into it; it never adds it to or removes it from the renderer's bitmap pool. `renderFolderRegion` retains responsibility for returning its `content` bitmap on success or releasing it on failure.

## Expected effect
For each isolated folder rendered in a region, this removes one additional tile-sized working bitmap acquisition and one final full-tile bitmap copy. Nested isolated folders can benefit recursively. This is an allocation/copy reduction, not a measured frame-time claim.

## Validation limits
Source-level checks and ZIP integrity checks were performed. No Gradle/Android SDK build, Android Canvas pixel-equivalence test, or physical-device profiling was available in this environment. Validate nested isolated/pass-through folder combinations, clipping, masks, adjustments, opacity, and blend modes on Android before treating pixel equivalence as established.
