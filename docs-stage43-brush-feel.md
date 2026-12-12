# Stage 43 — Brush Feel

## Live stroke feedback
- The in-progress raster brush preview now renders variable-width and variable-opacity segments from the recorded MotionEvent pressure and speed samples.
- Pressure thickness and opacity sensitivities are visible during the drag rather than appearing only after pointer-up.
- Start/end thickness, opacity, and fade controls are reflected in the live preview using the current stroke length; the committed renderer remains the final source of truth.
- The live preview is also drawn through the existing mirror/radial symmetry preview path.
- Existing stroke capture, stabilization, texture, selection clipping, alpha lock, and undo/commit pipeline are retained.

## Additional built-in presets
Added six selectable BrushStyle presets:
- Watercolor
- Oil Paint
- Flat Brush
- Dry Brush
- Splatter
- Pixel Brush

Each preset uses the existing per-style settings profile system and can be favorited or used as the base of a custom brush.

## Favorites row
- The Brush Library now includes a horizontal quick-access row populated from the user's favorited built-in brushes.
- Tapping a favorite applies its saved per-style profile and closes the library.
- The existing Favorites category and star toggle remain available.

## Compatibility / validation
- No minimum-SDK or project-format changes.
- Source changes were made against the Stage 42 project ZIP.
- ZIP integrity and source-level checks completed. Android Gradle compilation/device testing were not run in this environment because no Gradle wrapper is included and Gradle/Android SDK are unavailable.
