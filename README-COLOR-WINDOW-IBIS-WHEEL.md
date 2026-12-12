# Color window — ibis Paint X wheel, size and layout

## What changed
- **ColorWheelView.kt** (rewritten): thick hue ring (31% of the radius, was ~17%) with the S/V diamond inside, using ibis Paint X proportions.
  Hue now runs counter-clockwise from red at 3 o'clock like ibis. Handles are open white rings with a soft halo.
  Fixed: the S/V handle was drawn about 1.4x too far from the centre compared to where touches landed.
  Fixed: a drag that started on the diamond could flip to changing hue when it crossed the ring (gesture is now locked on touch-down).
  Fixed: hue jumped back to 0 when the color became black/gray. The wheel is square and fits any size it is given. Shaders are cached, not rebuilt every frame.
- **IbisColorWindow.kt** (new): the compact dark ibis panel — header with previous | current swatches, wheel with hex in its corner,
  3 gradient sliders with (−)/(+), opacity slider with checkerboard, and a Palette / RGB / HSB tab bar. Fits without scrolling.
  "Previous" is the color the panel was opened with (before, it changed on every drag). Tapping the previous swatch restores it.
- **EditorComposeShell.kt**: the COLOR popover now uses `IbisColorWindow`, anchored above the bottom toolbar, max 320dp wide
  (was up to 420dp wide and 520dp tall with scrolling).

## Tuning
Size knobs are at the top of `IbisColorWindow.kt`: `PanelMaxWidth` (320dp) and `WheelMaxSize` (224dp).
Ring thickness is `innerR = outerR * 0.685f` in `ColorWheelView.onSizeChanged` (smaller number = thicker ring).
