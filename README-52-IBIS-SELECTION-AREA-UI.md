# Stage 52 — ibisPaint-inspired Selection Area menu

Updated the existing `SelectionAreaPopover` to match the supplied reference's compact floating menu:

- Three-column action grid with Remove Selection Area, Invert Selection Area, Clear Layer, Select Opacity, Color Range, and Expand / Contract.
- Bottom Cut / Copy / Paste row with selection/clipboard-dependent disabled styling.
- Dark translucent rounded panel and centered pointer, matching the reference's popup placement and visual hierarchy.
- Expand / Contract opens a compact signed-pixel slider and uses the existing selection-bound adjustment engine.
- Clear Layer uses the existing active-layer clear operation.
- Select Opacity now creates a selection mask from the active raster layer's alpha channel.
- Existing cut, copy, paste, invert, and remove-selected-area operations remain connected.

## Known limitation

Color Range is represented in the UI but its color-similarity selection engine is not present in this project version; tapping it displays an explanatory message rather than pretending to perform the operation.

## Build status

Not Gradle-verified in this environment (the project archive does not include `gradlew`, and no Android Gradle installation is available here).
