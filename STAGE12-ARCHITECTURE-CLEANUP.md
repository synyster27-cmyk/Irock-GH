# Stage 12 — Incremental Architecture Cleanup

## Non-negotiable compatibility rule

This stage changes internal code ownership only. It does not redesign the editor, alter the native/Compose composition, move panels between UI toolkits, or change any visible controls, layout, labels, or interactions.

## MemeCanvasView extraction

- Extracted the identical degree-wrapping calculation into `CanvasAngleMath`.
- Both viewport rotation and layer-transform rotation now call the same stateless helper.
- The original modulo and boundary logic is preserved exactly, including retaining both `-180°` and `180°` as boundary values.
- Added JVM regression tests for in-range values, positive/negative wrapping, and boundary behavior.
- No gesture handling, matrices, rendering, brush input, pressure/taper, Smudge/Soften, selection, layer, or history algorithms were changed.

## MainActivity extraction

- Extracted the existing whole-image and active-layer PNG export flows into `EditorExportCoordinator`.
- `MainActivity` continues to provide the same canvas render methods and displays the same Toast messages with the same durations.
- Export format selection, transparent-PNG paper exclusion, JPEG/PNG routing, filename sanitization, Pictures/AVA destination, exception handling, and bitmap recycling are preserved.
- The Activity retains lifecycle ownership and all editor UI/callback wiring.

## Native Android / Compose duplication review

No panel or view was migrated or removed in this stage. Stage 11's hybrid arrangement remains unchanged: Compose owns the editor shell, the native canvas remains embedded through `AndroidView`, and specialized native popups/dialogs remain in place. A panel-by-panel parity audit is still required before any consolidation; no visual change is justified by this stage.

## Validation

- Stage 11 archive used as the baseline.
- Only `MainActivity.kt` and `MemeCanvasView.kt` were modified among existing production files.
- Added `CanvasAngleMath.kt`, `EditorExportCoordinator.kt`, and `CanvasAngleMathTest.kt`.
- No existing files were removed.
- Full Android build and Robolectric suite were not run because this archive does not include a Gradle wrapper and this environment has no Android Gradle/SDK setup. Codemagic must verify the complete build and tests.
