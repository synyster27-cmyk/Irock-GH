# Stage 15Z — Subtree Alpha-Eligibility Index

## Scope

This stage continues from Stage 15Y and changes only the region-rendering traversal metadata in `LayerTree.kt`.

## Change

`RegionTraversalPlan` now precomputes whether each visible sibling-list subtree contains at least one visible raster leaf. The result is stored by list identity alongside the existing visible-node ordering. `renderAlphaTreeRegion` uses this precomputed result to skip empty and adjustment-only folder subtrees.

## Why this is safe

- The index describes subtree structure and visibility, not pixel contents or cached rendered pixels.
- It is built together with the traversal plan and has the same lifetime: one direct region render or one `renderCachedRegion` call.
- A new render builds a fresh plan, so hierarchy and visibility edits are not retained across renders.
- The alpha-source rule matches Stage 15Y: visible raster leaves may contribute alpha; adjustment nodes contribute transparent coverage.
- The existing behavior for clipping-base reset/retention on empty, adjustment-only, clipped, and non-clipped folders is unchanged.
- No new bitmap cache, bitmap ownership, or persistent invalidation path is introduced.

## Expected effect

Repeated alpha-tree checks for the same folder subtree become identity-map lookups rather than recursive descendant scans. This reduces CPU traversal overhead in deep or repeatedly visited empty/adjustment-only folder hierarchies. It does not cache alpha pixels and does not claim to reduce leaf rasterization for non-empty folders.

## Unverified

A full Gradle/Android build, Android Canvas pixel-equivalence run, and physical-device profiling were not available in this environment. Validate with nested folders, hidden children, adjustment-only folders, clipped/non-clipped empty folders, masks, and folders containing visible raster leaves.
