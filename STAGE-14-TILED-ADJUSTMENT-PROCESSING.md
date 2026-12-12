# Stage 14 — Tiled Adjustment-Layer Processing

## Scope
This stage reduces peak scratch memory in the existing editable adjustment-layer compositor. It is a bounded row-tile implementation for Curves and Hue/Saturation adjustments, not a claim that the entire document renderer has become a tile-cached renderer.

## Changes
- `LayerTreeRenderer.applyAdjustmentInPlace` now processes 128-row horizontal tiles.
- Each tile reads only its own source pixels, transforms them, and writes them back before moving to the next tile.
- If an adjustment mask exists, only the corresponding mask rows are read for the current tile. Mask coordinates are scaled to the source document dimensions, preserving differently sized masks.
- The HSV scratch array and curve lookup behavior remain reused as before.
- Adjustment layer opacity, alpha preservation, mask blending, Curves, and Hue/Saturation behavior remain in place.

## Memory impact
For a 3000-pixel-wide document, the source scratch array is approximately 1.46 MiB per 128-row tile instead of approximately 34.3 MiB for a full 3000x3000 IntArray. A same-width mask tile adds approximately another 1.46 MiB while processing a masked adjustment. The actual bitmap and compositor working surface remain full-document allocations; this stage does not remove those.

## Compatibility and limitations
- No layer model, blend mode, folder, mask, or adjustment UI changes.
- No destructive flattening; source layers remain editable.
- Rendering still processes every pixel of the adjustment layer. This reduces peak temporary array memory, not total computation time.
- Full Android Gradle build and on-device validation were not available in this environment.
