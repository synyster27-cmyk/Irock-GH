# Fixava – Ibis-style slider consistency pass

Based on `Fixava-brush-panel-unified.zip`.

## Changes
- Standardized native tool-setting sliders in `MainActivity.kt` on the shared compact `Studio.styleSeekBar` track/thumb.
- Applied the same native slider styling to Shape, Stabilizer, Selection Area, and Layer popovers.
- Replaced Compose Material sliders in Material placement, transform properties, non-brush tool properties, and Color alpha with the existing compact ibis-inspired slider component.
- Kept each slider's existing value ranges and callbacks; the changes are presentation-only.
- Kept the Brush panel's existing layout and behavior unchanged.

## Scope note
Specialized color-window sliders that render color-specific gradients were left intact so their visual feedback is not lost. This is a source-level UI pass; no Gradle build or device visual test is claimed.
