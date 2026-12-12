# Stage 17P — Live Layer Thumbnails & Folder Improvements

- Added `MemeCanvasView.layerNodeThumbnail()` to produce fresh, caller-owned previews for tree nodes.
- Folder thumbnails render the full folder subtree through `LayerTreeRenderer`, so visibility, child compositing, masks, clipping, folder opacity, and blend behavior are reflected in the preview.
- Updated the main Layer panel folder rows to show a thumbnail and child count alongside folder opacity/blend mode.
- Folder duplication now recursively duplicates node masks instead of silently dropping them.
- Corrected same-parent `moveNode()` index adjustment so reordering does not shift a node one position too far.
- Existing folder collapse, rename, duplicate, delete, merge, blend, opacity, drag/drop, and reference-layer controls remain available.

Thumbnails are generated on demand rather than retained in a stale bitmap cache. Refreshing the Layer panel therefore picks up current layer pixels and folder composition. Android Gradle build and device testing were not performed.
