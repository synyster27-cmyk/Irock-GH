# Stage 16B — Brush Response Curves

## Scope
Adds stateless, material-specific remapping of normalized finger speed before existing brush dynamics consume it. This changes response shape, not the existing brush UI or brush presets.

## Integration
`BrushResponseCurves` provides separate response profiles for graphite, pigment, ink, marker, airbrush, paint media, and watercolor. Each curve clamps input and output to 0..1 and preserves endpoints. The seven corresponding engines use the shaped value only when `fingerDynamics` is enabled. Stylus pressure paths remain unchanged.

## Expected behavior
Different materials now build their speed response at different rates: graphite and airbrush respond more gradually at low speeds; marker reacts earlier; ink has a deliberate nonlinear taper; pigment and paint remain comparatively broad; watercolor uses a softer nonlinear response. Existing material-specific width/deposition strengths remain in place.

## Validation limits
Source integration and ZIP structure are checked. Full Android Gradle compilation, visual stroke comparisons, and physical-device tests are not available in this environment. Tune the curves after side-by-side finger drawing tests; they are not claimed to be calibrated to a physical medium yet.
