# Stage 15Q — Region Raster Allocation Reduction

Continued from Stage 15P. This stage reduces temporary Android graphics object creation inside the tile cache-miss renderer.

## Changes

- Added region-renderer-owned reusable Paint objects for sibling blending, mask application, alpha coverage, and final tile-to-working-surface drawing.
- Reused Canvas instances for region mask and alpha-coverage operations; each Canvas is detached from its bitmap in a `finally` block.
- Reused a destination Rect for region mask mapping.
- Added region-only compositing and clipping-mask helpers, leaving the legacy full-frame helpers unchanged.
- Reset reusable Paint transfer modes after each operation to prevent state leaking between layers or tiles.

## Preserved

- Brush and pencil engines, finger input, layer model, blend-mode mapping, tile dimensions/cache limits, undo/redo, editor UI, and full-frame export.
- Region mask mapping remains document-space for node masks, preserving the existing tile-edge sampling behavior.

## Validation limits

Source-level structural checks and ZIP integrity are performed for this package. A full Android Gradle build, Android Canvas pixel-equivalence test, and physical-device performance measurement are not available in this environment. No speedup or visual-equivalence result is claimed until those tests are run.
