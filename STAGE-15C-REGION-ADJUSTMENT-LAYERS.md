# Stage 15C — Region-Based Adjustment Layers

## Changes

- Removed the adjustment-node rejection/fallback from `LayerTreeRenderer.renderRegion`.
- Region rendering now applies Curves and Hue/Saturation adjustments to the accumulated tile pixels at the same point in sibling order as the existing full-frame renderer.
- Adjustment masks are sampled using document-space coordinates, including non-document-sized masks, so a tile uses the corresponding part of the mask rather than stretching the entire mask over the tile.
- Pixel and mask scratch arrays are processed in horizontal chunks of at most 128 rows. The implementation does not allocate a document-sized pixel array for an adjustment.
- The alpha-coverage pass treats adjustment nodes as color operations that contribute no independent alpha coverage, while preserving the existing clipping-coverage flow.
- The original full-frame renderer remains unchanged as a fallback/reference implementation.

## Memory notes

For a 3000-pixel-wide document, each 128-row ARGB pixel scratch array is approximately 1.46 MiB. The adjustment mask scratch array is limited to the corresponding mask region for those rows. Actual peak memory also includes the tile's working bitmap, masks, and other compositor buffers; this is not a claim that the whole render uses only 1.46 MiB.

## Verification

- `LayerTree.kt` compiled with `kotlinc` against minimal Android graphics/model stubs (syntax and type-shape check only).
- ZIP integrity checked after packaging.
- Confirmed there are no nested ZIP/RAR files and no extra enclosing project folder.
- A full Android Gradle build, pixel-for-pixel comparison against Android's real Canvas renderer, and on-device performance tests were not available in this environment.

## Scope and limitations

This adds adjustment support to the region-rendering API. It does not yet switch the live editor canvas to region rendering, add a persistent tile cache, or prove pixel-equivalence for every blend/mask/folder combination. Those remain subsequent integration and verification work.
