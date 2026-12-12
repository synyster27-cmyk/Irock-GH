# Stage 17F — Unified Undo / Redo History

## What changed

- Replaced the parallel bitmap-history fallback with one chronological document snapshot history.
- Undo and Redo now restore the complete raster/image layer stack, active layer index, stable layer IDs, layer transforms, opacity, visibility, blend mode, effects, alpha-lock/reference flags, folder tree, and vector document.
- Snapshots also preserve the selection mask, selection-active flag, and selection mode so selection transforms can be reverted with their artwork.
- Added named history entries (`Add Layer`, `Import Image`, `Add Text`, `Place Material`, `Apply Filter`, `Transform Layer`, `Merge Down`, etc.).
- Mirrored the latest undo/redo descriptions into `EditorUiState` through `CanvasEditorBridge`.
- Added `beginHistoryTransaction` / `endHistoryTransaction` so continuous opacity-slider drags become one undo step instead of dozens.
- Wired Compose Layer Window, legacy Layer Window, and the legacy layer dialog to use those opacity transactions.
- Routed Compose layer visibility, opacity, blend mode, and alpha-lock actions through the canvas history-aware APIs rather than directly mutating layer objects.
- Added history checkpoints for layer add/import/duplicate/delete/reorder/rename, material placement, text/image insertion, filters, layer property changes, vector object edits, rasterization, canvas background changes, and direct layer transforms.
- Cancelled selection/advanced transform previews discard their provisional history checkpoint; confirmed transforms retain it.
- Added a bounded history memory policy: maximum 20 entries and approximately 96 MiB of retained snapshot bitmaps, keeping at least one newest snapshot. If a snapshot allocation runs out of memory, editing continues rather than crashing, but that operation may not be undoable.
- Removed the obsolete `EditorHistory` bitmap-only stack so there is no second independent Undo/Redo source.
- Renamed the legacy layer-window-only `LayerItem` model to `LayerWindowItem` and changed it to use each layer's stable ID, resolving a duplicate top-level model declaration.

## History coverage

| Operation | History behavior |
|---|---|
| Brush, eraser, fill and raster edits | Full document checkpoint before edit |
| Vector shape/object creation and editing | Full vector-document checkpoint |
| Text and imported image layers | Undoable layer insertion |
| Material placement | Preview is non-destructive; Confirm adds one undoable layer; Cancel adds no history |
| Transform and rotation | One checkpoint per transform gesture/control edit; Cancel discards provisional checkpoint |
| Layer add, duplicate, delete, reorder, merge, clear | Full stack snapshot |
| Layer visibility, opacity, blend, lock, alpha lock, effects, rename | Full stack snapshot; opacity drag grouped into one transaction |
| Filters and rasterization | Full stack snapshot |
| Folder operations | Full stack/tree snapshot |

## Deliberate exclusions

- View-only changes such as zoom, pan, grid visibility, active tool selection, and active color selection do not enter artwork history.
- Selection-mask painting still has its dedicated Selection Undo/Redo controls. The selection mask is nevertheless captured in document snapshots used by the main history, so confirming/cancelling selection transforms does not leave the artwork and mask out of sync.
- Material preview changes are temporary until Confirm; Cancel simply discards the preview.

## Validation

- Source-level Kotlin parser screening completed for modified files; no parser errors or duplicate declarations were reported.
- A complete Gradle/Android build and device test were not available in this environment.
