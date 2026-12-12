# Stage 16E — Per-stamp Grain Variation

## Scope

This stage replaces the single average-speed texture adjustment from Stage 16D with a spatially varying grain-strength field derived from the recorded finger-speed samples along the stroke.

## Implementation

- The canvas passes the stroke's recorded points, matching speed samples, and active brush width to `BrushTextureEngine`.
- `BrushTextureEngine` builds a quarter-resolution grayscale speed field and draws each recorded stroke segment using the material-specific `textureStrength` response for that segment's speed.
- The field is combined with the existing repeating texture mask during the final texture pass. Neutral/slow segments retain full texture strength; locally weaker fast responses attenuate texture along those parts of the stroke.
- The field is quarter resolution to limit temporary memory use on large canvases. It is recycled after the texture pass.
- The existing texture patterns, scale, angle, inversion, opacity control, and moves-with-brush behavior remain in place. No UI or toolbar changes.

## Limitations

- This is a per-segment spatial grain response based on the recorded touch samples, not a separate texture bitmap rendered for every individual brush stamp.
- The speed field is an additional temporary bitmap (approximately 1/16 the pixel count of the stroke bitmap, plus bitmap overhead).
- Full Android Gradle build, device rendering/performance tests, and visual comparison on the target phone were not available in this environment.
