# Stage 16D — Stroke Texture and Grain Response

## Scope
Adds a material-specific texture-strength response for finger-driven strokes. It builds on the Stage 16A filtered finger-speed signal and Stage 16B/16C material response curves. No new controls or brush UI are introduced.

## Implementation
- `BrushResponseCurves.textureStrength(...)` maps normalized finger speed to a bounded texture-strength multiplier for graphite, pigment, ink, marker, airbrush, paint, and watercolor.
- `BrushTextureEngine.apply(...)` accepts optional finger-dynamics/material/speed inputs. Existing callers remain source-compatible because the new parameters have defaults.
- `MemeCanvasView` supplies the stroke's mean normalized finger speed and maps the active brush family to its material profile when applying the configured texture.
- Faster graphite, pigment, paint, and watercolor strokes reveal somewhat more paper tooth; ink, marker, and airbrush keep texture more restrained at higher speeds.
- The user's configured texture opacity remains the baseline and is multiplied by the material response, clamped to 0..100. Stylus strokes and non-finger-dynamics strokes retain the previous texture strength.
- Existing pattern generation, scale, angle, anchoring, antialiasing, inversion, and brush settings remain unchanged. No additional full-canvas bitmap or persistent texture cache is introduced.

## Validation limits
The response utility is stateless and allocation-free. Source-level integration checks and ZIP integrity checks are performed. Full Android/Gradle compilation, renderer pixel comparisons, and physical-device drawing/performance tests are not available here. The strength multipliers are initial tuning values and should be visually checked on the target phone.
