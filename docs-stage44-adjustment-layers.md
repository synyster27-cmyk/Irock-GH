# Stage 44 — Adjustment Layers

## Added adjustment types

- **Curves**: master RGB plus separate Red, Green and Blue lookup curves. The editor exposes shadow, midtone and highlight control points; the generated 256-entry LUT is stored with the node.
- **Hue / Saturation**: hue rotation and saturation adjustment.

## Layer behavior

- Adjustment nodes live in the hierarchical layer tree and affect the accumulated sibling-stack image beneath their position. Layers above the adjustment are composited afterward and are not changed.
- Source raster/image layer pixels are never rewritten by adjustment evaluation.
- Adjustment visibility and opacity are supported. Existing layer masks can be applied to adjustment strength.
- Adjustment parameters are serialized in the `.ava` project `layerTree` metadata and restored on load.
- Adjustment nodes are included in undo snapshots and folder duplication snapshots.
- Android API 23+ compatible; no minimum SDK change.

## UI

Use the **Adj** button in the Layer Window to add Curves or Hue/Saturation. Tap an adjustment row to edit it. Long-press for edit, rename, delete, or opacity controls.

## Rendering notes

The compositor evaluates adjustments in the current sibling stack, in stack order. An adjustment inside a folder affects the lower content in that folder's render group; it does not reach outside the folder to modify the parent group's backdrop. This keeps group isolation deterministic and avoids destructive edits.

## Validation

ZIP integrity and source-level consistency checks completed. Android Gradle compilation and device testing were not run because this environment has no Gradle executable, Gradle wrapper, or Android SDK installation. Please run a build and test Curves/Hue-Saturation, folder nesting, save/reopen, visibility, opacity, and undo on-device.
