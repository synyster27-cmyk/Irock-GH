# Stage 15R — Region Traversal Plan

## Goal
Reduce repeated layer-tree walking during region/tile rendering without changing the renderer's folder, adjustment, clipping, mask, opacity, or blend semantics.

## Implementation
- Added a short-lived `RegionTraversalPlan` for each `renderRegion` call.
- The plan walks the current tree once and records the ordered visible nodes for each sibling list, keyed by list identity.
- The color compositor and pass-through-folder alpha-coverage compositor reuse those same ordered lists. This avoids repeating visibility checks and walking the mutable child lists for the second pass.
- Nested folder child lists are indexed as part of the same plan and reused recursively.
- The plan is not retained between tiles or frames. This intentionally avoids stale visibility/order data when the mutable layer tree changes.
- Rendering order and the existing rendering operations are unchanged. Adjustment nodes remain in sibling order; folder pass-through still uses separate color and alpha-coverage passes; clipping, masks, and blend/opacity operations remain in their existing paths.

## Scope
Only `LayerTree.kt` region rendering traversal was changed. Full-frame rendering, brush engines, finger input, layer UI, toolbar, and export paths were not intentionally changed.

## Verification and limitations
- Source-level checks confirm all region recursive calls receive the same plan and both color and alpha passes use the plan's ordered visible-node lists.
- ZIP integrity and archive layout were checked after packaging.
- No Gradle wrapper/system Gradle/Android SDK is available in this environment, so a full Android build was not run.
- No Android Canvas pixel-equivalence test or physical-device benchmark was run. The change reduces repeated hierarchy/visibility traversal; the actual frame-time benefit on-device remains unmeasured.
