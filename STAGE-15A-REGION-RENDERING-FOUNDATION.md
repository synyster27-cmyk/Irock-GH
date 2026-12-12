# Stage 15A — Region Rendering Foundation

## Implemented

Added `LayerTreeRenderer.renderLeafRegion(...)` in `LayerTree.kt`.

- Accepts a document-space origin and tile width/height.
- Treats the supplied target Canvas origin `(0,0)` as the tile's document origin.
- Clips drawing to the requested tile bounds and translates the Canvas by the negative document origin.
- Draws the existing `CanvasElement` directly into the tile target; it does not allocate a document-sized intermediate bitmap.
- Temporarily normalizes the leaf opacity/blend mode to match the existing `renderLeaf()` contract (the parent compositor applies node opacity/blend), and restores both properties and Canvas state in `finally`.
- Does not change the existing full-frame compositor or its callers.

## Deliberate scope boundary

This is the region-aware leaf primitive only. It does **not** yet make folder stacks, clipping coverage, masks, adjustments, or the editor viewport use tiles. Those are Stage 15B–15D work. Existing full-frame rendering remains the production path, avoiding a risky partial replacement.

## Verification

Source was inspected against the existing `CanvasElement` contract. A full Android Gradle build and on-device rendering test were not available in this environment. The archive integrity and root layout were checked after packaging.
