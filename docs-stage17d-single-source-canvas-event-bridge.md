# Stage 17D — Single Source of Truth & Canvas Event Bridge

## Implemented

- `EditorViewModel` now extends AndroidX `ViewModel` and is obtained from `ViewModelProvider` in `MainActivity` (retained across Activity configuration recreation).
- Added `CanvasEditorBridge`, the adapter between the imperative `MemeCanvasView` document engine and Compose state.
- Added typed bridge events for tool, color, history, document/layer-stack, and selection changes.
- Canvas color changes now synchronize the Compose swatch and a bounded 12-color recent-color history. Saved palette entries remain separate from recent colors.
- Added stable UUID-backed `CanvasElement.stableId` values. Reordering no longer changes layer identity; history snapshots preserve the same layer IDs, while newly created/duplicated layers receive new IDs.
- Replaced index-derived layer IDs in Compose state and callbacks with stable IDs resolved against the current canvas stack.
- Layer-window actions now use the canvas as the authoritative source and refresh Compose state after the operation rather than independently mutating a second layer list.
- Tool routing no longer silently maps unimplemented tool names to Brush. Supported canvas tools map explicitly; unavailable tools show a short message and restore the actual canvas tool in the selector.

## Bridge event contract

`CanvasEditorEvent` includes:
- `ToolChanged(toolId)`
- `ColorChanged(argb)`
- `HistoryChanged(canUndo, canRedo)`
- `DocumentChanged(layerIds, activeLayerId)`
- `SelectionChanged(hasSelection)`

`CanvasEditorBridge.attach()` wraps existing canvas callbacks rather than replacing their current Activity behavior. `publishDocument()` refreshes layer metadata from the actual canvas stack. `layerIndex(stableId)` resolves a layer at its current position after reorder operations.

## Scope / remaining work

- This is a lifecycle ViewModel and event bridge, not yet process-death document recovery. The bitmap document still needs project autosave/recovery and `SavedStateHandle` integration in the project lifecycle stage.
- Canvas layer thumbnails remain placeholders in the Compose layer panel; live thumbnail caching is a later layer UI stage.
- Some advanced tool names remain unavailable until their canvas engine routes are implemented; they no longer fall back invisibly to Brush.
- Full Android Gradle build and physical-device testing were not performed in this environment because no Gradle wrapper or Gradle executable is available here.

## Verification

- Reviewed stable ID propagation through layer constructors and undo snapshot cloning.
- Ran Kotlin compiler source screening on changed files. No parser errors (`expecting`, `unexpected tokens`, redeclaration, or missing-brace errors) were reported. Compilation itself cannot complete without Android/Compose dependencies and the Android SDK.
- ZIP integrity is checked when packaging the stage.
