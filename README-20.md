# Ava Stage 20 - Advanced Layer Masks & Clipping Workflow

Based on the supplied Stage 19 source snapshot. Replace these files in the complete Android project:
- `app/src/main/java/com/memelab/editor/EditorComposeShell.kt`
- `app/src/main/java/com/memelab/editor/MainActivity.kt`
- `app/src/main/java/com/memelab/editor/CanvasEditorBridge.kt`
- `app/src/main/java/com/memelab/editor/MemeCanvasView.kt`

## What Stage 19 already had
- Raster/image layers and hierarchical folders.
- Layer opacity, blend modes, alpha lock, clipping-to-below, reorder and merge.
- Folder opacity/blend mode, duplicate, move and merge.
- Node-level `maskBitmap` / `maskEnabled` fields referenced by the existing layer-tree model/renderer.

## Added in Stage 20
- Add a reveal-all mask to a raster/image layer.
- Add a hide-all mask to a raster/image layer.
- Enable/disable an existing layer mask without deleting it.
- Invert mask alpha.
- Fill mask to reveal all or hide all.
- Delete a layer mask.
- Matching mask controls for folders.
- Mask status indicator in the layer list.
- Single-layer duplication now duplicates its node mask.
- Undo/redo tree snapshots now deep-copy masks, include their memory in history budgeting, and dispose mask bitmaps when snapshots/nodes are discarded.

## Mask convention
- White/opaque = reveal.
- Transparent = hide.
- Mask edits are non-destructive and undoable through the layer-stack history.

## Not included yet
- Painting directly onto a mask with the brush/eraser.
- Mask thumbnail editing/selection as a separate target.
- Gradient-driven masks, mask feather/blur controls, or mask import/export.
- A full project-file serialization audit for mask persistence. The provided ZIP omits the project I/O implementation, so saving and reopening masked projects must be verified in the complete project.

## Important source limitation
This ZIP is a partial source snapshot. It omits Gradle files, resources, manifest, and referenced model/renderer/helper implementations. A full Gradle build and device test cannot be performed from this archive alone. The implementation uses the existing `LayerNode.maskBitmap` and `maskEnabled` model fields and expects the project's layer-tree renderer to composite those masks.

## Test checklist
1. Add reveal-all mask: artwork should look unchanged.
2. Add hide-all mask: associated layer/folder should disappear.
3. Toggle mask off/on: visibility should switch without losing mask pixels.
4. Invert mask: reveal/hide result should reverse.
5. Reveal All / Hide All: mask should fill to the expected state.
6. Delete mask: node should return to unmasked rendering.
7. Undo/redo each operation.
8. Duplicate a masked layer/folder and verify mask independence.
9. Save and reopen a masked project; confirm masks persist before release.
10. Confirm clipping-to-below and existing blend modes still work with masks.
