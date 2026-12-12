# Stage 59 — Exact Vector Geometry & Partial Erasing

Built on Stage 58.

## Implemented
- Added `VectorGeometry` with De Casteljau cubic splitting and exact subcurve extraction.
- Added `VectorObject.insertAnchor(segmentCommandIndex, t)` for line, quadratic, and cubic segments. Quadratic segments are represented as mathematically equivalent cubic segments after splitting; the visible geometry is unchanged.
- Updated Add Anchor Node to consider curved segments and split the longest segment at its midpoint.
- Added `VectorObject.eraseAlong(stroke, radius)`, which cuts only portions of L/Q/C segments under the eraser path. Retained portions are emitted as Bézier fragments rather than flattened line approximations.
- Added a Partial Erasing mode to the Vector Tools menu and connected it to the existing Vector Eraser tool.
- Existing Entire Line and Up to Intersection modes remain available.

## Geometry notes
De Casteljau subdivision is exact in floating-point arithmetic for a chosen parameter `t`. Eraser hit detection samples each curve at 96 intervals, so the cut boundary is an approximation to the eraser-circle intersection; the retained fragments themselves preserve the exact source Bézier geometry between the chosen parameter boundaries.

## Verification
Gradle compilation was not run because this environment has no Gradle executable or wrapper in the supplied project. Test on device before merging.
