# Stage 51 — ibisPaint-inspired Stabilizer UI

Updated `StabilizerPopover.kt` to use the tall dark rounded panel layout from the supplied reference:
- Stabilizer title and current-brush switch
- Real Time / After segmented method selector
- Constant slider with OFF state
- Fast Strokes slider
- Legacy stabilization switch
- Fade section with current-brush and Force Fade switches
- Start Length / End Length sliders
- Pointed / Flat fade-shape selector
- Scrollable panel for smaller phone screens

## Connected behavior
- Constant maps to the existing 0–10 stabilizer level.
- Real Time / After maps to the existing `stabilizerMethod`.
- Fast Strokes maps to the existing `brushPrediction` value.
- Force Fade and start/end lengths map to the existing canvas taper controls.
- Pointed / Flat selects linear vs eased fade tapering in the canvas stroke renderer.

## Important limitations
The current project does not have brush-specific settings storage or a separate legacy stabilization engine. Therefore, the two “Set for Current Brush” switches and “Use Legacy Stabilization” switch are represented in the UI/state but do not yet change per-brush persistence or select a separate legacy algorithm. These controls should not be treated as implemented engine behavior until those systems are added.

Build verification was not run in this environment because the supplied project archive does not include `gradlew` and no system Gradle installation is available.
