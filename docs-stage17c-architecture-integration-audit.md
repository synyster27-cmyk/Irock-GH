# Stage 17C — AVA Architecture & Feature Integration Audit

Audit baseline: `Ava-Stage-17B-Transform-Rotation-HUD.zip` (Stage 17B source snapshot).

## Executive result

The project has a substantial Android canvas engine and a Compose editor shell, but the shell is **not yet a fully integrated single-source-of-truth editor**. Several controls render correctly while their callbacks update only Compose state or fall through to no-op defaults. The existing `MemeCanvasView` remains the real document/tool engine; `EditorViewModel` currently mirrors part of its state.

This audit is a source inspection, not a successful Android build or runtime test. No Gradle wrapper or installed `gradle` executable was present in the supplied project/runtime.

## P0 — Must fix before calling the shell integrated

| Area | Finding | Evidence / impact | Required correction |
|---|---|---|---|
| Transform HUD | `TransformOverlayView` is not instantiated or referenced outside its own source file. `bindRotationState(viewModel)` has no caller. | The Stage 17B badge can display for programmatic Compose slider changes, but actual canvas transform-handle gestures do not currently feed the HUD through this class. | Connect the real transform interaction surface to `EditorViewModel`, or remove the unused overlay and publish rotation events from the transform implementation actually used by the canvas. |
| Material | Compose Material controls update only `EditorUiState`; `MainActivity` does not provide `importMaterial`, `confirmMaterial`, `cancelMaterial`, or `setTransformRotation` callbacks in its `EditorShellCallbacks`. | Built-in material selection, import, confirm/cancel, placement rotation/scale/opacity are not connected from the Compose popover to `MemeCanvasView` in this shell. | Route material selection and placement properties to `MaterialGenerator` and `MemeCanvasView` preview APIs; make confirm/cancel transactional and undoable. |
| Selection | Selection popover changes `selectionMode` in Compose state only. | It does not call `MemeCanvasView` selection APIs; the displayed mode can disagree with the canvas selection. | Map modes/actions to `SelectionState` and canvas selection APIs, then observe canvas state back into Compose. |
| Stabilizer | Compose slider updates `EditorUiState.stabilizer` only. | It does not update `StabilizerState` or the canvas stroke pipeline. | Connect slider/method/fade values to the existing stabilizer state and canvas processor. |
| Shape | Compose shape choices update `EditorUiState.shapeMode` only. | They do not update `ShapeToolState` used by `MemeCanvasView`. | Map selected shape and options to `ShapeToolState`; publish the active value back to the shell. |
| Ruler | Compose ruler choices update `EditorUiState.rulerMode` only. | They do not update `RulerState` / `RulerGuideOverlay`. | Connect ruler mode, visibility, and symmetry controls to the existing ruler state and overlay. |
| Tool properties | Thickness and opacity sliders in `TOOL_PROPERTIES` use empty lambdas; preset buttons also have empty handlers. | These controls are visual placeholders and do not change brush/eraser or other tool settings. | Bind each control to `ToolPropertiesState` and the active canvas tool, preserving independent brush and eraser profiles. |

## P1 — State consistency and correctness

| Area | Finding | Risk / required correction |
|---|---|---|
| State ownership | `EditorViewModel` is a plain Kotlin class, not an AndroidX lifecycle `ViewModel`; canvas state remains in `MemeCanvasView`, while Compose keeps a second mutable copy. | Activity recreation/process death can lose shell state, and mirrored values can drift. Move state holder to lifecycle ViewModel + `SavedStateHandle`; define explicit one-way event/state synchronization with the canvas engine. |
| Layer identity | Compose layer IDs are generated as `canvas-layer-$index`. | IDs identify positions, not layers. Reordering changes what an ID means; use stable IDs owned by the document/layer model. |
| Layer thumbnails | `LayerItem.thumbnailUrl` is not consumed; the Compose layer list draws a fixed gray box. | Thumbnails are placeholders, not live previews. Use a bounded thumbnail cache keyed by stable layer ID and invalidate on layer edits. |
| Layer actions | Compose mutates its layer list and also calls canvas callbacks. | This dual mutation can diverge if a canvas operation rejects/fails (locked layer, invalid merge, etc.). Canvas operation result should be authoritative; update Compose from emitted document state. |
| Clear layer | `EditorViewModel.clearActiveLayer()` only marks the UI dirty; it does not clear a bitmap. The callback does the real operation but its Boolean result is ignored. | UI may claim success when the canvas rejects clearing a locked/alpha-locked layer. Use operation results and refresh state. |
| View reset | `resetView` callback only calls `canvas.invalidate()`. | It does not reset zoom/pan. Add a real viewport reset API. |
| Tool routing | Tool selector exposes transform, text, filter, special, canvas, and settings, but `MainActivity.setTool` maps unhandled names to `CanvasTool.BRUSH`. | Selecting unsupported entries silently activates Brush. Either implement each route or mark unavailable/disabled until its engine exists. |
| Eyedropper | Compose sets the color before sampling and receives tool-state changes, but no explicit Compose color-state update is wired from the canvas sampling result. | Swatch and canvas can disagree after sampling. Add a canvas `onColorChanged` event and update both state and history from it. |
| Rotation snap | `TransformOverlayView` has its own `snapRotationToCardinal` flag and separately snaps before calling the ViewModel. | Changing the Compose switch does not update the overlay instance; there is no instance currently bound. Centralize snapping in one transform controller. |

