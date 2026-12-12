# Stage 15Y — Empty Alpha-Folder Allocation Skip

## Scope

Continues from Stage 15X. This change is limited to region-based pass-through-folder alpha-coverage rendering in `LayerTree.kt`.

## Change

- Added `hasRegionAlphaSource`, which walks the current per-render `RegionTraversalPlan` and detects whether a visible subtree contains any `LayerLeaf` capable of contributing raster alpha.
- Adjustment nodes are treated as transparent coverage, matching the existing alpha-tree behavior.
- In `renderAlphaTreeRegion`, an empty or adjustment-only folder no longer acquires a nested tile bitmap merely to render transparent pixels.
- Clipping semantics are preserved: a non-clipped transparent folder resets the clipping base to transparent; a clipped transparent folder leaves the previous clipping base unchanged.
- Folders containing any visible leaf continue through the existing recursive alpha-coverage path without changing masks, opacity, clipping, or compositing.

## Not changed

- Color rendering, isolated/pass-through folder composition, adjustment processing, masks, blend modes, export, brush engines, and UI.
- No persistent bitmap cache or additional retained memory was introduced.

## Validation limits

Source-level checks cover the helper's node handling and both clipping-base branches. ZIP integrity and root layout are checked when packaged. A full Gradle build, Android Canvas pixel-equivalence test, and physical-device performance test were not available in this environment. The optimization applies specifically to empty and adjustment-only folder subtrees; no general rendering-speed claim is made.
