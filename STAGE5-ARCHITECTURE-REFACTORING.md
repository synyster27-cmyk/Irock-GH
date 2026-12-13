# Stage 5 — Architecture Refactoring

## Goal
Create clearer boundaries between editor presentation, document persistence, canvas/document behavior, rendering, and tool engines without changing drawing behavior or project formats.

## Boundary introduced in this stage

### Document persistence
- `EditableProjectRepository` is the contract consumed by the editor for Gallery project loading and saving.
- `GalleryProjectRepository` owns primary/backup selection, project archive validation, atomic `.ava` replacement, last-known-good backup rotation, and thumbnail refresh.
- `GalleryStore` remains responsible for Gallery metadata and private-storage paths.
- `AvaProjectIO` remains responsible for encoding/decoding the editable project archive.
- `AtomicProjectFile` remains responsible for durable file replacement.

`MainActivity` now coordinates user-visible lifecycle and recovery decisions, but no longer implements the Gallery archive/backup transaction itself. The repository is created behind the interface, so a different storage implementation can be supplied later without changing the editor screen.

## Existing system boundaries retained
- Presentation: `MainActivity`, `EditorComposeShell`, `EditorViewModel`, and `CanvasEditorBridge`.
- Tool engines: `tools/` (brush, stabilization, texture, smudge, soften, fill, healing/clone, and related engines).
- Layer/document model and rendering: `CanvasElements`, `LayerTree`, and `LayerTreeRenderer`.
- Project serialization and recovery: `AvaProjectIO`, `GalleryStore`, `ProjectAutosaveManager`, and `AtomicProjectFile`.

## Deliberately not split in this stage
`MemeCanvasView.kt` and `MainActivity.kt` still contain large, tightly coupled areas. Moving their input routing, rendering, history, gesture state, and UI construction in one pass would create broad visibility and ordering changes. Those systems should be extracted incrementally behind narrow interfaces, with behavior tests for each seam, rather than mechanically moving thousands of lines.

## Compatibility constraints
- No `.ava` schema/version changes.
- No change to brush, pressure, taper, texture, Smudge/Soften, Fill, layer, vector, transform, or rendering algorithms.
- No change to Gallery New/Edit semantics or autosave timing/location.
- Primary project is never deleted before replacement; a verified primary is the only source rotated into the backup slot.
- Failed primary loading still falls back to the last-known-good backup.

## Validation status
Source-level inspection and ZIP integrity checks are performed for this stage. Android compilation and on-device save/recovery behavior must still be verified through the user's build environment; this project ZIP does not include a Gradle wrapper.