## P2 — Existing engine capabilities not fully surfaced by the Compose shell

- Existing project archive IO is present in `AvaProjectIO`, but the Compose Back/Menu path currently exports rendered images and does not expose Save/Open `.ava` project actions.
- Autosave/recovery after process death is not established by the inspected shell.
- Layer stack UI does not expose folder/group tree operations, clipping, reference-layer controls, or layer FX already represented in parts of the engine.
- Selection UI only lists four labels; the engine has richer mask/clipboard operations that are not exposed in this Compose shell.
- Material browser list is a small fixed set and not the complete procedural material/import workflow described in earlier stages.
- Tool availability and state for text, transform, filter, special pen, canvas, and settings need a capability registry rather than fallback-to-brush behavior.
- No automated unit/instrumentation tests were found in the project snapshot.

## What is already connected in the audited shell

- Compose owns the visible top/bottom toolbar layout and embeds the existing `canvasFrame` through `AndroidView`.
- Undo/redo button callbacks invoke `MemeCanvasView.undo()` / `redo()`, and the canvas history callback updates `canUndo` / `canRedo` in Compose.
- Color slider/swatches call the Compose color setter and the host callback, which writes `canvas.brushColor`.
- Layer add/delete/duplicate/merge/visibility/opacity/blend/alpha-lock/move/select callbacks are present in `MainActivity`; refreshes mirror canvas layer metadata back to Compose.
- View flip and grid toggling have host callbacks. The View reset callback is currently only an invalidate, not a viewport reset.
- Export PNG, transparent PNG, JPG, and gallery-exit callbacks are connected.
- Fullscreen state hides Compose toolbars and displays a Compose exit control.

## Recommended implementation order after this audit

1. **17D — Single Source of Truth & Canvas Event Bridge:** stable layer IDs, lifecycle ViewModel, typed canvas events, operation results, color/tool/history synchronization.
2. **17E — Transform & Material Integration:** connect real transform gestures and material preview properties to the HUD and canvas document.
3. **17F — Tool Controls Integration:** connect Selection, Stabilizer, Shape, Ruler, and Tool Properties to their existing engine state.
4. **17G — Layer Engine UI Completion:** live thumbnails, stable layer identity, folder/group and mask controls, authoritative operations.
5. **17H — Project Save/Autosave/Recovery:** `.ava` open/save, autosave, crash recovery, and document lifecycle.
6. **17I — Automated Verification:** unit tests for state transitions and document operations, plus Android build/instrumentation and device touch testing.

## Verification performed

- Inspected Stage 17B project source, Compose shell, Activity callback wiring, canvas layer/history APIs, and transform overlay references.
- Confirmed `TransformOverlayView` has no construction/use site in the project source.
- Confirmed the Compose shell supplies no-op defaults for several Material callbacks and the Activity does not override them.
- Confirmed Selection/Stabilizer/Shape/Ruler/Tool Properties controls include state-only or empty handlers.
- Confirmed layer thumbnails are placeholders in the Compose layer list.
- ZIP integrity was checked after packaging. Full Gradle compilation and runtime/device testing were not performed because this environment has no Gradle executable/wrapper configured for the project.
