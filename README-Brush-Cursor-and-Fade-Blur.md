# Brush cursor and Fade blur controls

This update continues from `Fixava-ibis-brush-blur-row.zip`.

## Canvas cursor
- While a brush stroke is being placed, the canvas shows a high-contrast circular size outline at the pointer, with a crosshair and an optional blue dashed inner edge preview when Fade blur is enabled.
- The ring follows the active brush size and remains in document coordinates while the canvas is zoomed or rotated.

## Brush Fade blur
- Blurring Shape: Off, Normal, Solid, Outer, Inner.
- Blurring Degree: overall blur amount.
- Blurring of Start / Middle / End: interpolated along the stroke.
- Jitter Blurring: deterministic per-segment variation in blur amount.
- Values are saved in the project's existing brush settings payload.

The controls use Android's BlurMaskFilter modes and the existing raster brush renderer. They are an ibisPaint-inspired implementation, not a claim of pixel-identical ibisPaint rendering or proprietary brush-shape assets.

## Verification
- ZIP archive integrity checked after packaging.
- Android compilation/runtime was not verified: this environment has no Gradle executable or Gradle wrapper in the project root.
