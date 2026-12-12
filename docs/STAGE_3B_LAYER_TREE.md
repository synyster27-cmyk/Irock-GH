# Stage 3B — Layer tree UI, history, and project persistence

- The layer workspace now renders a recursively indented tree with collapsible folder rows.
- Create Folder wraps the active layer. Folder actions include rename, duplicate, delete, merge, blend mode, opacity, and move out.
- Drag a layer/folder row onto a folder to move it into that folder; drag onto the layer-stack background to move it to the root. Dragging a folder into itself/one of its descendants is rejected.
- Structural snapshots now clone the complete tree and its raster leaves, so folder operations can be undone/redone without losing nesting or per-layer settings.
- `.ava` project metadata now optionally stores a recursive `layerTree` while keeping the existing flat `layers` array and PNG payloads. Older files without `layerTree` are loaded as a flat root tree.
- Existing Alpha Lock, clipping, and Merge Down data remains attached to raster leaves. Replacing an edited layer bitmap updates its tree leaf reference.

## Validation status

ZIP integrity is checked. This environment does not have Gradle or an Android SDK configured, so Android compilation, runtime rendering, drag/drop behavior, and round-trip `.ava` testing have not been executed. Please build and test on-device before relying on this update.
