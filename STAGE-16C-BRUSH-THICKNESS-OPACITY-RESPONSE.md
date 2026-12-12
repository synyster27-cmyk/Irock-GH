# Stage 16C — Brush Thickness and Opacity Response

## Scope
Builds on Stage 16A finger-speed conditioning and Stage 16B material-specific speed curves. This stage separates the response into two independently shaped outputs: brush width and pigment/deposition opacity.

## Implementation
- `BrushResponseCurves` now exposes material-specific `thickness(...)` and `opacity(...)` functions, plus `opacityFromShapedSpeed(...)` for renderers whose stamp data already stores the shaped speed value.
- Integrated graphite/pencil, colored pencil and charcoal, ink, marker, airbrush, paint media, and watercolor renderers.
- Finger-only dynamics apply these responses. Stylus pressure remains on its existing calibrated path; no stylus-pressure curve was replaced.
- Thickness and opacity reductions are intentionally different by material. For example, airbrush has a stronger speed-linked deposition reduction than marker, while marker width remains comparatively stable.
- Existing settings, brush selector, toolbar, and UI are unchanged. No new bitmap cache or full-canvas allocation was introduced.

## Validation limits
The response utility can be compiled independently. Full Android/Gradle compilation, renderer pixel comparisons, and physical-device drawing/performance tests require the Android build environment and device; they were not run here. Visual tuning should be validated on the target phone before treating the curve strengths as final.
