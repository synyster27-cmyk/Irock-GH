# Stage 16A — Finger Dynamics Conditioning

## Goal
Improve consistency of finger-only brush dynamics when Android delivers touch samples in uneven batches, without changing the individual material engines or adding controls.

## Changes
- Added `tools/FingerSpeedFilter.kt`, a small time-aware low-pass filter for normalized finger movement speed.
- The filter uses elapsed sample time and a 32 ms time constant, so smoothing is based on time rather than the number of MotionEvent samples received.
- Integrated the filter in `MemeCanvasView.appendBrushInputSample` before speed samples are stored for committed brush rendering.
- Stylus speed samples remain unfiltered; calibrated stylus pressure behavior is unchanged.
- Reset the filter at gesture start, navigation abort, and stroke cleanup so one stroke cannot influence the next.
- Existing brush-specific speed/material responses remain unchanged. No brush selector, settings panel, toolbar, layer, or rendering-cache changes.

## Expected effect
Finger speed values should fluctuate less when touch samples arrive irregularly, while still following intentional slow-to-fast and fast-to-slow changes. This is input conditioning, not true pressure sensing and not a replacement for the distinct graphite, pigment, ink, paint, watercolor, marker, and airbrush renderers.

## Verification limits
- Source integration and filter behavior were checked with standalone Kotlin tests for clamping, reset, and response convergence.
- Full Android Gradle compilation, Android MotionEvent testing, visual comparison, and physical-device profiling were not run. The environment has no Gradle wrapper/system Gradle or Android SDK.
