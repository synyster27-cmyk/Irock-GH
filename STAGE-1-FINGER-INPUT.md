# Stage 1 — Finger Input and Stroke Dynamics

Implemented in `MemeCanvasView.kt`.

- Consumes Android historical touch samples during brush moves, in timestamp order, when no ruler snapping is active.
- Converts historical screen coordinates into document coordinates before recording them.
- Computes stroke velocity between raw input samples rather than only between delivered UI frames.
- Smooths incoming pressure values to avoid abrupt per-sample fluctuations.
- Keeps input sampling separate from realtime/after-stroke positional stabilization.
- Includes the final pointer-up coordinate when it differs from the last recorded sample.
- Preserves stylus pressure calibration and stylus tilt/azimuth/rotation data.

This stage improves the quality and continuity of input data. It does not yet implement the realistic graphite/pigment deposition planned for Stage 2.

Build verification: not run. This archive does not include `gradlew`, and Gradle is not installed in the execution environment.
