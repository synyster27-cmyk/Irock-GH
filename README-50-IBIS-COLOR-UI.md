# Stage 50 — ibisPaint-inspired Color UI

Updated the existing `ColorWindowPopover` and `ColorWheelView` to bring the in-app color window closer to the supplied ibisPaint reference.

## UI changes
- Dark rounded floating Color panel with old/new color preview chips in the header.
- Large hue ring with a diamond-shaped saturation/value selector.
- Live HEX readout.
- RGB tab with three colored channel sliders and round minus/plus controls.
- HSB tab with hue, saturation, and brightness sliders.
- Opacity slider with percentage readout and minus/plus controls.
- Palette tab with saved swatches, save-current-color, and canvas eyedropper actions.
- Bottom Palette / RGB / HSB mode tabs.

## Behavior retained
- Color changes still update `canvas.brushColor` through the existing `toggleColorWindow()` callback.
- Existing saved palette preferences are retained.
- Canvas eyedropper handoff remains connected.
- Alpha is preserved while selecting colors on the wheel or changing RGB/HSB channels.

## Build note
The supplied project ZIP does not include `gradlew` or the Gradle wrapper directory, and this environment has no installed Gradle executable. A Gradle build could not be run here; verify with the repository's GitHub Actions workflow.
