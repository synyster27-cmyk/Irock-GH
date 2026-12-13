# Stage 11 — Architecture Cleanup (incremental)

## Scope and safety approach

This stage makes small ownership boundaries explicit. It does not rewrite either large editor class, change the brush/rendering pipeline, convert the UI wholesale, or alter the editor's visual layout. `MemeCanvasView` remains the authoritative artwork engine and `MainActivity` remains the Android lifecycle/integration owner while later stages can extract additional responsibilities.

## Changes

### Canvas separation

- Moved `CanvasTool` and `SelectionMode` into `CanvasToolTypes.kt`; the types are no longer declared inside the canvas implementation file.
- Extracted the transient-bitmap and undo-history heap calculations into the pure `CanvasMemoryPolicy` object.
- `MemeCanvasView` delegates to that policy with the same runtime inputs, reserve thresholds, caps, and fallback behavior as before. No brush, Smudge, Soften, layer, cache-size, or history algorithm was changed.
- Added `CanvasMemoryPolicyTest` to verify invalid dimensions, transient cache reserve behavior, and history budget caps.

### Activity separation

- Extracted creation of the Compose editor root and its two embedded Android Views into `EditorComposeHost`.
- `MainActivity` still creates the existing canvas and transform-dock views and supplies the same state/callbacks. The host preserves the original view-parent detachment and layout-parameter reset behavior.
- No Activity lifecycle, callback wiring, navigation, or editor controls were redesigned.

### Single source of truth for layers

- `CanvasEditorBridge` documents and implements the existing ownership boundary: `MemeCanvasView` owns the real document/layers; `EditorViewModel` receives a Compose-facing projection.
- Removed unused layer/document mutator methods from `EditorViewModel` that independently edited its mirrored layer list. A source-wide call-site search found no callers of those methods. Actual layer operations continue through `EditorShellCallbacks` into `MemeCanvasView` and the bridge republishes the result.

## Native Android / Compose UI review

The project currently uses a hybrid UI, not two complete editor shells:

- `AvaEditorShell` is the full-screen Compose editor shell.
- The drawing surface remains the native `MemeCanvasView`, embedded into Compose through `AndroidView`; this preserves the existing touch, stylus, rendering, transform, and history implementation.
- `MainActivity` still owns a number of native `Dialog`/`PopupWindow` tool panels and controls. These are specialized existing workflows, not a second full-screen editor.
- Compose is also used in selected dialogs/panels (`SettingsDialogs` and a Compose-hosted panel in `MainActivity`).
- `ui/Studio.kt` is a native View styling/token helper, not a competing editor shell.
- `EditorUiState.layers` is a UI projection of the authoritative canvas document, synchronized by `CanvasEditorBridge`; it is not intended to be a second document store.

There is therefore real implementation duplication at the component/panel level (some Compose and native Android surfaces coexist), but replacing all native panels now would be a visual and behavioral redesign with regression risk. Stage 11 keeps the current appearance and interaction model. Future cleanup should migrate one clearly duplicated panel at a time, after confirming its native and Compose versions have equivalent callbacks and state ownership. Do not remove a native panel merely because Compose is enabled.

## Validation and limitations

- Added source-level checks for the extracted policy and host call site.
- ZIP structure and archive integrity are checked when packaging.
- Android compilation, Robolectric execution, and on-device visual/touch testing require the Android Gradle/SDK environment and must be confirmed by Codemagic. No build success is claimed here.

## Suggested next slices

1. Extract `MemeCanvasView` history snapshot ownership into a dedicated collaborator only after its private snapshot types and bitmap disposal rules are fully mapped.
2. Extract one cohesive `MainActivity` feature coordinator (for example, export/save or material preview) behind a narrow interface; do not move broad groups of callbacks at once.
3. Choose any genuinely duplicated native/Compose panel for a controlled parity review before consolidating it.
