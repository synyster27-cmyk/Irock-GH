# Stage 15B — Region-Based Folder and Clipping Rendering

Continues Stage 15A. `LayerTreeRenderer.renderRegion(...)` now renders a requested document rectangle into a tile-sized target canvas, including:

- nested layer folders;
- pass-through and isolated folder behavior;
- folder blend mode and opacity;
- node masks mapped from document coordinates into the requested region;
- clipping-to-below coverage within the same region;
- alpha-only coverage traversal for pass-through folder clipping.

The requested region must be inside the document bounds. The tile target's `(0,0)` is the requested document origin. Leaf content is drawn through the Stage 15A translated/clipped canvas path; intermediate compositing buffers are tile-sized.

## Adjustment-layer limitation

If the tree contains an adjustment node, `renderRegion(...)` returns `false` without rendering. Callers must use the existing full-frame renderer for that tree until Stage 15C adds region-aware adjustment processing. This avoids silently rendering an incomplete tile.

## Compatibility

The existing `render(...)` and `renderNodes(...)` full-frame paths are unchanged. No editor call site has been switched to region rendering in this stage; Stage 15D will connect it to a bounded tile cache after the remaining region semantics are implemented.

## Verification

`LayerTree.kt` passed a Kotlin syntax/type-shape compilation against minimal Android graphics and project-model stubs. This is not a full Android Gradle build and does not validate pixel output on a device. Full-frame/tile pixel-equivalence tests and device testing remain outstanding.
