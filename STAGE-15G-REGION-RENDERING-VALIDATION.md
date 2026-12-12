# Stage 15G — Region Rendering Validation

## Changes

- Corrected region-mask composition to use one document-wide mask-to-document transform for every tile. The prior implementation cropped and independently rescaled each tile's mask, which could alter filter sampling at tile edges compared with the full-frame path.
- Added `RegionRenderValidation` and `LayerTreeRenderer.validateRegionAgainstFullFrame(...)` as an opt-in diagnostic. It compares the full-frame renderer against both direct region rendering and cached-tile rendering, reporting compared pixels, mismatch counts and maximum per-channel error.
- The diagnostic is deliberately restricted to documents no larger than 1024 × 1024. It allocates a full reference frame and is intended for small test fixtures, not normal editing or production rendering.
- The diagnostic clears this tree's cached tiles before and after its run so its result cannot be contaminated by an earlier cached frame.

## Recommended validation fixtures

Run the diagnostic with regions that cross tile boundaries, especially x/y coordinates around 255/256 and 511/512. Include small documents containing:

1. Nested pass-through and isolated folders.
2. Folder opacity, blend modes and folder masks.
3. Clipped layers above and below folder boundaries.
4. Leaf masks whose dimensions differ from the document dimensions.
5. Curves and Hue/Saturation adjustment nodes, including masked adjustments.
6. Transformed image and paint layers, repeat transforms and non-normal blend modes.

Use `tolerancePerChannel = 0` first. If a platform's Canvas implementation has a documented rasterization difference, record the measured maximum error and only then decide whether a small tolerance is justified; do not silently mask mismatches.

## Verification limits

- Source-level review completed for the new mask mapping and diagnostic paths.
- Full Android Gradle build, Android instrumentation execution and on-device visual comparison were not available in this environment.
- The diagnostic is included so these comparisons can be run in an Android test/debug environment. Stage 15G must not be interpreted as proof that every composition combination has already passed on a physical device.
- Existing full-frame rendering remains available as the fallback and export path.
