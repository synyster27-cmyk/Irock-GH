# Stage 25 — Stylus Pro

## Implemented
- Stylus pressure calibration with configurable minimum/maximum input range and response curve.
- Tilt-sensitive nib aspect: a compatible stylus held at an angle produces a flatter, directional nib; zero tilt or disabled response remains round.
- Stylus azimuth can rotate the nib according to pen direction.
- Stylus barrel rotation is read from Android `AXIS_RZ` where the device reports it.
- New controls are available in Brush Settings and are included in the existing per-brush profile JSON capture/apply flow.
- Finger input keeps its existing pressure behavior; stylus-only axes are used only for stylus/eraser pointer types.
- Existing brush styles and stamp rendering remain available. Tilt/azimuth/rotation are applied to stamp-based rendering; for continuous round strokes, enabling any stylus orientation option switches the committed rendering to oriented nib stamps.

## Device compatibility
Android exposes pressure, tilt, orientation and optional rotation axes through `MotionEvent`. Actual availability and calibration depend on the stylus, digitizer, Android driver and device. Unsupported axes commonly report zero; this implementation does not fabricate those values. Rotation is optional and uses `AXIS_RZ` when reported.

## Validation
- Source archive integrity checked after packaging.
- Full Android Gradle build and physical stylus testing were not possible because the supplied source bundle is a partial source snapshot without the complete Gradle project, resources and dependencies.
